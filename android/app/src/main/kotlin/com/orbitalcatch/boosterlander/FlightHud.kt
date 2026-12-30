package com.orbitalcatch.boosterlander

import android.content.res.Resources
import android.graphics.*
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import kotlin.math.*
import com.orbitalcatch.boosterlander.FlightData as F

/** All positions use the same logical units for drawing and touch hit tests. */
internal class FlightHud(@Suppress("UNUSED_PARAMETER") res: Resources, private val b: FloatArray) {
    var goal=0
    var seriesNext=false
    var inSeries=false
    var companyRun=false
    var chiefTarget=false
    var slowUsed=false
    var fixedSpeed=false
    var demoGhost=false
    var ghostSlow=false
    var legacyDaily=false
    var practiceScenario=0
    var replayControl:FlightReplay?=null
    val replayBrake=RectF()
    val replayFinal=RectF()
    val replayPause=RectF()
    private val trimLesson get()=scenario in 1..3
    val canTrim get()=scenario!=2 && scenario!=10 && !engineLocked
    var freeSingleIgnition=false
    private val limitedIgnition get()=scenario==14 || (scenario==15 && freeSingleIgnition)
    private val engineLocked get()=limitedIgnition && b[F.IGNITION]<0f
    private val freeFlight get()=scenario==15
    private val deck get()=b[3]==2f
    var day=0
    var archiveFlight=false
    var oldBest=0
    var ghostOn=false
    var ghostBest=0
    var replayPass:FloatArray?=null
    val burnLog=BurnLog()
    val brake=RectF()
    val ghostToggle=RectF()
    val copyCode=RectF()
    val ghostOffer=RectF()
    val offerGhost get()=b[0] in 2f..3f && !training && !archiveFlight && b[F.ASSISTED]<.5f &&
        scenario!=4 && (b[50].toInt()>=oldBest || ghostBest>0)
    val menu=RectF()
    fun inviteCode()=Flights.code(day,if(!legacyDaily && b[0] in 2f..3f && b[F.ASSISTED]<.5f) b[50].toInt() else 0,fixedSpeed)
    val legs=RectF()
    val sas=RectF()
    val auto=RectF()
    val camera=RectF()
    val retry=RectF()
    val slow=RectF()
    val pause=RectF()
    val sound=RectF()
    val steerLeft=RectF()
    val steerRight=RectF()
    val throttle=RectF()
    val burn=RectF()
    val cut=RectF()
    val again=RectF()
    val next=RectF()
    val review=RectF()
    val share=RectF()
    val plus=RectF()
    val minus=RectF()
    private val scenario get()=b[F.SCENARIO].toInt()
    val resume=RectF()
    var unit=1f
        private set
    private var width=0f
    private var height=0f
    private var left=0f
    private var right=0f
    private var base=0f
    private val lessonIndex get()=if (scenario in 10..13) scenario-6 else scenario
    private val hd=Typeface.create("sans-serif-black",Typeface.NORMAL)
    private val normal=Typeface.create("sans-serif-medium",Typeface.NORMAL)
    private val t=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER }
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private val ln=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    private val path=Path()
    private val tmp=RectF()
    private val mint=0xff60f3db.toInt()
    private val blue=0xff8cdbff.toInt()
    private val gold=0xffffbc73.toInt()
    private val alert=0xffff8665.toInt()
    private val white=0xfff1f8ff.toInt()
    private val muted=0xffaec4de.toInt()
    private val ink=0xff051529.toInt()
    private val glass=0xce07182e.toInt()
    private val edge=0x7593b3d1
    private val throttleColors=LinearGradient(0f,0f,0f,155f,0xff68fae7.toInt(),0xff2686bb.toInt(),Shader.TileMode.CLAMP)
    private val flameColors=LinearGradient(0f,0f,0f,56f,0xffffc16c.toInt(),0xfffa7435.toInt(),Shader.TileMode.CLAMP)
    private val training get()=b[F.TRAINING]>.5f
    private val tower get()=b[34]>.5f

    fun layout(w:Float,h:Float,insetL:Float,insetR:Float) {
        unit=min((w-insetL-insetR)/685f,h/392f)
        width=w/unit
        height=h/unit
        left=insetL/unit+14f
        right=width-insetR/unit-14f
        base=height-70f
        menu.set(left,9f,left+57,45f)
        var x=right
        fun tool(r:RectF,size:Float) {
            r.set(x-size,9f,x,45f)
            x-=size+5f
        }
        tool(sound,43f)
        tool(pause,38f)
        tool(slow,46f)
        tool(retry,51f)
        tool(camera,49f)
        tool(auto,52f)
        tool(sas,43f)
        tool(legs,49f)
        val y=base-14f
        steerLeft.set(left,y-63,left+65,y)
        steerRight.set(left+74,y-63,left+139,y)
        throttle.set(right-47,y-155,right,y)
        cut.set(right-129,y-108,right-57,y-66)
        burn.set(right-129,y-56,right-57,y)
        val cx=right-182f
        val cy=(base+48f)/2
        again.set(cx-159,cy+43,cx-6,cy+85)
        next.set(cx+6,cy+43,cx+159,cy+85)
        review.set(cx-159,cy+87,cx-6,cy+123)
        share.set(cx+6,cy+87,cx+159,cy+123)
        trimLayout(y)
        replayPause.set(right-84,9f,right,48f)
        replayFinal.set(right-199,9f,right-90,48f)
        replayBrake.set(right-308,9f,right-205,48f)
        val mid=(left+right)*.5f
        resume.set(mid-96,cy+6,mid+96,cy+46)
        brake.set(right-171f,y-76f,right,y)
        ghostToggle.set(mid-96,cy+52,mid+96,cy+90)
        ghostOffer.set(left,cy+56f,left+213f,cy+97f)
        copyCode.set(left,cy+50f,left+213f,cy+108f)
    }

    // The scenario may change without resizing the canvas.
    private fun trimLayout(y: Float) {
        if (trimLesson) {
            plus.set(right-121,y-108,right-58,y-58)
            minus.set(right-121,y-50,right-58,y)
        } else {
            plus.set(right-99,y-157,right-57,y-115)
            minus.set(right-147,y-157,right-105,y-115)
        }
    }

    private fun label(c:Canvas, text:String, x:Float, y:Float, size:Float, color:Int=white,
                      bold:Boolean=false, spacing:Float=0f, maxW:Float=0f, align:Paint.Align=Paint.Align.CENTER) {
        t.typeface=if(bold) hd else normal
        t.textSize=size
        t.color=color
        t.textAlign=align
        t.letterSpacing=spacing
        if(maxW>0f) {
            val n=t.measureText(text)
            if(n>maxW) t.textSize=size*maxW/n
        }
        c.drawText(text,x,y-(t.ascent()+t.descent())*.5f,t)
    }

    private fun box(c:Canvas,r:RectF,bg:Int=glass,border:Int=edge,radius:Float=9f) {
        p.color=bg
        c.drawRoundRect(r,radius,radius,p)
        if(border!=0) {
            ln.strokeWidth=1f
            ln.color=border
            c.drawRoundRect(r,radius,radius,ln)
        }
    }

    private fun line(c:Canvas,x:Float,y:Float,x2:Float,y2:Float,color:Int,stroke:Float=1f) {
        ln.color=color
        ln.strokeWidth=stroke
        c.drawLine(x,y,x2,y2,ln)
    }

    private fun key(c:Canvas,r:RectF,text:String,on:Boolean=false,accent:Int=mint) {
        box(c,r,if(on) 0xe010373f.toInt() else glass,if(on) accent else 0x507b9cbf,8f)
        label(c,text,r.centerX(),r.centerY(),10.5f,if(on) accent else white,true,.035f,maxW=r.width()-5f)
    }

    private fun decimal(v:Float):String {
        val q=(v*10).roundToInt()
        return (if(q<0) "−" else "")+(abs(q)/10)+(if(L.lang==L.EN) "." else ",")+(abs(q)%10)
    }

    fun draw(c:Canvas,paused:Boolean,slowMo:Boolean,mutedSound:Boolean,leftHeld:Boolean,rightHeld:Boolean,
             burnHeld:Boolean,cutHeld:Boolean,record:Boolean,best:Int,grade:String,reason:String,
             replaying:Boolean,canReplay:Boolean,award:String,sharing:Boolean,offerLesson:Boolean) {
        c.withScale(unit,unit) {
            val phase=b[0].toInt()
            trimLayout(base-14f)
            val mid=(left+right)*.5f
            val title=if(scenario==0 || scenario==4) L.mission(b[1].toInt()) else L.scenario(scenario)
            key(c,menu,if(replaying) L.t("EXIT", "ÇIK", "SAIR") else L.t("‹  MENU", "‹  MENÜ", "‹  MENU"))
            val tag=when(scenario) {
                0 -> L.t("MISSION 0", "GÖREV 0", "MISSÃO 0")+(b[1].toInt()+1)
                1,2,3,10,11,12,13 -> L.t("LESSON", "DERS", "LIÇÃO")+" 0$lessonIndex   /   07"
                4 -> if(archiveFlight) L.t("ARCHIVE", "ARŞİV", "ARQUIVO") else L.t("DAILY FLIGHT", "GÜNLÜK UÇUŞ", "VOO DIÁRIO")
                14 -> L.t("SINGLE IGNITION", "TEK ATEŞLEME", "IGNIÇÃO ÚNICA")
                15 -> L.t("PRACTICE   /   NO SCORE","ALIŞTIRMA   /   PUANSIZ","TREINO   /   SEM PONTOS")
                8 -> L.t("LUNA   /   1.62 m/s²", "AY   /   1,62 m/s²", "LUA   /   1,62 m/s²")
                9 -> L.t("ARES   /   3.71 m/s²", "MARS   /   3,71 m/s²", "MARTE   /   3,71 m/s²")
                else -> L.t("CHALLENGE 0", "ÖZEL UÇUŞ 0", "DESAFIO 0")+(scenario-4)
            }
            if (phase>=2 && !replaying) {
                // The tower passes behind the heading during the debrief pan.
                tmp.set(menu.right+5f,7f,menu.right+min(legs.left-menu.right-1f,171f),47f)
                box(c,tmp,glass,0,8f)
            }
            label(c,tag,menu.right+13f,18f,9.3f,mint,true,.16f,maxW=legs.left-menu.right-20f,align=Paint.Align.LEFT)
            label(c,title,menu.right+13f,35f,16f,white,true,maxW=legs.left-menu.right-20,align=Paint.Align.LEFT)

            if (replaying) {
                replayControl?.let { replayBar(c,it) }
            } else if (phase==1) {
                if (!tower) key(c,legs,L.t("LEGS", "AYAK", "PERNAS"),b[29]>.5f,gold)
                if(scenario!=10) key(c,sas,"SAS",b[6]>.5f)
                key(c,auto,"AUTO",b[7]>.5f)
                key(c,camera,when(b[F.CAMERA].toInt()){1->L.t("WIDE", "GENİŞ", "AMPLA");2->L.t("LOCK", "KİLİT", "FIXA");else->L.t("CAM", "KAM", "CÂM")})
                key(c,retry,L.t("RETRY", "TEKRAR", "REPETIR"))
                if (scenario==11 || fixedSpeed) key(c,slow,"1×",true,blue)
                else if(scenario!=10) key(c,slow,L.t("0.5×", "0,5×", "0,5×"),slowMo,gold)
                key(c,pause,if(paused) "▶" else "II",paused,gold)
                key(c,sound,if(mutedSound) L.t("OFF", "KAPALI", "MUDO") else L.t("SFX", "SES", "SOM"),false)
                if (!paused) {
                    if(scenario==10) brakeLesson(c,burnHeld)
                    else {
                        instruments(c)
                        touch(c,leftHeld,rightHeld,burnHeld,cutHeld)
                        if(!trimLesson) flightMarkers(c)
                    }
                }
            }
            if(replaying) replayPass?.let { approach(c,it,70f) }
            telemetry(c)
            val cy=(base+48f)*.5f
            if (paused) {
                c.drawColor(0x50030919)
                val showGhost=!training && !archiveFlight
                tmp.set(mid-122,cy-58,mid+122,cy+if(showGhost) 107f else 63f)
                box(c,tmp,0xf2091b30.toInt(),edge,16f)
                label(c,L.t("Flight paused", "Uçuş duraklatıldı", "Voo em pausa"),mid,cy-25,22f,white,true,maxW=226f)
                box(c,resume,mint,0)
                label(c,L.t("RESUME", "DEVAM ET", "CONTINUAR"),mid,cy+26,13f,ink,true,.1f)
                if(showGhost) key(c,ghostToggle,ghostCaption(),ghostOn,blue)
            } else if (phase>=2 && !replaying) {
                debrief(c,cy)
                results(c,right-182f,cy,phase,record,best,grade,reason,canReplay,award,offerLesson)
            }
            if (sharing) {
                c.drawColor(0x9e03111f.toInt())
                tmp.set(mid-136,cy-52,mid+136,cy+52)
                box(c,tmp,0xff0a2038.toInt(),mint,12f)
                label(c,L.t("Preparing clip…", "Klip hazırlanıyor…", "Preparando vídeo…"),mid,cy-12,21f,white,true)
                label(c,L.t("Press Back to cancel", "İptal etmek için Geri’ye bas", "Volte para cancelar"),mid,cy+17,13f,mint)
            }
        }
    }

    private fun ghostCaption():String {
        val demo=demoGhost && b[0]==1f
        val title=if(demo) L.t("PILOT DEMO","ÖRNEK İZ","EXEMPLO") else
            L.t("RECORD GHOST","REKOR İZİ","FANTASMA")
        val improved=offerGhost && b[50].toInt()>oldBest
        val points=if(improved) b[50].toInt() else ghostBest
        val half=if(improved) slowUsed else ghostSlow
        val value=when {
            !ghostOn -> L.t("OFF","KAPALI","DESATIVADO")
            demo || points==0 -> L.t("ON","AÇIK","ATIVADO")
            else -> points.toString()+if(half) L.t("  0.5×","  0,5×","  0,5×") else ""
        }
        return "$title   /   $value"
    }

    private fun flightMarkers(c:Canvas) {
        var top=169f
        fun marker(text:String,col:Int) {
            tmp.set(left,top,left+144,top+23f)
            box(c,tmp,glass,0,7f)
            label(c,text,tmp.centerX(),top+11.5f,10.4f,col,true,.06f,132f)
            top+=28f
        }
        if(chiefTarget && b[F.ASSISTED]<.5f && !slowUsed) marker("★   1×   ≥   750",gold)
        if(freeFlight) marker(L.number(b[F.GRAVITY],2)+" m/s²",blue)
        if(b[F.ASSISTED]>.5f && b[7]<.5f) marker(L.t("ASSISTED","AUTO KULLANILDI","COM ASSISTÊNCIA"),gold)
        else if(ghostOn && (ghostBest>0 || demoGhost)) marker(ghostCaption(),blue)
        if(scenario==4 && goal>0 && !legacyDaily) marker(L.t("GOAL","HEDEF","META")+"   ≥   $goal",gold)
    }

    private fun replayBar(c: Canvas, clip: FlightReplay) {
        if (clip.hasBurn)
            key(c, replayBrake, L.t("LAST BURN","SON İTKİ","ÚLTIMO IMPULSO"), clip.showingBurn, gold)
        key(c, replayFinal, if (tower) L.t("TOWER PASS","KULE GEÇİŞİ","PASSAGEM")
            else L.t("APPROACH","YAKLAŞMA","APROXIMAÇÃO"), !clip.showingBurn)
        key(c, replayPause, if (clip.paused) L.t("▶  PLAY","▶  DEVAM","▶  INICIAR")
            else L.t("II  PAUSE","II  DURAKLAT","II  PAUSAR"), clip.paused, blue)
        val mid = (left+right)*.5f
        val x = mid-172f
        val y = base-46f
        tmp.set(x-12,y-7,mid+184,base-4)
        box(c,tmp,0xf006172a.toInt(),edge,10f)
        val direction = when {
            clip.turningLeft -> "←"
            clip.turningRight -> "→"
            else -> "–"
        }
        val command = when {
            clip.releaseFocus -> L.t("RELEASED","İTKİ BIRAKILDI","SOLTOU")
            clip.burning -> L.t("BURN","İTKİ","IMPULSO")
            clip.cutting -> L.t("CUT","KES","CORTE")
            else -> L.t("THROTTLE","GAZ","POTÊNCIA")+" "+L.percent((b[20]*100).roundToInt())
        }
        label(c,"T+"+L.number(b[F.TIME],2)+" s",x,y+9,12f,white,true,maxW=78f,align=Paint.Align.LEFT)
        label(c,L.t("STEER","YÖN","DIREÇÃO")+"  "+direction,mid-52,y+9,12f,blue,true,maxW=80f)
        label(c,command,mid+49,y+9,12f,if(clip.burning || clip.releaseFocus) gold else white,true,maxW=106f)
        label(c,L.t("0.5×","0,5×","0,5×"),mid+171,y+9,11f,muted,true,align=Paint.Align.RIGHT)
        line(c,x,y+28,x+344,y+28,0xff3b506b.toInt(),4f)
        if (clip.hasBurn && clip.burnEnd>clip.burnStart)
            line(c,x+344*clip.burnStart,y+28,x+344*clip.burnEnd,y+28,gold,5f)
        val cursor=x+344*clip.progress
        line(c,cursor,y+21,cursor,y+35,white,3f)
    }

    private fun brakeLesson(c:Canvas,held:Boolean) {
        val stage=b[F.BRAKE_STAGE].toInt()
        val auto=b[7]>.5f
        val accent=when(stage) { 1,2 -> gold;4,6 -> alert;else -> mint }
        val top=brake.top-119f
        val x=brake.centerX()
        tmp.set(brake.left,top,brake.right,brake.top-10f)
        box(c,tmp,0xed07192e.toInt(),edge,13f)
        label(c,if(auto) L.t("DEMO","GÖSTERİ","DEMONSTRAÇÃO") else
            L.t("BRAKE TIMING","FREN ZAMANLAMASI","HORA DE FREAR"),x,top+17f,10f,blue,true,.11f,150f)
        val cue=when(stage) {
            0 -> L.t("Get ready","Hazır ol","Prepare-se")
            1 -> L.t("Hold BURN","İTKİ’ye basılı tut","Segure IMPULSO")
            2 -> L.t("Keep holding","Basılı tut","Continue segurando")
            3 -> L.t("Release now!","Şimdi bırak!","Solte agora!")
            4 -> L.t("Too early","Erken bıraktın","Cedo demais")
            5 -> L.t("On time","Tam zamanında","Na hora certa")
            else -> L.t("Too late","Geç bıraktın","Tarde demais")
        }
        label(c,cue,x,top+42,18.5f,accent,true,maxW=151f)
        val lo=x-70
        val hi=x+70
        // Magnify the final part of the hold so the four valid release ticks are visible.
        val fraction=when(val seconds=b[F.BRAKE_HOLD]) {
            in 0f..0.75f -> seconds*.8f
            else -> .60f+((seconds-.75f)*4.5f).coerceAtMost(.4f)
        }
        val y=top+67f
        line(c,lo,y,hi,y,0xff30435a.toInt(),8f)
        val first=lo+140*.7125f
        val last=lo+140*.8625f
        line(c,first,y,last,y,mint,8f)
        line(c,first,y-7,first,y+7,mint,1.5f)
        line(c,last,y-7,last,y+7,mint,1.5f)
        val cursor=lo+fraction*140f
        line(c,cursor,y-10,cursor,y+10,ink,6f)
        line(c,cursor,y-9,cursor,y+9,white,3f)
        val detail=when(stage) {
            0 -> L.t("Ignition in ","Frene kalan ","Frenagem em ")+decimal((5f-b[F.TIME]).coerceAtLeast(0f))+" s"
            1,2,3 -> L.t("Release in the green zone","Yeşil alanda bırak","Solte na faixa verde")
            else -> L.t("Burn  ","İtki  ","Impulso  ")+L.number(b[F.BRAKE_HOLD],3)+" s"
        }
        label(c,detail,x,top+91,11f,white,true,maxW=151f)
        val hot=stage==3 || stage==1 || (stage==2 && (held || auto))
        box(c,brake,if(hot) accent else glass,if(stage>3) edge else accent,15f)
        val text=when {
            stage==3 -> L.t("RELEASE","BIRAK","SOLTE")
            stage>3 -> L.t("COAST","SÜZÜLÜŞ","PLANANDO")
            else -> L.t("BURN","İTKİ","IMPULSO")
        }
        label(c,text,x,brake.centerY(),19f,if(hot) ink else if(stage>3) muted else gold,true,.11f,149f)
    }

    private fun instruments(c:Canvas) {
        val wind=if (b[5]<-.1f) "← " else if (b[5]>.1f) "→ " else ""
        val at=left+10f
        tmp.set(left,57f,left+144f,102f)
        box(c,tmp,0xbb051427.toInt(),0x394f7a9a,8f)
        label(c,L.t("WIND", "RÜZGÂR", "VENTO"),at,69f,9.5f,muted,true,.12f,align=Paint.Align.LEFT)
        label(c,wind+decimal(abs(b[5]))+" m/s",at,87f,14f,white,true,align=Paint.Align.LEFT)
        line(c,left+88f,66f,left+88f,93f,0x4a91aec8)
        label(c,L.t("LOAD", "YÜK", "CARGA"),left+116f,69f,9.5f,muted,true,.10f)
        label(c,decimal(b[32])+" g",left+116f,87f,13f,white,true)
        if(trimLesson) {
            val aligned=abs(b[48])<=b[F.MAX_OFFSET]
            val set=abs(b[20]-.35f)<.004f
            val text=when {
                b[7]>.5f && scenario==3 && !set -> L.t("Watch the throttle rise", "Gazın artışını izle", "Veja a potência subir")
                b[7]>.5f && scenario!=1 && b[F.TIME]<2f -> L.t("Watch for a short LEFT tap", "Kısa SOL dokunuşu izle", "Veja o toque à esquerda")
                b[7]>.5f && scenario!=1 && b[F.TIME]<2.55f -> L.t("Tap LEFT, then release", "SOLA dokun ve bırak", "Toque à esquerda e solte")
                b[7]>.5f && scenario!=1 -> L.t("Let SAS level the booster", "SAS roketi düzeltsin", "Deixe o SAS estabilizar")
                b[7]>.5f -> L.t("Watch the throttle and pins", "Gazı ve pimleri izle", "Observe potência e pinos")
                !set -> if(b[20]<.35f) L.t("Tap + to reach 35%", "%35 için + tuşuna bas", "Toque em + até 35%") else L.t("Tap − to return to 35%", "%35 için − tuşuna bas", "Toque em − até 35%")
                scenario!=1 && b[15]<-.005f -> L.t("Release and let SAS level", "Bırak, SAS dengeye alsın", "Solte e deixe o SAS agir")
                scenario!=1 && b[13]>.52f -> L.t("Tap LEFT once, then release", "SOLA bir kez dokun", "Toque uma vez à esquerda")
                scenario!=1 && b[13]<-1f -> L.t("Tap RIGHT to slow drift", "Kaymayı azaltmak için SAĞ", "Toque à direita para frear")
                !aligned -> L.t("Steer to center the marker", "Oklarla işareti ortala", "Centralize com as setas")
                b[49]>13 -> L.t("Hold 35% and stay level", "Gazı %35’te, roketi dik tut", "Mantenha 35% e fique reto")
                else -> L.t("Keep the pins over the arms", "Pimleri kollarda ortala", "Alinhe pinos e braços")
            }
            tmp.set(left,109f,left+171,164f)
            box(c,tmp,0xe3071b30.toInt(),if(set) mint else gold)
            label(c,if(!set) L.t("THROTTLE", "GAZ", "POTÊNCIA") else if(b[49]>13) L.t("ALIGNMENT", "HİZALAMA", "ALINHAMENTO") else L.t("CATCH", "YAKALAMA", "CAPTURA"),
                at,124f,10f,if(set) mint else gold,true,.12f,align=Paint.Align.LEFT)
            label(c,text,at,145f,12f,white,true,maxW=152f,align=Paint.Align.LEFT)
        } else {
            guidance(c)
        }
    }

    private fun guidance(c: Canvas) {
        val cue=b.thrustCue()
        val eta=b[F.BURN_ETA]
        val auto=b[7]>.5f
        val landingLesson=scenario in 12..13
        val adjust=landingLesson && b[F.TIME]<4.5f && abs(b[20]-.32f)>.004f && b[30]>85f
        val needLegs=!tower && b[29]<.5f && b[30]<(if(landingLesson) 160f else 115f)
        val full=cue==ThrustCue.PRESS || cue==ThrustCue.HOLD || cue==ThrustCue.RELEASE
        val info=when {
            cue==ThrustCue.LOCKED -> L.t("NO RESTART","MOTOR KİLİTLİ","SEM REIGNIÇÃO")
            auto && scenario==11 && full -> L.t("AUTO  /  BURN","AUTO  /  İTKİ","AUTO  /  IMPULSO")
            auto && landingLesson -> L.t("AUTO  /  Legs + 32%","AUTO  /  Ayak ve %32","AUTO  /  Pernas e 32%")
            auto -> L.t("AUTO  /  Tracking","AUTO  /  Takip","AUTO  /  Controle")
            cue==ThrustCue.RELEASE -> L.t("RELEASE BURN","İTKİ’Yİ BIRAK","SOLTE IMPULSO")
            cue==ThrustCue.HOLD -> L.t("HOLD BURN","İTKİ’Yİ TUT","SEGURE IMPULSO")
            cue==ThrustCue.PRESS -> L.t("PRESS BURN","İTKİ’YE BAS","APERTE IMPULSO")
            adjust -> L.t("SET THROTTLE 32%","GAZI %32 YAP","AJUSTE A 32%")
            cue==ThrustCue.THROTTLE -> L.t("RAISE THROTTLE","GAZI ARTIR","AUMENTE A POTÊNCIA")
            needLegs -> L.t("DEPLOY LEGS","AYAKLARI AÇ","ABRA AS PERNAS")
            cue==ThrustCue.READY -> L.t("GET READY","İTKİ’YE HAZIR OL","PREPARE-SE")
            cue==ThrustCue.DONE && b[F.TIME]<7f -> L.t("BURN COMPLETE","İTKİ TAMAM","IMPULSO CONCLUÍDO")
            scenario==11 && b[F.TIME]<4f -> L.t("WAIT FOR BURN","İTKİ’Yİ BEKLE","AGUARDE O IMPULSO")
            limitedIgnition && b[F.IGNITION]==1f -> L.t("ONE IGNITION","TEK ATEŞLEME","UMA IGNIÇÃO")
            limitedIgnition -> L.t("KEEP ENGINE ON","MOTORU KESME","MANTENHA LIGADO")
            deck && abs(b[13])>b[F.MAX_DRIFT] -> L.t("MATCH THE SHIP","HIZINI GEMİYE UYDUR","IGUALE A VELOCIDADE")
            abs(b[48])<=b[F.MAX_OFFSET] -> L.t("ON CENTER","MERKEZDE","NO CENTRO")
            else -> L.t("ALIGN TO TARGET","HEDEFE HİZALA","ALINHE AO ALVO")
        }
        val detail=when {
            auto && scenario==11 && cue==ThrustCue.RELEASE -> L.t("Release on green","Yeşilde bırak","Solte no verde")
            cue==ThrustCue.LOCKED -> L.t("NO RESTART","MOTOR KİLİTLİ","SEM REIGNIÇÃO")
            auto && scenario==11 && full -> L.t("Hold BURN","İTKİ’yi basılı tut","Segure IMPULSO")
            auto && scenario==11 && eta>0f -> L.t("BURN in ","İTKİ’ye ","IMPULSO em ")+L.number(eta,1)+" s"
            auto && landingLesson -> L.t("Watch the throttle","Gazı izle","Observe a potência")
            auto -> L.t("Watch the controls","Kumandaları izle","Veja os comandos")
            engineLocked -> L.t("Ignition spent","Ateşleme bitti","Ignição esgotada")
            cue==ThrustCue.RELEASE -> L.t("Let go now","Hemen bırak","Solte agora")
            limitedIgnition && b[20]<.02f && full -> L.t("Set throttle first","Önce gazı ayarla","Ajuste a potência")
            cue==ThrustCue.HOLD && eta>=0 -> L.t("Release in ","Bırakmaya ","Solte em ")+L.number(eta,2)+" s"
            cue==ThrustCue.HOLD -> L.t("Wait for release","Bırak işaretini bekle","Aguarde o sinal")
            cue==ThrustCue.PRESS -> L.t("Hold the button","Basılı tut","Mantenha pressionado")
            adjust -> if (b[20]<.32f) L.t("Tap +1%","Artı tuşuna dokun","Toque em +1%")
                else L.t("Tap −1%","Eksi tuşuna dokun","Toque em −1%")
            cue==ThrustCue.THROTTLE -> L.t("Move slider up ↑","Sürgüyü yukarı çek ↑","Deslize para cima ↑")
            needLegs -> L.t("Auto below 75 m","75 m altında otomatik","Auto abaixo de 75 m")
            scenario==11 && b[F.TIME]<1.8f -> L.t("Instructor steering","Eğitmen yön veriyor","Instrutor no controle")
            limitedIgnition && cue!=ThrustCue.READY -> L.t("Cut locks the engine","KES motoru kilitler","Corte trava o motor")
            landingLesson && cue!=ThrustCue.READY && deck -> L.t("Match deck speed","Hızını gemiye uydur","Iguale a velocidade")
            cue!=ThrustCue.DONE && eta>=0 -> L.t("BURN in ","İTKİ’ye ","IMPULSO em ")+L.number(eta,1)+" s"
            deck -> L.t("Speed relative to deck","Hız güverteye göre","Velocidade relativa")
            scenario==12 -> L.t("Ease onto the pad","Piste yavaşça in","Pouse devagar")
            b[F.BURN_ALT]>0 && b[14]<-8f -> L.t("BURN at ","İTKİ irtifası ","IMPULSO a ")+b[F.BURN_ALT].roundToInt()+" m"
            else -> L.t("Stay upright","Roketi dik tut","Fique na vertical")
        }
        val warning = full || cue==ThrustCue.THROTTLE || engineLocked || (!auto && needLegs)
        val color=if(cue==ThrustCue.RELEASE) mint else if(warning || cue==ThrustCue.READY) gold else mint
        tmp.set(left,109f,left+144,162f)
        box(c,tmp,if(warning && color==gold) 0xe951241d.toInt() else glass,color)
        label(c,info,tmp.centerX(),126f,12f,color,true,.04f,132f)
        label(c,detail,tmp.centerX(),146f,11f,white,true,maxW=132f)
    }

    private fun touch(c:Canvas,l:Boolean,r:Boolean,boost:Boolean,stop:Boolean) {
        fun arrow(rect:RectF,dir:Float,held:Boolean) {
            box(c,rect,if(held) mint else 0xc804172e.toInt(),if(held) white else 0xa4acd6ed.toInt(),16f)
            val x=rect.centerX()
            val y=rect.centerY()
            val col=if(held) ink else white
            ln.strokeJoin=Paint.Join.ROUND
            ln.strokeCap=Paint.Cap.ROUND
            path.rewind()
            path.moveTo(x-4f*dir,y-10f)
            path.lineTo(x+7f*dir,y)
            path.lineTo(x-4f*dir,y+10)
            ln.color=col
            ln.strokeWidth=3.7f
            c.drawPath(path,ln)
            ln.strokeCap=Paint.Cap.BUTT
        }
        arrow(steerLeft,-1f,l)
        arrow(steerRight,1f,r)
        if(trimLesson) {
            if(scenario==2) {
                tmp.set(burn.left,burn.top,burn.right,burn.bottom)
                box(c,tmp,glass,edge)
                label(c,L.t("THROTTLE", "GAZ", "POTÊNCIA"),tmp.centerX(),tmp.centerY()-9,9f,muted,true)
                label(c,"AUTO",tmp.centerX(),tmp.centerY()+9,13f,mint,true)
            } else {
                for (button in arrayOf(plus,minus)) {
                    val toward=if(button===plus) b[20]<.346f else b[20]>.354f
                    box(c,button,if(toward) mint else glass,if(toward) 0 else edge)
                    label(c,if(button===plus) "+" else "−",button.centerX(),button.centerY(),25f,if(toward) ink else white,true)
                }
            }
        } else {
            val cue=b.thrustCue()
            if(canTrim) {
                val trim=scenario in 12..13 && b[F.TIME]<4.5f && b[30]>85f && b[7]<.5f
                key(c,minus,if(L.lang==L.TR) "−%1" else "−1%",trim && b[20]>.324f)
                key(c,plus,if(L.lang==L.TR) "+%1" else "+1%",cue==ThrustCue.THROTTLE || (trim && b[20]<.316f),gold)
            }
            key(c,cut,L.t("MECO", "KES", "CORTAR"),stop,alert)
            c.withTranslation(burn.left,burn.top) {
                p.color=white
                when {
                    cue==ThrustCue.RELEASE -> p.color=mint
                    engineLocked -> p.color=muted
                    boost || cue==ThrustCue.PRESS -> p.color=white
                    else -> p.shader=flameColors
                }
                c.drawRoundRect(0f,0f,burn.width(),burn.height(),12f,12f,p)
                p.shader=null
                path.rewind()
                path.moveTo(36f,7f)
                path.cubicTo(36f,13f,26f,16f,29f,23f)
                path.cubicTo(30f,30f,44f,30f,44f,21f)
                path.quadTo(44f,16f,41f,14f)
                path.lineTo(40f,18f)
                path.close()
                p.color=ink
                c.drawPath(path,p)
                val title=when(cue) {
                    ThrustCue.PRESS -> L.t("BURN","İTKİ","IMPULSO")
                    ThrustCue.RELEASE -> L.t("RELEASE","BIRAK","SOLTE")
                    ThrustCue.HOLD -> L.t("HOLD","TUT","SEGURE")
                    ThrustCue.LOCKED -> L.t("LOCKED","KİLİTLİ","TRAVADO")
                    else -> L.t("BURN", "İTKİ", "IMPULSO")
                }
                label(c,title,36f,41f,13f,ink,true,.045f,maxW=64f)
            }
            if(cue>=ThrustCue.READY && cue<=ThrustCue.RELEASE) {
                tmp.set(burn)
                tmp.inset(-3f,-3f)
                ln.color=if(cue==ThrustCue.RELEASE) mint else gold
                ln.strokeWidth=if(cue==ThrustCue.READY) 1.6f else 3f
                c.drawRoundRect(tmp,14f,14f,ln)
                val eta=b[F.BURN_ETA]
                if(eta>=0f) {
                    val q=1f-(eta/if(cue==ThrustCue.READY) 1.5f else .8f).coerceIn(0f,1f)
                    val progressColor=ln.color
                    line(c,burn.left,burn.bottom+8,burn.right,burn.bottom+8,edge,4f)
                    line(c,burn.left,burn.bottom+8,burn.left+burn.width()*q,burn.bottom+8,progressColor,4f)
                }
            }
        }
        box(c,throttle,0xdc06182b.toInt(),if(!trimLesson && b.thrustCue()==ThrustCue.THROTTLE) gold else 0x99afcee0.toInt(),12f)
        val value=b[20].coerceIn(0f,1f)
        val y=throttle.bottom-throttle.height()*value
        c.withTranslation(throttle.left,throttle.top) {
            p.color=white
            p.shader=throttleColors
            val limit=(throttle.height()*(1-value)).coerceIn(4f,throttle.height()-5f)
            if(value>.015f) c.drawRoundRect(4f,limit,throttle.width()-4f,throttle.height()-4,7f,7f,p)
            p.shader=null
        }
        for(i in 1..9) {
            val mark=throttle.bottom-i*.1f*throttle.height()
            line(c,throttle.left+6,mark,throttle.left+if(i==5) 19f else 11f,mark,0x88ffffff.toInt())
        }
        if(trimLesson || scenario in 12..13) {
            val aim=throttle.bottom-throttle.height()*(if(trimLesson) .35f else .32f)
            line(c,throttle.left-4,aim,throttle.right+4,aim,gold,3f)
        }
        val bar=y.coerceIn(throttle.top+6,throttle.bottom-6)
        line(c,throttle.left+7,bar,throttle.right-7,bar,ink,5f)
        line(c,throttle.left+7,bar,throttle.right-7,bar,white,3f)
        tmp.set(throttle.left-2,throttle.top-27,throttle.right+2,throttle.top-4)
        box(c,tmp,glass,0,7f)
        label(c,L.percent((value*100).roundToInt()),throttle.centerX(),throttle.top-15,13f,white,true)
    }

    private fun telemetry(c:Canvas) {
        val width=right-left
        val y=base
        p.color=0xf5051122.toInt()
        c.drawRect(0f,y,this.width,height,p)
        line(c,0f,y,this.width,y,0x9581b1ce.toInt(),.8f)
        val ended=b[0]>=2
        val sample=replayPass ?: b
        val pass=replayPass!=null || (ended && b.missedPass)
        val fall=if(pass) sample[F.PASS_VY] else if(ended) b[F.IMPACT_VY] else b[14]
        val tilt=if(pass) sample[F.PASS_TILT] else if(ended) b[F.IMPACT_TILT] else Math.toDegrees(b[15].toDouble()).toFloat()
        val vx=if(pass) sample[F.PASS_VX] else if(ended) b[F.IMPACT_VX] else b[13]
        val drift=abs(vx)
        val spin=if(pass) abs(sample[F.PASS_SPIN]) else if(ended) abs(b[F.IMPACT_SPIN]) else abs(b[F.SPIN])
        val safeTilt=abs(tilt)<=b[F.MAX_TILT] && (b[F.MAX_SPIN]==0f || spin<=b[F.MAX_SPIN])
        fun stat(x:Float,caption:String,value:String,color:Int,w:Float) {
            label(c,caption,x,y+19,9.8f,muted,true,.105f,w)
            label(c,value,x,y+43,18.5f,color,true,0f,w)
        }
        fun sep(at:Float) = line(c,left+width*at,y+15,left+width*at,y+55,0x454f7898)
        if(pass) stat(left+width*.057f,L.t("PIN HEIGHT","PİM FARKI","ALT. PINO"),L.number(sample[F.PASS_DY],2)+" m",white,width*.102f)
        else stat(left+width*.057f,L.t("ALTITUDE", "İRTİFA", "ALTITUDE"),max(0f,b[30]).roundToInt().toString()+" m",white,width*.102f)
        sep(.116f)
        stat(left+width*.190f,if(deck) L.t("REL. TO DECK","GÜVERTEYE GÖRE","REL. AO CONVÉS") else if(pass) L.t("AT ARMS","KOLLARDA","NOS BRAÇOS") else if(ended) L.t("IMPACT", "TEMAS", "IMPACTO") else L.t("VERT SPEED", "DİKEY HIZ", "VEL. VERT."),(if(ended || pass) precision(fall,b[F.MAX_FALL]) else decimal(fall))+" m/s",
            if((if(ended || pass) fall else -fall)<=b[F.MAX_FALL]) mint else alert,width*.134f)
        sep(.264f)
        stat(left+width*.318f,L.t("TILT", "EĞİM", "INCLINAÇÃO"),(if(ended || pass) precision(tilt,b[F.MAX_TILT]) else decimal(tilt))+"°",if(safeTilt) mint else alert,width*.1f)
        sep(.373f)
        val l=left+width*.395f
        val r=left+width*.632f
        val cx=(l+r)*.5f
        val offset=if(ended || pass) sample.reportDx else b[48]
        val target=b[F.MAX_OFFSET]
        val centered=abs(offset)<=target
        val range=if(tower) 25f else 55f
        val half=(r-l)*.5f
        val marker=cx+half*(offset/range).coerceIn(-1f,1f)
        label(c,if(pass) L.t("CLOSEST PASS","EN YAKIN GEÇİŞ","MAIOR PROXIMIDADE") else if(tower) L.t("TOWER ALIGNMENT", "KULE HİZASI", "ALINHAMENTO DA TORRE") else if(b[3]==2f) L.t("DECK ALIGNMENT", "GÜVERTE HİZASI", "ALINHAMENTO DO CONVÉS") else L.t("PAD ALIGNMENT", "PİST HİZASI", "ALINHAMENTO DA BASE"),
            cx,y+15f,9.8f,muted,true,.10f,r-l)
        line(c,l,y+33,r,y+33,0xff273e59.toInt(),6f)
        line(c,cx-target/range*half,y+33,cx+target/range*half,y+33,0xff16786d.toInt(),7f)
        line(c,cx,y+26,cx,y+40,white)
        p.color=if(centered) mint else gold
        c.drawCircle(marker,y+33,4.6f,p)
        label(c,"Δ "+(if(ended || pass) offsetText(offset,target) else decimal(offset))+" m",l,y+52,10.6f,if(centered) mint else gold,true,maxW=half-2,align=Paint.Align.LEFT)
        label(c,driftArrow(vx)+(if(ended || pass) precision(drift,b[F.MAX_DRIFT]) else decimal(drift))+" m/s",r,y+52,10.6f,if(drift<=b[F.MAX_DRIFT]) mint else gold,true,maxW=half-2,align=Paint.Align.RIGHT)
        sep(.653f)
        val engines=b[22].toInt()
        val ex=left+width*.712f
        label(c,L.t("ENGINES", "MOTORLAR", "MOTORES"),ex,y+19,9.6f,muted,true,.08f,width*.102f)
        val count=if(tower) 33 else if(scenario in 8..9) 3 else 9
        label(c,engines.toString()+" / "+count,ex,y+43,16f,if(engines>0) gold else white,true,maxW=width*.093f)
        sep(.772f)
        fun bar(v:Float,name:String,py:Float,color:Int,fuel:Boolean=false) {
            val x=left+width*.794f
            val w=right-x-4f
            label(c,name,x,py,9.7f,muted,true,.10f,w*.62f,Paint.Align.LEFT)
            val shown=if(ended && fuel) {
                val target=if(scenario==0) PilotCareer.fuelTargets[b[1].toInt()].toFloat() else 0f
                fuelText(b[F.FUEL_LEFT],target)
            } else L.percent((v*100).roundToInt())
            label(c,shown,x+w,py,11f,white,true,maxW=w*.37f,align=Paint.Align.RIGHT)
            line(c,x,py+11,x+w,py+11,0xff29415c.toInt(),4f)
            line(c,x,py+11,x+w*v.coerceIn(0f,1f),py+11,color,4f)
        }
        bar(b[21],L.t("THRUST", "İTKİ", "EMPUXO"),y+15,gold)
        bar(if(ended) b[F.FUEL_LEFT]*.01f else b[31],L.t("FUEL", "YAKIT", "COMBUSTÍVEL"),y+43,if(b[31]<.2f) alert else mint,fuel=true)
    }

    private fun fuelText(value:Float,limit:Float):String {
        val n=precision(value,limit)
        return if(L.lang==L.TR) "%$n" else "$n%"
    }
    private fun signed(dx:Float)= (if(dx>0) "+" else "") + offsetText(dx,b[F.MAX_OFFSET])+" m"

    private fun approach(c:Canvas,data:FloatArray,top:Float) {
        tmp.set(left,top,left+213,top+73f)
        box(c,tmp,0xed07192e.toInt(),gold,11f)
        val x=left+12f
        label(c,L.t("CLOSEST PASS","EN YAKIN GEÇİŞ","MAIOR PROXIMIDADE")+"   /   "+
            L.number(data[F.PASS_TIME],2)+" s",x,top+15f,10f,gold,true,.055f,190f,Paint.Align.LEFT)
        label(c,"Δ "+signed(data[F.PASS_DX])+"    ·    "+precision(data[F.PASS_VY],data[F.MAX_FALL])+" m/s",
            x,top+36f,14f,white,true,maxW=189f,align=Paint.Align.LEFT)
        val limit=L.t("Limit","Sınır","Limite")
        label(c,"$limit    "+L.number(data[F.MAX_OFFSET],2)+" m    ·    "+L.number(data[F.MAX_FALL],2)+" m/s",
            x,top+57f,11f,muted,true,maxW=189f,align=Paint.Align.LEFT)
    }

    private fun scores(c:Canvas,top:Float) {
        tmp.set(left,top,left+213f,top+92f)
        box(c,tmp,0xf407192e.toInt(),edge,10f)
        fun row(y:Float,title:String,index:Int,limit:Int) {
            val n=b[index].roundToInt()
            val x=left+92
            label(c,title,left+11,y,11.5f,white,true,maxW=74f,align=Paint.Align.LEFT)
            line(c,x,y,x+45,y,0xff2a435f.toInt(),5f)
            line(c,x,y,x+45*(n.toFloat()/limit).coerceIn(0f,1f),y,if(n==limit) mint else blue,5f)
            label(c,"$n / $limit",left+202,y,11f,if(n==limit) mint else white,true,maxW=59f,align=Paint.Align.RIGHT)
        }
        row(top+15,L.t("Speed","Hız","Velocidade"),F.SCORE_SPEED,320)
        row(top+36,L.t("Tilt","Eğim","Inclinação"),F.SCORE_ANGLE,280)
        row(top+57,L.t("Center","Merkez","Precisão"),F.SCORE_CENTER,260)
        row(top+78,L.t("Fuel","Yakıt","Combustível"),F.SCORE_FUEL,140)
    }

    private fun campaignDetails(c: Canvas,top:Float) {
        val target=PilotCareer.fuelTargets[b[1].toInt()]
        val fuel=b[F.FUEL_LEFT]
        val centered=b[F.IMPACT_OFFSET]<1f
        tmp.set(left,top,left+213,top+68f)
        box(c,tmp,0xf407192e.toInt(),edge,10f)
        fun lineItem(y:Float,name:String,value:String,color:Int) {
            label(c,name,left+11,y,10.2f,color,true,maxW=90f,align=Paint.Align.LEFT)
            label(c,value,left+202,y,11f,white,true,maxW=99f,align=Paint.Align.RIGHT)
        }
        lineItem(top+14,L.t("Center medal","Merkez madalyası","Precisão"),
            offsetText(b[F.IMPACT_OFFSET],b[F.MAX_OFFSET])+" m / < 1 m",if(centered) mint else gold)
        lineItem(top+34,L.t("Fuel medal","Yakıt madalyası","Combustível"),
            fuelText(fuel,target.toFloat())+" / ≥ "+L.percent(target),if(fuel>=target) mint else gold)
        if(burnLog.start>=0) lineItem(top+54,L.t("Last burn","Son itki","Último impulso"),
            "T+"+L.number(burnLog.start,2)+" · "+L.number(burnLog.duration,2)+" s",blue)
        else lineItem(top+54,L.t("Last burn","Son itki","Último impulso"),"—",muted)
    }

    private fun debrief(c:Canvas,cy:Float) {
        val x=left+12f
        var top=cy-117f
        val manual=b[F.ASSISTED]<.5f
        fun pair(name:String,value:String,color:Int=blue) {
            tmp.set(left,top,left+213f,top+48)
            box(c,tmp,0xe607192e.toInt(),edge,10f)
            label(c,name,x,top+13f,9.5f,color,true,.09f,189f,Paint.Align.LEFT)
            label(c,value,x,top+32f,13f,white,true,maxW=189f,align=Paint.Align.LEFT)
            top+=54f
        }
        val scored=b[0] in 2f..3f && !freeFlight && !legacyDaily
        if(scored) {
            scores(c,top)
            top+=98f
        }
        if(b.missedPass) {
            approach(c,b,top)
            top+=80f
            pair(L.t("LATER IMPACT","SONRAKİ TEMAS","IMPACTO POSTERIOR")+"   /   "+L.number(b[F.TIME],2)+" s",
                "Δ "+signed(b[F.IMPACT_DX])+"    ·    "+L.number(b[F.IMPACT_VY],2)+" m/s",muted)
        }
        if(scenario==4) {
            val goalText=when {
                legacyDaily -> L.t("Legacy practice · No score","Eski davet · Puansız","Treino antigo · Sem pontos")
                !manual -> L.t("AUTO · No challenge score","AUTO · Hedefe sayılmaz","AUTO · Fora do desafio")
                goal==0 -> L.t("Land safely","Güvenli iniş","Pouse em segurança")
                b[0]==4f -> L.t("Goal","Hedef","Meta")+"   ≥   $goal"
                b[50].toInt()>=goal -> "✓   "+b[50].toInt()+"   ≥   $goal"
                else -> b[50].toInt().toString()+"   /   $goal   (−"+(goal-b[50].toInt())+")"
            }
            if(!b.missedPass) pair(Flights.date(day)+"   ·   UTC",goalText,gold)
            else if(goal>0 && !legacyDaily) label(c,L.t("GOAL","HEDEF","META")+"  ≥  $goal",left+106f,cy+32,12f,white,true)
            tmp.set(copyCode)
            box(c,tmp,0xee0a2237.toInt(),mint,10f)
            label(c,L.t("TAP TO COPY","KODU KOPYALA","TOQUE PARA COPIAR"),tmp.centerX(),tmp.top+17,10f,mint,true,.1f,191f)
            label(c,inviteCode(),tmp.centerX(),tmp.top+39,14f,white,true,maxW=190f)
            return
        }
        if(scenario==0 && manual && scored) {
            campaignDetails(c,top)
        } else if(scenario==10) {
            val label=when(b[F.BRAKE_STAGE].toInt()) {
                4 -> L.t("EARLY RELEASE","ERKEN BIRAKTIN","SOLTOU CEDO")
                5 -> L.t("ON TIME","TAM ZAMANINDA","NA HORA CERTA")
                else -> L.t("LATE RELEASE","GEÇ BIRAKTIN","SOLTOU TARDE")
            }
            pair(label,L.t("Burn","İtki","Impulso")+"   "+L.number(b[F.BRAKE_HOLD],3)+" s",
                if(b[F.BRAKE_STAGE]==5f) mint else gold)
        } else if(scenario==11) {
            pair(L.t("FULL-SPEED BURN","TAM HIZDA İTKİ","IMPULSO EM TEMPO REAL"),
                L.number(b[F.BRAKE_HOLD],3)+" s",if(scored) mint else gold)
        } else if(freeFlight && !b.missedPass) {
            pair(L.t("FREE FLIGHT","SERBEST UÇUŞ","VOO LIVRE"),
                L.mission(b[1].toInt())+" · "+L.number(b[F.GRAVITY],2)+" m/s²")
        } else if(manual && burnLog.start>=0) {
            pair(L.t("LAST BURN","SON İTKİ","ÚLTIMO IMPULSO"),
                "T+"+L.number(burnLog.start,2)+" s    ·    "+L.number(burnLog.duration,2)+" s")
        }
        if(offerGhost) key(c,ghostOffer,ghostCaption(),ghostOn,blue)
    }

    private fun results(c:Canvas,x:Float,y:Float,phase:Int,record:Boolean,best:Int,grade:String,
                        reason:String,canReplay:Boolean,award:String,offerLesson:Boolean) {
        val won=phase!=4
        val accent=if(won) mint else alert
        c.drawColor(0x15040913)
        tmp.set(x-182,y-117,x+182,y+if(canReplay) 124f else 104f)
        box(c,tmp,0xf6091a2e.toInt(),0x907094b0.toInt(),17f)
        val mode=when {
            companyRun -> L.t("COMPANY CONTRACT","ŞİRKET SÖZLEŞMESİ","CONTRATO DA EMPRESA")
            freeFlight -> L.t("FREE FLIGHT","SERBEST UÇUŞ","VOO LIVRE")
            legacyDaily -> L.t("ARCHIVE","ARŞİV","ARQUIVO")
            training -> if(b[F.ASSISTED]>.5f) L.t("DEMO", "GÖSTERİ", "DEMONSTRAÇÃO") else L.t("LESSON", "DERS", "LIÇÃO")+" 0$lessonIndex"
            b[F.ASSISTED]>.5f -> L.t("AUTOPILOT", "OTOMATİK PİLOT", "PILOTO AUTOMÁTICO")
            else -> L.t("MANUAL", "MANUEL", "MANUAL")
        }
        val pace=when {
            fixedSpeed -> L.t("   ·   FIXED 1×","   ·   SABİT 1×","   ·   1× FIXO")
            slowUsed && !training -> L.t("   ·   0.5× USED","   ·   0,5× KULLANILDI","   ·   USOU 0,5×")
            else -> ""
        }
        label(c,mode+pace+"   /   "+(if(won) L.t("SUCCESS", "BAŞARILI", "SUCESSO") else L.t("FLIGHT REPORT", "UÇUŞ RAPORU", "RELATÓRIO DO VOO")),x,y-93,10.5f,accent,true,.15f,maxW=319f)
        val cause=b[F.CAUSE].toInt()
        val headline=when {
            won -> if(tower) L.t("Booster caught", "Roket yakalandı", "Foguete capturado") else L.t("Touchdown", "İniş başarılı", "Pouso concluído")
            cause==1 -> L.t("Hard landing", "Sert iniş", "Pouso brusco")
            cause==2 -> L.t("Excessive drift", "Fazla kayma", "Desvio lateral excessivo")
            cause==3 -> L.t("Too much tilt", "Fazla eğim", "Inclinação excessiva")
            cause==4 -> L.t("Too much rotation", "Fazla dönüş", "Rotação excessiva")
            cause==5 -> L.t("Missed target", "Hedef kaçtı", "Fora do alvo")
            cause==6 -> L.t("Legs not deployed", "Ayaklar açılmadı", "Pernas recolhidas")
            cause==7 -> L.t("Tower collision", "Kuleye çarptın", "Colisão com a torre")
            else -> L.t("Landing failed", "İniş başarısız", "Falha no pouso")
        }
        label(c,headline,x,y-63,26f,white,true,maxW=318f)
        fun compare(name:String,actual:Int,limit:Int,unit:String)=
            name+"   "+precision(abs(b[actual]),b[limit])+unit+"    /    "+L.t("Limit", "Sınır", "Limite")+" "+L.number(b[limit],2)+unit
        val info=if(won && (freeFlight || legacyDaily)) {
            L.t("No score","Puansız","Sem pontos")+"   ·   "+offsetText(b[F.IMPACT_OFFSET],b[F.MAX_OFFSET])+L.t(" m off center"," m sapma"," m do centro")
        } else if(won) {
            L.t("Grade", "Not", "Nota")+" "+grade+"    ·    "+b[50].toInt()+L.t(" pts", " puan", " pts")+"    ·    "+offsetText(b[F.IMPACT_OFFSET],b[F.MAX_OFFSET])+L.t(" m off center", " m sapma", " m do centro")
        } else when(cause) {
            1->compare(L.t("Impact", "Temas", "Impacto"),F.IMPACT_VY,F.MAX_FALL," m/s")
            2->compare(L.t("Drift", "Kayma", "Desvio lateral"),F.IMPACT_VX,F.MAX_DRIFT," m/s")
            3->compare(L.t("Tilt", "Eğim", "Inclinação"),F.IMPACT_TILT,F.MAX_TILT,"°")
            4->compare(L.t("Spin", "Dönüş", "Rotação"),F.IMPACT_SPIN,F.MAX_SPIN,"°/s")
            5->if(b.missedPass) compare(L.t("At arms","Kollarda","Nos braços"),F.PASS_DX,F.MAX_OFFSET," m")
               else if(tower) L.t("Pins missed the catch window","Pimler kol hizasına girmedi","Os pinos não alcançaram a zona de captura")
               else compare(L.t("Offset", "Sapma", "Distância"),F.IMPACT_OFFSET,F.MAX_OFFSET," m")
            7->L.t("Offset at contact   ", "Temasta sapma   ", "Desvio no contato   ")+signed(b[F.IMPACT_DX])
            6->L.t("Landing gear was not fully extended", "İniş ayakları tam açılmadı", "O trem de pouso não abriu por completo")
            else->L.t(reason, "İniş koşullarını kontrol et", "Confira as condições de pouso")
        }
        label(c,info,x,y-27,14f,accent,true,maxW=320f)
        val tip=when {
            companyRun && award.isNotEmpty() -> award
            b[F.ASSISTED]>.5f -> L.t("Your turn. Start from the same position.", "Sıra sende. Aynı konumdan başla.", "Sua vez. Comece da mesma posição.")
            won && freeFlight -> L.t("Retry with the same settings.","Aynı ayarlarla tekrar uç.","Repita com os mesmos ajustes.")
            won && legacyDaily -> L.t("Legacy challenge · No XP","Eski davet · XP verilmez","Desafio antigo · Sem XP")
            won && award.isNotEmpty() -> award
            won && training -> L.t("Lesson complete","Ders tamamlandı","Lição concluída")
            !won && scenario==11 -> L.t("Press BURN at the cue. Release on green.","İşarette İTKİ’ye bas. Yeşilde bırak.","Aperte IMPULSO ao sinal. Solte no verde.")
            !won && limitedIgnition && engineLocked -> L.t("Keep throttle above zero after ignition.","Ateşlemeden sonra gazı sıfırlama.","Mantenha a potência após a ignição.")
            won && archiveFlight -> L.t("Archive flight","Arşiv uçuşu","Voo do arquivo")
            scenario==10 && b[F.BRAKE_STAGE]==4f -> L.t("Hold until the marker reaches green.","İşaret yeşile gelene kadar basılı tut.","Segure até o marcador chegar ao verde.")
            scenario==10 && b[F.BRAKE_STAGE]==6f -> L.t("Release as soon as the marker turns green.","İşaret yeşile gelir gelmez bırak.","Solte assim que entrar na faixa verde.")
            b.missedPass && b[F.PASS_VY]>b[F.MAX_FALL] ->
                L.t("Brake sooner and center the pins.","Daha erken frenle ve pimleri ortala.","Freie antes e alinhe os pinos.")
            won && record -> L.t("New "+mode.lowercase()+" record!", "Yeni rekor!", "Novo recorde!")
            won -> L.t("Best for this mode   $best pts", "Bu moddaki rekorun   $best puan", "Recorde nesta modalidade   $best pts")
            training && scenario==2 -> L.t("Tap LEFT once early and let SAS level the booster.", "Başta SOLA dokun, SAS roketi düzeltsin.", "Toque à esquerda e deixe o SAS estabilizar.")
            scenario in 12..13 && cause==1 -> L.t("Set 32% early and deploy the legs.","Başta gazı %32 yap ve ayakları aç.","Ajuste 32% logo no início e abra as pernas.")
            trimLesson && cause==1 -> L.t("Set 35% early and keep the throttle steady.", "Başta gazı %35’e ayarla ve sabit tut.", "Ajuste a potência em 35% logo no início.")
            freeFlight && b[F.FUEL_LEFT]<.1f -> L.t("Add fuel or start lower.","Yakıtı artır veya daha alçaktan başla.","Aumente o combustível ou reduza a altitude inicial.")
            cause==1 && deck -> {
                val limit=L.number(b[F.MAX_FALL],1)+" m/s"
                L.t("Brake earlier. Approach the deck below $limit.","Erken frenle. Güverteye göre hızın $limit altında kalsın.","Freie antes. Aproxime-se do convés abaixo de $limit.")
            }
            cause==1 && freeFlight -> L.t("Brake earlier or increase engine power.","Daha erken frenle veya motor gücünü artır.","Freie antes ou aumente a potência do motor.")
            cause==2 && deck -> L.t("Match the ship’s lateral speed before landing.","İnişten önce yatay hızını gemiye uydur.","Iguale a velocidade lateral à do navio antes de pousar.")
            cause==1 -> L.t("Start braking earlier. Use BURN to slow down.", "Daha erken frenle. İTKİ ile yavaşla.", "Freie antes. Use IMPULSO para desacelerar.")
            cause==2 -> L.t("Counter the drift before the final approach.", "Son yaklaşmadan önce kaymayı durdur.", "Corrija o desvio antes da aproximação final.")
            cause==3 || cause==4 -> L.t("Enable SAS and use shorter steering taps.", "SAS’ı aç ve oklara daha kısa dokun.", "Ative o SAS e dê toques curtos nas setas.")
            cause==6 -> L.t("Tap LEGS before the last 100 metres.", "100 metreden önce AYAK tuşuna bas.", "Toque em PERNAS antes dos 100 metros.")
            cause==7 -> L.t("Stay to the right of the tower structure.", "Kulenin sağında kal.", "Fique à direita da torre.")
            tower -> L.t("Center the pins over the arms before descending.", "Alçalmadan önce pimleri kollarda ortala.", "Alinhe os pinos aos braços antes de descer.")
            else -> L.t("Center the marker before the final burn.", "Son frenden önce işareti ortala.", "Centralize o marcador antes de frear.")
        }
        val showBest=!companyRun && won && !training && !archiveFlight && award.isNotEmpty()
        if(showBest) label(c,if(record) L.t("NEW PERSONAL BEST", "YENİ KİŞİSEL REKOR", "NOVO RECORDE PESSOAL")+(if(oldBest>0) "   +"+(best-oldBest) else "") else L.t("PERSONAL BEST    $best pts", "REKORUN    $best puan", "RECORDE PESSOAL    $best pts")+(if(best>b[50].toInt()) "   (−"+(best-b[50].toInt())+")" else ""),x,y-4f,10f,muted,true,.08f,maxW=320f)
        label(c,tip,x,y+if(showBest) 17f else 8f,13.5f,if(award.isEmpty()) white else gold,true,maxW=326f)
        val assisted=b[F.ASSISTED]>.5f
        val forward=won && !assisted
        box(c,again,if(forward) glass else mint,if(forward) edge else 0)
        box(c,next,if(forward) mint else glass,if(forward) 0 else edge)
        val retryText=if(companyRun) L.t("MENU","MENÜ","MENU") else if(assisted) L.t("TAKE CONTROL", "SEN DENE", "SUA VEZ") else L.t("RETRY", "TEKRAR", "REPETIR")
        label(c,retryText,again.centerX(),again.centerY(),12.5f,if(forward) white else ink,true,.06f,maxW=again.width()-9f)
        val nextLabel=when {
            companyRun -> L.t("COMPANY","ŞİRKET","EMPRESA")
            assisted -> L.t("WATCH AGAIN", "YENİDEN İZLE", "VER DE NOVO")
            offerLesson -> L.scenario(practiceScenario).uppercase(L.locale)
            seriesNext && inSeries -> L.t("NEXT STAGE","SONRAKİ AŞAMA","PRÓXIMA ETAPA")
            inSeries -> L.t("MENU","MENÜ","MENU")
            scenario in 1..2 -> L.t("LESSON", "DERS", "LIÇÃO")+" 0"+(scenario+1)
            scenario==3 -> L.t("LESSON 04","DERS 04","LIÇÃO 04")
            scenario==10 -> L.t("LESSON 05","DERS 05","LIÇÃO 05")
            scenario==11 -> L.t("MISSION 01","GÖREV 01","MISSÃO 01")
            scenario==12 -> L.t("MISSION 03","GÖREV 03","MISSÃO 03")
            scenario==13 -> L.t("MISSION 04","GÖREV 04","MISSÃO 04")
            scenario==4 || scenario==14 || scenario==15 -> L.t("MENU", "MENÜ", "MENU")
            scenario>=5 -> L.t("NEXT FLIGHT", "SONRAKİ UÇUŞ", "PRÓXIMO VOO")
            else -> L.t("NEXT MISSION", "SONRAKİ GÖREV", "PRÓXIMA MISSÃO")
        }
        label(c,nextLabel,next.centerX(),next.centerY(),12.5f,if(forward) ink else white,true,.06f,maxW=next.width()-9f)
        if(canReplay) {
            label(c,L.t("▶    REPLAY", "▶    TEKRARI İZLE", "▶    VER REPLAY"),review.centerX(),review.centerY(),11f,blue,true,.08f,maxW=review.width()-7f)
            label(c,L.t("SHARE CLIP   ↗", "KLİBİ PAYLAŞ   ↗", "COMPARTILHAR   ↗"),share.centerX(),share.centerY(),11f,mint,true,.08f,maxW=share.width()-7f)
        }
    }
}
