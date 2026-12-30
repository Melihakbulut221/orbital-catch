package com.orbitalcatch.boosterlander

import android.content.SharedPreferences

private fun medalsAndRanks() {
    for ((mission, target) in listOf(72f, 69f, 73f, 71f).withIndex()) {
        check(PilotCareer.medalFlags(mission, 1f, target - 0.01f) == 1)
        check(PilotCareer.medalFlags(mission, 0.99f, target - 0.01f) == 3)
        check(PilotCareer.medalFlags(mission, 1f, target) == 5)
        check(PilotCareer.medalFlags(mission, 0.99f, target) == 7)
    }
    for ((tier, threshold) in listOf(0, 25, 75, 150, 250).withIndex()) {
        check(PilotCareer.level(threshold) == tier)
        if (tier > 0) check(PilotCareer.level(threshold - 1) == tier - 1)
    }

    val prefs = SharedPreferences()
    val career = PilotCareer(prefs)
    check(career.xp == 0 && career.medalCount == 0 && career.livery == 0)
    career.equip(1)
    check(career.livery == 0)
    career.finish(0, 0, 0, 1f, 70f)
    check(career.medals(0) == 1 && career.xp == 15)
    career.finish(0, 0, 0, 1f, 70f)
    check(career.xp == 20)
    // Win the precision and fuel medals on different landings.
    career.finish(0, 0, 0, 0.1f, 70f)
    check(career.medals(0) == 3 && career.xp == 35 && career.tier == 1)
    career.equip(1)
    career.equip(-1)
    career.equip(2)
    check(PilotCareer(prefs).livery == 1)
    career.finish(0, 0, 0, 2f, 72f)
    check(career.medals(0) == 7 && career.xp == 50)
    for (mission in 1..3) {
        career.finish(0, mission, 0, 0f, 100f)
        check(career.xp == 50 + mission * 35)
        check(career.medalCount == 3 * (mission + 1))
        if (mission == 1) {
            career.equip(2)
            career.equip(3)
            check(career.livery == 2)
        }
    }
    career.equip(3)
    check(PilotCareer(prefs).livery == 3 && PilotCareer(prefs).medalCount == 12)
}

private fun firstCompletionBonuses() {
    val prefs = SharedPreferences()
    val career = PilotCareer(prefs)
    fun complete(mode: Int, day: Int, expectedGain: Int) {
        val before = career.xp
        // Reopen the career on each flight to verify the persisted award flags.
        PilotCareer(prefs).finish(mode, day % 4, day, 0f, 100f)
        check(career.xp == before + expectedGain) { "Incorrect XP for scenario $mode, day $day" }
        check(career.medalCount == 0)
    }
    for (lesson in 1..3) {
        check(!career.learned(lesson))
        complete(lesson, 20000, 10)
        check(career.learned(lesson))
        complete(lesson, 20001, 0)
    }
    complete(4, 20000, 25)
    check(career.dailyDone(20000) && !career.dailyDone(20001))
    complete(4, 20000, 5)
    complete(4, 20001, 25)
    check(career.dailyDone(20000) && career.dailyDone(20001))
    complete(4, 20000, 5)
    for (mode in 5..9) {
        complete(mode, 20000, 15)
        complete(mode, 20001, 5)
    }
}

