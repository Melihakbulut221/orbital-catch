package com.orbitalcatch.boosterlander

/** Fictional arcade economy. All values are in thousands of imaginary credits. */
internal data class CompanyContract(val flight: Int, val name: List<String>, val briefing: List<String>) {
    fun title(lang: Int) = name[lang]
    fun story(lang: Int) = briefing[lang]
}

internal object CompanyCampaign {
    val chapters = listOf(
        CompanyContract(0, listOf("First recovery", "İlk kurtarma", "Primeira recuperação"),
            listOf("A tiny startup has one ship and an impatient board. Recover the booster to win the first contract.",
                "Küçük bir girişimin tek aracı ve sabırsız bir yönetim kurulu var. İlk sözleşme için roketi güvenle kurtar.",
                "Uma pequena empresa tem um veículo e um conselho impaciente. Recupere o foguete para o primeiro contrato.")),
        CompanyContract(2, listOf("Commercial debut","Ticari başlangıç","Estreia comercial"),
            listOf("A satellite operator wants proof of a reliable ground landing.","Bir uydu operatörü güvenilir bir kara inişi görmek istiyor.","Uma operadora de satélites exige um pouso em terra confiável.")),
        CompanyContract(1, listOf("Investor roadshow","Yatırımcı turu","Roadshow"),
            listOf("The board wants a public demonstration in the crosswind challenge.","Yönetim kurulu yan rüzgâr görevinde halka açık gösteri istiyor.","O conselho exige uma demonstração com vento cruzado.")),
        CompanyContract(3,listOf("Ocean partnership","Okyanus ortaklığı","Parceria oceânica"),
            listOf("The next fictional client requires recovery on the ocean platform.","Yeni hayalî müşteri okyanus platformunda kurtarma istiyor.","O novo cliente fictício exige recuperação na plataforma oceânica.")),
        CompanyContract(-5,listOf("Night shift","Gece vardiyası","Turno noturno"),
            listOf("A night-time recovery keeps a tight delivery promise.","Gece kurtarması teslimat sözünü tutmanızı sağlayacak.","Uma recuperação noturna mantém a promessa de entrega.")),
        CompanyContract(-7,listOf("Weather crisis","Hava krizi","Crise climática"),
            listOf("Your rivals are watching. Finish the storm challenge and restore confidence.","Rakipleriniz izliyor. Fırtına görevini tamamla, güveni yeniden kazan.","Seus rivais observam. Complete o desafio da tempestade e recupere a confiança.")),
        CompanyContract(-8,listOf("Lunar expansion","Ay'a açılım","Expansão lunar"),
            listOf("A fictional lunar colony offers your company its biggest opportunity.","Hayalî bir Ay kolonisi şirketine en büyük fırsatı sunuyor.","Uma colônia lunar fictícia oferece sua maior oportunidade.")),
        CompanyContract(-9,listOf("The final frontier","Son sınır","A última fronteira"),
            listOf("The board votes on the final Mars contract. One successful recovery seals the campaign.","Yönetim kurulu son Mars sözleşmesini oyluyor. Güvenli kurtarma hikâyeyi tamamlar.","O conselho vota o último contrato marciano. Uma recuperação segura encerra a campanha."))
    )
    fun cost(chapter: Int) = 30L + (chapter % chapters.size) * 8L
    fun reward(chapter: Int) = 120L + (chapter % chapters.size) * 25L
}

internal const val COMPANY_MAX_ATTEMPTS = 1_000_000_000L
private const val COMPANY_MAX_BALANCE = 1_000_000_000L

