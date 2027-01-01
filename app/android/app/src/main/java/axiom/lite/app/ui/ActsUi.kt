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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Api
import axiom.lite.app.core.Can
import axiom.lite.app.core.Home
import axiom.lite.app.core.Live
import axiom.lite.app.core.Store
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What was done a moment ago is on its way: the old buttons are not offered again. */
private fun waits(late: Boolean) = late || Live.behind || Acts.running

/** The one blue button of a page. It leads to a card first, like every other. */
@Composable
internal fun Main(p: Palette, can: Can, late: Boolean = false) {
    val here = LocalContext.current
    if (waits(late)) Press(p, "Updating\u2026", quiet = true, on = false) { } else Press(p, can.words) { tapped(here, can, false) }
}

/** A quiet button in a card of Home. */
@Composable
internal fun Quick(p: Palette, can: Can, modifier: Modifier) {
    val here = LocalContext.current
    Press(p, can.words, quiet = true, red = can.red, on = !waits(false), modifier = modifier, side = 8.dp) { tapped(here, can, false) }
}

/** What can be done here: rows with a sign, what stops something apart from them at the end. Each leads to a card first; nothing happens by touching one. [his]: this page came after his finger, so a button of it may copy a text or open the browser; it lies on a sheet, where buttons are plainer than rows. */
@Composable
fun Doing(p: Palette, can: List<Can>, note: String = "", his: Boolean = false, late: Boolean = false, main: Can? = null) {
    if (can.isEmpty() && note.isEmpty()) return
    val here = LocalContext.current
    if (note.isNotEmpty()) Tx(Ty.NOTE, note, p.mut, Modifier.fillMaxWidth().padding(bottom = Std.GAP), TextAlign.Center)
    if (can.isEmpty()) return
    if (!his) {
        if (!waits(late)) return Actions(p, can) { tapped(here, it, false) }
        Press(p, "Updating\u2026", quiet = true, on = false) { }
        Spacer(Modifier.height(Std.GAP))
        return
    }
    val at = can.indexOf(main)
    val rows = if (can.size <= 3) can.map { listOf(it) } else if (at < 0) can.chunked(2) else can.take(at).chunked(2) + listOf(listOf(can[at])) + can.drop(at + 1).chunked(2)
    rows.forEach { two ->      // many: two beside each other and equally high, one that is left over, and the blue one, as wide as both
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            two.forEach { c -> Box(Modifier.weight(1f).fillMaxHeight()) { Press(p, c.words, quiet = c !== main || c.red, red = c.red, modifier = Modifier.fillMaxHeight()) { tapped(here, c, true) } } }
        }
        Spacer(Modifier.height(8.dp))
    }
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
 * A command goes the same way. [stays]: nothing secret and needed for longer (his server's address): only marked as private, so that Android does not show it.
 */
object Clip {
    private const val GOOD = 75_000L
    private var mark = ""
    private var due = 0L

    fun put(c: Context, what: String, stays: Boolean = false) {
        val m = c.getSystemService(ClipboardManager::class.java) ?: return
        val name = "Axiom ${UUID.randomUUID()}"
        m.setPrimaryClip(ClipData.newPlainText(name, what).apply { description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) } })
        if (stays) {
            mark = ""      // (what lay there before is gone with it)
            return
        }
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

/** Over everything, from below: the card, his finger, and what came of it. It goes away with a pull down at its top, a touch beside it, and Android's back. */
@Composable
fun ActSheet(a: MainActivity, p: Palette, inset: PaddingValues) {
    val step = Acts.step
    if (step == Acts.Step.REST) return
    val view = LocalView.current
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
    val low = step == Acts.Step.END && Acts.page?.let { it.can.size <= FEW } == true      // a few answers stay in sight under the text; many buttons are a list and go with it
    Below(p, inset, roll, stays = step == Acts.Step.SENT, onGone = { Acts.close() }, foot = if (low) ({ Ways(p) }) else null) {
        when (step) {
            Acts.Step.REST -> Unit
            Acts.Step.MAKING -> Said(p, "One moment", "Axiom looks at how things stand now.")
            Acts.Step.OFFER -> {
                Said(
                    p, "Confirm with your finger?",
                    Acts.words.ifEmpty { "Then you touch the sensor on each card, and it is done at once. Telegram tells you each time." } +
                        "\n\nOnly your finger counts, not the phone's PIN. You allow it once in Telegram.",
                )
                Press(p, "Use my finger") { Acts.allow(a) }
                Spacer(Modifier.height(Std.GAP))
                Press(p, "Say yes in Telegram each time", quiet = true) { Acts.telegram(a) }
            }
            Acts.Step.ALLOW -> {
                Said(p, "One yes in Telegram", "Axiom has just asked you there whether your finger on this phone may count. Tap Yes, then come back.")
                Press(p, "Open Telegram") { openTelegram(a) }
            }
            Acts.Step.CARD -> CardOf(a, p)
            Acts.Step.SENT -> Said(p, "Axiom is at it", "It looks once more whether everything is as the card says, then it does it.", busy = true)
            Acts.Step.TELEGRAM -> {
                Said(p, "Your yes in Telegram", "The card is in your chat with Axiom, for five minutes. What came of it stands here then.")
                Press(p, "Open Telegram") { openTelegram(a) }
            }
            Acts.Step.END -> if (Acts.page != null) Private(p, !low) else {
                val (title, sign) = when (Acts.ending) {
                    "done" -> "Done" to "ok"
                    "part" -> "Only partly done" to "info"
                    "unknown" -> "Not certain" to "info"
                    "sample" -> "Made-up numbers" to "info"
                    "told" -> "Axiom\u2019s answer" to ""
                    "alarm" -> "This is not your phone's key" to "close"
                    else -> "Not done" to "close"
                }
                Said(p, title, plain(Acts.words), sign)
                if (Acts.chat) {
                    Press(p, "Open Telegram") { openTelegram(a) }
                    Spacer(Modifier.height(Std.GAP))
                }
                Press(p, "Close", quiet = true) { Acts.close() }
            }
        }
    }
}

/** So many buttons of a page stand under its text, always in sight. */
private const val FEW = 6

/**
 * A sheet from below. It goes away with a pull down at its top, a touch beside it, and Android's back; the content gets the same way out. [stays]: not now, only with back.
 * Its words end above Android's own buttons, and softly where they go on. [foot]: what stays in sight under them.
 */
@Composable
private fun Below(
    p: Palette, inset: PaddingValues, roll: ScrollState, stays: Boolean = false, onGone: () -> Unit, foot: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val up = remember { Animatable(if (moves) 0f else 1f) }
    val pull = remember { Animatable(0f) }
    LaunchedEffect(Unit) { up.animateTo(1f, Springs.sheet()) }
    fun leave() {
        scope.launch {
            up.animateTo(0f, Std.move())
            onGone()
        }
    }
    BackHandler { leave() }
    val drag = rememberDraggableState { dy -> scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) } }
    val far = with(LocalDensity.current) { 90.dp.toPx() }
    val fixed by rememberUpdatedState(stays)
    BoxWithConstraints(
        Modifier.fillMaxSize().graphicsLayer { alpha = up.value.coerceIn(0f, 1f) }.background(Color.Black.copy(alpha = if (p.dark) 0.6f else 0.4f)).ground { if (!fixed) leave() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val most = maxHeight * 0.45f
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = inset.calculateTopPadding() + 24.dp).graphicsLayer { translationY = (1f - up.value) * 120.dp.toPx() + pull.value }
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(p.card).ground(),
        ) {
            Box(
                Modifier.fillMaxWidth().height(28.dp).draggable(drag, Orientation.Vertical, enabled = !stays, onDragStopped = { v -> if (pull.value > far || v > 1500f) leave() else scope.launch { pull.animateTo(0f, Springs.page()) } }),
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(36.dp, 4.dp).pill(p.line, 2.dp)) }
            Column(Modifier.weight(1f, fill = false).fades(roll, p.card).verticalScroll(roll).padding(start = Std.INNER, end = Std.INNER, top = 4.dp, bottom = if (foot == null) Std.INNER else 0.dp)) { content(::leave) }
            if (foot != null) {
                val own = rememberScrollState()      // (with very large letters even a few buttons may need more than their part)
                Column(Modifier.fillMaxWidth().heightIn(max = most).fades(own, p.card).verticalScroll(own).padding(start = Std.INNER, end = Std.INNER, top = Std.GAP, bottom = Std.INNER), content = foot)
            }
            Spacer(Modifier.height(inset.calculateBottomPadding()))
        }
    }
}

