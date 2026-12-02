package com.ngerchev.energy.logic

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/*
 * Strategic modules: Investment Radar, Forum Radar, BESS Lab indicators (all from the server feed),
 * the professional profile and the 90-day plan (kept on the phone).
 * Pure Kotlin + org.json, so everything here is covered by plain JVM unit tests.
 */

private val SOFIA: ZoneId = ZoneId.of("Europe/Sofia")

// ---------------------------------------------------------------- Investment Radar

data class RadarItem(
    val id: String, val title: String, val summary: String, val link: String, val source: String,
    val published: ZonedDateTime?, val country: String, val countries: List<String>, val tech: List<String>,
    val stage: String, val kind: String, val mw: Double?, val mwh: Double?, val moneyM: Double?,
    val currency: String?, val score: Int,
)

data class TechAgg(val count: Int, val mw: Double, val mwh: Double)

data class Radar(
    val generatedAt: ZonedDateTime?, val windowDays: Int, val itemsBg: Int, val itemsTotal: Int,
    val bgByTech: Map<String, TechAgg>, val bgByStage: Map<String, Int>, val items: List<RadarItem>,
    val method: String, val note: String,
)

// ---------------------------------------------------------------- Forum Radar

data class ForumEvent(
    val id: String, val name: String, val organizer: String, val city: String, val country: String,
    val venue: String?, val start: LocalDate?, val end: LocalDate?, val status: String, val format: String,
    val topics: List<String>, val region: String, val url: String, val sources: List<String>,
    val verifiedAt: String, val notes: String, val score: Int, val linkOk: Boolean?, val linkChecked: String?,
)

data class Forums(val generatedAt: ZonedDateTime?, val events: List<ForumEvent>, val note: String)

enum class ForumPhase(val label: String) { NOW("тече"), UPCOMING("предстои"), TBA("очаква дата"), PAST("минало") }

object ForumLogic {
    /** Phase and days left are recomputed on the phone, so an older feed still counts down correctly. */
    fun phase(e: ForumEvent, today: LocalDate): ForumPhase {
        val s = e.start ?: return ForumPhase.TBA
        val end = e.end ?: s
        return when {
            end.isBefore(today) -> ForumPhase.PAST
            !s.isAfter(today) -> ForumPhase.NOW
            else -> ForumPhase.UPCOMING
        }
    }

    fun daysLeft(e: ForumEvent, today: LocalDate): Long? = e.start?.let { ChronoUnit.DAYS.between(today, it) }

    fun statusLabel(status: String) = when (status) {
        "confirmed" -> "ПОТВЪРДЕНО"
        "date_conflict" -> "РАЗМИНАВАНЕ В ДАТАТА"
        "unannounced" -> "ДАТА НЕ Е ОБЯВЕНА"
        else -> status.uppercase()
    }

    fun sorted(events: List<ForumEvent>, today: LocalDate): List<ForumEvent> = events.sortedWith(
        compareBy<ForumEvent>({ phase(it, today).ordinal }, { daysLeft(it, today) ?: Long.MAX_VALUE }, { -it.score })
    )

    /** Nearest event that has not finished and has a date. */
    fun next(events: List<ForumEvent>, today: LocalDate): ForumEvent? =
        sorted(events, today).firstOrNull { phase(it, today) == ForumPhase.NOW || phase(it, today) == ForumPhase.UPCOMING }
}

// ---------------------------------------------------------------- BESS Lab indicators

data class SpreadStat(val avg: Double?, val p10: Double?, val p50: Double?, val p90: Double?, val last30Avg: Double?)
data class CycleStat(val eurPerMwYear: Double?, val eurPerMwLast30: Double?, val medianDay: Double?)
data class LabMonth(val month: String, val days: Int, val avgPrice: Double?, val spread2h: Double?,
                    val negativeHours: Int, val zeroOrNegativeHours: Int, val cycle2hEurPerMw: Double?)

data class LabData(
    val source: String, val sourceUrl: String, val retrievedAt: ZonedDateTime?, val from: String, val to: String,
    val days: Int, val efficiency: Double, val method: String, val spread: Map<String, SpreadStat>,
    val cycle: Map<String, CycleStat>, val negativeHoursTotal: Int, val monthly: List<LabMonth>,
    val last30From: String, val last30To: String, val label: String, val generatedAt: ZonedDateTime?,
)

