package com.orbitalcatch.boosterlander

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.net.toUri
import com.orbitalcatch.boosterlander.FlightData as F
import com.orbitalcatch.boosterlander.L.t
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil

/** Only an explicit tap on Share starts an export. The recipient is chosen in Android's Sharesheet. */
internal class ReplayExporter(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var worker: Thread? = null

    fun cancel() {
        worker?.interrupt()
        worker = null
    }

    fun share(
        frames: List<FloatArray>, day: Int, archive: Boolean, targetScore: Int,
        fixed: Boolean, slow: Boolean, legacy: Boolean,
        drawWorld: (Canvas, FloatArray) -> Unit, onDone: (String?) -> Unit
    ) {
        cancel()
        worker = Thread({
            val thread = Thread.currentThread()
            var file: File? = null
            val clip = try {
                require(frames.size >= 2)
                val directory = File(context.cacheDir, "replays")
                check(directory.isDirectory || directory.mkdirs())
                val cutoff = System.currentTimeMillis() - 86_400_000L
                directory.listFiles()?.filter { it.extension == "mp4" && it.lastModified() < cutoff }
                    ?.forEach { it.delete() }
                val output = File.createTempFile("Orbital-Catch-", ".mp4", directory)
                file = output
                val report = ReplayReport(frames.last(), day, archive, targetScore, fixed, slow, legacy)
                ReplayCard(context, frames.last(), report).write(output, frames, drawWorld)
                output to report.caption
            } catch (exception: Exception) {
                if (!thread.isInterrupted && exception !is InterruptedException) {
                    Log.w("ReplayExporter", "Cannot prepare replay", exception)
                }
                file?.delete()
                null
            } catch (_: OutOfMemoryError) {
                file?.delete()
                null
            }
            main.post {
                // Also guard a completion already queued before pause, retry or teardown.
                if (worker !== thread || (context is Activity && (context.isFinishing || context.isDestroyed))) {
                    clip?.first?.delete()
                    return@post
                }
                worker = null
                if (clip == null) {
                    onDone(t("Couldn't create the video. Check free space or try again.",
                        "Video oluşturulamadı. Depolama alanını kontrol edip tekrar dene.",
                        "Não foi possível criar o vídeo. Confira o espaço livre e tente de novo."))
                    return@post
                }
                val (video, caption) = clip
                try {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".clips", video)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "video/mp4"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        val play = "https://play.google.com/store/apps/details".toUri().buildUpon()
                            .appendQueryParameter("id", "com.orbitalcatch.boosterlander")
                            .appendQueryParameter("referrer", "utm_source=game&utm_campaign=oc140_replay")
                            .build()
                        putExtra(Intent.EXTRA_TEXT, "$caption\n$play")
                        clipData = ClipData.newRawUri("Orbital Catch", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, t("Share replay", "Tekrarı paylaş", "Compartilhar replay")))
                } catch (exception: Exception) {
                    Log.w("ReplayExporter", "Cannot open Sharesheet", exception)
                    video.delete()
                    onDone(t("Couldn't open the share menu.", "Paylaşım menüsü açılamadı.",
                        "Não foi possível abrir o menu de compartilhamento."))
                    return@post
                }
                onDone(null)
            }
        }, "OrbitalCatch-Video").apply { start() }
    }
}

