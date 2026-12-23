package axiom.lite.app.ui

import java.util.Locale
import kotlin.random.Random

class Candle(val open: Double, val close: Double, val high: Double, val low: Double)

/** Made-up numbers, the same as in the prototype. No account of anybody. */
class Position(
    val id: String, val name: String, val by: String, val qty: Double, val entry: Double, val now: Double, val stop: Double?, val target: Double,
    val short: Boolean, val why: String, seed: Int, from: Double, at: Int, vol: Double,
) {
    val result: Double = (now - entry) * qty * (if (short) -1.0 else 1.0)
    val worth: Double = now * qty
    val candles: List<Candle>

    init {
        val close = bridge(seed, CANDLES + 1, listOf(0 to from, at to entry, CANDLES to now), vol)
        val r = Random(seed + 9)
        candles = List(CANDLES) { i ->
            val a = close[i]
            val b = close[i + 1]
            Candle(a, b, maxOf(a, b) + r.nextDouble() * vol * 0.28, minOf(a, b) - r.nextDouble() * vol * 0.28)
        }
    }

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

class Curve(val name: String, val words: String, val values: FloatArray, val labels: (Int) -> String)

object Sample {
    const val TOTAL = 5012.40
    const val START = 4973.76
    const val POINTS = 150

    val today: List<Pair<String, Double>> =
        listOf("Autopilot" to 34.50, "Evening ETH" to 9.20, "Carry" to 1.94, "BNB grid" to 1.65, "Fees" to -2.40, "By hand" to -6.25)

    val positions: List<Position> = listOf(
        Position(
            "BTC", "Bitcoin", "Autopilot", 0.018, 44210.0, 45180.0, 42600.0, 48900.0, false,
            "The trend turned up on the 12-hour chart, so Autopilot bought.", 5, 46300.0, 21, 620.0,
        ),
        Position(
            "ETH", "Ether", "Evening ETH", 0.21, 2948.57, 3004.1, null, 3037.0, false,
            "A DCA bot. It has no stop: when the price falls it buys the next step.", 8, 3052.0, 29, 44.0,
        ),
        Position(
            "LINK", "Chainlink", "Autopilot, short", 21.0, 14.62, 14.31, 15.40, 13.10, true,
            "Autopilot sold it short: it earns when the price falls.", 23, 14.2, 24, 0.33,
        ),
        Position(
            "SOL", "Solana", "By hand", 4.2, 102.10, 99.90, 95.0, 112.0, false,
            "You opened this trade yourself.", 31, 98.0, 32, 2.2,
        ),
    )

    private fun line(seed: Int, points: List<Pair<Int, Double>>, vol: Double): FloatArray {
        val d = bridge(seed, POINTS, points, vol)
        return FloatArray(POINTS) { d[it].toFloat() }
    }

    val curves: List<Curve> = listOf(
        Curve("Today", "today", line(12, listOf(0 to START, 50 to 4942.56, 108 to 4996.0, 149 to TOTAL), 6.0)) { i ->
            val min = i * 660 / 149
            String.format(Locale.US, "%02d:%02d", 3 + min / 60, min % 60)
        },
        Curve("Week", "in 7 days", line(77, listOf(0 to 4968.0, 70 to 4931.0, 149 to TOTAL), 9.0)) { i -> "${16 + i * 7 / 149} Dec" },
        Curve("Month", "in 30 days", line(41, listOf(0 to 4871.0, 40 to 4910.0, 90 to 4838.0, 149 to TOTAL), 14.0)) { i ->
            val d = 23 + i * 30 / 149
            if (d <= 30) "$d Nov" else "${d - 30} Dec"
        },
    )
}