/** Rough screening on top of the historical cycle value. Not the investment model (that is PvBess). */
data class Screening(val revenueYear: Double, val capex: Double, val simplePaybackYears: Double?)

object LabLogic {
    /**
     * @param powerMw BESS power; @param hours 2 or 4 (must match a cycle_value key);
     * @param capexEurPerKwh installed cost; @param opexShare yearly O&M as share of CAPEX.
     */
    fun screen(lab: LabData, powerMw: Double, hours: Int, capexEurPerKwh: Double, opexShare: Double = 0.02): Screening? {
        val perMw = lab.cycle["${hours}h"]?.eurPerMwYear ?: return null
        if (powerMw <= 0 || capexEurPerKwh <= 0) return null
        val revenue = perMw * powerMw
        val capex = capexEurPerKwh * powerMw * hours * 1000
        val net = revenue - capex * opexShare
        return Screening(revenue, capex, if (net > 0) capex / net else null)
    }
}

// ---------------------------------------------------------------- Parsing

object StrategyParser {

    private fun time(s: String?): ZonedDateTime? = s?.takeIf { it.isNotBlank() && it != "null" }?.let {
        runCatching { OffsetDateTime.parse(it.replace(Regex("Z$"), "+00:00")).atZoneSameInstant(SOFIA) }.getOrNull()
    }

    private fun date(s: String?): LocalDate? = s?.takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun JSONObject.dbl(k: String): Double? = if (!has(k) || isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }
    private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
    private fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

    fun parseRadar(json: String): Radar {
        val o = JSONObject(json)
        val s = o.optJSONObject("summary") ?: JSONObject()
        val techO = s.optJSONObject("bg_by_tech") ?: JSONObject()
        val tech = techO.keys().asSequence().associateWith { k ->
            val t = techO.getJSONObject(k)
            TechAgg(t.optInt("count"), t.optDouble("mw", 0.0), t.optDouble("mwh", 0.0))
        }
        val stageO = s.optJSONObject("bg_by_stage") ?: JSONObject()
        val stage = stageO.keys().asSequence().associateWith { stageO.optInt(it) }
        val arr = o.optJSONArray("items") ?: JSONArray()
        val items = (0 until arr.length()).map { i ->
            val it = arr.getJSONObject(i)
            RadarItem(
                id = it.optString("id"), title = it.optString("title"), summary = it.optString("summary"),
                link = it.optString("link"), source = it.optString("source"), published = time(it.str("published")),
                country = it.optString("country"), countries = strings(it.optJSONArray("countries")),
                tech = strings(it.optJSONArray("tech")), stage = it.optString("stage"), kind = it.optString("kind"),
                mw = it.dbl("mw"), mwh = it.dbl("mwh"), moneyM = it.dbl("money_m"), currency = it.str("currency"),
                score = it.optInt("score"),
            )
        }
        return Radar(time(o.str("generated_at")), s.optInt("window_days", 90), s.optInt("items_bg"),
            s.optInt("items_total"), tech, stage, items, o.optString("method"), s.optString("note"))
    }

    fun parseForums(json: String): Forums {
        val o = JSONObject(json)
        val arr = o.optJSONArray("events") ?: JSONArray()
        val events = (0 until arr.length()).map { i ->
            val e = arr.getJSONObject(i)
            val link = e.optJSONObject("link")
            ForumEvent(
                id = e.optString("id"), name = e.optString("name"), organizer = e.optString("organizer"),
                city = e.optString("city"), country = e.optString("country"), venue = e.str("venue"),
                start = date(e.str("start")), end = date(e.str("end")), status = e.optString("status"),
                format = e.optString("format"), topics = strings(e.optJSONArray("topics")),
                region = e.optString("region"), url = e.optString("url"), sources = strings(e.optJSONArray("sources")),
                verifiedAt = e.optString("verified_at"), notes = e.optString("notes"), score = e.optInt("score"),
                linkOk = link?.let { if (it.isNull("ok")) null else it.optBoolean("ok") }, linkChecked = link?.str("checked"),
            )
        }
        return Forums(time(o.str("generated_at")), events, o.optString("note"))
    }

