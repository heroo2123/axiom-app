package axiom.lite.app.ui

import android.os.Build
import android.view.View
import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import axiom.lite.app.Ask
import axiom.lite.app.BuildConfig
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Forms
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Home
import axiom.lite.app.core.Item
import axiom.lite.app.core.Live
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Section
import axiom.lite.app.core.Setup
import axiom.lite.app.core.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun mix(a: Float, b: Float, q: Float) = a + (b - a) * q

/**
 * The one thing that moves between a row and its page: a box. At q = 0 it lies exactly on the row, at q = 1 it is the whole screen. The texts keep their real size
 * and stand in its top left corner; the row's words go early, the page's words come after them. So nothing is drawn twice and nothing is ever stretched.
 */
internal fun boxOf(row: Rect?, q: Float, pull: Float, whole: Size): Rect {
    val side = (pull * q * 0.06f).coerceIn(0f, whole.width * 0.07f)
    val full = Rect(side, pull * q, whole.width - side, whole.height + pull * q)
    val r = row ?: return full
    return Rect(mix(r.left, full.left, q), mix(r.top, full.top, q), mix(r.right, full.right, q), mix(r.bottom, full.bottom, q))
}

/** What is seen of the box: round while it is on its way, and at its start not over the header and the signs below, which lie above the row. */
internal class Seen(private val box: Rect, private val round: Float, private val top: Float, private val bottom: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = maxOf(box.top, top)
        val b = maxOf(t, minOf(box.bottom, size.height - bottom))
        return Outline.Rounded(RoundRect(box.left, t, box.right, b, CornerRadius(round)))
    }
}

@Composable
fun Root(a: MainActivity) {
    // dark, as it always was; light, or like the phone, when he chose that in Settings
    val dark = when (Store.text("look")) {
        "light" -> false
        "phone" -> isSystemInDarkTheme()
        else -> true
    }
    val p = if (dark) Night else Day
    LaunchedEffect(dark) { a.bars(dark) }
    Store.version      // (connected or not is read below: draws again when it changes)
    val view = LocalView.current
    LaunchedEffect(view) { if (Build.VERSION.SDK_INT >= 35) view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH }      // (counts only while something is drawn anew)
    Box(Modifier.fillMaxSize().background(p.bg)) {
        val ask = a.ask
        if (ask != null) Question(p, ask) else if (a.locked) Door(a, p) else if (!Store.connected && !a.tour) Welcome(a, p) else Inside(a, p)
    }
}

/**
 * Locked. Android's first picture is the frame of the sign in the middle of the screen; this takes over at the same place and size, the weight swings in and comes to rest,
 * the sign rises a little and the words come under it: 0.7 seconds, and a touch or the finger works from the first moment.
 */
@Composable
private fun Door(a: MainActivity, p: Palette) {
    val up = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (moves) up.animateTo(1f, tween(310, delayMillis = 370))
    }
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { a.unlock() }, contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer {
            translationY = -64.dp.toPx() * up.value
            scaleX = mix(1f, 0.92f, up.value)
            scaleY = scaleX
        }) { Plumb(p, 96, enter = true) }
        Column(
            Modifier.padding(horizontal = 24.dp).graphicsLayer {
                translationY = (56 + 10 * (1 - up.value)).dp.toPx()
                alpha = up.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T("Axiom", p.ink, Modifier, 28f, FontWeight.SemiBold)
            T(a.words.ifEmpty { "Locked. Touch here to open." }, p.mut, Modifier.padding(top = 8.dp), 15f, align = TextAlign.Center)
        }
    }
}

/** The very first start, and whenever no Axiom is connected: the weight swings in, then what this app is, and the one thing to do. */
@Composable
private fun Welcome(a: MainActivity, p: Palette) {
    val up = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (moves) up.animateTo(1f, tween(310, delayMillis = 370))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rise = maxHeight * 0.27f
        Box(Modifier.align(Alignment.Center).graphicsLayer {
            translationY = -rise.toPx() * up.value
            scaleX = mix(1f, 0.92f, up.value)
            scaleY = scaleX
        }) { Plumb(p, 96, enter = true) }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight * 0.73f - 60.dp).graphicsLayer {
                translationY = 14.dp.toPx() * (1 - up.value)
                alpha = up.value
            }.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                T("Axiom", p.ink, Modifier, 28f, FontWeight.SemiBold)
                T("Your account on your phone. Every action shows you a card first and needs your yes.", p.mut, Modifier.padding(top = 8.dp, bottom = 22.dp), 15f, align = TextAlign.Center)
                if (a.words.isNotEmpty()) T(a.words, p.ink, Modifier.padding(bottom = 18.dp), 15f, FontWeight.Medium, TextAlign.Center)
                Card(p, Modifier.fillMaxWidth()) {
                    T("Connect it to your Axiom", p.ink, size = 15f, weight = FontWeight.SemiBold)
                    T("In Telegram send /app to your Axiom and tap \u201cConnect this phone\u201d. There is nothing to type.", p.mut, Modifier.padding(top = 6.dp), 14f)
                    T("It does not open the app? Tap \u201cCopy the code\u201d there, then:", p.mut, Modifier.padding(top = 10.dp, bottom = 12.dp), 14f)
                    Press(p, "Paste the code") { a.paste() }
                }
                Spacer(Modifier.height(10.dp))
                Press(p, "Look around with made-up numbers", quiet = true) { a.tour = true }
            }
        }
    }
}

