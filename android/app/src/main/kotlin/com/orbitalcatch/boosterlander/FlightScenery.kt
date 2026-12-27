package com.orbitalcatch.boosterlander

import android.graphics.*
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import kotlin.math.*
import kotlin.random.Random

/** Far field shared by landscape flight and portrait replay export. Every moving detail
 * depends only on the packed clock so that scrubbing never changes a reflection or squall. */
internal class FlightScenery {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private val path = Path()
    private val randomStars = Random(71).let { rng -> FloatArray(960) { rng.nextFloat() } }
    private val rain = FloatArray(144 * 4)
    private val lightning = Path().apply {
        val rng = Random(831)
        moveTo(0f,0f)
        var x = 0f
        for (i in 1..34) {
            val y = i * .009f
            x += (rng.nextFloat() - .53f) * .032f
            lineTo(x,y)
            if (i == 12 || i == 21) {
                val d = if (i == 12) -1f else 1f
                rLineTo(d*.036f,.021f)
                rLineTo(d*.007f,.017f)
                rLineTo(d*.027f,.016f)
                moveTo(x,y)
            }
        }
    }
    private val moonLight = glow(0x8b9edaff.toInt(), 0x336da4fa)
    private val amber = glow(0xffffe0b5.toInt(), 0x91ff803b.toInt())
    private val haze = glow(0x9cc5e0e7.toInt(), 0x65accddf)
    private val dust = glow(0x6cffac71, 0x45fc7c4b)
    private val night = grade(.06f,.09f,.06f, .13f,.25f,.19f, .30f,.26f,.34f, 2,6,26)
    private val mist = grade(.29f,.17f,.04f, .20f,.25f,.04f, .11f,.18f,.18f, 40,67,88)
    private val squall = grade(.09f,.17f,.07f, .11f,.27f,.14f, .15f,.26f,.19f, 3,15,31)
    private val marineLayer = gradient(0x00334455,0x8296b2c2.toInt(),0xf5bed4d7.toInt(),0xd995b6c8.toInt(),0x005c839a)
    private val moonSky = gradient(0xff02050e.toInt(),0xff060c1b.toInt(),0xff142747.toInt(),0xff536589.toInt())
    private val redSky = gradient(0xff190f29.toInt(),0xff512741.toInt(),0xffbc5036.toInt(),0xfff39659.toInt(),0xffffcb8a.toInt())
    private val oceanSky = gradient(0xba020720.toInt(),0x4d050a26,0x120c2444,0x85061739.toInt(),0xee1c4267.toInt())
    private val rainSky = gradient(0xb205101e.toInt(),0x3316354d,0x5616364c,0x70143b4f,0xf3457185.toInt())
    private val earth by lazy(LazyThreadSafetyMode.NONE) { makeEarth() }
    private var terrain: Bitmap? = null
    private var terrainMode = -1

    private fun grade(a:Float,b:Float,c:Float,d:Float,e:Float,f:Float,g:Float,h:Float,i:Float,
                      red:Int, green:Int, blue:Int) = ColorMatrixColorFilter(floatArrayOf(
        a,b,c,0f,red.toFloat(), d,e,f,0f,green.toFloat(), g,h,i,0f,blue.toFloat(), 0f,0f,0f,1f,0f
    ))
    private fun gradient(vararg colors: Int) =
        LinearGradient(0f,0f,0f,1f,colors,null,Shader.TileMode.CLAMP)

    private fun glow(core:Int, rim:Int) = RadialGradient(0f,0f,1f,
        intArrayOf(core, rim, rim and 0xffffff),floatArrayOf(0f,.34f,1f),Shader.TileMode.CLAMP)

    private fun solid(color:Int):Paint {
        p.shader = null
        p.color = color
        return p
    }

    private fun Canvas.wash(shader:Shader,w:Float,y:Float,depth:Float) {
        withTranslation(0f,y) {
            scale(1f,depth)
            solid(Color.WHITE).shader=shader
            drawRect(0f,0f,w,1f,p)
        }
    }

