package axiom.lite.app.core

import android.app.Activity
import androidx.compose.runtime.getValue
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

/** Something that can be done here: the button's words, what is asked for, and what has to be known before a touch ([under]). The server says which there are. */
class Can(val words: String, val ask: List<String>, val stop: Boolean, val under: String = "") {
    /** It closes, sells or takes something away: said in red. A pause only waits, and is undone with one touch. */
    val red: Boolean get() = stop && !words.startsWith("Pause")
}

/** A card of the server, ready to read. [raw] is the text that is signed: exactly what is shown here comes out of it, and nothing else. */
class ActCard(val raw: String) {
    private val j = JSONObject(raw)
    val title: String = j.getString("title")
    val place: String = j.getString("place")
    val real: Boolean = j.getBoolean("real")
    val rows: List<Pair<String, String>> = j.getJSONArray("rows").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { it.getString(0) to it.getString(1) } } }
    val does: String = j.getString("does")
    val not: String = j.getString("not")
    val yes: String = j.getString("yes")
    val stop: Boolean = j.getString("tone") == "stop"
    val red: Boolean get() = stop && !yes.startsWith("Pause")
    val finger: Boolean = j.getString("last") == "finger"

    /** Axiom starts anew for this: then nobody is there for a minute to say how it ended. */
    val away: Boolean = j.optBoolean("restarts")

    /** How long it is good, by the server's clock; this phone's own clock may be wrong. */
    val seconds: Int = (j.getLong("until") - j.getLong("at")).toInt()
}

/**
 * Doing something: ask, read the card, his finger, what came of it. Never sent twice by itself: without an answer the app asks how the card stands, by its number.
 * The rules are all on the server; this only shows and signs.
 */
object Acts {
    enum class Step { REST, MAKING, OFFER, ALLOW, CARD, SENT, TELEGRAM, END }

    var step by mutableStateOf(Step.REST)
        private set
    var card by mutableStateOf<ActCard?>(null)
        private set
    var words by mutableStateOf("")
        private set
    /** How it ended, for the title: done, part (not all of it), unknown (nobody knows yet), told (Axiom's own answer stands here), alarm, or not done. */
    var ending by mutableStateOf("")
        private set

    /** It goes on in his chat: the way there is offered. */
    var chat by mutableStateOf(false)
        private set

    /** What only his finger opens, as a page of its own: here until he closes it, and kept nowhere. */
    var page by mutableStateOf<Page?>(null)
        private set

    /** Does his finger on this phone count as the yes? Null: not asked yet. */
    var may by mutableStateOf<Boolean?>(null)
        private set
    var way by mutableStateOf("")
        private set

    /** What was asked for: who began it can see that this ending is his. */
    var wanted: List<String> = emptyList()
        private set
    private var chosen: Map<String, String> = emptyMap()      // what he chose in a form; the server makes the card out of it
    private var number = ""
    private var job: Job? = null

    private var given = false      // his yes (or a new key) is on its way: without an answer nobody may say that nothing was done
    private var alarmed = false

    /** It is being done at this moment, whether he still looks at it or not. */
    var running by mutableStateOf(false)
        private set
    private var unseen = false      // he closed the sheet while it was on its way: how it ends stands in his chat, and Home shows it

    private const val SOON = 400L
    private const val LATER = 2_000L

    fun clear() {
        job?.cancel()
        job = null
        step = Step.REST
        card = null
        words = ""
        page = null
        ending = ""
        alarmed = false
        may = null
        way = ""
        wanted = emptyList()
        number = ""
        running = false
        unseen = false
    }

    fun close() {
        if (step == Step.SENT || step == Step.TELEGRAM) {      // it goes on without the sheet
            unseen = true
            step = Step.REST
            return
        }
        if (step == Step.END && card != null) Live.again(only = true)
        if (step == Step.END && (ending == "done" || ending == "told" && card != null) && chosen.isNotEmpty()) Forms.close()      // it is done: so is the form. After a look it stays
        job?.cancel()
        job = null
        step = Step.REST
        card = null
        if (page != null) words = ""
        page = null
    }