/** A question that fills the screen, with the two words that must be the same here and in his chat, if there are any. */
@Composable
private fun Question(p: Palette, q: Ask) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(WindowInsets.safeDrawing.asPaddingValues()).padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Plumb(p, 72)
            T(q.title, p.ink, Modifier.padding(top = 18.dp), 28f, FontWeight.SemiBold, align = TextAlign.Center, height = 1.2f)
            T(q.before, p.mut, Modifier.padding(top = 10.dp), 15f, align = TextAlign.Center)
            if (q.words.isEmpty()) Spacer(Modifier.height(10.dp))
            else Box(Modifier.padding(vertical = 22.dp).fillMaxWidth().pill(p.card, 20.dp).padding(vertical = 22.dp, horizontal = 12.dp), contentAlignment = Alignment.Center) {
                T(q.words, p.ink, size = 26f, weight = FontWeight.SemiBold, align = TextAlign.Center, height = 1.25f)
            }
            T(q.after, p.mut, Modifier.padding(bottom = 22.dp), 14f, align = TextAlign.Center)
            Press(p, q.yes) { q.onYes() }
            Spacer(Modifier.height(10.dp))
            Press(p, q.no, quiet = true) { q.onNo() }
        }
    }
}

/** What Home draws: his own numbers, or the made-up ones while no Axiom is connected. */
private class Shown(val caption: String, val total: Double, val quote: String, val curves: List<Curve>, val positions: List<Position>, val home: Home?, val note: String)

private val example = Shown("Made-up numbers, until you connect", Sample.TOTAL, "USDT", Sample.curves, Sample.positions, null, "")

private fun waiting(words: String) = listOf("Today", "Week", "Month", "All time").map { Curve(it, "", Curve.FLAT, Curve.FLAT, empty = words) { "" } }

/** Null: connected, and nothing has come yet. */
private fun shown(connected: Boolean, h: Home?, l: List<Curve>?, trouble: String): Shown? {
    if (!connected) return example
    if (h == null) return null
    val c = l ?: waiting("Reading your account's line")
    val last = c.firstOrNull { it.empty.isEmpty() }?.values?.last()?.toDouble()
    val old = if (trouble.isEmpty()) "" else "Not up to date: $trouble"
    return Shown((if (last != null) "Whole account" else "Futures balance") + (if (h.label.isEmpty()) "" else " \u00b7 ${h.label}"), last ?: h.equity, h.quote, c, h.positions, h, old)
}

