package com.orbitalcatch.boosterlander

import android.content.SharedPreferences
import androidx.core.content.edit

/** Preserve the old undifferentiated scores. Only new flights have verifiable assist history. */
internal class FlightRecords(private val prefs: SharedPreferences) {
    private fun prefix(assisted:Boolean) = if(assisted) "auto" else "pilot"
    fun best(mission:Int,assisted:Boolean) = prefs.getInt(prefix(assisted)+"_score_"+mission,0)

    fun slow(mission:Int)=prefs.getBoolean("pilot_slow_"+mission,false)

    fun finish(mission:Int, assisted:Boolean, score:Int, grade:String,usedSlow:Boolean=false):Boolean {
        val best=best(mission,assisted)
        // An equal full-speed flight supersedes a slow trace. Never relabel a 1×
        // record with a tie flown at half speed.
        if (score<=best) {
            if (score==best && !assisted && !usedSlow && slow(mission))
                prefs.edit { putBoolean("pilot_slow_$mission", false) }
            return false
        }
        val mode=prefix(assisted)
        prefs.edit {
            putInt("${mode}_score_$mission", score)
            putString("${mode}_grade_$mission", grade)
            putBoolean("${mode}_slow_$mission", usedSlow)
        }
        return true
    }

    fun summary(mission:Int):String {
        val pilot=best(mission,false)
        val auto=best(mission,true)
        val legacy=prefs.getInt("best_score_"+mission,0)
        val speed=if(prefs.getBoolean("pilot_slow_"+mission,false)) " · "+L.number(.5f,1)+"×" else ""
        return listOfNotNull(
            if(pilot>0) L.t("PILOT ","PİLOT ","PILOTO ")+pilot+speed else null,
            if(auto>0) "AUTO $auto" else null,
            if(legacy>0) L.t("ALL ","TÜMÜ ","GERAL ")+maxOf(legacy,pilot,auto) else null
        ).joinToString("    ·    ")
    }
}
