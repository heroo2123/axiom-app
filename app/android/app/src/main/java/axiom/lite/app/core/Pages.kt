package axiom.lite.app.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ==================================================================================== the parts a page is made of
class Share(val name: String, val value: Double, val words: String, val tone: String)
class Step(val price: Double, val amount: Double, val done: Boolean)
class Mark(val name: String, val price: Double, val kind: String)
class Band(val from: Int, val to: Int, val kind: String, val amount: Double)
class Month(val name: String, val put: Double, val took: Double)
class Spent(val done: Double, val of: Double, val left: String, val right: String)
/** [go]: the page it opens; [ask]: what it starts at once, as a button would (then the card comes, or its form). */
class Line(val title: String, val under: String, val value: String, val tone: String, val go: String, val bar: Spent?, val ask: List<String> = emptyList(), val about: String = "")
class Fact(val name: String, val words: String, val under: String, val tone: String)

sealed interface Drawing
/** [zero]: gains and losses from one common line. [whole]: what all of them are parts of; 0: they are only compared with each other. [calm]: no gain and no loss, so no green and no red; with [zero] the line stands in the middle. */
class Bars(val rows: List<Share>, val zero: Boolean, val whole: Double = 0.0, val calm: Boolean = false) : Drawing
class Ladder(val levels: List<Pair<Double, String>>, val now: Double?) : Drawing
class Steps(val steps: List<Step>, val marks: List<Mark>) : Drawing
class Stand(val from: Double, val to: Double, val now: Double?, val marks: List<Mark>) : Drawing
class Bands(val rows: List<Band>, val now: Double?) : Drawing
class Course(val points: List<Pair<Double, Double>>, val level: Mark?, val columns: List<Pair<Double, Double>>, val column: String) : Drawing
class Months(val rows: List<Month>) : Drawing
/** [shares]: what each row earned or lost, drawn as a bar under it. */
class Lines(val rows: List<Line>, val shares: List<Double> = emptyList()) : Drawing
class Facts(val rows: List<Fact>) : Drawing
class Answers(val rows: List<Pair<String, String>>) : Drawing

/** One thing that was said: by him ([mine]), by the agent or by Axiom, with who and when. */
class Said(val mine: Boolean, val who: String, val words: String)
class Talk(val rows: List<Said>) : Drawing

/** One picture with its sentence. [drawing] null: only words, or a kind of picture this version of the app does not know yet; its sentence is shown all the same. [more]: the long explanation behind "Read all". */
class Block(val title: String, val lead: String, val say: String, val about: String, val drawing: Drawing?, val more: String = "")

class Head(val caption: String, val value: Double?, val unit: String, val tone: String, val signed: Boolean, val chip: String)
class Page(val key: String, val title: String, val head: Head?, val blocks: List<Block>, val can: List<Can>, val chat: ChatPart? = null, val walk: Walk? = null)
/** One thing the search can find. [go] empty: the app cannot show it; [title] is then the command that does it in Telegram. */
class Found(val title: String, val under: String, val go: String, val words: String) {
    val all: String = "$title $under $words".lowercase()
}

/** One line of the menu: the page it opens, its name, and its sign. */
class Goal(val key: String, val name: String, val sign: String)

class Section(val name: String, val sign: String, val pages: List<Pair<String, String>>)

/**
 * The pages that are not Home: bots, pots, strategies, money, how things work. The server says which there are and what stands on them (axiomlite/app_pages.py); the app only
 * knows how to draw a few kinds of pictures. So a new page or a better sentence comes with a version of Axiom, without a new app. In memory only, gone when the app locks.
 */
object Pages {
    /** Null: this Axiom has no such pages (older than 2.23), or nothing has come yet. */
    var sections by mutableStateOf<List<Section>?>(null)
        private set
    val pages = mutableStateMapOf<String, Page>()

    /** What the menu holds between Home and what belongs to this phone. Empty: an older Axiom; then Money still has its page "More". */
    var menu by mutableStateOf<List<Pair<String, List<Goal>>>>(emptyList())
        private set

    /** Everything there is, by name (the page "find"). */
    var find by mutableStateOf<List<Found>>(emptyList())
        private set

    /** Why a page is not here, by its key. */
    val trouble = mutableStateMapOf<String, String>()