    fun parseLab(json: String): LabData {
        val o = JSONObject(json)
        val sp = o.optJSONObject("spread") ?: JSONObject()
        val spread = sp.keys().asSequence().associateWith { k ->
            val s = sp.getJSONObject(k)
            SpreadStat(s.dbl("avg"), s.dbl("p10"), s.dbl("p50"), s.dbl("p90"), s.dbl("last30_avg"))
        }
        val cy = o.optJSONObject("cycle_value") ?: JSONObject()
        val cycle = cy.keys().asSequence().associateWith { k ->
            val c = cy.getJSONObject(k)
            CycleStat(c.dbl("eur_per_mw_year"), c.dbl("eur_per_mw_last30"), c.dbl("median_day"))
        }
        val m = o.optJSONArray("monthly") ?: JSONArray()
        val monthly = (0 until m.length()).map { i ->
            val x = m.getJSONObject(i)
            LabMonth(x.optString("month"), x.optInt("days"), x.dbl("avg_price"), x.dbl("spread_2h_avg"),
                x.optInt("negative_hours"), x.optInt("zero_or_negative_hours"), x.dbl("cycle_2h_eur_per_mw"))
        }
        val period = o.optJSONObject("period") ?: JSONObject()
        val asm = o.optJSONObject("assumptions") ?: JSONObject()
        val l30 = o.optJSONObject("last30") ?: JSONObject()
        return LabData(
            source = o.optString("source"), sourceUrl = o.optString("source_url"), retrievedAt = time(o.str("retrieved_at")),
            from = period.optString("from"), to = period.optString("to"), days = period.optInt("days"),
            efficiency = asm.optDouble("round_trip_efficiency", 0.0), method = asm.optString("method"),
            spread = spread, cycle = cycle, negativeHoursTotal = o.optInt("negative_hours_total"), monthly = monthly,
            last30From = l30.optString("from"), last30To = l30.optString("to"), label = o.optString("label"),
            generatedAt = time(o.str("generated_at")),
        )
    }
}

// ---------------------------------------------------------------- Professional profile

data class ProfileField(val key: String, val label: String, val hint: String, val multiline: Boolean = false)

object Profile {
    /** Fields of the professional profile. Values live only on the phone. */
    val fields = listOf(
        ProfileField("name", "Име", "Име и фамилия"),
        ProfileField("headline", "Професионално заглавие", "Една линия: роля + фокус + стойност"),
        ProfileField("target", "Целева позиция", "напр. Business Development Director – BESS / ВЕИ"),
        ProfileField("current", "Текуща позиция", "Длъжност, компания, от кога"),
        ProfileField("achievements", "Ключови постижения (с числа)", "По едно на ред: резултат, мащаб, период", true),
        ProfileField("energy", "Опит в енергетиката и BESS", "Проекти, модели, анализи, клиенти от сектора", true),
        ProfileField("skills", "Компетенции", "По едно на ред", true),
        ProfileField("education", "Образование и квалификации", "Степен, специалност, сертификати", true),
        ProfileField("languages", "Езици", "Език – ниво"),
        ProfileField("network", "Целеви компании и хора", "По един на ред: компания – роля – повод за контакт", true),
    )

    /**
     * Starting values: only facts already stated by the owner. Everything else stays empty
     * on purpose (no invented years, degrees or numbers).
     */
    val defaults = mapOf(
        "name" to "Николай Герчев",
        "current" to "Мениджър продажби Северна България – Екосол България АД",
        "energy" to listOf(
            "Автор на Energy Intelligence Bulgaria: пазарен анализ (ENTSO-E) и PV+BESS инвестиционен модел",
            "Часова симулация PV+BESS със SoC, деградация, NPV/IRR, сценарии и чувствителност",
            "Валидиране: независима Python реализация, бектест, P90/P50/P10 несигурност",
            "Клиенти от енергетиката и индустрията в портфейла на Екосол",
        ).joinToString("\n"),
        "skills" to listOf(
            "Развитие на бизнес и B2B продажби на капиталови активи",
            "Консултиране и продуктова експертиза",
            "Координация на проекти и обществени поръчки",
            "Финансов анализ на инвестиции (NPV, IRR, срок на откупуване)",
        ).joinToString("\n"),
    )

    fun completeness(values: Map<String, String>): Double =
        fields.count { (values[it.key] ?: "").isNotBlank() }.toDouble() / fields.size

    fun missing(values: Map<String, String>): List<ProfileField> = fields.filter { (values[it.key] ?: "").isBlank() }