/** The MP4 and the share text describe the same flight, even if midnight passes during export. */
internal class ReplayReport(contact: FloatArray, day: Int, archive: Boolean, targetScore: Int,
                            fixed: Boolean, slow: Boolean, legacy: Boolean) {
    val won = contact[0] == 2f || contact[0] == 3f
    private val assisted = contact[F.ASSISTED] > .5f
    private val score = contact[50].toInt()
    private val scenario = contact[F.SCENARIO].toInt()
    private val daily = scenario == 4
    private val mission = L.mission(contact[1].toInt())
    private val mode = if (assisted) "AUTO" else t("MANUAL", "MANUEL", "MANUAL")
    private val flight = when {
        daily -> (if (archive) t("Daily archive", "Günlük arşiv", "Arquivo diário") else L.scenario(4)) +
            "   ·   " + L.date(day)
        contact[F.TRAINING] > .5f -> t("Training", "Eğitim", "Treino") + "   /   " + L.scenario(scenario)
        scenario != 0 -> L.scenario(scenario)
        else -> mission
    }
    private val speedTag=when {
        fixed -> t("Fixed 1×","Sabit 1×","Fixo 1×")
        slow -> t("0.5× used","0,5× kullanıldı","Usou 0,5×")
        else -> ""
    }
    val header = listOf(flight,mode,speedTag).filter { it.isNotEmpty() }.joinToString("   /   ").uppercase(L.locale)
    private fun points(value: Int) = value.toString() + t(" pts", " puan", " pts")
    private val safe = t("Safe landing", "Güvenli iniş", "Pouso seguro")
    private fun goal(value: Int) = if (value > 0) "≥ " + points(value) else safe
    val objective = if (daily)
        mission + "   ·   " + t("Goal", "Hedef", "Meta") + "   " + goal(targetScore) else ""
    // Only an unassisted success may set a score for the recipient's challenge.
    private val challengeScore = if (won && !assisted && !legacy) score else 0
    val code = if (daily) Flights.code(day, challengeScore, fixed) else ""
    val challenge = t("Manual challenge", "Manuel uçuş hedefin", "Desafio manual") + "   ·   " + goal(challengeScore)
    private val result = when {
        won && contact[34] > .5f -> t("Booster caught", "Roket yakalandı", "Foguete capturado")
        won -> t("Touchdown", "İniş başarılı", "Pouso concluído")
        contact.missedPass -> t("Missed at arm height", "Kol hizasında kaçtı", "Falha na altura dos braços")
        else -> when (contact[F.CAUSE].toInt()) {
            1 -> t("Hard landing", "Sert iniş", "Pouso brusco")
            2 -> t("Excessive drift", "Fazla kayma", "Desvio lateral excessivo")
            3 -> t("Too much tilt", "Fazla eğim", "Inclinação excessiva")
            4 -> t("Too much rotation", "Fazla dönüş", "Rotação excessiva")
            5 -> t("Missed target", "Hedef kaçtı", "Fora do alvo")
            6 -> t("Legs not deployed", "Ayaklar açılmadı", "Pernas recolhidas")
            7 -> t("Tower collision", "Kuleye çarptın", "Colisão com a torre")
            else -> t("Landing failed", "İniş başarısız", "Falha no pouso")
        }
    }
    val headline = if (won && scenario!=15 && !legacy) result + "   ·   " + points(score) else result
    val caption = buildString {
        append("Orbital Catch   ·   ").append(header).appendLine()
        if (daily) appendLine(objective)
        append(headline)
        if (daily) appendLine().appendLine(challenge).append(code)
    }

    // For a tower miss the final physical impact can be far below the catch arms.
    val vertical = contact[if (contact.missedPass) F.PASS_VY else F.IMPACT_VY]
    val offset = abs(contact.reportDx)
    val tilt = contact[if (contact.missedPass) F.PASS_TILT else F.IMPACT_TILT]
}