    /** One run after the other: what goes wrong on the way is said, never lost. */
    private fun go(work: suspend (String, String) -> Unit) {
        job?.cancel()
        unseen = false
        running = false
        given = false
        val base = Store.base ?: return end("not", "No Axiom is connected.")
        val secret = Vault.secret ?: return end("not", "The app is locked.")
        job = Api.scope.launch(Dispatchers.Main) {
            try {
                work(base, secret)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Foreign) {
                end("alarm", FOREIGN)
            } catch (e: Exception) {
                if (given && e !is Api.Refused) end("unknown", UNSURE) else end("not", Api.why(e, if (e is java.io.IOException) NO_CARD else HERE))
            }
        }
    }

    private fun end(how: String, t: String) {
        running = false
        if (card != null && Pages.oneChat && (wanted == Chat.AGENT && how == "told" && "It thinks" in t || wanted.firstOrNull() == "ask" && how == "done")) {      // his words were taken: they stand in the chat, and so will the answer
            val said = chosen["words"].orEmpty()
            unseen = false
            card = null
            page = null
            step = Step.REST
            Live.again()
            return Chat.passed(said, wanted == Chat.AGENT)
        }
        if (unseen) {
            unseen = false
            if ((how == "done" || how == "told") && chosen.isNotEmpty()) Forms.close()
            card = null
            page = null
            return Live.again()
        }
        ending = how
        words = t
        step = Step.END
        if (card != null) Live.again()      // what stands behind the sheet is new before he closes it
    }

    private suspend fun get(base: String, secret: String, what: String): JSONObject = withContext(Dispatchers.IO) { Api.get("$base/api/$what", secret) }
    private suspend fun post(base: String, secret: String, what: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) { Api.post("$base/api/$what", body, secret) }

    private class Foreign : Exception()

    /**
     * Does the server know this very key? The whole of it is compared. Three things can be: it is this phone's key; it is this phone's earlier key, which a new finger made void (then
     * he allows the new one); or it is a key this phone never had, and that is said loudly.
     */
    private suspend fun look(base: String, secret: String) {
        val j = get(base, secret, "acting")
        val mine = withContext(Dispatchers.IO) { Vault.actDigest() }
        val its = j.optString("key")
        way = j.optString("way")
        may = j.optBoolean("may") && its == mine
        if (its.isNotEmpty() && its == mine && Store.text("act.allowed") != mine) Store.put("act.allowed", mine)      // (allowed in Telegram while the app was closed)
        if (its.isEmpty() || its == mine || its == Store.text("act.allowed")) return
        throw Foreign()
    }

    private const val NO_CARD = "Your server did not answer, so no card came. Nothing was done. Try it once more."
    private const val HERE = "That did not work on this phone. Nothing was done. Try it once more."
    private const val UNSURE = "Your server does not answer. I do not know whether it was done. Look at Home and at Telegram before you touch it again."

    private const val FOREIGN = "Your Axiom says that a finger counts here, but the key it knows is not this phone's. Somebody else may have put it there. Nothing was done. In Telegram send /app, remove this phone, and connect it again."

    private const val AWAY = "Axiom is starting again, that takes about a minute. The app reads on by itself. How it ended stands in your Telegram chat, and on Home under Last messages."

    /** For the page of settings. An older Axiom does not know it: then nothing is said about acting. */
    fun look() {
        if (step != Step.REST) return
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        Api.scope.launch(Dispatchers.Main) {
            try {
                look(base, secret)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Foreign) {
                if (!alarmed) end("alarm", FOREIGN)
                alarmed = true
            } catch (_: Exception) {      // an older Axiom, or no answer: nothing is said about acting
            }
        }
    }

    /** ["form", kind] leads to a form first; everything else to its card. */
    fun begin(ask: List<String>, with: Map<String, String> = emptyMap()) {
        if (ask.firstOrNull() == "form") {
            if (ask.getOrNull(1) == "agent:words" && Pages.oneChat) {      // his words belong into the chat, not into a form
                close()
                return Chat.write()
            }
            if (step == Step.END) close()      // from a page that stands here: the form comes in its place
            return Forms.start(ask.getOrElse(1) { "" })
        }
        wanted = ask
        chosen = with
        words = ""
        card = null
        page = null
        chat = false
        if (!Store.connected) return end("sample", "These numbers are made up, so nothing can be done with them. Connect your own Axiom, and its card appears here.")
        step = Step.MAKING
        go { base, secret ->
            look(base, secret)
            val had = Store.text("act.allowed") != null      // the server still counts an earlier key of this phone, which is void now: he decides anew, also without any finger saved
            if (may != true && (had || Store.text("act.telegram") == null && withContext(Dispatchers.IO) { Vault.canAct() })) {
                if (had) words = "The fingers saved on this phone were changed, so your finger must be allowed once more."
                step = Step.OFFER
            } else {
                make(base, secret)
            }
        }
    }

