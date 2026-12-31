package axiom.lite.app.ui

import androidx.compose.runtime.getValue
import axiom.lite.app.core.Charts
import axiom.lite.app.core.Day
import axiom.lite.app.core.SampleNumbers
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class Candle(val open: Double, val close: Double, val high: Double, val low: Double)

/** An open position as it is drawn. */
class Position(
    val id: String, val name: String, val by: String, val qty: Double, val entry: Double, val now: Double, val stop: Double?, val target: Double?,
    val short: Boolean, val why: String, val result: Double, val candles: List<Candle>,
) {
    val worth: Double = now * qty

    companion object {
        const val CANDLES = 48
    }
}

/** A made-up path through fixed points. */
fun bridge(seed: Int, n: Int, points: List<Pair<Int, Double>>, vol: Double): DoubleArray {
    val r = Random(seed)
    val out = DoubleArray(n)
    for ((p, q) in points.zipWithNext()) {
        val m = q.first - p.first
        val w = DoubleArray(m + 1)
        for (i in 1..m) w[i] = w[i - 1] + (r.nextDouble() - 0.5)
        for (i in 0..m) {
            val at = p.first + i
            if (at < n) out[at] = p.second + (q.second - p.second) * i / m + (w[i] - w[m] * i / m) * vol
        }
    }
    return out
}

/**
 * One period of the balance. [btc]: the same money, all in Bitcoin, from the same start. Before [real] the values are "what if": what he owns today at the prices of
 * those days. [more]: what has to be said about it. [moved]: what came in or went out meanwhile, which is no result. [empty]: there is nothing to draw, and why.
 */
class Curve(
    val name: String, val words: String, val values: FloatArray, val btc: FloatArray, val real: Int = 0, val more: String = "", val moved: Double = 0.0, val empty: String = "",
    /** What was owed at the first point: a result is a share of what was his own then. */
    val owed: Double = 0.0,
    val labels: (Int) -> String,
) {
    val best: Int = values.indices.maxByOrNull { values[it] } ?: 0

    /** The verdict in one sentence, at the end or where the finger is. */
    fun beside(i: Int, quote: String): String {
        if (btc[i] <= 0f) return "This time cannot be compared with Bitcoin."
        val d = (values[i] - btc[i]).toDouble()
        val said = if (abs(d) < 1) "the same as just holding Bitcoin" else "${num(abs(d), 0)} $quote (${num(abs(d) * 100 / btc[i].coerceAtLeast(0.01f), 1)}%) ${if (d > 0) "ahead of" else "behind"} just holding Bitcoin"
        return if (real > 0) "Held all the time, this would be $said." else "In this time you are $said."
    }

    /** The same, as short as it stands under the line. */
    fun versus(i: Int, quote: String): String {
        if (btc[i] <= 0f) return "This time cannot be compared with Bitcoin"
        val d = (values[i] - btc[i]).toDouble()
        val said = if (abs(d) < 1) "the same as just holding Bitcoin" else "${num(abs(d), 0)} $quote ${if (d > 0) "ahead of" else "behind"} just holding Bitcoin"
        return if (real > 0) "Held all the time: $said" else said.replaceFirstChar { it.uppercase() }
    }

    companion object {
        const val POINTS = 150
        val FLAT = FloatArray(POINTS) { 1f }
    }
}

/** The made-up account while no Axiom is connected. Its numbers stand in SampleNumbers, which the made-up pages are written from too. Nothing here may ever come from a real account, not even rounded: this file is public. */
object Sample {
    const val TOTAL = SampleNumbers.TOTAL
    const val START = SampleNumbers.START

    /** BTC, SOL and XRP by Autopilot, Ether, Chainlink and BNB by the bots: as the made-up pages have it. */
    const val MARKETS = 6

    val today: List<Pair<String, Double>> = SampleNumbers.today

    val positions: List<Position> by lazy {
        SampleNumbers.positions.map { s ->
            Position(s.id, s.name, s.by, s.qty, s.entry, s.now, s.stop, s.target, false, s.why, (s.now - s.entry) * s.qty, Charts.sampleBars(s.id, Position.CANDLES).map { Candle(it.open, it.close, it.high, it.low) })
        }
    }

    private val day = DateTimeFormatter.ofPattern("d MMM", Locale.US).withZone(ZoneOffset.UTC)
    private val month = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US).withZone(ZoneOffset.UTC)
    private fun DateTimeFormatter.of(t: Double): String = format(Instant.ofEpochSecond(t.toLong()))

    /** The last [n] days, as the full screen reckons them, with a little movement between two days. */
    private fun last(days: List<Day>, name: String, n: Int, vol: Double): Curve {
        val pts = reckon(days, Look(days[days.size - 1 - n].t.toDouble(), days.last().t.toDouble()))
        fun line(seed: Int, v: (Point) -> Double): FloatArray = bridge(seed, Curve.POINTS, pts.mapIndexed { i, p -> i * (Curve.POINTS - 1) / n to v(p) }, vol).let { d -> FloatArray(d.size) { d[it].toFloat() } }
        return Curve(name, "in $n days", line(77 + n) { it.v }, line(78 + n) { it.btc }, moved = pts.sumOf { it.moved }, owed = pts.first().owed) { i -> day.of(pts[i * n / (Curve.POINTS - 1)].t) }
    }

    val curves: List<Curve> by lazy {
        val days = Charts.sampleDays()
        val btc = SampleNumbers.closes.getValue("BTC")
        val all = reckon(days, Look(days.first().t.toDouble(), days.last().t.toDouble()))
        val at = IntArray(Curve.POINTS) { it * (all.size - 1) / (Curve.POINTS - 1) }
        val top = all.maxBy { it.v }
        val fall = deepest(days).first()
        val real = all.first { it.measured }
        fun line(seed: Int, points: List<Pair<Int, Double>>) = bridge(seed, Curve.POINTS, points, 9.0).let { d -> FloatArray(d.size) { d[it].toFloat() } }
        listOf(
            Curve("Today", "today", line(12, listOf(0 to START, 50 to START - 14, 108 to START + 9, 149 to TOTAL)), line(19, listOf(0 to START, 60 to START - 21, 149 to START * btc[0] / btc[1]))) { i ->
                val min = i * 660 / 149
                String.format(Locale.US, "%02d:%02d", min / 60, min % 60)
            },
            last(days, "Week", 7, 14.0),
            last(days, "Month", 30, 16.0),
            Curve(
                "All time", "more than in ${month.of(all.first().t)}", FloatArray(at.size) { all[at[it]].v.toFloat() }, FloatArray(at.size) { all[at[it]].btc.toFloat() }, real = at.indexOfFirst { all[it].measured },
                more = "The dashed part is not what you had or would have earned: it is what you own today at the prices of each past day. Measured since ${day.of(real.t)} ${month.of(real.t).takeLast(4)}.\n" +
                    "Solana came in on 11 Aug 2020, its first day. Highest: ${num(top.v, 0)} in ${month.of(top.t)}. Deepest fall: ${(fall.third * 100).roundToInt()}%, from ${month.of(fall.first)} to ${month.of(fall.second)}.",
                moved = all.sumOf { it.moved },
            ) { i -> month.of(all[at[i]].t) },
        )
    }
}
