package axiom.lite.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Api
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Proofs
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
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
fun Checks(a: MainActivity, p: Palette, wide: Boolean, inset: PaddingValues) {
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

    Two(wide, inset, true, left = {
        RowCard(p, foot = Proofs.phone) {
            Proofs.all.forEachIndexed { i, (k, t) ->
                val (ok, w) = Store.proof(k)
                if (i > 0) Rule(p, Std.SIGN + Std.SIGN_GAP)
                RowOf(
                    p, t, (if (ok == true) "Worked: " else if (ok == false) "Did not work: " else "Not yet. ") + w.ifEmpty { hint(k) },
                    sign = if (ok == true) "ok" else if (ok == false) "close" else "past", signColor = if (ok == true) p.acc else if (ok == false) p.down else p.mut,
                )
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }, right = {
        RowCard(p, "How smooth it runs", (if (beat >= 0) Frames.screen else "") + " Late: a picture that came after its moment.") {
            Frames.names.forEachIndexed { i, (k, t) ->
                if (i > 0) Rule(p)
                RowOf(p, t, if (beat >= 0) Frames.line(k) else "")
            }
        }
        Spacer(Modifier.height(Std.GAP))
        if (connected && a.notes) {
            Sheet(p) {
                CardTitle(p, "Try the notifications")
                Tx(Ty.TEXT, "The first with the app closed, the others with the screen off.", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
                Press(p, "Send one now") { test(0) }
                Spacer(Modifier.height(Std.GAP))
                Press(p, "Send one in 15 minutes", quiet = true) { test(900) }
                Spacer(Modifier.height(Std.GAP))
                Press(p, "Send one in 2 hours", quiet = true) { test(7200) }
                if (note.isNotEmpty()) Tx(Ty.TEXT, note, p.ink, Modifier.padding(top = Std.TITLE))
            }
            Spacer(Modifier.height(Std.GAP))
        }
        Press(p, "Copy this list", quiet = true) {
            a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Axiom test", Proofs.text()))
            note = "Copied. Paste it in Telegram."
        }
        Tx(Ty.NOTE, "The list and the numbers of the pictures. Nothing of your account is in it.", p.mut, Modifier.padding(vertical = Std.GAP).fillMaxWidth(), TextAlign.Center)
    })
}

private fun hint(k: String) = when (k) {
    "connect" -> "Send /app in Telegram, then tap \u201cConnect this phone\u201d"
    "signed" -> "Comes with opening the app"
    "real" -> "Comes with connecting"
    "finger" -> "Comes with connecting"
    "push" -> "Allow notifications in Settings, send one now, then close the app"
    "sleep" -> "Send one in 15 minutes, screen off"
    "update" -> "Settings, Update"
    "silent" -> "Comes with the version after the next"
    "fold" -> "Open a position, then open and close the phone twice"
    else -> "Use Home for a minute: scroll, open positions, slide along the line"
}

/** A button of its own. One of a screen is blue; the others are quiet. */
@Composable
fun Press(p: Palette, text: String, quiet: Boolean = false, on: Boolean = true, red: Boolean = false, modifier: Modifier = Modifier, go: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().then(modifier).heightIn(min = Std.PRESS).pill(if (quiet) p.soft else if (red) p.down else p.acc, 16.dp).touch(p, round = 16.dp, on = on, go = go).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Tx(Ty.TEXT, text, if (!on) p.mut else if (!quiet) p.accInk else if (red) p.down else p.ink, align = TextAlign.Center, weight = FontWeight.SemiBold) }
}
