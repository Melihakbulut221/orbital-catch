package com.orbitalcatch.boosterlander

import android.content.Context
import androidx.core.content.edit
import androidx.core.graphics.withTranslation
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val LANG_PREF = "ui_language"
private fun Context.gameSettings() = getSharedPreferences("orbital_catch_prefs", Context.MODE_PRIVATE)

internal fun L.init(context: Context) {
    select(context.gameSettings().getInt(LANG_PREF, SYSTEM))
}

// Do not recreate the activity just to change language. A pilot may be mid-flight.
internal fun Context.translated() = createConfigurationContext(
    Configuration(resources.configuration).apply { setLocale(L.locale) }
).resources

/** An independent title screen. Previewing a mission never touches the live simulation. */
class LaunchMenu(
    context: Context,
    private val game: GameCanvasView,
    private val deck: (Int, Int) -> Unit,
    private val launch: (Int, Boolean) -> Unit
) : ViewGroup(context) {
    constructor(context: Context) : this(context, GameCanvasView(context), { _, _ -> }, { _, _ -> })

    private var strings = context.translated()
    private val mint = 0xff58e8e2.toInt()
    private val amber = 0xffffbc78.toInt()
    private val ink = 0xff001a26.toInt()
    private val white = 0xfff4faff.toInt()
    private val navy = 0xd30b2139.toInt()
    private val bold = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val scene = BitmapFactory.decodeResource(resources, R.drawable.tower_approach)
    private val art = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shade: Shader? = null
    private var leftInset = 0
    private var rightInset = 0
    private var unit = 0f
    private var panelX = 0f
    private var panelY = 0f
    private var selected = 0
    private var showingHelp = false
    private var changingLanguage = false

    private fun label(font: Typeface, color: Int, tracking: Float = 0f) = TextView(context).apply {
        typeface = font
        gravity = Gravity.CENTER
        includeFontPadding = false
        letterSpacing = tracking
        setTextColor(color)
        setSingleLine()
    }

    private fun icon(image: Int, description: Int, action: () -> Unit) = ImageButton(context).apply {
        setImageResource(image)
        contentDescription = strings.getString(description)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setOnClickListener { action() }
    }

    private val logo = ImageView(context).apply {
        setImageResource(R.drawable.menu_wordmark)
        contentDescription = context.getString(R.string.app_name)
        scaleType = ImageView.ScaleType.FIT_XY
    }
    private val subtitle = label(Typeface.DEFAULT_BOLD, white, 0.36f)
    private val previous = icon(R.drawable.menu_left, R.string.previous_mission) { select(selected - 1) }
    private val next = icon(R.drawable.menu_right, R.string.next_mission) { select(selected + 1) }
    private val number = label(Typeface.DEFAULT_BOLD, amber, 0.16f)
    private val missionName = label(bold, white).apply {
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val play = Button(context, null, 0).apply {
        typeface = bold
        letterSpacing = 0.12f
        gravity = Gravity.CENTER
        setTextColor(ink)
        setOnClickListener {
            val prefs=context.gameSettings()
            if (selected==0 && game.career.xp==0 && !game.hasSession &&
                !prefs.getBoolean("briefed150",false)) {
                brief=LaunchBriefing(context).also { it.first { guided ->
                    prefs.edit { putBoolean("briefed150",true) }
                    launch(if(guided) -1 else 0,false)
                } }
            } else launch(selected, false)
        }
    }
    private val help = icon(R.drawable.menu_help, R.string.help) { setHelp(true) }
    private val sound = icon(R.drawable.menu_sound, R.string.mute) {
        game.toggleSound()
        updateSound()
    }
    private val training = Button(context, null, 0).apply {
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.13f
        gravity = Gravity.CENTER
        setTextColor(white)
        setOnClickListener {
            val suspended=Flights.lessons.firstOrNull { game.canResume(-it) }
            if(suspended!=null) launch(-suspended,false)
            else deck(FlightDeck.SCHOOL, Flights.lessons.indexOfFirst { !game.career.learned(it) }.coerceAtLeast(0))
        }
    }
    private val demo = Button(context, null, 0).apply {
        typeface = Typeface.DEFAULT_BOLD
        letterSpacing = 0.085f
        gravity = Gravity.CENTER
        setTextColor(mint)
        setOnClickListener { launch(selected, true) }
    }
    private val records = label(Typeface.DEFAULT_BOLD, white, 0.04f)
    private val career = label(bold, mint, .045f).apply {
        isFocusable=true
        setOnClickListener { deck(FlightDeck.MEDALS,selected) }
    }
    private val company = label(bold, mint, .045f).apply {
        isFocusable=true
        setOnClickListener { showCompany() }
    }
    internal fun showCompany() {
        game.company.show(context) { index, id ->
            game.requestCompany=id
            launch(index,false)
        }
    }
    private var brief:LaunchBriefing?=null
    override fun onDetachedFromWindow() {
        brief?.dismiss()
        super.onDetachedFromWindow()
    }
    private val free = label(bold,white,.04f).apply {
        isFocusable=true
        setOnClickListener { deck(FlightDeck.SPECIAL, Flights.specials.indexOf(15)) }
    }
    private val series = label(bold,white,.04f).apply {
        isFocusable=true
        setOnClickListener {
            brief=LaunchBriefing(context).also { b -> b.series(game.circuit,game.career.tier==4) {
                val id=game.circuit.mission
                select(id)
                game.requestSeries=true
                launch(id,false)
            } }
        }
    }
    private val daily = label(bold,amber,.05f).apply {
        isFocusable=true
        setOnClickListener {
            val paused=Flights.specials.indexOfFirst { game.canResume(-it) }
            deck(FlightDeck.SPECIAL,paused.coerceAtLeast(0))
        }
    }
    private val main = listOf(logo, subtitle, number, missionName, records, previous, next, play, help, sound, training, demo, career, daily, free, series, company)

    private val localeButton = label(bold, white, .05f).apply {
        isFocusable = true
        setOnClickListener { languagePicker(!changingLanguage) }
    }
    private val veil = View(context).apply {
        setBackgroundColor(0x85010f20.toInt())
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnClickListener { languagePicker(false) }
        visibility = GONE
    }
    private val choices = listOf(L.EN, L.TR, L.PT_BR, L.SYSTEM)
    private val optionLabels = listOf("English", "Türkçe", "Português (BR)")
    private val options = choices.map { code ->
        label(Typeface.DEFAULT_BOLD, white).apply {
            isFocusable = true
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            visibility = GONE
            setOnClickListener {
                context.gameSettings().edit { putInt(LANG_PREF, code) }
                L.select(code)
                strings = context.translated()
                translate()
                languagePicker(false)
            }
        }
    }

    private val guideTitle = label(bold, white)
    private val guideKeys = listOf(
        R.string.steer, R.string.steer_tip, R.string.brake, R.string.brake_tip,
        R.string.land, R.string.tower_tip, R.string.practice_tip
    )
    private val guideLines = guideKeys.mapIndexed { i, _ ->
        val heading = i % 2 == 0 && i != 6
        label(if (heading) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
            if (heading) mint else if (i == 6) amber else white, if (heading) 0.12f else 0f).apply {
            gravity = Gravity.START
            setSingleLine(false)
        }
    }
    private val guide = ScrollView(context).apply {
        addView(LinearLayout(context).also { column ->
            column.orientation = LinearLayout.VERTICAL
            guideLines.forEach { column.addView(it) }
        })
    }
    private val back = Button(context, null, 0).apply {
        gravity = Gravity.CENTER
        typeface = bold
        letterSpacing = 0.1f
        setTextColor(ink)
        setOnClickListener { setHelp(false) }
    }

    init {
        // The supported languages are LTR even on devices using an RTL system language.
        layoutDirection = LAYOUT_DIRECTION_LTR
        setWillNotDraw(false)
        isFocusableInTouchMode = true
        isClickable = true
        main.forEach { addView(it) }
        addView(guideTitle)
        addView(guide)
        addView(back)
        addView(veil)
        addView(localeButton)
        options.forEach { addView(it) }
        translate()
        setHelp(false)
    }

    private fun translate() {
        subtitle.text = strings.getString(R.string.subtitle)
        previous.contentDescription = strings.getString(R.string.previous_mission)
        next.contentDescription = strings.getString(R.string.next_mission)
        help.contentDescription = strings.getString(R.string.help)
        demo.text = strings.getString(R.string.demo)
        guideTitle.text = strings.getString(R.string.help)
        guideLines.forEachIndexed { i, line -> line.text = strings.getString(guideKeys[i]) }
        back.text = strings.getString(R.string.back_to_menu)
        val active = context.gameSettings().getInt(LANG_PREF, L.SYSTEM)
        localeButton.contentDescription = strings.getString(R.string.language) + " · " + optionLabels[L.lang]
        options.forEachIndexed { i, view ->
            val picked = choices[i] == active
            view.isSelected = picked
            val name = optionLabels.getOrNull(i) ?: strings.getString(R.string.system_language)
            view.text = strings.getString(R.string.language_option,if (picked) "✓    " else "       ",name)
            view.contentDescription = name
            view.setTextColor(if (picked) ink else white)
            view.textLocale = L.locale
        }
        for (view in main + guideLines + listOf(guideTitle, back)) {
            if (view is TextView) view.textLocale = L.locale
        }
        select(selected)
        updateSound()
        if (unit > 0f) styleControls()
        requestLayout()
    }

    private fun languagePicker(open: Boolean) {
        changingLanguage = open
        veil.visibility = if (open) VISIBLE else GONE
        localeButton.text = strings.getString(R.string.language_tag,L.tag,if (open) "×" else "▾")
        options.forEach { it.visibility = veil.visibility }
        main.forEach {
            it.importantForAccessibility = if (open) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
        if (open) (options.firstOrNull { it.isSelected } ?: options.first()).requestFocus()
        else localeButton.requestFocus()
        invalidate()
    }

    fun open() {
        select(game.mission)
        setHelp(false)
        updateSound()
    }

    fun setInsets(left: Int, right: Int) {
        if (leftInset == left && rightInset == right) return
        leftInset = left
        rightInset = right
        requestLayout()
    }

    private fun select(index: Int) {
        selected = (index + 4) % 4
        number.text = strings.getString(R.string.mission_number, selected + 1)
        records.text = game.recordSummary(Flights.recordKey(0,selected,0))
        training.text = strings.getString(if (Flights.lessons.any { game.canResume(-it) }) R.string.continue_practice else R.string.training)
        career.text=strings.getString(R.string.career,game.career.xp)
        company.text=L.t("COMPANY CAREER","ŞİRKET KARİYERİ","CARREIRA EMPRESA")
        series.text = strings.getString(R.string.series_progress,
            game.circuit.name.uppercase(L.locale), game.circuit.step, game.circuit.goals.size)
        free.text = strings.getString(R.string.forward_label, L.scenario(15).uppercase(L.locale))
        daily.text = strings.getString(if(Flights.specials.any { game.canResume(-it) }) R.string.continue_special else R.string.challenges)
        requestLayout()
        missionName.text = L.mission(selected)
        play.text = strings.getString(if (game.canResume(selected)) R.string.resume else R.string.play)
        if (unit > 0f) {
            missionName.fit(20f, 214)
            records.fit(9f, 212)
            daily.fit(11.5f, 143)
            free.fit(11.5f, 143)
            series.fit(11.5f, 143)
            career.fit(11.5f, 143)
            company.fit(11.5f, 143)
            play.fit(19f, 153)
            training.fit(11f, 176)
            centerPlayLabel()
        }
        guideLines[5].text = strings.getString(when (selected) {
            2 -> R.string.pad_tip
            3 -> R.string.ship_tip
            else -> R.string.tower_tip
        })
    }

    private fun updateSound() {
        val off = game.isMuted
        sound.setImageResource(if (off) R.drawable.menu_mute else R.drawable.menu_sound)
        sound.contentDescription = strings.getString(if (off) R.string.unmute else R.string.mute)
    }

    private fun setHelp(show: Boolean) {
        if (changingLanguage) languagePicker(false)
        showingHelp = show
        localeButton.visibility = if (show) GONE else VISIBLE
        localeButton.text = strings.getString(R.string.language_tag,L.tag,"▾")
        main.forEach { it.visibility = if (show) GONE else VISIBLE }
        val state = if (show) VISIBLE else GONE
        guideTitle.visibility = state
        guide.visibility = state
        back.visibility = state
        guide.scrollTo(0, 0)
        invalidate()
    }

    fun closeHelp(): Boolean {
        if (changingLanguage) {
            languagePicker(false)
            return true
        }
        if (!showingHelp) return false
        setHelp(false)
        return true
    }

    // Act on key release, so a held Space cannot double as a full-thrust command.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        val released = event.action == KeyEvent.ACTION_UP && !event.isCanceled
        if (key == KeyEvent.KEYCODE_ESCAPE && (showingHelp || changingLanguage)) {
            if (released) closeHelp()
            return true
        }
        if (!showingHelp && key == KeyEvent.KEYCODE_L) {
            if (released) localeButton.performClick()
            return true
        }
        if (changingLanguage) {
            if (key == KeyEvent.KEYCODE_SPACE || key == KeyEvent.KEYCODE_ENTER) {
                if (released) findFocus()?.takeIf { it === localeButton || it in options }?.performClick()
                return true
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                val i = options.indexOfFirst { it === findFocus() }
                val next = if (key == KeyEvent.KEYCODE_DPAD_UP) i - 1 else i + 1
                if (released) options[(next + options.size) % options.size].requestFocus()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        if (showingHelp) return super.dispatchKeyEvent(event)
        when (key) {
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4 ->
                if (released) select(key - KeyEvent.KEYCODE_1)
            KeyEvent.KEYCODE_DPAD_LEFT -> if (released) previous.performClick()
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (released) next.performClick()
            KeyEvent.KEYCODE_P -> if (released) demo.performClick()
            KeyEvent.KEYCODE_T -> if (released) launch(-1,false)
            KeyEvent.KEYCODE_D -> if (released) daily.performClick()
            KeyEvent.KEYCODE_H -> if (released) deck(FlightDeck.HANGAR,0)
            KeyEvent.KEYCODE_M -> if (released) sound.performClick()
            KeyEvent.KEYCODE_SPACE -> if (released) play.performClick()
            KeyEvent.KEYCODE_ENTER -> if (released) (findFocus()?.takeUnless { it === this } ?: play).performClick()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun px(value: Int) = (value * unit).roundToInt()
    private fun TextView.size(value: Float) = setTextSize(TypedValue.COMPLEX_UNIT_PX, value * unit)

    private fun TextView.fit(font: Float, available: Int) {
        size(font)
        val measured = paint.measureText(text.toString())
        if (measured > px(available)) size(font * px(available) / measured)
    }

    private fun surface(color: Int, outline: Boolean): RippleDrawable {
        val shape = GradientDrawable().apply {
            cornerRadius = 11f * unit
            setColor(color)
            if (outline) setStroke(max(1, px(1)), 0x6682c3e6)
        }
        return RippleDrawable(ColorStateList.valueOf(0x45ffffff), shape, null)
    }

    private fun centerPlayLabel() {
        // Center the icon and text as a pair, including the wider RESUME state.
        val pad = ((px(188) - play.paint.measureText(play.text.toString()) - px(26)) / 2).toInt()
        play.setPadding(pad, 0, 0, 0)
        play.gravity = Gravity.CENTER_VERTICAL or Gravity.START
    }

    private fun styleControls() {
        subtitle.fit(12.5f, 220)
        localeButton.background = surface(navy, true)
        val globe = context.getDrawable(R.drawable.menu_language)!!
        globe.setBounds(0, 0, px(21), px(21))
        localeButton.setCompoundDrawables(globe, null, null, null)
        localeButton.setPadding(px(12), 0, px(10), 0)
        localeButton.compoundDrawablePadding = px(5)
        localeButton.size(12f)
        options.forEach { button ->
            button.fit(13f, 181)
            button.setPadding(px(13), 0, px(8), 0)
            button.background = surface(if (button.isSelected) mint else 0xfa081d35.toInt(), !button.isSelected)
        }
        number.size(10.5f)
        missionName.fit(20f, 214)
        for (button in listOf(training, demo, back, play)) {
            button.isAllCaps = false
            button.setSingleLine()
            button.setPadding(0, 0, 0, 0)
        }
        training.fit(11f, 176)
        demo.fit(11f, 110)
        for(b in listOf(career,daily,series,free,company)) {
            b.fit(11.5f, 143)
            b.background=surface(0xee071a30.toInt(),true)
        }
        demo.background = surface(navy, true)
        training.background = surface(navy, true)
        records.fit(9f, 212)
        play.fit(19f, 153)
        play.background = surface(mint, false)
        val triangle = context.getDrawable(R.drawable.menu_play)!!
        triangle.setBounds(0, 0, px(18), px(18))
        play.setCompoundDrawables(triangle, null, null, null)
        play.compoundDrawablePadding = px(8)
        centerPlayLabel()
        for (button in listOf(previous, next, help, sound)) {
            val arrow = button === previous || button === next
            button.background = surface(if (arrow) Color.TRANSPARENT else navy, !arrow)
            val inset = px(if (arrow) 14 else 15)
            button.setPadding(inset, inset, inset, inset)
        }
        guideTitle.size(27f)
        guideTitle.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        guideLines.forEachIndexed { i, line ->
            line.size(if (i % 2 == 0 && i != 6) 11f else 14f)
            line.setPadding(0, px(if (i % 2 == 0) 10 else 3), 0, 0)
        }
        back.size(14f)
        back.background = surface(mint, false)
    }

    // Layout in a 318 x 367 design grid, fitted to the usable part of the landscape screen.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val available = (w - leftInset - rightInset).coerceAtLeast(1)
        val scale = min(h / 422f, available / 680f)
        if (scale != unit) {
            unit = scale
            styleControls()
        }
        panelX = leftInset + (available * 0.25f - 159f * unit)
        panelY = h * 0.5f - 183.5f * unit
        // Right anchor preserves the tower on 16:9 phones. Keep the booster in view on tablets.
        val sceneScale = max(w.toFloat() / scene.width, h.toFloat() / scene.height)
        val artWidth = scene.width * sceneScale
        val artHeight = scene.height * sceneScale
        val x = min(0f, max(w - artWidth, w * 0.675f - artWidth * 0.727f))
        val y = (h - artHeight) * 0.32f
        art.set(x, y, x + artWidth, y + artHeight)
        fun measure(view: View, width: Int, height: Int) {
            view.measure(MeasureSpec.makeMeasureSpec(px(width), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(px(height), MeasureSpec.EXACTLY))
        }
        veil.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
        measure(localeButton, 112, 48)
        options.forEach { measure(it, 206, 49) }
        measure(logo, 318, 116)
        measure(subtitle, 318, 26)
        measure(previous, 50, 64)
        measure(next, 50, 64)
        measure(number, 218, 18)
        measure(missionName, 218, 30)
        measure(records, 218, 14)
        measure(training, 188, 42)
        measure(demo, 120, 42)
        measure(career, 152, 38)
        measure(daily, 152, 38)
        measure(series, 152, 38)
        measure(free, 152, 38)
        measure(company, 152, 38)
        measure(play, 188, 56)
        measure(help, 55, 56)
        measure(sound, 55, 56)
        measure(guideTitle, 335, 34)
        measure(guide, 335, 260)
        measure(back, 318, 48)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        fun place(view: View, x: Int, y: Int) {
            val left = (panelX + x * unit).roundToInt()
            val top = (panelY + y * unit).roundToInt()
            view.layout(left, top, left + view.measuredWidth, top + view.measuredHeight)
        }
        place(logo, 0, 0)
        place(subtitle, 0, 127)
        place(previous, 0, 180)
        place(next, 268, 180)
        val hasScore = records.text.isNotEmpty()
        place(number, 50, if (hasScore) 182 else 188)
        place(missionName, 50, if (hasScore) 199 else 206)
        place(records, 50, 227)
        place(training, 0, 329)
        place(demo, 198, 329)
        val rightX=((width-rightInset-panelX)/unit).roundToInt()-172
        veil.layout(0, 0, width, height)
        place(localeButton, rightX + 40, 0)
        options.forEachIndexed { i, option -> place(option, rightX - 54, 58 + i * 54) }
        place(free,rightX,157)
        place(series,rightX,201)
        place(career,rightX,245)
        place(company,rightX,289)
        place(daily,rightX,333)
        place(play, 0, 264)
        place(help, 198, 264)
        place(sound, 263, 264)
        place(guideTitle, 0, 6)
        place(guide, 0, 43)
        place(back, 0, 313)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        shade = LinearGradient(0f, 0f, w * 0.64f, 0f,
            intArrayOf(0xa5021024.toInt(), 0x81021024.toInt(), 0x00021024),
            floatArrayOf(0f, 0.56f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(scene, null, art, bitmapPaint)
        paint.color = Color.WHITE
        paint.shader = shade
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        if (showingHelp) return
        canvas.withTranslation(panelX, panelY) {
            canvas.scale(unit, unit)
            paint.color = mint
            canvas.drawRect(2f, 139f, 43f, 141f, paint)
            canvas.drawRect(275f, 139f, 316f, 141f, paint)
            paint.color = 0xb3091f37.toInt()
            canvas.drawRoundRect(0f, 180f, 318f, 244f, 11f, 11f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f
            paint.color = 0x6682c3e6
            canvas.drawRoundRect(0f, 180f, 318f, 244f, 11f, 11f, paint)
            paint.style = Paint.Style.FILL
        }
    }
}