/** What he needs when it falls fast: pause (or resume) and close everything. The server says which of them there is now. */
internal fun stopsOf(h: Home?): List<Can> {
    val all = if (Store.connected) h?.can.orEmpty() else listOf(Can("Pause trading", listOf("pause"), true), Can("Close everything", listOf("closeall"), true))
    return listOf("pause", "resume", "closeall").mapNotNull { k -> all.firstOrNull { it.ask == listOf(k) } }
}

/** What the sign under the number opens: what Axiom does now, and how he stops it. Each row leads to the same card and finger as every other action. */
@Composable
internal fun WorkSheet(p: Palette, inset: PaddingValues, onGone: () -> Unit) {
    val here = LocalContext.current
    val h = Live.home
    val made = !Store.connected
    val silent = !made && Live.trouble.isNotEmpty()
    val can = stopsOf(h)
    val open = if (made) Sample.positions.size else h?.positions?.size ?: 0
    val markets = if (made) Sample.MARKETS else h?.markets ?: 0
    val title = when {
        silent -> "Your server does not answer now"
        !made && h == null -> "Nothing has come from your server yet"
        h != null && !h.known -> "Axiom does not trade yet"
        h != null && h.paused.isNotEmpty() -> "Axiom is paused"
        markets == 0 -> "Axiom watches your account"      // (as the sign on Home says it)
        else -> "Axiom is working"
    }
    val words = when {
        silent -> "The app tries again by itself. Until it answers, what you touch here may not reach it."
        !made && h == null -> "It is being read. One moment."
        h != null && !h.known -> h.safe.ifEmpty { "It does not reach your exchange." }
        h != null && h.paused.isNotEmpty() -> "Nothing new is opened. Stops and targets keep working."
        else -> (if (markets == 0) "" else if (markets == 1) "It watches 1 market. " else "It watches $markets markets. ") + (if (open == 0) "No position is open." else if (open == 1) "1 position is open." else "$open positions are open.")
    }
    Below(p, inset, rememberScrollState(), onGone = onGone) { leave ->
        Tx(Ty.TITLE, title, p.ink)
        Tx(Ty.TEXT, words, p.mut, Modifier.padding(top = 2.dp, bottom = Std.GAP))
        if (h != null && h.known && can.isEmpty()) Tx(Ty.TEXT, "To stop something: Telegram or the terminal.", p.mut)
        else if (can.isNotEmpty() && waits(false)) Press(p, "Updating\u2026", quiet = true, on = false) { }
        else can.forEach { c ->
            val tone = if (c.red) p.down else p.ink
            Rule(p)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 72.dp).touch(p, out = 8.dp) {
                    tapped(here, c, false)
                    leave()
                }.padding(vertical = Std.ROW_V),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                SignOf(if (c.red) "close" else LineSigns.of(c), tone)
                Column(Modifier.weight(1f)) {
                    Tx(Ty.ROW, c.words, tone)
                    Tx(
                        Ty.NOTE,
                        when (c.ask[0]) {
                            "pause" -> "Nothing new is opened, stops stay"
                            "resume" -> "New trades may open again"
                            else -> if (Acts.may == true) "Shows a card first, then asks for your finger" else "Shows a card first, then asks for your yes"
                        },
                        p.mut,
                    )
                }
            }
        }
    }
}