internal data class CompanyState(
    val cash: Long = 400, val cap: Long = 1200, val chapter: Int = 0,
    val wins: Int = 0, val losses: Int = 0, val nextId: Long = 1,
    val pending: Long = 0, val last: Int = 0, val lastCash: Long = 0,
    val lastCap: Long = 0, val chart: List<Long> = listOf(1200), val insured: Boolean = false, val reputation: Int = 50, val fleet: Int = 0
) {
    val contractIndex get() = if(completed) (wins - chapter).coerceAtLeast(0) % CompanyCampaign.chapters.size else chapter
    val contract get() = CompanyCampaign.chapters[contractIndex]
    val expense get() = (CompanyCampaign.cost(contractIndex) - fleet * 5).coerceAtLeast(20L)
    val canLaunch get() = pending == 0L && nextId <= COMPANY_MAX_ATTEMPTS
    val investment get() = 120L + 40L * fleet
    fun investFleet(): CompanyState {
        if (fleet >= 3 || pending != 0L || cash < investment + expense) return this
        return copy(cash = cash - investment, fleet = fleet + 1, last = 6, lastCash = -investment, lastCap = 0)
    }
    val committedExpense get() = expense + if(insured) 15L else 0L
    val payout get() = CompanyCampaign.reward(contractIndex)
    val completed get() = chapter == CompanyCampaign.chapters.size
    private fun track(newCap: Long) = (chart + newCap).takeLast(12)
    fun recapitalize(): CompanyState {
        if (cash >= expense || pending != 0L) return this
        val value = (cap * 3 / 4).coerceAtLeast(100)
        return copy(cash = cash + 250, cap = value, last = 5, lastCash = 250,
            lastCap = value - cap, chart = track(value))
    }
    fun start(cover: Boolean = false): CompanyState {
        val total = expense + if(cover) 15L else 0L
        if (!canLaunch || cash < total) return this
        return copy(cash = cash - total, pending = nextId, nextId = nextId + 1, insured = cover)
    }
    fun settle(id: Long, outcome: Int, score: Int): CompanyState {
        if (id == 0L || id != pending || outcome !in 1..4) return this
        val gain = if (outcome == 1) payout + (if (score >= 700) 25 else 0) else 0L
        val value = when (outcome) {
            1 -> (cap + cap / 10 + gain).coerceAtMost(COMPANY_MAX_BALANCE)
            2 -> (cap * (if(insured) 88 else 80) / 100).coerceAtLeast(100)
            3 -> cap // assisted demonstration earns nothing
            else -> (cap * 9 / 10).coerceAtLeast(100) // interrupted contract
        }
        return copy(cash = (cash + gain).coerceAtMost(1000000000L), cap = value,
            chapter = if (outcome == 1) (chapter + 1).coerceAtMost(CompanyCampaign.chapters.size) else chapter,
            wins = if (outcome == 1) wins + 1 else wins,
            losses = if (outcome == 2) losses + 1 else losses,
            pending = 0, last = outcome, lastCash = (cash + gain).coerceAtMost(1000000000L) - cash - committedExpense, lastCap = value - cap, insured = false,
            reputation = (reputation + when(outcome) { 1 -> 8; 2 -> -12; 4 -> -3; else -> 0 }).coerceIn(0,100),
            chart = track(value))
    }
    fun encode() = listOf(cash,cap,chapter,wins,losses,nextId,pending,last,lastCash,lastCap,if(insured) 1L else 0L,reputation,fleet).joinToString(",") + ";" + chart.joinToString(",")
    companion object {
        fun decode(value: String?): CompanyState? {
            if (value == null || value.length > 512) return null
            val parts = value.split(';')
            if (parts.size != 2) return null
            val v = parts[0].split(',').map { it.toLongOrNull() ?: return null }
            val c = parts[1].split(',').map { it.toLongOrNull() ?: return null }
            if (v.size != 13 || v[0] !in 0L..1000000000L || v[1] !in 100L..1000000000L ||
                v[2] !in 0L..CompanyCampaign.chapters.size.toLong() || v[3] !in 0L..COMPANY_MAX_ATTEMPTS ||
                v[4] !in 0L..COMPANY_MAX_ATTEMPTS || v[5] !in 1L..(COMPANY_MAX_ATTEMPTS+1) || v[6] < 0L || v[6] >= v[5] ||
                v[7] !in 0L..6L || v[10] !in 0L..1L || v[11] !in 0L..100L || v[12] !in 0L..3L || (v[6] == 0L && v[10] == 1L) || v[8] !in -1000000000L..1000000000L || v[9] !in -1000000000L..1000000000L ||
                c.size !in 1..12 || c.any { it !in 100L..1000000000L } || c.last() != v[1]) return null
            val completedCount=v[5]-1-(if(v[6]!=0L) 1 else 0)
            if (v[2] != minOf(v[3],CompanyCampaign.chapters.size.toLong()) ||
                v[3]+v[4]>completedCount || (v[6]!=0L && v[6]!=v[5]-1)) return null
            if(v[7] in 1L..5L && (c.size<2 || v[9]!=c.last()-c[c.lastIndex-1])) return null
            if(v[7] in listOf(0L,3L,6L) && v[9]!=0L) return null
            if(v[7]==1L && v[3]==0L || v[7]==2L && v[4]==0L || v[7]==0L && (v[3]!=0L || v[4]!=0L || c.size!=1)) return null
            if(v[7]==1L && v[9]<0L || v[7] in 2L..4L && v[9]>0L || v[7]==5L && v[9]>0L) return null
            if(v[7] in 2L..4L && v[8]>=0L || v[7]==5L && v[8]!=250L || v[7]==6L && v[8]>=0L) return null
            return CompanyState(v[0],v[1],v[2].toInt(),v[3].toInt(),v[4].toInt(),v[5],v[6],v[7].toInt(),v[8],v[9],c,v[10]==1L,v[11].toInt(),v[12].toInt())
        }
    }
}

