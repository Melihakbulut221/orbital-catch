package com.orbitalcatch.boosterlander

import android.content.res.Resources
import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import com.orbitalcatch.boosterlander.FlightData as F
import kotlin.math.*

/** No view or simulation state is shared between the live and video renderers. */
internal class FlightWorld(resources:Resources, private val buf:FloatArray) {
    private val flight get() = buf[0].toInt() == 1
    private val training get() = buf[F.TRAINING] > .5f
    private val site by lazy(LazyThreadSafetyMode.NONE) { RecoverySite(resources, buf) }
    var ghost:PilotGhost?=null
    private val booster = BoosterRenderer(buf)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val addPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    // Cache one alpha mask for the exhaust and smoke. Each particle keeps the
    // color and opacity from the simulation without a new shader per sprite.
    private val particleRect = RectF()
    private val particleMask = createBitmap(64, 64, Bitmap.Config.ALPHA_8).also {
        val brush = Paint().apply {
            shader = RadialGradient(32f,32f,32f,
                intArrayOf(Color.WHITE,0xbcffffff.toInt(),0x36ffffff,0x00ffffff),
                floatArrayOf(0f,.34f,.74f,1f),Shader.TileMode.CLAMP)
        }
        Canvas(it).drawRect(0f,0f,64f,64f,brush)
    }
    private val trail = Path()
    private val dash = DashPathEffect(floatArrayOf(7f,10f),0f)

    fun draw(c:Canvas,w:Float,h:Float,endClock:Float=0f,guides:Boolean=false,
             unit:Float=1f,left:Float=0f,right:Float=0f) {
        // Default lens tracks the vehicle. WIDE shows the whole approach, LOCK follows the booster.
        val mode = buf[F.CAMERA].toInt()
        val withTower = buf[34]>.5f
        var camX=buf[8]
        var camY=buf[9]
        var viewH=buf[10].coerceAtLeast(80f)
        if(mode==0 || mode==1) {
            val roof=buf[12]+(buf[17]-buf[16])*cos(buf[15])
            val targetX=buf[F.TARGET_X]
            val maxSpan=if(withTower) 207f else 137f
            val wide=max(maxSpan,max(roof/.59f,abs(buf[11]-targetX)*1.5f))
            // Ease out on approach so the deck or catch arms enter view before braking ends.
            val approach = ((2.1f*maxSpan-roof)/maxSpan).coerceIn(0f,1f)
            val span = if(training) maxSpan else maxSpan*(1f+.58f*approach*approach*(3f-2f*approach))
            viewH=if(mode==1) wide else max(maxSpan,min(wide,max(span,abs(buf[48])*1.52f)))
            camX=targetX+(buf[11]-targetX)*.56f
            camY=max(.263f*viewH,roof-.32f*viewH)
        }
        val scale=h/viewH
        if(!flight) {
            // Leave the landing and its effects visible beside the debrief.
            val pan=(endClock/.60f).coerceIn(0f,1f)
            camX += .21f*w/scale * pan*pan*(3f-2f*pan)
        }
        site.draw(c,w,h,camX,camY,scale,buf[4])
        if(flight && guides) drawGuidance(c,w,h,camX,camY,scale,unit,left,right)
        drawParticles(c,w,h,camX,camY,scale,false)
        drawParticles(c,w,h,camX,camY,scale,true)
        if(flight && guides) ghost?.draw(c,buf,w,h,camX,camY,scale,unit)
        if(buf[0]!=4f) booster.draw(c,w,h,camX,camY,scale,buf[4])
        site.foreground(c)
        drawShockwaves(c,w,h,camX,camY,scale)
    }

    private fun wxToSx(x:Float,camX:Float,s:Float,w:Float)=w*.5f+(x-camX)*s
    private fun wyToSy(y:Float,camY:Float,s:Float,h:Float)=h*.5f-(y-camY)*s

