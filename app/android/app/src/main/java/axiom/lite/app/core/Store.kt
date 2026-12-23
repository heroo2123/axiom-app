package axiom.lite.app.core

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/** What the app keeps. Nothing here is secret: the phone's own secret lies in it only encrypted (see Vault). */
object Store {
    private lateinit var p: SharedPreferences

    /** Goes up with every change, so that the screen draws again. */
    var version by mutableIntStateOf(0)
        private set

    fun open(c: Context) {
        p = c.getSharedPreferences("axiom", Context.MODE_PRIVATE)
    }

    fun text(k: String): String? = p.getString(k, null)
    fun number(k: String): Long = p.getLong(k, 0L)

    fun put(k: String, v: String?) {
        p.edit(commit = true) { if (v == null) remove(k) else putString(k, v) }
        version++
    }

    fun put(k: String, v: Long) {
        p.edit(commit = true) { putLong(k, v) }
        version++
    }

    // ---- the proofs: "ok", "no" or nothing yet, and a few words about it
    fun proof(k: String): Pair<Boolean?, String> {
        val ok = when (text("proof.$k")) {
            "ok" -> true
            "no" -> false
            else -> null
        }
        return Pair(ok, text("words.$k") ?: "")
    }

    fun prove(k: String, ok: Boolean, words: String) {
        p.edit(commit = true) {
            putString("proof.$k", if (ok) "ok" else "no")
            putString("words.$k", words)
        }
        version++
        Api.report()
    }

    val base: String? get() = text("base")
    val connected: Boolean get() = text("sealed") != null && base != null

    /** The phone is a stranger again. */
    fun forget() {
        p.edit(commit = true) { listOf("base", "sealed", "iv", "vapid", "endpoint").forEach { remove(it) } }
        version++
    }
}