@Composable
private fun Inside(a: MainActivity, p: Palette) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val connected = remember(Store.version) { Store.connected }
    val data = shown(connected, Live.home, Live.lines, Live.trouble)
    val all = data?.positions ?: emptyList()
    val inset = WindowInsets.safeDrawing.asPaddingValues()
    var tab by rememberSaveable { mutableStateOf(HOME) }                 // a sign of the bar: Home, what the server has (Pages.sections), Settings
    var seek by rememberSaveable { mutableStateOf("") }                // the page it opens with, from a line on Home
    var find by rememberSaveable { mutableStateOf(false) }              // the search lies over everything
    val more = Pages.sections.orEmpty()
    val section = more.firstOrNull { it.sign == tab }
    LaunchedEffect(more, tab) { if (tab != HOME && tab != SETTINGS && section == null) tab = HOME }      // (after a way back to an older Axiom)
    LaunchedEffect(connected) { if (!connected) Pages.sample(a.applicationContext) }      // while he looks around
    LaunchedEffect(section == null, find) { if (section == null && !find) Pages.look(emptySet()) }
    var check by rememberSaveable { mutableStateOf(false) }             // Settings: the page "Check this phone"
    var warm by remember { mutableStateOf<Position?>(null) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var period by rememberSaveable { mutableIntStateOf(0) }
    val q = remember { Animatable(if (open != null) 1f else 0f) }      // folded: 0 = the row, 1 = the page. One number drives everything
    val pull = remember { Animatable(0f) }                               // folded: how far the finger has pulled the page down
    val hand = remember { Animatable(0f) }                               // unfolded: how far the back gesture has gone
    val rows = remember { HashMap<String, Rect>() }                      // where each row lies: written while scrolling, so no state that would draw anything anew
    var aim by remember { mutableStateOf<Rect?>(null) }                  // the row the box grows from and goes back to
    val pages = remember { mutableMapOf<String, ScrollState>() }
    var big by rememberSaveable { mutableStateOf<String?>(null) }       // the chart that fills the screen: "" the balance, or a coin
    var bigFrom by remember { mutableStateOf<Rect?>(null) }
    val narrow = rememberScrollState()
    val right = rememberScrollState()

    fun show(id: String, wide: Boolean) {
        Knock.tap(view)
        if (open != id) pages[id] = ScrollState(0)
        scope.launch {
            pull.snapTo(0f)
            q.snapTo(if (wide) 1f else 0f)
            aim = rows[id]
            Live.moving = !wide
            try {
                open = id
                if (!wide) {
                    withFrameNanos { }      // the page is built and drawn first, still unseen; only then the movement begins
                    withFrameNanos { }
                    Frames.begin(if (Frames.counts["first"] == null) "first" else "open")
                    q.animateTo(1f, Springs.grow())
                    Frames.end()
                }
            } finally {
                Live.moving = false
            }
        }
    }

    fun back(wide: Boolean, speed: Float = 0f) {
        scope.launch {
            if (wide) {
                open = null
                hand.animateTo(0f, Springs.shrink())
            } else {
                aim = open?.let { rows[it] }
                Live.moving = true
                try {
                    Frames.begin("back")
                    q.animateTo(0f, Springs.shrink(), speed)      // caught on the way (another animateTo): the next lines are never reached
                    open = null
                    pull.snapTo(0f)
                    Frames.end()
                } finally {
                    Live.moving = false
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxHeight >= 480.dp
        val half = maxWidth / 2
        val whole = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        Turned(a, wide, open != null) { narrow.value }
        LaunchedEffect(narrow) {
            snapshotFlow { narrow.isScrollInProgress }.collect { if (it) Frames.begin("scroll") else Frames.end() }
        }
        LaunchedEffect(all, open) {      // the position he looks at was closed meanwhile
            if (open != null && data != null && all.none { it.id == open }) {
                open = null
                q.snapTo(0f)
            }
        }

        PredictiveBackHandler(enabled = open != null) { steps ->
            try {
                steps.collect { e: BackEventCompat -> if (wide) hand.snapTo(e.progress) else q.snapTo(1f - e.progress * 0.22f) }
                back(wide)
            } catch (c: CancellationException) {
                scope.launch { if (wide) hand.animateTo(0f, Springs.shrink()) else q.animateTo(1f, Springs.grow()) }
                throw c
            }
        }

        // The first page of a position costs the most: its code has never run and its texts were never measured. So it is built once behind the board, as good as unseen,
        // while nothing moves.
        LaunchedEffect(data != null, all.isNotEmpty(), wide) {
            val first = all.firstOrNull()
            if (warmed || wide || first == null) return@LaunchedEffect
            delay(900)
            for (i in 0 until 20) if (first.candles.isEmpty() && Live.candles[first.id] == null) delay(200)
            while (open != null || big != null || narrow.isScrollInProgress) delay(200)
            warm = first
            repeat(4) { withFrameNanos { } }
            warm = null
            warmed = true
        }
        warm?.let {
            PositionPage(p, it, remember { ScrollState(0) }, Modifier.graphicsLayer {
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = 0.01f
            }.clearAndSetSemantics { }, inset.calculateTopPadding(), inset.calculateBottomPadding(), true, onBack = { })
        }

        BackHandler(enabled = tab != HOME && open == null && big == null && !find) { if (check) check = false else tab = HOME }

        // ---- the board
        val rail = if (wide) 64.dp else 0.dp
        val home = Live.home
        if (tab == HOME && connected && home != null && !home.known) {      // a new server without a key: no number is known, and none is shown as 0
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = rail + 24.dp, end = 24.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 460.dp)) {
                    T("No numbers yet", p.ink, size = 28f, weight = FontWeight.SemiBold, tight = -0.025f, height = 1.15f)
                    T(home.safe.ifEmpty { "Axiom does not reach your exchange." }, p.mut, Modifier.padding(top = 6.dp, bottom = 16.dp), 15f)
                    SetupWaits(p, home)
                }
            }
        } else if (tab == HOME && data == null) {
            Column(Modifier.fillMaxSize().padding(start = rail + 24.dp, end = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                T(if (Live.trouble.isEmpty()) "Reading your account" else "No numbers yet", p.ink, size = 20f, weight = FontWeight.SemiBold, align = TextAlign.Center)
                T(plain(Live.trouble).ifEmpty { "A moment." }, p.mut, Modifier.padding(top = 8.dp), 15f, align = TextAlign.Center)
                if (Live.trouble.isNotEmpty()) Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    T("Is this phone on the internet? Your server goes on without the app, and Telegram shows the same numbers.", p.mut, Modifier.padding(top = 8.dp, bottom = 18.dp), 14f, align = TextAlign.Center)
                    Press(p, "Try again", quiet = true) { Live.again(only = true) }
                }
            }
        } else if (tab == HOME && data != null) {
            if (wide) {
                val come = remember { Animatable(1f) }
                LaunchedEffect(Unit) {
                    come.snapTo(0f)
                    come.animateTo(1f, Springs.sheet())
                }
                Row(Modifier.fillMaxSize()) {
                    // the number and its line stand still at the top, whatever is open on the right; the positions scroll below them
                    Column(
                        Modifier.width(half).fillMaxHeight().graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            translationX = (1f - come.value) * 90.dp.toPx()
                            alpha = come.value.coerceIn(0f, 1f)
                        }.padding(start = rail + 8.dp, end = 12.dp, top = inset.calculateTopPadding() + 60.dp),
                    ) {
                        Hero(p, data, period, null)
                        BalanceCard(p, data.curves, data.quote, period, { period = it }, compact = true) {
                            bigFrom = it
                            big = ""
                        }
                        Column(Modifier.weight(1f).padding(top = 12.dp).verticalScroll(narrow).padding(bottom = 32.dp)) { Rows(p, all, rows, open) { show(it, true) } }
                    }
                    // the right half stays where it is; only what stands in it changes
                    val step = with(LocalDensity.current) { 12.dp.roundToPx() }
                    AnimatedContent(
                        open,
                        Modifier.width(half).fillMaxHeight().graphicsLayer {
                            translationX = -hand.value * 28.dp.toPx()
                            alpha = 1f - 0.35f * hand.value
                        },
                        transitionSpec = {
                            val from = if (targetState == null) step else -step
                            (fadeIn(tween(160, 60)) + slideInHorizontally(tween(220, 40)) { from }) togetherWith fadeOut(tween(90)) using null
                        },
                        label = "right half",
                    ) { id ->
                        val o = all.firstOrNull { it.id == id }
                        if (o == null) {
                            Column(Modifier.fillMaxSize().verticalScroll(right).padding(start = 12.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = 40.dp)) {
                                Asks(p, data) { seek = it; find = true }
                                Beside(a, p, data, { seek = it; find = true }) { tab = SETTINGS }
                            }
                        } else {
                            PositionPage(p, o, pages.getOrPut(o.id) { ScrollState(0) }, Modifier, inset.calculateTopPadding(), inset.calculateBottomPadding(), false, onBack = { back(true) }, onFull = {
                                bigFrom = it
                                big = o.id
                            })
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(narrow).padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 96.dp)) {
                    Hero(p, data, period, narrow)
                    Asks(p, data) { seek = it; find = true }
                    BalanceCard(p, data.curves, data.quote, period, { period = it }) {
                        bigFrom = it
                        big = ""
                    }
                    Spacer(Modifier.height(12.dp))
                    Rows(p, all, rows, null) { show(it, false) }
                    Beside(a, p, data, { seek = it; find = true }) { tab = SETTINGS }
                }
            }
        } else if (section != null) {
            SectionScreen(p, section, wide, half, rail, inset, !find)
        } else if (check) {
            Checks(a, p, Modifier.fillMaxSize().padding(start = rail), inset) { check = false }
        } else {
            SettingsPage(a, p, Modifier.fillMaxSize().padding(start = rail), inset, { seek = "settings"; find = true }) { check = true }
        }

        // ---- above it: the header with the travelling number, and the two signs
        Header(p, wide, tab == HOME && !wide && data != null, data?.total ?: 0.0, narrow, inset.calculateTopPadding(), Modifier.width(if (wide) half else maxWidth).padding(start = rail))
        if (wide) {
            Column(Modifier.width(64.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Signs(p, tab, more) { tab = it; check = false }
            }
        } else {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.bg).padding(top = 6.dp, bottom = inset.calculateBottomPadding() + 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) { Signs(p, tab, more) { tab = it; check = false } }
        }

        if (more.isNotEmpty() && (wide || open == null)) Lens(p, Modifier.align(Alignment.TopEnd).padding(top = inset.calculateTopPadding() + 7.dp, end = 8.dp)) { seek = ""; find = true }

        // ---- folded: the page grows out of its row. Its width is that of the right half, so nothing in it moves when the phone opens
        val o = if (wide || tab != HOME) null else all.firstOrNull { it.id == open }
        if (o != null) {
            val r = aim
            val head = inset.calculateTopPadding() + 60.dp
            val foot = inset.calculateBottomPadding() + 68.dp
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * q.value.coerceIn(0f, 1f)) }) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val k = q.value.coerceIn(0f, 1f)
                        clip = true
                        shape = Seen(
                            boxOf(r, k, pull.value, whole), maxOf(4f * k * (1f - k), (pull.value / 200.dp.toPx()).coerceIn(0f, 1f) * k) * 26.dp.toPx(),
                            if (narrow.value > 0) mix(head.toPx(), 0f, k) else 0f, mix(foot.toPx(), 0f, k),
                        )
                    }.drawBehind {
                        drawRect(p.card)
                        drawRect(p.bg, alpha = (q.value * 3f).coerceIn(0f, 1f))
                    },
                ) {
                    if (r != null) {
                        PositionRow(
                            p, o,
                            Modifier.width(with(LocalDensity.current) { r.width.toDp() }).graphicsLayer {
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                val at = boxOf(r, q.value.coerceIn(0f, 1f), pull.value, whole)
                                translationX = at.left
                                translationY = at.top
                                alpha = (1f - q.value * 4f).coerceIn(0f, 1f)
                            },
                        )
                    }
                    PositionPage(
                        p, o, pages.getOrPut(o.id) { ScrollState(0) },
                        Modifier.graphicsLayer {
                            compositingStrategy = CompositingStrategy.ModulateAlpha      // no second picture of the whole screen only to fade it
                            val at = boxOf(r, q.value.coerceIn(0f, 1f), pull.value, whole)
                            translationX = at.left
                            translationY = at.top
                            alpha = ((q.value - 0.22f) * 3f).coerceIn(0f, 1f)
                        },
                        inset.calculateTopPadding(), inset.calculateBottomPadding(), true,
                        onBack = { back(false) },
                        onFull = {
                            bigFrom = it
                            big = o.id
                        },
                        onPull = { dy -> scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) } },
                        onLet = { v, far ->
                            if (pull.value > far || v > far * 5) back(false, -(v / (far * 12f)).coerceIn(0f, 6f)) else scope.launch { pull.animateTo(0f, Springs.page(), v) }
                        },
                        onCatch = {
                            if (q.targetValue == 0f) {
                                scope.launch { pull.animateTo(0f, Springs.page()) }
                                scope.launch { q.animateTo(1f, Springs.grow()) }
                            }
                        },
                    )
                }
            }
        }
        SetupOver(p, wide, inset) { seek = it; find = true }
        if (find) {
            Search(p, inset, seek, settings = {
                find = false
                check = false
                tab = SETTINGS
            }, home = {
                find = false
                tab = HOME
            }) { find = false }
        }
        val chart = big
        if (chart != null && data != null) {
            val pos = all.firstOrNull { it.id == chart }
            if (chart.isEmpty() || pos != null) Full(a, p, chart.ifEmpty { null }, pos, data.total, data.quote, bigFrom) { big = null } else big = null
        }
        if (Forms.open) FormPage(p, wide, inset)
        ActSheet(a, p, inset)
        if (wide && big == null && Acts.step == Acts.Step.REST && !Forms.open && !Setup.open) Box(Modifier.align(Alignment.Center).width(1.dp).fillMaxHeight().padding(vertical = 60.dp).background(p.line))
    }
}

