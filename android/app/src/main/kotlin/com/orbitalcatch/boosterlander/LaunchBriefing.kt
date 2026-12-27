package com.orbitalcatch.boosterlander

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.orbitalcatch.boosterlander.L.t
import kotlin.math.roundToInt

/** Both first flight paths are explicit. Closing the briefing starts nothing. */
internal class LaunchBriefing(private val context:Context): FlightDialog(context, 470) {
    private val scale=context.resources.displayMetrics.density
    private fun px(dp:Int)=(scale*dp).roundToInt()
    private val ink=0xff071b30.toInt()
    private val mint=0xff58e8da.toInt()
    private val pale=0xffc2d8eb.toInt()
    private val gold=0xffffbe76.toInt()
    private val wrap=LinearLayout(context).apply {
        orientation=LinearLayout.VERTICAL
        setPadding(px(22),px(17),px(22),px(17))
        background=panel(ink)
    }
    private val buttons=LinearLayout(context)
    private fun panel(c:Int)=GradientDrawable().apply {
        setColor(c)
        cornerRadius=px(14).toFloat()
        if(c!=mint) setStroke(px(1),0x644b96bb)
    }

    init {
        setPanel(ScrollView(context).apply { addView(wrap) })
        setCanceledOnTouchOutside(true)
    }

    private fun line(label:String, size:Float, color:Int, top:Int=0, strong:Boolean=false) {
        wrap.addView(TextView(context).apply {
            text=label
            setTextColor(color)
            setPadding(0,px(top),0,0)
            textSize=size
            if(strong) typeface=Typeface.DEFAULT_BOLD
        })
    }

    private fun button(label:String, primary:Boolean, action:()->Unit) {
        buttons.addView(Button(context,null,0).apply {
            isAllCaps=false
            text=label
            setTextColor(if(primary) ink else pale)
            textSize=14f
            typeface=Typeface.DEFAULT_BOLD
            background=panel(if(primary) mint else 0xff122c46.toInt())
            gravity=Gravity.CENTER
            setPadding(px(5),0,px(5),0)
            setOnClickListener { dismiss();action() }
        },LinearLayout.LayoutParams(0,px(48),if(primary) 1.2f else 1f).apply {
            if(primary) leftMargin=px(10)
        })
    }

    private fun open() {
        wrap.addView(buttons,LinearLayout.LayoutParams(-1,WRAP_CONTENT).apply { topMargin=px(15) })
        show()
    }

    fun first(play:(Boolean)->Unit) {
        line("ORBITAL CATCH    /    1.5",11f,mint,strong=true)
        line(t("Your first catch","İlk yakalama","Sua primeira captura"),24f,Color.WHITE,5,true)
        line(t("Start with a slow approach. Set the throttle to 35% with two taps on +. Or fly the full tower mission now.",
            "Yavaş yaklaşmayla başlayabilirsin. İlk derste + tuşuna iki kez dokunup gazı %35’e getir. İstersen doğrudan kule görevine geç.",
            "Comece com uma aproximação lenta. Toque duas vezes em + para atingir 35%. Ou voe a missão da torre agora."),15f,pale,7)
        button(t("Mission 01","Görev 01","Missão 01"),false) { play(false) }
        button(t("Guided lesson","Rehberli ders","Aula guiada"),true) { play(true) }
        open()
    }

    fun series(circuit:FlightCircuit,chief:Boolean,go:()->Unit) {
        val stage=circuit.step
        line(t("MANUAL ONLY","YALNIZCA MANUEL","SÓ MANUAL")+"     /     "+stage+" / 3",11f,mint,strong=true)
        line(circuit.name,23f,Color.WHITE,4,true)
        circuit.goals.forEachIndexed { i,goal ->
            val mark=if(i<stage) "✓" else "0"+(i+1)
            line(mark+"   "+goal,14f,when { i==stage->gold; i<stage->mint; else->pale },7,i==stage)
        }
        if(chief) line((if(circuit.chiefDone) "✓   " else "★   ")+
            t("Chief pilot · Mission 01 at 1× · 750 pts", "Başpilot · Görev 01’de 1× hızda 750 puan",
                "Piloto-chefe · Missão 01 a 1× · 750 pts"),14f,if(circuit.chiefDone) mint else gold,7)
        else line(t("A bonus goal unlocks at Chief Pilot rank.",
            "Başpilot rütbesinde ek bir hedef açılır.","A patente Piloto-chefe libera uma meta extra."),12f,pale,10)
        if(circuit.rounds>0) line(t("Completed","Tamamlanan seri","Séries completas")+"  ·  "+circuit.rounds,13f,pale,7)
        button(t("Back","Geri","Voltar"),false) {}
        button(if(stage==3) t("Play again","Yeniden başla","Jogar de novo") else L.mission(circuit.mission),true) {
            circuit.again()
            go()
        }
        open()
    }
}