    private fun drawGuidance(c:Canvas,w:Float,h:Float,camX:Float,camY:Float,s:Float,
                             u:Float,safeInsetLeft:Float,safeInsetRight:Float) {
        val tx=wxToSx(buf[F.TARGET_X],camX,s,w)
        val ty=wyToSy(buf[F.TARGET_Y],camY,s,h)
        val floor=h-87f*u
        val aligned=abs(buf[48])<=buf[F.MAX_OFFSET]
        val accent=if(aligned) 0xff60f3db.toInt() else 0xffffce85.toInt()
        val px=buf[11]-sin(buf[15])*buf[16]
        val py=buf[12]-cos(buf[15])*buf[16]
        if(buf[30]>8f && buf[49]>4f) {
            trail.rewind()
            trail.moveTo(wxToSx(px,camX,s,w),wyToSy(py,camY,s,h))
            val gravity = buf[F.GRAVITY]
            // The velocity readout on a ship is deck-relative. Project in world coordinates.
            val vx = buf[13]+buf[F.DECK_VX]
            val vy = buf[14]+buf[F.DECK_VY]
            for (i in 1..19) {
                val t=.165f*i
                val y=wyToSy(py+vy*t-gravity*.5f*t*t,camY,s,h)
                if(y>floor) break
                trail.lineTo(wxToSx(px+vx*t,camX,s,w),y)
            }
            strokePaint.color=0x99e2f8ff.toInt()
            strokePaint.strokeWidth=1.05f*u
            strokePaint.pathEffect=dash
            c.drawPath(trail,strokePaint)
            strokePaint.pathEffect=null
        }
        // Off-screen target stays on its true bearing and uses the same position as the radar.
        if(ty>floor) {
            val x=tx.coerceIn(safeInsetLeft+188*u,w-safeInsetRight-182*u)
            val y=floor-22*u
            fillPaint.color=0xdb091a30.toInt()
            c.drawRoundRect(x-50*u,y-13*u,x+50*u,y+13*u,8*u,8*u,fillPaint)
            guidePaint.color=accent
            guidePaint.textSize=11*u
            val target=if(buf[34]>.5f) L.t("ARMS","KOLLAR","BRAÇOS") else if(buf[3]==2f) L.t("DECK","GÜVERTE","CONVÉS") else L.t("PAD","PİST","BASE")
            c.drawText(target+"  "+max(0f,buf[49]).roundToInt()+" m",x,y+4*u,guidePaint)
            trail.rewind()
            trail.moveTo(x-5*u,y+16*u)
            trail.lineTo(x+5*u,y+16*u)
            trail.lineTo(x,y+21*u)
            trail.close()
            fillPaint.color=accent
            c.drawPath(trail,fillPaint)
        }
    }

    private fun drawParticles(canvas: Canvas, w: Float, h: Float, camX: Float, camY: Float, scale: Float, additivePass: Boolean) {
        val packed = buf[55].toInt()
        val pCount = packed / 16
        val base = F.HEADER
        val pPaint = if (additivePass) addPaint else fillPaint
        for (p in 0 until pCount) {
            val off = base + p * 9
            val kind = buf[off + 7].toInt()
            val isAdd = (kind == 1)
            if (isAdd != additivePass) continue
            val alpha = (buf[off + 6] * (if (flight && isAdd) 46f else if (flight) 145f else 255f)).toInt().coerceIn(0, 255)
            val sz = buf[off + 2] * scale
            if (alpha <= 2 || sz <= 0.6f) continue
            val sx = wxToSx(buf[off], camX, scale, w)
            val sy = wyToSy(buf[off + 1], camY, scale, h)
            pPaint.color = Color.argb(
                alpha,
                (buf[off + 3] * 255).toInt().coerceIn(0, 255),
                (buf[off + 4] * 255).toInt().coerceIn(0, 255),
                (buf[off + 5] * 255).toInt().coerceIn(0, 255)
            )
            if (kind == 2) {
                canvas.withTranslation(sx, sy) {
                    canvas.rotate(Math.toDegrees(buf[off + 8].toDouble()).toFloat())
                    canvas.drawRect(-sz * 0.6f, -sz * 0.25f, sz * 0.6f, sz * 0.25f, pPaint)
                }
            } else {
                val radius = .76f * sz
                particleRect.set(sx-radius,sy-radius,sx+radius,sy+radius)
                canvas.drawBitmap(particleMask, null, particleRect, pPaint)
            }
        }
    }

    private fun drawShockwaves(canvas: Canvas, w: Float, h: Float, camX: Float, camY: Float, scale: Float) {
        val swCount = buf[55].toInt() % 16
        val base = F.HEADER + 360 * 9
        for (s in 0 until swCount) {
            val off = base + s * 4
            val alpha = (buf[off + 3] * 185).toInt().coerceIn(0, 255)
            strokePaint.color = Color.argb(alpha, 255, 220, 165)
            strokePaint.strokeWidth = max(2f, 5f * buf[off + 3])
            canvas.drawCircle(wxToSx(buf[off], camX, scale, w), wyToSy(buf[off + 1], camY, scale, h), buf[off + 2] * scale, strokePaint)
        }
    }

}
