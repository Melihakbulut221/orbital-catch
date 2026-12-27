package com.orbitalcatch.boosterlander

import android.content.Context
import androidx.core.view.isNotEmpty
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.orbitalcatch.boosterlander.L.t
import kotlin.math.roundToInt

/** Stages edits in a private copy. Back and Cancel keep a suspended practice run intact. */
internal class FlightSettingsDialog(context: Context, current: FlightSettings,
                                    private val save: (FlightSettings) -> Unit) :
    FlightDialog(context, 620) {
    private val strings = context.translated()
    private var staged = current
    private val mint = 0xff67efd6.toInt()
    private val pale = 0xffc6daec.toInt()
    private val ink = 0xff06192c.toInt()
    private val scale = context.resources.displayMetrics.density
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sliders = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val mission: Button
    private var waveControl: View? = null

    private fun dp(n: Int) = (n * scale).roundToInt()
    private fun box(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(9).toFloat()
        setColor(color)
    }

    private fun row() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun LinearLayout.cell(v: View, weight: Float = 1f, height: Int = 44) =
        addView(v, LinearLayout.LayoutParams(0, if (height > 0) dp(height) else -2, weight).apply {
            if (isNotEmpty()) marginStart = dp(10)
        })
    private fun action(primary: Boolean, caption: String, click: () -> Unit) =
        Button(context, null, 0).apply {
            text = caption
            gravity = Gravity.CENTER
            textSize = 14f
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(4), 0, dp(4), 0)
            background = RippleDrawable(ColorStateList.valueOf(0x5063d9ee),
                box(if (primary) mint else 0xff173c57.toInt()), null)
            setTextColor(if (primary) ink else mint)
            setOnClickListener { click() }
        }
    private fun label(caption: String, bold: Boolean = false) = TextView(context).apply {
        text = caption
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(if (bold) Color.WHITE else pale)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        textSize = if (bold) 15f else 13f
    }

    private fun slider(title: String, steps: Int, value: Int, unit: (Int) -> String,
                       change: (Int) -> Unit): LinearLayout {
        val group = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val caption = label("")
        val control = SeekBar(context).apply {
            id = View.generateViewId()
            max = steps
            progress = value
            thumbTintList = ColorStateList.valueOf(mint)
            progressTintList = ColorStateList.valueOf(mint)
        }
        caption.labelFor = control.id
        fun update(n: Int) {
            caption.text = strings.getString(R.string.setting_value, title, unit(n))
            control.contentDescription = caption.text
        }
        update(value)
        control.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, n: Int, user: Boolean) {
                update(n)
                if (user) change(n)
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
        group.addView(caption)
        group.addView(control, LinearLayout.LayoutParams(-1, dp(42)))
        return group
    }

    private fun updateMission() {
        mission.text = strings.getString(R.string.forward_label, L.mission(staged.mission))
        waveControl?.let { group ->
            val atSea = staged.mission == 3
            group.alpha = if (atSea) 1f else .48f
            (group as LinearLayout).getChildAt(1).isEnabled = atSea
        }
    }

    private fun drawSliders() {
        sliders.removeAllViews()
        fun pair(first: View, second: View) = sliders.addView(row().apply {
            cell(first, height = 0)
            cell(second, height = 0)
        })
        pair(
            slider(t("Altitude", "İrtifa", "Altitude"), 108,
                ((staged.altitude - 120) / 10).roundToInt(), { "${120 + it * 10} m" }) {
                staged = staged.copy(altitude = 120f + 10 * it)
            },
            slider(t("Fuel", "Yakıt", "Combustível"), 70, staged.fuel.roundToInt() - 30,
                { L.percent(it + 30) }) { staged = staged.copy(fuel = 30f + it) }
        )
        val waves = slider(t("Waves · ship", "Dalga · gemi", "Ondas · navio"),
            40, (staged.wave * 10).roundToInt(), { "${L.number(it / 10f, 1)} m" }) {
            staged = staged.copy(wave = it / 10f)
        }
        waveControl = waves
        pair(
            slider(t("Wind", "Rüzgâr", "Vento"), 30, staged.wind.roundToInt() + 15,
                { "${it - 15} m/s" }) { staged = staged.copy(wind = it - 15f) },
            waves
        )
        // Include the exact Moon, Mars and Earth presets between the regular 0.5 m/s² steps.
        val gravity = (listOf(1.62f, 3.71f, 9.81f) + (4..24).map { it / 2f }).sorted()
        pair(
            slider(t("Gravity", "Yerçekimi", "Gravidade"), gravity.lastIndex,
                gravity.indexOf(staged.gravity).coerceAtLeast(0),
                { "${L.number(gravity[it], 2)} m/s²" }) { staged = staged.copy(gravity = gravity[it]) },
            slider(t("Engine power", "Motor gücü", "Motor"), 60, staged.power.roundToInt() - 70,
                { L.percent(it + 70) }) { staged = staged.copy(power = 70f + it) }
        )
        fun ignitionLabel()=if(staged.singleIgnition)
            t("One ignition · Cutting off locks the engine","Tek ateşleme · KES motoru kilitler","Uma ignição · O corte trava o motor")
        else t("Unlimited ignitions","Sınırsız ateşleme","Ignições ilimitadas")
        lateinit var ignition: Button
        ignition=action(false, ignitionLabel()) {
            staged=staged.copy(singleIgnition=!staged.singleIgnition)
            ignition.text=ignitionLabel()
        }
        sliders.addView(ignition, LinearLayout.LayoutParams(-1,dp(44)).apply { bottomMargin=dp(8) })
        updateMission()
    }

    init {
        setTitle(L.scenario(15))
        val shell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = box(0xff0b223a.toInt())
            setPadding(dp(16), dp(10), dp(16), dp(10))
        }
        mission = action(false, "") {
            staged = staged.copy(mission = (staged.mission + 1) % 4)
            updateMission()
        }
        content.addView(row().apply {
            cell(label(L.scenario(15), true), 1f)
            cell(mission, 1.6f)
            cell(action(false, t("Reset", "Sıfırla", "Redefinir")) {
                staged = FlightSettings()
                drawSliders()
            }, .89f)
        })
        sliders.setPadding(0, dp(10), 0, 0)
        content.addView(sliders)
        drawSliders()
        shell.addView(ScrollView(context).apply { addView(content) },
            LinearLayout.LayoutParams(-1, -2, 1f))
        shell.addView(row().apply {
            cell(action(false, t("Cancel", "İptal", "Cancelar")) { dismiss() })
            cell(action(true, t("Apply settings", "Ayarları uygula", "Aplicar ajustes")) {
                dismiss()
                save(staged)
            }, 1.6f)
        })
        setPanel(shell)
    }
}
