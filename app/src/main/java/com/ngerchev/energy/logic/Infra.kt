package com.ngerchev.energy.logic

import org.json.JSONArray
import org.json.JSONObject

/** An energy object from OpenStreetMap (feed/infra.json). */
data class OsmPlant(
    val id: String, val kind: String, val turbine: Boolean, val name: String?, val operator: String?, val mw: Double?,
    val heatMw: Double?, val start: String?, val method: String?, val manufacturer: String?, val model: String?,
    val wikidata: String?, val eic: String?, val lat: Double, val lon: Double,
) {
    val osmUrl get() = "https://www.openstreetmap.org/" + when (id.first()) { 'n' -> "node"; 'w' -> "way"; else -> "relation" } + "/" + id.drop(1)
}

data class Pipeline(val substance: String, val name: String?, val operator: String?, val diameter: String?, val coords: List<Pair<Double, Double>>)

data class Facility(val kind: String, val name: String?, val operator: String?, val lat: Double, val lon: Double, val key: String?)

data class Infra(val retrievedAt: String, val plants: List<OsmPlant>, val pipelines: List<Pipeline>, val facilities: List<Facility>, val src: Src?)

/** Published facts about a gas/oil object; "flows" = ENTSOG point names whose live flows are shown. */
data class FacilityFacts(val title: String, val type: String, val facts: List<Pair<String, String>>, val flows: List<String>,
                         val note: String?, val sources: List<Pair<String, String>>)

object InfraLogic {
    private fun JSONObject.s(k: String): String? = if (!has(k) || isNull(k)) null else optString(k).ifBlank { null }
    private fun JSONObject.d(k: String): Double? = if (!has(k) || isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }

