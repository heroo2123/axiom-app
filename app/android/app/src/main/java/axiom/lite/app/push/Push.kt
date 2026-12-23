package axiom.lite.app.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import axiom.lite.app.MainActivity
import axiom.lite.app.R
import axiom.lite.app.core.Api
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.UnifiedPush
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

/**
 * Web Push from one's own server. The library registers this phone with Google's phone service under the server's public key (no Google project),
 * makes the keys, keeps them in the Android Keystore and decrypts. Google carries the message and cannot read it.
 */
object Push {
    private const val ONE = "axiom"

    /** Null: it is on its way. Otherwise why it cannot work on this phone. */
    fun register(c: Context): String? {
        val vapid = Store.text("vapid") ?: return "the server gave no key"
        if (c.packageName !in UnifiedPush.getDistributors(c)) return "this phone has no Google services"
        UnifiedPush.saveDistributor(c, c.packageName)
        UnifiedPush.register(c, ONE, vapid = vapid)
        return null
    }

    /** The phone's push address goes to the server as soon as the app is open (its secret is needed for that). */
    fun hand() {
        val base = Store.base ?: return
        val e = Store.text("endpoint") ?: return
        val secret = Vault.secret ?: return
        Api.scope.launch {
            try {
                Api.post("$base/api/push", JSONObject(e), secret)
                Store.put("endpoint.sent", e)
            } catch (_: Exception) {
                // tried again when the app is opened
            }
        }
    }
}

class PushReceiver : PushService() {
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        val k = endpoint.pubKeySet ?: return
        Store.put("endpoint", JSONObject().put("endpoint", endpoint.url).put("p256dh", k.pubKey).put("auth", k.auth).toString())
        Push.hand()
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (!message.decrypted) return      // not from our server
        val j = try {
            JSONObject(String(message.content))
        } catch (_: Exception) {
            return
        }
        val pm = getSystemService(PowerManager::class.java)
        val sleeping = pm.isDeviceIdleMode
        val dark = !pm.isInteractive
        val late = System.currentTimeMillis() - j.optLong("at")
        val shown = Notes.show(this, j.optInt("n", 1), j.optString("tier"), j.optString("title", "Axiom"), j.optString("text"), j.optBoolean("quiet"))
        val ack = j.optString("ack")
        val base = Store.base
        if (shown && base != null && Regex("[0-9a-f]{32}").matches(ack)) {      // not shown: no answer, so that Telegram gets the message
            Api.scope.launch {
                try {
                    Api.post("$base/ack/$ack", JSONObject().put("sleeping", sleeping))
                } catch (_: Exception) {
                    // the server notices that no answer came
                }
            }
        }
        if (!shown) return
        val words = "after ${if (late in 0..3_600_000) "%.1f".format(Locale.US, late / 1000.0) else "?"} s, screen ${if (dark) "off" else "on"}${if (sleeping) ", deep sleep" else ""}"
        if (sleeping || (dark && j.optLong("wait") >= 600)) Store.prove("sleep", true, words)
        if (!MainActivity.visible) Store.prove("push", true, words)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) = Store.prove("push", false, "registration: $reason")

    override fun onUnregistered(instance: String) = Store.put("endpoint", null as String?)
}

/**
 * Three channels, the same three groups as Axiom's own; how each may sound is his choice in Android's settings. On the lock screen only the group is named, never what it says.
 */
object Notes {
    private class Kind(val id: String, val name: String, val about: String, val level: Int)

    private val kinds = listOf(
        Kind("needs-you", "Needs you", "What Axiom must tell you at once", NotificationManager.IMPORTANCE_HIGH),
        Kind("good-to-know", "Good to know", "The evening summary, a new version, the agent wrote", NotificationManager.IMPORTANCE_DEFAULT),
        Kind("routine", "Every day", "A trade opened or closed, a bot sold", NotificationManager.IMPORTANCE_LOW),
    )

    fun channels(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        for (k in kinds) {
            val ch = NotificationChannel(k.id, k.name, k.level)
            ch.description = k.about
            ch.lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            m.createNotificationChannel(ch)
        }
    }

    /** He has opened the app: what waited on the phone is in front of him now ("Last messages"), and in Telegram if he chose Both. */
    fun seen(c: Context) = NotificationManagerCompat.from(c).cancelAll()

    /** Did it really appear? (He may have switched notifications, or this group, off.) */
    fun show(c: Context, id: Int, tier: String, title: String, text: String, quiet: Boolean = false): Boolean {
        val kind = kinds.firstOrNull { it.id == tier } ?: kinds[1]
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun plain() = NotificationCompat.Builder(c, kind.id).setSmallIcon(R.drawable.ic_note).setContentTitle(title).setAutoCancel(true).setContentIntent(open)
        val n = plain().setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setSilent(quiet)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(plain().build())
            .build()
        val m = NotificationManagerCompat.from(c)
        val channel = c.getSystemService(NotificationManager::class.java).getNotificationChannel(kind.id)
        if (!m.areNotificationsEnabled() || channel?.importance == NotificationManager.IMPORTANCE_NONE) return false
        return try {
            m.notify(id, n)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
