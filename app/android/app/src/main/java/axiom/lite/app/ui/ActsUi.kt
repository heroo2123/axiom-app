package axiom.lite.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Api
import axiom.lite.app.core.Can
import axiom.lite.app.core.Live
import axiom.lite.app.core.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URI
import java.util.UUID

/** The buttons for what can be done here. Each leads to a card first; nothing happens by touching one. [his]: this page came after his finger, so a button of it may copy a text or open the browser. */
@Composable
fun Doing(p: Palette, can: List<Can>, note: String = "", his: Boolean = false, late: Boolean = false, first: Boolean = false) {
    if (can.isEmpty() && note.isEmpty()) return
    if (can.isNotEmpty() && !his && (late || Live.behind || Acts.running)) {      // something was done a moment ago: the old buttons are not offered again
        Press(p, "Updating\u2026", quiet = true, on = false) { }
        Spacer(Modifier.height(12.dp))
        return
    }
    val here = LocalContext.current
    if (note.isNotEmpty()) T(note, p.mut, Modifier.fillMaxWidth().padding(bottom = 10.dp), 14f, align = TextAlign.Center)
    if (can.size > 3) {      // many ways to begin: two beside each other and equally high, one that is left over as wide as both
        can.chunked(2).forEach { two ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                two.forEach { c -> Box(Modifier.weight(1f).fillMaxHeight()) { Press(p, c.words, quiet = true, red = c.red, modifier = Modifier.fillMaxHeight()) { tapped(here, c, his) } } }
            }
            Spacer(Modifier.height(8.dp))
        }
    } else {
        can.forEach {
            Press(p, it.words, quiet = !(first && it === can[0]), red = it.red) { tapped(here, it, his) }
            Spacer(Modifier.height(8.dp))
        }
    }
    Spacer(Modifier.height(4.dp))
}

/** Two things the phone does by itself, only on a page that his finger opened: a text into the clipboard (marked as private, so Android does not show it), and a page of the web into his browser. */
private fun tapped(c: Context, can: Can, his: Boolean) {
    val what = can.ask.getOrElse(1) { "" }
    when (can.ask.firstOrNull()) {
        "copy" -> if (his) Clip.put(c, what) else refused(c)
        "open" -> if (his && known(what)) {
            runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(what)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            Acts.close()      // the way in works once
        } else {
            refused(c)
        }
        else -> Acts.begin(can.ask)
    }
}

private fun refused(c: Context) = Toast.makeText(c, "The app did not do this: it leads outside your Axiom.", Toast.LENGTH_LONG).show()

/** Where the browser may be sent: his own server, and TradingView for its sign-in. Nowhere else, whoever asks. */
private fun known(to: String): Boolean {
    val u = runCatching { URI(to) }.getOrNull() ?: return false
    val host = u.host?.lowercase() ?: return false
    if (u.scheme != "https" || u.rawUserInfo != null) return false
    val own = Store.base?.let { runCatching { URI(it) }.getOrNull() }
    if (own != null && host == own.host?.lowercase() && u.port == own.port) return true
    return u.port == -1 && (host == "tradingview.com" || host.endsWith(".tradingview.com"))
}

/**
 * A bot's link carries its password, so it does not stay in the clipboard: after 75 seconds it is taken out, and when the app locks. Only if it is still this very text (known by a
 * name of its own, never by reading what somebody else copied). Android tells only the app in front what is in the clipboard; so when he is elsewhere then, it goes when he comes back.
 */
object Clip {
    private const val GOOD = 75_000L
    private var mark = ""
    private var due = 0L