/** Pending resolutions are immutable once observed; retry never substitutes a later outcome.
 * The adapter returns true only after durable acknowledgement.
 */
internal interface CompanyStore {
    fun read(): String?
    fun write(snapshot: String): Boolean
    fun readJournal(): String?
    fun writeJournal(result: String?): Boolean
}

internal class CompanyLedger(private val store: CompanyStore) {
    private val loaded=runCatching { store.read() }
    private val decoded=CompanyState.decode(loaded.getOrNull())
    var needsReset=loaded.isFailure || (loaded.getOrNull()!=null && decoded==null)
        private set
    var state = decoded ?: CompanyState()
        private set
    private data class Resolution(val id: Long, val outcome: Int, val score: Int) {
        fun encode() = "$id,$outcome,$score"
    }
    private fun recoverResolution(): Resolution? {
        val raw=runCatching { store.readJournal() }.getOrNull() ?: return null
        if(raw.length>64) return null
        val p=raw.split(',')
        if(p.size!=3) return null
        val id=p[0].toLongOrNull() ?: return null
        val outcome=p[1].toIntOrNull() ?: return null
        val score=p[2].toIntOrNull() ?: return null
        return if(id==state.pending && id!=0L && outcome in 1..4) Resolution(id,outcome,score) else null
    }
    private var resolution: Resolution? = null
    val unresolved get() = resolution!=null
    init {
        // Recovery after process death: the flight itself is not serializable.
        // A durable pending token without a result is an interrupted contract.
        if(state.pending!=0L) {
            resolution=recoverResolution() ?: Resolution(state.pending,4,0)
            flush()
        }
    }
    private fun save(next: CompanyState): Boolean {
        if(next==state) return false
        if(!runCatching { store.write(next.encode()) }.getOrDefault(false)) return false
        state=next
        return true
    }
    fun flush(): Boolean {
        val r=resolution ?: return true
        // A tiny write-ahead journal makes a failed snapshot recoverable after restart.
        // If both writes fail, retain the result in RAM and block company launches.
        try { store.writeJournal(r.encode()) } catch (_: Exception) { /* snapshot may still succeed */ }
        if(!save(state.settle(r.id,r.outcome,r.score))) return false
        resolution=null
        try { store.writeJournal(null) } catch (_: Exception) { /* stale token is ignored on recovery */ }
        return true
    }
    private fun clearStaleJournal(): Boolean {
        val read=runCatching { store.readJournal() }
        if(read.isSuccess && read.getOrNull()==null) return true
        return runCatching { store.writeJournal(null) }.getOrDefault(false)
    }
    fun resetCorruptSave(): Boolean {
        if(!needsReset || !clearStaleJournal()) return false
        if(!runCatching { store.write(CompanyState().encode()) }.getOrDefault(false)) return false
        needsReset=false
        return true
    }
    fun begin(cover: Boolean=false): Long {
        if(needsReset || !flush() || state.pending!=0L || !clearStaleJournal() || !save(state.start(cover))) return 0L
        return state.pending
    }
    fun settle(id: Long,outcome: Int,score: Int): Boolean {
        if(id==0L || id!=state.pending || outcome !in 1..4) return false
        val previous=resolution
        if(previous==null) resolution=Resolution(id,outcome,score)
        // A duplicate or contradictory callback cannot replace the first result.
        return flush()
    }
    fun retry(): Boolean = flush()
    fun recapitalize(): Boolean = !needsReset && flush() && save(state.recapitalize())
    fun investFleet(): Boolean = !needsReset && flush() && save(state.investFleet())
}
