package com.orbitalcatch.boosterlander

import android.content.SharedPreferences
import androidx.core.content.edit
import com.orbitalcatch.boosterlander.L.t
import java.util.Locale
import kotlin.math.abs

/** A zero goal means "land safely". A challenge identifies conditions, never verifies a score. */
internal data class DailyRequest(val day: Int, val goal: Int = 0,
                                 val fixed: Boolean = false, val legacy: Boolean = false)

/** Practice-only parameters, in simulation units. Never enter a record or the pilot log. */
internal data class FlightSettings(
    val mission: Int = 0,
    val altitude: Float = 450f,
    val fuel: Float = 100f,
    val wind: Float = 0f,
    val wave: Float = 1f,
    val gravity: Float = 9.81f,
    val power: Float = 100f,
    val singleIgnition: Boolean = false
)

/** Scenario numbers mirror game.hpp. Menu IDs are negative for non-campaign flights. */
internal object Flights {
    val lessons = listOf(1, 2, 3, 10, 11, 12, 13)
    val specials = listOf(4, 5, 6, 7, 8, 9, 14, 15)
    val titles get() = (0..15).map { L.scenario(it) }
    fun today() = (System.currentTimeMillis() / 86_400_000L).coerceIn(0, 999999).toInt()
    fun date(day: Int) = L.date(day)
    // Reserve disjoint namespaces for the old scoring model, current flights and locked 1×.
    fun recordKey(scenario: Int, mission: Int, day: Int, fixed: Boolean = false) =
        oldRecordKey(scenario, mission, day) + if (fixed) 4_000_000 else 2_000_000

    fun oldRecordKey(scenario: Int, mission: Int, day: Int) = when (scenario) {
        0 -> mission
        4 -> 1000 + day
        else -> 100 + scenario
    }

    // Mission templates 0 and 1 both use the tower. Week starts Monday 00:00 UTC.
    fun week(day: Int) = (day + 3) / 7
    fun objective(day: Int) = (day % 4 - 1).coerceAtLeast(0)
    fun inWeekRange(day: Int, launchDay: Int) = day >= 0 && day in launchDay-6..launchDay

    // Explicit ruleset and a small decimal check to catch transcription errors in clips.
    private val format = Regex("OC-(140|150)-([0-9]{1,6})(?:-([0-9]{1,4}))?(-1X)?-([0-9]{2})")
    fun code(day: Int, goal: Int = 0, fixed: Boolean = false, legacy: Boolean = false): String {
        require(day in 0..999999 && goal in 0..1000 && !(legacy && fixed))
        val rule = if (legacy) "140" else "150"
        val body = "OC-$rule-$day" + (if (goal > 0) "-$goal" else "") + (if (fixed) "-1X" else "")
        val check = body.fold(0) { result, c -> (result * 10 + c.code) % 97 }
        return "$body-" + check.toString().padStart(2, '0')
    }
    fun parse(value: String, today: Int = today()): DailyRequest? {
        val normalized = value.trim().uppercase(Locale.ROOT)
        val parts = format.matchEntire(normalized)?.groupValues ?: return null
        val legacy = parts[1] == "140"
        val day = parts[2].toInt()
        val goal = parts[3].toIntOrNull() ?: 0
        val fixed = parts[4].isNotEmpty()
        if (day > today || goal > 1000 || (legacy && fixed) ||
            normalized != code(day, goal, fixed, legacy)) return null
        // A 1.4 score has no comparable target under the new fuel and speed rules.
        return DailyRequest(day, if (legacy) 0 else goal, fixed, legacy)
    }
}

internal data class FlightLogEntry(val day:Int, val mode:Int, val mission:Int, val score:Int,
                                   val offset:Float, val fuel:Float, val cause:Int,
                                   val rules:Int=150) {
    val success get() = cause == 0
    fun encode() = "$day,$mode,$mission,$score,$offset,$fuel,$cause,$rules"
    companion object {
        fun decode(input: String?): FlightLogEntry? {
            val f = input?.split(',') ?: return null
            if (f.size !in 7..8) return null
            val rules = if (f.size == 7) 140 else f[7].toIntOrNull() ?: return null
            if (rules !in listOf(140,150,151)) return null
            val entry=FlightLogEntry(f[0].toIntOrNull() ?: return null, f[1].toIntOrNull() ?: return null,
                f[2].toIntOrNull() ?: return null, f[3].toIntOrNull() ?: return null,
                f[4].toFloatOrNull() ?: return null, f[5].toFloatOrNull() ?: return null,
                f[6].toIntOrNull() ?: return null, rules)
            return entry.takeIf { it.day in 0..999999 && it.mission in 0..3 && (it.mode in 0..9 || it.mode == 14) &&
                it.offset.isFinite() && it.fuel.isFinite() }
        }
    }
}