    /** Was here, and is not there any more: a bot he has stopped. Who stands on it is led back. */
    val ended = mutableStateMapOf<String, Boolean>()

    const val FIND = "find"
    private var marks: Map<String, String> = emptyMap()
    private var indexMark: String? = null
    private val have = HashMap<String, String?>()
    private var looks: Set<String> = emptySet()
    private val old = mutableStateMapOf<String, Boolean>()      // read before something was done, and not looked at again since
    private var made = false      // the made-up ones are in

    /** Something was done: every page that is here may show it as it was. */
    fun doubt() {
        pages.keys.forEach { old[it] = true }
    }

    /** The section Agent opens at the one chat (Axiom from 2.28 on). */
    val oneChat: Boolean get() = sections?.any { it.pages.firstOrNull()?.first == Chat.KEY } == true

    fun late(key: String): Boolean = old[key] == true

    fun clear() {
        old.clear()
        sections = null
        menu = emptyList()
        find = emptyList()
        pages.clear()
        trouble.clear()
        ended.clear()
        marks = emptyMap()
        indexMark = null
        have.clear()
        looks = emptySet()
        made = false
        Chat.clear()
    }

    /** The made-up pages, while no Axiom is connected: the same code on the server made them. */
    fun sample(c: Context) {
        if (made) return
        made = true
        Api.scope.launch {
            val raw = c.assets.open("pages.json").use { String(it.readBytes()) }
            val j = JSONObject(SampleDays.moved(raw))
            val g = readMenu(j.getJSONObject("index"))
            val s = readSections(j.getJSONObject("index"))
            val p = j.keys().asSequence().filter { it != "index" && it != FIND }.associateWith { readPage(j.getJSONObject(it)) }
            val f = readFind(j.getJSONObject(FIND))
            withContext(Dispatchers.Main) {
                if (made) {
                    sections = s
                    menu = g
                    pages.putAll(p)
                    find = f
                }
            }
        }
    }

    /** These pages are on the screen now: they are fetched if they are not here or have changed, and looked after while they are shown. */
    fun look(all: Set<String>) {
        val keys = all.filter { it.isNotEmpty() && !it.startsWith(":") }.toSet()      // (what begins with ":" is the app's own)
        if (made || keys == looks) return
        looks = keys
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        Api.scope.launch { refresh(base, secret) }
    }

    /** With every round of [Live]: what there is, then the pages he looks at. An older Axiom answers 404: then there are none. */
    suspend fun round(base: String, secret: String) {
        try {
            Api.news("$base/api/page/index", secret, indexMark)?.let { (j, mark) ->
                val s = readSections(j)
                val g = readMenu(j)
                val m = j.optJSONObject("marks")?.let { o -> o.keys().asSequence().associateWith { k -> o.optString(k) } }.orEmpty()
                withContext(Dispatchers.Main) {
                    if (Vault.secret == secret) {
                        sections = s
                        menu = g
                        marks = m
                        indexMark = mark
                    }
                }
            }
        } catch (e: Api.Refused) {
            if (e.code != 404) throw e
            withContext(Dispatchers.Main) {
                sections = null
                menu = emptyList()
            }
            return
        }
        refresh(base, secret, true)
    }

    private fun set(k: String, p: Page) {
        if (k == Chat.KEY) Chat.turned(pages[k], p)
        pages[k] = p
        ended.remove(k)
    }

