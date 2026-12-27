package com.orbitalcatch.boosterlander

import android.graphics.*
import android.util.AtomicFile
import androidx.core.graphics.withTranslation
import java.io.*
import java.util.concurrent.Executors
import kotlin.math.*
import com.orbitalcatch.boosterlander.FlightData as F

/** One local trail per best manual score. A missing file is never a reason to invalidate a record. */
internal class PilotGhost(private val dir:File) {
    private val point=GhostPose()
    private var capture:GhostTrack?=null
    @Volatile private var opponent:GhostTrack?=null
    @Volatile private var generation=0
    @Volatile private var sampleFlight=false
    val best get()=if(sampleFlight) 0 else opponent?.score ?: 0
    val example get()=sampleFlight && opponent!=null
    var visible=false
    var improvedBy=0
        private set
    @Synchronized fun start(course:GhostCourse?, score:Int) {
        improvedBy=0
        val request=++generation
        opponent=null
        sampleFlight=false
        capture=course?.let { GhostTrack(it) }
        if(course==null) return
        files.execute {
            if (request!=generation) return@execute
            val loaded=if(score<=0) null else try {
                DataInputStream(BufferedInputStream(AtomicFile(File(dir,course.file)).openRead())).use {
                    GhostTrack.load(it,course,score)
                }
            } catch(_:IOException) {null}
            val route=loaded ?: demonstration(course,request)
            synchronized(this) {
                if(request==generation) {
                    sampleFlight = loaded==null && route!=null
                    opponent=route
                }
            }
        }
    }
    // This private simulation never touches the pilot's inputs, score, log or records.
    // Store only the last generated example, so retries do not repeat physics work.
    private var cached: GhostTrack?=null
    private fun demonstration(course:GhostCourse, request:Int):GhostTrack? {
        cached?.let { if(it.course==course) return it }
        val tutor=NativeSimulation()
        try {
            if(course.mode==0) {
                tutor.loadMission(course.mission,false)
                tutor.start()
            } else tutor.scenario(course.mode,course.day)
            tutor.toggleAutopilot()
            val state=FloatArray(tutor.bufferSize)
            val track=GhostTrack(course)
            val pose=GhostPose()
            for(frame in 0..2700) {
                if(request!=generation) return null
                tutor.stepAndPack(if(frame==0) 0f else 1f/30f,false,false,false,false,state)
                val a=state[15]
                pose.set(state[11]-sin(a)*state[16],state[12]-cos(a)*state[16],a,state[28].coerceIn(0f,1f))
                track.sample(state[F.TIME],pose,state[0]!=1f)
                if(state[0]!=1f) {
                    if(state[0] !in 2f..3f || !track.finish(state[50].toInt())) return null
                    cached=track
                    return track
                }
            }
            return null
        } finally { tutor.release() }
    }

    fun update(b:FloatArray) {
        val track=capture ?: return
        if(b[7]>.5f || b[F.ASSISTED]>.5f) {
            synchronized(this) { capture=null;opponent=null;generation++ }
            return
        }
        val angle=b[15]
        point.set(b[11]-sin(angle)*b[16],b[12]-cos(angle)*b[16],angle,b[28].coerceIn(0f,1f))
        track.sample(b[F.TIME],point,b[0]!=1f)
    }
    fun save(score:Int,oldBest:Int) {
        val t=capture ?: return
        capture=null
        if(score<oldBest || !t.finish(score)) return
        improvedBy=if(oldBest>0) score-oldBest else 0
        // Single file queue serializes a retry immediately after a record with the pending write.
        files.execute {
            val file=AtomicFile(File(dir,t.course.file))
            try {
                if(!dir.isDirectory && !dir.mkdirs()) return@execute
                val stream=file.startWrite()
                try {
                    val out=DataOutputStream(BufferedOutputStream(stream))
                    t.write(out);out.flush()
                    file.finishWrite(stream)
                } catch(e:IOException) { file.failWrite(stream) }
                if(t.course.mode==4) dir.listFiles()?.forEach {
                    if(it.name.startsWith("daily-") || it.name.startsWith("fixed-")) {
                        val old=it.name.substringAfter('-').toIntOrNull()
                        if(old!=null && old<t.course.day-6) it.delete()
                    }
                }
            } catch(_:IOException) { /* optional, local-only graphic */ }
        }
    }

    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin=Paint.Join.ROUND
        strokeCap=Paint.Cap.ROUND
    }
    private val body=Path()
    private val displayed=GhostPose()
    fun draw(c:Canvas,b:FloatArray,w:Float,h:Float,cx:Float,cy:Float,s:Float,u:Float) {
        val trace=opponent ?: return
        if(!visible || b[7]>.5f || b[F.ASSISTED]>.5f || !trace.poseAt(b[F.TIME],displayed)) return
        val x=w*.5f+(displayed.x-cx)*s
        val y=h*.5f-(displayed.y-cy)*s
        val len=b[17]*s;val r=b[18]*s*.5f
        if(x< -len || x>w+len || y< -len || y>h+len) return
        val dx=b[11]-sin(b[15])*b[16]-displayed.x
        val dy=b[12]-cos(b[15])*b[16]-displayed.y
        // Keep the live ship dominant when paths overlap.
        val opacity=((abs(dx)+abs(dy)*.15f)/b[18]).coerceIn(.25f,1f)
        val line=Color.argb((205*opacity).toInt(),157,213,255)
        c.withTranslation(x,y) {
            c.rotate(Math.toDegrees(displayed.angle.toDouble()).toFloat())
            body.rewind()
            body.moveTo(-r,-len*.04f);body.lineTo(-r,-len*.94f)
            body.lineTo(-r*.66f,-len);body.lineTo(r*.66f,-len)
            body.lineTo(r,-len*.94f);body.lineTo(r,-len*.04f);body.close()
            paint.style=Paint.Style.FILL
            paint.color=Color.argb((42*opacity).toInt(),128,203,255)
            c.drawPath(body,paint)
            paint.style=Paint.Style.STROKE;paint.strokeWidth=max(.75f*u,min(1.4f*u,r*.21f));paint.color=line
            c.drawPath(body,paint)
            for(sign in -1..1 step 2) {
                c.drawLine(sign*r,-len*.88f,sign*r*1.75f,-len*.85f,paint)
                if(b[34]>.5f) {
                    c.drawLine(sign*r,-s*b[19],sign*r*1.5f,-s*b[19],paint)
                } else {
                    val foot=r*sign*(1f+displayed.gear*2.2f)
                    c.drawLine(r*sign,-len*.19f,foot,s*displayed.gear*2.7f,paint)
                }
            }
            c.drawLine(-r*.65f,-len*.04f,-r,0f,paint)
            c.drawLine(r*.65f,-len*.04f,r,0f,paint)
            // Segmented axis marker distinguishes the trail from the pilot even without color.
            for(i in 1..5)c.drawLine(0f,-len*(.14f*i),0f,-len*(.14f*i+.067f),paint)
        }
    }
    private companion object {
        val files=Executors.newSingleThreadExecutor { r->Thread(r,"OrbitalCatch-Traces").apply{isDaemon=true} }
    }
}
