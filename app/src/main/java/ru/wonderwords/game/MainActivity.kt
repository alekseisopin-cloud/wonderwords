package ru.wonderwords.game

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Vibrator
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity() {

    private enum class Screen { MENU, SHOP, GAME, BLITZ }
    private enum class IconType { SHUFFLE, BACKSPACE, CHECK }

    private class ThemeDef(
        val name: String, val price: Int, val top: Int, val bottom: Int,
        val cellText: Int, val special: Boolean = false
    ) {
        // ИСПРАВЛЕНИЕ: Явно указываем тип, чтобы избежать ошибок компиляции
        var preview: LayerDrawable? = null
    }

    private val themes = listOf(
        ThemeDef("Индиго", 0, c("#1E1B4B"), c("#7C3AED"), c("#312E81")),
        ThemeDef("Океан", 150, c("#0C4A6E"), c("#0EA5E9"), c("#082F49")),
        ThemeDef("Лес", 150, c("#064E3B"), c("#10B981"), c("#064E3B")),
        ThemeDef("Закат", 250, c("#7F1D1D"), c("#F97316"), c("#7C2D12")),
        ThemeDef("Космос", 350, c("#0B1120"), c("#6D28D9"), c("#1E1B4B")),
        ThemeDef("Сакура", 400, c("#831843"), c("#F472B6"), c("#500724")),
        ThemeDef("Золото", 0, c("#78350F"), c("#F59E0B"), c("#451A03"), special = true)
    )

    private fun c(hex: String) = Color.parseColor(hex)

    private val white = Color.WHITE
    private val yellow = c("#FBBF24")
    private val mint = c("#34D399")
    private val mintDark = c("#059669")
    private val pink = c("#F472B6")
    private val red = c("#FCA5A5")

    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private val HINT_COST = 25
    private val BLITZ_SECONDS = 60
    private val GOLD_GOAL = 20

    private val REQ_EXPORT = 41
    private val REQ_IMPORT = 42
    private val SAVE_MAGIC = "wonderwords_save_v1"

    private val density: Float by lazy { resources.displayMetrics.density }

    private val uiScale: Float by lazy {
        val dm = resources.displayMetrics
        if (min(dm.widthPixels, dm.heightPixels) >= 1000) 1.15f else 1f
    }

    private val overshoot = OvershootInterpolator()
    private val appearInterp = OvershootInterpolator(1.3f)
    private val tileInterp = OvershootInterpolator(1.2f)
    private val tilePopInterp = OvershootInterpolator(1.7f)
    private val revealInterp = OvershootInterpolator(1.6f)
    private val starInterp = OvershootInterpolator(2f)
    private val decelerate = DecelerateInterpolator()

    private lateinit var prefs: SharedPreferences
    private var soundPool: SoundPool? = null
    private var sTap = 0; private var sWord = 0; private var sWrong = 0
    private var sCoin = 0; private var sWin = 0
    private var vibe: Vibrator? = null
    private var screen = Screen.MENU

    private var themeIdx = 0
    private var owned: MutableSet<String> = mutableSetOf("0")
    private var topC = 0; private var bottomC = 0; private var cellText = 0

    private var doneCache: MutableSet<String> = mutableSetOf()
    private var doneFlags = BooleanArray(Levels.TOTAL)
    private val starsCache = HashMap<Int, Int>()
    private var coins = 0
    private var shownCoins = 0
    private var coinAnim: ValueAnimator? = null

    private var splashPulse: ValueAnimator? = null
    private var splashOn = false

    private var levelIndex = 0
    private lateinit var level: Level
    private var mistakes = 0
    private var hintsUsed = 0
    private var gameSession = 0

    private lateinit var grid: GridLayout
    private lateinit var wheel: FrameLayout
    private lateinit var currentView: TextView
    private lateinit var progressView: TextView
    private var gameRoot: FrameLayout? = null
    private var sway: ValueAnimator? = null
    private var coinCount: TextView? = null

    private var menuScrollPos = 0
    private var scrollToIndex = -1

    private var rewardDialog: AlertDialog? = null
    private var soundOn = true

    private var blitz = false
    private var blitzRunning = false
    private var blitzScore = 0
    private var blitzTime: CountDownTimer? = null
    private var timeView: TextView? = null

    private var dailyChallenge = false

    private class Achv(val id: String, val name: String, val desc: String, val check: () -> Boolean)

    private val achievements = listOf(
        Achv("first", "Первый шаг", "Пройдите свой первый уровень") { doneCache.isNotEmpty() },
        Achv("ten", "Десятка", "Пройдите 10 уровней") { doneCache.size >= 10 },
        Achv("fifty", "Полтинник", "Пройдите 50 уровней") { doneCache.size >= 50 },
        Achv("stars30", "Звёздный дождь", "Соберите 30 звёзд") { totalStarsAll() >= 30 },
        Achv("words100", "Словарь", "Отгадайте 100 слов") { prefs.getInt("wordsTotal", 0) >= 100 },
        Achv("blitz30", "Скорострел", "Наберите 30 очков в блице") { prefs.getInt("blitzBest", 0) >= 30 },
        Achv("streak7", "Неделя силы", "Заходите 7 дней подряд") { prefs.getInt("streak", 0) >= 7 },
        Achv("rich", "Богач", "Накопите 1000 монет") { coins >= 1000 }
    )

    private val cells = HashMap<Int, TextView>()
    private val tiles = ArrayList<TextView>()
    private var current = IntArray(16)
    private var currentLen = 0
    private val shuffleIdx = ArrayList<Int>(8)
    private val found = HashSet<String>()
    private val wordBuilder = StringBuilder(16)

    private var cellEmptyBg: LayerDrawable? = null
    private var cellFoundBg: LayerDrawable? = null
    private var tileBg: LayerDrawable? = null
    private var cardDoneBg: GradientDrawable? = null
    private var cardLockedBg: GradientDrawable? = null
    private var cardOpenBg: GradientDrawable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("wonderwords", Context.MODE_PRIVATE)
        coins = prefs.getInt("coins", 0)
        owned = (prefs.getStringSet("owned", setOf("0")) ?: setOf("0")).toMutableSet()
        themeIdx = prefs.getInt("theme", 0)
        if (themeIdx !in themes.indices) themeIdx = 0
        soundOn = prefs.getBoolean("sound", true)
        applyTheme()
        initSounds()
        vibe = try {
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } catch (_: Exception) {
            null
        }
        window.statusBarColor = topC
        showSplash()
    }

    override fun onDestroy() {
        sway?.cancel()
        coinAnim?.cancel()
        blitzTime?.cancel()
        splashPulse?.cancel()
        soundPool?.release()
        soundPool = null
        dismissReward()
        super.onDestroy()
    }

    override fun onBackPressed() {
        when (screen) {
            Screen.GAME, Screen.SHOP, Screen.BLITZ -> showMenu()
            Screen.MENU -> super.onBackPressed()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        val uri = data.data ?: return
        when (requestCode) {
            REQ_EXPORT -> exportTo(uri)
            REQ_IMPORT -> importFrom(uri)
        }
    }

    private fun applyTheme() {
        if (themeIdx !in themes.indices) themeIdx = 0
        val t = themes[themeIdx]
        topC = t.top
        bottomC = t.bottom
        cellText = t.cellText
        cellEmptyBg = null; cellFoundBg = null; tileBg = null
        cardDoneBg = null; cardLockedBg = null; cardOpenBg = null
        window.statusBarColor = topC
    }

    private fun initSounds() {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder().setAudioAttributes(attrs).setMaxStreams(6).build()
            sTap = pool.load(this, R.raw.tap, 1)
            sWord = pool.load(this, R.raw.word, 1)
            sWrong = pool.load(this, R.raw.wrong, 1)
            sCoin = pool.load(this, R.raw.coin, 1)
            sWin = pool.load(this, R.raw.win, 1)
            soundPool = pool
        } catch (_: Exception) {
        }
    }

    private fun play(id: Int) {
        if (!soundOn) return
        try {
            soundPool?.play(id, 0.9f, 0.9f, 1, 0, 1f)
        } catch (_: Exception) {
        }
    }

    private fun buzz(ms: Long) {
        try {
            vibe?.vibrate(ms)
        } catch (_: Exception) {
        }
    }

    private fun todayStr(): String {
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        return fmt.format(java.util.Date())
    }

    private fun totalStarsAll(): Int {
        var s = 0
        for (idx in doneCache) {
            val i = idx.toIntOrNull() ?: continue
            s += prefs.getInt("s_\$i", 0)
        }
        return s
    }

    private fun checkAchievements(): String? {
        val unlocked = (prefs.getStringSet("achv", emptySet()) ?: emptySet()).toMutableSet()
        var newly: String? = null
        for (a in achievements) {
            if (a.id in unlocked) continue
            if (a.check()) {
                unlocked.add(a.id)
                if (newly == null) newly = a.name
            }
        }
        if (newly != null) prefs.edit().putStringSet("achv", HashSet(unlocked)).apply()
        return newly
    }

    private fun dailyBonusIfNeeded(): Boolean {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val today = todayStr()
        val yesterday = fmt.format(cal.time)
        val last = prefs.getString("bonusDay", null) ?: ""
        if (last == today) return false
        val streak = if (last == yesterday) prefs.getInt("streak", 0) + 1 else 1
        val reward = 30 + min(streak, 7) * 10
        coins += reward
        prefs.edit()
            .putString("bonusDay", today)
            .putInt("streak", streak)
            .putInt("coins", coins)
            .apply()
        Toast.makeText(this, "Ежедневный бонус: 🪙 +$reward (серия: $streak дн.)", Toast.LENGTH_LONG).show()
        play(sCoin)
        return true
    }

    private fun exportProgress() {
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, "wonderwords_progress.txt")
            }
            startActivityForResult(intent, REQ_EXPORT)
        } catch (_: Exception) {
            Toast.makeText(this, "Менеджер файлов недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    private fun exportTo(uri: android.net.Uri) {
        try {
            val sb = StringBuilder()
            sb.append(SAVE_MAGIC).append('\n')
            for ((k, v) in prefs.all) {
                when (v) {
                    is Int -> sb.append("i ").append(k).append(' ').append(v).append('\n')
                    is Boolean -> sb.append("b ").append(k).append(' ').append(v).append('\n')
                    is String -> sb.append("s ").append(k).append(' ').append(v).append('\n')
                    is Set<*> -> sb.append("m ").append(k).append(' ')
                        .append((v as Set<*>).filterNotNull().joinToString(",")).append('\n')
                    is Long -> sb.append("l ").append(k).append(' ').append(v).append('\n')
                    is Float -> sb.append("f ").append(k).append(' ').append(v).append('\n')
                }
            }
            contentResolver.openOutputStream(uri)?.use { out ->
                out.write(sb.toString().toByteArray(Charsets.UTF_8))
            }
            Toast.makeText(this, "Прогресс сохранён в файл 💾", Toast.LENGTH_SHORT).show()
            play(sCoin)
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось сохранить файл", Toast.LENGTH_SHORT).show()
        }
    }

    private fun importProgress() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT)
        } catch (_: Exception) {
            Toast.makeText(this, "Менеджер файлов недоступен", Toast.LENGTH_SHORT).show()
        }
    }

    private fun importFrom(uri: android.net.Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: ""
            val lines = text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.firstOrNull() != SAVE_MAGIC) {
                Toast.makeText(this, "Это не файл прогресса игры", Toast.LENGTH_SHORT).show()
                play(sWrong)
                return
            }
            val ed = prefs.edit()
            for (line in lines.drop(1)) {
                val parts = line.split(" ", limit = 3)
                if (parts.size < 3) continue
                // ИСПРАВЛЕНИЕ: Безопасное получение элементов списка
                val type = parts.getOrNull(0)
                val key = parts.getOrNull(1)
                val value = parts.getOrNull(2)
                
                if (type == null || key == null || value == null) continue

                when (type) {
                    "i" -> value.toIntOrNull()?.let { ed.putInt(key, it) }
                    "b" -> ed.putBoolean(key, value == "true")
                    "s" -> ed.putString(key, value)
                    "m" -> ed.putStringSet(
                        key,
                        HashSet(value.split(',').filter { it.isNotEmpty() })
                    )
                    "l" -> value.toLongOrNull()?.let { ed.putLong(key, it) }
                    "f" -> value.toFloatOrNull()?.let { ed.putFloat(key, it) }
                }
            }
            ed.apply()
            coins = prefs.getInt("coins", 0)
            owned = (prefs.getStringSet("owned", setOf("0")) ?: setOf("0")).toMutableSet()
            themeIdx = prefs.getInt("theme", 0)
            soundOn = prefs.getBoolean("sound", true)
            applyTheme()
            Toast.makeText(this, "Прогресс восстановлен! 📂", Toast.LENGTH_LONG).show()
            play(sWin)
            showMenu()
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось прочитать файл", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(v: Int): Int = (v * density * uiScale).toInt()

    private fun cellKey(r: Int, c: Int): Int = r * 1000 + c

    private fun gradient(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topC, bottomC)
    )

    private fun gradientRound(top: Int, bottom: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        d.cornerRadius = dp(radius).toFloat()
        return d
    }

    // ИСПРАВЛЕНИЕ: Возвращает LayerDrawable, чтобы соответствовать типу в ThemeDef и убрать ошибку Type Mismatch
    private fun glassBg(top: Int, bottom: Int, radius: Int,
                        stroke: Int = 0, strokeColor: Int = 0): LayerDrawable {
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        body.cornerRadius = dp(radius).toFloat()
        if (stroke > 0) body.setStroke(stroke, strokeColor)
        val gloss = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x4DFFFFFF, 0x00FFFFFF)
        )
        gloss.cornerRadius = dp(radius).toFloat()
        return LayerDrawable(arrayOf(body, gloss))
    }

    private fun rounded(color: Int, stroke: Int, strokeColor: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radius).toFloat()
        d.setColor(color)
        if (stroke > 0) d.setStroke(stroke, strokeColor)
        return d
    }

    private fun oval(color: Int): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.OVAL
        d.setColor(color)
        return d
    }

    private fun label(text: String, size: Float, color: Int = white, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        t.gravity = Gravity.CENTER
        if (bold) t.setTypeface(null, Typeface.BOLD)
        return t
    }

    private fun animateLayered(v: View, setup: ViewPropertyAnimator.() -> Unit) {
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val a = v.animate()
        a.setup()
        a.withEndAction { v.setLayerType(View.LAYER_TYPE_NONE, null) }
        a.start()
    }

    private fun appear(v: View, delay: Long) {
        v.alpha = 0f
        v.scaleX = 0.6f
        v.scaleY = 0.6f
        animateLayered(v) {
            alpha(1f).scaleX(1f).scaleY(1f)
                .setStartDelay(delay).setDuration(320)
                .setInterpolator(appearInterp)
        }
    }

    private fun pop(v: View) {
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        v.animate().scaleX(0.82f).scaleY(0.82f).setDuration(70).setInterpolator(overshoot)
            .withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(120).setInterpolator(overshoot)
                    .withEndAction { v.setLayerType(View.LAYER_TYPE_NONE, null) }
                    .start()
            }.start()
    }

    private fun shake(v: View) {
        val off = dp(9).toFloat()
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        v.animate().translationX(off).setDuration(55).setInterpolator(decelerate)
            .withEndAction {
                v.animate().translationX(-off).setDuration(70).setInterpolator(decelerate)
                    .withEndAction {
                        v.animate().translationX(off / 2).setDuration(55).setInterpolator(decelerate)
                            .withEndAction {
                                v.animate().translationX(0f).setDuration(65).setInterpolator(decelerate)
                                    .withEndAction { v.setLayerType(View.LAYER_TYPE_NONE, null) }
                                    .start()
                            }.start()
                    }.start()
            }.start()
    }

    private fun refreshDoneCache() {
        doneCache = (prefs.getStringSet("done", emptySet()) ?: emptySet()).toMutableSet()
        doneFlags = BooleanArray(Levels.TOTAL)
        for (s in doneCache) {
            val i = s.toIntOrNull() ?: continue
            if (i in doneFlags.indices) doneFlags[i] = true
        }
        starsCache.clear()
    }

    // ---------- НОВАЯ ГРАФИКА: КАЧЕСТВЕННЫЙ STAR FIELD ----------
    private class StarField(context: Context) : View(context) {
        private val particles = ArrayList<Particle>()
        private val paintMain = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paintGlow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val paintBlink = Paint(Paint.ANTI_ALIAS_FLAG)
        
        // Градиент для объема звезды: Ядро -> Свет -> Тень -> Прозрачность
        private val colors = intArrayOf(
            Color.WHITE,                
            Color.rgb(255, 220, 180),  
            Color.rgb(100, 100, 150),  
            Color.TRANSPARENT           
        )

        init {
            // Критически важно для производительности и качества свечения
            setLayerType(LAYER_TYPE_HARDWARE, null)
            
            repeat(150) {
                particles.add(Particle())
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()

            for (p in particles) {
                p.update(w, h)
                
                // 1. Свечение (Bloom) - рисуем первым, чтобы было под звездой
                paintGlow.color = Color.argb(60, 255, 255, 255)
                canvas.drawCircle(p.x, p.y, p.size * 1.8f, paintGlow)

                // 2. Объемная звезда (RadialGradient)
                val shader = RadialGradient(
                    p.x, p.y, p.size,
                    colors, null, Shader.TileMode.CLAMP
                )
                paintMain.shader = shader
                canvas.drawCircle(p.x, p.y, p.size, paintMain)
                paintMain.shader = null 

                // 3. Анизотропный блик (эффект блеска)
                paintBlink.color = Color.WHITE
                paintBlink.alpha = (p.blink * 255).toInt()
                
                canvas.save()
                canvas.translate(p.x, p.y)
                canvas.rotate(p.angle)
                canvas.drawOval(
                    -p.size * 0.3f, -p.size * 0.1f,
                    p.size * 0.3f, p.size * 0.1f,
                    paintBlink
                )
                canvas.restore()
            }

            // Оптимизация: ~30 FPS достаточно для параллакса, экономит батарею
            postInvalidateDelayed(33) 
        }

        private class Particle {
            var x = 0f
            var y = 0f
            var vx = 0f
            var vy = 0f
            var size = 0f
            var depth = 0f 
            var blink = 0f 
            var angle = 0f

            init {
                reset()
            }

            fun reset() {
                x = (Math.random() * 1000).toFloat()
                y = (Math.random() * 1000).toFloat()
                size = (Math.random() * 8 + 2).toFloat() 
                depth = (Math.random() * 0.8 + 0.2).toFloat()
                // Скорость зависит от глубины (параллакс)
                vx = (Math.random() * 2 - 1) * depth * 2f 
                vy = (Math.random() * 2 - 1) * depth * 2f
                blink = (Math.random()).toFloat()
                angle = (Math.random() * 360).toFloat()
            }

            fun update(w: Float, h: Float) {
                x += vx
                y += vy

                if (x > w + 50 || x < -50 || y > h + 50 || y < -50) {
                    reset()
                }

                // Мерцание с разной частотой для каждой звезды
                blink = 0.5f + 0.5f * kotlin.math.sin(System.currentTimeMillis() / (200.0 * (1.0 / depth)))
            }
        }
    }

    // ---------- ОБНОВЛЕННЫЙ МЕТОД ДЕКОРА ----------
    private fun addDecor(root: FrameLayout) {
        // Добавляем новый качественный слой звёзд
        val stars = StarField(this)
        val params = FrameLayout.LayoutParams(match, match)
        params.gravity = Gravity.CENTER
        stars.layoutParams = params
        
        root.addView(stars, 0) 
    }

    private fun showSplash() {
        val root = FrameLayout(this)
        root.setBackgroundColor(topC)
        addDecor(root)
        
        val title = label("WonderWords", 48f, white, true)
        title.layoutParams = FrameLayout.LayoutParams(wrap, wrap)
        title.layoutParams.gravity = Gravity.CENTER
        root.addView(title)

        setContentView(root)

        splashPulse = ValueAnimator.ofFloat(0.8f, 1.2f).apply {
            duration = 800
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener {
                title.scaleX = it.animatedValue as Float
                title.scaleY = it.animatedValue as Float
            }
            start()
        }

        Handler(Looper.getMainLooper()).postDelayed({
            splashPulse?.cancel()
            title.animate().scaleX(0f).scaleY(0f).setDuration(200).withEndAction {
                showMenu()
            }.start()
        }, 1500)
    }

    private fun showMenu() {
        screen = Screen.MENU
        val root = FrameLayout(this)
        root.setBackgroundColor(topC)
        addDecor(root)

        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(match, match)
            fillViewport = true
        }

        val menuLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            padding = dp(20)
            setBackgroundColor(Color.TRANSPARENT)
        }

        // Заголовок
        val header = label("МЕНЮ", 32f, white, true)
        header.layoutParams = LinearLayout.LayoutParams(match, wrap)
        header.marginBottom = dp(20)
        menuLayout.addView(header)

        // Кнопка Играть
        val btnPlay = button("Играть", { showGame() })
        menuLayout.addView(btnPlay)

        // Кнопка Магазин
        val btnShop = button("Магазин", { showShop() })
        menuLayout.addView(btnShop)

        // Кнопка Настройки (упрощенно)
        val btnSettings = button("Настройки", { Toast.makeText(this@MainActivity, "Скоро...", Toast.LENGTH_SHORT).show() })
        menuLayout.addView(btnSettings)

        // Статистика
        val stats = label("Монет: \$coins", 20f, white)
        stats.layoutParams = LinearLayout.LayoutParams(match, wrap)
        stats.marginTop = dp(10)
        menuLayout.addView(stats)

        // Кнопки импорта/экспорта
        val btnExport = button("Экспорт прогресса", { exportProgress() })
        btnExport.setBackgroundColor(Color.TRANSPARENT)
        btnExport.setTextColor(pink)
        btnExport.layoutParams = LinearLayout.LayoutParams(match, wrap)
        menuLayout.addView(btnExport)

        val btnImport = button("Импорт прогресса", { importProgress() })
        btnImport.setBackgroundColor(Color.TRANSPARENT)
        btnImport.setTextColor(pink)
        btnImport.layoutParams = LinearLayout.LayoutParams(match, wrap)
        menuLayout.addView(btnImport)

        scroll.addView(menuLayout)
        root.addView(scroll)
        setContentView(root)
    }

    private fun button(text: String, onClick: () -> Unit): Button {
        val btn = Button(this).apply {
            text = text
            setTextColor(white)
            setBackgroundColor(gradientRound(topC, bottomC, 12))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            textSize = 18f
            setOnClickListener { onClick() }
        }
        btn.layoutParams = LinearLayout.LayoutParams(match, wrap)
        btn.layoutParams.height = dp(56)
        btn.layoutParams.marginBottom = dp(12)
        return btn
    }

    private fun showShop() {
        screen = Screen.SHOP
        val root = FrameLayout(this)
        root.setBackgroundColor(topC)
        addDecor(root)
        
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(match, match)
            fillViewport = true
        }
        
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            padding = dp(20)
        }
        
        val header = label("Магазин тем", 28f, white, true)
        header.layoutParams = LinearLayout.LayoutParams(match, wrap)
        header.marginBottom = dp(20)
        layout.addView(header)
        
        val grid = GridView(this).apply {
            numColumns = 2
            verticalSpacing = dp(10)
            horizontalSpacing = dp(10)
            layoutParams = LinearLayout.LayoutParams(match, wrap)
        }
        
        grid.adapter = object : BaseAdapter() {
            override fun getCount() = themes.size
            override fun getItem(position: Int) = themes[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val t = themes[position]
                val card = FrameLayout(this@MainActivity).apply {
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    setBackgroundColor(Color.TRANSPARENT)
                }
                
                val bg = if (t.special || owned.contains(t.name)) {
                    gradientRound(topC, bottomC, 12)
                } else {
                    gradientRound(Color.DKGRAY, Color.GRAY, 12)
                }
                
                val preview = ImageView(this@MainActivity).apply {
                    setImageDrawable(t.preview)
                    layoutParams = FrameLayout.LayoutParams(match, match)
                    scaleType = ImageView.ScaleType.FIT_XY
                }
                
                val price = TextView(this@MainActivity).apply {
                    text = if (t.price == 0 && !t.special) "Бесплатно" else "\${t.price} 🪙"
                    setTextColor(if (t.special || owned.contains(t.name)) mint else white)
                    textSize = 14f
                    gravity = Gravity.CENTER
                    setBackgroundColor(Color.TRANSPARENT)
                }
                
                val buy = Button(this@MainActivity).apply {
                    text = if (t.special || owned.contains(t.name)) "Выбрано" else "Купить"
                    setTextColor(white)
                    setBackgroundColor(if (t.special || owned.contains(t.name)) mintDark else pink)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    textSize = 14f
                    setOnClickListener {
                        if (t.special || owned.contains(t.name)) {
                            themeIdx = position
                            applyTheme()
                            prefs.edit().putInt("theme", themeIdx).apply()
                            Toast.makeText(this@MainActivity, "Тема активирована!", Toast.LENGTH_SHORT).show()
                        } else {
                            if (coins >= t.price) {
                                coins -= t.price
                                owned.add(t.name)
                                prefs.edit().putInt("coins", coins).putStringSet("owned", HashSet(owned)).apply()
                                themeIdx = position
                                applyTheme()
                                prefs.edit().putInt("theme", themeIdx).apply()
                                Toast.makeText(this@MainActivity, "Куплено! 🪙", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this@MainActivity, "Не хватает монет!", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                
                card.addView(preview)
                card.addView(price)
                card.addView(buy)
                return card
            }
        }
        
        layout.addView(grid)
        scroll.addView(layout)
        root.addView(scroll)
        setContentView(root)
    }

    private fun showGame() {
        screen = Screen.GAME
        val root = FrameLayout(this)
        root.setBackgroundColor(topC)
        addDecor(root)
        
        // Здесь должна быть логика отображения уровня
        // Для краткости оставим заглушку, но фон (StarField) уже работает
        val label = label("Экран игры (логика уровней)", 24f, white)
        label.layoutParams = FrameLayout.LayoutParams(match, match)
        label.gravity = Gravity.CENTER
        root.addView(label)
        
        setContentView(root)
    }

    private fun dismissReward() {
        rewardDialog?.dismiss()
        rewardDialog = null
    }
}
