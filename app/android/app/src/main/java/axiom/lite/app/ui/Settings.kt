package axiom.lite.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import axiom.lite.app.BuildConfig
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Live
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Store
import axiom.lite.app.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** What concerns this phone, and at the top the way to Axiom's own settings: he looks for them here. */
@Composable
fun SettingsPage(a: MainActivity, p: Palette, modifier: Modifier, inset: PaddingValues, onAxiom: () -> Unit, onCheck: () -> Unit) {
    Store.version      // draws again with every change
    val scope = rememberCoroutineScope()
    val connected = Store.connected
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 110.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(Modifier.widthIn(max = 460.dp)) {
            T("Settings", p.ink, size = 28f, weight = FontWeight.SemiBold, tight = -0.025f, height = 1.15f)
            Spacer(Modifier.height(14.dp))
            if (Pages.sections != null) {
                Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { Way(p, "Axiom's settings", "Loss limits, Autopilot, pots, messages, time zone", "\u203a") { onAxiom() } }
                Spacer(Modifier.height(12.dp))
            }
            T("This phone", p.mut, Modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp), 14f)
            ActCardOfSettings(p)
            Spacer(Modifier.height(12.dp))

            Card(p) {
                val looks = listOf("dark", "light", "phone")
                T("Dark or light", p.ink, Modifier.padding(bottom = 10.dp), 15f, FontWeight.SemiBold)
                Choice(p, listOf("Dark", "Light", "Like the phone"), looks.indexOf(Store.text("look")).coerceAtLeast(0)) { Store.put("look", looks[it]) }
            }
            Spacer(Modifier.height(12.dp))

            if (!connected) {
                Card(p) {
                    T("No Axiom is connected", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T("The numbers you see are made up.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                    Press(p, "Connect your own Axiom") { a.tour = false }
                }
                Spacer(Modifier.height(12.dp))
            } else {
                Card(p) {
                    T("Notifications", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    if (!a.notes) {
                        T("Off: Android does not let this app show Axiom's messages.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                        Press(p, "Allow notifications") { a.allowNotes() }
                    } else {
                        val sent = Store.text("endpoint.sent") != null
                        T(
                            if (sent) "On. Which messages come to this phone: send /app in Telegram. How they sound: the button below." else "Allowed, but your server does not know this phone's address yet.",
                            p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f,
                        )
                        if (!sent) {
                            Press(p, "Register this phone") { a.register() }
                            Spacer(Modifier.height(8.dp))
                        }
                        Press(p, "Sounds and groups", quiet = true) { a.sounds() }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(p) {
                    val next = Live.home?.app ?: 0
                    val can = a.packageManager.canRequestPackageInstalls()
                    T("Version ${BuildConfig.VERSION_NAME}", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T(
                        Updater.words.ifEmpty {
                            (if (next > BuildConfig.VERSION_CODE) "Your server has version 0.$next." else "New versions come from your own server.") + if (can) "" else " Android asks once whether this app may update itself."
                        },
                        p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f,
                    )
                    if (can) {
                        Press(p, if (next > BuildConfig.VERSION_CODE) "Update to 0.$next" else "Look for an update", quiet = next <= BuildConfig.VERSION_CODE) {
                            scope.launch(Dispatchers.IO) { Updater.run(a.applicationContext) }
                        }
                    } else {
                        Press(p, "Allow updates", quiet = next <= BuildConfig.VERSION_CODE) { Store.put("update.want", System.currentTimeMillis()); a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}"))) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(p) {
                    T("Pictures of the screen", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T(if (a.pictures) "Allowed until the app locks." else "Not possible while the app shows your numbers, so that nobody finds them in a picture.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                    Press(p, if (a.pictures) "Forbid them again" else "Allow until the app locks", quiet = true) { a.allowPictures() }
                }
                Spacer(Modifier.height(12.dp))
            }

            Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                if (connected) Way(p, "Connected to ${Store.text("axiom") ?: "your Axiom"}", Uri.parse(Store.base ?: "").host ?: "", "Disconnect") { a.leave() }
                Way(p, "Check this phone", "Does everything work here, and how smooth is it?", "\u203a") { onCheck() }
            }
        }
    }
}

@Composable
private fun Way(p: Palette, title: String, under: String, end: String, go: () -> Unit) {
    val view = LocalView.current
    val tap = Modifier.clickable(interactionSource = null, indication = null) {
        Knock.tap(view)
        go()
    }
    val row = end.length == 1      // a page opens from the whole row; a word does something, so only the word itself is touched
    Row(
        Modifier.fillMaxWidth().then(if (row) tap else Modifier).heightIn(min = 60.dp).padding(vertical = if (row) 10.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            T(title, p.ink, size = 15f, weight = FontWeight.Medium)
            T(under, p.mut, size = 13f)
        }
        if (row) T(end, p.mut, size = 20f)
        else Box(tap.heightIn(min = 48.dp).padding(start = 14.dp), contentAlignment = Alignment.CenterEnd) { T(end, p.acc, size = 14f, weight = FontWeight.Medium) }
    }
}