/** ``scroll``: the number leaves for the header while he scrolls; null: it stands still. */
@Composable
private fun Hero(p: Palette, data: Shown, period: Int, scroll: ScrollState?) {
    val c = data.curves[period]
    val i = if (c.empty.isEmpty() && touched in c.values.indices) touched else -1
    T(if (i < 0) data.note.ifEmpty { data.caption } else c.labels(i), p.mut, size = 14f, lines = 1)
    val v = if (i < 0) data.total else c.values[i].toDouble()
    Row(
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.onGloballyPositioned { if (scroll != null && scroll.value == 0) heroAt = Rect(it.positionInRoot(), it.size.toSize()) }.graphicsLayer { alpha = if (scroll != null && scroll.value > 2) 0f else 1f },
    ) {
        Rolling(num(v), p, HERO, still = i >= 0)
        T(data.quote, p.mut, Modifier.padding(start = 7.dp, bottom = 7.dp), 15f, FontWeight.Medium)
    }
    val d = v - c.values[0] - if (i < 0) c.moved else 0.0
    Row(Modifier.padding(top = 4.dp, bottom = 14.dp)) {
        if (c.empty.isEmpty()) {
            T(signed(d), if (d < 0) p.down else p.up, size = 16f, weight = FontWeight.Medium)
            T(if (i < 0) "  ${c.words}" else "  since ${c.labels(0)}", p.mut, size = 16f, lines = 2)
        } else {
            T(" ", p.mut, size = 16f)
        }
    }
    Parts(p, data.home?.parts.orEmpty())
}

