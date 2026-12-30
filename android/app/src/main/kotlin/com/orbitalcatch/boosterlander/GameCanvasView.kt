package com.orbitalcatch.boosterlander

import android.content.Context
import androidx.core.content.edit
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import com.orbitalcatch.boosterlander.FlightData as F
import kotlin.math.*

class GameCanvasView(context: Context, private val showMenu: () -> Unit) : View(context) {
    constructor(context: Context) : this(context, {})

    // Layout tools have no native library. Only a real flight needs the C++ engine.
    private val simulation = lazy(LazyThreadSafetyMode.NONE) { NativeSimulation() }
    private val sim by simulation
    private val audio = ProceduralAudioEngine()
    private val prefs = context.getSharedPreferences("orbital_catch_prefs", Context.MODE_PRIVATE)
    private val buf = FloatArray(if (isInEditMode) F.HEADER else sim.bufferSize)
    private val hud = FlightHud(resources, buf)
    private val ghost = PilotGhost(java.io.File(context.noBackupFilesDir,"traces-v150"))
    private val world = FlightWorld(resources, buf).also { it.ghost=ghost }
    var ghostEnabled:Boolean
        get() = prefs.getBoolean("show_ghost",false)
        set(value) { prefs.edit { putBoolean("show_ghost",value) }; invalidate() }
    internal val career = PilotCareer(prefs)
    internal val company = CompanyCareer(prefs)
    internal var requestCompany = 0L
    private var companyId = 0L
    private var companyRun = false
    internal val companySession get() = companyRun
    private var companyResult = 0
    private var companyScore = 0
    internal var openCompanyDashboard = false
    private val exporter = ReplayExporter(context)
    var sharing = false
        private set
    val atReport get() = !flight && !replay.playing && buf[0]>=2f
    private var practiceAfterCrash = 0
    private var fixed = false
    private var usedSlow = false
    private var legacy = false
    private var lastCue = 0
    internal val circuit = FlightCircuit(prefs)
    internal var requestSeries=false
    private var inSeries=false
    internal var activeSettings:FlightSettings? = null
        private set
    private var day = 0
    private var launchDay = 0
    private var targetScore = 0
    private var wear = 0f
    private var reportPress:RectF?=null
    private val archive get() = scenario==4 && (legacy || day!=launchDay)
    internal val suspendedDaily:DailyRequest?
        get() = if(flight && scenario==4) DailyRequest(day,targetScore,fixed,legacy) else null
    private var award = ""
    private var lessonSteer = 0f
    private var livery = career.livery.toFloat()
    private val scenario get() = buf[F.SCENARIO].toInt()
    private val replay = FlightReplay(buf)
    private val recordBook = FlightRecords(prefs)
    private var lastNewRecord = false
    private var resultBest = 0
    private var grade = ""
    private var reason = ""
    private var endClock = 0f
    private var lastFrameNanos = 0L
    private var active = false
    private var paused = false
    private var slowMo = false
    private var safeInsetLeft = 0f
    private var safeInsetRight = 0f
    private val flight get() = buf[0].toInt() == 1
    private val training get() = buf[F.TRAINING] > .5f
    val hasSession get()=flight
    val mission get() = buf[1].toInt().coerceIn(0,3)
    val isMuted get() = audio.muted.get()
    private var touchSteerLeft = false
    private var touchSteerRight = false
    private var touchBoost = false
    private var touchCut = false
    private var throttlePointerId = -1
    private var keySteerLeft = false
    private var keySteerRight = false
    private var keyBoost = false
    private var keyCut = false
    private var keyThrottleUp = false
    private var keyThrottleDown = false
    init {
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        isHapticFeedbackEnabled = true
        audio.muted.set(prefs.getBoolean("muted",false))
    }

