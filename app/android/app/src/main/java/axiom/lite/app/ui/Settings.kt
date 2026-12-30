package axiom.lite.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import axiom.lite.app.BuildConfig
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Live
import axiom.lite.app.core.Store
import axiom.lite.app.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** At the top of the settings: the two pages of the app itself. [lit]: the one that stands beside the list. */
@Composable
internal fun PhoneRows(p: Palette, lit: String, go: (String) -> Unit) {
    RowCard(p) {
        RowOf(p, titleOf(PHONE), "Your finger, dark or light, notifications, updates", sign = "phone", signColor = p.acc, lit = lit == PHONE, go = { go(PHONE) })
        Rule(p, Std.SIGN + Std.SIGN_GAP, on = lit != PHONE && lit != CHECK)
        RowOf(p, titleOf(CHECK), "Does everything work here, and how smooth is it?", sign = "health", signColor = p.acc, lit = lit == CHECK, go = { go(CHECK) })
    }
    Spacer(Modifier.height(Std.GAP))
}

/** What concerns this phone. */
@Composable
internal fun PhoneCards(p: Palette) {
    val a = LocalActivity.current as? MainActivity ?: return
    Store.version      // draws again with every change
    val connected = Store.connected
    if (!connected) {
        One(p, "No Axiom is connected", "The numbers you see are made up.") { Press(p, "Connect your own Axiom") { a.tour = false } }
        Spacer(Modifier.height(Std.GAP))
    }
    ActCardOfSettings(p)
    Spacer(Modifier.height(Std.GAP))
    Sheet(p) {
        val looks = listOf("dark", "light", "phone")
        CardTitle(p, "Dark or light")
        Spacer(Modifier.height(Std.TITLE))
        Choice(p, listOf("Dark", "Light", "Like the phone"), looks.indexOf(Store.text("look")).coerceAtLeast(0)) { Store.put("look", looks[it]) }
    }
    Spacer(Modifier.height(Std.GAP))
    if (connected) {
        Messages(a, p)
        Spacer(Modifier.height(Std.GAP))
        Version(a, p)
        Spacer(Modifier.height(Std.GAP))
        One(p, "Pictures of the screen", if (a.pictures) "Allowed until the app locks." else "Not possible while the app shows your numbers, so that nobody finds them in a picture.") {
            Press(p, if (a.pictures) "Forbid them again" else "Allow until the app locks", quiet = true) { a.allowPictures() }
        }
        Spacer(Modifier.height(Std.GAP))
        RowCard(p) {
            RowOf(p, "Connected to ${Store.text("axiom") ?: "your Axiom"}", Uri.parse(Store.base ?: "").host ?: "", sign = "server", signColor = p.acc)
        }
        Spacer(Modifier.height(Std.GAP))
        RowCard(p) { RowOf(p, "Disconnect this phone", "Axiom itself goes on as before.", sign = "stop", signColor = p.down, nameColor = p.down, arrow = false, go = { a.leave() }) }
        Spacer(Modifier.height(Std.GAP))
    }
}

/** One thing with its sentence and what can be done. */
@Composable
private fun One(p: Palette, title: String, words: String, content: @Composable ColumnScope.() -> Unit) = Sheet(p) {
    CardTitle(p, title)
    Tx(Ty.TEXT, words, p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
    content()
}

@Composable
private fun Messages(a: MainActivity, p: Palette) {
    if (!a.notes) return One(p, "Notifications", "Off: Android does not let this app show Axiom's messages.") { Press(p, "Allow notifications") { a.allowNotes() } }
    val sent = Store.text("endpoint.sent") != null
    One(
        p, "Notifications",
        if (sent) "On. Which messages come to this phone: send /app in Telegram. How they sound: the button below." else "Allowed, but your server does not know this phone's address yet.",
    ) {
        if (!sent) {
            Press(p, "Register this phone") { a.register() }
            Spacer(Modifier.height(Std.GAP))
        }
        Press(p, "Sounds and groups", quiet = true) { a.sounds() }
    }
}

@Composable
private fun Version(a: MainActivity, p: Palette) {
    val scope = rememberCoroutineScope()
    val next = Live.home?.app ?: 0
    val can = a.packageManager.canRequestPackageInstalls()
    One(
        p, "Version ${BuildConfig.VERSION_NAME}",
        Updater.words.ifEmpty {
            (if (next > BuildConfig.VERSION_CODE) "Your server has version 0.$next." else "New versions come from your own server.") + if (can) "" else " Android asks once whether this app may update itself."
        },
    ) {
        if (can) {
            Press(p, if (next > BuildConfig.VERSION_CODE) "Update to 0.$next" else "Look for an update", quiet = next <= BuildConfig.VERSION_CODE) {
                scope.launch(Dispatchers.IO) { Updater.run(a.applicationContext) }
            }
        } else {
            Press(p, "Allow updates", quiet = next <= BuildConfig.VERSION_CODE) {
                Store.put("update.want", System.currentTimeMillis())
                a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}")))
            }
        }
    }
}