/** What the big number is made of, in the words of /status and the terminal. A touch shows where the money is. */
@Composable
private fun Parts(p: Palette, parts: List<Pair<String, Double>>) {
    if (parts.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    val line = parts.joinToString(" \u00b7 ") { (k, v) -> "${k.replaceFirstChar { it.uppercase() }} ${num(v, 0)}" }
    Column(
        Modifier.padding(bottom = 14.dp).fillMaxWidth().pill(p.card, 14.dp).clickable {
            Knock.tap(view)
            open = !open
        }.semantics { contentDescription = "Whole account: $line. Where the money is" }.padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(if (open) "Where the money is" else line, if (open) p.ink else p.mut, Modifier.weight(1f), 14f, if (open) FontWeight.SemiBold else FontWeight.Normal)
            Canvas(Modifier.padding(start = 10.dp).size(12.dp)) {      // it opens, and closes again
                val y = if (open) size.height * 0.66f else size.height * 0.34f
                val tip = if (open) size.height * 0.24f else size.height * 0.76f
                val path = Path().apply {
                    moveTo(size.width * 0.1f, y)
                    lineTo(size.width * 0.5f, tip)
                    lineTo(size.width * 0.9f, y)
                }
                drawPath(path, p.mut, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (open) {
            parts.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        T(k.replaceFirstChar { it.uppercase() }, p.ink, size = 14f, weight = FontWeight.Medium)
                        val about = when (k) {
                            "futures" -> "Autopilot and the bots trade with this"
                            "spot" -> "Coins and USDT; pots use this"
                            "Earn" -> "Lent to Binance, earns interest"
                            else -> ""
                        }
                        if (about.isNotEmpty()) T(about, p.mut, size = 13f)
                    }
                    T(num(v, 0), p.ink, size = 14f, weight = FontWeight.Medium)
                }
            }
        }
    }
}

private const val HERO = 42f
private const val HOME = "home"
private const val SETTINGS = "settings"
private var heroAt by mutableStateOf(Rect.Zero)