private class ReplayCard(context: Context, private val contact: FloatArray, private val report: ReplayReport) {
    private val navy = 0xff07172a.toInt()
    private val mint = 0xff60f3db.toInt()
    private val gold = 0xffffc084.toInt()
    private val white = 0xfff4faff.toInt()
    private val muted = 0xffa9c6de.toInt()
    private val heavy = Typeface.create("sans-serif-black", Typeface.NORMAL)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val art = Paint(Paint.FILTER_BITMAP_FLAG)
    private val crop = Rect(280, 0, 1000, 720)
    private val panel = Rect(0, 252, 720, 972)
    private val logo = context.getDrawable(R.drawable.menu_wordmark)?.mutate()?.apply {
        if (report.code.isEmpty()) setBounds(182, 48, 538, 178)
        else setBounds(200, 23, 520, 140)
    }
    fun write(file: File, frames: List<FloatArray>, drawWorld: (Canvas, FloatArray) -> Unit) {
        val world = createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val portrait = createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        try {
            val start = maxOf(frames.first()[4], contact[4] - FlightReplay.SECONDS)
            val duration = (contact[4] - start).coerceAtLeast(0f)
            val count = ceil(duration * FlightReplay.RATE).toInt().coerceAtLeast(1)
            val state = FloatArray(contact.size)
            val scene = Canvas(world)
            val canvas = Canvas(portrait)
            var cursor = 0
            // Keep the contact report readable for an extra 1.5 s without rerendering it.
            ReplayEncoder.encode(file, count + FlightReplay.RATE * 3 / 2) { index ->
                if (index <= count) {
                    val progress = index.toFloat() / count
                    val time = start + duration * progress
                    if (index == count) contact.copyInto(state) else {
                        while (cursor < frames.size - 2 && frames[cursor + 1][4] <= time) cursor++
                        FlightReplay.interpolate(frames[cursor], frames[cursor + 1], time, state)
                    }
                    scene.withSave {
                        drawWorld(scene, state)
                    }
                    compose(canvas, world, state, progress, contact[4] - time)
                }
                portrait
            }
        } finally {
            portrait.recycle()
            world.recycle()
        }
    }

    private fun decimal(value: Float) = L.number(abs(value), 1)

    private fun compose(c: Canvas, world: Bitmap, b: FloatArray, progress: Float, remaining: Float) {
        val ended = progress >= 1f
        val accent = if (!ended || report.won) mint else gold
        fun label(value: String, x: Float, y: Float, size: Float, color: Int, width: Float, tracking: Float = 0f) {
            text.color = color
            text.typeface = if (size >= 30f) heavy else Typeface.DEFAULT_BOLD
            text.textSize = size
            text.letterSpacing = tracking
            val measured = text.measureText(value)
            if (measured > width) text.textSize *= width / measured
            c.drawText(value, x, y, text)
        }
        c.drawColor(navy)
        logo?.draw(c)
        if (report.code.isEmpty()) {
            label(report.header, 360f, 224f, 23f, mint, 632f, .1f)
        } else {
            label(report.header, 360f, 181f, 23f, mint, 648f, .055f)
            label(report.objective, 360f, 225f, 26f, white, 648f)
        }
        c.drawBitmap(world, crop, panel, art)
        text.color = 0xff29415c.toInt()
        c.drawRect(0f, 972f, 720f, 978f, text)
        text.color = accent
        c.drawRect(0f, 972f, progress * 720f, 978f, text)
        val headline = if (ended) report.headline else
            L.scenario(3) + "   T−" + decimal(remaining) + t(" s", " sn", " s")
        label(headline, 360f, 1050f, 47f, accent, 646f)
        val speed = if (ended) report.vertical else b[14]
        val offset = if (ended) report.offset else b[48]
        val angle = if (ended) report.tilt else Math.toDegrees(b[15].toDouble()).toFloat()
        fun metric(x: Float, title: String, value: String) {
            label(title, x, 1111f, 20f, muted, 213f, .12f)
            label(value, x, 1158f, 36f, white, 213f)
        }
        metric(138f, if(b[3]==2f) t("VS DECK","GÜVERTEYE GÖRE","VS CONVÉS") else t("VERTICAL", "DİKEY HIZ", "VERTICAL"), (if(ended) precision(speed,b[F.MAX_FALL]) else decimal(speed)) + " m/s")
        val delta = if (ended) offsetText(offset,b[F.MAX_OFFSET]) else decimal(offset)
        metric(360f, t("OFFSET", "SAPMA", "DESVIO"), delta + " m")
        metric(582f, t("TILT", "EĞİM", "INCLINAÇÃO"), decimal(angle) + "°")
        if (report.code.isEmpty()) {
            label(t("Play Orbital Catch on Google Play", "Orbital Catch’i Google Play’den indir",
                "Baixe Orbital Catch no Google Play"), 360f, 1231f, 25f, muted, 630f, .025f)
        } else {
            label(report.challenge, 360f, 1208f, 24f, muted, 648f)
            label(report.code, 360f, 1252f, 32f, mint, 648f, .075f)
        }
    }
}