private fun separateRecords() {
    val prefs = SharedPreferences()
    prefs.edit().putInt("best_score_2", 800).apply()
    val records = FlightRecords(prefs)
    val campaign = Flights.recordKey(0, 2, 20002)
    val daily = Flights.recordKey(4, 2, 20002)
    val nextDaily = Flights.recordKey(4, 2, 20006)
    val specials = (5..9).map { Flights.recordKey(it, 2, 20002) }
    val fixed = Flights.recordKey(4, 2, 20002, true)
    val old = Flights.oldRecordKey(0, 2, 20002)
    val allKeys = (0..3).map { Flights.recordKey(0, it, 0) } + daily + nextDaily + specials +
        fixed + old + Flights.recordKey(14, 2, 20002) + Flights.oldRecordKey(4,2,999999)
    check(allKeys.distinct().size == allKeys.size)
    check(old == 2 && records.summary(old) == "ALL 800")
    check(records.summary(campaign).isEmpty())
    check(records.best(campaign, false) == 0 && records.best(campaign, true) == 0)
    check(records.finish(campaign, false, 700, "B"))
    check(!records.finish(campaign, false, 700, "C"))
    check(!records.finish(campaign, false, 600, "C"))
    check(prefs.getString("pilot_grade_$campaign", "") == "B")
    check(records.finish(campaign, true, 950, "S"))
    check(records.finish(daily, true, 980, "S"))
    check(records.finish(daily, false, 850, "A"))
    check(records.best(nextDaily, true) == 0 && records.best(nextDaily, false) == 0)
    for ((index, key) in specials.withIndex()) {
        check(records.finish(key, false, 500 + index, "C"))
        check(records.best(Flights.recordKey(5 + index, 2, 20003), false) == 500 + index)
    }
    val reopened = FlightRecords(prefs)
    check(reopened.best(campaign, false) == 700 && reopened.best(campaign, true) == 950)
    check(reopened.best(daily, false) == 850 && reopened.best(daily, true) == 980)
    check(reopened.summary(old) == "ALL 800" && !reopened.summary(campaign).contains("ALL"))
    check(reopened.best(fixed,false)==0)
    check(reopened.finish(fixed,false,545,"C"))
    check(reopened.finish(daily,false,855,"A",true))
    check(reopened.slow(daily) && !reopened.slow(fixed))
    check(reopened.summary(daily).contains("0.5×") && reopened.best(fixed,false)==545)
    check(!reopened.finish(daily,false,855,"A",false) && !reopened.slow(daily))
    check(!reopened.finish(daily,false,855,"B",true) && !reopened.slow(daily))
    check(reopened.finish(daily,false,856,"A"))
    check(!reopened.slow(daily) && !reopened.summary(daily).contains("0.5×"))
    check(prefs.getInt("best_score_2", 0) == 800 && PilotCareer(prefs).xp == 0)
}

private fun seriesAndSettings() {
    val prefs=SharedPreferences()
    val series=FlightCircuit(prefs)
    check(series.step==0 && series.mission==0)
    check(series.landed(2,9f,0f,0f).isEmpty())
    check(series.landed(0,16.01f,0f,0f).isEmpty())
    check(series.landed(0,16f,0f,0f).isNotEmpty())
    check(FlightCircuit(prefs).mission==2)
    check(series.landed(2,9f,-5f,0f).isEmpty())
    check(series.landed(2,9f,-4.9f,0f).isNotEmpty())
    check(series.landed(3,9f,0f,-4.51f).isEmpty())
    check(series.landed(3,9f,0f,-4.5f).isNotEmpty())
    check(series.landed(3,9f,0f,4.5f).isEmpty())
    check(series.rounds==1 && series.step==3)
    series.again()
    check(series.rounds==1 && series.step==0)
    check(series.help(0,2,false)==10 && series.help(0,2,false)==2)
    check(series.help(0,7,true)==11 && series.help(0,7,true)==3)
    check(series.help(2,1,false)==12 && series.help(3,1,true)==13)
    check(!series.chiefGoal(false,0,780,false))
    check(!series.chiefGoal(true,0,780,true))
    check(!series.chiefGoal(true,1,780,false))
    check(!series.chiefGoal(true,0,749,false))
    check(series.chiefGoal(true,0,750,false))
    check(FlightCircuit(prefs).chiefDone && !series.chiefGoal(true,0,784,false))
    val settings=FlightSettings(3,150f,81f,-6f,3.1f,3.71f,93f,true)
    PilotCareer(prefs).freeFlight=settings
    check(PilotCareer(prefs).freeFlight==settings)
    PilotCareer(prefs).freeFlight=FlightSettings()
    check(PilotCareer(prefs).freeFlight==FlightSettings())
}

fun main() {
    companyChecks()
    seriesAndSettings()
    L.select(0)
    progressChecks()
    medalsAndRanks()
    firstCompletionBonuses()
    separateRecords()
    println("Career XP, first completions, daily bonuses, medals, liveries and records passed")
}
