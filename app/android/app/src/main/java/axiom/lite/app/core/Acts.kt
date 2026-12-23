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

/** Something that can be done here: the button's words and what is asked for. The server says which there are. */
class Can(val words: String, val ask: List<String>, val stop: Boolean)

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
    val finger: Boolean = j.getString("last") == "finger"

    /** How long it is good, by the server's clock; this phone's own clock may be wrong. */
    val seconds: Int = (j.getLong("until") - j.getLong("at")).toInt()
}

/**
 * Doing something: ask, read the card, his finger, what came of it. Never sent twice by itself: without an answer the app asks how the card stands, by its number.
 * The rules are all on the server; this only shows and signs.
 */
object Acts {
    enum class Step { REST, MAKING, OFFER, CODE, CARD, SENT, TELEGRAM, END }

    var step by mutableStateOf(Step.REST)
        private set
    var card by mutableStateOf<ActCard?>(null)
        private set
    var words by mutableStateOf("")
        private set
    var good by mutableStateOf(false)
        private set

    /** Six digits that belong to this phone's new key; his message in Telegram must show the same. */
    var code by mutableStateOf("")
        private set

    /** Does his finger on this phone count as the yes? Null: not asked yet. */
    var may by mutableStateOf<Boolean?>(null)
        private set
    var way by mutableStateOf("")
        private set

    private var wanted: List<String> = emptyList()
    private var number = ""
    private var job: Job? = null

    private const val SOON = 400L
    private const val LATER = 2_000L

    fun clear() {
        job?.cancel()
        job = null
        step = Step.REST
        card = null
        words = ""
        code = ""
        may = null
        way = ""
        wanted = emptyList()
        number = ""
    }

    fun close() {
        job?.cancel()
        job = null
        step = Step.REST
        card = null
    }

    /** One run after the other: what goes wrong on the way is said, never lost. */
    private fun go(work: suspend (String, String) -> Unit) {
        job?.cancel()
        val base = Store.base ?: return end(false, "No Axiom is connected.")
        val secret = Vault.secret ?: return end(false, "The app is locked.")
        job = Api.scope.launch(Dispatchers.Main) {
            try {
                work(base, secret)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                end(false, e.message ?: "No answer from your server.")
            }
        }
    }

    private fun end(ok: Boolean, t: String) {
        good = ok
        words = t
        step = Step.END
    }

    private suspend fun get(base: String, secret: String, what: String): JSONObject = withContext(Dispatchers.IO) { Api.get("$base/api/$what", secret) }
    private suspend fun post(base: String, secret: String, what: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) { Api.post("$base/api/$what", body, secret) }

    /** Does the server know this very key? A key that was made void by a new finger is given back at once: then the ✅ is in Telegram until he allows it again. */
    private suspend fun look(base: String, secret: String) {
        val j = get(base, secret, "acting")
        val mine = withContext(Dispatchers.IO) { Vault.actCode() }
        val its = j.optBoolean("may")
        if (its && (mine == null || mine != j.optString("key"))) {
            post(base, secret, "actkey", JSONObject().put("key", ""))
            may = false
            way = "telegram"
        } else {
            may = its
            way = j.optString("way")
        }
    }

    /** For the page of settings. An older Axiom does not know it: then nothing is said about acting. */
    fun look() {
        if (step != Step.REST) return
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        Api.scope.launch(Dispatchers.Main) { runCatching { look(base, secret) } }
    }

    fun begin(ask: List<String>) {
        wanted = ask
        words = ""
        card = null
        if (!Store.connected) return end(false, "These numbers are made up, so nothing can be done with them. Connect your own Axiom, and its card appears here.")
        step = Step.MAKING
        go { base, secret ->
            look(base, secret)
            if (may != true && Store.text("act.telegram") == null && withContext(Dispatchers.IO) { Vault.canAct() }) step = Step.OFFER else make(base, secret)
        }
    }

