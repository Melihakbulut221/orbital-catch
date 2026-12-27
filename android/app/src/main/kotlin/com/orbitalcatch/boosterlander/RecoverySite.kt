package com.orbitalcatch.boosterlander

import android.content.res.Resources
import android.graphics.*
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import kotlin.math.*

/** Artwork lives in the far field. Everything the vehicle can touch is drawn in metres. */
internal class RecoverySite(res: Resources, private val b: FloatArray) {
    private val scenery by lazy(LazyThreadSafetyMode.NONE) { FlightScenery() }
    private val mode get() = b[FlightData.SCENARIO].toInt()
    private var viewWidth = 0f
    private var viewHeight = 0f
    private val towerAtNight = ColorMatrixColorFilter(floatArrayOf(
        .48f, .06f, .03f, 0f, 1f,
        .12f, .73f, .04f, 0f, 6f,
        .28f, .36f, .69f, 0f, 11f,
        0f, 0f, 0f, 1f, 0f
    ))
    private val spotlight = LinearGradient(0f,0f,0f,-1f,0x8eb3f8ff.toInt(),0x0089e2fc,Shader.TileMode.CLAMP)
    private val sunset = BitmapFactory.decodeResource(res, R.drawable.coastal_sunset)
    private val tower = BitmapFactory.decodeResource(res, R.drawable.catch_tower)
    private val towerSource = Rect(232, 0, 492, tower.height)
    private val bitmap = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(0f,0f,1f, intArrayOf(0xfffff3ce.toInt(),0x99ffac47.toInt(),0x00ff7722),
            floatArrayOf(0f,.17f,1f),Shader.TileMode.CLAMP)
    }
    private val beam = LinearGradient(0f,0f,0f,4.5f,intArrayOf(0xffffb455.toInt(),0xff754e37.toInt(),
        0xff35384a.toInt(),0xff141d29.toInt()),floatArrayOf(0f,.14f,.42f,1f),Shader.TileMode.CLAMP)
    private val r = RectF()
    private val path = Path()
    private val tickDash = DashPathEffect(floatArrayOf(1.5f, 1.6f), 0f)
    private val white = 0xffeefbff.toInt()
    private val blue = 0xff161f2f.toInt()
    private val dark = 0xff0b1323.toInt()
    private val amber = 0xffffb451.toInt()
    private val mint = 0xff59f4db.toInt()
    private var groundX = 0f
    private var groundY = 0f
    private var s = 1f
    private var time = 0f

    private fun fill(c:Canvas, x:Float,y:Float,w:Float,h:Float,color:Int) {
        p.color=color
        c.drawRect(x,y,x+w,y+h,p)
    }

    private fun strut(c:Canvas,x:Float,y:Float,x1:Float,y1:Float,size:Float,color:Int) {
        line.color=color
        line.strokeWidth=size
        c.drawLine(x,y,x1,y1,line)
    }

    private fun lamp(c:Canvas,x:Float,y:Float,size:Float,color:Int = amber) {
        c.withTranslation(x,y) {
            c.scale(size,size)
            c.drawCircle(0f,0f,1f,glow)
            p.color=color
            c.drawCircle(0f,0f,.22f,p)
        }
    }

    fun draw(c: Canvas,w:Float,h:Float,camX:Float,camY:Float,scale:Float,t:Float) {
        viewWidth=w
        viewHeight=h
        s=scale
        time=t
        groundX=w*.5f-camX*s
        groundY=h*.5f+camY*s
        val atSea=b[3].toInt()==2
        // A slow parallax pan avoids dragging the distant sun with camera shake.
        val horizon=min(groundY - h*(if (atSea) .067f else .043f), h*.724f).coerceAtLeast(.32f*h)
        val artHeight=max(horizon/.797f,w/2.18f)
        val artWidth=max(w*1.09f,artHeight*2.198f)
        val x=(w-artWidth)*.5f-(camX*.00026f).coerceIn(-.04f,.04f)*w
        val y=horizon-artHeight*.797f
        r.set(x,y,x+artWidth,y+artHeight)
        c.drawColor(dark)
        if (mode in 5..9) {
            scenery.draw(c,mode,w,h,horizon,camX,t,sunset,r)
        } else {
            c.drawBitmap(sunset,null,r,bitmap)

            // Reflections drift across the water instead of following the vehicle.
            val sunX=x+artWidth*.688f
            for (i in 0 until 34) {
                val phase=i*7.89f
                val d=(i*.18143f)%1f
                val rippleX=sunX+sin(phase+t*.42f)*(.031f+d*.044f)*w
                val rippleY=horizon+(d*.118f+.0025f*sin(t*1.62f+phase))*h
                strut(c,rippleX,rippleY,rippleX+(i%4+1)*w*.003f,rippleY,h*.0011f,0x75ffd385)
            }
        }
        if (groundY>h+180f*s) return
        c.withTranslation(groundX,groundY) {
            c.scale(s,s)
            if (atSea) {
                drawShip(c)
            } else {
                val left = -groundX/s
                val right = (w-groundX)/s
                if (mode in 8..9) drawOutpost(c,left,right)
                else drawPort(c,left,right)
                if (b[34]>.5f) drawTower(c) else drawPad(c)
            }
            if (b[0].toInt()==1) {
                val a=b[FlightData.MAX_OFFSET]
                val tx=b[FlightData.TARGET_X]
                val ty=-b[FlightData.TARGET_Y]
                val near=abs(b[48])<=a
                line.pathEffect=tickDash
                for (side in -1..1 step 2) {
                    val edge=tx+side*a
                    strut(c,edge,ty-2f,edge,ty-49f,max(.18f,1.4f/s),if (near) 0x805dffda.toInt() else 0x6986d2ea)
                }
                line.pathEffect=null
            }
        }
    }

    private fun drawPort(c:Canvas,left:Float,right:Float) {
        // Two ranks of cryogenic tanks, vents, catwalks and warning lamps.
        for (i in -26..26) {
            val x=i*14f-5f
            if (x < left-24 || x>right+24 || abs(x)<50f) continue
            val v=abs((i*57+3)%17)
            if (v==0 || v==3 || v==7 || v==12) continue
            val height=5f+v*.75f
            if (v in 8..10) {
                fill(c,x-7f,-4f,14f,4f,blue)
                fill(c,x-7f,-4f,14f,.38f,0xff956541.toInt())
                for(j in -2..2) fill(c,x+j*2f,-3f,.95f,.5f,0xffc88750.toInt())
                continue
            }
            fill(c,x-6.2f,-height,12.5f,height,0xff302b39.toInt())
            p.color=0xff302b39.toInt()
            c.drawOval(x-6.2f,-height-2.7f,x+6.3f,-height+2.7f,p)
            fill(c,x+4.7f,-height,.9f,height,0xff714839.toInt())
            fill(c,x-6.2f,-height+1f,12f,.32f,0xff916047.toInt())
            fill(c,x-4f,-height-2f,.45f,height+2f,0xff1b2130.toInt())
            if (v%3==0) {
                fill(c,x,-height-9f,.6f,10f,blue)
                lamp(c,x,-height-9f,1.3f)
            }
            if (v%4==0) lamp(c,x+3f,-3f,1.4f)
        }
        fill(c,left,-1f,right-left,200f,dark)
        fill(c,left,-.85f,right-left,.43f,0xff805542.toInt())
        fill(c,left,2f,right-left,2f,blue)
        for (i in -24..24) {
            val x=i*12f
            if (abs(x)>32f && x>left && x<right) {
                fill(c,x,1f,5f,.3f,0xff6d4741.toInt())
                lamp(c,x+2f,-1f,1.3f)
            }
        }
    }

    /** Pad-side seismograph mast and two banks of inclined photovoltaic panels. */
    private fun drawOutpost(c:Canvas,left:Float,right:Float) {
        val mars=mode==9
        val earth=if(mars) 0xff321826.toInt() else 0xff10192a.toInt()
        val rim=if(mars) 0xffe57044.toInt() else 0xff9cbbd2.toInt()
        fill(c,left,0f,right-left,290f,earth)
        fill(c,left,0f,right-left,.37f,rim)
        for(i in -40..40) {
            val x=i*7.3f
            if(x<left-9f || x>right) continue
            val y=abs((i*13)%11)*.83f+1.25f
            fill(c,x,y,4f,.17f,if(mars) 0x8bad4d38.toInt() else 0x77677d98)
            if(abs(i)>5 && i%3==0) {
                val height=abs(i%7)*.38f+.56f
                path.rewind()
                path.moveTo(x,0f)
                path.lineTo(x+2f,-height)
                path.lineTo(x+3.8f,-height*.82f)
                path.lineTo(x+5f,0f)
                p.color=earth
                c.drawPath(path,p)
                strut(c,x+3.8f,-height*.82f,x+5f,0f,.18f,rim)
            }
        }
        for(side in -1..1 step 2) {
            val x=42f*side
            for(i in 0 until 3) {
                val mid=x+side*i*10.5f
                fill(c,mid-.25f,-3f,.5f,3f,blue)
                c.withRotation(-6f,mid,-3f) {
                    fill(c,mid-5f,-5.5f,10f,4f,0xff111934.toInt())
                    fill(c,mid-4.8f,-5.2f,9.6f,3.4f,0xff27467e.toInt())
                    for(j in -2..2) fill(c,mid+2f*j,-5.2f,.13f,3.4f,0xff7993b7.toInt())
                    fill(c,mid-5f,-5.5f,10f,.24f,rim)
                    fill(c,mid-5f,-3.55f,10f,.12f,0xff7892ba.toInt())
                }
            }
        }
        val mast=-31f
        strut(c,mast,-12f,mast,0f,.55f,blue)
        strut(c,mast,-6f,mast-2f,0f,.34f,blue)
        strut(c,mast,-6f,mast+2f,0f,.34f,blue)
        c.withRotation(-35f,mast,-10f) {
            p.color=rim
            c.drawArc(mast-3.1f,-14f,mast+3.1f,-9f,0f,180f,true,p)
            strut(c,mast,-10f,mast,-13.5f,.22f,blue)
        }
        lamp(c,mast,-13.3f,1.15f)
    }

    private fun floodlight(c:Canvas,x:Float,y:Float,reach:Float,angle:Float) {
        c.withTranslation(x,y) {
            c.rotate(angle)
            c.scale(reach*.25f,reach)
            path.rewind()
            path.moveTo(0f,0f)
            path.lineTo(1f,-1f)
            path.lineTo(-1f,-1f)
            path.close()
            p.color=white
            p.shader=spotlight
            c.drawPath(path,p)
            p.shader=null
        }
    }

    private fun drawPad(c:Canvas) {
        val a=b[FlightData.MAX_OFFSET]
        val y=-b[FlightData.TARGET_Y]
        fill(c,-a-4f,y,2*a+8f,5f,blue)
        fill(c,-a,y,2*a,.58f,amber)
        fill(c,-5f,y,10f,.8f,white)
        for(i in -1..1 step 2) {
            if (mode==6 || mode in 8..9) {
                fill(c,(a+4f)*i-1.5f,y+.7f,3f,1.8f,0xff091525.toInt())
                for(j in -1..1) fill(c,(a+4f)*i+j-.25f,y+1f,.5f,1.1f,amber)
                if(mode==6) floodlight(c,(a+5f)*i,y-4f,24f,-10f*i)
            }
            lamp(c,a*i,y,1.6f,mint)
            fill(c,(a+5f)*i,y-4f,.8f,5f,blue)
            lamp(c,(a+5f)*i,y-4f,2f)
        }
    }

    private fun drawShip(c:Canvas) {
        val half=b[FlightData.SHIP_WIDTH]*.5f
        c.withTranslation(b[45],-b[FlightData.TARGET_Y]) {
            c.rotate(Math.toDegrees(b[47].toDouble()).toFloat())
            path.reset()
            path.moveTo(-half,0f)
            path.lineTo(half,0f)
            path.lineTo(half-3.5f,6.1f)
            path.lineTo(-half+3.5f,6.1f)
            path.close()
            p.color=dark
            c.drawPath(path,p)
            fill(c,-half,0f,2*half,.44f,0xffdda44e.toInt())
            fill(c,-6f,0f,12f,.65f,white)
            fill(c,-half+2.4f,4.1f,2*half-4.8f,1f,0xff963f35.toInt())
            for(i in -5..5) fill(c,i*4f,1.75f,1.5f,.35f,0xffafc4cd.toInt())
            for(i in -1..1 step 2) {
                val edge=(half-1.1f)*i
                fill(c,edge-1.1f,-3.2f,2.2f,3.2f,blue)
                fill(c,edge-.9f,-2.7f,1.8f,.45f,amber)
                fill(c,edge,-5.6f,.27f,3f,dark)
                lamp(c,edge,-5.6f,1.35f)
                lamp(c,edge-i*2f,-.35f,1.2f,mint)
                if (mode==7) {
                    // Wind-blown spindrift starts at the rolling hull, below the deck.
                    for(j in 0 until 21) {
                        val phase=(time*.9f+j*.4127f)%1f
                        val reach=phase*(5f+j%5)
                        val sprayX=edge+i*reach-1.6f*phase
                        val sprayY=4.5f-(j%4+1)*.87f*sin(phase*3.14f)+i*b[47]*12f
                        strut(c,sprayX,sprayY,sprayX+i*.71f,sprayY-.17f,.18f,0xaad0f4fe.toInt())
                    }
                }
            }
        }
        for (i in 0 until 28) {
            val x=(i*7.71f)%74f-37f
            val y=.36f*sin(x*.52f+time*2f)
            strut(c,x,y,x+1.4f,y,.13f,0x80b3d3eb.toInt())
        }
    }

    private fun drawTower(c:Canvas) {
        val x=b[35]
        val half=b[36]*.58f
        val height=b[37]+6f
        r.set(x-half,-height,x+half,0f)
        if (mode==5) bitmap.colorFilter=towerAtNight
        c.drawBitmap(tower,towerSource,r,bitmap)
        bitmap.colorFilter=null
        if(mode==5) {
            for(side in -1..1 step 2) {
                val edge=x+half*.86f*side
                floodlight(c,edge,-3f,height*.44f,side*5f)
                for(i in 1..7) {
                    val level=-height*i/8f
                    fill(c,edge-1f,level,2f,.33f,0xffbbecfc.toInt())
                    if(i%2==0) lamp(c,edge,level,1.55f)
                }
                lamp(c,edge,-height+8f,2.2f,0xffff634f.toInt())
            }
        }
        if (sin(time*4.2f)>.36f) lamp(c,x,-height+1.4f,2.35f,0xffff5246.toInt())
        val y=-b[38]
        val a=b[39]*.5f
        for(side in -1..1 step 2) {
            val base=(a-1.8f)*side
            strut(c,base,y+3f,base+side*2f,0f,3.5f,blue)
            strut(c,base+.9f,y+3f,base+side*2f+.9f,0f,.55f,0xff995d41.toInt())
            strut(c,base,y+3f,-base,0f,.8f,dark)
            lamp(c,base,y,1.95f)
        }
        fill(c,-a-1f,y,a*2f+2f,5f,blue)
        fill(c,-a-1f,y,a*2f+2f,.6f,amber)
        for(i in -3..3) fill(c,i*2.45f,y+1f,1.6f,2.5f,dark)
        drawArm(c,false)
    }

    private fun drawArm(c:Canvas,near:Boolean) {
        val closure=b[41]
        val anchor=b[35]
        val rail=-b[40]
        val delta=if(near) 1f else -1f
        val reach=11f-2.6f*closure
        val depth=delta*(4.5f-3.25f*closure)
        c.withTranslation(anchor,rail+depth) {
            c.rotate(-depth*1.8f)
            val span=reach-anchor
            fill(c,0f,-1f,span,5.8f,dark)
            for(i in 0..7) {
                val x=span*i/8
                strut(c,x,3.7f,x+span/16f,-.5f,.5f,0xff655041.toInt())
                strut(c,x+span/16f,-.5f,x+span/8,3.7f,.52f,0xff474050.toInt())
            }
            fill(c,0f,3.6f,span,1.1f,0xff233140.toInt())
            fill(c,0f,-1.4f,span,.85f,if (near) amber else 0xff94613b.toInt())
            fill(c,span-1f,-2.2f,1.9f,6.5f,blue)
            lamp(c,span,-2f,1.9f,if(b[44]>.5f) mint else amber)
        }
        if (near) {
            c.withTranslation(anchor-7.3f,rail-4f) {
                p.color=white
                p.shader=beam
                c.drawRect(0f,0f,14f,12f,p)
                p.shader=null
                fill(c,1f,5.5f,11.5f,1f,0xffc67937.toInt())
                for(i in 1..4) {
                    fill(c,2f*i+2f,2.5f,1f,1.3f,dark)
                    lamp(c,2f*i+2.5f,9.5f,1.05f)
                }
            }
        }
    }

    fun foreground(c:Canvas) {
        if(mode==6 || mode==7) scenery.weather(c,mode,viewWidth,viewHeight,groundY,time)
        if(b[34]<.5f || groundY-s*(b[40]+14f)>viewHeight) return
        c.withTranslation(groundX,groundY) {
            c.scale(s,s)
            drawArm(c,true)
        }
    }
}
