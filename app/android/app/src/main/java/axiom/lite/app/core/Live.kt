package axiom.lite.app.core

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import axiom.lite.app.ui.Candle
import axiom.lite.app.ui.Curve
import axiom.lite.app.ui.Position
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A line of a list: what, a few words, and perhaps a number. */
class Item(val title: String, val under: String, val value: Double? = null)

class Agent(val state: String, val words: String)

/** What stands on Home: everything the server said, ready to draw. */
class Home(
    val who: String, val real: Boolean, val label: String, val quote: String, val equity: Double, val paused: String, val positions: List<Position>, val bots: List<Item>,
    val messages: List<Item>, val agent: Agent?, val needs: Int, val at: Long, val zone: ZoneId, val marked: Set<String>, val dayBlocks: List<Int>,
    val app: Int, val parts: List<Pair<String, Double>>, val can: List<Can>, val canPos: Map<String, Pair<List<Can>, String>>,
    val next: List<Line>,
    /** false: there is no key yet, so no number is known; [safe] says why. */
    val known: Boolean, val safe: String, val setup: Waits?,
    /** Not real money yet, and this Axiom can start fresh. */
    val ground: Boolean,
    /** On how many markets Autopilot decides or a bot runs; 0: the server does not say it. */
    val markets: Int,
    /** The line directly under the whole account: what is owed and what is left after it. "" when nothing is owed, and from an Axiom before 2.29. */
    val under: String,
    /** What is owed now; null: nothing, or not known. */
    val owed: Double?,
    /** What could not be read: then the number is not the whole. */
    val gone: List<String>,
)

/** The first setup stands open at this step. */
class Waits(val step: String, val n: Int, val of: Int, val title: String, val say: String)

/**
 * The real numbers, read from one's own server while the app is open and unlocked, never in the background: a read there would be of no use to him. They are kept in
 * memory only and gone when the app locks.
 */
object Live {
    var home by mutableStateOf<Home?>(null)
        private set
    var lines by mutableStateOf<List<Curve>?>(null)
        private set

    /** "" while all is well; otherwise why the numbers are old. */
    var trouble by mutableStateOf("")
        private set

    /** No answer came at all. Otherwise [trouble] is something the server itself said. */
    var away by mutableStateOf(false)
        private set

    /** The server is there and is putting the first numbers together for this phone: right after connecting, and after its own start. */
    var reading by mutableStateOf(false)
        private set
    private var readingSince = 0L
    val candles = mutableStateMapOf<String, List<Candle>>()

    /** Something was done a moment ago, and what stands here is from before it. Until Home has come again, no button of it can be touched. */
    var behind by mutableStateOf(false)
        private set
    @Volatile private var soon = 0      // that many rounds more follow quickly: what was done can have an effect a few seconds later

    /** The last week as it was measured, every quarter of an hour: [time, the account, the same money in Bitcoin, what moved without being a result, how much of that is a loan, what is owed]. */
    var week by mutableStateOf<List<DoubleArray>>(emptyList())
        private set

    /** A page is on its way: new numbers wait until it has arrived, so that nothing is built anew during the movement. */
    @Volatile var moving = false

    private suspend fun calm() {
        for (i in 0 until 40) if (moving) delay(50) else return
    }

    private val one = Mutex()      // the server lets one request for prices in at a time
    private var job: Job? = null
    private var homeMark: String? = null
    private var lineMark: String? = null
    private val asked = HashMap<String, Long>()

    private const val HOME_MS = 15_000L
    private const val LINE_EVERY = 4
    private const val SOON_MS = 3_000L
    private const val READING_MS = 180_000L      // longer than that is no reading any more, and he is told

    /** After every act, and when its sheet closes: everything is read again now, not in the next round. [only]: nothing has happened since the last look, so the buttons stay. */
    fun again(only: Boolean = false) {
        if (!Store.connected) return
        if (!only) {
            behind = true
            soon = 2
            Pages.doubt()
        }
        stop()
        start()
    }

