package com.orbitalcatch.boosterlander

import android.content.Context
import androidx.core.graphics.withTranslation
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.orbitalcatch.boosterlander.L.t
import kotlin.math.*

/** Briefings use isolated simulations. Selecting a date cannot move a suspended ship. */
internal class FlightDeck(context:Context, private val game:GameCanvasView,
                          private val close:()->Unit, private val fly:(Int,Boolean)->Unit) : FrameLayout(context) {
    constructor(context: Context) : this(context, GameCanvasView(context), {}, { _, _ -> })

    companion object {
        const val SCHOOL=0; const val SPECIAL=1; const val MEDALS=2; const val HANGAR=3
        private const val PAGE_SIZE=5
    }
    private val career=game.career
    private val tabs get()=listOf(t("TRAINING","EĞİTİM","TREINO"),t("CHALLENGES","GÖREVLER","DESAFIOS"),
        t("MEDALS","MADALYALAR","MEDALHAS"),t("HANGAR","HANGAR","HANGAR"))
    private val mint=0xff5df4d9.toInt()
    private val gold=0xffffc27e.toInt()
    private val white=0xfff3f8ff.toInt()
    private val ink=0xff051528.toInt()
    private val muted=0xffa6c3dd.toInt()
    private val rim=0x704c85a9
    private val base=0xec0b213b.toInt()
    private val black=Typeface.create("sans-serif-black",Typeface.NORMAL)
    private val medium=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val preview=BoosterRenderer(FloatArray(FlightData.HEADER))
    private val data=FloatArray(FlightData.HEADER)
    private val site by lazy { RecoverySite(resources,data) }
    private var page=SCHOOL
    private var pick=0
    private var today=Flights.today()
    // Only a user-chosen date (code, calendar, suspended flight) remains fixed across midnight.
    private var selectedDaily:DailyRequest?=null
    private val request get()=selectedDaily ?: DailyRequest(today)
    private var weekly=false
    private var showLog=false
    private var logPage=0
    private var showBadges=false
    private var invite:InviteDialog?=null
    private var settings:FlightSettingsDialog?=null
    private var scale=1f
    private var ox=0f
    private var oy=0f
    private var insetL=0
    private var insetR=0
    private var chosenPaint=0
    private var model=0
    private val flightId get()=when(page) { SCHOOL->-Flights.lessons[pick]; SPECIAL->-Flights.specials[pick]; else->pick }
    private val daily get()=page==SPECIAL && pick==0
    private val archive get()=daily && (request.legacy || request.day!=today)
    private var sky: Shader? = null
    private var layoutW = 0
    private var layoutH = 0
    private val refreshDay=object:Runnable {
        override fun run() {
            if(!isShown) return
            if(today!=Flights.today()) rebuild()
            else if(daily) invalidate()
            postDelayed(this,30000L)
        }
    }

    init { setWillNotDraw(false); isClickable=true; isFocusableInTouchMode=true }
    fun insets(l:Int,r:Int) { insetL=l; insetR=r; if(isShown) rebuild() }

    fun open(tab:Int, index:Int=0) {
        visibility=VISIBLE
        page=tab
        pick=index.coerceIn(0, when(tab) {
            SPECIAL -> Flights.specials.lastIndex
            SCHOOL -> Flights.lessons.lastIndex
            else -> 3
        })
        today=Flights.today()
        selectedDaily=if(daily) game.suspendedDaily else null
        showLog=false
        showBadges=false
        weekly=false
        chosenPaint=career.livery
        rebuild()
        requestFocus()
        removeCallbacks(refreshDay)
        postDelayed(refreshDay,30000L)
    }

    fun back() {
        when {
            showLog -> showLog=false
            showBadges -> showBadges=false
            weekly -> { weekly=false; selectedDaily=null }
            else -> { close(); return }
        }
        rebuild()
    }

    override fun onDetachedFromWindow() {
        invite?.dismiss()
        settings?.dismiss()
        removeCallbacks(refreshDay)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthSpec:Int,heightSpec:Int) {
        val w=MeasureSpec.getSize(widthSpec)
        val h=MeasureSpec.getSize(heightSpec)
        if (w!=layoutW || h!=layoutH) {
            layoutW=w
            layoutH=h
            sky=LinearGradient(0f,0f,w.toFloat(),h.toFloat(),0xff09233b.toInt(),0xff030c1b.toInt(),Shader.TileMode.CLAMP)
            rebuild()
        }
        super.onMeasure(widthSpec,heightSpec)
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean {
        if(event.keyCode==KeyEvent.KEYCODE_ESCAPE) {
            if(event.action==KeyEvent.ACTION_UP) back()
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun item(x:Int,y:Int,w:Int,h:Int,caption:String,font:Float=12f,active:Boolean=false,
                     primary:Boolean=false,accent:Int=white,center:Boolean=true,click:()->Unit) {
        fun px(n:Int)=(scale*n).roundToInt()
        val shape=GradientDrawable().apply {
            cornerRadius=9f*scale
            setColor(if(primary) mint else if(active) 0xf0123848.toInt() else base)
            if(!primary) setStroke(max(1,scale.roundToInt()),if(active) mint else rim)
        }
        val button=object: TextView(context) {
            override fun getAccessibilityClassName():CharSequence = Button::class.java.name
        }.apply {
            text=caption
            isSingleLine=true
            includeFontPadding=false
            typeface=if(center || active) black else medium
            gravity=Gravity.CENTER_VERTICAL or if(center) Gravity.CENTER_HORIZONTAL else Gravity.START
            if(!center) setPadding(px(12),0,px(7),0)
            setTextSize(TypedValue.COMPLEX_UNIT_PX,font*scale)
            val room=px(w-(if(center) 12 else 21)).coerceAtLeast(1)
            val needed=paint.measureText(caption)
            if(needed>room) setTextSize(TypedValue.COMPLEX_UNIT_PX,font*scale*room/needed)
            setTextColor(if(primary) ink else if(active) mint else accent)
            background=RippleDrawable(ColorStateList.valueOf(0x45ffffff),shape,null)
            isFocusable=true
            isSelected=active
            setOnClickListener { click() }
        }
        addView(button,LayoutParams(px(w),px(h)).apply {
            leftMargin=ox.roundToInt()+px(x)
            topMargin=oy.roundToInt()+px(y)
        })
    }

    private fun rebuild() {
        if(layoutW==0 || layoutH==0) return
        removeAllViews()
        val now=Flights.today()
        if(now!=today) {
            today=now
            if(request.day>today) selectedDaily=null
            if(weekly && !Flights.inWeekRange(request.day,today)) weekly=false
        }
        val available=(layoutW-insetL-insetR).coerceAtLeast(1)
        scale=min(available/724f,layoutH/398f)
        ox=insetL+(available-700f*scale)/2
        oy=(layoutH-374f*scale)/2
        item(0,0,80,41,t("‹   BACK","‹   GERİ","‹   VOLTAR"),11f,click=::back)
        tabs.forEachIndexed { i,name ->
            item(90+i*118,0,110,41,name,11f,i==page) { open(i,if(i==SCHOOL) nextLesson() else 0) }
        }
        if(page==HANGAR) hangarControls() else selectionControls()
        invalidate()
    }

    private fun nextLesson()=Flights.lessons.indexOfFirst { !career.learned(it) }.coerceAtLeast(0)

    private fun openInvite() {
        if(invite?.isShowing==true) return
        invite=InviteDialog(context,request) {
            selectedDaily=it
            weekly=false
            rebuild()
        }.also { dialog ->
            dialog.setOnDismissListener { if(invite===dialog) invite=null }
            dialog.show()
        }
    }

    private fun openSettings() {
        if(settings?.isShowing==true) return
        settings=FlightSettingsDialog(context,career.freeFlight) {
            career.freeFlight=it
            rebuild()
        }.also { dialog ->
            dialog.setOnDismissListener { if(settings===dialog) settings=null }
            dialog.show()
        }
    }

    private fun launch(id:Int,demo:Boolean) {
        if(daily && today!=Flights.today()) {
            rebuild()
            Toast.makeText(context,t("New UTC day. Check the flight and start again.",
                "UTC günü değişti. Uçuşu kontrol edip tekrar başlat.",
                "Novo dia UTC. Confira o voo e inicie novamente."),Toast.LENGTH_LONG).show()
            return
        }
        career.pending=if(daily) request else null
        fly(id,demo)
    }

    private fun selectionControls() {
        if(weekly) {
            for(i in 0..min(6,today)) {
                val d=today-i
                val selected=request.day==d
                val day=if(i==0) t("Today","Bugün","Hoje") else
                    java.text.SimpleDateFormat("dd MMM",L.locale).apply {
                        timeZone=java.util.TimeZone.getTimeZone("UTC")
                    }.format(java.util.Date(d*86400000L))
                val done=career.weekly(today) and (1 shl Flights.objective(d))!=0
                val label=(if(done) "✓  " else "    ")+day+"  ·  "+L.mission(d%4)
                item(0,71+i*44,224,39,label,12.5f,selected,center=false) {
                    selectedDaily=DailyRequest(d)
                    rebuild()
                }
            }
        } else {
            val rows=when(page) {
                SCHOOL -> Flights.lessons.map { L.scenario(it) }
                SPECIAL -> Flights.specials.map { L.scenario(it) }
                else -> (0..3).map { L.mission(it) }
            }
            rows.forEachIndexed { i,name ->
                val prefix=when {
                    page==SCHOOL && career.learned(Flights.lessons[i]) -> "✓"
                    page==SPECIAL && i==0 -> if(career.dailyDone(today)) "✓" else "★"
                    page==SPECIAL && Flights.specials[i]==15 -> "∞"
                    page==SPECIAL && career.landed(Flights.specials[i]) -> "✓"
                    else -> "0"+(if(page==SPECIAL) i else i+1)
                }
                val label=prefix+"     "+name
                val spacing=when(page) { SPECIAL -> 38; MEDALS->49; else->44 }
                val start=if(page==MEDALS) 87 else 71
                item(0,start+i*spacing,221,spacing-4,label,13.5f,i==pick && !showBadges,
                    accent=if(page==SPECIAL && i==0) gold else white,center=false) {
                    pick=i
                    showBadges=false
                    if(daily) selectedDaily=null
                    rebuild()
                }
            }
        }
        if(page==MEDALS) {
            val completed=career.badges.count { it }
            item(0,284,221,42,t("★   MASTERY","★   USTALIK","★   MAESTRIA")+"   $completed / 4",
                12f,showBadges,accent=gold) { showBadges=!showBadges; rebuild() }
            val enabled=game.ghostEnabled
            val ghost=t("RECORD GHOST","REKOR İZİ","FANTASMA")
            item(0,332,221,42,ghost+"   ·   "+if(enabled) t("ON","AÇIK","ATIVO") else t("OFF","KAPALI","INATIVO"),
                11.5f,enabled) { game.ghostEnabled=!enabled; rebuild() }
            if(showBadges) {
                item(239,323,220,51,t("CAMPAIGN","ANA GÖREVLER","CAMPANHA")) { showBadges=false; rebuild() }
                item(469,323,231,51,t("WEEKLY TRIO","HAFTALIK ÜÇLÜ","TRIO SEMANAL"),primary=true) {
                    open(SPECIAL)
                    weekly=true
                    selectedDaily=null
                    rebuild()
                }
                return
            }
        }
        val id=flightId
        if(isInEditMode) {
            data[34]=1f
        } else if(page!=MEDALS) {
            val sim=NativeSimulation()
            try {
                if(id==-15) with(career.freeFlight) {
                    sim.freeFlight(mission,altitude,fuel,wind,wave,gravity,power,singleIgnition)
                } else sim.scenario(-id,if(daily) request.day else today)
                val snapshot=FloatArray(sim.bufferSize)
                sim.stepAndPack(0f,false,false,false,false,snapshot)
                snapshot.copyInto(data,endIndex=data.size)
            } finally { sim.release() }
        }
        if(daily) {
            val done=Integer.bitCount(career.weekly(today))
            val weeklyLabel=if(weekly) t("‹   ALL CHALLENGES","‹   TÜM GÖREVLER","‹   TODOS OS DESAFIOS")
                else t("WEEKLY TRIO","HAFTALIK ÜÇLÜ","TRIO SEMANAL")+"   $done / 3"
            item(251,260,211,42,weeklyLabel,11f,weekly,accent=gold) {
                weekly=!weekly
                selectedDaily=null
                rebuild()
            }
            item(470,260,217,42,t("INVITE CODE","DAVET KODU","CÓDIGO DE DESAFIO"),11.5f,accent=mint,click=::openInvite)
        }
        if(id==-15) item(252,260,435,42,t("EDIT FLIGHT SETTINGS","UÇUŞ AYARLARINI DÜZENLE",
            "AJUSTAR CONDIÇÕES DE VOO"),12f,accent=mint,click=::openSettings)
        item(239,323,159,51,t("▶   WATCH AUTO","▶   AUTO İZLE","▶   VER AUTO"),11.5f,accent=mint) { launch(id,true) }
        val resume=when {
            daily -> game.suspendedDaily==request
            id==-15 -> game.canResume(id) && game.activeSettings==career.freeFlight
            else -> game.canResume(id)
        }
        val label=when {
            resume -> t("RESUME","DEVAM ET","CONTINUAR")
            page==SCHOOL -> t("START LESSON","DERSİ BAŞLAT","INICIAR AULA")
            daily && request.legacy -> t("PRACTICE ONLY","ALIŞTIRMA YAP","TREINAR")
            archive -> t("PRACTICE THIS DAY","BU GÜNÜ ÇALIŞ","TREINAR NESTA DATA")
            else -> t("START FLIGHT","UÇUŞU BAŞLAT","INICIAR VOO")
        }
        item(408,323,292,51,label,14f,primary=true) { launch(id,false) }
    }

    private fun hangarControls() {
        val modelName=PilotCareer.models[model]
        item(491,58,209,41,t("MODEL","MODEL","MODELO")+"   /   $modelName   ›",11.5f,accent=mint) {
            model=(model+1)%4; logPage=0; rebuild()
        }
        if(showLog) {
            val pages=ceil(career.flights(model)/PAGE_SIZE.toFloat()).toInt().coerceAtLeast(1)
            if(logPage<pages-1)
                item(0,326,155,48,t("‹   OLDER","‹   ÖNCEKİLER","‹   ANTERIORES")) { logPage++;rebuild() }
            if(logPage>0)
                item(163,326,155,48,t("NEWER   ›","YENİLER   ›","RECENTES   ›")) { logPage--;rebuild() }
            item(491,326,209,48,t("BACK TO PAINT","BOYALARA DÖN","VOLTAR À PINTURA"),primary=true) { showLog=false;rebuild() }
            return
        }
        item(308,58,175,41,t("FLIGHT LOG   ›","UÇUŞ KAYDI   ›","HISTÓRICO   ›"),11.5f,accent=gold) {
            showLog=true; logPage=0; rebuild()
        }
        for(i in PilotCareer.schemes.indices) {
            val caption=when {
                career.livery==i -> t("EQUIPPED","SEÇİLİ","EM USO")
                i==4 && career.tier<4 -> "250 XP + 12 ★"
                i>career.tier -> "${PilotCareer.thresholds[i]} XP"
                else -> t("EQUIP","SEÇ","USAR")
            }
            item(9+i*141,293,118,40,caption,11.5f,chosenPaint==i,
                i<=career.tier && i!=career.livery,if(i>career.tier) gold else mint) {
                chosenPaint=i
                career.equip(i)
                rebuild()
            }
        }
    }

    private fun text(c:Canvas,s:String,x:Float,y:Float,size:Float,col:Int=white,bold:Boolean=false,
                     center:Boolean=false,maxWidth:Float=0f) {
        p.color=col
        p.typeface=if(bold) black else medium
        p.textAlign=if(center) Paint.Align.CENTER else Paint.Align.LEFT
        p.textSize=size
        if(maxWidth>0 && p.measureText(s)>maxWidth) p.textSize*=maxWidth/p.measureText(s)
        c.drawText(s,x,y-(p.ascent()+p.descent())*.5f,p)
    }

    private fun box(c:Canvas,x:Float,y:Float,w:Float,h:Float,color:Int) {
        p.color=color
        c.drawRoundRect(x,y,x+w,y+h,12f,12f,p)
    }

    override fun onDraw(c:Canvas) {
        p.shader=sky
        c.drawRect(0f,0f,width.toFloat(),height.toFloat(),p)
        p.shader=null
        p.color=0x466a96ba
        for(i in 0..144) c.drawCircle((i*257.7f)%width,(i*i*127.9f)%height,scale*if(i%5==0) .83f else .46f,p)
        c.withTranslation(ox,oy) {
            c.scale(scale,scale)
            val level=career.tier
            text(c,PilotCareer.ranks[level].uppercase(L.locale)+"   /   "+career.xp+" XP",634f,14f,11f,gold,true,true,130f)
            box(c,572f,30f,124f,4f,0xff234562.toInt())
            val percent=if(level==PilotCareer.thresholds.lastIndex) 1f else
                ((career.xp-PilotCareer.thresholds[level]).toFloat() /
                    (PilotCareer.thresholds[level+1]-PilotCareer.thresholds[level])).coerceIn(0f,1f)
            box(c,572f,30f,124*percent,4f,mint)
            if(page==HANGAR) {
                if(showLog) flightLog(c) else hangar(c)
            } else {
                val title=when {
                    page==SCHOOL->t("FLIGHT SCHOOL","UÇUŞ OKULU","ESCOLA DE VOO")
                    weekly->t("LAST 7 DAYS","SON 7 GÜN","ÚLTIMOS 7 DIAS")+"   /   UTC"
                    page==SPECIAL->t("SPECIAL FLIGHTS","ÖZEL UÇUŞLAR","VOOS ESPECIAIS")
                    else-> t("CAMPAIGN","ANA GÖREVLER","CAMPANHA")+"    /    ${career.medalCount} / 12"
                }
                text(c,title,2f,if(page==MEDALS) 68f else 56f,12f,muted,true,maxWidth=222f)
                box(c,239f,60f,461f,253f,0xf00c233d.toInt())
                if(page==MEDALS) {
                    if(showBadges) badges(c) else medals(c)
                } else briefing(c)
            }
        }
    }

    private fun flightArt(c:Canvas,mode:Int) {
        val heavy=data[34]>.5f
        val h=if(daily) 107f else 143f
        c.withTranslation(239f,60f) {
            c.clipPath(Path().apply { addRoundRect(RectF(0f,0f,461f,h),12f,12f,Path.Direction.CW) })
            val factor=if(heavy) .75f else 1.18f
            site.draw(c,461f,h,data[FlightData.TARGET_X]-114f/factor,42f/factor,factor,2f)
            site.foreground(c)
            preview.drawPreview(c,RectF(310f,9f,378f,if(heavy) 99f else 94f),mode,career.livery,heavy,
                wear=career.wear(PilotCareer.model(mode,data[1].toInt())))
            p.shader=LinearGradient(0f,0f,333f,0f,0xfc061528.toInt(),0x00061528,Shader.TileMode.CLAMP)
            c.drawRect(0f,0f,461f,h,p)
            p.shader=null
            val category=when(mode) {
                in Flights.lessons -> t("LESSON","DERS","AULA")+"  0${pick+1}   /   0${Flights.lessons.size}"
                4 -> L.date(request.day).uppercase(L.locale)+"    /    UTC"
                8 -> "LUNA    /    ${L.number(1.62f,2)} m/s²"
                9 -> "ARES    /    ${L.number(3.71f,2)} m/s²"
                15 -> L.mission(career.freeFlight.mission).uppercase(L.locale)
                else -> t("EARTH","DÜNYA","TERRA")
            }
            text(c,category,18f,if(daily) 20f else 27f,11f,gold,true,maxWidth=250f)
            text(c,if(daily) L.mission(request.day%4) else L.scenario(mode),18f,if(daily) 47f else 58f,
                24f,white,true,maxWidth=269f)
            if(page==SCHOOL) {
                val detail=if(career.learned(mode)) t("Completed","Tamamlandı","Concluída")
                    else t("First manual landing   ·   +10 XP","İlk manuel iniş   ·   +10 XP","Primeiro pouso manual   ·   +10 XP")
                text(c,detail,18f,96f,13f,mint,true,maxWidth=260f)
            } else {
                val record=if(mode==15 || (daily && request.legacy)) "" else
                    game.recordSummary(Flights.recordKey(mode,0,request.day,daily && request.fixed))
                val detail=when {
                    mode==15 || daily && request.legacy -> t("Practice   ·   No XP or record",
                        "Alıştırma   ·   XP ve rekor yok","Treino   ·   Sem XP ou recorde")
                    archive -> t("Practice   ·   No daily XP or record","Alıştırma   ·   Günlük XP ve rekor yok","Treino   ·   Sem XP ou recorde diário")
                    daily && !career.dailyDone(request.day) -> t("First manual landing","İlk manuel iniş","Primeiro pouso manual")+"   ·   +25 XP"
                    !daily && !career.landed(mode) -> t("First manual landing","İlk manuel iniş","Primeiro pouso manual")+"   ·   +15 XP"
                    else -> t("✓   Manual landing","✓   Manuel iniş","✓   Pouso manual")
                }
                text(c,detail,18f,if(daily) 72f else 92f,12f,mint,true,maxWidth=265f)
                if(record.isNotBlank()) text(c,record,18f,if(daily) 93f else 117f,11.5f,white,true,maxWidth=265f)
            }
        }
    }

    private fun dailyBriefing(c:Canvas) {
        val goal=request.goal
        val code=if(request.legacy) "OC-140" else Flights.code(request.day,goal,request.fixed)
        val rule=when(request.day%4) {
            0 -> t("Tower   ·   20% less fuel","Kule   ·   %20 az yakıt","Torre   ·   20% menos combustível")
            1 -> t("Tower   ·   Crosswind","Kule   ·   Yan rüzgâr","Torre   ·   Vento cruzado")
            2 -> t("Pad   ·   Within 16 m","Pist   ·   16 m sınırı","Pista   ·   Limite de 16 m")
            else -> t("Ship   ·   Wind and waves","Gemi   ·   Rüzgâr ve dalga","Navio   ·   Vento e ondas")
        }
        val target=when {
            request.legacy -> "OC-140   ·   "+t("Practice","Alıştırma","Treino")
            goal>0 -> t("Target","Hedef","Meta")+"   $goal / 1000"
            else -> t("Land safely","Güvenli iniş","Pouso seguro")
        }
        text(c,rule,256f,185f,13.5f,white,true,maxWidth=228f)
        text(c,target,493f,185f,12f,mint,true,maxWidth=191f)
        if(weekly) {
            val flags=career.weekly(today)
            val names=listOf(t("Tower","Kule","Torre"),t("Pad","Pist","Pista"),t("Ship","Gemi","Navio"))
            val progress=names.mapIndexed { i,label -> (if(flags and (1 shl i)!=0) "✓ " else "○ ")+label }.joinToString("    ")
            text(c,progress,256f,211f,14f,mint,true,maxWidth=252f)
            text(c,if(flags==7) t("★  Completed","★  Tamamlandı","★  Completo") else "+${PilotCareer.WEEKLY_BONUS} XP",
                548f,211f,13f,gold,true,maxWidth=134f)
            text(c,t("Land manually on all three before Monday 00:00 UTC.",
                "Pazartesi 00.00 UTC’ye kadar üç hedefe de manuel in.",
                "Pouse nos três sem AUTO até segunda, 00h UTC."),256f,237f,12f,muted,maxWidth=427f)
        } else {
            val status=when {
                request.legacy -> t("1.4 flight conditions   ·   No weekly credit",
                    "1.4 uçuş koşulları   ·   Haftalık üçlüye sayılmaz",
                    "Condições da versão 1.4   ·   Não vale para o trio")
                !archive -> {
                    val remain=((86400000L-System.currentTimeMillis()%86400000L+59999)/60000).toInt()
                    val clock="${remain/60}h ${remain%60}m"
                    t("New flight in $clock","Yeni uçuşa ${remain/60} sa ${remain%60} dk","Novo voo em $clock")
                }
                Flights.inWeekRange(request.day,today) -> t("Counts toward this week's trio","Haftalık üçlüye sayılır","Vale para o trio semanal")
                else -> t("Practice only","Yalnız alıştırma","Somente treino")
            }
            val speed=when {
                request.legacy -> ""
                request.fixed -> t("Fixed 1×","Sabit 1×","Fixo 1×")+"   ·   "
                else -> t("Half speed allowed","Yarım hız serbest","Meia velocidade permitida")+"   ·   "
            }
            text(c,speed+status,256f,211f,13f,gold,true,maxWidth=424f)
            val tip=if(request.legacy) t("The scoring rules changed. The old goal is disabled.",
                "Puanlama değişti. Eski puan hedefi uygulanmaz.",
                "A pontuação mudou. A meta antiga está desativada.")
                else code+"   ·   "+t("Manual only","Yalnız manuel","Só manual")
            text(c,tip,256f,237f,12f,muted,maxWidth=425f)
        }
    }

    private fun briefing(c:Canvas) {
        val mode=-flightId
        flightArt(c,mode)
        if(daily) { dailyBriefing(c);return }
        if(mode==15) {
            with(career.freeFlight) {
                val windText=t("Wind","Rüzgâr","Vento")+" ${wind.toInt()} m/s"
                val waves=if(mission==3) "   ·   "+t("Waves","Dalga","Ondas")+" ${L.number(wave,1)} m" else ""
                val fuelText=t("Fuel","Yakıt","Combustível")+" "+L.percent(fuel.toInt())
                val powerText=t("Engine","Motor","Motor")+" "+L.percent(power.toInt())+
                    if(singleIgnition) "   ·   "+L.scenario(14) else ""
                text(c,"${altitude.toInt()} m   ·   $windText$waves",257f,220f,14f,white,true,maxWidth=425f)
                text(c,"$fuelText   ·   $powerText   ·   ${L.number(gravity,2)} m/s²",
                    257f,243f,13.5f,muted,maxWidth=425f)
            }
            return
        }
        val lines=when(mode) {
            1 -> t("Tap + twice to set 35% thrust.","+ düğmesine iki kez basıp gazı %35’e getir.","Toque duas vezes em + para definir 35% de potência.") to
                t("Hold it steady and watch the arms catch the booster.","Gazı sabit tut. Kule kollarının roketi yakalamasını izle.","Mantenha a potência até a captura.")
            2 -> t("Tap LEFT once in the first few seconds.","İlk saniyelerde sol oka bir kez dokun.","Toque uma vez na seta esquerda logo no início.") to
                t("The computer maintains 35% thrust while you steer.","Sen yön verirken gaz otomatik olarak %35’te kalır.","A potência fica em 35% enquanto você controla a direção.")
            3 -> t("Tap + twice, then tap LEFT once.","+ düğmesine iki, sol oka bir kez dokun.","Toque duas vezes em + e uma na seta esquerda.") to
                t("Watch AUTO first to learn the timing.","Zamanlamayı öğrenmek için önce AUTO’yu izle.","Veja o AUTO primeiro para acertar o momento.")
            10 -> t("The approach stops at 5 s. Hold BURN to brake.","5. saniyede uçuş durur. Frenlemek için İTKİ’yi basılı tut.","O voo para aos 5 s. Segure IMPULSO para frear.") to
                t("Release on cue. The instructor handles steering.","İşareti görünce bırak. Yönü eğitmen yönetir.","Solte ao ver o aviso. O instrutor cuida da direção.")
            11 -> t("No pause this time. Hold BURN at 5 seconds.",
                "Bu kez duraklama yok. 5. saniyede İTKİ’yi basılı tut.",
                "Sem pausa. Segure IMPULSO aos 5 segundos.") to
                t("Release after 0.8 s. Watch the timing bar.",
                    "Zaman çubuğunu izle ve 0,8 saniye sonra bırak.",
                    "Siga a barra e solte após 0,8 s.")
            12 -> t("At 150 m, tap + three times for 32% and deploy legs.",
                "150 m’de + tuşuna üç kez basıp gazı %32’ye getir ve ayakları aç.",
                "A 150 m, toque em + três vezes para 32% e abra as pernas.") to
                t("Legs open automatically below 75 m if descending faster than 1 m/s.",
                    "75 m altında iniş hızın 1 m/s’yi aşarsa ayaklar otomatik açılır.",
                    "Abaixo de 75 m, as pernas abrem se a descida superar 1 m/s.")
            13 -> t("Tap + three times for 32% and deploy the legs.",
                "+ tuşuna üç kez basıp gazı %32’ye getir ve ayakları aç.",
                "Toque em + três vezes para 32% e abra as pernas.") to
                t("Match the ship’s sideways speed. Aim for the center.",
                    "Yatay hızını gemiyle eşle. Güvertenin ortasına yönel.",
                    "Iguale a velocidade lateral do navio e mire no centro.")
            14 -> t("One ignition. Land on the pad in a crosswind.",
                "Tek ateşleme hakkın var. Yan rüzgârda piste in.",
                "Uma ignição. Pouse na pista com vento cruzado.") to
                t("Once lit, keep at least 2% thrust. CUT disables the engine.",
                    "Gazı %2’nin altına indirirsen veya KES’e basarsan motor kilitlenir.",
                    "Mantenha ao menos 2% de potência. O corte trava o motor.")
            5 -> t("Follow the tower lights through the crosswind.","Yan rüzgârda kule ışıklarını izle.","Siga as luzes da torre com vento cruzado.") to
                t("Keep the pins level near the arms.","Kollara yaklaşırken pimleri aynı hizada tut.","Mantenha os pinos nivelados perto dos braços.")
            6 -> t("In fog, use altitude and alignment gauges.","Siste irtifa ve hizalama göstergelerini izle.","Na neblina, use os indicadores de altitude e alinhamento.") to
                t("Deploy the legs early and check your descent.","Ayakları erken aç ve düşüş hızını kontrol et.","Abra as pernas cedo e controle a descida.")
            7 -> t("Counter gusts while tracking the moving deck.","Güverteyi izlerken rüzgârı dengele.","Compense as rajadas e acompanhe o convés.") to
                t("Deploy the legs and aim for the middle of the ship.","Ayakları aç ve geminin ortasına yönel.","Abra as pernas e mire no centro do navio.")
            8 -> t("LUNA flies in low gravity without air resistance.","LUNA düşük yerçekiminde, hava direnci olmadan uçar.","LUNA voa com baixa gravidade e sem resistência do ar.") to
                t("Start near 40% thrust, stay upright and deploy the legs.","Gazı başta %40’a yaklaştır. Dik kal ve ayakları aç.","Comece perto de 40%, mantenha a vertical e abra as pernas.")
            else -> t("Guide ARES through the thin Martian atmosphere.","ARES’i Mars’ın ince atmosferinde yönet.","Guie ARES na atmosfera rarefeita de Marte.") to
                t("Start near 46% thrust. Steer right briefly, then deploy legs.","Başta yaklaşık %46 gaz ver. Kısaca sağa yönel ve ayakları aç.","Comece perto de 46%. Vire um pouco à direita e abra as pernas.")
        }
        text(c,lines.first,257f,230f,14.5f,white,true,maxWidth=425f)
        text(c,lines.second,257f,255f,13.5f,muted,maxWidth=425f)
        val target=when {
            data[34]>.5f -> t("TOWER ARMS","KULE KOLLARI","BRAÇOS DA TORRE")
            mode==7 || mode==13 -> t("DRONE SHIP","İNİŞ GEMİSİ","NAVIO DE POUSO")
            else -> t("LANDING PAD","İNİŞ PİSTİ","PISTA DE POUSO")
        }
        text(c,t("TARGET","HEDEF","ALVO")+"    /    "+target,257f,289f,11f,mint,true)

    }

    private fun medals(c:Canvas) {
        val flags=career.medals(pick)
        text(c,L.mission(pick),258f,90f,24f,white,true,maxWidth=420f)
        val record=game.recordSummary(Flights.recordKey(0,pick,0)).ifEmpty {
            t("No landings recorded","Henüz iniş yok","Nenhum pouso registrado")
        }
        val earlier=game.legacySummary(pick)
        text(c,"1.5   ·   $record",258f,115f,12f,mint,true,maxWidth=420f)
        if(earlier.isNotEmpty()) text(c,"1.4   ·   $earlier",258f,132f,11f,muted,maxWidth=420f)
        val limit=L.percent(PilotCareer.fuelTargets[pick])
        val labels=listOf(t("Land without AUTO","AUTO kullanmadan in","Pouse sem AUTO"),
            t("Finish less than 1 m from center","Merkezden 1 m’den az sap","Fique a menos de 1 m do centro"),
            t("Finish with at least $limit fuel","En az $limit yakıt bırak","Guarde pelo menos $limit de combustível"))
        labels.forEachIndexed { i,s ->
            val y=163f+i*49
            val on=flags and (1 shl i)!=0
            val color=if(on) gold else muted
            p.color=if(on) 0xff684430.toInt() else 0xff183651.toInt()
            c.drawCircle(276f,y,18f,p)
            text(c,if(on) "★" else "☆",276f,y,22f,color,true,true)
            text(c,s,306f,y,15f,white,true,maxWidth=297f)
            text(c,if(on) t("EARNED","ALINDI","OBTIDA") else "+10 XP",619f,y,11f,color,true,maxWidth=69f)
        }
        text(c,t("Medals carry over between manual flights.","Madalyalar farklı manuel uçuşlarda kazanılabilir.",
            "Ganhe as medalhas em voos manuais diferentes."),258f,294f,12f,muted,maxWidth=420f)
    }

    private fun badges(c:Canvas) {
        val titles=listOf(t("Three worlds","Üç dünya","Três mundos"),t("Tower ace","Kule ustası","Ás da torre"),
            t("Mariner","Denizci","Marinheiro"),t("Weekly trio","Haftalık üçlü","Trio semanal"))
        val details=listOf(t("Land on Earth, the Moon and Mars.","Dünya, Ay ve Mars’ta iniş yap.","Pouse na Terra, na Lua e em Marte."),
            t("Under 1 m on both campaign towers.","İki ana kulede de 1 m’den az sapma.","Menos de 1 m nas duas torres da campanha."),
            t("Land on the campaign ship and Storm Deck.","Ana gemi görevine ve fırtınalı güverteye in.","Pouse no navio da campanha e na tempestade."),
            t("Complete the tower, pad and ship in one week.","Bir haftada kule, pist ve gemi görevlerini bitir.","Conclua torre, pista e navio na mesma semana."))
        val earned=career.badges
        text(c,t("MASTERY   /   MANUAL FLIGHTS","USTALIK   /   MANUEL UÇUŞLAR","MAESTRIA   /   VOOS MANUAIS"),
            256f,82f,12f,gold,true,maxWidth=405f)
        titles.forEachIndexed { i,s ->
            val y=116f+i*51
            val col=if(earned[i]) gold else muted
            text(c,if(earned[i]) "★" else "☆",276f,y+6f,25f,col,true,true)
            text(c,s,306f,y,15f,if(earned[i]) mint else white,true,maxWidth=302f)
            text(c,details[i],306f,y+19f,12.5f,muted,maxWidth=372f)
            if(i==3) text(c,"× ${career.weeksCompleted}",634f,y,13f,col,true,maxWidth=53f)
        }
    }

    private fun hangar(c:Canvas) {
        val landed=career.recovered(model)
        val wear=career.wear(model)
        text(c,PilotCareer.serials[model]+"  ·  "+(if(landed==1) t("1 recovery","1 kurtarma","1 resgate") else t("$landed recoveries","$landed kurtarma","$landed resgates")),
            2f,69f,16f,white,true,maxWidth=297f)
        val wearText=t("Wear","Aşınma","Desgaste")+"  "+L.percent((wear*100).roundToInt())
        text(c,wearText,2f,91f,11.5f,muted,true,maxWidth=112f)
        box(c,120f,88f,155f,5f,0xff223e58.toInt())
        if(wear>0) box(c,120f,88f,155f*wear,5f,gold)
        val colors=intArrayOf(0xffcedeef.toInt(),mint,gold,0xffc7a1ff.toInt(),0xffff7f86.toInt())
        for(i in PilotCareer.schemes.indices) {
            val x=i*141f
            val color=colors[i]
            box(c,x,112f,136f,232f,base)
            p.shader=RadialGradient(x+68,194f,68f,(color and 0xffffff) or 0x3c000000,
                Color.TRANSPARENT,Shader.TileMode.CLAMP)
            c.drawCircle(x+68,194f,67f,p)
            p.shader=null
            p.style=Paint.Style.STROKE
            p.strokeWidth=.7f
            p.color=0x444f8bb0
            for(j in 1..3) c.drawCircle(x+68,194f,j*20f,p)
            p.style=Paint.Style.FILL
            preview.drawPreview(c,RectF(x+23,122f,x+113,259f),intArrayOf(0,6,8,9)[model],i,model==0,wear)
            text(c,PilotCareer.schemes[i],x+68,274f,16f,color,true,true)
        }
        val remaining=PilotCareer.thresholds[chosenPaint]-career.xp
        val name=PilotCareer.schemes[chosenPaint]
        val desc=if((chosenPaint==4 || chosenPaint==career.livery) && career.tier<4)
            PilotCareer.ranks[4]+"   /   Corona   ·   ${min(250,career.xp)}/250 XP   ·   ${career.medalCount}/12 "+
                t("campaign medals","ana görev madalyası","medalhas da campanha")
            else if(chosenPaint>career.tier) t("Earn $remaining more XP to unlock $name.",
            "$name için $remaining XP daha kazan.","Ganhe mais $remaining XP para liberar $name.")
            else t("Paint changes on your next launch. Wear is cosmetic and stays with each booster.",
                "Boya sonraki uçuşta değişir. Aşınma görseldir ve rokete özeldir.",
                "A pintura muda no próximo voo. O desgaste é visual e próprio de cada foguete.")
        text(c,desc,350f,363f,13f,muted,center=true,maxWidth=684f)
    }

    private fun flightLog(c:Canvas) {
        val total=career.flights(model)
        val pages=(total+PAGE_SIZE-1)/PAGE_SIZE
        text(c,PilotCareer.serials[model]+"   /   "+t("Flight log","Uçuş kaydı","Histórico"),2f,69f,18f,white,true,maxWidth=262f)
        text(c,t("Since 1.4   ·   Manual flights, excluding practice","1.4’ten beri   ·   Alıştırma dışındaki manuel uçuşlar",
            "Desde 1.4   ·   Voos manuais fora dos treinos"),2f,93f,12f,muted,maxWidth=464f)
        if(total==0) {
            box(c,0f,124f,700f,171f,base)
            text(c,t("No flights yet","Henüz uçuş yok","Nenhum voo até agora"),350f,187f,20f,mint,true,true)
            text(c,t("Fly this booster without AUTO to start its log.",
                "Kaydı başlatmak için bu roketi AUTO kullanmadan uçur.",
                "Voe com este foguete sem AUTO para começar o histórico."),350f,225f,14f,white,center=true,maxWidth=630f)
            return
        }
        career.log(model,0)?.let {
            text(c,t("First flight","İlk uçuş","Primeiro voo")+"   ·   "+L.date(it.day),
                272f,69f,12.5f,mint,true,maxWidth=211f)
        }
        val starts=floatArrayOf(10f,78f,213f,431f,535f,633f)
        val labels=listOf("Nº","UTC",t("Flight","Uçuş","Voo"),t("Score","Puan","Pontos"),
            t("Offset","Sapma","Desvio"),t("Fuel","Yakıt","Comb."))
        labels.forEachIndexed { i,s -> text(c,s,starts[i],120f,11.5f,gold,true) }
        for(i in 0 until PAGE_SIZE) {
            val index=total-1-logPage*PAGE_SIZE-i
            if(index<0) break
            val r=career.log(model,index) ?: continue
            val y=148f+37f*i
            box(c,0f,y-16f,700f,33f,base)
            val name=when(r.mode) {
                0 -> L.mission(r.mission)
                4 -> L.scenario(4)+" · "+L.mission(r.mission)
                else -> L.scenario(r.mode)
            }
            val score=if(r.success) r.score.toString() else t("Lost","Kayıp","Falhou")
            val fuel=if(r.mode==0) precision(r.fuel,PilotCareer.fuelTargets[r.mission].toFloat())
                else L.number(r.fuel,2)
            val fuelText=if(L.lang==L.TR) "%$fuel" else "$fuel%"
            val version=when(r.rules) { 140->"   ·   1.4"; 151->"   ·   1×"; else->"" }
            val values=listOf("#${index+1}",L.date(r.day),name+version,score,precision(r.offset,1f)+" m",fuelText)
            values.forEachIndexed { j,v ->
                val room=(starts.getOrNull(j+1) ?: 700f)-starts[j]-8f
                text(c,v,starts[j],y,13f,if(j==3) (if(r.success) mint else gold) else white,
                    j==3,maxWidth=room)
            }
        }
        text(c,"${logPage+1} / $pages",390f,350f,13f,muted,true,true,maxWidth=130f)
    }
}