/** The big number travels into the header while he scrolls: only place, size and transparency change. */
@Composable
private fun Header(p: Palette, wide: Boolean, home: Boolean, total: Double, scroll: ScrollState, top: Dp, modifier: Modifier) {
    val start = heroAt
    val gone by remember(home) { derivedStateOf { home && scroll.value > 2 } }      // (the scroll itself is read only while drawing)
    Box(modifier.height(top + 60.dp)) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = if (wide) 1f else (scroll.value / 24.dp.toPx()).coerceIn(0f, 1f) }.background(p.bg))
        Row(Modifier.padding(top = top + 14.dp, start = 16.dp)) { Plumb(p, 32, busy = Store.connected && Live.home == null && Live.trouble.isEmpty(), enter = true) }
        if (gone && start != Rect.Zero) {
            T(
                num(total), p.ink,
                Modifier.graphicsLayer {
                    val k = ((scroll.value - 2) / 58.dp.toPx()).coerceIn(0f, 1f)
                    val e = k * k * (3 - 2 * k)
                    transformOrigin = TransformOrigin(0f, 0f)
                    val s = mix(1f, 19f / HERO, e)
                    scaleX = s
                    scaleY = s
                    val left = if (wide) 64.dp.toPx() else 0f
                    translationX = mix(start.left - left, 62.dp.toPx(), e)
                    translationY = mix((start.top - scroll.value).coerceAtLeast(0f), (top + 18.dp).toPx(), e)
                },
                HERO, FontWeight.SemiBold, lines = 1, tight = -0.04f, height = 1.12f,
            )
        }
    }
}

@Composable
private fun Signs(p: Palette, at: String, more: List<Section>, pick: (String) -> Unit) {
    val view = LocalView.current
    (listOf(HOME to "Home") + more.map { it.sign to it.name } + listOf(SETTINGS to "Settings")).forEach { (i, n) ->
        Column(
            Modifier.size(66.dp, 56.dp).clickable(interactionSource = null, indication = null) {
                Knock.tap(view)
                pick(i)
            },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Canvas(Modifier.size(56.dp, 30.dp).pill(if (i == at) p.accSoft else p.bg, 15.dp)) {
                val c = if (i == at) p.ink else p.mut
                val s = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val u = 1.dp.toPx()
                val ox = 16f * u
                val oy = 3f * u
                val path = Path()
                if (i == HOME) {
                    path.moveTo(ox + 4 * u, oy + 11 * u)
                    path.lineTo(ox + 12 * u, oy + 4 * u)
                    path.lineTo(ox + 20 * u, oy + 11 * u)
                    path.lineTo(ox + 20 * u, oy + 20 * u)
                    path.lineTo(ox + 4 * u, oy + 20 * u)
                    path.close()
                } else if (i == "trades") {      // up and down
                    path.moveTo(ox + 8 * u, oy + 20 * u)
                    path.lineTo(ox + 8 * u, oy + 5 * u)
                    path.moveTo(ox + 4 * u, oy + 9 * u)
                    path.lineTo(ox + 8 * u, oy + 5 * u)
                    path.lineTo(ox + 12 * u, oy + 9 * u)
                    path.moveTo(ox + 16 * u, oy + 5 * u)
                    path.lineTo(ox + 16 * u, oy + 20 * u)
                    path.moveTo(ox + 12.5f * u, oy + 16 * u)
                    path.lineTo(ox + 16 * u, oy + 20 * u)
                    path.lineTo(ox + 20 * u, oy + 16 * u)
                } else if (i == "agent") {      // a thought: a talk bubble with a point in it
                    path.addRoundRect(RoundRect(ox + 4 * u, oy + 5 * u, ox + 20 * u, oy + 16.5f * u, CornerRadius(4 * u)))
                    path.moveTo(ox + 9 * u, oy + 16.5f * u)
                    path.lineTo(ox + 9 * u, oy + 20 * u)
                    path.lineTo(ox + 13 * u, oy + 16.5f * u)
                    drawCircle(c, 1.3f * u, Offset(ox + 9.5f * u, oy + 10.8f * u))
                    drawCircle(c, 1.3f * u, Offset(ox + 14.5f * u, oy + 10.8f * u))
                } else if (i == "money") {      // a wallet
                    path.addRoundRect(RoundRect(ox + 3.5f * u, oy + 7 * u, ox + 20.5f * u, oy + 19.5f * u, CornerRadius(3 * u)))
                    path.moveTo(ox + 5 * u, oy + 7 * u)
                    path.lineTo(ox + 15.5f * u, oy + 4 * u)
                    path.lineTo(ox + 15.5f * u, oy + 7 * u)
                    drawCircle(c, 1.4f * u, Offset(ox + 16.5f * u, oy + 13.2f * u))
                } else if (i != SETTINGS) {      // a sign this version does not know yet
                    drawCircle(c, 5 * u, Offset(ox + 12 * u, oy + 12 * u), style = s)
                } else {
                    path.moveTo(ox + 4 * u, oy + 8 * u)
                    path.lineTo(ox + 12.5f * u, oy + 8 * u)
                    path.moveTo(ox + 17.5f * u, oy + 8 * u)
                    path.lineTo(ox + 20 * u, oy + 8 * u)
                    path.moveTo(ox + 4 * u, oy + 16 * u)
                    path.lineTo(ox + 6.5f * u, oy + 16 * u)
                    path.moveTo(ox + 11.5f * u, oy + 16 * u)
                    path.lineTo(ox + 20 * u, oy + 16 * u)
                    drawCircle(c, 2.5f * u, Offset(ox + 15 * u, oy + 8 * u), style = s)
                    drawCircle(c, 2.5f * u, Offset(ox + 9 * u, oy + 16 * u), style = s)
                }
                drawPath(path, c, style = s)
            }
            T(n, if (i == at) p.ink else p.mut, size = 12f, weight = FontWeight.Medium)
        }
    }
}