    /** From the settings: only the finger, no action behind it. */
    fun offer() {
        wanted = emptyList()
        words = ""
        step = Step.OFFER
    }

    /** The key that opens the app proves that this phone itself asks: it works only for a moment after his finger or PIN. "" gives the right back. */
    private suspend fun hand(base: String, secret: String, key: String) {
        val n = post(base, secret, "actkey", JSONObject().put("key", key)).getString("number")
        val signed = withContext(Dispatchers.IO) { Vault.sign("axiom-key:$n:$key") }
        given = true
        post(base, secret, "actkey", JSONObject().put("key", key).put("number", n).put("signed", signed))
        given = false
    }

    /** He would rather say yes in Telegram each time. A right that is still there is given back first. */
    fun telegram(a: Activity) {
        val had = Store.text("act.allowed") != null
        fun on() {
            Store.put("act.telegram", "yes")
            if (wanted.isEmpty()) return close()
            step = Step.MAKING
            go { base, secret -> make(base, secret) }
        }
        if (!had) return on()
        Vault.askAny(a, "Say yes in Telegram each time", "Your finger then no longer counts as the yes") { ok, how ->
            if (!ok) {
                words = how
            } else {
                go { base, secret ->
                    step = Step.MAKING
                    hand(base, secret, "")
                    Store.put("act.allowed", null as String?)
                    may = false
                    way = "telegram"
                    on()
                }
            }
        }
    }

    /** A new key in this phone. It is offered with the signature of the key that opens the app, and counts after one yes in Telegram. */
    fun allow(a: Activity) {
        Vault.askAny(a, "Let your finger be the yes", "Then one yes in Telegram") { ok, how -> if (ok) offered() else words = how }
    }

    private fun offered() {
        step = Step.MAKING
        go { base, secret ->
            val key = withContext(Dispatchers.IO) { Vault.newActKey() }
            if (key == null) {
                end("not", "This phone has no fingerprint that Android calls strong. Add one in Android's settings, or say yes in Telegram each time.")
                return@go
            }
            hand(base, secret, key)
            val mine = withContext(Dispatchers.IO) { Vault.actDigest() }
            Store.put("act.telegram", null as String?)
            step = Step.ALLOW
            for (i in 0 until 150) {
                delay(LATER)
                val j = get(base, secret, "acting")
                if (j.optBoolean("may") && j.optString("key") == mine) {
                    Store.put("act.allowed", mine)
                    may = true
                    way = j.optString("way")
                    if (wanted.isEmpty()) end("done", "Your finger counts now. The app asks for it on every card.") else make(base, secret)
                    return@go
                }
                if (!j.optBoolean("waiting")) {
                    if (j.optString("key").let { it.isNotEmpty() && it != Store.text("act.allowed") }) throw Foreign()
                    break
                }
            }
            end("not", "It was not allowed in Telegram, so nothing has changed.")
        }
    }

    /** An answer that is still on its way (a question to the research room): the page is asked for again until it is there, while he looks at it. */
    private suspend fun follow(base: String, secret: String, n: String) {
        for (i in 0 until 240) {
            delay(LATER)
            val now = try {
                get(base, secret, "asked/$n").optJSONObject("page") ?: return
            } catch (_: java.io.IOException) {
                continue
            } catch (_: Api.Refused) {
                return      // Axiom was started anew and does not know this card any more: the answer is in his chat
            }
            page = Pages.page(now)
            if (!now.optBoolean("busy")) return
        }
    }

