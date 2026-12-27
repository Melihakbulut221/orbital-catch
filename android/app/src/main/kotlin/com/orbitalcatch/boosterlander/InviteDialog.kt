package com.orbitalcatch.boosterlander

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.core.view.isNotEmpty
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.orbitalcatch.boosterlander.L.t
import kotlin.math.roundToInt

/** Clipboard reads occur only in response to pressing Paste. No external application opens here. */
internal class InviteDialog(context: Context, private val current: DailyRequest,
                            private val preview: (DailyRequest) -> Unit) :
    FlightDialog(context, 610, textEntry = true) {
    private val density = context.resources.displayMetrics.density
    private val mint = 0xff67efd6.toInt()
    private val pale = 0xffb2cde4.toInt()
    private val ink = 0xff06192c.toInt()
    private val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private fun dp(n:Int) = (n*density).roundToInt()
    private fun panel(color:Int, line:Int=0) = GradientDrawable().apply {
        cornerRadius=dp(10).toFloat()
        setColor(color)
        if(line!=0) setStroke(dp(1).coerceAtLeast(1),line)
    }
    private fun row() = LinearLayout(context).apply { gravity=Gravity.CENTER_VERTICAL }
    private fun LinearLayout.put(v:View, width:Int=0, height:Int=48) = addView(v,
        LinearLayout.LayoutParams(if(width==0) 0 else dp(width),dp(height),if(width==0) 1f else 0f)
            .apply { if (isNotEmpty()) marginStart = dp(8) })
    private fun label(value:String, size:Float=14f, bold:Boolean=false) = TextView(context).apply {
        gravity=Gravity.CENTER_VERTICAL
        text=value
        setTextColor(if(bold) Color.WHITE else pale)
        textSize=size
        if(bold) typeface=Typeface.DEFAULT_BOLD
    }
    private fun action(caption:String, primary:Boolean=false, click:()->Unit) =
        Button(context, null, 0).apply {
            text=caption
            gravity=Gravity.CENTER
            textSize=13f
            isAllCaps=false
            typeface=Typeface.DEFAULT_BOLD
            setPadding(0,0,0,0)
            background=android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x5063d9ee),
                panel(if(primary) mint else 0xff173c57.toInt()),null)
            setTextColor(if(primary) ink else mint)
            setOnClickListener { click() }
        }
    private fun field(description:String, numeric:Boolean) = EditText(context).apply {
        id=View.generateViewId()
        hint=if (numeric) "1–1000" else "OC-150-…"
        contentDescription=description
        textSize=15f
        setTextColor(Color.WHITE)
        setHintTextColor(pale)
        typeface=Typeface.MONOSPACE
        background=panel(ink,0xff37627d.toInt())
        setPadding(dp(9),0,dp(9),0)
        isSingleLine=true
        inputType=if(numeric) InputType.TYPE_CLASS_NUMBER else
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        filters=arrayOf(InputFilter.LengthFilter(if(numeric) 10 else 48))
        imeOptions=EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_DONE
    }

    init {
        val scroll=ScrollView(context).apply {
            clipToOutline=true
            background=panel(0xff0b223a.toInt(),0xff34617a.toInt())
        }
        val content=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(18),dp(12),dp(18),dp(14))
        }
        val heading=row()
        val title=t("Offline challenge","Çevrimdışı davet","Desafio offline")
        setTitle(title)
        heading.put(label(title,19f,true))
        heading.put(action(t("Close","Kapat","Fechar")) { dismiss() },82)
        content.addView(heading)
        val prompt=t("Score goal (optional)","Puan hedefi (isteğe bağlı)","Meta de pontos (opcional)")
        val input=field(prompt,true)
        val code=label("",16f,true).apply {
            setTextColor(mint)
            setTextIsSelectable(true)
            typeface=Typeface.MONOSPACE
            gravity=Gravity.CENTER_VERTICAL
        }
        content.addView(label("${L.date(current.day)} UTC   ·   $prompt",13f).apply { labelFor=input.id })
        val fixed=CheckBox(context).apply {
            text=t("Fixed 1×   ·   No slow motion", "Sabit 1×   ·   Yavaş çekim kapalı",
                "Fixo 1×   ·   Sem câmera lenta")
            isChecked=current.fixed
            textSize=14f
            setTextColor(mint)
            buttonTintList=android.content.res.ColorStateList.valueOf(mint)
            minHeight=dp(42)
        }
        fun request():DailyRequest? {
            val s=input.text.toString()
            if(s.isEmpty()) return DailyRequest(current.day,fixed=fixed.isChecked)
            val goal=s.toIntOrNull()
            if(s.length>4 || goal==null || goal !in 1..1000) return null
            return DailyRequest(current.day,goal,fixed=fixed.isChecked)
        }
        val own=row()
        own.put(input)
        code.apply {
            isSingleLine=true
            if(android.os.Build.VERSION.SDK_INT >= 26)
                setAutoSizeTextTypeUniformWithConfiguration(9,16,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            else textSize=12f
        }
        val copy=t("Copy","Kopyala","Copiar")
        own.put(action(copy) {
            val r=request()
            if(r==null) input.error="1–1000" else {
                clipboard.setPrimaryClip(ClipData.newPlainText("Orbital Catch",Flights.code(r.day,r.goal,r.fixed)))
                if(android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context,
                    t("Code copied","Kod kopyalandı","Código copiado"),Toast.LENGTH_SHORT).show()
            }
        },94)
        fun show(r:DailyRequest) { dismiss(); preview(r) }
        fun renderCode() {
            val r=request()
            code.text=if(r==null) "1–1000" else Flights.code(r.day,r.goal,r.fixed)
        }
        fixed.setOnCheckedChangeListener { _,_ -> renderCode() }
        input.addTextChangedListener(object: TextWatcher {
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int) {}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int) {
                renderCode()
            }
            override fun afterTextChanged(s:Editable?) {}
        })
        input.setText(if(current.goal>0) current.goal.toString() else "")
        content.addView(own)
        // Keep the entire offline code readable even on narrow windows and larger fonts.
        content.addView(code, LinearLayout.LayoutParams(-1, dp(32)))
        content.addView(fixed)
        val intro=t("Enter a friend’s code. OC-140 flights are practice only.",
            "Arkadaşının kodunu gir. OC-140 yalnızca alıştırma içindir.",
            "Digite o código de um amigo. OC-140 vale apenas para treino.")
        val friend=field(t("Challenge code","Davet kodu","Código do desafio"),false)
        content.addView(label(intro,13f).apply {
            setPadding(0,dp(10),0,dp(4));labelFor=friend.id
        })
        val incoming=row()
        incoming.put(friend)
        incoming.put(action(t("Paste","Yapıştır","Colar")) {
            val clip=clipboard.primaryClip
            val value=if (clip!=null && clip.itemCount>0) clip.getItemAt(0).text?.toString() else null
            if(value.isNullOrBlank() || value.length>48) {
                friend.error=t("Copy a code first","Önce bir kod kopyala","Copie um código primeiro")
            } else friend.setText(value.trim())
        },94)
        content.addView(incoming)
        val invalid=t("Use a valid OC-150 or OC-140 code dated today or earlier.",
            "Bugün veya geçmiş bir gün için geçerli OC-150 veya OC-140 kodu gir.",
            "Use um código OC-150 ou OC-140 válido de hoje ou de uma data anterior.")
        val actions=row()
        actions.put(action(t("Use my goal","Hedefimi seç","Usar minha meta")) {
            val r=request()
            if(r==null) input.error="1–1000" else show(r)
        })
        actions.put(action(t("Preview code","Kodu önizle","Ver desafio"),true) {
            val r=Flights.parse(friend.text.toString())
            if(r==null) friend.error=invalid else show(r)
        })
        content.addView(actions, LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) })
        scroll.addView(content)
        // Android can shrink a landscape dialog to barely two input rows. Scroll the
        // focused row and its label into view after resize, not just the cursor.
        fun reveal() {
            scroll.post {
                val field=if(friend.hasFocus()) friend else input
                val row=field.parent as View
                val needed=(row.bottom+dp(12)-scroll.height+scroll.paddingBottom).coerceAtLeast(0)
                scroll.scrollTo(0,needed)
            }
        }
        scroll.addOnLayoutChangeListener { _,_,top,_,bottom,_,oldTop,_,oldBottom ->
            if(bottom-top!=oldBottom-oldTop) reveal()
        }
        friend.setOnFocusChangeListener { _,focus -> if(focus) reveal() }
        input.setOnFocusChangeListener { _,focus -> if(focus) reveal() }
        setPanel(scroll)
    }
}
