package axiom.lite.app.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** The made-up pages were written on one day. Here every date in them moves along to today, so that they fit each other and the chart, on whatever day he looks around. */
object SampleDays {
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private const val WEEK = "(?:(Mon|Tue|Wed|Thu|Fri|Sat|Sun)([a-z]*)(,? ))?"
    private val date = Regex("\\b$WEEK(\\d{1,2}) (${months.joinToString("|")})\\b(?: (20\\d\\d)\\b)?")
    private val short = Regex("\"(\\d{1,2})\\.(\\d{1,2})\\.\"")
    private val moment = Regex("(?<=[:\\[,])1[78]\\d{8}(?=[,}\\]])")

    fun today(): LocalDate = LocalDate.now()

    /** "30 Dec" */
    fun say(d: LocalDate): String = "${d.dayOfMonth} ${months[d.monthValue - 1]}"

    fun moved(text: String): String {
        val written = Regex("\"at\":(\\d{10})").find(text)?.groupValues?.get(1)?.toLong() ?: return text      // every page carries the moment it was written
        val from = LocalDate.ofEpochDay(written / 86_400)
        val days = ChronoUnit.DAYS.between(from, LocalDate.now(ZoneOffset.UTC))
        if (days == 0L) return text
        fun near(day: Int, month: Int): LocalDate? =      // a date without a year is the one nearest to the day of writing
            (-1..1).mapNotNull { runCatching { LocalDate.of(from.year + it, month, day) }.getOrNull() }.minByOrNull { abs(ChronoUnit.DAYS.between(from, it)) }
        val a = date.replace(text) { m ->
            val (_, tail, gap, day, month, year) = m.destructured
            val at = months.indexOf(month) + 1
            val was = (if (year.isEmpty()) near(day.toInt(), at) else runCatching { LocalDate.of(year.toInt(), at, day.toInt()) }.getOrNull()) ?: return@replace m.value
            val now = was.plusDays(days)
            (if (gap.isEmpty()) "" else name(now.dayOfWeek, tail.isNotEmpty()) + gap) + say(now) + if (year.isEmpty()) "" else " ${now.year}"
        }
        val b = short.replace(a) { m ->
            val now = near(m.groupValues[1].toInt(), m.groupValues[2].toInt().coerceIn(1, 12))?.plusDays(days) ?: return@replace m.value
            "\"${now.dayOfMonth}.${now.monthValue}.\""
        }
        return moment.replace(b) { m -> (m.value.toLong() + days * 86_400).toString() }
    }

    private fun name(d: DayOfWeek, whole: Boolean): String = d.name.lowercase().replaceFirstChar { it.uppercase() }.let { if (whole) it else it.take(3) }
}