internal class PilotCareer(private val prefs: SharedPreferences) {
    companion object {
        val schemes = listOf("Titanium", "Aurora", "Solar", "Nova", "Corona")
        val ranks get() = listOf(t("Cadet","Öğrenci","Cadete"), t("Pilot","Pilot","Piloto"),
            t("Commander","Komutan","Comandante"), t("Ace","As pilot","Ás"),
            t("Chief Pilot","Başpilot","Piloto-chefe"))
        val thresholds = listOf(0, 25, 75, 150, 250)
        val fuelTargets = listOf(72, 69, 73, 71)
        val models = listOf("HEAVY", "F9", "LUNA", "ARES")
        val serials = listOf("OC-H01", "OC-F02", "OC-L03", "OC-A04")
        const val WEEKLY_BONUS = 30
        fun model(mode: Int, mission: Int) = when (mode) {
            8 -> 2
            9 -> 3
            6, 7, 12, 13, 14 -> 1
            0, 4, 15 -> if (mission < 2) 0 else 1
            else -> 0
        }
        fun medalFlags(mission: Int, offset: Float, fuel: Float): Int =
            1 or (if (abs(offset) < 1f) 2 else 0) or (if (fuel >= fuelTargets[mission]) 4 else 0)
        fun level(xp: Int) = thresholds.indexOfLast { it <= xp }.coerceAtLeast(0)
    }

    // Transient choice consumed once by GameCanvasView. Never change the day of an active run.
    var pending: DailyRequest? = null
    var freeFlight = FlightSettings(
        prefs.getInt("free_target",0).coerceIn(0,3),
        prefs.getInt("free_altitude",450).coerceIn(120,1200).toFloat(),
        prefs.getInt("free_fuel",100).coerceIn(30,100).toFloat(),
        prefs.getInt("free_wind",0).coerceIn(-15,15).toFloat(),
        prefs.getInt("free_wave",10).coerceIn(0,40)/10f,
        prefs.getInt("free_gravity",981).coerceIn(162,1200)/100f,
        prefs.getInt("free_power",100).coerceIn(70,130).toFloat(),
        prefs.getBoolean("free_ignition",false)
    )
        set(value) {
            field=value
            prefs.edit {
                putInt("free_target", value.mission)
                putInt("free_altitude", value.altitude.toInt())
                putInt("free_fuel", value.fuel.toInt())
                putInt("free_wind", value.wind.toInt())
                putInt("free_wave", Math.round(value.wave * 10))
                putInt("free_gravity", Math.round(value.gravity * 100))
                putInt("free_power", value.power.toInt())
                putBoolean("free_ignition", value.singleIgnition)
            }
        }
    val xp get() = prefs.getInt("career_xp", 0)
    // The final rank also requires precision and fuel medals on every target type.
    val tier get() = minOf(level(xp), if (medalCount == 12) 4 else 3)
    val livery get() = prefs.getInt("paint", 0).coerceIn(0, tier)
    val medalCount get() = (0..3).sumOf { Integer.bitCount(medals(it)) }
    fun medals(index: Int) = prefs.getInt("medals_$index", 0)
    fun learned(step: Int) = prefs.getBoolean("lesson_$step", false)
    fun dailyDone(day: Int) = prefs.getBoolean("daily_$day", false)
    fun landed(mode: Int) = prefs.getBoolean("landed_$mode", false)
    fun weekly(day: Int) = prefs.getInt("week_${Flights.week(day)}", 0)
    val weeksCompleted get() = prefs.getInt("weeks_done", 0)

    // Prior versions tracked only per-day completions. A previous daily counts as Earth,
    // even for a returning pilot who flew no campaign or night, fog or storm missions.
    private val priorDaily by lazy {
        prefs.all.any { (key, value) ->
            value == true && key.startsWith("daily_") && key.removePrefix("daily_").toIntOrNull()!=null
        }
    }

    // Use existing earned medals and special-flight flags on upgrade. No invented log entries.
    val badges get() = listOf(
        ((medalCount > 0 || (5..7).any { landed(it) } || landed(14) || prefs.getBoolean("daily_earth", false) || priorDaily)
                && landed(8) && landed(9)),
        (medals(0) and medals(1) and 2) != 0,
        medals(3) and 1 != 0 && landed(7),
        weeksCompleted > 0
    )

    fun equip(index: Int) {
        if (index in 0..tier) prefs.edit { putInt("paint", index) }
    }

    fun flights(model: Int) = prefs.getInt("body_${model}_flights", 0)
    fun recovered(model: Int) = prefs.getInt("body_${model}_safe", 0)
    fun wear(model: Int) = (recovered(model) / 15f).coerceIn(0f, 1f)
    fun log(model: Int, index: Int) =
        FlightLogEntry.decode(prefs.getString("log_${model}_$index", ""))

