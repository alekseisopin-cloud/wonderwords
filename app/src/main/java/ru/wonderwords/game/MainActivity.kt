package ru.wonderwords.game

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Bundle
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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

    private enum class Screen { MENU, SHOP, GAME }
    private enum class IconType { SHUFFLE, BACKSPACE, CHECK }

    private class ThemeDef(val name: String, val price: Int, val top: Int, val bottom: Int, val cellText: Int) {
        var preview: GradientDrawable? = null
    }

    private val themes = listOf(
        ThemeDef("Индиго", 0, c("#1E1B4B"), c("#7C3AED"), c("#312E81")),
        ThemeDef("Океан", 150, c("#0C4A6E"), c("#0EA5E9"), c("#082F49")),
        ThemeDef("Лес", 150, c("#064E3B"), c("#10B981"), c("#064E3B")),
        ThemeDef("Закат", 250, c("#7F1D1D"), c("#F97316"), c("#7C2D12")),
        ThemeDef("Космос", 350, c("#0B1120"), c("#6D28D9"), c("#1E1B4B")),
        ThemeDef("Сакура", 400, c("#831843"), c("#F472B6"), c("#500724"))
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

    private val density: Float by lazy { resources.displayMetrics.density }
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

    private val cells = HashMap<Int, TextView>()
    private val tiles = ArrayList<TextView>()
    private var current = IntArray(16)
    private var currentLen = 0
    private val shuffleIdx = ArrayList<Int>(8)
    private val found = HashSet<String>()
    private val wordBuilder = StringBuilder(16)

    private var cellEmptyBg: GradientDrawable? = null
    private var cellFoundBg: GradientDrawable? = null
    private var tileBg: GradientDrawable? = null
    private var buttonBg: GradientDrawable? = null
    private var cardDoneBg: GradientDrawable? = null
    private var cardLockedBg: GradientDrawable? = null
    private var cardOpenBg: GradientDrawable? = null
    private var decorBigBg: GradientDrawable? = null
    private var decorSmallBg: GradientDrawable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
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
        showMenu()
    }

    override fun onDestroy() {
        sway?.cancel()
        coinAnim?.cancel()
        soundPool?.release()
        soundPool = null
        dismissReward()
        super.onDestroy()
    }

    override fun onBackPressed() {
        when (screen) {
            Screen.GAME, Screen.SHOP -> showMenu()
            Screen.MENU -> super.onBackPressed()
        }
    }

    // ---------- тема ----------

    private fun applyTheme() {
        if (themeIdx !in themes.indices) themeIdx = 0
        val t = themes[themeIdx]
        topC = t.top
        bottomC = t.bottom
        cellText = t.cellText
        cellEmptyBg = null; cellFoundBg = null; tileBg = null; buttonBg = null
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

    // Ежедневный бонус: 30 монет + 10 за каждый день серии подряд, максимум 100.
    private fun dailyBonusIfNeeded(): Boolean {
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val today = fmt.format(java.util.Date())
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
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

    // ---------- помощники ----------

    private fun dp(v: Int): Int = (v * density).toInt()

    private fun cellKey(r: Int, c: Int): Int = r * 1000 + c

    private fun gradient(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(topC, bottomC)
    )

    // вертикальный градиент со скруглением — основа «объёмных» кнопок и плиток
    private fun gradientRound(top: Int, bottom: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom))
        d.cornerRadius = dp(radius).toFloat()
        return d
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
                        v.animate().transl
