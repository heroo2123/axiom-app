package axiom.lite.app.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import java.util.TimeZone

/** One thing that can be switched on in the setup of an Axiom before 2.29. [why]: why it cannot be, or "". */
class Group(val id: String, val say: String, val facts: List<Fact>, val why: String, val on: Boolean)

/** All he has, in one bar: the [parts] add up to [value]. [lines]: what he owes and what is left after it, never a piece of the bar. [said]: so many blocks of the step say the same again. */
class Whole(val name: String, val value: String, val parts: List<Pair<String, Double>>, val lines: List<Fact>, val said: Int)

/** What is done somewhere else: on a page of the app ([go]), or in Telegram. */
class Way(val words: String, val under: String, val go: String, val done: Boolean)

/** One step, as the server made it: title, words, questions, picture. Nothing in it was worked out on the phone. */
class SetupStep(
    val step: String, val n: Int, val say: String, val f: Form, val groups: List<Group>, val ways: List<Way>, val names: List<Triple<String, String, String>>, val back: String, val next: String,
    /** The words of the short way to the last step, or "": there is none here. */
    val skip: String = "",
    val whole: Whole? = null,
    /** At its end nothing trades, and the guided start is the way on (Axiom from 2.29 on). */
    val guide: Boolean = false,
) {
    /** The answers of this very step, as they stand on the screen. */
    val own: Map<String, String> get() = f.fields.associate { it.key to (f.chosen[it.key] ?: it.value) }
}

/**
 * The first setup. The server holds the answers, the order and all words; the app shows the step that is open there, so he can close the app, change the phone or go on in Telegram.
 * Only the answers of the step on the screen are sent: what was answered elsewhere meanwhile is never overwritten by something old.
 */
object Setup {
    /** It lies over everything. */
    var open by mutableStateOf(false)
        private set

    /** The step on the screen. The steps he has seen stay in [steps], so that one can leave while the next comes. */
    var at by mutableStateOf("")
        private set
    val steps = mutableStateMapOf<String, SetupStep>()
    var trouble by mutableStateOf("")
        private set

    /** What he chose is newer than what is shown. */
    var behind by mutableStateOf(false)
        private set

    /** His answers are being written down. */
    var keeping by mutableStateOf(false)
        private set

    /** Axiom is on: the server's words about what stands now. Null: not yet. */
    var on by mutableStateOf<String?>(null)
        private set

    /** He looks at it with made-up numbers. */
    var sample by mutableStateOf(false)
        private set

    val now: SetupStep? get() = steps[at]

    /** After its end he may go on to the guided start. */
    val guide: Boolean get() = now?.guide == true

    /** It is over and Axiom only watches. */
    val calm: Boolean get() = guide || "only watch" in on.orEmpty()

    private var left = false                                               // he went away from it himself: it does not come over him again until he opens it
    private var chosen: Map<String, String> = emptyMap()                  // of this step only, and empty until he touches something
    private val drafts = HashMap<String, Map<String, String>>()           // chosen but not yet "Next": still there when he comes back to the step
    private val kept = HashSet<String>()                                   // the steps the server has answers of
    private var first: Map<String, String> = emptyMap()                   // how the step stood when it came
    private var placed = false                                             // the phone has said once where it is
    private var asked = 0
    private var job: Job? = null
    private var last = ""
    private var made: JSONObject? = null                                   // the made-up steps
    private var shut = false                                               // made up: the key is not entered yet

    val START = listOf("setup", "start")
    val FRESH = listOf("setup", "fresh")

    fun clear() {
        job?.cancel()
        job = null
        open = false
        steps.clear()
        at = ""
        trouble = ""
        behind = false
        keeping = false
        on = null
        sample = false
        left = false
        chosen = emptyMap()
        drafts.clear()
        kept.clear()
        first = emptyMap()
        placed = false
        last = ""
        made = null
    }

    /** With every look at Home: is a setup open, and at which step? */
    fun meet(w: Waits?) {
        if (sample) return
        if (w == null) {
            if (open && on == null && now != null && Acts.step == Acts.Step.REST && !keeping) again()      // finished somewhere else? The server says it
            return
        }
        if (open || left || on != null) return
        if (Acts.step == Acts.Step.END && Acts.wanted == FRESH) Acts.close()
        open(w)
    }

    fun open(w: Waits) {
        left = false
        on = null
        open = true
        reach = w.n
        go(w.step)
    }

    private var reach = 1

    /** Later. Nothing is lost: the answers lie on the server. */
    fun leave() {
        if (sample) return clear()
        left = true
        open = false
        Live.again()      // Home names the step that waits
        job?.cancel()
        job = null
        keeping = false
        behind = false
    }