    private fun saveEntry(edit: SharedPreferences.Editor, entry: FlightLogEntry) {
        val model = model(entry.mode, entry.mission)
        val count = flights(model)
        edit.putString("log_${model}_$count", entry.encode())
            .putInt("body_${model}_flights", count + 1)
        if (entry.success) edit.putInt("body_${model}_safe", recovered(model) + 1)
    }

    /** Called once for an unsuccessful manual, non-practice flight. */
    fun failed(mode:Int, mission:Int, day:Int, offset:Float, fuel:Float, cause:Int, fixed:Boolean=false) {
        if (mode in Flights.lessons || mode == 15) return
        prefs.edit {
            saveEntry(this, FlightLogEntry(day, mode, mission, 0, abs(offset), fuel,
                if (cause == 0) -1 else cause, if (fixed) 151 else 150))
        }
    }

    /** One atomic preference edit per completion. No AUTO flight may enter this path. */
    fun finish(mode: Int, mission: Int, day: Int, offset: Float, fuel: Float,
               score: Int = 0, launchDay: Int = day, fixed: Boolean = false): String {
        if (mode == 15) return ""
        val oldTier = tier
        val before = xp
        var gain = 5
        val archive = mode == 4 && day != launchDay
        if (mode == 4 && day !in 0..launchDay) return ""
        lateinit var detail: String
        prefs.edit {
            if (mode !in Flights.lessons && !archive)
                saveEntry(this, FlightLogEntry(day,mode,mission,score,abs(offset),fuel,0,if(fixed) 151 else 150))
            var weeklyReward = false
            detail = when (mode) {
                0 -> {
                    val old = medals(mission)
                    val flags = old or medalFlags(mission, offset, fuel)
                    gain += 10 * Integer.bitCount(flags xor old)
                    putInt("medals_$mission", flags)
                    val target = L.percent(fuelTargets[mission])
                    when {
                        flags == 7 -> t("All three medals earned","Üç madalya tamam","Três medalhas obtidas")
                        flags and 2 == 0 -> t("Aim for less than 1 m","Hedef 1 m’den az sapma","Meta abaixo de 1 m")
                        else -> t("Keep at least $target fuel","En az $target yakıt bırak","Guarde ao menos $target de combustível")
                    }
                }
                in Flights.lessons -> {
                    gain = if (learned(mode)) 0 else 10
                    putBoolean("lesson_$mode", true)
                    when (mode) {
                        1 -> t("Try steering next","Sırada yön kontrolü var","Agora tente virar")
                        2 -> t("Add throttle to the approach","Şimdi gazı da yönet","Agora ajuste a potência")
                        3 -> t("Practice braking next","Sırada fren çalışması var","Agora pratique a frenagem")
                        10 -> t("Try braking at full speed","Şimdi tam hızda frenle","Agora freie em tempo real")
                        12 -> t("Try landing on the pad","Şimdi piste inmeyi dene","Tente pousar na pista")
                        13 -> t("Try landing on the ship","Şimdi gemiye inmeyi dene","Tente pousar no navio")
                        else -> t("Try a full tower catch","Şimdi kulede yakalamayı dene","Tente a captura completa")
                    }
                }
                4 -> {
                    gain = if (archive) 0 else if (dailyDone(day)) 5 else 25
                    if (!archive) putBoolean("daily_$day", true).putBoolean("daily_earth", true)
                    val old = weekly(launchDay)
                    val flags = if (Flights.inWeekRange(day, launchDay)) old or (1 shl Flights.objective(day)) else old
                    if (flags != old) {
                        putInt("week_${Flights.week(launchDay)}", flags)
                        if (flags == 7) {
                            weeklyReward = true
                            gain += WEEKLY_BONUS
                            putInt("weeks_done", weeksCompleted + 1)
                        }
                    }
                    when {
                        weeklyReward -> t("Weekly trio complete","Haftalık üçlü tamam","Trio semanal completo")
                        flags != old -> t("Weekly trio","Haftalık üçlü","Trio semanal") + "  ${Integer.bitCount(flags)}/3"
                        archive -> t("Practice complete","Alıştırma tamam","Treino concluído")
                        else -> t("Daily flight complete","Günlük uçuş tamam","Voo diário concluído")
                    }
                }
                else -> {
                    if (!landed(mode)) gain += 10
                    putBoolean("landed_$mode", true)
                    L.scenario(mode) + t(" complete"," tamam"," concluído")
                }
            }
            putInt("career_xp", before + gain)
        }
        if (gain == 0) return detail
        val milestone = if (tier > oldTier)
            schemes[tier] + t(" unlocked"," açıldı"," liberada") else detail
        return "+$gain XP     $milestone"
    }
}
