package com.orbitalcatch.boosterlander

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.roundToInt

/**
 * A dialog has its own window. Measure it again on rotation and split-screen resize.
 * Match the game orientation for controls, and the system keyboard for text entry.
 */
internal abstract class FlightDialog(
    context: Context,
    private val maxWidthDp: Int,
    private val textEntry: Boolean = false
) : Dialog(context, android.R.style.Theme_Material_Dialog_NoActionBar) {
    protected fun setPanel(panel: View) {
        val win = checkNotNull(window)
        win.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        WindowCompat.setDecorFitsSystemWindows(win, false)
        if (textEntry) {
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        val container = object : FrameLayout(context) {
            private var turn = false
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val w = MeasureSpec.getSize(widthMeasureSpec)
                val h = MeasureSpec.getSize(heightMeasureSpec)
                setMeasuredDimension(w, h)
                turn = !textEntry && w < h
                val usableW = (w - paddingLeft - paddingRight).coerceAtLeast(1)
                val usableH = (h - paddingTop - paddingBottom).coerceAtLeast(1)
                val widthLimit = (maxWidthDp * resources.displayMetrics.density).roundToInt()
                val panelWidth = minOf(widthLimit, ((if (turn) usableH else usableW) * .94f).roundToInt())
                val panelHeight = ((if (turn) usableW else usableH) * .96f).roundToInt()
                panel.measure(MeasureSpec.makeMeasureSpec(panelWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(panelHeight, MeasureSpec.AT_MOST))
            }

            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                val x = (width + paddingLeft - paddingRight - panel.measuredWidth) / 2
                val y = (height + paddingTop - paddingBottom - panel.measuredHeight) / 2
                panel.layout(x, y, x + panel.measuredWidth, y + panel.measuredHeight)
                panel.rotation = if (turn) 90f else 0f
            }
        }
        container.setOnClickListener { cancel() }
        panel.isClickable = true
        container.addView(panel)
        setContentView(container)
        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.displayCutout() or
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            insets
        }
    }

    override fun onStart() {
        super.onStart()
        window?.let { win ->
            win.setLayout(MATCH_PARENT, MATCH_PARENT)
            WindowCompat.getInsetsController(win, win.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
            ViewCompat.requestApplyInsets(win.decorView)
        }
    }
}