    fun put(c: Context, what: String) {
        val m = c.getSystemService(ClipboardManager::class.java) ?: return
        val name = "Axiom ${UUID.randomUUID()}"
        m.setPrimaryClip(ClipData.newPlainText(name, what).apply { description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
        mark = name
        due = SystemClock.elapsedRealtime() + GOOD
        val app = c.applicationContext
        Api.scope.launch(Dispatchers.Main) {
            delay(GOOD + 100)
            if (mark == name) look(app)
        }
    }

    /** The app locks: the time is over at once. */
    fun over() {
        due = 0L
    }

    /** [front]: the app is in front, so an empty answer means an empty clipboard. */
    fun look(c: Context, front: Boolean = false) {
        if (mark.isEmpty() || SystemClock.elapsedRealtime() < due) return
        val m = c.getSystemService(ClipboardManager::class.java) ?: return
        val there = m.primaryClipDescription
        if (there == null && !front) return
        if (there?.label?.toString() == mark) runCatching { m.clearPrimaryClip() }
        mark = ""
    }
}

/** The chat with his Axiom; his own bot when its name is known. */
internal fun openTelegram(c: Context) {
    val name = Store.text("axiom")?.removePrefix("@")?.takeIf { Regex("[A-Za-z0-9_]{4,40}").matches(it) } ?: return
    val app = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$name")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { c.startActivity(app) }.onFailure { runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$name")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}

/** Over everything, from below: the card, his finger, and what came of it. */
@Composable
fun ActSheet(a: MainActivity, p: Palette, inset: PaddingValues) {
    val step = Acts.step
    if (step == Acts.Step.REST) return
    val view = LocalView.current
    val up = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) { up.animateTo(1f, Springs.sheet()) }
    DisposableEffect(Unit) {      // no other app may draw over a card, and no touch through another window counts
        a.guard(true)
        onDispose { a.guard(false) }
    }
    LaunchedEffect(step) { if (step == Acts.Step.END) if (Acts.ending == "done") Knock.yes(view) else Knock.no(view) }
    val roll = rememberScrollState()
    LaunchedEffect(Acts.page) {      // as in every chat: the newest is seen first; every other page begins at its beginning
        if (Acts.page != null && Acts.page?.key != "room-talk") roll.scrollTo(0)
        if (Acts.page?.key == "room-talk") {
            delay(80)
            roll.animateScrollTo(roll.maxValue)
        }
    }
    BackHandler { Acts.close() }
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = up.value.coerceIn(0f, 1f) }.background(Color.Black.copy(alpha = 0.6f)).clickable(interactionSource = null, indication = null) { if (step != Acts.Step.SENT) Acts.close() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().graphicsLayer { translationY = (1f - up.value) * 120.dp.toPx() }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(p.card).clickable(interactionSource = null, indication = null) { }
                .verticalScroll(roll).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = inset.calculateBottomPadding() + 20.dp),
        ) {
            when (step) {
                Acts.Step.REST -> Unit
                Acts.Step.MAKING -> Said(p, "One moment", "Axiom looks at how things stand now.")
                Acts.Step.OFFER -> {
                    Said(
                        p, "Shall your finger be the yes?",
                        Acts.words.ifEmpty { "Then you touch the sensor on each card, and it is done at once. Telegram tells you each time." } +
                            "\n\nOnly your finger counts, not the phone's PIN. You allow it once in Telegram.",
                    )
                    Press(p, "Use my finger") { Acts.allow(a) }
                    Spacer(Modifier.height(8.dp))
                    Press(p, "Say yes in Telegram each time", quiet = true) { Acts.telegram(a) }
                }
                Acts.Step.ALLOW -> {
                    Said(p, "One yes in Telegram", "Axiom has just asked you there whether your finger on this phone may count. Tap Yes, then come back.")
                    Press(p, "Open Telegram") { openTelegram(a) }
                }
                Acts.Step.CARD -> CardOf(a, p)
                Acts.Step.SENT -> Said(p, "Axiom is at it", "It looks once more whether everything is as the card says, then it does it.")
                Acts.Step.TELEGRAM -> {
                    Said(p, "Your \u2705 in Telegram", "The card is in your chat with Axiom, for five minutes. What came of it stands here then.")
                    Press(p, "Open Telegram") { openTelegram(a) }
                }
                Acts.Step.END -> if (Acts.page != null) Private(p) else {
                    Said(
                        p, when (Acts.ending) {
                            "done" -> "Done"
                            "part" -> "Only partly done"
                            "unknown" -> "Not certain"
                            "told" -> "Axiom\u2019s answer"
                            "alarm" -> "This is not your phone's key"
                            else -> "Not done"
                        }, plain(Acts.words),
                    )
                    if (Acts.chat) {
                        Press(p, "Open Telegram") { openTelegram(a) }
                        Spacer(Modifier.height(8.dp))
                    }
                    Press(p, "Close", quiet = true) { Acts.close() }
                }
            }
        }
    }
}

