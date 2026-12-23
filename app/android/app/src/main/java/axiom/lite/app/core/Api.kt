package axiom.lite.app.core

import android.os.Build
import axiom.lite.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Talking to one's own server: https only, short, no library. */
object Api {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    class Refused(val code: Int, words: String) : Exception(words)

    private fun open(url: String, secret: String?): HttpURLConnection {
        require(url.startsWith("https://")) { "only https" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("User-Agent", "axiom-app/${BuildConfig.VERSION_CODE}")
            if (secret != null) setRequestProperty("Authorization", "Bearer $secret")
        }
    }

    private fun InputStream.few(max: Int = 200_000): String {
        val out = java.io.ByteArrayOutputStream()
        val b = ByteArray(8192)
        while (out.size() < max) {
            val n = read(b)
            if (n < 0) break
            out.write(b, 0, n)
        }
        return out.toString("UTF-8")
    }

    fun post(url: String, body: JSONObject, secret: String? = null): JSONObject {
        val c = open(url, secret)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            return answer(c)
        } finally {
            c.disconnect()
        }
    }

    fun get(url: String, secret: String?): JSONObject {
        val c = open(url, secret)
        try {
            return answer(c)
        } finally {
            c.disconnect()
        }
    }

    /** A file, piece by piece; ``each`` gets what has arrived. */
    fun file(url: String, secret: String, each: (ByteArray, Int) -> Unit) {
        val c = open(url, secret)
        try {
            if (c.responseCode != 200) throw Refused(c.responseCode, "the server answered ${c.responseCode}")
            c.inputStream.use { s ->
                val b = ByteArray(64 * 1024)
                while (true) {
                    val n = s.read(b)
                    if (n < 0) break
                    each(b, n)
                }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun answer(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { it.few() } ?: ""
        val j = try {
            JSONObject(text)
        } catch (_: Exception) {
            JSONObject()
        }
        if (code != 200) throw Refused(code, j.optString("error").ifEmpty { "the server answered $code" })
        return j
    }

    // ---- the list of proofs, sent a moment after the last change, so that nobody has to read it aloud
    private var waiting: Job? = null

    fun report() {
        val base = Store.base ?: return
        waiting?.cancel()
        waiting = scope.launch {
            delay(1500)
            val secret = Vault.secret ?: return@launch
            try {
                post("$base/api/report", Proofs.json(), secret)
            } catch (_: Exception) {
                // it goes with the next one
            }
        }
    }
}

/** What this test has to show, in the order of the list. */
object Proofs {
    val all = listOf(
        "connect" to "Connected from Telegram",
        "finger" to "Fingerprint",
        "push" to "Notification, app closed",
        "sleep" to "Notification while the phone sleeps",
        "update" to "Update from your server",
        "silent" to "Second update without a question",
        "fold" to "Folded and unfolded, nothing lost",
        "smooth" to "Smooth",
    )

    val phone: String get() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), app ${BuildConfig.VERSION_NAME}"

    fun json() = JSONObject().apply {
        put("phone", phone)
        put("code", BuildConfig.VERSION_CODE)
        all.forEach { (k, _) ->
            val (ok, words) = Store.proof(k)
            put(k, JSONObject().put("ok", ok ?: JSONObject.NULL).put("words", words))
        }
    }

    fun text(): String = "Axiom test\n$phone\n" + all.joinToString("\n") { (k, t) ->
        val (ok, w) = Store.proof(k)
        "${if (ok == true) "worked" else if (ok == false) "did not work" else "not yet"}: $t${if (w.isEmpty()) "" else " ($w)"}"
    }
}