    /** Plain-text profile for sharing (built only from what the owner filled in). */
    fun asText(values: Map<String, String>): String = buildString {
        fields.forEach { f ->
            val v = values[f.key]?.trim().orEmpty()
            if (v.isNotEmpty()) {
                append(f.label.uppercase()).append('\n')
                v.lines().filter { it.isNotBlank() }.forEach { append(if (f.multiline) "• " else "").append(it.trim()).append('\n') }
                append('\n')
            }
        }
    }.trim()

    /** Draft of a LinkedIn "About" section, assembled from the filled fields only. */
    fun aboutDraft(values: Map<String, String>): String {
        val v = { k: String -> values[k]?.trim().orEmpty() }
        val parts = mutableListOf<String>()
        if (v("headline").isNotEmpty()) parts += v("headline")
        if (v("current").isNotEmpty()) parts += "В момента: ${v("current")}."
        if (v("energy").isNotEmpty()) parts += "В енергетиката:\n" + v("energy").lines().filter { it.isNotBlank() }.joinToString("\n") { "• ${it.trim()}" }
        if (v("achievements").isNotEmpty()) parts += "Резултати:\n" + v("achievements").lines().filter { it.isNotBlank() }.joinToString("\n") { "• ${it.trim()}" }
        if (v("target").isNotEmpty()) parts += "Търся: ${v("target")}."
        return parts.joinToString("\n\n")
    }
}

// ---------------------------------------------------------------- 90-day plan

data class PlanTask(val id: String, val week: Int, val title: String, val detail: String, val area: String)
data class Milestone(val date: LocalDate, val title: String, val source: String?)
data class PlanPhase(val number: Int, val title: String, val weeks: IntRange, val goal: String)

object Plan90 {
    val START: LocalDate = LocalDate.of(2026, 12, 3)
    const val WEEKS = 13
    val END: LocalDate = START.plusDays(WEEKS * 7L - 1)

    val phases = listOf(
        PlanPhase(1, "Доказателство", 1..4, "Експертна оценка, v2.0 и професионален профил, готови за показване"),
        PlanPhase(2, "Позициониране", 5..8, "Видимост в сектора: публикации, целеви списък, първи разговори"),
        PlanPhase(3, "Пробив", 9..13, "Форуми, срещи с вземащи решения и конкретни възможности на управленско ниво"),
    )

    val milestones = listOf(
        Milestone(LocalDate.of(2026, 12, 7), "Експертна оценка на PV+BESS модела – доц. Владимир Зиновиев (на живо)", null),
        Milestone(LocalDate.of(2026, 12, 16), "Край на ранната цена за Sofia Energy Summit 2027", "https://www.capital.bg/event/357-sofia-energy-summit/"),
        Milestone(LocalDate.of(2027, 2, 22), "Energy Storage Summit 2027, Лондон (22–24.02)", "https://storagesummit.solarenergyevents.com/attend/"),
        Milestone(LocalDate.of(2027, 3, 2), "Край на 90-дневния план – преглед на резултатите", null),
        Milestone(LocalDate.of(2027, 3, 23), "Sofia Energy Summit 2027 (датата да се потвърди)", "https://www.capital.bg/event/357-sofia-energy-summit/"),
    )

