package axiom.lite.app.core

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

/** One choice of a question: what is sent, what is read, and a few words under it. */
class Option(val value: String, val name: String, val under: String)

/** One question of a form. [kind]: pick, slide or text. [more]: it stands under "More choices". [group]: in the first setup, the thing it belongs to. */
class Field(
    val key: String, val kind: String, val name: String, val say: String, val value: String, val more: Boolean, val options: List<Option>, val stops: List<Double>, val unit: String,
    val group: String = "",
)

/** The whole form as the server worked it out: the questions, the picture, the most it can lose, why it cannot be started (or ""), and what the card is asked for with. */
class Form(
    val name: String, val title: String, val fields: List<Field>, val picture: List<Block>, val lose: Double?, val loseUnit: String, val loseSay: String, val why: String, val ask: List<String>, val chosen: Map<String, String>, val yes: String,
)

/**
 * A form that is being filled in. The app works nothing out: each choice goes to the server, and what comes back is shown. While a slider moves only the newest choice is asked for,
 * and an answer that a newer choice has overtaken is not shown.
 */
object Forms {
    var form by mutableStateOf<Form?>(null)
        private set
    var open by mutableStateOf(false)
        private set
    var trouble by mutableStateOf("")
        private set

    /** What he has chosen is newer than what is shown: the card waits until the server has answered. */
    var behind by mutableStateOf(false)
        private set

    private var name = ""
    private var chosen: Map<String, String> = emptyMap()
    private var asked = 0
    private var job: Job? = null

    /** Which opening of a form this is: what comes late belongs to the form it was chosen in, and to no other. */
    var turn = 0
        private set

    fun start(kind: String, with: Map<String, String> = emptyMap()) {
        turn++
        name = kind
        chosen = with
        form = null
        trouble = ""
        open = true
        ask()
    }

    fun close() {
        turn++
        job?.cancel()
        job = null
        open = false
        form = null
        chosen = emptyMap()
    }

    private var loose: Pair<Any, () -> Boolean>? = null      // a field with something typed in it that has not gone to the server yet

    fun hold(field: Any, take: () -> Boolean) {
        loose = field to take
    }

    fun drop(field: Any) {
        if (loose?.first === field) loose = null
    }

    /** What stands typed in a field goes to the server now. True: there was something, and the numbers on the page are not its numbers yet. */
    fun take(): Boolean = loose?.second?.invoke() == true

    fun set(key: String, value: String) {
        if (!open) return      // (a field that ends with its page says its last word too late)
        chosen = chosen + (key to value)
        ask()
    }

    /** A picture goes to his own server first; the form then holds only its number. [of]: the [turn] in which he chose it. */
    fun photo(key: String, jpeg: ByteArray?, of: Int) {
        if (of != turn) return
        val base = Store.base
        val secret = Vault.secret
        if (jpeg == null || base == null || secret == null) {
            trouble = if (jpeg == null) "This picture could not be read. Choose another one." else "The app was locked meanwhile. Choose the picture once more."
            return
        }
        trouble = ""
        behind = true
        Api.scope.launch(Dispatchers.Main) {
            try {
                val id = withContext(Dispatchers.IO) { Api.picture("$base/api/picture", jpeg, secret) }.getString("id")
                if (of == turn) set(key, id)      // (not taken, the server forgets it after ten minutes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (of != turn) return@launch
                trouble = Api.why(e, "The picture did not arrive. Choose it once more.")
                behind = false
            }
        }
    }

    private fun ask() {
        asked++
        behind = true
        if (job?.isActive == true) return
        val base = Store.base
        val secret = Vault.secret
        if (base == null || secret == null) {
            trouble = "Connect your own Axiom first: its server works these numbers out."
            behind = false
            return
        }
        job = Api.scope.launch(Dispatchers.Main) {
            var wrong = 0
            while (true) {
                val at = asked
                try {
                    val body = JSONObject().put("form", name).put("set", JSONObject(chosen))
                    val f = withContext(Dispatchers.IO) { read(Api.post("$base/api/draft", body, secret)) }
                    wrong = 0
                    trouble = ""
                    if (at == asked) {
                        form = f
                        chosen = f.chosen
                        behind = false
                        break
                    }
                    form = f      // on the way already: the picture follows the finger
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val again = (e as? Api.Refused)?.code.let { it == null || it == 503 || it == 429 }
                    if (!again || ++wrong > 5) {
                        trouble = Api.why(e, "Your server does not answer, so this cannot be worked out now. Nothing was done.")
                        behind = false
                        break
                    }
                    delay(400L * wrong)
                }
            }
        }
    }

    internal fun read(j: JSONObject): Form {
        val c = j.getJSONObject("set")
        val l = j.getJSONObject("lose")
        return Form(
            j.getString("form"), j.getString("title"),
            j.getJSONArray("fields").each { f ->
                Field(
                    f.getString("key"), f.getString("kind"), f.getString("name"), f.getString("say"), f.getString("value"), f.getBoolean("more"),
                    f.getJSONArray("options").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Option(it.getString(0), it.getString(1), it.getString(2)) } } },
                    f.getJSONArray("stops").let { a -> (0 until a.length()).map { a.getDouble(it) } }, f.getString("unit"), f.optString("group"),
                )
            },
            Pages.blocks(j.getJSONArray("picture")), if (l.isNull("value")) null else l.getDouble("value"), l.getString("unit"), l.getString("say"), j.getString("why"),
            j.getJSONArray("do").let { a -> (0 until a.length()).map { a.getString(it) } }, c.keys().asSequence().associateWith { c.getString(it) }, j.getString("yes"),
        )
    }

    private fun <T> JSONArray.each(f: (JSONObject) -> T): List<T> = (0 until length()).map { f(getJSONObject(it)) }
}
