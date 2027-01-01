package axiom.lite.app.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** One candle; [t] = its beginning, in seconds. */
class Bar(val t: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)

/** One day of the balance. [moved]: came in or went out without being a gain. [btc], [eth], [sol]: the day's closes, 0 = none. */
class Day(
    val t: Long, val value: Double, val moved: Double, val measured: Boolean, val btc: Double, val eth: Double, val sol: Double,
    /** How much of [moved] is more (+) or less (-) of a loan, and what is owed that day; both 0 from an Axiom before 2.29. */
    val borrowed: Double = 0.0, val owed: Double = 0.0,
)

/** One buy (+) or sell (-). */
class Trade(val t: Long, val qty: Double, val price: Double, val who: String)

class Size(val name: String, val id: String, val s: Long)

/**
 * What the full-screen charts show, fetched in pieces while he drags. A block of the past never changes, so it is asked for once; the server lets one request in at a time, so
 * the pieces come one after the other, the one he looks at first. In memory only, and gone when the app locks.
 */
object Charts {
    val sizes = listOf(Size("15m", "15m", 900), Size("1h", "1h", 3600), Size("4h", "4h", 14_400), Size("1D", "1d", 86_400), Size("1W", "1w", 604_800))
    private const val BLOCK = 500L
    private const val MONDAY = 4 * 86_400L      // Binance's weeks begin on a Monday, 1970 on a Thursday
    private const val BACK = 200L

    /** Goes up when something new has come: the picture is drawn again. */
    var news by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var trouble by mutableStateOf("")
        private set

    private val blocks = ConcurrentHashMap<String, List<Bar>>()
    private val at = ConcurrentHashMap<String, Long>()
    private val trades = ConcurrentHashMap<String, List<Trade>>()
    private val dayBlocks = ConcurrentHashMap<Int, List<Day>>()

    @Volatile
    private var want: List<Pair<String, suspend () -> Unit>> = emptyList()
    private var job: Job? = null

    private fun begins(s: Size) = if (s.id == "1w") MONDAY else 0L
    private fun block(s: Size, t: Long) = Math.floorDiv(t - begins(s), s.s * BLOCK)
    private fun now() = System.currentTimeMillis() / 1000

    fun clear() {
        job?.cancel()
        job = null
        want = emptyList()
        blocks.clear()
        at.clear()
        trades.clear()
        dayBlocks.clear()
        loading = false
        trouble = ""
        news++
    }

    /** The candles between two moments that are here already, in order. */
    fun bars(coin: String, s: Size, from: Long, to: Long): List<Bar> {
        val out = ArrayList<Bar>()
        for (n in block(s, from)..block(s, min(to, now()))) blocks["$coin/${s.id}/$n"]?.let { l -> for (b in l) if (b.t + s.s >= from && b.t <= to) out += b }
        return out
    }

    fun trades(coin: String): List<Trade> = trades[coin] ?: emptyList()
    fun days(): List<Day> = dayBlocks.keys.sorted().flatMap { dayBlocks[it] ?: emptyList() }

    /** Asks for what is not here yet, the part he looks at first and then one block before it. */
    fun need(coin: String, s: Size, from: Long, to: Long) {
        if (!Store.connected) {
            made(coin, s, from, to)
            return
        }
        val last = block(s, now())
        val a = max(block(s, from), last - BACK)
        val b = min(block(s, to), last)
        val list = ((a..b).reversed() + (a - 1)).filter { it in (last - BACK)..last }.map { n -> "$coin/${s.id}/$n" to n }
            .filter { (k, n) -> blocks[k] == null || n == last && System.currentTimeMillis() - (at[k] ?: 0L) > 25_000 }
        ask(list.map { (k, n) -> k to suspend { fetch(coin, s, n, k) } })
    }

