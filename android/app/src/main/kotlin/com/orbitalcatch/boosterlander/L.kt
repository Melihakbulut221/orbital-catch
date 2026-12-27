package com.orbitalcatch.boosterlander

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** UI language is independent of preference keys, game rules and UTC flight identifiers. */
internal object L {
    const val SYSTEM = -1
    const val EN = 0
    const val TR = 1
    const val PT_BR = 2

    private val locales = listOf(Locale.US, Locale.forLanguageTag("tr-TR"), Locale.forLanguageTag("pt-BR"))
    @Volatile var lang = preferred(Locale.getDefault())
        private set
    val locale get() = locales[lang]
    val tag get() = when (lang) { TR -> "TR"; PT_BR -> "PT-BR"; else -> "EN" }

    private fun preferred(device: Locale) = when (device.language) {
        "tr" -> TR
        "pt" -> PT_BR
        else -> EN
    }

    fun select(choice: Int, device: Locale = Locale.getDefault()) {
        lang = if (choice in EN..PT_BR) choice else preferred(device)
    }

    fun t(en: String, tr: String, pt: String): String = when (lang) {
        TR -> tr
        PT_BR -> pt
        else -> en
    }

    fun mission(id: Int) = when (id) {
        0 -> t("Tower Catch", "Kulede Yakalama", "Captura na torre")
        1 -> t("Crosswind Catch", "Yan Rüzgâr", "Vento cruzado")
        2 -> t("Landing Zone 1", "İniş Alanı 1", "Área de pouso 1")
        3 -> t("Ocean Drone Ship", "İniş Gemisi", "Navio de pouso")
        else -> ""
    }

    fun scenario(mode: Int) = when (mode) {
        1 -> t("Throttle control", "Gaz kontrolü", "Controle de potência")
        2 -> t("Steering", "Yön kontrolü", "Direção")
        3 -> t("Final approach", "Son yaklaşma", "Aproximação final")
        4 -> t("Daily flight", "Günlük uçuş", "Voo diário")
        5 -> t("Night Catch", "Gece Yakalama", "Captura noturna")
        6 -> t("Fog Landing", "Siste İniş", "Pouso na neblina")
        7 -> t("Storm Deck", "Fırtınalı Güverte", "Pouso na tempestade")
        8 -> t("Lunar Base", "Ay Üssü", "Base lunar")
        9 -> t("Mars Outpost", "Mars İstasyonu", "Estação em Marte")
        10 -> t("Brake timing", "Fren zamanlaması", "Hora de frear")
        11 -> t("Real-time braking", "Tam hızda fren", "Freio em tempo real")
        12 -> t("Pad approach", "Pist provası", "Aproximação da pista")
        13 -> t("Deck approach", "Güverte provası", "Aproximação do convés")
        14 -> t("Last ignition", "Son ateşleme", "Última ignição")
        15 -> t("Free flight", "Serbest uçuş", "Voo livre")
        else -> ""
    }

    /** Use this only for display. The integer day in an invitation never depends on local time. */
    fun date(day: Int): String = SimpleDateFormat(t("MMM d, yyyy", "d MMM yyyy", "d MMM yyyy"), locale)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(day * 86_400_000L))

    fun number(value: Float, decimals: Int): String {
        val text=String.format(locale, "%.${decimals}f", value)
        return if(text.startsWith('-') && text.none { it in '1'..'9' }) text.drop(1) else text
    }

    fun percent(value: Int) = if (lang == TR) "%$value" else "$value%"
}