    private fun Canvas.halo(x:Float,y:Float,w:Float,h:Float,light:Shader,alpha:Int=255) {
        withTranslation(x,y) {
            scale(w,h)
            solid(Color.WHITE).shader=light
            p.alpha=alpha
            drawCircle(0f,0f,1f,p)
        }
    }

    fun draw(c:Canvas,scenario:Int,w:Float,h:Float,horizon:Float,camX:Float,t:Float,coast:Bitmap,art:RectF) {
        val pan=(camX*.00026f).coerceIn(-.04f,.04f)*w
        val size=min(h,w)
        // In the wide mission card, the vehicle is offset to the right of the text.
        val x=w*(if (w>2.75f*h) .836f else .699f)-pan
        val y=horizon*.459f
        if (scenario >= 8) {
            val mars=scenario==9
            c.wash(if (mars) redSky else moonSky,w,0f,horizon)
            if (mars) {
                val sy=horizon*.65f
                c.halo(x,sy,.48f*h,.51f*h,amber,152)
                c.halo(x,sy,.14f*h,.14f*h,amber)
                c.drawCircle(x,sy,.037f*size,solid(0xfffff7cf.toInt()))
                c.halo(x,sy,.35f*h,.013f*h,amber,130)
            } else {
                stars(c,w,horizon,pan,t)
                val r=.102f*size
                c.halo(x,y,1.85f*r,1.85f*r,moonLight,140)
                box.set(x-r,y-r,x+r,y+r)
                c.drawBitmap(earth,null,box,solid(Color.WHITE))
            }
            // Keep one landscape resident. Neither the ascent camera nor rotation needs to rebake it.
            val range=terrain?.takeIf { terrainMode==scenario } ?: ridgePanorama(mars).also {
                terrainMode=scenario
                terrain=it
            }
            box.set(-.065f*w-pan,horizon-.34f*h,w*1.065f-pan,horizon+.32f*h)
            c.drawBitmap(range,null,box,solid(Color.WHITE))
            if(mars) cloudBanks(c,w,h,horizon,t,true)
            return
        }

        solid(Color.WHITE).colorFilter=when(scenario) {
            5 -> night
            6 -> mist
            else -> squall
        }
        c.drawBitmap(coast,null,art,p)
        p.colorFilter=null
        when(scenario) {
            5 -> {
                c.wash(oceanSky,w,0f,horizon)
                stars(c,w,horizon*.84f,pan,t)
                val r=.046f*size
                c.halo(x,y,5.6f*r,5.6f*r,moonLight,104)
                c.drawCircle(x,y,r,solid(0xff233b64.toInt()))
                path.rewind()
                path.arcTo(x-r,y-r,x+r,y+r,-70f,180f,true)
                path.cubicTo(x+r*.72f, y+r*.45f,x+r*.94f,y-r*.12f,x+r*.342f,y-r*.94f)
                path.close()
                c.drawPath(path,solid(0xffecf8ff.toInt()))
                // Amber lights on a distant breakwater.
                for (i in 0 until 82) {
                    val u=randomStars[i]
                    if (u in 0.32f..0.68f) continue
                    val lx=u*w-pan
                    c.halo(lx,horizon-.002f*h,.019f*h,.007f*h,amber,137)
                    c.drawCircle(lx,horizon-.002f*h,.0014f*h,solid(0xffffd594.toInt()))
                }
            }
            6 -> {
                c.wash(marineLayer,w,horizon-.62f*h,.88f*h)
                c.halo(x,horizon*.68f,.17f*h,.18f*h,amber,85)
                c.drawCircle(x,horizon*.68f,.035f*size,solid(0x75fff4d3))
                cloudBanks(c,w,h,horizon,t,false)
            }
            7 -> {
                c.wash(rainSky,w,0f,horizon)
                // A glow within the cloud, localized well away from the flight path.
                val pulse=(.5f+.5f*cos(t*1.02f)).pow(26)
                if(pulse>.01f) {
                    val cloudX=w*.276f-pan
                    c.halo(cloudX,.43f*h,.26f*w,.25f*h,moonLight,(pulse*144).toInt())
                    c.withTranslation(cloudX,horizon-.32f*h) {
                        c.scale(h,h)
                        solid(0xffd4f4ff.toInt())
                        p.style=Paint.Style.STROKE
                        p.strokeWidth=.0016f
                        p.alpha=(pulse*pulse*181).toInt()
                        c.drawPath(lightning,p)
                        p.style=Paint.Style.FILL
                        p.strokeWidth=0f
                    }
                }
            }
        }
        if(scenario!=6) {
            val storm=scenario==7
            solid(if (storm) 0x77acd7dc else 0x7795e5fc)
            for(i in 0 until 75) {
                val depth=randomStars[i]*.17f
                val dx=if(storm) randomStars[i+100]*w else x+(depth+.016f)*h*sin(t*.63f+49f*i)
                val dy=horizon+(depth+.002f*sin(t*2f+i))*h
                val crest=(.002f+depth*.03f)*h
                c.drawOval(dx-crest,dy,dx+2f*crest,dy+.0015f*h,p)
            }
        }
    }

