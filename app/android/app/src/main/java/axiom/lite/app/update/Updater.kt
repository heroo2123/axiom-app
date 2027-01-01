package axiom.lite.app.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import axiom.lite.app.BuildConfig
import axiom.lite.app.core.Api
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
import axiom.lite.app.push.Notes
import kotlinx.coroutines.delay
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The app fetches its next version from its own server and hands it to Android. Android itself refuses a file that is not signed with the same key;
 * the hash is only there to notice a broken download early.
 */
object Updater {
    /** What it is doing, for the screen. */
    var words by mutableStateOf("")
        private set

    private var asked = false      // did Android ask him this time?

    /** One at a time: a second one would throw away the half-loaded file of the first (Android then says "broken pipe"). */
    private val busy = AtomicBoolean(false)

    suspend fun run(c: Context) {
        if (!busy.compareAndSet(false, true)) return
        try {
            load(c)
        } finally {
            busy.set(false)
        }
    }

    /** A piece is asked for up to four times: a short gap in the line, or a server that just starts again, must not end it. */
    private suspend fun piece(url: String, secret: String, most: Int): ByteArray {
        for (wait in listOf(1_000L, 3_000L, 8_000L)) {
            try {
                return Api.piece(url, secret, most)
            } catch (e: IOException) {
                say("The line broke off. Trying again")
                delay(wait)
            }
        }
        return Api.piece(url, secret, most)
    }

    private suspend fun load(c: Context) {
        try {
            val base = Store.base ?: return say("Connect first.")
            val secret = Vault.secret ?: return say("Unlock first.")
            say("Asking your server")
            val next = Api.get("$base/api/app", secret)
            val code = next.optInt("code")
            if (code <= BuildConfig.VERSION_CODE) return say("This is the newest version (0.${BuildConfig.VERSION_CODE}).")
            val size = next.getLong("size")
            val want = next.getString("sha256").lowercase()
            val each = next.getInt("piece")
            val pieces = next.getInt("pieces")
            require(size in 1..60_000_000 && each in 1..4_000_000 && pieces in 1..4000) { "a file of $size bytes" }
            val pi = c.packageManager.packageInstaller
            pi.mySessions.forEach { runCatching { pi.abandonSession(it.sessionId) } }
            val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            p.setAppPackageName(c.packageName)
            p.setSize(size)
            if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = pi.createSession(p)
            pi.openSession(id).use { s ->
                val sum = MessageDigest.getInstance("SHA-256")
                var got = 0L
                s.openWrite("axiom.apk", 0, size).use { out ->
                    for (k in 0 until pieces) {      // in pieces: a slow line never needs one long answer
                        val b = piece("$base/api/apk/$k", secret, each)
                        got += b.size
                        require(got <= size) { "the file is longer than announced" }
                        sum.update(b)
                        out.write(b)
                        say("Loading version 0.$code: ${got * 100 / size}%")
                    }
                    s.fsync(out)
                }
                val have = sum.digest().joinToString("") { "%02x".format(it) }
                if (got != size || have != want) {
                    s.abandon()
                    return say("The file did not arrive whole. Try again.")
                }
                asked = false
                Store.put("update.from", BuildConfig.VERSION_CODE.toLong())
                Store.put("update.asked", 0L)
                say("Handing it to Android")
                val back = PendingIntent.getBroadcast(c, id, Intent(c, InstallResult::class.java), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                s.commit(back.intentSender)
            }
        } catch (e: Exception) {
            say(Api.why(e, "The update could not be loaded or handed to Android. This version stays as it is. Try it once more."))
        }
    }

    fun say(w: String) {
        words = w
    }

    /** At the first start of a new version: which way did it come? */
    fun arrived() {
        val from = Store.number("update.from")
        if (from > 0 && from < BuildConfig.VERSION_CODE) {
            val q = Store.number("update.asked") == 1L
            val w = "0.$from to 0.${BuildConfig.VERSION_CODE}, ${if (q) "Android asked once" else "without a question"}"
            Store.put("update.from", 0L)
            Store.prove("update", true, w)
            if (!q) Store.prove("silent", true, w)
        }
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                Store.put("update.asked", 1L)
                Updater.say("Android asks you: Update")
                @Suppress("DEPRECATION")
                val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }

            PackageInstaller.STATUS_SUCCESS -> Updater.say("Installed")
            else -> {
                val why = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $st"
                Updater.say("Android did not install it: $why")
                Store.prove("update", false, why.take(120))
            }
        }
    }
}

/** Android ends the app to replace it; this is the first thing the new version does. */
class Replaced : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Updater.arrived()
        Notes.show(c, 99, "good-to-know", "Axiom is updated", "Version ${BuildConfig.VERSION_NAME}. Touch to open it.")
    }
}
