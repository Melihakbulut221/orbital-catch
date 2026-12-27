package com.orbitalcatch.boosterlander

import java.io.*
import kotlin.math.*

/** A pose in metres, radians and [0,1] landing gear extension, never an input into physics. */
internal class GhostPose(var x:Float=0f, var y:Float=0f, var angle:Float=0f, var gear:Float=0f) {
    fun set(x:Float,y:Float,angle:Float,gear:Float) {
        this.x=x; this.y=y; this.angle=angle; this.gear=gear
    }
    fun mix(a:GhostPose,b:GhostPose,t:Float) {
        var delta = b.angle-a.angle
        val pi = PI.toFloat()
        if(delta>pi) delta-=2*pi
        if(delta< -pi) delta+=2*pi
        set(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t,a.angle+delta*t,a.gear+(b.gear-a.gear)*t)
    }
}

internal data class GhostCourse(val mode:Int, val mission:Int, val day:Int, val model:Int, val fixed:Boolean=false) {
    // Rules and scenario completely determine the starting world, including UTC weather.
    val file get() = if(mode==4) (if(fixed) "fixed-" else "daily-")+day else "course-$mode-$mission"
}

internal class GhostTrack(val course:GhostCourse) {
    var score=0
        private set
    private var data=FloatArray(4*512)
    private var size=0
    private var lastTime=-1f
    private var valid=true
    private val previous=GhostPose()
    private val scratch=GhostPose()
    private val a=GhostPose()
    private val b=GhostPose()

    private fun add(p:GhostPose) {
        if(size*4==data.size) data=data.copyOf(data.size*2)
        val i=size++*4
        data[i]=p.x; data[i+1]=p.y; data[i+2]=p.angle; data[i+3]=p.gear
    }
    // Sampling is by simulation time, so a 0.5x flight races the same route as a 1x flight.
    fun sample(t:Float, pose:GhostPose, final:Boolean=false) {
        if(!valid) return
        if(!t.isFinite() || t<lastTime || t>MAX_SECONDS || score>0 ||
            !pose.x.isFinite() || !pose.y.isFinite() || !pose.angle.isFinite() || !pose.gear.isFinite()) {
            valid=false; return
        }
        if(size==0) {
            if(t!=0f) {valid=false;return}
            add(pose)
        } else if(t>lastTime) {
            while(size/HZ<=t) {
                val f=((size/HZ-lastTime)/(t-lastTime)).coerceIn(0f,1f)
                scratch.mix(previous,pose,f)
                add(scratch)
            }
        }
        if(final && t>(size-1)/HZ) add(pose)
        previous.set(pose.x,pose.y,pose.angle,pose.gear)
        lastTime=t
    }
    private fun read(index:Int,p:GhostPose) {
        val i=index*4
        p.set(data[i],data[i+1],data[i+2],data[i+3])
    }
    fun poseAt(time:Float,p:GhostPose):Boolean {
        if(!valid || size<2 || !time.isFinite() || time<0f || time>lastTime) return false
        val i=(time*HZ).toInt().coerceIn(0,size-2)
        read(i,a);read(i+1,b)
        val end=if(i==size-2) lastTime else (i+1)/HZ
        p.mix(a,b,((time-i/HZ)/(end-i/HZ)).coerceIn(0f,1f))
        return true
    }
    fun finish(points:Int):Boolean {
        if(!valid || points !in 1..1000 || size<2 || lastTime<=(size-2)/HZ || lastTime>(size-1)/HZ) return false
        score=points
        return true
    }
    fun write(out:DataOutputStream) {
        require(valid && score>0)
        out.writeInt(FORMAT)
        out.writeInt(if(course.fixed) RULES+1 else RULES)
        out.writeInt(course.mode);out.writeInt(course.mission);out.writeInt(course.day)
        out.writeInt(course.model)
        out.writeInt(score);out.writeFloat(lastTime);out.writeInt(size)
        for(i in 0 until size*4) out.writeFloat(data[i])
    }
    companion object {
        const val RULES=150
        private const val FORMAT=0x4f434701
        private const val HZ=15f
        private const val MAX_SECONDS=300
        fun load(input:DataInputStream,course:GhostCourse,best:Int):GhostTrack? {
            try {
                if(input.readInt()!=FORMAT || input.readInt()!=(if(course.fixed) RULES+1 else RULES)) return null
                val actual=GhostCourse(input.readInt(),input.readInt(),input.readInt(),input.readInt(),course.fixed)
                if(actual!=course || input.readInt()!=best) return null
                val end=input.readFloat()
                val count=input.readInt()
                if(!end.isFinite() || end<=0 || end>MAX_SECONDS || count !in 2..4501) return null
                val result=GhostTrack(course)
                result.size=count;result.lastTime=end
                result.data=FloatArray(count*4)
                for(i in result.data.indices) {
                    val value=input.readFloat()
                    if(!value.isFinite() || (if(i%4==3) value !in 0f..1f else abs(value)>100000f)) return null
                    result.data[i]=value
                }
                if(input.read()!=-1 || !result.finish(best)) return null
                return result
            } catch(_:IOException) {return null}
        }
    }
}