    private fun stars(c:Canvas,w:Float,h:Float,pan:Float,t:Float) {
        for(i in 0 until 320) {
            val u=randomStars[3*i]
            val v=randomStars[3*i+1]
            val lum=randomStars[3*i+2]
            val x=w*(1.1f*u-.05f)-pan
            val y=v*h
            val r=h*(.00072f+.0018f*lum*lum)
            if(i%37==0) c.halo(x,y,r*7f,r*7f,moonLight,187)
            solid(if(i%5==0) 0xffffdbb3.toInt() else 0xffdbefff.toInt())
            p.alpha=((115+98*lum+35*sin(t*1.8f+i))*(1f-.52f*v)).toInt()
            c.drawCircle(x,y,r,p)
        }
    }

    private fun cloudBanks(c:Canvas,w:Float,h:Float,horizon:Float,t:Float,mars:Boolean) {
        for(i in 0 until 11) {
            val x=((t*(.018f+.004f*(i%3))+i*.417f)%2f-.5f)*w
            val y=horizon+h*(.085f-.044f*(i%6))
            val height=if(mars) .031f else .084f
            c.halo(x,y,.41f*w,height*h,if(mars) dust else haze)
        }
    }

    fun weather(c:Canvas,mode:Int,w:Float,h:Float,ground:Float,t:Float) {
        if(mode==6) {
            val y=min(ground,h*.79f)
            for (i in 0 until 4) {
                val x=((t*.05f+i*.56f)%2f-.5f)*w
                c.halo(x,y-(i%3)*.06f*h,.55f*w,.09f*h,haze,116)
            }
        }
        if(mode!=7) return
        for(i in 0 until rain.size/4) {
            val speed=.76f+.79f*randomStars[i*3+1]
            val x=(1.03f-((randomStars[i*3]+.47f*h/w*t*speed)%1.06f))*w
            val y=((randomStars[i*3+2]+t*speed)%1.08f-.04f)*h
            rain[4*i]=x
            rain[4*i+1]=y
            rain[4*i+2]=x-.009f*h*speed
            rain[4*i+3]=y+.019f*h*speed
        }
        solid(0x52d6ecff)
        p.strokeWidth=max(.75f,h*.0012f)
        c.drawLines(rain,p)
        p.strokeWidth=0f
    }