    /** From "Axiom is on" to his account. */
    fun finish() {
        clear()
        Live.again()
    }

    // ================================================================================ from step to step
    fun go(step: String) {
        if (step.isEmpty()) return
        now?.let { if (chosen.isNotEmpty()) drafts[it.step] = chosen }
        chosen = drafts[step].orEmpty()
        wanted = step
        fresh = true
        trouble = ""
        ask()
    }

    private var wanted = ""      // the step that is asked for; it is shown when it has come
    private var fresh = false

    fun set(key: String, value: String) {
        val s = now ?: return
        val had = if (chosen.isEmpty()) s.own else chosen
        chosen = when {
            // another level brings its own two numbers. The server gives them only when it is sent the numbers it holds, or none
            s.step == "limits" && key == "limits" -> (if ("limits" in kept) first else emptyMap()) + (key to value)
            else -> had + (key to value)
        }
        trouble = ""
        ask()
    }

    fun again() = ask(quiet = true)

    /** "Next": the answers of this step are written down, and only then the next one comes. */
    fun next() {
        val s = now ?: return
        if (keeping || behind || s.f.why.isNotEmpty() || s.next.isEmpty()) return
        if (sample) return go(s.next)
        write(listOf("setup", "keep", s.step), s.own) {
            kept += s.step
            drafts.remove(s.step)
            chosen = emptyMap()
            reach = maxOf(reach, s.n + 1)
            go(s.next)
        }
    }

    /** "Skip to the end": straight to the last step. What he chose here and did not send is put aside; the rest stands as he answered it, or as it is proposed. */
    fun skip() {
        val s = now ?: return
        if (keeping || s.skip.isEmpty()) return
        val past = {
            drafts.clear()
            chosen = emptyMap()
            reach = maxOf(reach, s.names.size)
            go("summary")
        }
        if (sample) return past()
        write(listOf("setup", "skip"), emptyMap(), past)
    }

    /** Something is written down on the server, which starts nothing; and only when it says so, [then]. */
    private fun write(ask: List<String>, own: Map<String, String>, then: () -> Unit) {
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        keeping = true
        trouble = ""
        job?.cancel()
        job = Api.scope.launch(Dispatchers.Main) {
            var ok = false
            try {
                val body = JSONObject().put("do", JSONArray(ask)).put("set", JSONObject(own))
                val n = withContext(Dispatchers.IO) { Api.post("$base/api/ask", body, secret) }.getString("n")
                for (i in 0 until 100) {
                    val j = withContext(Dispatchers.IO) { Api.get("$base/api/asked/$n", secret) }
                    val state = j.optString("state")
                    if (state == "making") {
                        delay(250)
                        continue
                    }
                    ok = state == "read"
                    if (!ok) trouble = j.optString("words").ifEmpty { "It was not written down. Try again." }
                    break
                }
                if (!ok && trouble.isEmpty()) trouble = "Axiom was busy. Try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                trouble = Api.why(e, "Your server did not answer, so this may not be written down. It starts nothing: touch it once more.")
            } finally {
                keeping = false
                job = null
            }
            if (ok) {
                then()
            } else {
                fault = trouble
                ask(quiet = true)
            }
        }
    }

    private var fault = ""      // why the last "Next" was refused: it stays while the step is read anew

    /** How the yes at the end came out. Only what the server says counts: still open, or finished. */
    fun ended() {
        if (!open || sample) return
        if (Acts.wanted == START && Acts.step == Acts.Step.END) {
            last = Acts.words
            if (Acts.ending == "done") {
                on = last
                Acts.close()
            }
        } else if (Acts.step == Acts.Step.REST && on == null && now != null) {
            again()
        }
    }

    private fun ask(quiet: Boolean = false) {
        if (keeping) return
        asked++
        if (!quiet) behind = true
        if (sample) return answer(pretend())
        if (job?.isActive == true) return
        val base = Store.base
        val secret = Vault.secret
        if (base == null || secret == null) {
            behind = false
            return
        }
        job = Api.scope.launch(Dispatchers.Main) {
            var wrong = 0
            while (true) {
                val mark = asked
                try {
                    val body = JSONObject().put("form", "setup:$wanted").put("set", JSONObject(chosen))
                    val s = withContext(Dispatchers.IO) { read(Api.post("$base/api/draft", body, secret)) }
                    wrong = 0
                    if (!quiet || fault.isNotEmpty()) trouble = fault
                    fault = ""
                    if (mark != asked) {
                        if (s.step == at) steps[at] = s      // on the way already: the picture follows the finger
                        continue
                    }
                    if (place(s)) continue
                    answer(s)
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val code = (e as? Api.Refused)?.code
                    if (code == 409) {      // no setup to finish. That is the end of it only when Home says so too: right after a restart Axiom does not know it yet
                        behind = false
                        if (Live.home?.let { it.setup == null } == true) on = last
                        else if (now == null) trouble = "Axiom has just started. A moment."
                        break
                    }
                    if (!(code == null || code == 503 || code == 429) || ++wrong > 5) {
                        if (!quiet || now == null) trouble = Api.why(e, "Your server does not answer now. Nothing was done, and your answers so far are kept.")
                        behind = false
                        break
                    }
                    delay(500L * wrong)
                }
            }
        }
    }

