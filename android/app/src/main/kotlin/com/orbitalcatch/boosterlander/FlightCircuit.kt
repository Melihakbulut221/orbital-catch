package com.orbitalcatch.boosterlander

import android.content.SharedPreferences
import androidx.core.content.edit
import com.orbitalcatch.boosterlander.L.t

/**
 * Three sequential manual objectives. Only successful campaign flights enter landed().
 * Attempts at training, free flights, archives and AUTO never advance the series.
 */
internal class FlightCircuit(private val prefs: SharedPreferences) {
    val step get()=prefs.getInt("circuit150",0).coerceIn(0,3)
    val rounds get()=prefs.getInt("circuits150",0)
    val mission get()=listOf(0,2,3)[step%3]
    val name get()=t("Flight series","Uçuş serisi","Série de voos")
    val goals get()=listOf(
        t("Catch the booster within 16 s","Roketi 16 saniye içinde yakala","Capture o foguete em até 16 s"),
        t("Land under 5 m from center","Merkeze 5 m’den yakın in","Pouse a menos de 5 m do centro"),
        t("Match the deck at 4.5 m/s or less","Güverteye göre en çok 4,5 m/s hızla in","Pouse a até 4,5 m/s em relação ao convés")
    )
    val chiefDone get()=prefs.getBoolean("chief150",false)
    fun chiefGoal(unlocked:Boolean,id:Int,score:Int,slow:Boolean):Boolean {
        if (!unlocked || id!=0 || score<750 || slow || chiefDone) return false
        prefs.edit { putBoolean("chief150", true) }
        return true
    }

    fun again() {
        if(step==3) prefs.edit { putInt("circuit150", 0) }
    }
    fun landed(id:Int,time:Float,offset:Float,impact:Float):String {
        val s=step
        val success=when {
            s==3 || mission!=id -> false
            s==0 -> time in 0.001f..16f
            s==1 -> kotlin.math.abs(offset)<5f
            else -> kotlin.math.abs(impact)<=4.5f
        }
        prefs.edit {
            putInt("missCount$id", 0)
            if (success) {
                putInt("circuit150", s + 1)
                if (s == 2) putInt("circuits150", rounds + 1)
            }
        }
        return if(success) name+"   "+(s+1)+"/3" else ""
    }

    /** A repeat error takes precedence over the default recovery lesson. */
    fun help(id:Int,cause:Int,brakingLearned:Boolean):Int {
        val count=if(prefs.getInt("missCause$id",-1)==cause) prefs.getInt("missCount$id",0)+1 else 1
        prefs.edit {
            putInt("missCause$id", cause)
            putInt("missCount$id", count)
        }
        return when {
            id==2 -> 12
            id==3 -> 13
            count>1 && cause in 2..4 -> 2
            count>1 && cause==7 -> 3
            !brakingLearned -> 10
            else -> 11
        }
    }
}