    fun parse(json: String): Infra {
        val o = JSONObject(json)
        fun arr(k: String) = o.optJSONArray(k) ?: JSONArray()
        val pl = arr("plants").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { x ->
            OsmPlant(x.getString("id"), x.optString("k", "other"), x.optInt("t") == 1, x.s("n"), x.s("op"), x.d("mw"), x.d("heat"),
                x.s("start"), x.s("meth"), x.s("man"), x.s("model"), x.s("wd"), x.s("eic"), x.getDouble("la"), x.getDouble("lo"))
        } }
        val pi = arr("pipelines").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { x ->
            val c = x.optJSONArray("c") ?: JSONArray()
            Pipeline(x.optString("s", "gas"), x.s("n"), x.s("op"), x.s("d"),
                (0 until c.length()).map { i -> c.getJSONArray(i).let { it.getDouble(0) to it.getDouble(1) } })
        } }
        val fa = arr("facilities").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { x ->
            Facility(x.optString("k"), x.s("n"), x.s("op"), x.getDouble("la"), x.getDouble("lo"), x.s("key"))
        } }
        return Infra(o.optString("retrieved_at"), pl, pi, fa, CommodityLogic.src(o))
    }

    /** Counts and known capacity per kind (power plants only, turbines counted separately). */
    fun summary(p: List<OsmPlant>): Map<String, Triple<Int, Int, Double>> =
        p.groupBy { it.kind }.mapValues { (_, l) -> Triple(l.count { !it.turbine }, l.count { it.turbine }, l.sumOf { it.mw ?: 0.0 }) }

    val KIND_BG = mapOf("solar" to "Слънчеви (ФЕЦ)", "wind" to "Вятърни (ВЕЦ/перки)", "hydro" to "Водни (ВЕЦ)", "gas" to "Газови / ТЕЦ",
        "coal" to "Въглищни ТЕЦ", "nuclear" to "Ядрена", "biomass" to "Биомаса / биогаз", "waste" to "Отпадъци", "battery" to "Батерии (BESS)",
        "oil" to "Нефт", "other" to "Други")

    /** Curated objects with sourced facts: the gas storage, the refinery, the pipelines and the LNG terminal. */
    val FACTS: Map<String, FacilityFacts> = mapOf(
        "chiren" to FacilityFacts("ПГХ „Чирен“", "Подземно газово хранилище (изтощено газокондензатно находище)", listOf(
            "Оператор" to "Булгартрансгаз ЕАД",
            "Работен обем" to "550 млн. м³ (проект за разширение до 1 000 млн. м³)",
            "Макс. добив" to "3,82 млн. м³/ден",
            "Макс. нагнетяване" to "3,2 млн. м³/ден",
            "Проект за разширение" to "до 8–10 млн. м³/ден нагнетяване и добив (PCI 6.20.2)",
            "Цикъл" to "нагнетяване април–октомври, добив ноември–март",
        ), listOf("ПГХ Чирен"), "Потоците са от ENTSOG по газов ден: „вход“ = добив от хранилището към мрежата, „изход“ = нагнетяване.",
            listOf("ЕК – фиша PCI 6.20.2" to "https://ec.europa.eu/energy/maps/pci_fiches/PciFiche_6.20.2.pdf",
                "МОСВ – уведомление за разширение" to "https://www.moew.government.bg/static/media/ups/articles/attachments/suobshtenie723aacdd8e7e639e27ecd3b04c21b624.docx")),
        "neftochim" to FacilityFacts("ЛУКОЙЛ Нефтохим Бургас", "Нефтопреработвателна рафинерия", listOf(
            "Собственик" to "ЛУКОЙЛ Нефтохим Бургас АД",
            "Капацитет" to "7 млн. т суров нефт годишно (+2,8 млн. т неизползван капацитет)",
            "В експлоатация" to "от 1964 г., в групата на Лукойл от 1999 г.",
            "Собствена ТЕЦ" to "поне 216 MW, комбинирано производство на ток и пара за рафинерията",
            "Доставка на нефт" to "по море през пристанищния терминал „Росенец“ и по тръбопровод до рафинерията",
        ), emptyList(), "Производството и натоварването на рафинерията не се публикуват в реално време – само в годишни и тримесечни отчети.",
            listOf("Wikipedia" to "https://en.wikipedia.org/wiki/Lukoil_Neftohim_Burgas",
                "NS Energy" to "https://www.nsenergybusiness.com/projects/lukoil-burgas-refinery/",
                "Global Energy Monitor – ТЕЦ" to "https://gem.wiki/Neftochim_Refinery_power_station")),
        "balkan_stream" to FacilityFacts("Газопровод „Балкански поток“", "Магистрален газопровод Турция – България – Сърбия (продължение на „Турски поток“)", listOf(
            "Собственик" to "Булгартрансгаз ЕАД (БЕХ)",
            "Дължина в България" to "474 км (от границата с Турция до границата със Сърбия)",
            "Диаметър" to "47 инча",
            "Капацитет" to "около 16 млрд. м³/год. от Турция, 13,88 млрд. м³/год. към Сърбия",
            "В експлоатация" to "декември 2020 г.",
        ), listOf("Странджа 2", "Киреево"), "Потоците са от ENTSOG по газов ден (с няколко дни закъснение от Булгартрансгаз).",
            listOf("Global Energy Monitor" to "https://gem.wiki/Balkan_Stream_gas_pipeline", "Wikipedia" to "https://en.wikipedia.org/wiki/Balkan_Stream")),
        "igb" to FacilityFacts("Интерконектор Гърция – България (IGB)", "Междусистемен газопровод Комотини – Стара Загора", listOf(
            "Оператор" to "Ай Си Джи Би АД (БЕХ 50 %, IGI Poseidon 50 %)",
            "Дължина" to "182 км (151 км в България, 31 км в Гърция)",
            "Капацитет" to "3 млрд. м³/год., с възможност до 5 млрд. м³/год.",
            "В търговска експлоатация" to "от 1 октомври 2022 г.",
            "Връзка" to "с Трансадриатическия газопровод (TAP) при Комотини",
        ), listOf("Стара Загора"), null,
            listOf("Edison" to "https://www.edison.it/en/igb", "Global Energy Monitor" to "https://www.gem.wiki/Gas_Interconnector_Greece%E2%80%93Bulgaria_(IGB)")),
        "alexandroupolis" to FacilityFacts("LNG терминал Александруполис (FSRU)", "Плаващ терминал за втечнен газ в Егейско море", listOf(
            "Оператор" to "Gastrade (Булгартрансгаз има 20 %)",
            "Капацитет" to "5,5 млрд. м³/год. регазификация, пиково 22 млн. м³/ден",
            "Местоположение" to "около 17,6 км югозападно от Александруполис, Гърция",
            "Търговска експлоатация" to "от октомври 2024 г.",
        ), emptyList(), "Газът от терминала стига до България през гръцката мрежа и IGB.",
            listOf("Global Energy Monitor" to "https://www.gem.wiki/Alexandroupolis_FSRU_Terminal",
                "Enerdata" to "https://www.enerdata.net/publications/daily-energy-news/greece-ready-commission-55-bcmyear-alexandroupolis-lng-project.html")),
    )

    /** Position of curated objects that are not single OSM points (the LNG terminal is offshore). */
    val EXTRA = listOf(Facility("lng", "LNG терминал Александруполис (FSRU)", "Gastrade", 40.7484, 25.7188, "alexandroupolis"))
}