    private fun answer(s: SetupStep) {
        if (fresh) {
            fresh = false
            first = s.own
        } else if (chosen.isNotEmpty()) {
            chosen = s.own
        }
        for (x in s.names) if (x.third == "done") kept += x.first
        steps[s.step] = s
        wanted = s.step      // (a Start that was cut off: every step is the last one then)
        at = s.step
        behind = false
    }

    /** The time step, seen for the first time: the phone knows where it is. A place that the server does not know is taken back. */
    private fun place(s: SetupStep): Boolean {
        if (s.step != "time" || s.n < reach || "time" in kept) return false
        val here = TimeZone.getDefault().id
        if (!placed) {
            placed = true
            if (chosen.isNotEmpty() || s.own["time.zone"] == here) return false
            chosen = mapOf("time.zone" to here)
            return true
        }
        if (s.f.why.isNotEmpty() && chosen["time.zone"] == here) {
            chosen = emptyMap()
            return true
        }
        return false
    }

    // ================================================================================ reading
    private fun <T> JSONArray.each(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }
    private fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k)

    internal fun read(j: JSONObject): SetupStep {
        val s = j.getJSONObject("setup")
        return SetupStep(
            s.getString("step"), s.getInt("n"), j.str("say"), Forms.read(j),
            j.optJSONArray("groups")?.each { g ->
                Group(
                    g.getString("id"), g.str("say"), g.getJSONArray("facts").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Fact(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) } } },
                    g.str("why"), g.optBoolean("on"),
                )
            }.orEmpty(),
            j.optJSONArray("doors")?.each { Way(it.str("words"), it.str("under"), it.str("go"), it.optBoolean("done")) }.orEmpty(),
            s.getJSONArray("names").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Triple(it.getString(0), it.getString(1), it.getString(2)) } } }, s.str("back"), s.str("next"), s.str("skip"),
            j.optJSONObject("whole")?.let { w -> runCatching { whole(w) }.getOrNull() }, s.optBoolean("guide"),
        )
    }

    private fun whole(w: JSONObject) = Whole(
        w.getString("name"), w.getString("value"), w.getJSONArray("parts").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { it.getString(0) to it.getDouble(1) } } },
        w.getJSONArray("lines").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Fact(it.getString(0), it.getString(1), it.getString(2), it.getString(3)) } } }, w.optInt("said"),
    )

    // ================================================================================ made up, to look at it
    /** The same steps, made by the same code on the server for an account that does not exist (app/sample_setup.py there). Nothing is sent anywhere. */
    fun look(c: Context) {
        clear()
        Api.scope.launch {
            val j = JSONObject(c.assets.open("setup.json").use { String(it.readBytes()) })
            withContext(Dispatchers.Main) {
                if (Store.connected) return@withContext      // connected meanwhile: nothing made up any more
                made = j
                sample = true
                shut = true
                open = true
                go("welcome")
            }
        }
    }

    /** What the button of a step would do elsewhere, while he only looks. */
    fun pretended() {
        if (now?.step == "key") shut = false
        ask()
    }

    fun begun() {
        on = ""
    }

    private fun pretend(): SetupStep {
        val all = made!!
        val name = if (wanted == "key" && shut) "key!" else wanted
        val base = all.getJSONObject(name)
        val old = base.getJSONObject("set")
        val other = chosen.filter { (k, v) -> old.has(k) && old.getString(k) != v }.toSortedMap().map { (k, v) -> "$k=$v" }
        // the answer to exactly this was made too, or else to the last thing he touched; the rest is put into it
        val j = JSONObject((all.optJSONObject("$name|" + other.joinToString("&")) ?: other.firstNotNullOfOrNull { all.optJSONObject("$name|$it") } ?: base).toString())
        for ((k, v) in chosen) j.getJSONArray("fields").each { if (it.getString("key") == k) it.put("value", v) }
        j.getJSONArray("fields").each { j.getJSONObject("set").put(it.getString("key"), it.getString("value")) }
        return read(j)
    }
}