/** What only his finger opened: the page itself, in the place of an answer in words. */
@Composable
private fun Private(p: Palette) {
    val page = Acts.page ?: return
    T(page.title, p.ink, Modifier.padding(bottom = 12.dp), 22f, FontWeight.SemiBold, tight = -0.015f, height = 1.25f)
    page.blocks.forEach {
        BlockCard(p, it, whole = true) { }
        Spacer(Modifier.height(12.dp))
    }
    Doing(p, page.can, his = true)
    Press(p, "Close", quiet = true) { Acts.close() }
}

@Composable
private fun Said(p: Palette, title: String, words: String) {
    T(title, p.ink, size = 22f, weight = FontWeight.SemiBold, tight = -0.015f, height = 1.25f)
    T(words, p.mut, Modifier.padding(top = 8.dp, bottom = 20.dp), 15f)
}

/** What happens, on which account, with how much money, and what does not happen. The words are the server's; what is signed is the text they came in. */
@Composable
private fun CardOf(a: MainActivity, p: Palette) {
    val c = Acts.card ?: return
    var left by remember(c) { mutableIntStateOf(c.seconds) }
    LaunchedEffect(c) {
        val end = android.os.SystemClock.elapsedRealtime() + c.seconds * 1000L
        while (left > 0) {
            delay(500)
            left = ((end - android.os.SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        }
        Acts.old()
    }
    T(c.place, if (c.real) p.accInk else p.ink, Modifier.pill(if (c.real) p.acc else p.soft, 9.dp).padding(horizontal = 10.dp, vertical = 5.dp), 13f, FontWeight.SemiBold)
    T(c.title, p.ink, Modifier.padding(top = 12.dp, bottom = 8.dp), 24f, FontWeight.SemiBold, tight = -0.015f, height = 1.2f)
    c.rows.forEach { (k, v) -> Fact(p, k, v) }
    T(c.does, p.ink, Modifier.padding(top = 8.dp), 15f)
    T(c.not, p.mut, Modifier.padding(top = 6.dp, bottom = 16.dp), 15f)
    if (Acts.words.isNotEmpty()) T(Acts.words, p.down, Modifier.padding(bottom = 12.dp), 14f)
    Press(p, c.yes, red = c.red) { Acts.yes(a) }
    Spacer(Modifier.height(8.dp))
    Press(p, "Cancel", quiet = true) { Acts.close() }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        T(if (c.finger) "Your finger is the yes." else "The \u2705 comes in Telegram.", p.mut, Modifier.weight(1f), 13f)
        T("${left / 60}:${(left % 60).toString().padStart(2, '0')}", p.mut, size = 13f)
    }
}

/** On the page of settings: how he says yes on this phone. */
@Composable
fun ActCardOfSettings(p: Palette) {
    LaunchedEffect(Store.version, Acts.step) { Acts.look() }
    Card(p) {
        T("How you say yes", p.ink, size = 15f, weight = FontWeight.SemiBold)
        T(
            when (Acts.may) {
                true -> if (Acts.way == "finger") "Your finger on a card is the yes. Telegram tells you each time." else "Your finger asks, and the \u2705 comes in Telegram: so it is set there, in /app."
                false -> "What you do here ends with \u2705 in Telegram."
                null -> "This app shows a card first, always. It holds no key of an exchange and cannot withdraw."
            },
            p.mut, Modifier.padding(top = 6.dp, bottom = if (Acts.may == false) 12.dp else 0.dp), 14f,
        )
        if (Acts.may == false) Press(p, "Let my finger be the yes") { Acts.offer() }
    }
}