/** What only his finger opened: the page itself, in the place of an answer in words. [ways]: its buttons belong to the end of it, and do not stand under it. */
@Composable
private fun Private(p: Palette, ways: Boolean) {
    val page = Acts.page ?: return
    Tx(Ty.TITLE, page.title, p.ink, Modifier.fillMaxWidth().padding(bottom = 4.dp), TextAlign.Center)
    page.blocks.forEachIndexed { i, it ->      // (a card on a card would only be a second edge: here a line parts them)
        if (i > 0) Rule(p)
        Column(Modifier.beyond(Std.INNER, Std.INNER)) { BlockCard(p, it, whole = true) { } }
    }
    if (ways) {
        Spacer(Modifier.height(Std.GAP))
        Ways(p)
    }
}

/** The button that leads on: the only one there is, or the one that says so. Where he chooses between answers none is blue: the app does not lean to one of them. */
private fun onward(all: List<Can>): Can? {
    val can = all.filter { it.words != "Cancel" && !it.words.startsWith("What is this") && !it.red }
    return can.singleOrNull() ?: can.lastOrNull { c -> listOf("Next", "Skip", "Start ", "Begin", "Go on", "Yes, go ahead").any { c.words.startsWith(it) } }
}

/** What can be done on such a page, and the way out of it. */
@Composable
private fun Ways(p: Palette) {
    val page = Acts.page ?: return
    val out = page.can.any { it.words == "Cancel" }      // a way out is there already: then no second one, and what goes on is the blue button
    Doing(p, page.can, his = true, main = if (out) onward(page.can) else null)
    if (!out) Press(p, "Close", quiet = true) { Acts.close() }
}