    /** This one page as it is now, without waiting for the next round; silent when nothing comes. */
    suspend fun again(k: String) {
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        try {
            val had = have[k]?.let { "\"$it\"" }
            val (p, mark) = withContext(Dispatchers.IO) { Api.news("$base/api/page/$k", secret, had)?.let { (j, m) -> readPage(j) to m } } ?: return
            if (Vault.secret != secret) return
            set(k, p)
            trouble.remove(k)
            have[k] = mark?.trim('"')
            old.remove(k)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    /** [sure]: the marks came a moment ago, so a page that still has its mark is as things stand now. */
    private suspend fun refresh(base: String, secret: String, sure: Boolean = !Live.behind) {
        val (want, m, had) = withContext(Dispatchers.Main) { Triple(looks, marks, HashMap(have)) }
        for (k in want) {
            if (had[k] != null && had[k] == m[k]) {
                if (sure && old[k] == true) withContext(Dispatchers.Main) { old.remove(k) }
                continue
            }
            if (m.isNotEmpty() && k !in m) {      // a bot that has ended meanwhile
                withContext(Dispatchers.Main) {
                    if (pages.remove(k) != null) ended[k] = true
                    trouble[k] = "This is not there any more."
                }
                continue
            }
            try {
                val (j, mark) = Api.news("$base/api/page/$k", secret, null) ?: continue
                val p = if (k == FIND) null else readPage(j)
                val f = if (k == FIND) readFind(j) else null
                withContext(Dispatchers.Main) {
                    if (Vault.secret == secret) {
                        if (p != null) set(k, p)
                        if (f != null) find = f
                        trouble.remove(k)
                        have[k] = mark?.trim('"')
                        old.remove(k)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { if (pages[k] == null) trouble[k] = if ((e as? Api.Refused)?.code == 404) "This is not there any more." else Api.why(e, "Your server does not answer now. The app tries again by itself.") }
            }
        }
    }

    // ================================================================================ reading the answers
    /** What the menu names itself ("moved") stands no more in the pages of the bar. */
    private fun readSections(j: JSONObject): List<Section> {
        val moved = j.optJSONArray("moved")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty().toSet()
        return j.getJSONArray("sections").objects().map { s ->
            Section(s.str("name"), s.str("sign"), s.getJSONArray("pages").lists().map { it.getString(0) to it.getString(1) }.filter { it.first !in moved })
        }.filter { it.pages.isNotEmpty() }.take(3)
    }

    private fun readMenu(j: JSONObject): List<Pair<String, List<Goal>>> = j.optJSONArray("menu")?.lists().orEmpty().map { g ->
        g.getString(0) to g.getJSONArray(1).lists().map { Goal(it.getString(0), it.getString(1), it.getString(2)) }
    }.filter { it.second.isNotEmpty() }

    private fun readFind(j: JSONObject): List<Found> = j.getJSONArray("rows").objects().map { Found(it.str("title"), it.str("under"), it.str("go"), it.str("words")) }

    /** A page that is no part of the list: what he asked the research room. It came for his finger and is nowhere but on the screen. */
    fun page(j: JSONObject): Page = readPage(j)

    private fun readPage(j: JSONObject): Page {
        val h = j.optJSONObject("head")
        return Page(
            j.str("key"), j.str("title"),
            h?.let { Head(it.str("caption"), it.num("value"), it.str("unit"), it.str("tone"), it.optBoolean("signed"), it.str("chip")) },
            joined(blocks(j.getJSONArray("blocks"))),
            cans(j.optJSONArray("do")),
            if (j.has("say") || j.has("earlier")) runCatching { readChat(j) }.getOrNull() else null,
            j.optJSONObject("guide")?.let { g ->
                Walk(g.optJSONArray("names")?.lists().orEmpty().map { Triple(it.optString(0), it.optString(1), it.optString(2)) }, g.optInt("n", 1), g.str("back"), g.str("next"), g.str("say"), g.optBoolean("on"))
            },
        )
    }

    private fun readChat(j: JSONObject): ChatPart {
        val top = j.optJSONObject("top")
        val other = j.optJSONObject("other")?.takeIf { it.has("do") }
        return ChatPart(
            j.optJSONObject("say")?.let { Writes(it.str("hint"), it.optJSONArray("do").texts(), it.optBoolean("free")) }, j.optBoolean("wait"), j.str("by"),
            top?.let { Quiet(it.str("say"), it.str("words"), it.optJSONArray("do").texts(), it.str("go")) }, j.optJSONArray("tries").texts(),
            other?.let { Other(it.str("say"), it.optJSONArray("do").texts(), it.str("text")) }, j.optJSONArray("earlier").texts(),
        )
    }

    /** Results as bars and the same things again as rows right under them are one list: each row with its bar. */
    internal fun joined(all: List<Block>): List<Block> {
        val out = ArrayList<Block>()
        var i = 0
        while (i < all.size) {
            val b = all[i]
            val n = all.getOrNull(i + 1)
            val bars = b.drawing as? Bars
            val rows = (n?.drawing as? Lines)?.rows
            if (bars != null && bars.zero && !bars.calm && n != null && rows != null && n.title.isEmpty() && rows.map { it.title } == bars.rows.map { it.name }) {
                out += Block(b.title, b.lead, listOf(b.say, n.say).filter { it.isNotEmpty() }.joinToString(" "), b.about, Lines(rows, bars.rows.map { it.value }))
                i += 2
            } else {
                out += b
                i++
            }
        }
        return out
    }

    /** A few lines outside of a page: what Home names. */
    fun lines(a: JSONArray?): List<Line> = a?.objects().orEmpty().map { Line(it.str("title"), it.str("under"), it.str("value"), it.str("tone"), it.str("go"), null) }

    fun blocks(a: JSONArray): List<Block> = a.objects().map { b -> Block(b.str("title"), b.str("lead"), b.str("say"), b.str("about"), runCatching { drawing(b) }.getOrNull(), b.str("more")) }

    /** What can be done, as the server says it. An older Axiom says nothing: then there are no buttons. */
    fun cans(a: JSONArray?): List<Can> = a?.objects().orEmpty().map { o -> Can(o.str("words"), o.getJSONArray("do").let { d -> (0 until d.length()).map { d.getString(it) } }, o.str("tone") == "stop", o.str("under")) }

    private fun drawing(b: JSONObject): Drawing? = when (b.str("type")) {
        "bars" -> Bars(b.getJSONArray("rows").lists().map { Share(it.getString(0), it.number(1), it.getString(2), it.getString(3)) }, b.optBoolean("zero"), b.num("whole") ?: 0.0, b.optBoolean("calm"))
        "ladder" -> Ladder(b.getJSONArray("levels").lists().map { it.getDouble(0) to it.getString(1) }, b.num("now"))
        "steps" -> Steps(b.getJSONArray("steps").lists().map { Step(it.getDouble(0), it.getDouble(1), it.getBoolean(2)) }, b.getJSONArray("marks").lists().map { Mark(it.getString(0), it.getDouble(1), "") })
        "rail" -> Stand(b.getDouble("from"), b.getDouble("to"), b.num("now"), b.getJSONArray("marks").lists().map { Mark(it.getString(0), it.getDouble(1), it.getString(2)) })
        "bands" -> Bands(b.getJSONArray("rows").lists().map { Band(it.getInt(0), it.getInt(1), it.getString(2), it.number(3)) }, b.num("now"))
        "line" -> Course(
            b.getJSONArray("points").lists().map { it.getDouble(0) to it.getDouble(1) }, b.optJSONArray("level")?.let { Mark(it.getString(0), it.getDouble(1), "") },
            b.getJSONArray("columns").lists().map { it.getDouble(0) to it.getDouble(1) }, b.str("column"),
        )
        "columns" -> Months(b.getJSONArray("rows").lists().map { Month(it.getString(0), it.number(1), it.number(2)) })
        "rows" -> Lines(b.getJSONArray("rows").objects().map { r ->
            Line(r.str("title"), r.str("under"), r.str("value"), r.str("tone"), r.str("go"), r.optJSONArray("bar")?.let { Spent(it.number(0), it.number(1), it.getString(2), it.getString(3)) },
                r.optJSONArray("do")?.let { d -> (0 until d.length()).map { i -> d.getString(i) } }.orEmpty(), r.str("about"))
        })
        "facts" -> Facts(b.getJSONArray("rows").lists().map { Fact(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) })
        "answers" -> if (b.has("talk")) {
            val who = b.getJSONArray("talk")
            Talk(b.getJSONArray("rows").lists().mapIndexed { i, r -> Said(who.optString(i) == "you", r.getString(0), r.getString(1)) })
        } else Answers(b.getJSONArray("rows").lists().map { it.getString(0) to it.getString(1) })
        else -> null
    }

    private fun JSONArray?.texts(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONArray.lists(): List<JSONArray> = (0 until length()).mapNotNull { optJSONArray(it) }
    private fun JSONArray.number(i: Int): Double = if (isNull(i)) 0.0 else optDouble(i).takeIf { it.isFinite() } ?: 0.0
    private fun JSONObject.num(k: String): Double? = if (isNull(k)) null else optDouble(k).takeIf { it.isFinite() }
    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k)
}