    val tasks = listOf(
        // Phase 1 — proof
        PlanTask("w1a", 1, "Финален преглед на демо сценария", "Минаване по docs/DEMO_SCRIPT.md с живи данни; числата сверени с VALIDATION_REPORT.md", "Energy Intelligence"),
        PlanTask("w1b", 1, "Среща с доц. Зиновиев (07.12)", "Представяне на модела, записване на всяка забележка в docs/EXPERT_FEEDBACK.md", "Експертиза"),
        PlanTask("w1c", 1, "Попълване на професионалния профил", "Всички полета в раздел „Профил“ – постижения с числа, образование, езици", "Профил"),
        PlanTask("w2a", 2, "План за корекции по експертната оценка", "Приоритизиран списък: какво се поправя, какво се документира като ограничение", "Energy Intelligence"),
        PlanTask("w2b", 2, "Решение за сливане на v2.0 в main", "Публичен Release само след одобрение", "Energy Intelligence"),
        PlanTask("w2c", 2, "Регистрация за Sofia Energy Summit 2027", "Ранна цена до 16.12.2026 – решение и бюджет", "Форуми"),
        PlanTask("w3a", 3, "Кейс „PV+BESS в България“ на 2 страници", "Методология, реални цени ENTSO-E, резултат с несигурност – за разговори и интервюта", "Профил"),
        PlanTask("w3b", 3, "Обновен LinkedIn профил", "Заглавие и „За мен“ от раздел „Профил“; публикуваш сам", "Профил"),
        PlanTask("w4a", 4, "Целеви списък – 20 компании", "От Investment Radar: инвеститори, разработчици, EPC и оператори на BESS/ВЕИ в България", "Мрежа"),
        PlanTask("w4b", 4, "Карта на вземащите решения", "За всяка компания: роля, публичен повод (проект, новина), канал за контакт", "Мрежа"),
        // Phase 2 — positioning
        PlanTask("w5a", 5, "Първа публикация: пазарът за BESS в България с реални данни", "Спредове и отрицателни часове от BESS Lab, с посочен източник ENTSO-E", "Видимост"),
        PlanTask("w5b", 5, "5 персонални съобщения от целевия списък", "Повод: конкретен техен проект от радара", "Мрежа"),
        PlanTask("w6a", 6, "Разговори с 3 души от сектора", "Цел: разбиране на нуждите им, не молба за работа", "Мрежа"),
        PlanTask("w6b", 6, "Седмичен преглед на Investment Radar", "Нови проекти, етапи, кой финансира – бележки за разговорите", "Пазар"),
        PlanTask("w7a", 7, "Втора публикация: какво показва моделът PV+BESS", "Ключови допускания, P90/P50, къде е рискът", "Видимост"),
        PlanTask("w7b", 7, "Квалификация по финансово моделиране на ВЕИ/BESS", "Избор на курс/сертификат и начало", "Компетенции"),
        PlanTask("w8a", 8, "Подготовка за Energy Storage Summit (22–24.02)", "Решение за участие; ако да – списък срещи и въпроси", "Форуми"),
        PlanTask("w8b", 8, "Междинна оценка на плана", "Какво работи, какво се сменя – корекция на фаза 3", "План"),
        // Phase 3 — breakthrough
        PlanTask("w9a", 9, "10 нови контакта от целевия списък", "Срещи на живо или онлайн, с кейса PV+BESS", "Мрежа"),
        PlanTask("w9b", 9, "Трета публикация: регулация и такси за BESS", "По новините от радара – факти и изводи", "Видимост"),
        PlanTask("w10a", 10, "Energy Storage Summit 2027 / последващи срещи", "Ако участваш: контакти и бележки до 48 ч. след събитието", "Форуми"),
        PlanTask("w10b", 10, "Предложение за стойност (1 страница)", "С какво конкретно помагаш на инвеститор/разработчик на BESS", "Профил"),
        PlanTask("w11a", 11, "Кандидатури / разговори за управленски роли", "Минимум 3 целеви възможности в процес", "Пробив"),
        PlanTask("w11b", 11, "Препоръки от експерти", "Молба за кратка препоръка (напр. след оценката на модела)", "Профил"),
        PlanTask("w12a", 12, "Подготовка за Sofia Energy Summit (23.03)", "Кого искаш да срещнеш, какво показваш", "Форуми"),
        PlanTask("w12b", 12, "Energy Intelligence v2.1 по обратната връзка", "Корекциите от експертната оценка – тест и Release след одобрение", "Energy Intelligence"),
        PlanTask("w13a", 13, "Финален преглед на 90-те дни", "Резултати срещу целите; план за следващите 90 дни", "План"),
    )

    /** 1..13 inside the plan, 0 before it starts, 14 after it ends. */
    fun week(today: LocalDate): Int {
        if (today.isBefore(START)) return 0
        val w = (ChronoUnit.DAYS.between(START, today) / 7).toInt() + 1
        return if (w > WEEKS) WEEKS + 1 else w
    }

    fun weekStart(week: Int): LocalDate = START.plusDays((week - 1) * 7L)

    fun phaseOf(week: Int): PlanPhase? = phases.firstOrNull { week in it.weeks }

    fun progress(done: Set<String>): Double = tasks.count { it.id in done }.toDouble() / tasks.size

    /** Tasks of past weeks that are still open. */
    fun overdue(done: Set<String>, today: LocalDate): List<PlanTask> =
        tasks.filter { it.week < week(today) && it.id !in done }

    fun dueThisWeek(done: Set<String>, today: LocalDate): List<PlanTask> =
        tasks.filter { it.week == week(today) && it.id !in done }

    fun nextMilestones(today: LocalDate, n: Int = 3): List<Milestone> =
        milestones.filter { !it.date.isBefore(today) }.sortedBy { it.date }.take(n)
}
