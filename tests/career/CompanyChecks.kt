package com.orbitalcatch.boosterlander

internal fun companyChecks() {
    val initial=CompanyState()
    check(initial.cash==400L && initial.cap==1200L && initial.chapter==0)
    val upgrade=initial.investFleet()
    check(upgrade.cash==280L && upgrade.fleet==1 && upgrade.expense==25L)
    check(upgrade.start().cash==255L)
    check(CompanyState.decode(upgrade.encode())==upgrade)
    check(CompanyState(cash=100).investFleet()==CompanyState(cash=100))
    val launched=initial.start()
    check(launched.cash==370L && launched.pending==1L && launched.start()==launched)
    check(CompanyState.decode(launched.encode())==launched)
    val win=launched.settle(1L,1,700)
    check(win.cash==515L && win.cap==1465L && win.chapter==1 && win.wins==1 && win.pending==0L)
    check(win.settle(1L,1,700)==win && win.settle(1L,2,0)==win)
    check(CompanyState.decode(win.encode())==win && win.reputation==58)
    val failure=launched.settle(1L,2,0)
    check(failure.cash==370L && failure.cap==960L && failure.losses==1 && failure.chapter==0 && failure.reputation==38)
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
    companyStressChecks()
    println("Company story economy: cash vs cap, insurance, crash, demo, interrupted runs, replay-safe tokens, recapitalization, 8 chapters, save and restore passed")
}


private class TestCompanyStore(var snapshot: String?=null,var journal: String?=null): CompanyStore {
    var failSnapshot=false
    var failJournal=false
    var throwSnapshot=false
    var failAfterWrite=false
    var writes=0
    override fun read() = snapshot
    override fun readJournal() = journal
    override fun write(snapshot: String): Boolean {
        writes++
        if(throwSnapshot) error("simulated write failure")
        if(failAfterWrite) { this.snapshot=snapshot; return false }
        if(failSnapshot) return false
        this.snapshot=snapshot
        return true
    }
    override fun writeJournal(result: String?): Boolean {
        if(failJournal) return false
        journal=result
        return true
    }
}