    fun needTrades(coin: String) {
        if (!Store.connected || trades[coin] != null || Live.home?.marked?.contains(coin) != true) return
        Api.scope.launch {
            try {
                val a = Api.get("${Store.base}/api/marks/$coin", Vault.secret).getJSONArray("marks")
                trades[coin] = (0 until a.length()).map { i -> a.getJSONArray(i).let { Trade(it.getLong(0), it.getDouble(1), it.getDouble(2), it.getString(3)) } }
                withContext(Dispatchers.Main) { news++ }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // the chart stands without them
            }
        }
    }

    fun needDays() {
        if (!Store.connected) return
        val list = Live.home?.dayBlocks.orEmpty().sortedDescending()
        ask(list.filter { dayBlocks[it] == null || it == list.first() && System.currentTimeMillis() - (at["days/$it"] ?: 0L) > 600_000 }.map { n -> "days/$n" to suspend { fetchDays(n) } })
    }

    private fun ask(list: List<Pair<String, suspend () -> Unit>>) {
        want = list
        if (list.isEmpty() || job?.isActive == true) return
        loading = true
        job = Api.scope.launch {
            val failed = HashMap<String, Int>()
            while (true) {
                val next = want.firstOrNull { (failed[it.first] ?: 0) < 4 } ?: break
                try {
                    next.second()
                    want = want.filter { it.first != next.first }
                    withContext(Dispatchers.Main) {
                        trouble = ""
                        news++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed[next.first] = (failed[next.first] ?: 0) + 1
                    if ((failed[next.first] ?: 0) >= 4) withContext(Dispatchers.Main) { trouble = Api.why(e, "Your server does not answer now") }
                    delay(if ((e as? Api.Refused)?.code == 429) 1500L else 800L)
                }
            }
            withContext(Dispatchers.Main) { loading = false }
        }
    }

    private fun fetch(coin: String, s: Size, n: Long, key: String) {
        val base = Store.base ?: error("not connected")
        val j = try {
            Api.get("$base/api/prices/$coin/${s.id}/$n", Vault.secret)
        } catch (e: Api.Refused) {
            if (e.code != 404) throw e
            blocks[key] = emptyList()
            return
        }
        val start = j.getLong("start")
        val step = j.getLong("step")
        val c = j.getJSONArray("c")
        blocks[key] = (0 until c.length()).map { i -> c.getJSONArray(i).let { Bar(start + it.getLong(0) * step, it.getDouble(1), it.getDouble(2), it.getDouble(3), it.getDouble(4), it.getDouble(5)) } }
        at[key] = System.currentTimeMillis()
    }

    private fun fetchDays(n: Int) {
        val base = Store.base ?: error("not connected")
        val a = Api.get("$base/api/days/$n", Vault.secret).getJSONArray("days")
        dayBlocks[n] = (0 until a.length()).map { i ->
            a.getJSONArray(i).let { d ->
                fun x(k: Int) = if (d.isNull(k)) 0.0 else d.getDouble(k)
                Day(d.getLong(0) * 86_400, d.getDouble(1), d.getDouble(2), d.getInt(3) == 1, x(4), x(5), x(6), x(7), x(8))
            }
        }
        at["days/$n"] = System.currentTimeMillis()
    }

    // ================================================================================ made-up prices, while no Axiom is connected
    private val waves = listOf(2160.0 to 0.55, 720.0 to 0.3, 200.0 to 0.16, 60.0 to 0.075, 18.0 to 0.04, 5.0 to 0.02, 1.3 to 0.009)

    private fun noise(n: Long, seed: Int): Double {
        var a = (n xor 0x9e3779b9L) * 0x85ebca6bL + seed * 0xc2b2ae35L
        a = a xor (a ushr 15)
        a *= 0x2c1b3c6dL
        a = a xor (a ushr 12)
        return (a and 0xffffffL).toDouble() / 0xffffff - 0.5
    }

    private fun wave(t: Double, seed: Int): Double = waves.withIndex().sumOf { (i, w) ->
        val x = t / 3600 / w.first
        val n = floor(x)
        val u = x - n
        val e = u * u * (3 - 2 * u)
        w.second * (noise(n.toLong(), seed * 31 + i) * (1 - e) + noise(n.toLong() + 1, seed * 31 + i) * e)
    }

    /** A made-up line that goes exactly through [knots] (days ago, value) and moves a little between them, more where they are far apart. */
    private class Road(knots: List<Pair<Double, Double>>, private val seed: Int, private val last: Double) {
        private val at = DoubleArray(knots.size) { -knots[it].first }      // (rising: the oldest first)
        private val v = DoubleArray(knots.size) { ln(knots[it].second) }
        private val w = DoubleArray(knots.size) { wave(last + at[it] * DAY, seed) }

        fun value(t: Double): Double {
            val d = ((t - last) / DAY).coerceIn(at.first(), at.last())
            val i = at.binarySearch(d).let { if (it < 0) -it - 2 else it }.coerceIn(0, at.size - 2)
            val u = (d - at[i]) / (at[i + 1] - at[i])
            return exp(v[i] + (v[i + 1] - v[i]) * u + (wave(last + d * DAY, seed) - w[i] - (w[i + 1] - w[i]) * u) * (if (at[i + 1] - at[i] > 1.5) 0.35 else 0.5))
        }
    }

    private const val DAY = 86_400.0
    private const val SOLANA = 1_597_104_000L      // 11 Aug 2020: its first day
    private val roads = ConcurrentHashMap<String, Road>()

    /** The prices of the made-up account (SampleNumbers); before its first measured day every coin goes as Bitcoin went. */
    private fun road(coin: String): Road = roads.getOrPut(coin) {
        val days = SampleNumbers.closes[coin] ?: doubleArrayOf(10.0, 10.0)
        val k = days.last() / SampleNumbers.closes.getValue("BTC").last()
        Road(SampleNumbers.past.map { (d, _, b) -> d.toDouble() to b * k } + days.indices.reversed().map { it.toDouble() to days[it] }, coin.sumOf { it.code }, now().toDouble())
    }

    private fun candle(coin: String, s: Size, t: Long, last: Long): Bar {
        val r = road(coin)
        val p = (0..6).map { r.value(min(last.toDouble(), t + s.s * it / 6.0)) }
        return Bar(t, p.first(), p.max(), p.min(), p.last(), 1 + noise(t / 900, 77))
    }

    private fun made(coin: String, s: Size, from: Long, to: Long) {
        val last = now()
        var new = false
        for (n in block(s, from) - 1..block(s, min(to, last))) {
            val key = "$coin/${s.id}/$n"
            if (blocks[key] != null) continue
            val start = begins(s) + n * BLOCK * s.s
            blocks[key] = (0 until BLOCK).map { start + it * s.s }.filter { it <= last }.map { candle(coin, s, it, last) }
            new = true
        }
        if (new) news++
    }

    /** The last [n] made-up candles of 4 hours: the same that the full screen shows. */
    fun sampleBars(coin: String, n: Int): List<Bar> {
        val s = sizes.first { it.id == "4h" }
        val last = now()
        return (n - 1 downTo 0).map { candle(coin, s, (last / s.s - it) * s.s, last) }
    }

    /** Every day of the made-up account: measured from [SampleNumbers.REAL] days ago on, before that what today's coins were worth. */
    fun sampleDays(): List<Day> {
        val today = now() / 86_400 * 86_400
        val real = SampleNumbers.REAL
        val past = SampleNumbers.past
        val old = Road(past.map { (d, v, _) -> d.toDouble() to v }, 217, today.toDouble())
        val before = past.last().second
        return (past.first().first downTo 0).map { i ->
            val t = today - i * 86_400L
            fun close(coin: String) = SampleNumbers.closes.getValue(coin).let { if (i < it.size) it[i] else road(coin).value(now() - i * DAY) }
            val moved = if (i == real) SampleNumbers.worth[i] - before else SampleNumbers.moved[i] ?: 0.0      // (the first measured day begins with what was really there)
            Day(t, if (i <= real) SampleNumbers.worth[i] else old.value(t.toDouble()), moved, i <= real, close("BTC"), close("ETH"), if (t < SOLANA) 0.0 else close("SOL"), owed = if (i <= real) SampleNumbers.LOANS else 0.0)
        }
    }
}