    fun start() {
        if (job?.isActive == true) return
        job = Api.scope.launch {
            var round = 0
            while (isActive) {
                val base = Store.base
                val secret = Vault.secret
                if (base == null || secret == null) break
                try {
                    Api.news("$base/api/home", secret, homeMark)?.let { (j, mark) ->
                        val h = home(j)
                        calm()
                        withContext(Dispatchers.Main) {
                            home = h
                            h.positions.take(5).forEach { if (candles[it.id] == null) want(it.id) }      // there before he opens the page
                        }
                        homeMark = mark
                    }
                    if (round % LINE_EVERY == 0 || lines == null) {
                        Api.news("$base/api/line", secret, lineMark)?.let { (j, mark) ->
                            val l = curves(j, home?.zone ?: ZoneId.systemDefault())
                            val w = j.getJSONObject("periods").getJSONObject("week").let { o ->
                                val steps = o.optJSONArray("steps")      // (from 2.29 on, and only when something moved or is owed)
                                points(o.optJSONArray("points")).mapIndexed { i, x -> x + (steps?.optJSONArray(i)?.let { s -> DoubleArray(3) { k -> s.optDouble(k, 0.0) } } ?: DoubleArray(3)) }
                            }
                            calm()
                            withContext(Dispatchers.Main) {
                                lines = l
                                week = w
                            }
                            lineMark = mark
                        }
                    }
                    Pages.round(base, secret)
                    withContext(Dispatchers.Main) {
                        trouble = ""
                        away = false
                        reading = false
                        readingSince = 0L
                        behind = false
                        if (home != null && Store.proof("real").first != true) Store.prove("real", true, "read from ${Store.text("axiom") ?: "your Axiom"}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val first = (e as? Api.Refused)?.code == 503 && (home == null || lines == null)
                    withContext(Dispatchers.Main) {
                        val now = SystemClock.elapsedRealtime()
                        if (first && readingSince == 0L) readingSince = now
                        reading = first && now - readingSince < READING_MS
                        away = e is IOException
                        trouble = if (reading) "" else if (away) "your server does not answer" else Api.why(e, "your server\u2019s answer could not be read")
                    }
                }
                round++
                delay(if (behind || reading || soon-- > 0) SOON_MS else HOME_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** Locked or disconnected: nothing of the account stays in memory. */
    fun clear() {
        stop()
        home = null
        lines = null
        homeMark = null
        lineMark = null
        trouble = ""
        away = false
        reading = false
        readingSince = 0L
        behind = false
        soon = 0
        candles.clear()
        asked.clear()
        week = emptyList()
        Charts.clear()
        Pages.clear()
        Acts.clear()
        Forms.close()
        Setup.clear()
        Guide.clear()
    }

    /** The last days of a coin in 4-hour candles, for its page. */
    fun want(coin: String) {
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        val now = System.currentTimeMillis()
        if (now - (asked[coin] ?: 0L) < 60_000) return
        asked[coin] = now
        Api.scope.launch {
            try {
                val size = 14_400L
                val block = now / 1000 / (size * 500)
                val list = ArrayList<Candle>()
                for (n in listOf(block - 1, block)) {
                    if (n == block - 1 && now / 1000 % (size * 500) / size >= Position.CANDLES) continue      // the block of now holds enough
                    val at = "$base/api/prices/$coin/4h/$n"
                    val c = one.withLock {
                        try {
                            Api.get(at, secret)
                        } catch (e: Api.Refused) {
                            if (e.code != 429) throw e
                            delay(2000)      // the full-screen chart was asking at that moment
                            Api.get(at, secret)
                        }
                    }.getJSONArray("c")
                    for (i in 0 until c.length()) c.getJSONArray(i).let { list += Candle(it.getDouble(1), it.getDouble(4), it.getDouble(2), it.getDouble(3)) }
                }
                calm()
                withContext(Dispatchers.Main) { if (Vault.secret == secret) candles[coin] = list.takeLast(Position.CANDLES) }      // (not after a lock)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { if (candles[coin] == null) candles[coin] = emptyList() }
            }
        }
    }

    // ================================================================================ reading the answers
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.num(k: String): Double? = if (isNull(k)) null else optDouble(k).takeIf { it.isFinite() }
    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k)

    private val names = mapOf(
        "BTC" to "Bitcoin", "ETH" to "Ether", "SOL" to "Solana", "LINK" to "Chainlink", "XRP" to "Ripple", "ADA" to "Cardano", "AVAX" to "Avalanche", "LTC" to "Litecoin",
        "DOT" to "Polkadot", "DOGE" to "Dogecoin", "NEAR" to "Near", "ATOM" to "Cosmos", "BCH" to "Bitcoin Cash", "TRX" to "Tron", "UNI" to "Uniswap",
    )

    private fun coin(symbol: String): String = listOf("USDT", "USDC").firstOrNull { symbol.endsWith(it) && symbol.length > it.length }?.let { symbol.dropLast(it.length) } ?: symbol

    private fun home(j: JSONObject): Home {
        val zone = try {
            ZoneId.of(j.str("tz"))
        } catch (_: Exception) {
            ZoneId.systemDefault()
        }
        val clock = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.US).withZone(zone)
        val bots = j.optJSONArray("bots").objects()
        val positions = j.optJSONArray("positions").objects().map { o ->
            val sym = o.str("symbol")
            val id = coin(sym)
            val qty = o.num("qty") ?: 0.0
            val now = o.num("mark") ?: 0.0
            val bot = bots.firstOrNull { it.str("symbol") == sym }
            Position(
                id, names[id] ?: id, o.str("kind") + if (qty < 0) ", short" else "", kotlin.math.abs(qty), o.num("entry") ?: now, now,
                bot?.num("stop")?.takeIf { it > 0 }, null, qty < 0, bot?.str("why").orEmpty(), o.num("pnl") ?: 0.0, emptyList(),
            )
        }.distinctBy { it.id }.sortedByDescending { it.worth }
        val watched = j.optJSONArray("markets").objects().filter { it.optBoolean("enabled") && !(it.isNull("exposure") && it.isNull("reason_text")) } + bots
        val held = positions.map { it.id }.toSet()
        val a = j.optJSONObject("agent")
        val who = listOf(j.str("account_name"), j.str("mode_label")).filter { it.isNotEmpty() }.joinToString(", ")
        return Home(
            j.str("axiom"), j.str("mode") == "live", who, j.str("quote").ifEmpty { "USDT" }, j.num("equity") ?: 0.0, j.str("pause_words"), positions,
            bots.filter { coin(it.str("symbol")) !in held || it.str("kind") == "grid" }.map { Item(it.str("name"), "${it.str("symbol")} \u00b7 ${it.str("status_word")}", it.num("realized")) },
            j.optJSONArray("feed").objects().takeLast(8).reversed().map { f -> Item(f.str("text").lineSequence().firstOrNull().orEmpty(), clock.format(Instant.ofEpochSecond(f.optLong("at")))) },
            a?.str("state")?.takeIf { it.isNotEmpty() && it != "OFF" }?.let { Agent(it, a.str("words")) },
            j.optJSONArray("waiting")?.length() ?: 0, j.optLong("at"), zone,
            j.optJSONArray("marked")?.let { m -> (0 until m.length()).map { m.getString(it) } }.orEmpty().toSet(), j.optJSONArray("days")?.let { d -> (0 until d.length()).map { d.getInt(it) } }.orEmpty(),
            j.optInt("app"),
            j.optJSONObject("whole")?.optJSONArray("parts")?.let { w -> (0 until w.length()).map { w.getJSONArray(it) }.map { it.getString(0) to it.getDouble(1) } }.orEmpty(),
            Pages.cans(j.optJSONObject("acts")?.optJSONArray("all")),
            j.optJSONObject("acts")?.optJSONObject("pos")?.let { o -> o.keys().asSequence().associate { k -> coin(k) to o.getJSONObject(k).let { Pages.cans(it.optJSONArray("do")) to it.str("note") } } }.orEmpty(),
            Pages.lines(j.optJSONArray("next")),
            j.num("equity") != null, j.str("safe"), j.optJSONObject("setup")?.let { Waits(it.str("step"), it.optInt("n", 1), it.optInt("of", 10), it.str("title"), it.str("say")) },
            j.has("setup") && j.str("mode") != "live", watched.map { it.str("symbol") }.filter { it.isNotEmpty() }.distinct().size,
            j.optJSONObject("whole")?.str("under").orEmpty(), j.optJSONObject("whole")?.num("loans")?.takeIf { it >= 0.5 },
            j.optJSONObject("whole")?.optJSONArray("missing")?.let { w -> (0 until w.length()).map { w.optString(it) } }.orEmpty(),
        )
    }

    /** Points at any times become a line of [Curve.POINTS] at even steps, so that one period can turn into another. */
    private fun even(t: LongArray, v: DoubleArray): FloatArray {
        val out = FloatArray(Curve.POINTS)
        val a = t.first()
        val b = t.last()
        var k = 0
        for (i in out.indices) {
            val at = a + (b - a) * i / (Curve.POINTS - 1)
            while (k < t.size - 2 && t[k + 1] <= at) k++
            val w = (t[k + 1] - t[k]).coerceAtLeast(1)
            out[i] = (v[k] + (v[k + 1] - v[k]) * ((at - t[k]).toDouble() / w).coerceIn(0.0, 1.0)).toFloat()
        }
        out[Curve.POINTS - 1] = v.last().toFloat()
        return out
    }

    private fun points(a: JSONArray?): List<DoubleArray> = if (a == null) emptyList() else (0 until a.length()).map { i -> a.getJSONArray(i).let { doubleArrayOf(it.getDouble(0), it.getDouble(1), it.getDouble(2)) } }

    private fun curves(j: JSONObject, zone: ZoneId): List<Curve> {
        val p = j.getJSONObject("periods")
        fun one(name: String, words: String, pts: List<DoubleArray>, pattern: String, o: JSONObject, real: Long?, more: String): Curve {
            val f = DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(zone)
            if (pts.size < 2) return Curve(name, "", Curve.FLAT, Curve.FLAT, 0, "", empty = o.str("words").ifEmpty { "Not enough measured yet." }) { "" }
            val t = LongArray(pts.size) { pts[it][0].toLong() }
            val a = t.first()
            val b = t.last()
            val first = if (real == null || real <= a) 0 else ((real - a) * (Curve.POINTS - 1) / (b - a).coerceAtLeast(1)).toInt().coerceIn(1, Curve.POINTS - 1)
            return Curve(
                name, words, even(t, DoubleArray(pts.size) { pts[it][1] }), even(t, DoubleArray(pts.size) { pts[it][2] }), first, more, o.num("moved") ?: 0.0, "",
                owed = o.num("owed") ?: 0.0,
            ) { i -> f.format(Instant.ofEpochSecond(a + (b - a) * i / (Curve.POINTS - 1))) }
        }
        val all = p.getJSONObject("all")
        val day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US).withZone(zone)
        val month = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US).withZone(zone)
        val since = if (all.isNull("real_since")) null else all.getLong("real_since")
        val old = points(all.optJSONArray("what_if"))
        val more = buildList {
            if (old.isNotEmpty()) add(all.str("note"))
            if (since != null && old.isNotEmpty()) add("Measured since ${day.format(Instant.ofEpochSecond(since))}.")
            all.optJSONArray("entered")?.let { e ->
                val l = (0 until e.length()).map { i -> e.getJSONArray(i).let { "${it.getString(0)} on ${day.format(Instant.ofEpochSecond(it.getLong(1)))}" } }
                if (l.isNotEmpty()) add("Came in on their first day: " + l.take(6).joinToString(", ") + if (l.size > 6) " and ${l.size - 6} more." else ".")
            }
            all.optJSONArray("left_out")?.let { e -> if (e.length() > 0) add("Left out, no price: " + (0 until minOf(e.length(), 8)).joinToString(", ") { e.getString(it) } + ".") }
            all.optJSONObject("fall")?.let { f ->
                add("Deepest fall: ${f.optDouble("pct").toInt()}%, from ${month.format(Instant.ofEpochSecond(f.getLong("from")))} to ${month.format(Instant.ofEpochSecond(f.getLong("to")))}.")
            }
        }.joinToString("\n")
        val pts = old + points(all.optJSONArray("real"))
        val start = pts.firstOrNull()?.let { month.format(Instant.ofEpochSecond(it[0].toLong())) }.orEmpty()
        return listOf(
            one("Today", "today", points(p.getJSONObject("today").optJSONArray("points")), "HH:mm", p.getJSONObject("today"), null, ""),
            one("Week", "in 7 days", points(p.getJSONObject("week").optJSONArray("points")), "d MMM, HH:mm", p.getJSONObject("week"), null, ""),
            one("Month", "in 30 days", points(p.getJSONObject("month").optJSONArray("points")), "d MMM", p.getJSONObject("month"), null, ""),
            one("All time", "more than in $start", pts, "MMM yyyy", all, if (old.isEmpty()) null else since, more),
        )
    }
}
