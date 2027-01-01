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
import org.json.JSONArray
import org.json.JSONObject

/** Where his words go. [free]: the server takes them without a card, because they are a question to Axiom and change nothing. Only the server decides that, once more at the moment they arrive. */
class Writes(val hint: String, val ask: List<String>, val free: Boolean)

/** The quiet line at the top: who answers, and the one thing that can be done about it: [go] a page, or [ask] what is started. */
class Quiet(val say: String, val words: String, val ask: List<String>, val go: String)

/** The same words for Axiom, below an answer of an agent that sees only its own money. */
class Other(val say: String, val ask: List<String>, val text: String)

/** What the chat has beside a page. [field] null: only what was said earlier. [by]: from whom an answer is awaited while [wait]. */
class ChatPart(val field: Writes?, val wait: Boolean, val by: String, val top: Quiet?, val tries: List<String>, val other: Other?, val earlier: List<String>)

/**
 * The one chat. What was said stands on the server's page "talk"; here is only what is not there yet: his words of this moment, and what he looked up from earlier. In memory only, gone when the app locks.
 * He never chooses whom he writes to: the page says whether his words need his finger, and the server answers "finger" when that changed meanwhile; then the card comes.
 */
object Chat {
    const val KEY = "talk"

    /** What words for the agent are for the server: a command, with a card. */
    val AGENT = listOf("cmd", "agent")
    private const val SOON = 400L
    private const val EVERY = 2_500L
    private const val ROUNDS = 60      // two and a half minutes: longer than the server's AI may take

    /** His words that the page does not have yet. */
    var sent by mutableStateOf<String?>(null)
        private set

    /** Whether they went to the agent, for "is answering". */
    var toAgent by mutableStateOf(false)
        private set

    /** Why nothing came of it, in one sentence. */
    var note by mutableStateOf("")
        private set

    /** Words that were not taken: they go back into the field. */
    var back by mutableStateOf("")
        private set

    /** Words that were taken after his finger: they leave the field. */
    var gone by mutableStateOf("")
        private set

    /** What he looked up from before the page begins, the oldest first, and how there is more of it (null: as the page says). */
    var older by mutableStateOf<List<Said>>(emptyList())
        private set
    var more by mutableStateOf<List<String>?>(null)
        private set
    var reading by mutableStateOf(false)
        private set

    /** Something came in over what he reads: the place he is at stays. Used up by the page. */
    var above = false

    /** "Write to it" was touched somewhere: the app goes to the field. */
    var wish by mutableIntStateOf(0)
        private set
    var focus by mutableStateOf(false)

    private var last = ""
    private var job: Job? = null
    private var look: Job? = null

    fun clear() {
        job?.cancel()
        look?.cancel()
        job = null
        look = null
        sent = null
        toAgent = false
        note = ""
        back = ""
        gone = ""
        older = emptyList()
        more = null
        reading = false
        above = false
        focus = false
    }

    fun write() {
        focus = true
        wish++
    }

    fun taken() {
        back = ""
        gone = ""
    }

    /** One line, to know it again: who and when, and the words. */
    private fun mark(r: Said?) = if (r == null) "" else r.who + "|" + r.words
    private fun rows(p: Page?): List<Said> = p?.blocks?.firstNotNullOfOrNull { it.drawing as? Talk }?.rows.orEmpty()

    private fun newest(p: Page?) = mark(rows(p).lastOrNull { it.mine })

    /** A newer page is here. His words are on it now, and what it no longer holds stays with what he looked up. */
    fun turned(was: Page?, now: Page) {
        val a = rows(was)
        val b = rows(now)
        if (sent != null && newest(now) != last) sent = null
        if (note.isNotEmpty() && mark(b.lastOrNull()) != mark(a.lastOrNull())) note = ""
        if (older.isEmpty() || b.isEmpty()) return
        val i = a.indexOfFirst { mark(it) == mark(b[0]) }
        if (i > 0) older = older + a.take(i)
    }

    /** Is an answer awaited? Then the page is looked at again and again ([follow]). */
    fun waits(p: Page?): Boolean = sent != null || p?.chat?.wait == true