private fun companyPersistenceChecks() {
    val store=TestCompanyStore()
    val ledger=CompanyLedger(store)
    val initial=ledger.state
    store.failSnapshot=true
    check(ledger.begin()==0L && ledger.state==initial && store.snapshot==null)
    store.failSnapshot=false
    val id=ledger.begin()
    val launched=ledger.state
    check(id==1L && id==launched.pending)
    store.failSnapshot=true
    check(!ledger.settle(id,1,750) && ledger.unresolved && ledger.state==launched)
    check(!ledger.settle(id,4,0) && ledger.unresolved && ledger.state==launched)
    check(ledger.begin()==0L && !ledger.investFleet() && !ledger.recapitalize())
    check(store.journal=="1,1,750")
    store.failSnapshot=false
    check(ledger.retry() && !ledger.unresolved)
    val won=ledger.state
    check(won.cash==515L && won.cap==1465L && won.wins==1 && won.last==1 && store.journal==null)
    check(!ledger.settle(id,1,750) && ledger.state==won)
    val id2=ledger.begin()
    store.failSnapshot=true
    check(!ledger.settle(id2,2,0) && store.journal=="2,2,0")
    // A new process must recover the known crash, not invent an interruption.
    store.failSnapshot=false
    val recovered=CompanyLedger(store)
    check(recovered.state.last==2 && recovered.state.losses==1 && recovered.state.pending==0L)
    val afterCrash=recovered.state
    check(CompanyLedger(store).state==afterCrash)
    // Journal for an already settled token never applies again.
    store.journal="2,1,1000"
    check(CompanyLedger(store).state==afterCrash)
    val active=CompanyLedger(store)
    val id3=active.begin()
    check(id3==3L && active.state.pending==id3)
    val departed=CompanyLedger(store)
    check(departed.state.last==4 && departed.state.wins==1 && departed.state.losses==1)
    check(CompanyLedger(store).state==departed.state)
    // Snapshot exceptions and an ambiguous false after a write may be retried idempotently.
    val another=CompanyLedger(store)
    val id4=another.begin(true)
    store.throwSnapshot=true
    check(!another.settle(id4,2,0))
    store.throwSnapshot=false
    store.failAfterWrite=true
    check(!another.retry() && another.unresolved)
    store.failAfterWrite=false
    val confirmed=CompanyLedger(store)
    check(confirmed.state.pending==0L && confirmed.state.losses==2)
    check(!confirmed.settle(id4,2,0))
    // If journal fails but snapshot succeeds, no duplicate/reclassification is possible.
    val id5=confirmed.begin()
    store.failJournal=true
    check(confirmed.settle(id5,1,800))
    check(CompanyLedger(store).state==confirmed.state)
    store.failJournal=false
    val store2=TestCompanyStore()
    val fresh=CompanyLedger(store2)
    val old=fresh.state
    repeat(10) { check(!fresh.settle(1L,1,700) && fresh.state==old) }
    val reserved=fresh.begin()
    // Ordinary pause does not invoke settle: no state or journal activity.
    val beforePause=fresh.state
    val writes=store2.writes
    repeat(20) { check(fresh.flush() && fresh.state==beforePause && store2.writes==writes) }
    // Process death with no result is different from pause and incurs interruption.
    val cold=CompanyLedger(store2)
    check(cold.state.pending==0L && cold.state.last==4 && cold.state.nextId==reserved+1)
    // Both persistence channels failing: outcome still locked in RAM until retry.
    val id6=cold.begin()
    store2.failSnapshot=true
    store2.failJournal=true
    check(!cold.settle(id6,1,800) && !cold.settle(id6,2,0))
    store2.failSnapshot=false
    store2.failJournal=false
    check(cold.flush() && cold.state.last==1)
    val corruptStore=TestCompanyStore("broken","1,1,1000")
    val corrupt=CompanyLedger(corruptStore)
    check(corrupt.needsReset && corrupt.begin()==0L && corruptStore.snapshot=="broken")
    corruptStore.failJournal=true
    check(!corrupt.resetCorruptSave() && corrupt.needsReset)
    corruptStore.failJournal=false
    check(corrupt.resetCorruptSave() && corruptStore.journal==null && !corrupt.needsReset)
    val newId=corrupt.begin()
    check(newId==1L)
    check(CompanyLedger(corruptStore).state.last==4) // stale prior success cannot settle the reused ID
    val stale=TestCompanyStore(null,"1,1,1000")
    stale.failJournal=true
    check(CompanyLedger(stale).begin()==0L)
    stale.failJournal=false
    val clean=CompanyLedger(stale)
    check(clean.begin()==1L && stale.journal==null)
    check(CompanyLedger(stale).state.last==4)
    println("Company persistence: 6 distinct contracts, 10 stale callbacks, 20 pause flushes; begin/write failures, contradictory callback, journal recovery, stale journal, process loss, ambiguous writes and both-channel failure passed")
}

