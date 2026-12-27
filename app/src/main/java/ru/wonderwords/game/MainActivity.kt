package ru.wonderwords.game

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.ViewPropertyAnimator
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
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
        var preview: LayerDrawable? = null
    }

    private val themes = listOf(
        ThemeDef("Индиго", 0, c("#1E1B4B"), c("#7C3AED"), c("#312E81")),
        ThemeDef("Океан", 150, c("#0C4A6E"), c("#0EA5E9"), c("#082F49")),
        ThemeDef("Лес", 150, c("#064E3B"), c("#10B981"), c("#064E3B")),
        ThemeDef("Закат", 250, c("#7F1D1D"), c("#F97316"), c("#7C2D12")),
        ThemeDef("Космос", 350, c("#0B1120"), c("#6D28D9"), c("#1E1B4B")),
        ThemeDef("Сакура", 400, c("#831843"), c("#F472B6"), c("#500724")),
        // золотая тема — не покупается, а выдаётся за 20 пройденных уровней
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

    // коды запросов к системному выбору файла
    private val REQ_EXPORT = 41
    private val REQ_IMPORT = 42
    private val SAVE_MAGIC = "wonderwords_save_v1"

    private val density: Float by lazy { resources.displayMetrics.density }

    // на больших экранах (планшетах) слегка увеличиваем все размеры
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

    // экран приветствия
    private var splashPulse: ValueAnimator? = null
    private var splashOn = false

    private var levelIndex = 0
    private lateinit var level: Level
    private var mistakes = 0
    private var hintsUsed = 0
    // счётчик сессии: защищает от гонки «назад в меню во время награды»
    private var gameSession = 0

    private lateinit var grid: GridLayout
    private lateinit var wheel: FrameLayout
    private lateinit var currentView: TextView
    private lateinit var progressView: TextView
    private var gameRoot: FrameLayout? = null
    private var confetti: ConfettiView? = null
    private var sway: ValueAnimator? = null
    private var coinCount: TextView? = null

    // память прокрутки меню: возвращаем игрока туда, где он остановился
    private var menuScrollPos = 0
    private var scrollToIndex = -1

    private var rewardDialog: AlertDialog? = null
    private var soundOn = true

    // ---------- режим на время ----------
    private var blitz = false
    private var blitzRunning = false
    private var blitzScore = 0
    private var blitzTime: CountDownTimer? = null
    private var timeView: TextView? = null

    // ---------- челлендж дня ----------
    private var dailyChallenge = false

    // ---------- достижения ----------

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

    // ---------- тема ----------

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

    // ---------- звуки и вибрация ----------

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

    // ---------- даты и счётчики ----------

    private fun todayStr(): String {
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        return fmt.format(java.util.Date())
    }

    private fun totalStarsAll(): Int {
        var s = 0
        for (idx in doneCache) {
            val i = idx.toIntOrNull() ?: continue
            s += prefs.getInt("s_$i", 0)
        }
        return s
    }

    // проверяем все достижения; возвращаем название первого нового — для тоста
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

    // Ежедневный бонус: 30 монет + 10 за каждый день серии подряд, максимум 100.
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

    // ---------- экспорт и импорт прогресса ----------

    // открывает системное окно «Сохранить файл»: игрок выбирает место (например, Загрузки)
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
                when (parts[0]) {
                    "i" -> parts[2].toIntOrNull()?.let { ed.putInt(parts[1], it) }
                    "b" -> ed.putBoolean(parts[1], parts[2] == "true")
                    "s" -> ed.putString(parts[1], parts[2])
                    "m" -> ed.putStringSet(
                        parts[1],
                        HashSet(parts[2].split(',').filter { it.isNotEmpty() })
                    )
                    "l" -> parts[2].toLongOrNull()?.let { ed.putLong(parts[1], it) }
                    "f" -> parts[2].toFloatOrNull()?.let { ed.putFloat(parts[1], it) }
                }
            }
            ed.apply()
            // перечитываем всё в переменные и перерисовываем меню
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

    // ---------- помощники ----------

    private fun dp(v: Int): Int = (v * density * uiScale).toInt()

    private fun cellKey(r: Int, c: Int): Int = r * 1000 + c

    private fun gradient(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topC, bottomC)
    )

    // стеклянная поверхность: тело с градиентом + полупрозрачный блик сверху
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

    // уровни за пределами массива корректно читаются из набора — игра бесконечная
    private fun isDone(i: Int): Boolean =
        if (i in doneFlags.indices) doneFlags[i] else doneCache.contains(i.toString())

    private fun unlocked(i: Int): Boolean = i == 0 || isDone(i - 1)

    private fun markDone(i: Int) {
        doneCache.add(i.toString())
        if (i in doneFlags.indices) doneFlags[i] = true
    }

    private fun starsOf(i: Int): Int = starsCache.getOrPut(i) { prefs.getInt("s_$i", 0) }

    // живой фон: искры-звёзды и светящиеся сферы — глубина за интерфейсом
    private fun addDecor(root: FrameLayout) {
        root.addView(DepthScene(), FrameLayout.LayoutParams(match, match))
    }

    private fun removeConfetti() {
        confetti?.let { c ->
            c.stop()
            (c.parent as? ViewGroup)?.removeView(c)
        }
        confetti = null
    }

    private fun clearSway() {
        sway?.cancel(); sway = null
    }

    private fun dismissReward() {
        try {
            rewardDialog?.dismiss()
        } catch (_: Exception) {
        }
        rewardDialog = null
    }

    // ---------- сохранение прогресса уровня ----------

    // вызывается после каждого найденного слова: найденное, ошибки и подсказки
    // переживают выход из игры; заодно копим общий счётчик слов
    private fun saveProgress() {
        prefs.edit()
            .putInt("sav_idx", levelIndex)
            .putStringSet("sav_found", HashSet(found))
            .putInt("sav_mist", mistakes)
            .putInt("sav_hints", hintsUsed)
            .putInt("wordsTotal", prefs.getInt("wordsTotal", 0) + 1)
            .apply()
    }

    // ---------- режим на время: таймер и итог ----------

    private fun stopBlitzTimer() {
        blitzTime?.cancel()
        blitzTime = null
        blitzRunning = false
    }

    private fun startBlitzTimer() {
        blitzTime?.cancel()
        blitzTime = object : CountDownTimer(BLITZ_SECONDS * 1000L, 250L) {
            override fun onTick(msLeft: Long) {
                val sec = ((msLeft + 999) / 1000).toInt()
                timeView?.text = "⏱ $sec"
                timeView?.setTextColor(if (sec <= 10) red else yellow)
            }

            override fun onFinish() {
                finishBlitz()
            }
        }.start()
    }

    private fun showBlitz() {
        stopBlitzTimer()
        blitzScore = 0
        showGame((0 until Levels.TOTAL).random(), true)
    }

    private fun finishBlitz() {
        stopBlitzTimer()
        if (screen != Screen.BLITZ) return
        clearSway()
        play(sWin)
        buzz(150)

        val best = prefs.getInt("blitzBest", 0)
        val isRecord = blitzScore > best
        if (isRecord) prefs.edit().putInt("blitzBest", blitzScore).apply()
        val earned = blitzScore * 2
        coins += earned
        prefs.edit().putInt("coins", coins).apply()

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(24), dp(24), dp(24), dp(8))

        val title = label("Время вышло!", 22f, white, bold = true)
        box.addView(title)

        val scoreView = label("Счёт: $blitzScore", 32f, yellow, bold = true)
        box.addView(scoreView, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(12) })

        val recText = if (isRecord) "🏆 Новый рекорд!" else "Рекорд: $best"
        val recView = label(recText, 15f, if (isRecord) mint else 0xB3FFFFFF.toInt(), bold = isRecord)
        box.addView(recView, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(4) })

        val coinView = label("🪙 +$earned", 20f, yellow, bold = true)
        box.addView(coinView, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(10) })

        val dialog = AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("Ещё раз") { _, _ ->
                rewardDialog = null
                showBlitz()
            }
            .setNegativeButton("В меню") { _, _ ->
                rewardDialog = null
                showMenu()
            }
            .setCancelable(false)
            .show()
        rewardDialog = dialog
        dialog.window?.decorView?.alpha = 0f
        dialog.window?.decorView?.animate()?.alpha(1f)?.setDuration(250)?.start()
    }

    // ---------- челлендж дня ----------

    private fun challengeDoneToday(): Boolean = prefs.getString("chalDay", "") == todayStr()

    // один и тот же уровень для всех в этот день — по дате
    private fun challengeIndex(): Int {
        val cal = java.util.Calendar.getInstance()
        val day = cal.get(java.util.Calendar.YEAR) * 366 + cal.get(java.util.Calendar.DAY_OF_YEAR)
        return day % Levels.TOTAL
    }

    // ---------- экраны статистики и достижений ----------

    private fun dialogShell(title: String): LinearLayout {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(26), dp(24), dp(26), dp(8))
        val t = label(title, 22f, topC, bold = true)
        t.gravity = Gravity.START
        box.addView(t)
        return box
    }

    private fun showStats() {
        val box = dialogShell("Статистика")
        val rows = listOf(
            "Пройдено уровней" to doneCache.size.toString(),
            "Собрано звёзд" to totalStarsAll().toString(),
            "Отгадано слов" to prefs.getInt("wordsTotal", 0).toString(),
            "Рекорд блица" to prefs.getInt("blitzBest", 0).toString(),
            "Дней подряд" to prefs.getInt("streak", 0).toString(),
            "Подсказок куплено" to prefs.getInt("hintsTotal", 0).toString(),
            "Монет сейчас" to coins.toString()
        )
        val gray = 0x8A000000.toInt()
        for ((name, value) in rows) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            val nameTv = TextView(this)
            nameTv.text = name
            nameTv.textSize = 15f
            nameTv.setTextColor(gray)
            val valueTv = TextView(this)
            valueTv.text = value
            valueTv.textSize = 15f
            valueTv.setTypeface(null, Typeface.BOLD)
            valueTv.setTextColor(topC)
            row.addView(nameTv, LinearLayout.LayoutParams(0, wrap, 1f))
            row.addView(valueTv)
            box.addView(row, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(8) })
        }
        AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun showAchievements() {
        val box = dialogShell("Достижения")
        val unlocked = prefs.getStringSet("achv", emptySet()) ?: emptySet()
        val gray = 0x8A000000.toInt()
        val head = TextView(this)
        head.text = "Открыто: ${unlocked.size} из ${achievements.size}"
        head.textSize = 13f
        head.setTextColor(gray)
        box.addView(head, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(4) })

        for (a in achievements) {
            val got = a.id in unlocked
            val row = TextView(this)
            row.text = (if (got) "✅ " else "🔒 ") + a.name + "\n" + a.desc
            row.textSize = 14f
            row.setTextColor(if (got) topC else gray)
            box.addView(row, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(10) })
        }

        val scroll = ScrollView(this)
        scroll.addView(box)
        AlertDialog.Builder(this)
            .setView(scroll)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun smallButton(text: String, onClick: () -> Unit): TextView {
        val b = label(text, 12f, white)
        b.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(1), 0x66FFFFFF)
        b.setPadding(dp(12), dp(8), dp(12), dp(8))
        b.setOnClickListener { pop(b); play(sTap); onClick() }
        return b
    }

    // ---------- экран приветствия ----------

    private fun showSplash() {
        screen = Screen.MENU
        splashOn = true
        window.statusBarColor = topC

        val root = FrameLayout(this)
        root.background = gradient()
        addDecor(root)

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER
        root.addView(column, FrameLayout.LayoutParams(match, match))

        // логотип: белая плитка с первой буквой названия — как иконка на рабочем столе;
        // влетает с объёмным поворотом вокруг вертикальной оси
        val logo = label("С", 46f, topC, bold = true)
        logo.background = glassBg(white, c("#DDE3F0"), 34)
        logo.elevation = dp(14).toFloat()
        logo.rotationY = -32f
        column.addView(logo, LinearLayout.LayoutParams(dp(112), dp(112)).also {
            it.gravity = Gravity.CENTER
        })

        val title = label("Слова чудес", 30f, bold = true)
        column.addView(title, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(18) })

        val sub = label("Бесконечная игра в слова", 14f, 0xB3FFFFFF.toInt())
        column.addView(sub, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(4) })

        val author = label("Sopin © 2026", 12f, 0x66FFFFFF.toInt())
        root.addView(author, FrameLayout.LayoutParams(wrap, wrap, Gravity.BOTTOM or Gravity.CENTER).also {
            it.bottomMargin = dp(28)
        })

        logo.alpha = 0f; logo.scaleX = 0.4f; logo.scaleY = 0.4f
        animateLayered(logo) {
            alpha(1f).scaleX(1f).scaleY(1f).rotationY(0f)
                .setDuration(520).setInterpolator(starInterp)
        }
        appear(title, 380)
        appear(sub, 520)
        appear(author, 660)

        // мягкая пульсация логотипа, пока экран не сменился
        splashPulse = ValueAnimator.ofFloat(1f, 1.06f, 1f).apply {
            duration = 1400
            repeatCount = ValueAnimator.INFINITE
            startDelay = 700
            addUpdateListener { a ->
                val s = a.animatedValue as Float
                logo.scaleX = s; logo.scaleY = s
            }
            start()
        }

        // праздничный залп конфетти при запуске
        confetti = ConfettiView().also { root.addView(it, FrameLayout.LayoutParams(match, match)) }
        confetti?.burst()

        root.postDelayed({
            if (splashOn) showMenu()
        }, 2300)
        setContentView(root)
    }

    // ---------- меню ----------

    private fun showMenu() {
        screen = Screen.MENU
        splashOn = false
        splashPulse?.cancel(); splashPulse = null
        clearSway()
        removeConfetti()
        dismissReward()
        stopBlitzTimer()
        refreshDoneCache()
        dailyBonusIfNeeded()
        gameRoot = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this)
        root.background = gradient()
        addDecor(root)

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(20), dp(28), dp(20), dp(12))
        root.addView(column, FrameLayout.LayoutParams(match, match))

        val title = label("Слова чудес", 32f, bold = true)
        column.addView(title)
        appear(title, 0)

        val shopWrap = FrameLayout(this)
        val shopLeft = LinearLayout(this)
        shopLeft.gravity = Gravity.CENTER
        val shopBtn = label("🎨", 20f)
        shopBtn.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(1), 0x66FFFFFF)
        shopBtn.setPadding(dp(12), dp(6), dp(12), dp(6))
        shopBtn.setOnClickListener { pop(shopBtn); play(sTap); showShop() }
        shopLeft.addView(shopBtn)
        shopWrap.addView(shopLeft, FrameLayout.LayoutParams(wrap, wrap, Gravity.START))
        val coinLine = LinearLayout(this)
        coinLine.orientation = LinearLayout.HORIZONTAL
        coinLine.gravity = Gravity.CENTER
        coinLine.addView(label("🪙", 18f, yellow))
        coinCount = label(shownCoins.toString(), 18f, yellow, bold = true)
        coinLine.addView(coinCount, LinearLayout.LayoutParams(wrap, wrap).also { it.marginStart = dp(4) })
        shopWrap.addView(coinLine, FrameLayout.LayoutParams(match, wrap))

        val soundB = label(if (soundOn) "🔊" else "🔇", 20f)
        soundB.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(1), 0x66FFFFFF)
        soundB.setPadding(dp(12), dp(6), dp(12), dp(6))
        soundB.setOnClickListener {
            pop(soundB)
            soundOn = !soundOn
            prefs.edit().putBoolean("sound", soundOn).apply()
            soundB.text = if (soundOn) "🔊" else "🔇"
            if (soundOn) play(sTap)
        }
        shopWrap.addView(soundB, FrameLayout.LayoutParams(wrap, wrap, Gravity.END))

        column.addView(shopWrap, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(4) })
        appear(shopWrap, 80)
        animateCoinsTo(coins)

        val solved = doneCache.size
        val sub = label(
            if (solved == 0) "Бесконечная игра в слова"
            else "Пройдено уровней: $solved • ★ ${totalStarsAll()}",
            14f, 0xB3FFFFFF.toInt()
        )
        column.addView(sub, LinearLayout.LayoutParams(match, wrap).also {
            it.topMargin = dp(4); it.bottomMargin = dp(10)
        })

        // проверяем достижения: что-то новое открылось — сообщаем
        val newAch = checkAchievements()
        if (newAch != null) {
            Toast.makeText(this, "🏆 Достижение: $newAch", Toast.LENGTH_LONG).show()
            play(sCoin)
        }

        // кнопка «Продолжить»: ведёт на последний открытый уровень,
        // если он уже пройден — на следующий; незаконченный уровень
        // восстановится вместе с найденными словами
        val last = prefs.getInt("last", -1)
        if (solved > 0 && last >= 0) {
            val next = if (isDone(last)) last + 1 else last
            if (next < Levels.TOTAL && unlocked(next)) {
                val cont = label("Продолжить — уровень ${next + 1}", 15f, white, bold = true)
                cont.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(2), mint)
                cont.setPadding(dp(18), dp(10), dp(18), dp(10))
                cont.setOnClickListener { pop(cont); play(sTap); showGame(next) }
                column.addView(cont, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, wrap
                ).also {
                    it.gravity = Gravity.CENTER
                    it.topMargin = dp(8)
                })
                appear(cont, 140)
            }
        }

        // кнопка режима на время: с рекордом, если он уже есть
        val best = prefs.getInt("blitzBest", 0)
        val blitzBtn = label(
            if (best > 0) "⚡ На время • рекорд: $best" else "⚡ На время",
            15f, white, bold = true
        )
        blitzBtn.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(2), yellow)
        blitzBtn.setPadding(dp(18), dp(10), dp(18), dp(10))
        blitzBtn.setOnClickListener { pop(blitzBtn); play(sTap); showBlitz() }
        column.addView(blitzBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, wrap
        ).also {
            it.gravity = Gravity.CENTER
            it.topMargin = dp(6)
        })
        appear(blitzBtn, 170)

        // челлендж дня: пока не выполнен — показываем кнопку
        if (!challengeDoneToday()) {
            val chalBtn = label("🎯 Челлендж дня", 15f, white, bold = true)
            chalBtn.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(2), pink)
            chalBtn.setPadding(dp(18), dp(10), dp(18), dp(10))
            chalBtn.setOnClickListener { pop(chalBtn); play(sTap); showGame(challengeIndex(), daily = true) }
            column.addView(chalBtn, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, wrap
            ).also {
                it.gravity = Gravity.CENTER
                it.topMargin = dp(6)
            })
            appear(chalBtn, 200)
        }

        val menu = GridView(this)
        menu.numColumns = 3
        menu.horizontalSpacing = dp(10)
        menu.verticalSpacing = dp(10)
        menu.selector = ColorDrawable(Color.TRANSPARENT)
        menu.adapter = LevelsAdapter()
        menu.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScroll(view: AbsListView, firstVisibleItem: Int, visibleItemCount: Int, totalItemCount: Int) {
                if (totalItemCount > 0) menuScrollPos = firstVisibleItem
            }

            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) {
            }
        })
        column.addView(menu, LinearLayout.LayoutParams(match, 0, 1f))

        // после пройденного уровня подводим к следующему; иначе возвращаем прошлую позицию
        if (scrollToIndex > 0) {
            val pos = max(0, scrollToIndex - 1)
            menu.post { menu.setSelection(pos) }
            scrollToIndex = -1
        } else if (menuScrollPos > 0) {
            menu.post { menu.setSelection(menuScrollPos) }
        }

        // нижний ряд: статистика, достижения, о приложении
        val bottomRow = LinearLayout(this)
        bottomRow.orientation = LinearLayout.HORIZONTAL
        bottomRow.gravity = Gravity.CENTER
        bottomRow.addView(smallButton("📊 Статистика") { showStats() })
        bottomRow.addView(smallButton("🏆 Награды") { showAchievements() })
        bottomRow.addView(smallButton("О приложении") { showAbout() })
        column.addView(bottomRow, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(8) })

        // ряд резервного копирования: сохранить прогресс в файл и загрузить обратно
        val backupRow = LinearLayout(this)
        backupRow.orientation = LinearLayout.HORIZONTAL
        backupRow.gravity = Gravity.CENTER
        backupRow.addView(smallButton("💾 Сохранить") { exportProgress() })
        backupRow.addView(smallButton("📂 Загрузить") { importProgress() })
        column.addView(backupRow, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(6) })
        appear(bottomRow, 230)
        appear(backupRow, 260)

        if (cardDoneBg == null) {
            cardDoneBg = rounded(0x30FFFFFF, dp(2), mint, 16)
            cardLockedBg = rounded(0x14FFFFFF, dp(1), 0x40FFFFFF, 16)
            cardOpenBg = rounded(white, dp(2), white, 16)
        }

        column.alpha = 0f
        column.animate().alpha(1f).setDuration(250).setInterpolator(decelerate).start()
        setContentView(root)
    }

    // ---------- окно «О приложении» ----------

    private fun showAbout() {
        val box = dialogShell("О приложении")

        val info = TextView(this)
        info.text = "Игра-кроссворд для Android\n\nАвтор и разработчик: Sopin\nВерсия 1.0.0\n\n© 2026 Sopin. Все права защищены."
        info.textSize = 15f
        info.setTextColor(0x8A000000.toInt())
        box.addView(info, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(14) })

        AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton("Закрыть", null)
            .show()
    }

    private fun animateCoinsTo(target: Int) {
        // прошлый аниматор отменяем — иначе два сразу дерутся за один TextView
        coinAnim?.cancel()
        val from = shownCoins
        coinAnim = ValueAnimator.ofInt(from, target).apply {
            duration = max(200, (kotlin.math.abs(target - from) * 12L).toLong()).coerceAtMost(900)
            addUpdateListener { a ->
                shownCoins = a.animatedValue as Int
                coinCount?.text = shownCoins.toString()
            }
            start()
        }
    }

    private class CellViews(val num: TextView, val name: TextView, val stars: TextView) {
        var index = -1
        var animated = false
    }

    private inner class LevelsAdapter : BaseAdapter() {
        override fun getCount(): Int = Levels.TOTAL
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val card = (convertView as? LinearLayout) ?: levelCell()
            bindCell(card.tag as CellViews, position)
            return card
        }
    }

    private fun levelCell(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER

        val num = TextView(this)
        num.textSize = 26f
        num.setTypeface(null, Typeface.BOLD)
        num.gravity = Gravity.CENTER

        val name = TextView(this)
        name.textSize = 11f
        name.gravity = Gravity.CENTER

        val stars = TextView(this)
        stars.textSize = 11f
        stars.gravity = Gravity.CENTER

        c.addView(num)
        c.addView(name)
        c.addView(stars)
        val views = CellViews(num, name, stars)
        c.tag = views
        c.setOnClickListener { v ->
            pop(v)
            val idx = (v.tag as CellViews).index
            if (idx < 0 || !unlocked(idx)) {
                play(sWrong)
                shake(v)
            } else {
                play(sTap)
                showGame(idx)
            }
        }
        return c
    }

    private fun bindCell(v: CellViews, index: Int) {
        v.index = index
        val c = v.num.parent as LinearLayout
        val locked = !unlocked(index)
        val done = isDone(index)
        v.num.text = if (locked) "🔒" else (index + 1).toString()
        v.name.text = Levels.baseName(index)
        when {
            done -> {
                c.background = cardDoneBg
                v.num.setTextColor(white)
                v.name.setTextColor(0xCCFFFFFF.toInt())
                v.stars.text = "★ ${starsOf(index)}"
                v.stars.setTextColor(yellow)
            }
            locked -> {
                c.background = cardLockedBg
                v.num.setTextColor(0x66FFFFFF.toInt())
                v.name.setTextColor(0x55FFFFFF.toInt())
                v.stars.text = ""
            }
            else -> {
                c.background = cardOpenBg
                v.num.setTextColor(cellText)
                v.name.setTextColor(cellText)
                v.stars.text = ""
            }
        }
        if (!v.animated) {
            v.animated = true
            appear(c, (index % 9) * 40L)
        }
    }

    // ---------- магазин тем ----------

    private fun showShop() {
        screen = Screen.SHOP
        clearSway()
        removeConfetti()
        dismissReward()
        stopBlitzTimer()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = FrameLayout(this)
        root.background = gradient()
        addDecor(root)

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(20), dp(16), dp(20), dp(12))
        root.addView(column, FrameLayout.LayoutParams(match, match))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val back = label("←", 22f, white, bold = true)
        back.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(1), 0x66FFFFFF)
        back.setPadding(dp(14), dp(6), dp(14), dp(6))
        back.setOnClickListener { pop(back); play(sTap); showMenu() }
        top.addView(back)
        top.addView(label("Магазин тем", 22f, bold = true),
            LinearLayout.LayoutParams(0, wrap, 1f).also { it.marginStart = dp(12) })
        top.addView(label("🪙 $coins", 18f, yellow, bold = true))
        column.addView(top)
        appear(top, 0)

        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL

        for (i in themes.indices) {
            val t = themes[i]
            // специальная тема принадлежит игроку, когда выполнено условие-цель
            val goldEarned = doneCache.size >= GOLD_GOAL
            val isOwned = if (t.special) goldEarned else i.toString() in owned
            val isActive = i == themeIdx
            val canBuy = !t.special && coins >= t.price

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.background = if (isActive) rounded(0x30FFFFFF, dp(2), mint, 16)
            else rounded(0x1FFFFFFF, dp(1), 0x40FFFFFF, 16)
            row.setPadding(dp(12), dp(10), dp(12), dp(10))

            // превью кэшируется в самой теме — создаётся один раз
            if (t.preview == null) {
                t.preview = glassBg(t.top, t.bottom, 12)
            }
            val preview = View(this)
            preview.background = t.preview
            preview.elevation = dp(4).toFloat()
            row.addView(preview, LinearLayout.LayoutParams(dp(64), dp(48)))

            val texts = LinearLayout(this)
            texts.orientation = LinearLayout.VERTICAL
            val nameTv = label(t.name, 17f, white, bold = true)
            nameTv.gravity = Gravity.START
            val status = when {
                isActive -> "Выбрана"
                isOwned -> if (t.special) "Получена! 🏅" else "Нажмите, чтобы выбрать"
                t.special -> "Награда за $GOLD_GOAL уровней"
                else -> "🪙 ${t.price}"
            }
            val statusTv = label(status, 13f, when {
                isActive -> mint
                isOwned -> 0xB3FFFFFF.toInt()
                canBuy -> yellow
                else -> red
            })
            statusTv.gravity = Gravity.START
            texts.addView(nameTv)
            texts.addView(statusTv, LinearLayout.LayoutParams(wrap, wrap).also { it.topMargin = dp(2) })
            val tp = LinearLayout.LayoutParams(0, wrap, 1f)
            tp.marginStart = dp(14)
            row.addView(texts, tp)

            row.setOnClickListener {
                pop(row)
                when {
                    isActive -> { }
                    isOwned -> {
                        themeIdx = i
                        prefs.edit().putInt("theme", i).apply()
                        applyTheme()
                        play(sTap)
                        showShop()
                    }
                    t.special -> {
                        play(sWrong)
                        shake(row)
                        Toast.makeText(this, "Золотая тема — награда за $GOLD_GOAL пройденных уровней", Toast.LENGTH_LONG).show()
                    }
                    coins >= t.price -> {
                        coins -= t.price
                        owned.add(i.toString())
                        themeIdx = i
                        prefs.edit()
                            .putInt("coins", coins)
                            .putStringSet("owned", HashSet(owned))  // копия: мутируемый набор не передаём
                            .putInt("theme", i)
                            .apply()
                        applyTheme()
                        play(sCoin)
                        showShop()
                    }
                    else -> {
                        play(sWrong)
                        shake(row)
                        Toast.makeText(this, "Не хватает ${t.price - coins} монет", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            list.addView(row, LinearLayout.LayoutParams(match, wrap).also {
                it.topMargin = if (i == 0) dp(12) else dp(8)
            })
            appear(row, 100L + i * 60L)
        }

        val scroll = ScrollView(this)
        scroll.addView(list)
        column.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))

        column.alpha = 0f
        column.animate().alpha(1f).setDuration(250).setInterpolator(decelerate).start()
        setContentView(root)
    }

    // ---------- игровой экран ----------

    // blitzMode — раунд на время; daily — челлендж дня с наградой ×2
    private fun showGame(index: Int, blitzMode: Boolean = false, daily: Boolean = false) {
        if (!blitzMode) stopBlitzTimer()
        screen = if (blitzMode) Screen.BLITZ else Screen.GAME
        dismissReward()
        gameSession++
        levelIndex = index
        level = Levels.generate(index)
        blitz = blitzMode
        dailyChallenge = daily
        mistakes = 0
        hintsUsed = 0
        currentLen = 0
        cells.clear(); tiles.clear()
        found.clear()
        if (!blitzMode && !daily) {
            // запоминаем уровень для кнопки «Продолжить»
            prefs.edit().putInt("last", index).apply()
            // восстановление: если это тот же уровень, что был начат,
            // возвращаем найденные слова, ошибки и подсказки
            if (prefs.getInt("sav_idx", -1) == index) {
                found.addAll(prefs.getStringSet("sav_found", emptySet()) ?: emptySet())
                mistakes = prefs.getInt("sav_mist", 0)
                hintsUsed = prefs.getInt("sav_hints", 0)
            }
        }
        // в игре экран не гаснет, чтобы не терять ход на середине слова
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (cellEmptyBg == null) {
            cellEmptyBg = glassBg(0x2EFFFFFF, 0x18FFFFFF, 10)
            cellFoundBg = glassBg(white, c("#E7ECF6"), 10)
            // стеклянная плитка: свет сверху, насыщенный низ — эффект объёма
            tileBg = glassBg(white, c("#DDE3F0"), 36)
        }

        val root = FrameLayout(this)
        root.background = gradient()
        addDecor(root)
        gameRoot = root

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(12), dp(12), dp(12), dp(12))
        root.addView(column, FrameLayout.LayoutParams(match, match))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(circleButton("←") { showMenu() })
        val title = when {
            blitzMode -> label("На время • ${level.base}", 20f, bold = true)
            daily -> label("Челлендж • ${level.base}", 20f, bold = true)
            else -> label("Уровень ${index + 1} • ${level.base}", 20f, bold = true)
        }
        top.addView(title, LinearLayout.LayoutParams(0, wrap, 1f).also { it.marginStart = dp(10) })
        if (blitzMode) {
            // вместо подсказки — таймер
            timeView = label("⏱ $BLITZ_SECONDS", 20f, yellow, bold = true)
            timeView?.background = glassBg(0x3DFFFFFF, 0x1FFFFFFF, 20, dp(2), yellow)
            timeView?.setPadding(dp(14), dp(6), dp(14), dp(6))
            top.addView(timeView)
        } else {
            top.addView(circleButton("💡") { useHint() })
        }
        column.addView(top)
        appear(top, 0)

        progressView = label(
            if (blitzMode) "Счёт: 0" else "Найдено ${found.size} из ${level.words.size}",
            16f, 0xCCFFFFFF.toInt()
        )
        column.addView(progressView, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(6) })

        var maxRow = 0; var maxCol = 0
        for (w in level.words) {
            if (w.horizontal) {
                maxCol = maxOf(maxCol, w.col + w.text.length - 1)
                maxRow = maxOf(maxRow, w.row)
            } else {
                maxRow = maxOf(maxRow, w.row + w.text.length - 1)
                maxCol = maxOf(maxCol, w.col)
            }
        }
        grid = GridLayout(this)
        grid.rowCount = maxRow + 1
        grid.columnCount = maxCol + 1
        val gridWrap = FrameLayout(this)
        gridWrap.addView(grid, FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER))
        column.addView(gridWrap, LinearLayout.LayoutParams(match, 0, 1f))

        currentView = label("", 30f, bold = true)
        currentView.minHeight = dp(50)
        currentView.setShadowLayer(dp(3).toFloat(), 0f, dp(4).toFloat(), 0x4D000000)
        column.addView(currentView)

        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        controls.addView(controlButton(IconType.SHUFFLE, "Перемешать буквы") { shuffleLetters() },
            rowParams())
        controls.addView(controlButton(IconType.BACKSPACE, "Удалить букву") { deleteLast() },
            rowParams())
        controls.addView(controlButton(IconType.CHECK, "Подтвердить") { submit() },
            rowParams())
        column.addView(controls)

        wheel = FrameLayout(this)
        // колесо стало выше: крупнее плитки и больше размах
        column.addView(wheel, LinearLayout.LayoutParams(match, dp(290)))

        val screenW = resources.displayMetrics.widthPixels - dp(28)
        val cellSize = min(dp(48), screenW / (maxCol + 1))
        val margin = dp(3)
        for (w in level.words) {
            for (i in w.text.indices) {
                val r = if (w.horizontal) w.row else w.row + i
                val c = if (w.horizontal) w.col + i else w.col
                val key = cellKey(r, c)
                if (cells.containsKey(key)) continue
                val tv = label("", 18f, white, bold = true)
                // буква масштабируется под клетку: ~52% её стороны
                tv.textSize = cellSize / density * 0.52f
                tv.background = cellEmptyBg
                val p = GridLayout.LayoutParams(GridLayout.spec(r), GridLayout.spec(c))
                p.width = cellSize
                p.height = cellSize
                p.setMargins(margin, margin, margin, margin)
                grid.addView(tv, p)
                cells[key] = tv
                appear(tv, 80L + ((r * 7 + c) % 16) * 30L)
            }
        }

        // возвращаем найденные слова из сохранения — сразу видно состояние
        if (!blitzMode && !daily && found.isNotEmpty()) {
            for (w in level.words) {
                if (w.text in found) revealPlain(w)
            }
        }

        val tileSize = dp(72)
        for ((i, ch) in level.letters.withIndex()) {
            val t = label(ch.toString(), 30f, cellText, bold = true)
            // мягкая тень под буквой — плитка выглядит объёмной
            t.setShadowLayer(dp(2).toFloat(), 0f, dp(3).toFloat(), 0x33000000)
            t.tag = ch.toString()
            t.background = tileBg
            t.elevation = dp(8).toFloat()
            // плитки влетают с лёгким наклоном в 3D — объёмный вход
            t.rotationX = -22f
            val captured = i
            t.setOnClickListener { onTile(captured) }
            wheel.addView(t, FrameLayout.LayoutParams(tileSize, tileSize, Gravity.CENTER))
            tiles.add(t)
            t.scaleX = 0f; t.scaleY = 0f
            animateLayered(t) {
                scaleX(1f).scaleY(1f).rotationX(0f)
                    .setStartDelay(150L + i * 45L).setDuration(360)
                    .setInterpolator(tilePopInterp)
            }
        }
        wheel.post {
            layoutTiles()
            startSway()
        }

        // таймер запускается один раз на весь забег: уровни сменяются внутри него
        if (blitzMode && !blitzRunning) {
            blitzRunning = true
            startBlitzTimer()
        }

        column.alpha = 0f
        column.animate().alpha(1f).setDuration(220).setInterpolator(decelerate).start()
        setContentView(root)
    }

    private fun rowParams(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(dp(60), dp(60)).also { it.setMargins(dp(9), 0, dp(9), 0) }

    private fun circleButton(text: String, onClick: () -> Unit): TextView {
        val t = label(text, 22f, topC, bold = true)
        t.background = glassBg(white, c("#DDE3F0"), 20)
        t.setPadding(dp(18), dp(10), dp(18), dp(10))
        t.elevation = dp(6).toFloat()
        t.setOnClickListener { pop(t); onClick() }
        return t
    }

    private fun controlButton(type: IconType, desc: String, onClick: () -> Unit): View {
        val b = IconButton(this)
        b.type = type
        val isCheck = type == IconType.CHECK
        b.iconColor = if (isCheck) white else topC
        // стеклянная поверхность + неоновая обводка; у «Подтвердить» — мятное свечение
        b.background = if (isCheck) glassBg(mint, mintDark, 30, dp(2), 0x80FFFFFF.toInt())
        else glassBg(white, c("#DDE3F0"), 30, dp(1), 0x66FFFFFF)
        b.contentDescription = desc
        b.elevation = dp(8).toFloat()
        b.setOnClickListener { pop(b); onClick() }
        return b
    }

    // Нарисованные кодом иконки: сначала тень-оттиск чуть ниже, потом сам значок.
    // Пара слоёв даёт вдавленный объём, читается на любом разрешении.
    private inner class IconButton(context: Context) : View(context) {
        var type = IconType.CHECK
        var iconColor = Color.WHITE
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val sp = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val m = min(width, height).toFloat()
            p.color = iconColor
            p.strokeWidth = m * 0.06f
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            sp.set(p)
            sp.color = 0x40000000
            canvas.save()
            canvas.translate(0f, m * 0.035f)
            drawIcon(canvas, sp)
            canvas.restore()
            drawIcon(canvas, p)
        }

        private fun drawIcon(canvas: Canvas, p: Paint) {
            val w = width.toFloat()
            val h = height.toFloat()
            path.reset()
            when (type) {
                IconType.CHECK -> {
                    p.style = Paint.Style.STROKE
                    path.moveTo(w * 0.24f, h * 0.54f)
                    path.lineTo(w * 0.42f, h * 0.72f)
                    path.lineTo(w * 0.78f, h * 0.30f)
                    canvas.drawPath(path, p)
                }
                IconType.BACKSPACE -> {
                    p.style = Paint.Style.STROKE
                    path.moveTo(w * 0.42f, h * 0.26f)
                    path.lineTo(w * 0.84f, h * 0.26f)
                    path.lineTo(w * 0.84f, h * 0.74f)
                    path.lineTo(w * 0.42f, h * 0.74f)
                    path.close()
                    path.moveTo(w * 0.42f, h * 0.26f)
                    path.lineTo(w * 0.16f, h * 0.50f)
                    path.lineTo(w * 0.42f, h * 0.74f)
                    canvas.drawPath(path, p)
                    path.reset()
                    path.moveTo(w * 0.56f, h * 0.40f)
                    path.lineTo(w * 0.70f, h * 0.60f)
                    path.moveTo(w * 0.70f, h * 0.40f)
                    path.lineTo(w * 0.56f, h * 0.60f)
                    canvas.drawPath(path, p)
                }
                IconType.SHUFFLE -> {
                    p.style = Paint.Style.STROKE
                    path.moveTo(w * 0.14f, h * 0.32f)
                    path.quadTo(w * 0.50f, h * 0.18f, w * 0.78f, h * 0.62f)
                    canvas.drawPath(path, p)
                    path.reset()
                    path.moveTo(w * 0.14f, h * 0.68f)
                    path.quadTo(w * 0.50f, h * 0.82f, w * 0.78f, h * 0.38f)
                    canvas.drawPath(path, p)
                    p.style = Paint.Style.FILL
                    arrow(canvas, w * 0.78f, h * 0.62f, 0.534f, 0.840f)
                    arrow(canvas, w * 0.78f, h * 0.38f, 0.534f, -0.840f)
                }
            }
        }

        private fun arrow(canvas: Canvas, ex: Float, ey: Float, dx: Float, dy: Float) {
            val m = min(width, height).toFloat()
            val len = m * 0.16f
            val px = -dy; val py = dx
            path.reset()
            path.moveTo(ex + dx * len, ey + dy * len)
            path.lineTo(ex + px * len * 0.42f, ey + py * len * 0.42f)
            path.lineTo(ex - px * len * 0.42f, ey - py * len * 0.42f)
            path.close()
            canvas.drawPath(path, p)
        }
    }

    private fun layoutTiles() {
        val n = tiles.size
        if (n == 0 || wheel.width == 0) return
        // плитка крупнее, значит радиус круга считаем с её половиной
        val radius = min(wheel.width, wheel.height) / 2.0 - dp(46)
        for (i in 0 until n) {
            val angle = 2 * Math.PI * i / n - Math.PI / 2
            animateLayered(tiles[i]) {
                translationX((radius * cos(angle)).toFloat())
                translationY((radius * sin(angle)).toFloat())
                setDuration(320)
                setInterpolator(tileInterp)
            }
        }
    }

    private fun startSway() {
        sway?.cancel()
        sway = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
            duration = 4200
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { a ->
                val t = a.animatedValue as Float
                for (i in tiles.indices) {
                    tiles[i].rotation = (3.5 * sin(t + i * 0.85)).toFloat()
                }
            }
            start()
        }
    }

    private fun pushCurrent(i: Int) {
        if (currentLen == current.size) {
            current = current.copyOf(current.size * 2)
        }
        current[currentLen++] = i
    }

    private fun onTile(idx: Int) {
        val t = tiles[idx]
        if (!t.isEnabled) return
        t.isEnabled = false
        t.alpha = 0.25f
        pop(t)
        pop(currentView)
        play(sTap)
        pushCurrent(idx)
        currentView.text = buildCurrent()
    }

    private fun deleteLast() {
        if (currentLen == 0) return
        val idx = current[currentLen - 1]
        currentLen--
        val t = tiles[idx]
        t.isEnabled = true
        t.alpha = 1f
        currentView.text = buildCurrent()
    }

    private fun shuffleLetters() {
        shuffleIdx.clear()
        for (i in tiles.indices) if (tiles[i].isEnabled) shuffleIdx.add(i)
        if (shuffleIdx.size < 2) return
        val letters = Array(shuffleIdx.size) { tiles[shuffleIdx[it]].tag as String }
        letters.shuffle()
        for (k in letters.indices) {
            val t = tiles[shuffleIdx[k]]
            t.tag = letters[k]
            t.text = letters[k]
        }
        layoutTiles()
    }

    private fun buildCurrent(): String {
        wordBuilder.setLength(0)
        for (k in 0 until currentLen) wordBuilder.append(tiles[current[k]].tag as String)
        return wordBuilder.toString()
    }

    private fun submit() {
        val word = buildCurrent()
        if (word.isEmpty()) return
        val match = level.words.firstOrNull { it.text == word && it.text !in found }
        if (match == null) {
            mistakes++
            play(sWrong)
            buzz(40)
            shake(currentView)
            currentView.setTextColor(red)
            currentView.postDelayed({ currentView.setTextColor(white) }, 450)
            return
        }
        found.add(word)
        play(sWord)
        buzz(18)
        if (blitz) {
            blitzScore++
            progressView.text = "Счёт: $blitzScore"
            pop(progressView)
            prefs.edit().putInt("wordsTotal", prefs.getInt("wordsTotal", 0) + 1).apply()
        } else if (dailyChallenge) {
            // челлендж не пишет прогресс уровня — только счётчик слов
            prefs.edit().putInt("wordsTotal", prefs.getInt("wordsTotal", 0) + 1).apply()
        } else {
            saveProgress()
        }
        reveal(match)
        clearCurrent()
        if (found.size == level.words.size) {
            if (blitz) {
                // бонус за собранный уровень целиком, дальше — новый уровень без паузы
                blitzScore += 5
                progressView.text = "Счёт: $blitzScore"
                Toast.makeText(this, "Уровень пройден! +5", Toast.LENGTH_SHORT).show()
                showGame((0 until Levels.TOTAL).random(), true)
            } else {
                levelComplete()
            }
        }
    }

    private fun reveal(w: W) {
        for (i in w.text.indices) {
            val r = if (w.horizontal) w.row else w.row + i
            val c = if (w.horizontal) w.col + i else w.col
            val cell = cells[cellKey(r, c)] ?: continue
            cell.text = w.text[i].toString()
            cell.background = cellFoundBg
            cell.setTextColor(cellText)
            cell.elevation = dp(3).toFloat()
            // клетка стартует маленькой и с наклоном — объёмное разворачивание
            cell.scaleX = 0.3f
            cell.scaleY = 0.3f
            cell.rotationX = -20f
            animateLayered(cell) {
                scaleX(1f).scaleY(1f).rotationX(0f)
                setStartDelay(i * 45L)
                setDuration(220)
                setInterpolator(revealInterp)
            }
        }
        progressView.text = if (blitz) "Счёт: $blitzScore"
        else "Найдено ${found.size} из ${level.words.size}"
        pop(progressView)
    }

    // восстановление без анимации: сетка сразу в сохранённом состоянии
    private fun revealPlain(w: W) {
        for (i in w.text.indices) {
            val r = if (w.horizontal) w.row else w.row + i
            val c = if (w.horizontal) w.col + i else w.col
            val cell = cells[cellKey(r, c)] ?: continue
            cell.text = w.text[i].toString()
            cell.background = cellFoundBg
            cell.setTextColor(cellText)
            cell.elevation = dp(3).toFloat()
        }
    }

    private fun clearCurrent() {
        for (k in 0 until currentLen) {
            val t = tiles[current[k]]
            t.isEnabled = true
            t.alpha = 1f
        }
        currentLen = 0
        currentView.text = ""
    }

    private fun useHint() {
        if (coins < HINT_COST) {
            play(sWrong)
            Toast.makeText(this, "Нужно $HINT_COST монет — их дают за уровни", Toast.LENGTH_SHORT).show()
            return
        }
        val n = level.words.size
        val start = (0 until n).random()
        for (off in 0 until n) {
            val w = level.words[(start + off) % n]
            if (w.text in found) continue
            for (i in w.text.indices) {
                val r = if (w.horizontal) w.row else w.row + i
                val c = if (w.horizontal) w.col + i else w.col
                val cell = cells[cellKey(r, c)] ?: continue
                if (cell.text.isNotEmpty()) continue
                cell.text = w.text[i].toString()
                cell.setTextColor(yellow)
                shake(cell)
                play(sTap)
                hintsUsed++
                coins -= HINT_COST
                prefs.edit()
                    .putInt("coins", coins)
                    .putInt("hintsTotal", prefs.getInt("hintsTotal", 0) + 1)
                    .apply()
                if (!dailyChallenge) saveProgress()
                return
            }
        }
        shake(currentView)
    }

    private fun levelComplete() {
        val stars = when {
            mistakes == 0 && hintsUsed == 0 -> 3
            mistakes == 0 || hintsUsed == 0 -> 2
            else -> 1
        }
        var earned = level.words.size * 10
        if (mistakes == 0) earned += 20
        if (hintsUsed == 0) earned += 15
        earned += stars * 5
        if (dailyChallenge) earned *= 2

        val ed = prefs.edit()
        if (dailyChallenge) {
            // челлендж выполнен — отмечаем день, кампанию не трогаем
            ed.putString("chalDay", todayStr())
        } else {
            val bestStars = max(starsOf(levelIndex), stars)
            markDone(levelIndex)
            starsCache[levelIndex] = bestStars
            ed.putStringSet("done", HashSet(doneCache))
                .putInt("s_$levelIndex", bestStars)
                .putInt("sav_idx", -1)
        }
        ed.putInt("coins", coins).apply()

        // в следующий раз меню откроется на следующем уровне
        if (!dailyChallenge) scrollToIndex = levelIndex + 1

        clearSway()

        val root = gameRoot
        val session = gameSession
        if (confetti == null && root != null) {
            confetti = ConfettiView().also { root.addView(it, FrameLayout.LayoutParams(match, match)) }
        }
        confetti?.burst()
        play(sWin)

        // награда показывается, только если пользователь остался на этом же экране игры
        root?.postDelayed({
            if (session == gameSession && screen == Screen.GAME) showReward(stars, earned)
        }, 750)
    }

    private fun showReward(stars: Int, earned: Int) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.setPadding(dp(24), dp(24), dp(24), dp(8))

        val title = label("Уровень пройден!", 22f, white, bold = true)
        box.addView(title)

        val starsRow = LinearLayout(this)
        starsRow.gravity = Gravity.CENTER
        for (i in 0..2) {
            val star = label("★", 34f, if (i < stars) yellow else 0x33FFFFFF.toInt(), bold = true)
            val sp = LinearLayout.LayoutParams(wrap, wrap)
            sp.setMargins(dp(6), dp(12), dp(6), dp(12))
            starsRow.addView(star, sp)
            star.alpha = 0f
            star.scaleX = 0.2f; star.scaleY = 0.2f
            star.rotationY = -40f
            animateLayered(star) {
                alpha(1f).scaleX(1f).scaleY(1f).rotationY(0f)
                    .setStartDelay(200L + i * 180L).setDuration(380)
                    .setInterpolator(starInterp)
            }
        }
        box.addView(starsRow)

        val coinView = label("🪙 +0", 24f, yellow, bold = true)
        box.addView(coinView)
        coinView.alpha = 0f
        animateLayered(coinView) { alpha(1f).setStartDelay(700).setDuration(250) }
        ValueAnimator.ofInt(0, earned).apply {
            startDelay = 700
            duration = 900
            addUpdateListener { a -> coinView.text = "🪙 +${a.animatedValue as Int}" }
            start()
        }

        val msg = label(
            if (dailyChallenge) "Челлендж выполнен! Награда ×2 🎯"
            else "Следующий уровень ждёт!",
            14f, 0xB3FFFFFF.toInt()
        )
        msg.alpha = 0f
        box.addView(msg, LinearLayout.LayoutParams(match, wrap).also { it.topMargin = dp(10) })
        animateLayered(msg) { alpha(1f).setStartDelay(850).setDuration(250) }

        val dialog = if (dailyChallenge) {
            AlertDialog.Builder(this)
                .setView(box)
                .setPositiveButton("В меню") { _, _ ->
                    rewardDialog = null
                    removeConfetti()
                    showMenu()
                }
                .setCancelable(false)
                .show()
        } else {
            AlertDialog.Builder(this)
                .setView(box)
                .setPositiveButton("Дальше") { _, _ ->
                    rewardDialog = null
                    removeConfetti()
                    showGame(min(levelIndex + 1, Levels.TOTAL - 1))
                }
                .setNegativeButton("В меню") { _, _ ->
                    rewardDialog = null
                    removeConfetti()
                    showMenu()
                }
                .setCancelable(false)
                .show()
        }
        rewardDialog = dialog
        dialog.window?.decorView?.alpha = 0f
        dialog.window?.decorView?.animate()?.alpha(1f)?.setDuration(250)?.start()
    }

    // ---------- живой фон: искры-звёзды и светящиеся сферы ----------

    private class Orb {
        var x = 0f; var y = 0f; var r = 0f
        var vx = 0f; var vy = 0f
        var alpha = 0
    }

    private class SparkStar {
        var x = 0f; var y = 0f; var size = 0f
        var vx = 0f; var vy = 0f
        var phase = 0f; var speed = 0f
        var depth = 0f
    }

    // фоновая сцена: четырёхлучевые звёзды с ореолом и ядром, параллакс по глубине,
    // позади — крупные светящиеся сферы. Всё в режиме ~30 кадров в секунду.
    private inner class DepthScene : View(this@MainActivity) {
        private val stars = ArrayList<SparkStar>(46)
        private val orbs = ArrayList<Orb>(6)
        private var inited = false
        private var tick = 0
        private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val starPath = Path()
        private val shaders = HashMap<Int, RadialGradient>()

        private fun glowShader(r: Int): RadialGradient =
            shaders.getOrPut(r) {
                RadialGradient(0f, 0f, r.toFloat(),
                    intArrayOf(0x66FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP)
            }

        override fun onDraw(canvas: Canvas) {
            // ~30 кадров в секунду: пропускаем каждый второй кадр —
            // картинка не меняется на глаз, а нагрузка и расход заряда вдвое меньше
            tick++
            if (tick % 2 == 1) {
                postInvalidateOnAnimation()
                return
            }
            if (!inited) {
                inited = true
                val rnd = java.util.Random(2026L)
                val w = width.coerceAtLeast(1).toFloat()
                val h = height.coerceAtLeast(1).toFloat()
                for (i in 0 until 46) {
                    val s = SparkStar()
                    // глубина: 0.25 — далеко, 1.0 — близко; задаёт размер и скорость
                    s.depth = 0.25f + rnd.nextFloat() * 0.75f
                    s.x = rnd.nextFloat() * w
                    s.y = rnd.nextFloat() * h
                    s.size = dp(2) + s.depth * dp(5)
                    s.vx = (rnd.nextFloat() - 0.5f) * dp(4) * s.depth
                    s.vy = (-dp(2) - rnd.nextFloat() * dp(8)) * s.depth
                    s.phase = rnd.nextFloat() * 6.28f
                    s.speed = 0.8f + rnd.nextFloat() * 1.6f
                    stars.add(s)
                }
                for (i in 0 until 6) {
                    val o = Orb()
                    o.r = dp(60 + rnd.nextInt(90)).toFloat()
                    o.x = rnd.nextFloat() * w
                    o.y = rnd.nextFloat() * h
                    o.vx = (rnd.nextFloat() - 0.5f) * dp(5)
                    o.vy = -dp(2) - rnd.nextFloat() * dp(5)
                    o.alpha = 40 + rnd.nextInt(40)
                    orbs.add(o)
                }
            }
            val t = System.nanoTime() / 1_000_000_000f

            // светящиеся сферы на заднем плане
            for (o in orbs) {
                o.x += o.vx * 0.033f
                o.y += o.vy * 0.033f
                if (o.y < -o.r) {
                    o.y = height + o.r
                    o.x = Math.random().toFloat() * width
                }
                if (o.x < -o.r) o.x = width + o.r
                if (o.x > width + o.r) o.x = -o.r
                orbPaint.shader = glowShader(o.r.toInt())
                orbPaint.alpha = o.alpha
                canvas.save()
                canvas.translate(o.x, o.y)
                canvas.drawCircle(0f, 0f, o.r, orbPaint)
                canvas.restore()
            }

            // звёзды: ореол → сияние из четырёх лучей → яркое ядро
            for (s in stars) {
                s.x += s.vx * 0.033f
                s.y += s.vy * 0.033f
                if (s.y < -s.size * 2f) {
                    s.y = height + s.size
                    s.x = Math.random().toFloat() * width
                }
                if (s.x < -s.size * 2f) s.x = width + s.size
                if (s.x > width + s.size * 2f) s.x = -s.size
                // мерцание: у каждой звезды своя частота и фаза
                val tw = 0.40f + 0.60f * (0.5f + 0.5f * sin(t * s.speed + s.phase))

                // ореол-свечение вокруг звезды
                val gr = (s.size * 3.2f).toInt().coerceAtLeast(6)
                glowPaint.shader = glowShader(gr)
                glowPaint.alpha = (tw * 80).toInt()
                canvas.save()
                canvas.translate(s.x, s.y)
                canvas.drawCircle(0f, 0f, gr.toFloat(), glowPaint)
                canvas.restore()

                // четырёхлучевое сияние
                starPaint.color = Color.WHITE
                starPaint.alpha = (tw * 255).toInt()
                drawSparkle(canvas, s.x, s.y, s.size * (0.8f + 0.4f * tw))

                // яркое ядро в центре
                corePaint.color = Color.WHITE
                corePaint.alpha = ((0.55f + 0.45f * tw) * 255).toInt()
                canvas.drawCircle(s.x, s.y, s.size * 0.42f, corePaint)
            }
            postInvalidateOnAnimation()
        }

        // рисует четырёхлучевую звезду: длинные лучи по вертикали и горизонтали,
        // сужающиеся к центру — как искра
        private fun drawSparkle(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val k = 0.22f
            starPath.reset()
            starPath.moveTo(cx, cy - r)
            starPath.lineTo(cx + r * k, cy - r * k)
            starPath.lineTo(cx + r, cy)
            starPath.lineTo(cx + r * k, cy + r * k)
            starPath.lineTo(cx, cy + r)
            starPath.lineTo(cx - r * k, cy + r * k)
            starPath.lineTo(cx - r, cy)
            starPath.lineTo(cx - r * k, cy - r * k)
            starPath.close()
            canvas.drawPath(starPath, starPaint)
        }
    }

    // ---------- конфетти ----------

    private class Particle {
        var x = 0f; var y = 0f
        var vx = 0f; var vy = 0f
        var rot = 0f; var vrot = 0f
        var size = 0f
        var color = 0
        var life = 0f
        var square = true
    }

    private inner class ConfettiView : View(this@MainActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val particles = ArrayList<Particle>(120)
        private var gravity = 0f
        private var drag = 0.985f
        private var lastNanos = 0L

        fun burst() {
            val dm = resources.displayMetrics
            gravity = dp(1100).toFloat()
            drag = 0.985f
            particles.clear()
            val rnd = java.util.Random()
            val palette = intArrayOf(0xA78BFA.toInt(), yellow, mint, pink, white)
            // два залпа из нижних углов — смотрится живее одного взрыва из центра
            val origins = listOf(
                Pair(dp(30).toFloat(), dm.heightPixels * 0.75f),
                Pair((dm.widthPixels - dp(30)).toFloat(), dm.heightPixels * 0.75f)
            )
            for (i in 0 until 110) {
                val p = Particle()
                val o = origins[i % 2]
                p.x = o.first
                p.y = o.second
                val t = rnd.nextFloat()
                val angle = (-Math.PI / 2 + (t - 0.5) * 1.6).toFloat()
                val speed = dp(600) + rnd.nextInt(dp(500))
                p.vx = cos(angle) * speed
                p.vy = sin(angle) * speed
                p.size = dp(4 + rnd.nextInt(5)).toFloat()
                p.color = palette[rnd.nextInt(palette.size)]
                p.rot = rnd.nextFloat() * 360f
                p.vrot = (rnd.nextInt(720) - 360).toFloat()
                p.life = 1.6f + rnd.nextFloat() * 0.7f
                p.square = i % 2 == 0
                particles.add(p)
            }
            lastNanos = 0L
            postInvalidateOnAnimation()
        }

        fun stop() {
            particles.clear()
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val now = System.nanoTime()
            // шаг реального времени: одинаковое движение на 60 и 120 Гц
            val dt = if (lastNanos == 0L) 0.016f
            else ((now - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
            lastNanos = now

            var alive = false
            // отработавшие частицы убираем сразу — к концу анимации список пустеет сам
            var i = 0
            while (i < particles.size) {
                val p = particles[i]
                if (p.life <= 0f) {
                    particles.removeAt(i)
                    continue
                }
                alive = true
                p.vy += gravity * dt
                p.vx *= drag
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.rot += p.vrot * dt
                p.life -= dt
                paint.color = p.color
                paint.alpha = (p.life.coerceIn(0f, 1f) * 255).toInt()
                if (p.square) {
                    canvas.save()
                    canvas.rotate(p.rot, p.x, p.y)
                    canvas.drawRect(p.x - p.size, p.y - p.size, p.x + p.size, p.y + p.size, paint)
                    canvas.restore()
                } else {
                    canvas.drawCircle(p.x, p.y, p.size, paint)
                }
                i++
            }
            if (alive) {
                postInvalidateOnAnimation()
            } else {
                particles.clear()
                (parent as? ViewGroup)?.removeView(this)
                confetti = null
            }
        }
    }
}
