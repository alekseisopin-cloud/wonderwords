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
    private val BLITZ_SECONDS = 60

    private val density: Float by lazy { resources.displayMetrics.density }
    private val overshoot = OvershootInterpolator()
