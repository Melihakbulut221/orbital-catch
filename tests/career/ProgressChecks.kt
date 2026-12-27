package com.orbitalcatch.boosterlander

import android.content.SharedPreferences

fun progressChecks() {
    // US, Turkish and Portuguese devices encode the same challenge.
    val d=20810
    val code=Flights.code(d,803)
    // Pinned codes guard compatibility independently of the current encoder.
    check(Flights.parse("OC-140-20810-803-16",d) == DailyRequest(d,legacy=true))
    check(code=="OC-150-20810-803-21")
    check(Flights.code(d,803,true)=="OC-150-20810-803-1X-82")
    for (language in 0..2) {
        L.select(language)
        check(Flights.code(d,803)==code)
        check(Flights.parse("  ${code.lowercase()}  ",d)==DailyRequest(d,803))
        check(Flights.parse(Flights.code(d),d)==DailyRequest(d))
        check(Flights.parse(Flights.code(d,1000),d)==DailyRequest(d,1000))
        check(Flights.parse(code,d-1)==null)
        check(Flights.parse(code.replace("803","813"),d)==null)
        check(Flights.parse(code.replace("-150-","-130-"),d)==null)
        check(Flights.parse("OC-140-$d",d)==null)
        check(Flights.parse("OC-140-99999999-0-00",d)==null)
        check(Flights.parse(Flights.code(d-45),d)==DailyRequest(d-45))
        check(Flights.inWeekRange(d-6,d) && !Flights.inWeekRange(d-7,d))
        check(!Flights.inWeekRange(d+1,d))
        check((1..15).all { Flights.titles[it].isNotBlank() })
        val locked=Flights.code(d,803,fixed=true)
        check(locked.startsWith("OC-150-") && locked.contains("-1X-"))
        check(Flights.parse(locked.lowercase(),d)==DailyRequest(d,803,true))
        check(Flights.parse(Flights.code(d,0,true),d)==DailyRequest(d,0,true))
        check(Flights.parse(locked.replace("-1X-","-"),d)==null)
        check(Flights.parse(locked.replace("-150-","-140-"),d)==null)
        check(Flights.parse(Flights.code(d,803,legacy=true),d)==DailyRequest(d,legacy=true))
        check(Flights.parse(Flights.code(d,legacy=true),d)==DailyRequest(d,legacy=true))
        check(Flights.parse(Flights.code(d,803,legacy=true),d-1)==null)
    }
    L.select(0)
    val prior=SharedPreferences()
    prior.edit().putBoolean("daily_19711",true).putBoolean("landed_8",true).putBoolean("landed_9",true).apply()
    check(PilotCareer(prior).badges.first())
    check(FlightLogEntry.decode("20100,0,7,900,0.02,78,0")==null)
    val prefs=SharedPreferences()
    // Migrate prior flags without inferring total flight count, wear or unknown records.
    prefs.edit().putInt("medals_0",3).putInt("medals_3",1).putBoolean("landed_7",true)
        .putBoolean("landed_8",true).putInt("paint",1).putInt("career_xp",50).apply()
    val c=PilotCareer(prefs)
    check(c.badges==listOf(false,false,true,false))
    check(c.flights(0)==0 && c.recovered(1)==0 && c.livery==1 && c.xp==50)
    c.finish(9,2,d,0.4f,53f,800)
    c.finish(0,1,d,-0.96f,71f,820)
    check(c.badges==listOf(true,true,true,false))
    check(c.log(3,0)?.score==800 && c.log(0,0)?.offset==0.96f)
    val x=c.xp
    c.failed(0,0,d,-6.15f,67f,5)
    check(c.log(0,1)?.cause==5 && c.log(0,1)?.success==false)
    check(c.flights(0)==2 && c.recovered(0)==1 && c.xp==x)
    c.equip(0)
    check(c.recovered(0)==1 && c.wear(0)>0f)
    c.finish(10,0,d,0f,60f,803)
    c.finish(10,0,d,0f,60f,803)
    check(c.learned(10) && c.xp==x+10 && c.flights(0)==2)
    check(c.log(0,2)==null && FlightLogEntry.decode("old encoding")==null)
    for (i in 1..16) c.finish(0,0,d,0f,90f,780)
    check(c.wear(0)==1f && c.wear(1)==0f)
    val w=PilotCareer(SharedPreferences())
    fun daily(day:Int,launch:Int=d) = w.finish(4,day%4,day,0.1f,70f,815,launch)
    daily(d-7) // practice too old
    daily(d+1) // future code
    check(w.weekly(d)==0 && w.xp==0)
    daily(d-2) // tower
    daily(d-1) // second tower
    check(w.weekly(d)==1 && w.xp==0 && w.recovered(0)==0)
    daily(d-3) // deck
    check(w.weekly(d)==5 && !w.dailyDone(d-3) && w.recovered(1)==0)
    daily(d) // pad, daily + weekly
    check(w.weekly(d)==7 && w.xp==55 && w.dailyDone(d) && w.weeksCompleted==1)
    daily(d)
    daily(d-1)
    check(w.xp==60 && w.weeksCompleted==1 && w.recovered(1)==2)
    check(w.weekly(d+4)==7 && w.weekly(d+5)==0) // Monday UTC
    for (day in d+1..d+4) daily(day,d+5)
    check(w.weekly(d+5)==7 && w.weeksCompleted==2 && w.xp==90)
    daily(d-3,d)
    check(w.weeksCompleted==2 && w.xp==90)
    check(w.badges.last())
    check(FlightLogEntry.decode("20100,0,2,900,0.02,78,0")?.rules==140)
    check(Flights.lessons==listOf(1,2,3,10,11,12,13))
    check(Flights.specials==listOf(4,5,6,7,8,9,14,15))
    val updatedPrefs=SharedPreferences()
    updatedPrefs.edit().putInt("career_xp",260).putInt("paint",3).putInt("medals_0",7)
        .putInt("medals_1",7).putInt("medals_2",7).putInt("medals_3",3)
        .putInt("week_${Flights.week(d)}",3).apply()
    val updated=PilotCareer(updatedPrefs)
    check(updated.tier==3 && updated.medalCount==11 && updated.weekly(d)==3)
    updated.equip(4)
    check(updated.livery==3)
    updated.finish(0,3,d,5f,71f,766)
    check(updated.tier==4 && updated.medalCount==12 && updated.weekly(d)==3)
    updated.equip(4)
    check(PilotCareer(updatedPrefs).livery==4)
    val before=updated.xp
    val logged=updated.flights(1)
    for (mode in listOf(11,12,13)) {
        repeat(2) { updated.finish(mode,2,d,0.2f,71f) }
        check(updated.learned(mode))
    }
    updated.finish(15,3,d,0.1f,70f,900)
    updated.failed(15,3,d,29f,45f,4)
    check(updated.xp==before+30 && !updated.landed(15) && updated.flights(1)==logged)
    updated.finish(14,2,d,0.1f,70f,945)
    updated.failed(14,2,d,3f,50f,4)
    check(updated.xp==before+45 && updated.log(1,logged)?.mode==14)
    check(updated.log(1,logged+1)?.success==false)
    updated.finish(4,2,d,0f,80f,960,fixed=true)
    check(updated.log(1,logged+2)?.rules==151)
    check(updated.dailyDone(d) && updated.xp==before+70)
    updated.finish(4,2,d,0f,80f,960)
    check(updated.xp==before+75 && updated.log(1,logged+3)?.rules==150)
    check(PilotCareer.model(15,0)==0 && PilotCareer.model(15,3)==1)
    println("Weekly UTC, archives, legacy and fixed-speed codes, mastery, lessons, practice and log migration passed")
}