    /** Painted orthographic Earth with a day/night terminator and a thin sunlit atmosphere. */
    private fun makeEarth(): Bitmap {
        val bitmap=createBitmap(256,256,Bitmap.Config.ARGB_8888)
        val c=Canvas(bitmap)
        val ink=Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(color:Int) {
            ink.shader=null
            ink.color=color
        }
        fun continent(color:Int,vararg points:Int) {
            path.rewind()
            path.moveTo(points[0].toFloat(),points[1].toFloat())
            for(k in 2 until points.size step 2) path.lineTo(points[k].toFloat(),points[k+1].toFloat())
            path.close()
            fill(color)
            c.drawPath(path,ink)
        }
        ink.shader=RadialGradient(116f,104f,148f,intArrayOf(
            0xff0766a5.toInt(),0xff1865bf.toInt(),0xff083375.toInt()),null,Shader.TileMode.CLAMP)
        c.drawCircle(128f,128f,126f,ink)
        path.rewind()
        path.addCircle(128f,128f,125f,Path.Direction.CW)
        c.clipPath(path)
        c.rotate(-20f,128f,128f)
        continent(0xff96b19d.toInt(), 99,93,102,80,116,76,111,66,128,61,137,49,131,46,
            121,56,124,46,141,33,166,26,199,31,230,48,253,61,249,82,239,88,247,92,
            238,108,226,99,213,138,203,119,198,105,182,99,193,109,174,120,166,100,
            156,96,146,82,141,89,130,78,127,86,120,81,118,88)
        continent(0xffcaac7d.toInt(), 109,89,125,90,135,97,157,96,168,118,183,121,165,143,
            166,165,156,170,146,189,131,197,129,181,123,165,125,152,115,137,95,137,85,123,90,105)
        continent(0xff599b86.toInt(), 89,130,101,129,112,124,138,129,158,121,155,132,161,141,154,158,
            151,166,139,173,123,156,125,149,115,136,98,138)
        continent(0xff66a988.toInt(), 2,104,24,117,35,133,55,139,66,151,58,169,53,186,60,215,37,194,
            26,163,13,155)
        continent(0xffabc8ae.toInt(), 0,96,16,49,54,24,72,40,65,54,51,56,64,65,43,69,32,84,24,85,20,92)
        continent(0xffeaf9ff.toInt(), 64,23,101,9,109,25,88,43,83,51,75,35)
        continent(0xffe2fbff.toInt(), 24,220,103,230,155,220,171,226,219,211,171,265,64,258)
        // Vortices of broken white cloud, stretching toward the limb.
        val rng=Random(72)
        for(i in 0 until 46) {
            val x=rng.nextFloat()*256
            val y=rng.nextFloat()*256
            val a=rng.nextFloat()*6.28f
            for(j in 0..42) {
                val distance=j*.99f
                val phase=a+.068f*j
                val u=x+cos(phase)*distance+rng.nextFloat()*6
                val v=y+sin(phase)*distance*.5f+rng.nextFloat()*6
                fill(Color.argb(46+rng.nextInt(132),240,250,255))
                val half=1f+rng.nextFloat()*5f
                c.drawOval(u-half,v-1f,u+half,v+1.6f,ink)
            }
        }
        fill(Color.WHITE)
        ink.shader=RadialGradient(249f,36f,238f,intArrayOf(
            0x6dcdfcff,0x1235a5ef,0x52051e51,0xef010b20.toInt(),0xff020915.toInt()),
            floatArrayOf(0f,.50f,.68f,.84f,1f),Shader.TileMode.CLAMP)
        c.drawPaint(ink)
        ink.shader=RadialGradient(128f,128f,126f,intArrayOf(
            0x00277bfb,0x17407bff,0x883991ff.toInt(),0xffbaf8ff.toInt()),
            floatArrayOf(0f,.86f,.968f,1f),Shader.TileMode.CLAMP)
        c.drawPaint(ink)
        return bitmap
    }