private fun invariant(s: CompanyState) {
    check(s.cash in 0L..1000000000L && s.cap in 100L..1000000000L)
    check(s.reputation in 0..100 && s.fleet in 0..3 && s.chapter==minOf(s.wins,8))
    check(s.pending==0L || s.pending==s.nextId-1)
    check(s.wins.toLong()+s.losses <= s.nextId-1-(if(s.pending!=0L) 1 else 0))
    check(s.chart.size in 1..12 && s.chart.last()==s.cap)
    check(CompanyState.decode(s.encode())==s)
}
private fun companyStressChecks() {
    companyPersistenceChecks()
    val random=kotlin.random.Random(260123)
    var transitions=0
    var outcomes=0
    var duplicateChecks=0
    repeat(100) {
        var s=CompanyState()
        repeat(1000) {
            val before=s
            if(s.pending!=0L) {
                val outcome=random.nextInt(1,5)
                val score=random.nextInt(0,1001)
                val expectedGain=if(outcome==1) before.payout+(if(score>=700) 25 else 0) else 0L
                val expectedCash=(before.cash+expectedGain).coerceAtMost(1000000000L)
                val expectedCap=when(outcome) {
                    1 -> (before.cap+before.cap/10+expectedGain).coerceAtMost(1000000000L)
                    2 -> (before.cap*(if(before.insured) 88 else 80)/100).coerceAtLeast(100L)
                    3 -> before.cap
                    else -> (before.cap*9/10).coerceAtLeast(100L)
                }
                s=s.settle(s.pending,outcome,score)
                check(s.cash==expectedCash && s.cap==expectedCap)
                check(s.lastCash==expectedCash-before.cash-before.committedExpense && s.lastCap==expectedCap-before.cap)
                check(s.wins==before.wins+(if(outcome==1) 1 else 0))
                check(s.losses==before.losses+(if(outcome==2) 1 else 0))
                check(s.reputation==(before.reputation+when(outcome){1->8;2->-12;4->-3;else->0}).coerceIn(0,100))
                check(s.settle(before.pending,1,1000)==s && s.settle(before.pending,2,0)==s)
                duplicateChecks+=2; outcomes++
            } else when(random.nextInt(5)) {
                0 -> s=s.investFleet()
                1 -> s=s.recapitalize()
                else -> {
                    val cover=random.nextBoolean()
                    s=s.start(cover)
                    if(s!=before) check(s.cash==before.cash-before.expense-(if(cover) 15 else 0))
                }
            }
            invariant(s)
            transitions++
        }
    }
    var long=CompanyState()
    repeat(10000) {
        val launched=long.start()
        check(launched.pending!=0L)
        long=launched.settle(launched.pending,1,1000)
        invariant(long)
    }
    check(long.completed && long.wins==10000 && long.cap==1000000000L && long.reputation==100)
    repeat(10000) {
        if(long.cash<long.expense) long=long.recapitalize()
        val launched=long.start(long.cash>=long.expense+15L)
        check(launched.pending!=0L)
        long=launched.settle(launched.pending,2,0)
        invariant(long)
    }
    check(long.cap==100L && long.reputation==0)
    val saturation=CompanyState(cash=1000000000L,cap=1000000000L,chart=listOf(1000000000L))
    val attempt=saturation.start()
    val saturated=attempt.settle(attempt.pending,1,1000)
    check(saturated.lastCash==0L && saturated.lastCap==0L && saturated.cash==1000000000L)
    invariant(saturated)
    val high=long.copy(wins=999999999,losses=0,nextId=COMPANY_MAX_ATTEMPTS,chapter=8)
    // Keep last accounting consistent if testing a synthetic last-success snapshot.
    val highValid=high.copy(last=1,lastCap=0,lastCash=0,chart=listOf(high.cap,high.cap))
    invariant(highValid)
    val last=highValid.start()
    check(last.pending==COMPANY_MAX_ATTEMPTS)
    val exhausted=last.settle(last.pending,1,1000)
    invariant(exhausted)
    check(exhausted.wins==1000000000 && !exhausted.canLaunch && exhausted.start()==exhausted)
    val valid=CompanyState().start().settle(1L,1,700)
    val parts=valid.encode().split(';')
    val fields=parts[0].split(',').toMutableList()
    val malformed=listOf(0 to "-1",1 to "99",2 to "0",3 to "0",4 to "2",5 to "9223372036854775807",
        5 to "0",6 to "2",7 to "7",9 to "999",10 to "1",11 to "101",12 to "4")
    for((idx,bad) in malformed) {
        val copy=fields.toMutableList(); copy[idx]=bad
        check(CompanyState.decode(copy.joinToString(",")+";"+parts[1])==null)
    }
    check(CompanyState.decode("x".repeat(1000000))==null)
    repeat(20000) {
        val chars="0123456789,;-+ abcXYZ\u2603"
        val value=(0 until random.nextInt(0,700)).map { chars[random.nextInt(chars.length)] }.joinToString("")
        val decoded=CompanyState.decode(value)
        if(decoded!=null) invariant(decoded)
    }
    repeat(10000) {
        val text=valid.encode()
        val pos=random.nextInt(text.length)
        val mutated=text.substring(0,pos)+listOf("x","0","9","-",";",",").random(random)+text.substring(pos+1)
        val decoded=CompanyState.decode(mutated)
        if(decoded!=null) invariant(decoded)
    }
    val expected=listOf(0,2,1,3,-5,-7,-8,-9)
    check(CompanyCampaign.chapters.map{it.flight}==expected)
    for(lang in 0..2) for(chapter in CompanyCampaign.chapters) {
        check(chapter.title(lang).isNotBlank() && chapter.story(lang).isNotBlank())
    }
    println("Company QA counts: $transitions random operations, $outcomes settled results, $duplicateChecks duplicate callbacks, 20000 long-loop attempts, 30000 fuzzed saves, ${malformed.size} malformed-field cases, 24 localized story combinations, integer boundaries and 8 chapter mappings passed")
}
