package com.orbitalcatch.boosterlander

internal fun companyChecks() {
    val initial=CompanyState()
    check(initial.cash==400L && initial.cap==1200L && initial.chapter==0)
    val launched=initial.start()
    check(launched.cash==370L && launched.pending==1L && launched.start()==launched)
    check(CompanyState.decode(launched.encode())==launched)
    val win=launched.settle(1L,1,700)
    check(win.cash==515L && win.cap==1465L && win.chapter==1 && win.wins==1 && win.pending==0L)
    check(win.settle(1L,1,700)==win && win.settle(1L,2,0)==win)
    check(CompanyState.decode(win.encode())==win)
    val failure=launched.settle(1L,2,0)
    check(failure.cash==370L && failure.cap==960L && failure.losses==1 && failure.chapter==0)
    val insured=initial.start(true)
    check(CompanyState.decode(insured.encode())==insured)
    check(insured.cash==355L && insured.settle(1L,2,0).cap==1056L)
    check(insured.settle(1L,2,0).lastCash == -45L)
    val demonstration=launched.settle(1L,3,1000)
    check(demonstration.cap==initial.cap && demonstration.cash==370L && demonstration.chapter==0)
    val interrupted=launched.settle(1L,4,1000)
    check(interrupted.cap==1080L && interrupted.cash==370L && interrupted.chapter==0)
    val next=win.start()
    check(next.pending==2L && next.settle(1L,1,1000)==next)
    var s=initial
    repeat(CompanyCampaign.chapters.size) {
        val pending=s.start()
        s=pending.settle(pending.pending,1,800)
        check(s.cash>0L && s.cap>0L && CompanyState.decode(s.encode())==s)
    }
    check(s.completed && s.wins==8 && s.pending==0L)
    repeat(40) {
        if(s.cash<s.expense) s=s.recapitalize()
        val pending=s.start()
        s=pending.settle(pending.pending,2,0)
        check(s.cap>=100L && s.cash>=0L && s.chart.size<=12 && CompanyState.decode(s.encode())==s)
    }
    val empty=CompanyState(cash=0)
    check(empty.start()==empty && empty.recapitalize().cash==250L && empty.recapitalize().cap==900L)
    check(initial.recapitalize()==initial)
    check(CompanyState.decode("bad")==null)
    check(CompanyState.decode(initial.encode().replace("1200","-1"))==null)
    check(CompanyCampaign.chapters.all { it.name.size==3 && it.briefing.size==3 })
    println("Company story economy: cash vs cap, insurance, crash, demo, interrupted runs, replay-safe tokens, recapitalization, 8 chapters, save and restore passed")
}
