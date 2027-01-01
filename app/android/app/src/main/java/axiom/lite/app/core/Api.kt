package axiom.lite.app.core

import android.os.Build
import axiom.lite.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Talking to one's own server: https only, short, no library. The secret goes only to the address it was given by (every caller takes both from the Store). */
object Api {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** May this phone show Axiom's messages? The server's page can then say why none appears. Null: not known yet. */
    @Volatile var notes: Boolean? = null

    /** The server said no, and why, in its own words. */
    class Refused(val code: Int, val words: String) : Exception(words)

    /** What is said when something went wrong. Only the server's own words are shown as they are: what Android or a library calls it is for no person to read, so there [line] stands, a sentence of this app. */
    fun why(e: Exception, line: String): String = (e as? Refused)?.words?.ifEmpty { null } ?: line

    private fun open(url: String, secret: String?): HttpURLConnection {
        require(url.startsWith("https://")) { "only https" }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("User-Agent", "axiom-app/${BuildConfig.VERSION_CODE}" + (notes?.let { if (it) " notes=1" else " notes=0" } ?: ""))
            if (secret != null) setRequestProperty("Authorization", "Bearer $secret")
        }
    }

    private fun InputStream.few(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val b = ByteArray(16 * 1024)
        while (true) {
            val n = read(b)
            if (n < 0) break
            require(out.size() + n <= max) { "the answer is too long" }
            out.write(b, 0, n)
        }
        return out.toByteArray()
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

    /** A picture he chose, for the strategy lab: made small on the phone, one at a time, kept nowhere by the app. */
    fun picture(url: String, jpeg: ByteArray, secret: String): JSONObject {
        val c = open(url, secret)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setFixedLengthStreamingMode(jpeg.size)
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.outputStream.use { it.write(jpeg) }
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

    /** What has changed since the mark ``etag``: the answer and its new mark, or null when it is still the same. */
    fun news(url: String, secret: String, etag: String?): Pair<JSONObject, String?>? {
        val c = open(url, secret)
        try {
            if (etag != null) c.setRequestProperty("If-None-Match", etag)
            if (c.responseCode == 304) return null
            return answer(c) to c.getHeaderField("ETag")
        } finally {
            c.disconnect()
        }
    }

    /** One piece of a file. */
    fun piece(url: String, secret: String, max: Int): ByteArray {
        val c = open(url, secret)
        try {
            if (c.responseCode != 200) throw Refused(c.responseCode, "Your server could not answer that (${c.responseCode}).")
            return c.inputStream.use { it.few(max) }
        } finally {
            c.disconnect()
        }
    }

    private fun answer(c: HttpURLConnection): JSONObject {
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.use { String(it.few(4_000_000)) } ?: ""
        val j = try {
            JSONObject(text)
        } catch (_: Exception) {
            JSONObject()
        }
        if (code != 200) {
            throw Refused(code, j.optString("error").ifEmpty { if (code == 404) "Axiom does not know this phone any more" else "Your server could not answer that ($code)." })
        }
        return j
    }
}

/** What a phone has to show, in the order of the list. */
object Proofs {
    val all = listOf(
        "connect" to "Connected from Telegram",
        "finger" to "Fingerprint",
        "signed" to "Your finger proven to the server",
        "real" to "Your real numbers",
        "push" to "Notification, app closed",
        "sleep" to "Notification while the phone sleeps",
        "update" to "Update from your server",
        "silent" to "Update without a question",
        "fold" to "Folded and unfolded, nothing lost",
        "smooth" to "Smooth",
    )

    val green: Boolean get() = all.all { (k, _) -> Store.proof(k).first == true }

    val phone: String get() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}), app ${BuildConfig.VERSION_NAME}"

    fun text(): String = "Axiom app\n$phone\n" + all.joinToString("\n") { (k, t) ->
        val (ok, w) = Store.proof(k)
        "${if (ok == true) "worked" else if (ok == false) "did not work" else "not yet"}: $t${if (w.isEmpty()) "" else " ($w)"}"
    } + "\nScreen: ${Frames.screen}\n" + Frames.names.joinToString("\n") { (k, t) -> "$t: ${Frames.line(k)}" }
}
