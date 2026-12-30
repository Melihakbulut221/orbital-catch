package com.orbitalcatch.boosterlander

import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import com.orbitalcatch.boosterlander.L.t
import java.text.NumberFormat

/** A single committed snapshot is both the financial ledger and its outstanding contract token. */
internal class CompanyCareer(private val prefs: SharedPreferences) {
    private val key = "company_career_v1"
    private val journal = "company_result_journal_v1"
    private val ledger = CompanyLedger(object: CompanyStore {
        override fun read() = prefs.getString(key,null)
        override fun write(snapshot: String) = prefs.edit().putString(key,snapshot).commit()
        override fun readJournal() = prefs.getString(journal,null)
        override fun writeJournal(result: String?): Boolean {
            val edit=prefs.edit()
            if(result==null) edit.remove(journal) else edit.putString(journal,result)
            return edit.commit()
        }
    })
    val state get() = ledger.state
    fun begin(cover: Boolean = false) = ledger.begin(cover)
    fun settle(id: Long, outcome: Int, score: Int) = ledger.settle(id,outcome,score)
    fun flush() = ledger.flush()
    private fun n(value: Long) = NumberFormat.getIntegerInstance(L.locale).format(value)
    private fun market(s: CompanyState): String {
        val share = NumberFormat.getNumberInstance(L.locale).apply {
            minimumFractionDigits=2
            maximumFractionDigits=2
        }.format(s.cap / 100.0)
        return t("Cash balance","Nakit bakiye","Caixa") + ": " + n(s.cash) + " k cr\n" +
            t("Market cap","Piyasa değeri","Valor de mercado") + ": " + n(s.cap) + " k cr\n" +
            t("Simulated share price","Sanal hisse fiyatı","Preço simulado") + ": " + share + " cr\n"
    }
    private fun signed(value: Long) = (if (value > 0) "+" else "") + n(value)
    fun outcomeText(): String {
        val s=state
        val title=when(s.last) {
            1 -> t("Contract fulfilled","Sözleşme tamamlandı","Contrato cumprido")
            2 -> t("Recovery failed","Kurtarma başarısız","Recuperação falhou")
            3 -> t("Demo: no reward","Demo: ödül yok","Demo: sem prêmio")
            4 -> t("Contract interrupted","Sözleşme kesildi","Contrato interrompido")
            5 -> t("Rescue investment","Kurtarma yatırımı","Investimento de resgate")
            6 -> t("Fleet service investment","Filo bakım yatırımı","Investimento na frota")
            else -> return ""
        }
        return "$title — " + t("cash","nakit","caixa") + " " + signed(s.lastCash) + "k • " +
            t("market cap","piyasa değeri","valor de mercado") + " " + signed(s.lastCap) + "k"
    }
    fun show(context: Context, launch: (Int,Long)->Unit) {
        if(ledger.needsReset) {
            AlertDialog.Builder(context)
                .setTitle(t("Company save unreadable","Şirket kaydı okunamıyor","Registro da empresa ilegível"))
                .setMessage(t("Your pilot career and arcade records are unaffected. Start a new company only if you want to replace its unreadable ledger.",
                    "Pilot kariyerin ve arcade rekorların etkilenmez. Okunamayan şirket kaydını yalnız istersen yeni bir şirketle değiştir.",
                    "Sua carreira de piloto e recordes arcade não foram afetados. Inicie uma nova empresa só se quiser substituir o registro ilegível."))
                .setPositiveButton(t("Start fresh","Sıfırdan başla","Começar de novo")) { _,_->
                    if(ledger.resetCorruptSave()) show(context,launch)
                    else Toast.makeText(context,t("Save failed","Kayıt başarısız","Falha ao salvar"),Toast.LENGTH_LONG).show()
                }
                .setNegativeButton(t("Back","Geri","Voltar"),null).show()
            return
        }
        // Never substitute an interruption for an already observed terminal result.
        flush()
        val s=state
        if(s.pending!=0L) {
            AlertDialog.Builder(context)
                .setTitle(t("Result pending","Sonuç bekliyor","Resultado pendente"))
                .setMessage(t("The previous contract must be saved before another company flight.",
                    "Yeni şirket görevinden önce önceki sözleşme kaydedilmeli.",
                    "O contrato anterior precisa ser salvo antes de outro voo."))
                .setPositiveButton(t("Retry save","Kaydı dene","Tentar salvar")) { _,_-> show(context,launch) }
                .setNegativeButton(t("Back","Geri","Voltar"),null).show()
            return
        }
        if(!s.canLaunch) {
            AlertDialog.Builder(context).setTitle(t("Company archive","Şirket arşivi","Arquivo da empresa"))
                .setMessage(market(s)+t("The maximum number of contracts has been reached.","Azami sözleşme sayısına ulaşıldı.","O número máximo de contratos foi atingido."))
                .setPositiveButton(t("Back","Geri","Voltar"),null).show()
            return
        }
        val lang=L.lang
        val bars="▁▂▃▄▅▆▇█"
        val low=s.chart.minOrNull() ?: s.cap
        val high=s.chart.maxOrNull() ?: s.cap
        val spark=s.chart.map { bars[if(high==low) 3 else (((it-low)*7/(high-low)).toInt().coerceIn(0,7))] }.joinToString("")
        val contract=s.contract
        val body=market(s) + t("Reputation","İtibar","Reputação") + ": ${s.reputation}/100\n" + " " + spark + "\n" +
            t("Last outcomes","Son işlemler","Últimos resultados") + " • " + outcomeText() + "\n\n" +
            (if (s.completed) t("EPILOGUE • Commercial operations","EPİLOG • Ticari operasyonlar","EPÍLOGO • Operações comerciais")
            else t("CHAPTER","BÖLÜM","CAPÍTULO") + " ${s.chapter+1}/${CompanyCampaign.chapters.size}") +
            " — " + contract.title(lang) + "\n" + contract.story(lang) + "\n\n" +
            t("Objective: complete a manual successful landing. Bonus for 700+ score.",
              "Hedef: manuel olarak güvenli iniş yap. 700+ puan için ek prim.",
              "Objetivo: faça um pouso manual bem-sucedido. Bônus acima de 700.") + "\n" +
            t("Launch cost","Görev maliyeti","Custo") + ": " + n(s.expense) + "k • " +
            t("Success revenue","Başarı geliri","Receita") + ": " + n(s.payout) + "k\n" +
            t("Optional insurance: +15k, crash cap loss reduced from 20% to 12%. Hitting the cap floor may reduce loss further.","İsteğe bağlı sigorta: +15k, kaza değer kaybı %20 yerine %12. Alt sınıra ulaşınca kayıp azalabilir.","Seguro opcional: +15k, queda de 20% para 12% em falhas. O limite mínimo pode reduzir a perda.") + "\n" +
            t("Wins / crashes","Başarı / kaza","Êxitos / falhas") + ": ${s.wins} / ${s.losses}\n\n" +
            t("Leaving a live contract early costs its launch fee and may lower value. Backgrounding just pauses play.\nImaginary credits, not real money. 100,000 imaginary shares.",
              "Aktif görevi erken bırakınca görev bedeli harcanır ve değer düşebilir. Arka plana almak yalnız duraklatır.\nHayalî kredi, gerçek para değildir. 100.000 sanal hisse.",
              "Sair de um contrato em curso consome a taxa e pode reduzir o valor. Minimizar apenas pausa o jogo.\nCréditos fictícios, sem dinheiro real. 100.000 ações imaginárias.")
        val builder=AlertDialog.Builder(context).setTitle(t("Orbital Catch • Company","Orbital Catch • Şirket","Orbital Catch • Empresa"))
            .setNegativeButton(t("Back","Geri","Voltar"),null)
        if(s.cash<s.expense) {
            builder.setPositiveButton(t("Rescue investment","Kurtarma yatırımı","Investimento de resgate")) { _,_->
                if (ledger.recapitalize()) show(context,launch)
                else Toast.makeText(context,t("Save failed","Kayıt başarısız","Falha ao salvar"),Toast.LENGTH_LONG).show()
            }
        } else {
            builder.setPositiveButton(t("Fly contract","Göreve başla","Iniciar contrato")) { _,_->
                val flight=state.contract.flight
                val id=begin()
                if(id != 0L) launch(flight,id)
                else Toast.makeText(context,t("Save failed","Kayıt başarısız","Falha ao salvar"),Toast.LENGTH_LONG).show()
            }
        }
        if(s.cash >= s.expense + 15L) builder.setNeutralButton(t("Insured flight","Sigortalı görev","Voo segurado")) { _,_->
            val flight=state.contract.flight
            val id=begin(true)
            if(id != 0L) launch(flight,id)
            else Toast.makeText(context,t("Save failed","Kayıt başarısız","Falha ao salvar"),Toast.LENGTH_LONG).show()
        }
        val density=context.resources.displayMetrics.density
        val margin=(22*density).toInt()
        val layout=android.widget.LinearLayout(context).apply {
            orientation=android.widget.LinearLayout.VERTICAL
            setPadding(margin,margin/2,margin,margin/2)
        }
        val details=android.widget.TextView(context).apply {
            text=body
            textSize=16f
            setTextIsSelectable(true)
        }
        layout.addView(details)
        val fleetText=android.widget.TextView(context).apply {
            text=t("Fleet service level","Filo bakım seviyesi","Nível de serviço da frota") +
                ": ${s.fleet}/3\n" +
                t("Invest in reusable fleet servicing to permanently reduce each contract's cost by 5k (minimum 20k).",
                  "Her görev maliyetini kalıcı olarak 5k azaltmak için filo bakımına yatırım yap (asgari 20k).",
                  "Invista no serviço da frota para reduzir o custo de cada contrato em 5k (mínimo de 20k).")
            textSize=15f
            setPadding(0,margin/2,0,0)
        }
        layout.addView(fleetText)
        val investment=android.widget.Button(context).apply {
            text=t("Invest","Yatırım yap","Investir") + " • " + n(s.investment) + "k"
            isEnabled=s.fleet<3 && s.cash>=s.investment+s.expense
        }
        layout.addView(investment)
        val scroll=android.widget.ScrollView(context).apply { addView(layout) }
        val dialog=builder.setView(scroll).create()
        investment.setOnClickListener {
            if(ledger.investFleet()) { dialog.dismiss(); show(context,launch) }
            else Toast.makeText(context,t("Save failed","Kayıt başarısız","Falha ao salvar"),Toast.LENGTH_LONG).show()
        }
        dialog.show()
    }
}