    private suspend fun make(base: String, secret: String) {
        step = Step.MAKING
        number = post(base, secret, "ask", JSONObject().put("do", JSONArray(wanted)).put("set", JSONObject(chosen))).getString("n")
        for (i in 0 until 160) {
            val j = get(base, secret, "asked/$number")
            when (j.optString("state")) {
                "making" -> delay(SOON)
                "card" -> {
                    card = ActCard(j.getString("card"))
                    words = ""
                    step = Step.CARD
                    return
                }
                "read" -> {
                    // it only looked: no card, no finger
                    chat = j.optBoolean("chat")
                    val p = j.optJSONObject("page")
                    page = p?.let { Pages.page(it) }
                    end("told", j.optString("words"))
                    if (p?.optBoolean("busy") == true) follow(base, secret, number)
                    return
                }
                else -> return end("not", j.optString("words"))
            }
        }
        end("not", "Axiom was busy and made no card. Try again.")
    }

    /** The two minutes are over while he looked at it. */
    fun old() {
        if (step == Step.CARD) end("not", "A card is good for two minutes. Nothing was done.")
    }

    /** His finger, then the signature of exactly this card goes to the server. */
    fun yes(a: Activity) {
        val c = card ?: return
        if (step != Step.CARD) return
        val done: (String?, String) -> Unit = { signed, how -> if (signed == null) words = how else send(signed) }
        if (may == true) {
            val s = Vault.toAct()
            if (s == null) {      // a finger was added or taken away while the app was open
                may = false
                words = "The fingers saved on this phone were changed, so your finger must be allowed once more."
                step = Step.OFFER
                return
            }
            Vault.askFinger(a, c.title, c.place, s) { sig, how -> done(sig?.let { Vault.signed(it, "axiom-act:${c.raw}") }, how) }
        } else {
            Vault.askAny(a, c.title, "First your finger, then your yes in Telegram") { ok, how -> done(if (ok) runCatching { Vault.sign("axiom-ask:${c.raw}") }.getOrNull() else null, how.ifEmpty { "This phone could not sign it. Connect it again: /app in Telegram." }) }
        }
    }

    private fun send(signed: String) {
        step = Step.SENT
        val n = number
        val away = card?.away == true
        go { base, secret ->
            running = true
            given = true
            try {
                for (i in 0 until 12) {
                    try {
                        post(base, secret, "say", JSONObject().put("n", n).put("signed", signed))
                        break
                    } catch (e: Api.Refused) {
                        if (e.code != 503 || i == 11) throw e      // 503: the server was just checking another one and has not looked at this
                        delay(SOON)
                    }
                }
            } catch (e: Api.Refused) {
                if (e.code < 500 || e.code == 503) {
                    end("not", e.words)
                    return@go
                }      // 502 and the like: the door lost the server while it had his yes, so it may have arrived
            } catch (_: java.io.IOException) {
                // no answer: it may have arrived. It is not sent again; the server is asked how the card stands
            }
            var silent = 0
            while (true) {
                val j = try {
                    get(base, secret, "asked/$n").also { silent = 0 }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (away && (e is Api.Refused || silent >= 2)) return@go end("told", AWAY)
                    if (e is Api.Refused && e.code < 500 && e.code != 429) return@go end("unknown", "${e.words.trimEnd('.')}. I do not know whether it was done.")
                    if (++silent > 30) return@go end("unknown", UNSURE)
                    delay(LATER)
                    continue
                }
                when (j.optString("state")) {
                    "card" -> return@go end("not", "It did not reach your server. Nothing was done.")
                    "said", "running" -> {
                        running = true
                        delay(SOON)
                    }
                    "telegram" -> {
                        running = false      // nothing happens before his yes there
                        if (!unseen) step = Step.TELEGRAM
                        delay(LATER)
                    }
                    else -> {
                        page = if (unseen) null else j.optJSONObject("page")?.let { Pages.page(it) }
                        if (page != null && chosen.isNotEmpty()) Forms.close()      // his words were taken: the page stands in the place of the form
                        end(j.optString("state").let { if (it == "done" || it == "part" || it == "unknown" || it == "told") it else "not" }, j.optString("words"))
                        if (page != null && j.optJSONObject("page")?.optBoolean("busy") == true) follow(base, secret, n)
                        return@go
                    }
                }
            }
        }
    }
}