/** What waits for him, before everything else: folded under the big number, unfolded at the top of the right half. */
@Composable
private fun Asks(p: Palette, data: Shown, see: (String) -> Unit) {
    val h = data.home ?: return
    if (h.setup != null) SetupWaits(p, h)
    if (h.paused.isNotEmpty()) {
        Card(p) {
            T(plain(h.paused), p.ink, size = 15f, weight = FontWeight.Medium)
            T("Nothing new is opened. Stops and targets keep working.", p.mut, Modifier.padding(top = 4.dp, bottom = if (h.can.isEmpty()) 0.dp else 12.dp), 14f)
            Doing(p, h.can, first = true)
        }
        Spacer(Modifier.height(12.dp))
    }
    val now = h.next.filter { it.value in ASKS }
    if (now.isNotEmpty()) {
        Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { now.forEachIndexed { i, r -> LineRow(p, r, i > 0, see) } }
        Spacer(Modifier.height(12.dp))
    }
    if (h.needs > 0) {
        val c = LocalContext.current
        Card(p) {
            T(if (h.needs == 1) "1 thing waits for your yes" else "${h.needs} things wait for your yes", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T(if (h.needs == 1) "The card is in Telegram." else "The cards are in Telegram.", p.mut, Modifier.padding(top = 4.dp, bottom = 12.dp), 14f)
            Press(p, "Open Telegram", quiet = true) { openTelegram(c) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** What stands beside the picture: on the right when the phone is open, below it when it is folded. */
@Composable
private fun Beside(a: MainActivity, p: Palette, data: Shown, see: (String) -> Unit, toSettings: () -> Unit) {
    val h = data.home
    if (h == null) {
        TodayCard(p)
        Spacer(Modifier.height(12.dp))
        Press(p, "Connect your own Axiom") { a.tour = false }
        Spacer(Modifier.height(8.dp))
        Press(p, "See the first setup", quiet = true) { Setup.look(a.applicationContext) }
        Looks(p, "Connected to your own Axiom, you trade and change everything from here.")
        return
    }
    if (h.setup == null) SetupWaits(p, h)      // (the testing ground's card; a setup that waits stands above)
    if (h.app > BuildConfig.VERSION_CODE) {
        Card(p) {
            T("Version 0.${h.app} of this app is ready", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("Your own server has it.", p.mut, Modifier.padding(top = 4.dp, bottom = 12.dp), 14f)
            Press(p, "Update") { toSettings() }
        }
        Spacer(Modifier.height(12.dp))
    }
    val later = h.next.filter { it.value !in ASKS }      // the next day that matters (what asks him stands above)
    if (later.isNotEmpty()) {
        Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) { later.forEachIndexed { i, r -> LineRow(p, r, i > 0, see) } }
        Spacer(Modifier.height(12.dp))
    }
    h.agent?.let {
        Card(p) {
            T("The agent", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T(it.words.ifEmpty { it.state }, p.mut, Modifier.padding(top = 4.dp), 14f)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (h.bots.isNotEmpty()) Items(p, "Bots", h.bots)
    if (h.messages.isNotEmpty()) Items(p, "Last messages", h.messages)
    if (h.can.isEmpty()) Looks(p, "To trade or change something: Telegram or the terminal, until your Axiom is updated.") else if (h.paused.isEmpty()) Doing(p, h.can)
}

/** Said where he might look for a button: made-up numbers, or an older Axiom that takes no action from the app. */
@Composable
private fun Looks(p: Palette, words: String) {
    T(words, p.mut, Modifier.fillMaxWidth().padding(vertical = 10.dp), 13f, align = TextAlign.Center)
}

private var warmed = false

@Composable
private fun Items(p: Palette, title: String, list: List<Item>) {
    Card(p, pad = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)) {
        T(title, p.ink, Modifier.padding(bottom = 4.dp), 15f, FontWeight.SemiBold)
        list.forEach {
            Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    T(plain(it.title), p.ink, size = 14f, lines = 3)
                    T(it.under, p.mut, size = 13f, lines = 1)
                }
                if (it.value != null) T(signed(it.value), if (it.value < 0) p.down else p.up, size = 14f, weight = FontWeight.Medium)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Rows(p: Palette, all: List<Position>, rows: MutableMap<String, Rect>, picked: String?, pick: (String) -> Unit) {
    if (all.isEmpty()) {
        Card(p) {
            T("Nothing is open", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("When a trade opens, it shows up here.", p.mut, Modifier.padding(top = 4.dp), 14f)
        }
        Spacer(Modifier.height(12.dp))
        return
    }
    Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        all.forEachIndexed { i, o ->
            val lit by animateFloatAsState(if (picked == o.id) 1f else 0f, tween(160), label = "picked")
            PositionRow(
                p, o,
                Modifier.fillMaxWidth()
                    .onGloballyPositioned {      // its true place, also when a part of it is scrolled away (boundsInRoot would give only the part that is seen)
                        val r = Rect(it.positionInRoot(), it.size.toSize())
                        rows[o.id] = r
                    }
                    .drawBehind {
                        if (lit > 0f) {
                            val x = 8.dp.toPx()
                            val y = 4.dp.toPx()
                            drawRoundRect(p.accSoft, Offset(-x, y), Size(size.width + 2 * x, size.height - 2 * y), CornerRadius(14.dp.toPx()), alpha = lit)
                        }
                    }
                    .clickable(interactionSource = null, indication = null) { pick(o.id) },
            )
            if (i < all.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
    }
    Spacer(Modifier.height(12.dp))
}

/** One position as a row. The same thing stands in the list and in the box that grows out of it: at the start and at the end they are the same picture. */
@Composable
private fun PositionRow(p: Palette, o: Position, modifier: Modifier) {
    Column(modifier.padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Coin(p, o.id)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                T(o.name, p.ink, size = 15f, weight = FontWeight.Medium, lines = 1)
                T(o.by, p.mut, size = 13f, lines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                T(signed(o.result), if (o.result < 0) p.down else p.up, size = 15f, weight = FontWeight.Medium)
                T(price(o.now), p.mut, size = 13f)
            }
        }
        Rail(p, o, Modifier.padding(start = 46.dp, top = 8.dp))
    }
}

@Composable
fun Coin(p: Palette, id: String) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(p.soft), contentAlignment = Alignment.Center) { T(id, p.ink, size = 11f, weight = FontWeight.SemiBold) }
}

@Composable
private fun PositionPage(
    p: Palette, o: Position, scroll: ScrollState, modifier: Modifier, top: Dp, bottom: Dp, grip: Boolean,
    onBack: () -> Unit, onPull: (Float) -> Unit = {}, onLet: (Float, Float) -> Unit = { _, _ -> }, onCatch: () -> Unit = {}, onFull: (Rect?) -> Unit = {},
) {
    var far by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(o.id) { if (o.candles.isEmpty()) Live.want(o.id) }
    val drag = rememberDraggableState { onPull(it) }
    Column(
        modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { onCatch() }.verticalScroll(scroll)
            .padding(start = 12.dp, end = 16.dp, top = top, bottom = bottom + 40.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().drawBehind { far = 120.dp.toPx() }.draggable(drag, Orientation.Vertical, enabled = grip, onDragStopped = { v -> onLet(v, far) }),
        ) {
            Row(Modifier.height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clickable(interactionSource = null, indication = null) { onBack() }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(22.dp)) {
                        val u = size.width / 24f
                        val path = Path().apply {
                            moveTo(15 * u, 5 * u)
                            lineTo(8 * u, 12 * u)
                            lineTo(15 * u, 19 * u)
                        }
                        drawPath(path, p.ink, style = Stroke(1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                Coin(p, o.id)
                Spacer(Modifier.width(9.dp))
                T(o.name, p.ink, size = 17f, weight = FontWeight.SemiBold, lines = 1)
            }
            T(if (o.short) "Result now \u00b7 short: it earns when the price falls" else "Result now \u00b7 long: it earns when the price rises", p.mut, Modifier.padding(start = 4.dp), 14f)
            Row(Modifier.padding(start = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
                T(signed(o.result), if (o.result < 0) p.down else p.up, size = HERO, weight = FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
                T("USDT", p.mut, Modifier.padding(start = 7.dp, bottom = 7.dp), 15f, FontWeight.Medium)
            }
        }
        val place = remember { arrayOfNulls<Rect>(1) }
        Card(p, Modifier.onGloballyPositioned { place[0] = it.boundsInRoot() }.spread { onFull(place[0]) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(if (o.stop != null || o.target != null) "Price, and where it closes" else "Price", p.ink, Modifier.weight(1f), 15f, FontWeight.SemiBold)
                Sign(p, "Fill the screen", FULL) { onFull(place[0]) }
            }
            T("4-hour candles: hollow rose, filled fell", p.mut, Modifier.padding(top = 8.dp, bottom = 8.dp), 14f)
            val list = o.candles.ifEmpty { Live.candles[o.id] }
            if (list.isNullOrEmpty()) {
                Box(Modifier.fillMaxWidth().height(268.dp), contentAlignment = Alignment.Center) {
                    T(if (list == null) "Reading the prices" else "There are no prices for ${o.name} here.", p.mut, size = 14f, align = TextAlign.Center)
                }
            } else {
                Candles(p, o, list)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(p) {
            Fact(p, "Worth now", "${num(o.worth)} USDT")
            Fact(p, "Amount", "${amount(o.qty)} ${o.id}")
            Fact(p, if (o.short) "Sold at" else "Bought at", price(o.entry))
            if (o.stop != null) Fact(p, "Stop", price(o.stop))      // (no row says "none": the server does not send every order that lies at the exchange)
            if (o.target != null) Fact(p, "Target", price(o.target))
            if (o.why.isNotEmpty()) T(o.why, p.mut, Modifier.padding(top = 8.dp), 14f)
        }
        Live.home?.canPos?.get(o.id)?.let { (can, note) ->
            Spacer(Modifier.height(14.dp))
            Doing(p, can, note)
        }
    }
}

@Composable
fun Fact(p: Palette, a: String, b: String) {
    if (b.length > 10 && (a.length + b.length) * LocalDensity.current.fontScale > 32) return Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) { Named(p, a, b, p.ink, 15f, room = 0) }
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        T(a, p.ink, size = 15f)
        T(b, p.ink, size = 15f, weight = FontWeight.Medium)
    }
}