    fun setSafeHorizontalInsets(left:Float,right:Float) {
        safeInsetLeft = left
        safeInsetRight = right
        if(width>1 && height>1) hud.layout(width.toFloat(),height.toFloat(),left,right)
    }

    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        if(w>1 && h>1) hud.layout(w.toFloat(),h.toFloat(),safeInsetLeft,safeInsetRight)
    }

    fun recordSummary(index:Int) = recordBook.summary(index)
    fun legacySummary(mission:Int) = recordBook.summary(Flights.oldRecordKey(0,mission,0))
    fun canResume(index:Int) = !companyRun && flight && index == (if(scenario!=0) -scenario else mission)
    fun canResume(index:Int, day:Int, goal:Int, fixed:Boolean=false,legacy:Boolean=false) = canResume(index) &&
        (index!=-4 || suspendedDaily==DailyRequest(day,goal,fixed,legacy)) &&
        (index!=-15 || activeSettings==career.freeFlight)

    fun toggleSound() {
        prefs.edit { putBoolean("muted",audio.toggleMute()) }
        invalidate()
    }

    private fun resetFlight() {
        clearInputs()
        paused = false
        replay.clear()
        award = ""
        practiceAfterCrash = 0
        hud.seriesNext=false
        hud.chiefTarget=scenario==0 && mission==0 && career.tier==4 && !circuit.chiefDone
        livery = career.livery.toFloat()
        sim.stepAndPack(0f,false,false,false,false,buf)
        buf[F.LIVERY] = livery
        val model=PilotCareer.model(scenario,mission)
        wear=career.wear(model)
        buf[F.WEAR]=wear
        slowMo = scenario in 1..3 || scenario in 12..13
        usedSlow = false
        lastCue = 0
        hud.burnLog.reset()
        hud.freeSingleIgnition=activeSettings?.singleIgnition==true
        hud.day=day
        hud.archiveFlight=archive
        hud.goal=targetScore
        val course=if(training || archive) null else GhostCourse(scenario,mission,if(scenario==4) day else 0,model,fixed)
        hud.oldBest=if(course==null) 0 else recordBook.best(Flights.recordKey(scenario,mission,day,fixed),false)
        hud.ghostSlow=course!=null && recordBook.slow(Flights.recordKey(scenario,mission,day,fixed))
        ghost.start(course,hud.oldBest)
        ghost.update(buf)
        lastNewRecord = false
        grade = ""
        reason = ""
        resultBest = 0
        endClock = 0f
        replay.capture()
        lastFrameNanos = 0L
        invalidate()
    }

    private fun start(index:Int, request:DailyRequest?=null) {
        inSeries=false
        launchDay=Flights.today()
        day=if(index==-4) request?.day ?: launchDay else launchDay
        targetScore=if(index==-4) request?.goal ?: 0 else 0
        fixed=index==-4 && request?.fixed==true
        legacy=index==-4 && request?.legacy==true
        activeSettings=if(index==-15) career.freeFlight else null
        if(index==-15) {
            val s=checkNotNull(activeSettings)
            sim.freeFlight(s.mission,s.altitude,s.fuel,s.wind,s.wave,s.gravity,s.power,s.singleIgnition)
        } else if(index in -14..-1) sim.scenario(-index,day) else {
            sim.loadMission(index,false)
            sim.start()
        }
        resetFlight()
    }

    private fun retryFlight(demo:Boolean=false) {
        if(companyRun) { showMenu(); return }
        launchDay=Flights.today()
        if(scenario!=4) day=launchDay
        sim.restart()
        resetFlight()
        if(demo) { sim.toggleAutopilot(); slowMo=false }
    }

    private fun advanceFlight() {
        if(companyRun) { openCompanyDashboard=true; showMenu(); return }
        if(buf[F.ASSISTED]>.5f) { retryFlight(true); return }
        if(practiceAfterCrash>0) { start(-practiceAfterCrash); return }
        if(inSeries && scenario==0) {
            if(hud.seriesNext) {
                start(circuit.mission)
                inSeries=true
            } else showMenu()
            return
        }
        when(scenario) {
            0 -> start((mission+1)%4)
            3 -> start(-10)
            10 -> start(-11)
            11 -> start(0)
            12 -> start(2)
            13 -> start(3)
            9 -> start(-14)
            4,14,15 -> showMenu()
            else -> start(-scenario-1)
        }
    }

    fun play(index:Int, demo:Boolean) {
        if(active) return
        val contractId=requestCompany
        requestCompany=0L
        if(contractId != 0L) {
            companyId=contractId
            companyRun=true
            companyResult=0
            companyScore=0
            start(index)
            requestSeries=false
            career.pending=null
            active=true
            paused=false
            lastFrameNanos=0L
            audio.start()
            postInvalidateOnAnimation()
            return
        }
        val fromCompany=companyRun
        // Arcade is independent; an uncommitted company result stays locked in the ledger.
        company.flush()
        companyRun=false
        companyId=0L
        val request=career.pending.takeIf { index==-4 }
        career.pending=null
        if(fromCompany || requestSeries || demo || !canResume(index,request?.day ?: Flights.today(),request?.goal ?: 0,request?.fixed ?: false,request?.legacy ?: false)) start(index,request)
        if(requestSeries) inSeries=true
        requestSeries=false
        if(demo) { sim.toggleAutopilot(); slowMo=false }
        paused = false
        active = true
        lastFrameNanos = 0L
        audio.start()
        postInvalidateOnAnimation()
    }

    internal fun resumeCompany() {
        if(!companyRun || active) return
        if(flight) {
            paused=true // require explicit tap; never step simulation while backgrounded
            active=true
            lastFrameNanos=0L
            audio.start()
            invalidate()
        } else resumeReport()
    }

    fun resumeReport() {
        if(active || !atReport) return
        active=true
        lastFrameNanos=0L
        audio.start()
        invalidate()
    }

    fun onPauseView(abandon: Boolean = true) {
        if(companyRun && companyId != 0L && (abandon || companyResult!=0)) {
            val outcome=if(companyResult==0) 4 else companyResult
            if(company.settle(companyId,outcome,companyScore)) {
                companyId=0L
                if(companyResult!=0) award=company.outcomeText()
            }
        }
        active = false
        exporter.cancel()
        sharing = false
        replay.stop()
        clearInputs()
        audio.stop()
    }

    private fun clearInputs() {
        reportPress=null
        lessonSteer = 0f
        touchSteerLeft = false
        touchSteerRight = false
        touchBoost = false
        touchCut = false
        throttlePointerId = -1
        keySteerLeft = false
        keySteerRight = false
        keyBoost = false
        keyCut = false
        keyThrottleUp = false
        keyThrottleDown = false
    }

    fun onDestroyView() {
        company.flush()
        active = false
        audio.stop()
        exporter.cancel()
        if (simulation.isInitialized()) sim.release()
    }

    private fun togglePause() {
        clearInputs()
        paused = !paused
        lastFrameNanos = 0L
        if(paused) audio.update(0f,0f,0f,0)
        invalidate()
    }

    fun exitReplay():Boolean {
        if(sharing) {
            exporter.cancel()
            sharing = false
            invalidate()
            return true
        }
        if(!replay.playing) return false
        replay.stop()
        lastFrameNanos = 0L
        invalidate()
        return true
    }

    private fun shareClip() {
        if (sharing || !replay.available) return
        sharing = true
        invalidate()
        val data = FloatArray(buf.size)
        val scene = FlightWorld(resources, data)
        exporter.share(replay.snapshot(), day, archive, targetScore, fixed, usedSlow, legacy, { c, frame ->
            frame.copyInto(data)
            scene.draw(c,c.width.toFloat(),c.height.toFloat())
        }) { error ->
            sharing = false
            if(error != null) android.widget.Toast.makeText(context,error,android.widget.Toast.LENGTH_LONG).show()
            invalidate()
        }
    }

    private fun completeFlight() {
        clearInputs()
        val texts=sim.getTexts()
        grade=texts[4]
        reason=texts[3]
        val assisted=buf[F.ASSISTED]>.5f
        val offset=abs(buf.reportDx)
        val fuel=buf[F.FUEL_LEFT]
        val score=buf[50].toInt()
        if(companyRun) {
            if(companyResult!=0) {
                if(company.flush() && companyId!=0L) { companyId=0L; award=company.outcomeText() }
                return
            }
            val outcome=if(assisted) 3 else if(buf[0].toInt()==4) 2 else 1
            companyResult=outcome
            companyScore=score
            if(company.settle(companyId,outcome,score)) {
                companyId=0L
                award=company.outcomeText()
                android.widget.Toast.makeText(context,award,android.widget.Toast.LENGTH_LONG).show()
            } else if(companyId != 0L) {
                award=L.t("Result save failed; returning to menu retries.","Sonuç kaydedilemedi; menüye dönünce yeniden denenecek.","Falha ao salvar resultado; voltar ao menu tenta novamente.")
                android.widget.Toast.makeText(context,award,android.widget.Toast.LENGTH_LONG).show()
            }
            performHapticFeedback(if(outcome==1) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.LONG_PRESS)
            return
        }
        if(buf[0].toInt()==4) {
            if(!assisted && !training && !archive)
                career.failed(scenario,mission,day,offset,fuel,buf[F.CAUSE].toInt(),fixed)
            if (!assisted && scenario==0) {
                practiceAfterCrash=circuit.help(mission,buf[F.CAUSE].toInt(),career.learned(10))
            }
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            return
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        if(!assisted && !legacy && scenario!=15) {
            award=career.finish(scenario,mission,day,offset,fuel,score,launchDay,fixed)
            if(scenario==0) {
                val result=circuit.landed(mission,buf[F.TIME],offset,buf[F.IMPACT_VY])
                hud.seriesNext=inSeries && result.isNotEmpty() && circuit.step<3
                if(result.isNotEmpty()) award=award.substringBefore("     ")+"    "+result
                if(circuit.chiefGoal(hud.chiefTarget,mission,score,usedSlow))
                    award=award.substringBefore("     ")+"    ★ "+PilotCareer.ranks.last()+"  750+"
            }
        }
        if(training || archive) return
        val key=Flights.recordKey(scenario,mission,day,fixed)
        if(!assisted && (score!=hud.oldBest || !usedSlow || hud.ghostSlow)) ghost.save(score,hud.oldBest)
        lastNewRecord=recordBook.finish(key,assisted,score,grade,usedSlow)
        resultBest=recordBook.best(key,assisted)
    }

    private fun advanceFlightTime(elapsed:Float) {
        val flying=flight
        val dt=elapsed.coerceAtMost(.05f)*(if(slowMo && flying) .5f else 1f)
        val before=buf[F.TIME]
        val previousStage=buf[F.BRAKE_STAGE]
        sim.stepAndPack(dt,touchSteerLeft || keySteerLeft || lessonSteer<0f,
            touchSteerRight || keySteerRight || lessonSteer>0f,
            touchBoost || keyBoost,touchCut || keyCut,buf,keyThrottleUp,keyThrottleDown)
        lessonSteer = sign(lessonSteer)*max(0f,abs(lessonSteer)-dt)
        buf[F.LIVERY] = livery
        buf[F.WEAR]=wear
        if(flying) {
            if(!training && slowMo && dt>0f) usedSlow=true
            if(!training || scenario>=11) hud.burnLog.record(before,buf[F.TIME],touchBoost || keyBoost)
            if(scenario==10 && buf[7]<.5f && buf[F.BRAKE_STAGE]!=previousStage &&
                (buf[F.BRAKE_STAGE]==1f || buf[F.BRAKE_STAGE]==3f)) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            val cue=buf[F.BURN_CUE].toInt()
            if (cue!=lastCue && (cue==2 || cue==4) && buf[7]<.5f && scenario!=10)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            lastCue=cue
            ghost.update(buf)
            replay.capture(touchBoost || keyBoost,touchSteerLeft || keySteerLeft || lessonSteer<0,
                touchSteerRight || keySteerRight || lessonSteer>0,touchCut || keyCut)
            if(!flight) completeFlight()
        } else endClock+=dt
        audio.update(buf[51],buf[52],buf[53],buf[54].toInt())
    }

    override fun onDraw(canvas:Canvas) {
        if (!active || width<=1 || height<=1) return
        val now = System.nanoTime()
        val elapsed = if(lastFrameNanos==0L) 0f else ((now-lastFrameNanos)/1e9f).coerceIn(0f,.25f)
        lastFrameNanos = now
        if(replay.playing) {
            replay.advance(elapsed)
        } else if(!paused) {
            advanceFlightTime(elapsed)
        }

        hud.replayControl=replay
        hud.practiceScenario=practiceAfterCrash
        hud.inSeries=inSeries
        hud.companyRun=companyRun
        hud.slowUsed=usedSlow
        hud.fixedSpeed=fixed
        hud.legacyDaily=legacy
        hud.demoGhost=ghost.example
        hud.ghostOn=ghostEnabled
        hud.ghostBest=ghost.best
        hud.replayPass=replay.passFocus
        ghost.visible=hud.ghostOn && !replay.playing && !paused
        world.draw(canvas,width.toFloat(),height.toFloat(),endClock,true,hud.unit,safeInsetLeft,safeInsetRight)
        val demoTap=scenario in 2..3 && buf[7]>.5f && buf[F.TIME] in 2f..2.42f
        hud.draw(canvas,paused,slowMo,isMuted,touchSteerLeft || keySteerLeft || lessonSteer<0 || demoTap,
            touchSteerRight || keySteerRight || lessonSteer>0,
            touchBoost || keyBoost,touchCut || keyCut,lastNewRecord,resultBest,grade,reason,replay.playing,replay.available,award,sharing,practiceAfterCrash>0)
        if(active && !paused && !(replay.playing && replay.paused) && (flight || endClock<2.5f || replay.playing)) postInvalidateOnAnimation()
    }

    // A single accessible default action also works with switch input.
    override fun performClick():Boolean {
        if(!active || sharing) return false
        super.performClick()
        when {
            replay.playing -> exitReplay()
            flight -> togglePause()
            atReport -> retryFlight()
            else -> return false
        }
        return true
    }

    override fun onTouchEvent(event:MotionEvent):Boolean = with(hud) {
        if(!active || sharing) return true
        val action=event.actionMasked
        if(action==MotionEvent.ACTION_CANCEL) { clearInputs(); return true }
        val idx=event.actionIndex
        val x=event.getX(idx)/unit
        val y=event.getY(idx)/unit
        val down=action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN
        if(down && menu.contains(x,y)) {
            if(!exitReplay()) showMenu()
            return true
        }
        if(replay.playing) {
            if(action==MotionEvent.ACTION_DOWN) {
                when {
                    replayBrake.contains(x,y) && replay.hasBurn -> replay.selectBurn()
                    replayFinal.contains(x,y) -> replay.selectFinal()
                    replayPause.contains(x,y) -> replay.togglePause()
                }
                lastFrameNanos=0L
                invalidate()
            }
            return true
        }
        if(!flight) {
            // Discard the finger that was already holding BURN when the report appeared.
            if(action==MotionEvent.ACTION_DOWN) {
                reportPress=when {
                    again.contains(x,y) -> again
                    next.contains(x,y) -> next
                    share.contains(x,y) && replay.available -> share
                    review.contains(x,y) && replay.available -> review
                    scenario==4 && copyCode.contains(x,y) -> copyCode
                    offerGhost && ghostOffer.contains(x,y) -> ghostOffer
                    else -> null
                }
            } else if(action==MotionEvent.ACTION_POINTER_DOWN || reportPress?.contains(x,y)!=true) {
                reportPress=null
            } else if(action==MotionEvent.ACTION_UP) {
                val selected=reportPress
                reportPress=null
                when(selected) {
                    again -> performClick()
                    next -> advanceFlight()
                    share -> shareClip()
                    ghostOffer -> ghostEnabled=!ghostEnabled
                    copyCode -> {
                        val code=hud.inviteCode()
                        val cb=context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cb.setPrimaryClip(android.content.ClipData.newPlainText("Orbital Catch",code))
                        if(android.os.Build.VERSION.SDK_INT<33) android.widget.Toast.makeText(context,
                            L.t("Code copied","Kod kopyalandı","Código copiado"),android.widget.Toast.LENGTH_SHORT).show()
                    }
                    review -> {
                        replay.begin()
                        audio.update(0f,0f,0f,0)
                        lastFrameNanos=0L
                        invalidate()
                    }
                    else -> Unit
                }
            }
            return true
        }
        if(down) {
            when {
                pause.contains(x,y) || (paused && resume.contains(x,y)) -> { performClick(); return true }
                sound.contains(x,y) -> { toggleSound(); return true }
                retry.contains(x,y) -> { retryFlight(); return true }
                paused && !training && !archive && ghostToggle.contains(x,y) -> { ghostEnabled=!ghostEnabled; return true }
                paused -> return true
                scenario!=10 && sas.contains(x,y) -> { sim.toggleSAS(); return true }
                auto.contains(x,y) -> { if(!companyRun) { clearInputs(); sim.toggleAutopilot() }; return true }
                camera.contains(x,y) -> { sim.cycleCamera(); return true }
                scenario==10 -> Unit
                !fixed && scenario!=11 && slow.contains(x,y) -> { slowMo=!slowMo; return true }
                buf[2]==1f && legs.contains(x,y) -> { sim.toggleLegs(); return true }
                canTrim && plus.contains(x,y) -> { trimThrottle(.01f); return true }
                canTrim && minus.contains(x,y) -> { trimThrottle(-.01f); return true }
                scenario in 2..3 && steerLeft.contains(x,y) -> lessonSteer=-.15f
                scenario in 2..3 && steerRight.contains(x,y) -> lessonSteer=.15f
                throttle.contains(x,y) && scenario!=2 -> {
                    throttlePointerId=event.getPointerId(idx)
                    updateThrottleFromY(y)
                }
            }
        }
        if(paused) return true
        if(action==MotionEvent.ACTION_MOVE && throttlePointerId!=-1) {
            val pointer=event.findPointerIndex(throttlePointerId)
            if(pointer>=0) updateThrottleFromY(event.getY(pointer)/unit)
        }
        val up=action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP
        if(up && event.getPointerId(idx)==throttlePointerId) throttlePointerId=-1
        touchSteerLeft=false
        touchSteerRight=false
        touchBoost=false
        touchCut=false
        for(i in 0 until event.pointerCount) {
            if((up && i==idx) || event.getPointerId(i)==throttlePointerId) continue
            val px=event.getX(i)/unit
            val py=event.getY(i)/unit
            if(scenario==10) {
                if(brake.contains(px,py)) touchBoost=true
                continue
            }
            if(steerLeft.contains(px,py)) touchSteerLeft=true
            if(steerRight.contains(px,py)) touchSteerRight=true
            if(scenario in 1..3) continue
            if(burn.contains(px,py)) touchBoost=true
            if(cut.contains(px,py)) touchCut=true
        }
        true
    }

    private fun trimThrottle(change: Float) {
        if(scenario==2) return
        buf[20] = (buf[20] + change).coerceIn(0f,1f)
        sim.setThrottle(buf[20])
    }

    private fun updateThrottleFromY(y:Float) {
        val t=((hud.throttle.bottom-y)/hud.throttle.height()).coerceIn(0f,1f)
        sim.setThrottle(when {
            t<(if(scenario==14 || activeSettings?.singleIgnition==true) .02f else .05f) -> 0f
            scenario in 1..3 && abs(t-.35f)<.045f -> .35f
            else -> t
        })
    }

    override fun onKeyDown(keyCode:Int,event:KeyEvent?):Boolean {
        if(!active) return super.onKeyDown(keyCode,event)
        if(event!=null && event.repeatCount>0) return super.onKeyDown(keyCode,event)
        if(keyCode==KeyEvent.KEYCODE_ESCAPE) {
            if(!exitReplay()) showMenu()
            return true
        }
        if(sharing) return true
        if(replay.playing) {
            when(keyCode) {
                KeyEvent.KEYCODE_SPACE,KeyEvent.KEYCODE_ENTER -> replay.togglePause()
                KeyEvent.KEYCODE_DPAD_LEFT -> if(replay.hasBurn) replay.selectBurn()
                KeyEvent.KEYCODE_DPAD_RIGHT -> replay.selectFinal()
                else -> return super.onKeyDown(keyCode,event)
            }
            lastFrameNanos=0L
            invalidate()
            return true
        }
        when(keyCode) {
            KeyEvent.KEYCODE_R -> retryFlight()
            KeyEvent.KEYCODE_N -> advanceFlight()
            KeyEvent.KEYCODE_M -> toggleSound()
            KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4 -> if(!companyRun) start(keyCode-KeyEvent.KEYCODE_1)
            KeyEvent.KEYCODE_T -> if(!companyRun) start(-1)
            KeyEvent.KEYCODE_B -> if(!companyRun) start(-10)
            KeyEvent.KEYCODE_G -> ghostEnabled=!ghostEnabled
            KeyEvent.KEYCODE_ENTER -> if(flight) togglePause()
            else -> {
                if(paused || !flight) return super.onKeyDown(keyCode,event)
                if(scenario==10 && keyCode!=KeyEvent.KEYCODE_SPACE && keyCode!=KeyEvent.KEYCODE_P &&
                    keyCode!=KeyEvent.KEYCODE_C) return super.onKeyDown(keyCode,event)
                when(keyCode) {
                    KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> { keySteerLeft=true; if(scenario in 2..3) lessonSteer=-.15f }
                    KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> { keySteerRight=true; if(scenario in 2..3) lessonSteer=.15f }
                    KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> {
                        if (scenario in 1..3) trimThrottle(.01f) else keyThrottleUp=true
                    }
                    KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (scenario in 1..3) trimThrottle(-.01f) else keyThrottleDown=true
                    }
                    KeyEvent.KEYCODE_SPACE -> keyBoost=true
                    KeyEvent.KEYCODE_X -> keyCut=true
                    KeyEvent.KEYCODE_H -> sim.toggleSAS()
                    KeyEvent.KEYCODE_P -> if(!companyRun) sim.toggleAutopilot()
                    KeyEvent.KEYCODE_C -> sim.cycleCamera()
                    KeyEvent.KEYCODE_L -> sim.toggleLegs()
                    else -> return super.onKeyDown(keyCode,event)
                }
            }
        }
        return true
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> keySteerLeft = false
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> keySteerRight = false
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> keyThrottleUp = false
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> keyThrottleDown = false
            KeyEvent.KEYCODE_SPACE -> keyBoost = false
            KeyEvent.KEYCODE_X -> keyCut = false
            else -> return super.onKeyUp(keyCode, event)
        }
        return true
    }
}