    /** Three seeded ridgelines with fine scree and separate highlights on sun-facing facets.
     * Baked only on changing worlds. The upper part stays transparent against the live sky. */
    private fun ridgePanorama(mars:Boolean):Bitmap {
        val width=1536
        val height=480
        val result=createBitmap(width,height,Bitmap.Config.ARGB_8888)
        val c=Canvas(result)
        val rng=Random(if(mars) 309 else 114)
        val base=if(mars) intArrayOf(0xffb55d45.toInt(),0xff883833.toInt(),0xff502234.toInt())
                 else intArrayOf(0xff4c6387.toInt(),0xff293b59.toInt(),0xff13213b.toInt())
        val lit=if(mars) intArrayOf(0xffffb965.toInt(),0xfff7884f.toInt(),0xffa44939.toInt())
                else intArrayOf(0xffc0d1e4.toInt(),0xff829ab3.toInt(),0xff536a8d.toInt())
        val knolls=arrayOf(
            intArrayOf(127,110,59,113,143,133,165,184,139,126,137,109,50,81,112,143,110),
            intArrayOf(142,158,156,125,170,189,197,166,207,191,170,172,164,133,158,128,80),
            intArrayOf(135,156,187,166,202,213,221,217,223,205,219,192,174,194,170,199,219)
        )
        val ridge=FloatArray(width)
        for(layer in knolls.indices) {
            val points=knolls[layer]
            for(i in ridge.indices) {
                val segment=i/96
                val slope=(points[segment+1]-points[segment])/96f
                ridge[i]=points[segment]+slope*(i%96)
            }
            var step=64
            var roughness=25f-4f*layer
            while(step>0) {
                for(i in 0 until width step step) {
                    val jitter=roughness*(rng.nextFloat()-.5f)
                    for(j in 0 until step) ridge[i+j]+=jitter*(1f-abs(2f*j/step-1f))
                }
                roughness*=.67f
                step/=2
            }
            path.rewind()
            path.moveTo(0f,height.toFloat())
            for(i in ridge.indices) path.lineTo(i.toFloat(),ridge[i])
            path.lineTo(width.toFloat(),height.toFloat())
            path.close()
            c.drawPath(path,solid(base[layer]))
            c.withClip(path) {
                // Raking light: the tallest outcrops cast facets over the talus below.
                for(i in 0 until width step 2) {
                    val y=ridge[i]
                    val slope=(ridge[min(width-1,i+9)]-ridge[max(0,i-9)])/18f
                    val light=(.29f+slope*.57f+rng.nextFloat()*.29f).coerceIn(.06f,1f)
                    val toe=i+54f+24f*sin(i*.023f)+6f*sin(i*.173f)
                    path.rewind()
                    path.moveTo(i.toFloat(),y-2f)
                    path.lineTo(i+3.5f,y-2f)
                    path.lineTo(toe,241f+rng.nextFloat()*14f)
                    path.close()
                    solid(lit[layer])
                    p.alpha=(light*207f).toInt()
                    c.drawPath(path,p)
                    if(light>.62f) {
                        c.drawLine(i.toFloat(),y+.5f,i+3f,ridge[min(width-1,i+3)]+.5f,p)
                    }
                }
                // Airborne dust between the ranges, or the cool reflected light of the lunar plain.
                val veil=if(mars) 0xfff38b56.toInt() else 0xff607ba0.toInt()
                val alpha=if(layer==2) 0x59000000 else 0x94000000.toInt()
                val hazeTint=veil and 0xffffff
                c.wash(gradient(hazeTint,hazeTint or alpha),width.toFloat(),80f+layer*39f,135f-layer*28f)
            }
        }
        val floor=if(mars) 0xff612932.toInt() else 0xff16243a.toInt()
        val sky=if(mars) 0xffc95836.toInt() else 0xff8598b0.toInt()
        c.wash(gradient(sky,floor,0xff0a1428.toInt()),width.toFloat(),242f,238f)
        p.shader=null
        for(i in 0 until 1900) {
            val x=rng.nextFloat()*width
            val y=242f+rng.nextFloat()*220f
            val span=.02f*(y-225f)*(1f+rng.nextFloat()*5f)
            if(!mars && i%35==0) {
                c.drawOval(x-span,y,x+span,y+span*.24f,solid(0x99657e98.toInt()))
                c.drawOval(x-span,y-span*.08f,x+span,y+span*.11f,solid(0xbd111d34.toInt()))
            } else {
                solid(if (i%4==0) 0x46ffe1bc else 0x4f0b1728)
                c.drawLine(x,y,x+span,y,p)
            }
        }
        return result
    }
}