    /** From the settings: only the finger, no action behind it. */
    fun offer() {
        wanted = emptyList()
        words = ""
        step = Step.OFFER
    }

    /** He would rather say yes in Telegram each time. */
    fun telegram() {
        Store.put("act.telegram", "yes")
        if (wanted.isEmpty()) return close()
        step = Step.MAKING
        go { base, secret -> make(base, secret) }
    }

    /** A new key in this phone; it counts only after one ✅ in Telegram, where the same six digits stand. */
    fun allow() {
        step = Step.MAKING
        go { base, secret ->
            val key = withContext(Dispatchers.IO) { Vault.newActKey() }
            if (key == null) {
                end(false, "This phone has no fingerprint that Android calls strong. Add one in Android's settings, or say yes in Telegram each time.")
                return@go
            }
            post(base, secret, "actkey", JSONObject().put("key", key))
            code = Vault.actCode() ?: ""
            Store.put("act.telegram", null as String?)
            step = Step.CODE
            for (i in 0 until 150) {
                delay(LATER)
                val j = get(base, secret, "acting")
                if (j.optBoolean("may") && j.optString("key") == code) {
                    may = true
                    way = j.optString("way")
                    if (wanted.isEmpty()) end(true, "Your finger counts now. The app asks for it on every card.") else make(base, secret)
                    return@go
                }
                if (j.optString("code") != code) break
            }
            end(false, "It was not allowed in Telegram, so nothing has changed.")
        }
    }

    private suspend fun make(base: String, secret: String) {
        step = Step.MAKING
        number = post(base, secret, "ask", JSONObject().put("do", JSONArray(wanted))).getString("n")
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
                else -> return end(false, j.optString("words"))
            }
        }
        end(false, "Axiom was busy and made no card. Try again.")
    }

    /** The two minutes are over while he looked at it. */
    fun old() {
        if (step == Step.CARD) end(false, "A card is good for two minutes. Nothing was done.")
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
                go { base, secret ->
                    post(base, secret, "actkey", JSONObject().put("key", ""))
                    words = "The fingers saved on this phone were changed, so your finger must be allowed once more."
                    step = Step.OFFER
                }
                return
            }
            Vault.askFinger(a, c.title, c.place, s) { sig, how -> done(sig?.let { Vault.signed(it, "axiom-act:${c.raw}") }, how) }
        } else {
            Vault.askAny(a, c.title, "The \u2705 comes in Telegram") { ok, how -> done(if (ok) runCatching { Vault.sign("axiom-ask:${c.raw}") }.getOrNull() else null, how.ifEmpty { "This phone could not sign it. Connect it again: /app in Telegram." }) }
        }
    }

    private fun send(signed: String) {
        step = Step.SENT
        val n = number
        go { base, secret ->
            try {
                post(base, secret, "say", JSONObject().put("n", n).put("signed", signed))
            } catch (e: Api.Refused) {
                end(false, e.message ?: "refused")
                return@go
            } catch (_: java.io.IOException) {
                // no answer: it may have arrived. It is not sent again; the server is asked how the card stands
            }
            var silent = 0
            while (true) {
                val j = try {
                    get(base, secret, "asked/$n").also { silent = 0 }
                } catch (e: java.io.IOException) {
                    if (++silent > 30) return@go end(false, "Your server does not answer. I do not know whether it was done: look at Telegram before you try again.")
                    delay(LATER)
                    continue
                }
                when (j.optString("state")) {
                    "card" -> return@go end(false, "It did not reach your server. Nothing was done.")
                    "said", "running" -> delay(SOON)
                    "telegram" -> {
                        step = Step.TELEGRAM
                        delay(LATER)
                    }
                    else -> {
                        end(j.optString("state") == "done", j.optString("words"))
                        Live.stop()
                        Live.start()      // the new numbers at once
                        return@go
                    }
                }
            }
        }
    }
}
