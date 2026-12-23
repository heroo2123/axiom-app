package axiom.lite.app.ui

import java.util.Locale
import kotlin.math.abs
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

/** Made-up numbers, the same as in the prototype. No account of anybody. */
private fun made(
    id: String, name: String, by: String, qty: Double, entry: Double, now: Double, stop: Double?, target: Double, short: Boolean, why: String, seed: Int, from: Double, at: Int, vol: Double,
): Position {
    val n = Position.CANDLES
    val close = bridge(seed, n + 1, listOf(0 to from, at to entry, n to now), vol)
    val r = Random(seed + 9)
    val candles = List(n) { i ->
        val a = close[i]
        val b = close[i + 1]
        Candle(a, b, maxOf(a, b) + r.nextDouble() * vol * 0.28, minOf(a, b) - r.nextDouble() * vol * 0.28)
    }
    return Position(id, name, by, qty, entry, now, stop, target, short, why, (now - entry) * qty * (if (short) -1.0 else 1.0), candles)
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

    companion object {
        const val POINTS = 150
        val FLAT = FloatArray(POINTS) { 1f }
    }
}

object Sample {
    const val TOTAL = 5012.40
    const val START = 4973.76

    val today: List<Pair<String, Double>> =
        listOf("Autopilot" to 34.50, "Evening ETH" to 9.20, "Carry" to 1.94, "BNB grid" to 1.65, "Fees" to -2.40, "By hand" to -6.25)

    val positions: List<Position> = listOf(
        made(
            "BTC", "Bitcoin", "Autopilot", 0.018, 44210.0, 45180.0, 42600.0, 48900.0, false,
            "The trend turned up on the 12-hour chart, so Autopilot bought.", 5, 46300.0, 21, 620.0,
        ),
        made(
            "ETH", "Ether", "Evening ETH", 0.21, 2948.57, 3004.1, null, 3037.0, false,
            "A DCA bot. It has no stop: when the price falls it buys the next step.", 8, 3052.0, 29, 44.0,
        ),
        made(
            "LINK", "Chainlink", "Autopilot, short", 21.0, 14.62, 14.31, 15.40, 13.10, true,
            "Autopilot sold it short: it earns when the price falls.", 23, 14.2, 24, 0.33,
        ),
        made(
            "SOL", "Solana", "By hand", 4.2, 102.10, 99.90, 95.0, 112.0, false,
            "You opened this trade yourself.", 31, 98.0, 32, 2.2,
        ),
    )

    private fun line(seed: Int, points: List<Pair<Int, Double>>, vol: Double): FloatArray {
        val d = bridge(seed, Curve.POINTS, points, vol)
        return FloatArray(Curve.POINTS) { d[it].coerceAtLeast(150.0).toFloat() }
    }

    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

    val curves: List<Curve> = listOf(
        Curve(
            "Today", "today", line(12, listOf(0 to START, 50 to 4942.56, 108 to 4996.0, 149 to TOTAL), 6.0),
            line(19, listOf(0 to START, 60 to 4931.0, 149 to 4990.0), 7.0),
        ) { i ->
            val min = i * 660 / 149
            String.format(Locale.US, "%02d:%02d", 3 + min / 60, min % 60)
        },
        Curve(
            "Week", "in 7 days", line(77, listOf(0 to 4968.0, 70 to 4931.0, 149 to TOTAL), 9.0),
            line(78, listOf(0 to 4968.0, 60 to 4870.0, 149 to 5061.0), 14.0),
        ) { i -> "${16 + i * 7 / 149} Dec" },
        Curve(
            "Month", "in 30 days", line(41, listOf(0 to 4871.0, 40 to 4910.0, 90 to 4838.0, 149 to TOTAL), 14.0),
            line(42, listOf(0 to 4871.0, 45 to 5010.0, 95 to 4690.0, 149 to 5224.0), 24.0),
        ) { i ->
            val d = 23 + i * 30 / 149
            if (d <= 30) "$d Nov" else "${d - 30} Dec"
        },
        Curve(
            "All time", "more than in Aug 2017",
            line(63, listOf(0 to 310.0, 7 to 1180.0, 21 to 260.0, 44 to 720.0, 57 to 5900.0, 69 to 8940.0, 85 to 2140.0, 110 to 6300.0, 131 to 9610.0, 149 to TOTAL), 90.0),
            line(64, listOf(0 to 310.0, 7 to 1060.0, 21 to 270.0, 44 to 760.0, 57 to 4700.0, 69 to 6500.0, 85 to 1850.0, 110 to 6700.0, 131 to 10900.0, 149 to 4640.0), 90.0),
            real = 143,
            more = "The dashed part is not what you had or would have earned: it is what you own today at the prices of each past day. Real since Jul 2026.\n" +
                "Chainlink comes in on 16 Jan 2019 and Solana on 11 Aug 2020, their first days. Highest: 9,610 in Jun 2025. Deepest fall: 76%, from Oct 2021 to Dec 2022.",
        ) { i ->
            val m = 7 + i * 112 / 149
            "${months[m % 12]} ${2017 + m / 12}"
        },
    )
}