/** A title in the middle, its sentence under it, and over it the sign of how it went. [busy]: Axiom's own sign swings. */
@Composable
private fun Said(p: Palette, title: String, words: String, sign: String = "", busy: Boolean = false) {
    val long = words.length > 160      // a long answer is read from the left, and its title stands over it there
    Column(Modifier.fillMaxWidth().padding(bottom = Std.INNER), horizontalAlignment = if (long) Alignment.Start else Alignment.CenterHorizontally) {
        if (busy) Plumb(p, 40, busy = true)
        if (sign.isNotEmpty()) {
            val c = if (sign == "ok") p.up else if (sign == "close") p.down else p.acc
            Box(Modifier.size(48.dp).pill(c.copy(alpha = 0.16f), 24.dp), contentAlignment = Alignment.Center) { SignOf(sign, c) }
        }
        if (busy || sign.isNotEmpty()) Spacer(Modifier.height(Std.GAP))
        Tx(Ty.TITLE, title, p.ink, align = if (long) TextAlign.Start else TextAlign.Center)
        if (long) Listed(p, words, p.mut, Modifier.padding(top = 4.dp)) else Tx(Ty.TEXT, words, p.mut, Modifier.padding(top = 4.dp), TextAlign.Center)
    }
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
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Tx(Ty.NOTE, c.place, if (c.real) p.accInk else p.ink, Modifier.pill(if (c.real) p.acc else p.soft, 14.dp).padding(horizontal = 12.dp, vertical = 5.dp), weight = FontWeight.SemiBold)
        Tx(Ty.NOTE, "${left / 60}:${(left % 60).toString().padStart(2, '0')}", p.mut)
    }
    Tx(Ty.LARGE, c.title, p.ink, Modifier.padding(top = Std.GAP, bottom = 4.dp))
    c.rows.forEachIndexed { i, (k, v) -> Fact(p, k, v, i == 0) }
    if (c.rows.isNotEmpty()) Rule(p)
    Tx(Ty.TEXT, c.does, p.ink, Modifier.padding(top = Std.GAP))
    Tx(Ty.TEXT, c.not, p.mut, Modifier.padding(top = 4.dp, bottom = Std.INNER))
    if (Acts.words.isNotEmpty()) Tx(Ty.TEXT, Acts.words, p.down, Modifier.padding(bottom = Std.GAP))
    Press(p, c.yes, red = c.red) { Acts.yes(a) }
    Spacer(Modifier.height(Std.GAP))
    Press(p, "Cancel", quiet = true) { Acts.close() }
    Tx(Ty.NOTE, if (c.finger) "Confirm with your finger." else "First your finger here, then your yes in Telegram.", p.mut, Modifier.fillMaxWidth().padding(top = Std.GAP), TextAlign.Center)
}

/** On the page of settings: how he says yes on this phone. */
@Composable
fun ActCardOfSettings(p: Palette) {
    LaunchedEffect(Store.version, Acts.step) { Acts.look() }
    Sheet(p) {
        CardTitle(p, "How you confirm")
        Tx(
            Ty.TEXT, when (Acts.may) {
                true -> if (Acts.way == "finger") "You confirm each card with your finger. Telegram tells you each time." else "Your finger asks, and the yes comes in Telegram: so it is set there, in /app."
                false -> "First your finger here, then your yes in Telegram, on every card. Your finger alone is enough once you allow it with the button below."
                null -> "This app shows a card first, always. It holds no key of an exchange and cannot withdraw."
            },
            p.mut, Modifier.padding(top = 2.dp, bottom = if (Acts.may == false) Std.TITLE else 0.dp),
        )
        if (Acts.may == false) Press(p, "Confirm with my finger") { Acts.offer() }
    }
}