    /** False: not now, the words stay in the field. */
    fun send(text: String, ask: List<String>, free: Boolean): Boolean {
        val words = text.trim()
        if (words.isEmpty() || job?.isActive == true || sent != null) return false
        val with = mapOf("words" to words)
        note = ""
        last = newest(Pages.pages[KEY])
        val base = Store.base
        val secret = Vault.secret
        if (!free || base == null || secret == null) {
            Acts.begin(ask, with)
            return false
        }
        toAgent = false
        sent = words
        job = Api.scope.launch(Dispatchers.Main) {
            try {
                val n = post(base, secret, ask, with)
                for (i in 0 until 160) {
                    val j = asked(base, secret, n)
                    when (j?.optString("state") ?: "making") {
                        "making", "running" -> delay(SOON)
                        "read" -> {
                            Pages.again(KEY)
                            sent = null      // (it stands on the page: the server wrote it down before it said so)
                            return@launch
                        }
                        "finger", "card" -> {      // an agent answers now, or Axiom does not know this network: his finger first
                            sent = null
                            give(words, ask)
                            Acts.begin(if (j?.optString("state") == "finger") AGENT else ask, with)
                            return@launch
                        }
                        else -> return@launch no(words, ask, j?.optString("words").orEmpty())
                    }
                }
                no(words, ask, "Axiom was busy. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                no(words, ask, Api.why(e, "Your server did not answer. I do not know whether your words arrived: see whether they stand here before you send them again."))
            }
        }
        return true
    }

    /** His finger sent them: they leave the field and stand here until the page has them. */
    fun passed(words: String, agent: Boolean) {
        if (words.isBlank()) return
        note = ""
        gone = words
        if (newest(Pages.pages[KEY]) != last) return      // (the page was quicker)
        toAgent = agent
        sent = words
    }

    /** Back into the field. What came from a touch ("Ask about the whole account instead") never stood there. */
    private fun give(words: String, ask: List<String>) {
        if ("whole" !in ask) back = words
    }

    private fun no(words: String, ask: List<String>, why: String) {
        sent = null
        give(words, ask)
        note = why.ifEmpty { "That did not work. Try again." }
    }

    /** While an answer is awaited and he looks at the chat. */
    suspend fun follow() {
        for (i in 0 until ROUNDS) {
            delay(EVERY)
            Pages.again(KEY)
            if (!waits(Pages.pages[KEY])) break
        }
        if (job?.isActive == true || rows(Pages.pages[KEY]).lastOrNull()?.mine != true && sent == null) return      // the answer is there, or why there is none
        sent = null
        if (note.isEmpty()) note = "It takes longer than usual. The answer comes here as soon as it is ready."
    }

    /** What was said before that. */
    fun earlier(ask: List<String>) {
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        if (look?.isActive == true) return
        reading = true
        look = Api.scope.launch(Dispatchers.Main) {
            try {
                val n = post(base, secret, ask, emptyMap())
                for (i in 0 until 160) {
                    val j = asked(base, secret, n)
                    val state = j?.optString("state") ?: "making"
                    if (state == "making") {
                        delay(SOON)
                        continue
                    }
                    val p = j?.optJSONObject("page")?.let { Pages.page(it) }
                    if (state != "read" || p == null) {
                        note = j?.optString("words").orEmpty().ifEmpty { "That could not be read. Try again." }
                        break
                    }
                    above = true
                    older = rows(p) + older
                    more = p.chat?.earlier.orEmpty()
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                note = Api.why(e, "Your server did not answer, so the earlier words are not here. Try again.")
            } finally {
                reading = false
            }
        }
    }

    private suspend fun post(base: String, secret: String, ask: List<String>, with: Map<String, String>): String =
        withContext(Dispatchers.IO) { Api.post("$base/api/ask", JSONObject().put("do", JSONArray(ask)).put("set", JSONObject(with)), secret) }.getString("n")

    /** Null: no answer this time, it is asked for again. */
    private suspend fun asked(base: String, secret: String, n: String): JSONObject? = try {
        withContext(Dispatchers.IO) { Api.get("$base/api/asked/$n", secret) }
    } catch (_: java.io.IOException) {
        null
    }
}
