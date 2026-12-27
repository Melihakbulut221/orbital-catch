package com.orbitalcatch.boosterlander

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Flight artwork in the simulation's local frame. The origin is the bell exit,
 * +Y points along the exhaust, and the tank is 100 drawing units across.
 * The pressure vessel is baked once per vehicle. Everything that can articulate
 * (vanes, gimbals, legs) is drawn live using the native actuator positions.
 */
internal class BoosterRenderer(private val buf: FloatArray) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val dst = RectF()
    // Cache finishes only for the current vehicle. The hangar draws five side by side.
    private val hulls = arrayOfNulls<Bitmap>(PilotCareer.schemes.size)
    private var hullModel = -1
    private var preview = false
    private val model get() = buf[FlightData.SCENARIO].toInt()
    private val livery get() = buf[FlightData.LIVERY].toInt().coerceIn(0, hulls.lastIndex)
    private val accent get() = when (livery) {
        1 -> 0x56ffda
        2 -> 0xffbd34
        3 -> 0xcc99ff
        4 -> 0xff4963
        else -> if (model == 8) 0x8cdcff else 0xff7534
    }

    /** Use on a dedicated BoosterRenderer(FloatArray(FlightData.HEADER)), never the live simulation. */
    fun drawPreview(c: Canvas, bounds: RectF, scenario: Int, livery: Int, heavy: Boolean = scenario < 6 || scenario in 10..11, wear: Float = 0f) {
        if (bounds.isEmpty) return
        preview = true
        buf[FlightData.WEAR] = wear.coerceIn(0f,1f)
        val height = if (heavy) 71f else 47f
        val span = if (heavy) 20.5f else 19.2f
        val total = height + if (heavy) 0f else 2.7f
        val scale = min(bounds.width() / span, bounds.height() / total)
        buf[2] = if (heavy) 0f else 1f
        buf[17] = height
        buf[18] = if (heavy) 9f else 3.7f
        buf[19] = if (heavy) 61.5f else 0f
        buf[28] = 1f
        buf[FlightData.SCENARIO] = scenario.toFloat()
        buf[FlightData.LIVERY] = livery.toFloat()
        c.withTranslation(bounds.centerX(), bounds.centerY() + (height - total * .5f) * scale) {
            draw(c, 0f, 0f, 0f, 0f, scale, 0f)
        }
    }

    private fun ink(rgb: Int, a: Int = 255): Paint {
        paint.shader = null
        paint.color = (a shl 24) or rgb
        return paint
    }

    private fun edge(rgb: Int, width: Float, alpha: Int = 255): Paint {
        outline.color = (alpha shl 24) or rgb
        outline.strokeWidth = width
        return outline
    }

    private fun shade(shader: Shader, strength: Float = 1f): Paint {
        paint.color = Color.WHITE
        paint.alpha = (strength * 255f).toInt().coerceIn(0, 255)
        paint.shader = shader
        return paint
    }

    private fun metal(left: Float, right: Float, vararg colors: Int) =
        LinearGradient(left, 0f, right, 0f, colors.apply {
            for (i in indices) this[i] = this[i] or Color.BLACK
        }, null, Shader.TileMode.CLAMP)

    private fun glow(core: Int, rim: Int) = RadialGradient(0f, 0f, 1f, intArrayOf(
        core or Color.BLACK, rim or 0x80000000.toInt(), rim or 0x22000000, rim
    ), floatArrayOf(0f, 0.23f, 0.61f, 1f), Shader.TileMode.CLAMP)

    private val methane = glow(0xf0ffff, 0x309fff)
    private val kerosene = glow(0xfffacb, 0xff7725)
    private val ignition = glow(0xedfffb, 0x30ffc0)
    private val vapor = glow(0xeaffff, 0x88cfff)
    private val auric = glow(0xffedaf, 0xff8c2b)
    private val bell = metal(-1f, 1f, 0x070c1b, 0x344359, 0x0d1422, 0x050816, 0x865236)
    private val blueJet = jetGradient(0x75f5ff, 0x329cff, 0x7e84fa)
    private val goldJet = jetGradient(0xfff3ad, 0xffaf35, 0xff541f)
    private val hotCore = jetGradient(0xffffff, 0xffffff, 0xfff7dd)

    private fun jetGradient(base: Int, middle: Int, tail: Int) = LinearGradient(
        0f, 0f, 0f, 1f, intArrayOf(
            base or Color.BLACK, middle or 0xe8000000.toInt(), tail or 0x74000000, tail
        ), floatArrayOf(0f, 0.34f, 0.69f, 1f), Shader.TileMode.CLAMP
    )

    private fun Canvas.bloom(x: Float, y: Float, rx: Float, ry: Float, light: Shader, alpha: Float) {
        withTranslation(x, y) {
            scale(rx, ry)
            drawCircle(0f, 0f, 1f, shade(light, alpha))
        }
    }

    fun draw(canvas: Canvas, w: Float, h: Float, camX: Float, camY: Float, scale: Float, simTime: Float) {
        val diameter = buf[18]
        if (diameter <= 0f || scale <= 0f || buf[0].toInt() == 4) return
        val heavy = buf[2] < 0.5f
        val angle = buf[15]
        val nozzleX = buf[11] - sin(angle) * buf[16]
        val nozzleY = buf[12] - cos(angle) * buf[16]
        val x = w * 0.5f + (nozzleX - camX) * scale
        val y = h * 0.5f - (nozzleY - camY) * scale
        val unit = diameter * scale / 100f
        val length = buf[17] * 100f / diameter
        val firing = buf[22] > 0f && buf[21] >= 0.02f
        if (firing) {
            // Keep the exhaust above the visible mount, landing pad or moving deck.
            val surface = when {
                heavy && abs(nozzleX) < buf[39] * 0.55f -> buf[38]
                !heavy && abs(nozzleX - buf[FlightData.TARGET_X]) <= buf[FlightData.MAX_OFFSET] ->
                    buf[FlightData.TARGET_Y]
                else -> 0f
            }
            canvas.exhaust(x, y, angle + buf[24], scale, (nozzleY - surface) * scale, heavy, simTime)
        }
        val key = when {
            heavy -> 0
            model == 8 -> 1
            model == 9 -> 2
            else -> 3
        }
        val skin = key * 16 + (buf[FlightData.WEAR] * 15f).roundToInt()
        if (skin != hullModel) {
            hulls.fill(null)
            hullModel = skin
        }
        val tank = hulls[livery] ?: makeTank(heavy).also { hulls[livery] = it }
        canvas.withTranslation(x, y) {
            canvas.rotate(angle * RAD)
            canvas.scale(unit, unit)
            // A constant physical silhouette, even as fuel burn shifts the center of mass.
            val skirt = if (heavy) 15f else 25f
            canvas.bells(heavy, skirt, firing)
            if (model in 8..9) canvas.landerPods(length)
            else canvas.fins(length, heavy, rear = true)
            dst.set(-54f, -length, 54f, -skirt + 1f)
            canvas.drawBitmap(tank, null, dst, ink(0xffffff))
            if (model !in 8..9) canvas.fins(length, heavy, rear = false)
            if (heavy) canvas.catchLugs(-buf[19] * 100f / diameter)
            else canvas.landingGear(buf[28].coerceIn(0f, 1f), diameter)
            if (firing) {
                val light = if (heavy) methane else kerosene
                canvas.bloom(0f, -2f, 82f, 14f, light, 0.44f + 0.25f * buf[21])
            }
        }
    }

    /** Brushed tank, dusk reflections, welds, feed lines and interstage. No frame-time raster work. */
    private fun makeTank(heavy: Boolean): Bitmap {
        val height = if (heavy) 774f else 1245f
        // Keep even the long, narrow first stage below a 2048 px texture limit.
        val detail = if (preview) 1f else if (heavy) 2f else 1.5f
        val bitmap = createBitmap((108 * detail).toInt(), (height * detail).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(detail, detail)
        c.translate(54f, 0f)
        val skin = if (heavy) metal(-50f, 50f,
            0x0e1827, 0x526986, 0x23364c, 0x33465e, 0x495f77, 0x6a7f97,
            0x91a3bb, 0xd0dded, 0xfff7ef, 0xb1bfd1, 0x747f90, 0x454e61,
            0x3c4457, 0x665a59, 0xbb7451, 0xffc572, 0x633d34
        ) else metal(-50f, 50f,
            0x1b2a43, 0x67768a, 0x9badc7, 0xcdddeb, 0xe4edfa, 0xfdfcf5,
            0xfff4e8, 0xffe3c3, 0xffce94, 0xaa6544
        )
        val graphite = metal(-50f, 50f, 0x08111d, 0x182536, 0x44556c, 0x222939, 0x0d1322, 0x634235)
        val satin = metal(-50f, 50f, 0x38526f, 0x8595a2, 0xd6e3ef, 0x475770, 0xffb972)
        val collar = if (heavy) 36f else 174f
        val base = height - if (heavy) 22f else 55f
        c.drawRect(-50f, if (model in 8..9) collar else 12f, 50f, height, ink(0x09111e))
        c.drawRect(-49f, collar - 2f, 49f, base + 3f, shade(skin))
        val patina = LinearGradient(
            0f, collar, 0f, base, intArrayOf(
                0x7b0c1c33, 0x000d1a2a, 0x21ff9752, if (heavy) 0x4a291d21 else 0xd419202d.toInt()
            ), floatArrayOf(0f, 0.21f, 0.67f, 1f), Shader.TileMode.CLAMP
        )
        c.drawRect(-49f, collar, 49f, base, shade(patina))
        for (i in 0 until (base - collar).toInt()) {
            val y = collar + i
            val alpha = (i * 79 + i * i * 7) % 20
            c.drawLine(-49f, y, 49f, y, edge(if (i % 3 == 0) 0xfef6e5 else 0x0e203f, 0.62f, alpha))
        }
        if (!heavy) {
            // Irregular soot streaks below the RP-1 booster's lower bulkhead.
            for (i in 0 until 48) {
                val x = -48f + 2f * i
                val y = base - 100f - ((i * 43 + i * i * 5) % 255)
                c.drawLine(x, y, x, base, edge(0x172032, 1.8f, 18 + (i * 37) % 41))
            }
        }
        if (livery != 0 || model in 8..9) {
            // Angled pearl paint wraps around the cylindrical tank, underneath panel lines and plumbing.
            val paintwork = when (livery) {
                1 -> metal(-50f, 50f, 0x022033, 0x147875, 0x33f5cc, 0x078577, 0x005264, 0x04373f, 0x74ffdb)
                2 -> metal(-50f, 50f, 0x634028, 0xd9780b, 0xffc753, 0xffedb8, 0xffba16, 0xf9721d, 0xffdc9b)
                3 -> metal(-50f, 50f, 0x1a0939, 0x7434bc, 0xd1acff, 0x9e62ff, 0x6128c2, 0x332169, 0xe9b3ff)
                4 -> metal(-50f, 50f, 0x350c2e, 0x991038, 0xff5459, 0xffb790, 0xed2144, 0x6d0b40, 0xff7d61)
                else -> if (model == 8) satin else metal(-50f,50f,0x4b181e,0xdd4625,0xffb661,0xd4331b,0x8b211c)
            }
            val upper = collar + (base - collar) * .31f
            val lower = collar + (base - collar) * .76f
            fun wrap(from: Float, to: Float, startTilt: Float, endTilt: Float, shader: Shader) {
                path.rewind()
                path.moveTo(-49f, from)
                path.quadTo(4f, from + startTilt * .21f, 49f, from + startTilt)
                path.lineTo(49f, to + endTilt)
                path.quadTo(4f, to + endTilt * .21f, -49f, to)
                path.close()
                c.drawPath(path, shade(shader))
            }
            wrap(collar, collar+48f, 0f, -16f, paintwork)
            wrap(upper-18f, upper-8f, 48f, 48f, graphite)
            wrap(upper, lower, 48f, -66f, paintwork)
            wrap(lower+10f, lower+30f, -66f, -66f, paintwork)
            wrap(base-54f, base, 0f, 0f, paintwork)
            if (livery == 4) {
                // Three polished bands mark mastery of tower, pad and ship.
                val ring = metal(-50f, 50f, 0xa26029, 0xffda6f, 0xfff8c9, 0xfeb15e, 0x9e4b20)
                for (i in 0..2) wrap(upper + i*18f, upper + 9f + i*18f, 48f, 48f, ring)
            }
            c.drawRect(8f, upper+62f, 19f, lower-88f, ink(0xe9fcff, 224))
            c.drawRect(22f, upper+62f, 25f, lower-88f, ink(0xf3fcff, 198))
        }
        val count = if (heavy) 18 else 12
        for (i in 0..count) {
            val y = collar + (base - collar) * i / count
            val bend = (i.toFloat() / count - 0.7f) * 8f
            path.rewind()
            path.moveTo(-49f, y)
            path.quadTo(0f, y + bend, 49f, y)
            c.drawPath(path, edge(0x0b1425, if (i % 5 == 0) 3f else 1.55f, if (heavy) 168 else 85))
            c.withTranslation(0f, 1.6f) {
                c.drawPath(path, edge(0xffead3, 1.0f, 130))
            }
        }
        c.drawRect(-49f, collar, -47f, base, ink(0xaecde4, 188))
        c.drawRect(45f, collar, 48f, base, ink(0xffde8d, 226))
        c.drawRect(48f, collar, 50f, base, ink(0xff9143, 204))
        c.drawRect(28f, collar, 29f, base, ink(0x111522, 117))
        c.drawRect(29f, collar, 30f, base, ink(0xf5bb8c, 135))

        // Rounded interstage rim, cutaways, steel ribs and service openings.
        if (model in 8..9) {
            c.commandSection(collar, graphite, satin)
        } else {
            c.drawRoundRect(-50f, 1f, 50f, collar, 8f, 8f, shade(graphite))
            c.drawRect(-50f, 12f, 50f, collar, shade(graphite))
            c.drawOval(-49f, 0f, 49f, 11f, shade(satin))
            c.drawOval(-44f, 2f, 44f, 8.5f, ink(0x111d30))
            c.drawRect(46f, 7f, 49f, collar, ink(0xffb369, 212))
            if (heavy) {
                for (i in -5..5) {
                    val x = i * 8.3f
                    c.drawRoundRect(x - 2.65f, 14f, x + 2.65f, 29f, 1.1f, 1.1f, ink(0x080d15))
                    c.drawLine(x - 2.5f, 29f, x + 2.5f, 29f, edge(0xa8bdd8, 1f))
                }
            } else {
                for (i in -4..4) {
                    c.drawLine(i * 10f, 8f, i * 10f, collar, edge(0x8195a8, 1.1f, 116))
                }
                c.drawRect(-49f, collar - 25f, 49f, collar - 19f, shade(satin))
            }
        }
        c.drawRect(-50f, collar - 3f, 50f, collar + 1f, shade(satin))
        c.drawRect(-50f, base, 50f, height, shade(graphite))
        c.drawRect(-50f, base - 2f, 50f, base + 2f, shade(satin))
        c.drawRect(-50f, height - 4f, 50f, height, ink(0x050d16))
        for (i in -4..4) {
            c.drawCircle(i * 10f, base + 9f, 1.3f, ink(0x9ea7b1))
        }

        // A bent raceway casting a contact shadow, with clamp brackets and a small access hatch.
        val elbow = height * 0.38f
        path.rewind()
        path.moveTo(-41f, collar + 6f)
        path.lineTo(-41f, elbow - 9f)
        path.quadTo(-41f, elbow, -31f, elbow)
        path.quadTo(-24f, elbow, -24f, elbow + 9f)
        path.lineTo(-24f, base - 14f)
        path.quadTo(-24f, base - 5f, -38f, base - 5f)
        c.drawPath(path, edge(0x060c1c, 9f, 210))
        c.drawPath(path, edge(0x4c5667, 5f))
        c.translate(1f, 0f)
        c.drawPath(path, edge(0xffd8ab, 1.6f, 199))
        c.translate(-1f, 0f)
        for (i in 1..6) {
            val y = elbow + (base - elbow) * i / 7f
            c.drawRect(-30f, y - 2f, -18f, y + 2f, ink(0x172138))
            c.drawRect(-29f, y - 2f, -18f, y - 1f, ink(0xddedff))
        }
        c.drawRoundRect(17f, base - 85f, 34f, base - 57f, 3f, 3f, ink(0x172239, 158))
        for (i in 0..3) c.drawRect(20f, base - 80f + i * 5, 31f, base - 78f + i * 5, ink(0x8294a5))
        // Bake heat staining and fine abrasion into the tank once per recovery.
        // The airframe's flight parameters and the player's paint scheme stay unchanged.
        val wear = buf[FlightData.WEAR].coerceIn(0f,1f)
        if (wear > 0f) {
            val dark = (.21f + .79f*sqrt(wear))
            val reach = (base-collar) * (.12f + .28f*wear)
            val soot = ink(0x172036)
            soot.shader = LinearGradient(0f,base-reach,0f,base,
                intArrayOf(0x00203348, Color.argb((96*dark).toInt(),122,68,41),
                    Color.argb((211*dark).toInt(),9,17,32)),null,Shader.TileMode.CLAMP)
            c.drawRect(-48f,base-reach,48f,base,soot)
            soot.shader = null
            for(i in 0..17) {
                val x = i*5.3f-45f
                val end = base-reach*(.07f+((i*7+model*5)%19)/20f)
                path.rewind()
                path.moveTo(x-3f,base)
                path.quadTo(x-2f,base-19f,x+1f,end)
                path.lineTo(x+3f,base)
                c.drawPath(path,ink(0x0e1b2c,((57+i%4*18)*dark).toInt()))
            }
            for(i in 0 until (wear*15).roundToInt()) {
                val y=base-reach*(.33f+((i*11)%17)/12f)
                val x=((i*29+model*31)%69)-35f
                c.drawLine(x,y,x+6f,y-11f,edge(0x151521,2.1f,140))
                c.drawLine(x+1f,y,x+7f,y-11f,edge(0xffd5ad,1f,155))
            }
        }
        // Small orbit insignia stamped into the upper third of the tank.
        val mark = collar + (base - collar) * 0.215f
        c.drawCircle(5f, mark, 14f, edge(0x10233d, 5f, 224))
        c.rotate(-32f, 5f, mark)
        c.drawOval(-20f, mark - 4.5f, 30f, mark + 4.5f, edge(0x132842, 2.4f))
        c.drawCircle(26f, mark - 2f, 3.6f, ink(accent))
        bitmap.setHasMipMap(true)
        return bitmap
    }

    private fun Canvas.commandSection(h: Float, graphite: Shader, satin: Shader) {
        val luna = model == 8
        path.rewind()
        path.moveTo(-50f, h)
        path.lineTo(-50f, 105f)
        if (luna) {
            path.lineTo(-27f, 18f)
            path.lineTo(-21f, 1f)
            path.lineTo(21f, 1f)
            path.lineTo(27f, 18f)
        } else {
            path.cubicTo(-47f, 64f, -24f, 11f, 0f, 0f)
            path.cubicTo(24f, 11f, 47f, 64f, 50f, 105f)
        }
        path.lineTo(50f, 105f)
        path.lineTo(50f, h)
        path.close()
        drawPath(path, shade(metal(-50f, 50f, 0x1c3351, 0xbbe2ff, 0xffffff, 0xbac0c8, 0xffd6a6)))
        drawPath(path, edge(0x11233c, 2f))
        drawRect(-50f, 105f, 50f, h, shade(graphite))
        drawRect(-50f, 105f, 50f, 120f, ink(accent, 215))
        drawRoundRect(-36f, 77f, 35f, 102f, 8f, 8f, ink(0x061327))
        for (i in -1..1) {
            drawRoundRect(i*20f-8f, 81f, i*20f+8f, 96f, 3f, 3f, ink(0x226889))
            drawRect(i*20f-7f, 82f, i*20f+6f, 86f, ink(0x9ceaff))
        }
        for (i in 0..2) drawRect(-49f, 136f+9f*i, 49f, 140f+9f*i, shade(satin))
        if (luna) {
            drawRect(-24f, 0f, 24f, 16f, shade(graphite))
            drawRect(-25f, 17f, 25f, 23f, shade(satin))
        }
    }

    /** Vacuum maneuvering thrusters on Luna, swept control surfaces on Ares. */
    private fun Canvas.landerPods(length: Float) {
        for (side in -1..1 step 2) {
            withScale(side.toFloat(), 1f) {
                if (model == 8) {
                    for (i in 0..1) {
                        val top = if (i == 0) -length + 158f else -292f
                        drawRoundRect(36f, top, 72f, top+120f, 12f, 12f, ink(0x0c1827))
                        drawRoundRect(45f, top+7f, 69f, top+113f, 9f, 9f, ink(0xbfd9e7))
                        drawRect(47f, top+24f, 70f, top+81f, ink(0xaf662a))
                        drawRect(55f, top+24f, 64f, top+81f, ink(0xffcf79))
                        drawRect(63f, top+90f, 82f, top+104f, ink(0x192238))
                        drawRect(79f, top+88f, 83f, top+106f, ink(accent))
                    }
                } else {
                    for (i in 0..1) {
                        withTranslation(45f, if (i == 0) -length+119f else -275f) {
                            if (i == 0) scale(.77f, .61f)
                            scale(1f - abs(buf[25]) * .32f, 1f)
                            path.rewind()
                            path.moveTo(0f, 0f)
                            path.lineTo(63f, 136f)
                            path.lineTo(63f, 195f)
                            path.lineTo(0f, 213f)
                            path.close()
                            drawPath(path, ink(0x2f3c50))
                            drawPath(path, edge(0x080e1f, 5f))
                            drawLine(1f, 19f, 56f, 141f, edge(0xd0deee, 5f))
                            drawRect(39f, 138f, 59f, 190f, ink(accent))
                        }
                    }
                }
            }
        }
    }

    private fun Canvas.fins(length: Float, heavy: Boolean, rear: Boolean) {
        val deflect = buf[25]
        val heat = buf[26].coerceIn(0f, 1f)
        for (side in -1..1 step 2) {
            withTranslation(side * 42f, -length + if (heavy) 54f else 115f) {
                scale(side.toFloat(), 1f)
                rotate((if (rear) 25f else -29f) + deflect * side * 14f)
                val depth = if (rear) 0.78f else 1f
                scale(depth * if (heavy) 1f else 1.16f, depth * (1f - abs(deflect) * 0.46f))
                drawRoundRect(0f, -10f, 65f, 10f, 3f, 3f, ink(0x06111e))
                drawRoundRect(8f, -7.5f, 62f, 7.5f, 2f, 2f, ink(if (rear) 0x37435a else 0x51647c))
                for (i in 0..6) {
                    val x = 8f + 8f * i
                    drawLine(x, -8f, x + 5f, 8f, edge(0x0a1021, 2.8f))
                    drawLine(x, 8f, x + 5f, -8f, edge(0x0a1021, 2.8f))
                }
                drawLine(7f, 0f, 63f, 0f, edge(0x060e1c, 2.5f))
                drawLine(6f, -9f, 63f, -9f, edge(if (side > 0) 0xffb669 else 0xafcee2, 2f))
                if (livery != 0) drawRect(55f, -10f, 64f, 10f, ink(accent))
                if (heat > 0.04f) {
                    drawRect(6f, 6f, 64f, 10f, ink(0xff6421, (heat * 245).toInt()))
                    bloom(57f, 7f, 37f, 15f, kerosene, heat * 0.8f)
                }
                drawCircle(1f, 0f, 8f, ink(0x0a1422))
                drawCircle(1f, 0f, 3f, ink(0x8292a3))
            }
        }
    }

    private fun Canvas.catchLugs(y: Float) {
        for (side in -1..1 step 2) {
            withScale(side.toFloat(), 1f) {
                drawRoundRect(43f, y - 10f, 71f, y + 7f, 2f, 2f, ink(0x0d1728))
                drawRect(50f, y - 7f, 69f, y + 3f, ink(0xffaa32))
                drawRect(51f, y - 7f, 69f, y - 4f, ink(0xffefac))
                drawCircle(59f, y - 1f, 2.6f, ink(0x783910))
            }
        }
    }

    private fun Canvas.landingGear(deploy: Float, diameter: Float) {
        // The deployed foot tip is 2.6 m below the bell plane, matching the collision model.
        withScale(100f / diameter, 100f / diameter) {
            for (side in -1..1 step 2) {
                withScale(side.toFloat(), 1f) {
                    translate(diameter * 0.5f, -1.1f)
                    val swing = 2.0484f * deploy
                    val dx = 8.05f * sin(swing)
                    val dy = -8.05f * cos(swing)
                    if (deploy > 0.01f) {
                        drawLine(-0.12f, -8.5f, dx * 0.79f, dy * 0.79f, edge(0x0b1724, 0.34f))
                        drawLine(-0.12f, -8.5f, dx * 0.79f, dy * 0.79f, edge(0xdce9ee, 0.16f))
                        drawLine(-0.12f, -8.5f, dx * 0.395f - 0.06f, dy * 0.395f - 4.25f, edge(0x243550, 0.35f))
                        drawCircle(-0.12f, -8.5f, 0.31f, ink(0x0b1522))
                    }
                    rotate(swing * RAD)
                    path.rewind()
                    path.moveTo(-0.38f, 0f)
                    path.lineTo(-0.13f, -7.98f)
                    path.lineTo(0.12f, -7.98f)
                    path.lineTo(0.39f, -1.45f)
                    path.lineTo(0.26f, 0.1f)
                    path.close()
                    drawPath(path, ink(0x091222))
                    drawLine(0.13f, -1f, 0.03f, -7.7f, edge(0x52677f, 0.15f))
                    drawLine(-0.33f, -0.8f, -0.11f, -7.62f, edge(0xffbd72, 0.09f))
                    drawCircle(0f, 0f, 0.35f, ink(0x111b2a))
                    drawCircle(0f, 0f, 0.15f, ink(0xb8d0de))
                    translate(0f, -8.05f)
                    rotate(-swing * RAD)
                    drawRect(-0.5f, -0.25f, 0.5f, 0f, ink(0x080f1d))
                }
            }
        }
    }

    private fun Canvas.bells(heavy: Boolean, skirt: Float, firing: Boolean) {
        val outer = if (heavy) 2 else 1
        val high = buf[22] > buf[23]
        val radius = if (heavy) 9.1f else 14.5f
        for (i in -outer..outer) {
            val lit = firing && (high || abs(i) < outer)
            withTranslation(i * radius * 2f, 0f) {
                if (abs(i) < outer || high) rotate(buf[24] * RAD)
                scale(radius, skirt)
                path.rewind()
                path.moveTo(-0.43f, -1.22f)
                path.lineTo(0.43f, -1.22f)
                path.lineTo(1f, -0.1f)
                path.lineTo(-1f, -0.1f)
                path.close()
                drawPath(path, shade(bell))
                drawOval(-1f, -0.21f, 1f, 0f, ink(if (lit) 0xf3fcff else 0x080c18))
                drawLine(0.95f, -0.12f, 0.5f, -0.97f, edge(0xf8b172, 0.06f, 206))
            }
        }
    }

    private fun Canvas.exhaust(
        x: Float, y: Float, angle: Float, scale: Float, clearance: Float, heavy: Boolean, t: Float
    ) {
        val high = buf[22] > buf[23]
        val power = buf[21].coerceIn(0f, 1f)
        val nominal = if (heavy) (if (high) 72f else 42f) else (if (high) 48f else 30f)
        val length = nominal * scale * (0.45f + 0.65f * power) *
            (0.97f + 0.045f * sin(t * 53f) + 0.025f * cos(t * 91f))
        val count = if (heavy) (if (high) 5 else 3) else (if (high) 3 else 1)
        val width = scale * buf[18] * (if (heavy) 0.182f else 0.29f)
        val radius = max(width * count * 0.5f, scale * 0.8f)
        val plasma = if (heavy) methane else kerosene
        val color = if (heavy) blueJet else goldJet
        withSave {
            if (clearance > 0f && cos(angle) > 0.25f) {
                val reach = clearance / cos(angle)
                if (reach < length * 1.35f) {
                    val hit = x - sin(angle) * reach
                    val strength = (1f - reach / (length * 1.35f)) * (0.5f + power * 0.5f)
                    val spread = min(length * 0.65f, scale * 19f)
                    bloom(hit, y + clearance, spread * 1.4f, spread * 0.27f, auric, strength)
                    bloom(hit, y + clearance, spread * 0.8f, spread * 0.12f, plasma, strength)
                }
                clipRect(0f, 0f, this.width.toFloat(), y + clearance)
            }
            translate(x, y)
            rotate(angle * RAD)
            bloom(0f, length * 0.21f, radius * 5f, length * 0.75f, plasma, 0.68f + power * 0.3f)
            bloom(0f, 0f, radius * 4.5f, radius * 0.35f, vapor, 0.52f)
            // Each visible nozzle has its own turbulent core. The outer shear layer
            // dissipates first, leaving a line of standing shock cells in the jet.
            val mid = count / 2
            for (i in -mid..mid) {
                val flicker = sin(t * 41f + i * 3.75f)
                val drift = cos(t * 22f + i * 2.7f) * 0.26f
                withTranslation(i * width, -0.06f * width) {
                    scale(width, length * (1f - abs(i) * 0.10f + flicker * 0.058f))
                    path.rewind()
                    path.moveTo(-0.41f, 0f)
                    path.cubicTo(-0.94f, 0.24f, drift - 0.52f, 0.76f, drift, 1f)
                    path.cubicTo(drift + 0.65f, 0.72f, 0.92f, 0.26f, 0.41f, 0f)
                    path.close()
                    drawPath(path, shade(color))
                    path.rewind()
                    path.moveTo(-0.32f, 0f)
                    path.quadTo(-0.20f, 0.31f, drift, 0.76f)
                    path.quadTo(0.27f, 0.34f, 0.32f, 0f)
                    path.close()
                    drawPath(path, shade(hotCore, 0.90f))
                    for (k in 0..4) {
                        val f = 0.095f + k * 0.133f
                        val offset = drift * f
                        val half = 0.43f - k * 0.042f
                        path.rewind()
                        path.moveTo(offset, f - 0.062f)
                        path.lineTo(offset + half, f)
                        path.lineTo(offset, f + 0.074f)
                        path.lineTo(offset - half, f)
                        path.close()
                        drawPath(path, ink(0xffffff, 182 - k * 26))
                    }
                }
            }
            if (buf[27] > 0f) {
                bloom(0f, radius * 1.8f, radius * 3.4f, radius * 5.2f, ignition, buf[27])
            }
        }
    }

    private companion object {
        const val RAD = 57.29578f
    }
}
