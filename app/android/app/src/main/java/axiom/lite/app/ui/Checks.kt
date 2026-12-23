package axiom.lite.app.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Api
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Proofs
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
import axiom.lite.app.push.Push
import axiom.lite.app.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Notices that the phone was folded or unfolded and that the page and the place in it are still there. */
@Composable
fun Turned(a: MainActivity, wide: Boolean, page: Boolean, scroll: () -> Int) {
    var was by remember { mutableStateOf<Boolean?>(null) }
    var had by remember { mutableStateOf(false) }
    var turns by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(wide) {
        val w = was
        if (w != null && w != wide) {
            a.fastest()
            turns++
            val kept = page == had
            if (turns >= 2) Store.prove("fold", kept, if (kept) "$turns times, ${if (page) "with a page open" else "on Home"}, at ${scroll()}" else "the page was lost")
        }
        was = wide
    }
    LaunchedEffect(page) { had = page }
}

@Composable
fun Checks(a: MainActivity, p: Palette, wide: Boolean, modifier: Modifier, inset: PaddingValues) {
    val seen = Store.version      // draws again with every change
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf("") }
    var beat by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        Frames.prove()
        while (true) {
            delay(1000)
            beat++
        }
    }
    val connected = remember(seen) { Store.connected }

    fun test(wait: Int) {
        note = "Sending"
        scope.launch {
            note = try {
                withContext(Dispatchers.IO) { Api.post("${Store.base}/api/test", JSONObject().put("wait", wait), Vault.secret) }
                if (wait == 0) "Sent. Close the app at once: it comes in a few seconds." else "It comes in ${wait / 60} minutes. Lay the phone down with the screen off and do not touch it."
            } catch (e: Exception) {
                "Not sent: ${e.message}"
            }
        }
    }

    fun ready() {
        Push.register(a)?.let { Store.prove("push", false, it) }
        Push.hand()
    }

    val allow = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) ready() else note = "Without this permission no notification can come. Tap again, or allow it in Android's settings."
    }
    val may = Build.VERSION.SDK_INT < 33 || a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 110.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 460.dp)) {
            T("Test", p.ink, size = 28f, weight = FontWeight.SemiBold, tight = -0.025f, height = 1.15f)
            T(Proofs.phone, p.mut, Modifier.padding(top = 4.dp, bottom = 14.dp), 14f)
            if (a.words.isNotEmpty()) T(a.words, p.ink, Modifier.padding(bottom = 12.dp), 15f, FontWeight.Medium)
            if (!connected) {
                Card(p) {
                    T("Not connected yet", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T("Send /app to your Axiom in Telegram and tap \u201cConnect this phone\u201d. If that does not open the app: tap \u201cCopy the code\u201d there, then Paste here.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                    Press(p, "Paste the code") {
                        val clip = a.getSystemService(ClipboardManager::class.java).primaryClip
                        a.offer(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(a)?.toString() ?: "")
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                Proofs.all.forEach { (k, t) ->
                    val (ok, w) = Store.proof(k)
                    Line(p, ok, t, w.ifEmpty { hint(k) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(p) {
                T("How smooth it runs", p.ink, size = 15f, weight = FontWeight.SemiBold)
                T("This screen can show ${Frames.rate} pictures a second. Late = a picture that came after its moment.", p.mut, Modifier.padding(top = 4.dp, bottom = 6.dp), 13f)
                Frames.names.forEach { (k, t) ->
                    Column(Modifier.padding(vertical = 5.dp)) {
                        T(t, p.ink, size = 14f)
                        T(if (beat >= 0) Frames.line(k) else "", p.mut, size = 13f)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (connected) {
                Card(p) {
                    T("Notifications", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    if (!may && Build.VERSION.SDK_INT >= 33) {
                        T("First allow them.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                        Press(p, "Allow notifications") { allow.launch(Manifest.permission.POST_NOTIFICATIONS) }
                    } else {
                        val sent = Store.text("endpoint.sent") != null
                        T(if (sent) "This phone is known to your server." else "Not registered yet.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                        if (!sent) {
                            Press(p, "Register this phone") { ready() }
                        } else {
                            Press(p, "Send one now") { test(0) }
                            Spacer(Modifier.height(8.dp))
                            Press(p, "Send one in 15 minutes", quiet = true) { test(900) }
                            Spacer(Modifier.height(8.dp))
                            Press(p, "Send one in 2 hours", quiet = true) { test(7200) }
                        }
                    }
                    if (note.isNotEmpty()) T(note, p.ink, Modifier.padding(top = 12.dp), 14f)
                    T("Which messages come here is chosen in Telegram: /app, then Telegram, Both or App. How each group sounds is chosen in Android:", p.mut, Modifier.padding(top = 12.dp, bottom = 8.dp), 14f)
                    Press(p, "Sounds and groups", quiet = true) { a.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, a.packageName)) }
                }
                Spacer(Modifier.height(12.dp))
                Card(p) {
                    T("Update", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    val can = a.packageManager.canRequestPackageInstalls()
                    T(Updater.words.ifEmpty { if (can) "Your server has the next version." else "Android asks once whether this app may update itself." }, p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                    if (can) {
                        Press(p, "Update now") { scope.launch(Dispatchers.IO) { Updater.run(a.applicationContext) } }
                    } else {
                        Press(p, "Allow updates") { a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${a.packageName}"))) }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (connected) {
                Card(p) {
                    T("Pictures of the screen", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T(if (a.pictures) "Allowed until the app locks." else "Not possible while the app shows your numbers, so that nobody finds them in a picture.", p.mut, Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
                    Press(p, if (a.pictures) "Forbid them again" else "Allow until the app locks", quiet = true) { a.allowPictures() }
                }
                Spacer(Modifier.height(12.dp))
            }
            Press(p, "Copy this list", quiet = true) {
                a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Axiom test", Proofs.text()))
                note = "Copied. Paste it in Telegram."
            }
            T("The list and the numbers of the pictures. Nothing of your account is in it.", p.mut, Modifier.padding(top = 10.dp).fillMaxWidth(), 13f, align = TextAlign.Center)
        }
    }
}

private fun hint(k: String) = when (k) {
    "connect" -> "Send /app in Telegram, then tap \u201cConnect this phone\u201d"
    "signed" -> "Comes with opening the app"
    "real" -> "Comes with connecting"
    "finger" -> "Comes with connecting"
    "push" -> "Send one now, then close the app"
    "sleep" -> "Send one in 15 minutes, screen off"
    "update" -> "Update now"
    "silent" -> "Comes with the version after the next"
    "fold" -> "Open a position, then open and close the phone twice"
    else -> "Use Home for a minute: scroll, open positions, slide along the line"
}

@Composable
private fun Line(p: Palette, ok: Boolean?, title: String, words: String) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.size(30.dp)) {
            val c = size.width / 2
            val s = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (ok) {
                true -> {
                    drawCircle(p.acc, c)
                    val path = Path().apply {
                        moveTo(c * 0.62f, c * 1.03f)
                        lineTo(c * 0.9f, c * 1.3f)
                        lineTo(c * 1.4f, c * 0.74f)
                    }
                    drawPath(path, p.accInk, style = s)
                }

                false -> {
                    drawCircle(p.ink, c)
                    drawLine(p.bg, Offset(c * 0.7f, c * 0.7f), Offset(c * 1.3f, c * 1.3f), s.width, StrokeCap.Round)
                    drawLine(p.bg, Offset(c * 1.3f, c * 0.7f), Offset(c * 0.7f, c * 1.3f), s.width, StrokeCap.Round)
                }

                null -> drawCircle(p.mut, c - 2.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }
        Column(Modifier.weight(1f)) {
            T(title, p.ink, size = 15f, weight = FontWeight.Medium)
            T((if (ok == true) "Worked: " else if (ok == false) "Did not work: " else "Not yet. ") + words, p.mut, size = 13f)
        }
    }
}

@Composable
fun Press(p: Palette, text: String, quiet: Boolean = false, go: () -> Unit) {
    val view = LocalView.current
    Box(
        Modifier.fillMaxWidth().height(52.dp).pill(if (quiet) p.soft else p.acc, 15.dp).clickable {
            Knock.tap(view)
            go()
        },
        contentAlignment = Alignment.Center,
    ) { T(text, if (quiet) p.ink else p.accInk, size = 15f, weight = FontWeight.SemiBold) }
}
