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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import axiom.lite.app.Ask
import axiom.lite.app.BuildConfig
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Bars
import axiom.lite.app.core.Chat
import axiom.lite.app.core.Forms
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Goal
import axiom.lite.app.core.Guide
import axiom.lite.app.core.Home
import axiom.lite.app.core.Item
import axiom.lite.app.core.Live
import axiom.lite.app.core.Pages
import axiom.lite.app.core.SampleNumbers
import axiom.lite.app.core.Section
import axiom.lite.app.core.Setup
import axiom.lite.app.core.Store
import kotlin.math.abs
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
    val shape = LocalConfiguration.current
    LaunchedEffect(dark, shape) { a.bars(dark) }
    Store.version      // (connected or not is read below: draws again when it changes)
    val view = LocalView.current
    LaunchedEffect(view) { if (Build.VERSION.SDK_INT >= 35) view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH }      // (counts only while something is drawn anew)
    Box(Modifier.fillMaxSize().background(p.bg)) {
        val ask = a.ask
        if (ask != null) Question(p, ask, a.words) else if (a.locked) Door(a, p) else if (!Store.connected && !a.tour) Welcome(a, p) else Inside(a, p)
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
            Modifier.padding(horizontal = Std.PAGE).graphicsLayer {
                translationY = (56 + 10 * (1 - up.value)).dp.toPx()
                alpha = up.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Tx(Ty.LARGE, "Axiom", p.ink)
            Tx(Ty.TEXT, a.words.ifEmpty { "Locked. Touch here to open." }, p.mut, Modifier.padding(top = 4.dp), TextAlign.Center)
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
            }.padding(bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()).verticalScroll(rememberScrollState()).padding(horizontal = Std.PAGE).padding(bottom = Std.INNER),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Tx(Ty.LARGE, "Axiom", p.ink)
                Tx(Ty.TEXT, "Your account on your phone. Every action shows you a card first and needs your yes.", p.mut, Modifier.padding(top = 4.dp, bottom = Std.INNER), TextAlign.Center)
                if (a.words.isNotEmpty()) Tx(Ty.ROW, a.words, p.ink, Modifier.padding(bottom = Std.INNER), TextAlign.Center)
                Sheet(p) {
                    CardTitle(p, "Connect it to your Axiom")
                    Tx(Ty.TEXT, "In Telegram send /app to your Axiom and tap \u201cConnect this phone\u201d. There is nothing to type.", p.mut, Modifier.padding(top = 2.dp))
                    Tx(Ty.TEXT, "It does not open the app? Tap \u201cCopy the code\u201d there, then:", p.mut, Modifier.padding(top = 8.dp, bottom = Std.TITLE))
                    Press(p, "Paste the code") { a.paste() }
                }
                Spacer(Modifier.height(Std.GAP))
                Press(p, "Look around with made-up numbers", quiet = true) { a.tour = true }
            }
        }
    }
}

/** A question that fills the screen, with the two words that must be the same here and in his chat, if there are any. */
@Composable
private fun Question(p: Palette, q: Ask, said: String) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(WindowInsets.safeDrawing.asPaddingValues()).padding(horizontal = Std.PAGE, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Column(Modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Plumb(p, 72)
            Tx(Ty.LARGE, q.title, p.ink, Modifier.padding(top = Std.INNER), TextAlign.Center)
            Tx(Ty.TEXT, q.before, p.mut, Modifier.padding(top = 8.dp), TextAlign.Center)
            if (q.words.isEmpty()) Spacer(Modifier.height(8.dp))
            else Box(Modifier.padding(vertical = Std.INNER).fillMaxWidth().pill(p.card, Std.ROUND).padding(Std.INNER), contentAlignment = Alignment.Center) { Tx(Ty.LARGE, q.words, p.ink, align = TextAlign.Center) }
            if (q.after.isEmpty()) Spacer(Modifier.height(Std.INNER)) else Tx(Ty.TEXT, q.after, p.mut, Modifier.padding(bottom = Std.INNER), TextAlign.Center)
            if (said.isNotEmpty()) Tx(Ty.ROW, said, p.ink, Modifier.padding(bottom = Std.INNER), TextAlign.Center)
            Press(p, q.yes) { q.onYes() }
            if (q.no.isNotEmpty()) {
                Spacer(Modifier.height(Std.GAP))
                Press(p, q.no, quiet = true) { q.onNo() }
            }
        }
    }
}

/** What Home draws: his own numbers, or the made-up ones while no Axiom is connected. */
private class Shown(val caption: String, val total: Double, val quote: String, val curves: List<Curve>, val positions: List<Position>, val home: Home?, val note: String, val under: String, val owed: Double?)

private val example = Shown(
    "Whole account", Sample.TOTAL, "USDT", Sample.curves, Sample.positions, null, "", "Loans outstanding ${num(SampleNumbers.LOANS, 0)} USDT \u00b7 after loans ${num(Sample.TOTAL - SampleNumbers.LOANS, 0)} USDT", SampleNumbers.LOANS,
)

private fun waiting(words: String) = listOf("Today", "Week", "Month", "All time").map { Curve(it, "", Curve.FLAT, Curve.FLAT, empty = words) { "" } }

/** Null: connected, and nothing has come yet. */
private fun shown(connected: Boolean, h: Home?, l: List<Curve>?, trouble: String): Shown? {
    if (!connected) return example
    if (h == null) return null
    val c = l ?: waiting("Reading your account's line")
    val last = c.firstOrNull { it.empty.isEmpty() }?.values?.last()?.toDouble()
    val old = if (trouble.isEmpty()) "" else "Not up to date: $trouble"
    val name = if (last == null) "Futures balance" else if (h.gone.isEmpty()) "Whole account" else "Account, not all of it read"
    return Shown(name + (if (h.label.isEmpty()) "" else " \u00b7 ${h.label}"), last ?: h.equity, h.quote, c, h.positions, h, old, if (last == null) "" else h.under, h.owed)
}

@Composable
private fun Inside(a: MainActivity, p: Palette) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val connected = remember(Store.version) { Store.connected }
    val data = shown(connected, Live.home, Live.lines, Live.trouble)
    val all = data?.positions ?: emptyList()
    val inset = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()      // (without the keyboard: who writes over it says so himself)
    var tab by rememberSaveable { mutableStateOf(HOME) }                 // a sign of the bar: Home, what the server has (Pages.sections), Settings
    var start by rememberSaveable { mutableStateOf("") }               // the page a sign begins with, when the menu or a line on Home leads there
    var turn by rememberSaveable { mutableIntStateOf(0) }              // counts these ways, so that the same one works twice
    var again by rememberSaveable { mutableIntStateOf(0) }             // touches on the sign he is at already
    var menu by rememberSaveable { mutableStateOf(false) }             // the menu lies over everything
    var seek by rememberSaveable { mutableStateOf("") }                // the page it opens with, from a line on Home
    var find by rememberSaveable { mutableStateOf(false) }              // the search lies over everything
    val more = Pages.sections.orEmpty()
    val section = more.firstOrNull { it.sign == tab }
    val soon = tab != HOME && tab != SETTINGS && section == null      // Android ended the app in the background and built it anew: he is on a page of the server, and what the server has is not read yet
    LaunchedEffect(more, soon) {
        if (!soon) return@LaunchedEffect
        if (more.isEmpty()) delay(6000)      // (it comes in a moment, and then this begins anew)
        tab = HOME      // after a way back to an older Axiom
    }
    LaunchedEffect(connected) { if (!connected) Pages.sample(a.applicationContext) }      // while he looks around
    LaunchedEffect(tab, find, Guide.open) { if (tab == HOME && !find && !Guide.open) Pages.look(emptySet()) }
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
    var control by rememberSaveable { mutableStateOf(false) }          // the sheet under the sign: pause, resume, close everything
    val left = rememberScrollState()      // unfolded: a column of its own, so that folding finds the place again
    val right = rememberScrollState()

    fun search(k: String) {
        seek = k
        find = true
    }

    /** To a page by its key: what belongs to a sign of the bar stands there, everything else comes over it. */
    fun lead(k: String) {
        val s = more.firstOrNull { it.pages.any { (key, _) -> key == k } }
        if (k == HOME) {
            tab = HOME
            open = null
        } else if (k == SETTINGS || k == PHONE || k == CHECK) {
            start = if (k == SETTINGS) "" else k
            turn++
            tab = SETTINGS
        } else if (k == Guide.KEY) {
            Guide.start()
        } else if (k == SETUP) {
            Live.home?.setup?.let { Setup.open(it) }
        } else if (s == null) {
            search(k)
        } else {
            start = k
            turn++
            tab = s.sign
        }
    }

    LaunchedEffect(Chat.wish) {
        if (Chat.focus) {      // "Write to it": the chat's own field
            find = false
            Guide.later()
            lead(Chat.KEY)
        }
    }

    /** One of the five signs. The one he is at leads back to its beginning, and so does every one while the search lies over the pages. */
    fun sign(i: String) {
        find = false
        if (i != tab) {
            start = ""
            tab = i
        } else {
            again++
            if (i == HOME) {
                open = null
                scope.launch { narrow.animateScrollTo(0) }
                scope.launch { left.animateScrollTo(0) }
                scope.launch { right.animateScrollTo(0) }
            }
        }
    }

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

    val hidden = remember { Hides() }
    BoxWithConstraints(Modifier.fillMaxSize().nestedScroll(hidden)) {
        val wide = maxWidth >= 600.dp && maxHeight >= 480.dp
        val half = maxWidth / 2
        val whole = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        Turned(a, wide, open != null) { narrow.value }
        // a low window (the phone on its side): the signs go away while he scrolls down and come back when he scrolls up
        val low = maxHeight < 480.dp
        val down by animateFloatAsState(if (hidden.away && low) 1f else 0f, tween(if (moves) 200 else 0), label = "signs")
        LaunchedEffect(tab, find, open) { hidden.away = false }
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
            }.clearAndSetSemantics { }, inset, true, onBack = { }, onFind = { })
        }

        BackHandler(enabled = tab != HOME && big == null && !find && !menu && !control) { tab = HOME }

        // What lies under something else is not there for TalkBack either: under a card, the menu, a full chart and a form nothing, under the search and the setup the board.
        val top = menu || control || big != null || Forms.open || Acts.step != Acts.Step.REST
        val home = Live.home
        val (now, dot) = if (connected) nowOf(p, true) else "Working on ${Sample.MARKETS} markets" to p.up
        val lit = tab == HOME && data != null && (home == null || home.known)
        val air = if (!lit || data == null) Modifier.background(p.bg) else airOf(p, moodOf(p, data, period), inset.calculateTopPadding())
        val deep = with(LocalDensity.current) { 480.dp.toPx() }
        val near by remember(wide, deep) { derivedStateOf { (if (wide) left else narrow).value < deep } }      // the sign and the line are in sight
        val pulse = beat(lit && near && !top && !find && !Setup.open && !Guide.open && (wide || open == null) && dot != p.btc && dot != p.mut)
        val out = if (wide) Std.PAGE else (maxWidth - minOf(560.dp, maxWidth - Std.PAGE * 2)) / 2      // from the page's words to the edge of the screen
        Box(under(top || find || Setup.open || Guide.open)) {
            // ---- the board
            if (lit) Box(Modifier.fillMaxSize().then(air))
            if (tab == HOME && connected && home != null && !home.known) {      // a new server without a key: no number is known, and none is shown as 0
                OnePage(inset, rememberScrollState(), true) {
                    Sheet(p) {
                        CardTitle(p, "No numbers yet")
                        Tx(Ty.TEXT, home.safe.ifEmpty { "Axiom does not reach your exchange." }, p.mut, Modifier.padding(top = 2.dp))
                    }
                    Spacer(Modifier.height(Std.GAP))
                    SetupWaits(p, home)
                }
            } else if (tab == HOME && data == null) {
                OnePage(inset, rememberScrollState(), true) {
                    if (Live.trouble.isEmpty()) {
                        if (Live.reading) {
                            Sheet(p) {
                                CardTitle(p, "Reading your account")
                                Tx(Ty.TEXT, "Your server is putting the numbers together for this phone. They appear here by themselves, usually within a minute.", p.mut, Modifier.padding(top = 2.dp))
                            }
                            Spacer(Modifier.height(Std.GAP))
                        }
                        Skeleton(p)
                    } else Sheet(p) {
                        CardTitle(p, "No numbers yet")
                        Tx(Ty.TEXT, plain(Live.trouble).replaceFirstChar { it.uppercase() }.trimEnd('.') + ".", p.mut, Modifier.padding(top = 2.dp))
                        Tx(Ty.TEXT, (if (Live.away) "Is this phone on the internet? " else "") + "Your server goes on without the app, and Telegram shows the same numbers.", p.mut, Modifier.padding(top = 8.dp, bottom = Std.TITLE))
                        Press(p, "Try again") { Live.again(only = true) }
                    }
                }
            } else if (tab == HOME && data != null) CompositionLocalProvider(LocalGlass provides true) {
                val line: @Composable () -> Unit = {
                    AccountLine(p, data.curves, data.quote, period, out, if (wide) Std.PAGE / 2 else out, pulse, { period = it }) {
                        bigFrom = it
                        big = ""
                    }
                }
                val tools: @Composable () -> Unit = { Tools(p, Pages.menu.flatMap { it.second }, ::lead) { menu = true } }
                if (wide) {
                    // left what the account is worth, right what is open and what else there is; a position he taps takes the right column
                    val step = with(LocalDensity.current) { 12.dp.roundToPx() }
                    Row(Modifier.fillMaxSize()) {
                        Half(true, inset, left, true) {
                            Hero(p, data, period, null)
                            WorkLine(p, now, dot, pulse) { control = true }
                            line()
                            Parts(p, partsOf(data), data)
                        }
                        AnimatedContent(
                            open,
                            Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                                translationX = -hand.value * 28.dp.toPx()
                                alpha = 1f - 0.35f * hand.value
                            },
                            transitionSpec = {
                                val from = if (targetState == null) -step else step
                                (fadeIn(tween(200, 50)) + slideInHorizontally(tween(250)) { from }) togetherWith fadeOut(tween(90)) using null
                            },
                            label = "right half",
                        ) { id ->
                            val o = all.firstOrNull { it.id == id }
                            Row(Modifier.fillMaxSize()) {
                                if (o == null) {
                                    Half(false, inset, right, true) {
                                        Asks(p, data, ::lead)
                                        Rows(p, all, rows) { show(it, true) }
                                        tools()
                                        Beside(a, p, data, ::lead)
                                    }
                                } else {
                                    Half(false, inset, pages.getOrPut(o.id) { ScrollState(0) }, true) {
                                        ColTitle(p, o.name) { back(true) }
                                        if (all.size in 2..6) {      // from one position to the next, without the way back
                                            Choice(p, all.map { it.id }, all.indexOf(o)) { open = all[it].id }
                                            Spacer(Modifier.height(Std.GAP))
                                        }
                                        PositionFigure(p, o)
                                        PositionBody(p, o) {
                                            bigFrom = it
                                            big = o.id
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Box(under(open != null)) {      // (his position lies over it)
                        OnePage(inset, narrow, true) {
                            Hero(p, data, period, narrow)
                            WorkLine(p, now, dot, pulse) { control = true }
                            Asks(p, data, ::lead)
                            line()
                            Rows(p, all, rows) { show(it, false) }
                            tools()
                            Parts(p, partsOf(data), data)
                            Beside(a, p, data, ::lead)
                        }
                    }
                }
            } else if (soon) {
                OnePage(inset, rememberScrollState(), true) { Skeleton(p) }
                TopBar(p, inset.calculateTopPadding(), null, true, onLeft = { menu = true }, onFind = null)
            } else {
                SectionScreen(p, section ?: Section("Settings", SETTINGS, listOf(SETTINGS to "Settings")), start, turn, again, wide, inset, !find && !Guide.open, { menu = true }) { search("") }
            }

            // ---- above it: the header of Home with the travelling number
            if (tab == HOME) {
                val look: (() -> Unit)? = if (more.isEmpty()) null else ({ search("") })
                if (!wide && data != null) Box(if (open != null) Modifier.clearAndSetSemantics { } else Modifier) { HomeBar(p, inset, data.total, narrow, air, { menu = true }, look) }
                else TopBar(p, inset.calculateTopPadding(), null, Store.connected && Live.home == null && Live.trouble.isEmpty(), enter = true, ground = air, onLeft = { menu = true }, onFind = look)
            }

            // ---- folded: the page grows out of its row. Its width is that of the right half, so nothing in it moves when the phone opens
            val o = if (wide || tab != HOME) null else all.firstOrNull { it.id == open }
            if (o != null) {
                val r = aim
                val head = inset.calculateTopPadding() + Std.HEAD
                val foot = inset.calculateBottomPadding() + Std.BAR
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * q.value.coerceIn(0f, 1f)) }) {
                    Box(
                        Modifier.fillMaxSize().graphicsLayer {
                            val k = q.value.coerceIn(0f, 1f)
                            clip = true
                            shape = Seen(
                                boxOf(r, k, pull.value, whole), maxOf(4f * k * (1f - k), (pull.value / 200.dp.toPx()).coerceIn(0f, 1f) * k) * 26.dp.toPx(),
                                if (narrow.value > 0) mix(head.toPx(), 0f, k) else 0f, foot.toPx() * (1f - down),
                            )
                        }.drawBehind {
                            drawRect(p.card)
                            drawRect(p.bg, alpha = (q.value * 3f).coerceIn(0f, 1f))
                        },
                    ) {
                        if (r != null) {
                            val row = with(LocalDensity.current) { r.width.toDp() }
                            PositionRow(
                                p, o, laneOf(all, row),
                                Modifier.width(row).graphicsLayer {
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
                            inset, true,
                            onBack = { back(false) }, onFind = { search("") },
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
        }
        Box(under(top)) {
            GuideOver(p, wide, inset, !find) { k ->
                if (k == HOME || k == SETTINGS || k == Chat.KEY || k.startsWith(":")) {      // these have their own place in the app; everything else opens over the guide, and back leads into it again
                    Guide.later()
                    lead(k)
                } else {
                    search(k)
                }
            }
            SetupOver(p, wide, inset, ::search)
            if (find) {
                Search(p, wide, inset, seek, settings = {
                    find = false
                    Guide.later()
                    lead(it.ifEmpty { SETTINGS })
                }, home = {      // to what the button on Home does: the sheet with Pause and Close everything
                    find = false
                    Guide.later()
                    lead(HOME)
                    scope.launch { narrow.scrollTo(0) }
                    scope.launch { left.scrollTo(0) }
                    control = true
                }) { find = false }
            }
        }
        // ---- the five signs, over every page; a form, the setup, a full chart and the menu lie over them
        if (!Setup.open && !Guide.open) BottomBar(
            p, inset, if (!find) tab else if (seek.startsWith("set-")) SETTINGS else "", more,
            Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = down * size.height }.then(if (top) Modifier.clearAndSetSemantics { } else Modifier), ::sign,
        )
        if (menu) {
            val (state, light) = nowOf(p, connected)
            val old = more.map { Goal(it.pages[0].first, it.name, it.sign) }
            // (an older Axiom names no menu: then the pages of the bar are it; the settings have their place at the foot of the menu)
            val groups = Pages.menu.map { (n, rows) -> n to rows.filter { it.key != SETTINGS } }.filter { it.second.isNotEmpty() }.ifEmpty { listOf("Everyday" to old) }
            SideMenu(
                p, inset, if (connected) Live.home?.label?.ifEmpty { null } ?: "Your Axiom" else "Made-up numbers", state, light,
                listOf(groups[0].first to listOf(Goal(HOME, "Home", "home")) + groups[0].second) + groups.drop(1),
                if (section != null) section.pages[0].first else if (tab == HOME) HOME else "", ::lead,
                onSettings = { lead(SETTINGS) }, onLock = if (connected) ({ a.lockNow() }) else null,
            ) { menu = false }
        }
        if (control) WorkSheet(p, inset) { control = false }
        val chart = big
        if (chart != null && data != null) {
            val pos = all.firstOrNull { it.id == chart }
            if (chart.isEmpty() || pos != null) Full(a, p, chart.ifEmpty { null }, pos, data.total, data.quote, bigFrom) { big = null } else big = null
        }
        if (Forms.open) Box(under(Acts.step != Acts.Step.REST)) { FormPage(p, wide, inset) }
        ActSheet(a, p, inset)
    }
}

/** The whole screen; [hidden]: something lies over it. */
private fun under(hidden: Boolean): Modifier = if (hidden) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()

/** What Axiom does now, in a few words and a colour: under the number, and at the head of the menu. */
private fun nowOf(p: Palette, connected: Boolean): Pair<String, Color> {
    val h = Live.home
    val n = (h?.needs ?: 0) + (h?.next?.count { it.value in ASKS } ?: 0)
    return when {
        !connected -> "Not connected" to p.mut
        Live.trouble.isNotEmpty() -> "Your server does not answer now" to p.btc
        h == null -> "Reading" to p.mut
        h.paused.isNotEmpty() -> "Paused" to p.btc
        n > 0 -> (if (n == 1) "1 thing waits for you" else "$n things wait for you") to p.acc
        else -> (if (h.markets == 0) "Watching your account" else if (h.markets == 1) "Working on 1 market" else "Working on ${h.markets} markets") to p.up
    }
}

/** What the shown period brought; null: nothing is known. */
private fun Shown.brought(period: Int): Double? = curves[period].let { if (it.empty.isEmpty()) total - it.values[0] - it.moved else null }

/** The colour of the light: up, down or paused. None where the numbers are old, and for all time, which is "what if": nobody earned it. */
private fun moodOf(p: Palette, data: Shown, period: Int): Color? {
    if (data.note.isNotEmpty()) return null
    if (data.home?.paused.orEmpty().isNotEmpty()) return p.btc
    val d = data.brought(period) ?: return null
    return if (data.curves[period].real > 0 || abs(d) < 0.005) null else if (d < 0) p.down else p.up
}

/** Where the money is: from the server, or in the made-up account from its page "Money", so that both say the same. */
private fun partsOf(data: Shown): List<Pair<String, Double>> =
    data.home?.parts ?: (Pages.pages["money"]?.blocks?.firstNotNullOfOrNull { it.drawing as? Bars })?.rows?.map { it.name to it.value }.orEmpty()

@Composable
private fun WorkLine(p: Palette, words: String, c: Color, beat: State<Float>, go: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) { WorkSign(p, words, c, beat, go) }
}

/** What the account is worth. [scroll]: the number leaves for the header while he scrolls; null: it stands still. */
@Composable
private fun Hero(p: Palette, data: Shown, period: Int, scroll: ScrollState?) {
    val c = data.curves[period]
    val i = if (c.empty.isEmpty() && touched in c.values.indices) touched else -1
    val v = if (i < 0) data.total else c.values[i].toDouble()
    val d = if (i < 0) data.brought(period) ?: 0.0 else v - c.values[0]
    val text = num(v)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Tx(Ty.NOTE, if (i < 0) data.note.ifEmpty { data.caption } else c.labels(i), p.mut, align = TextAlign.Center, lines = 2)
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val beside = 6.dp
            val unit = with(LocalDensity.current) { beside.toPx() + data.quote.length * 11.5f * density * fontScale }
            val size = fitted(text, Ty.HERO, constraints.maxWidth - unit)
            val seen = Modifier.graphicsLayer { alpha = if (scroll != null && scroll.value > 2) 0f else 1f }
            Row(horizontalArrangement = Arrangement.spacedBy(beside)) {
                Rolling(
                    text, p, Ty.HERO, size,
                    seen.onGloballyPositioned {
                        if (scroll != null && scroll.value == 0) {
                            heroAt = Rect(it.positionInRoot(), it.size.toSize())
                            heroSize = size
                        }
                    }.alignByBaseline(),
                    said = "$text ${data.quote}", still = i >= 0,
                )
                Tx(Ty.ROW, data.quote, p.mut, seen.alignByBaseline().clearAndSetSemantics { }, lines = 1)      // (it is said with the number)
            }
        }
        // directly under it what is owed: a number of now, so it steps back while the finger is on another day, and keeps its place; two short lines, so that no unit stands alone on a folded phone
        if (data.under.isNotEmpty()) Tx(Ty.NOTE, data.under.replace(" \u00b7 after loans ", "\nAfter loans "), p.mut, Modifier.graphicsLayer { alpha = if (i < 0) 1f else 0f }.padding(bottom = 4.dp), TextAlign.Center)
        if (c.empty.isEmpty()) BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(if (c.real > 0) p.ink else if (d < 0) p.down else p.up, fontWeight = FontWeight.Medium)) { append(signed(d)) }      // (all time is "what if": nobody earned it, so it is not green)
                append(" ${data.quote} ${if (i < 0) c.words else "since ${c.labels(0)}"}")
            }, style = style(p.mut, 15f, align = TextAlign.Center, height = 1.6f),
        ) else Spacer(Modifier.height(24.dp))      // nothing to say about this period yet: the picture says why, and keeps its place
    }
}

/** What the big number is made of, in the words of /status and the terminal: one bar, and its parts under it. A touch names each with its meaning. */
@Composable
private fun Parts(p: Palette, parts: List<Pair<String, Double>>, data: Shown) {
    val sum = parts.sumOf { maxOf(0.0, it.second) }
    if (parts.isEmpty() || sum <= 0) return
    var open by rememberSaveable { mutableStateOf(false) }
    val all = parts.sortedByDescending { it.second }
    val few = if (all.size > 4) all.take(3) + ("Other" to all.drop(3).sumOf { it.second }) else all
    Card(p, pad = PaddingValues(start = Std.INNER, end = Std.INNER, top = Std.INNER, bottom = if (open) Std.LIST else Std.INNER)) {      // (a row brings room of its own)
        CardTitle(p, "Where the money is") { EndSign(p, if (open) "less" else "more", if (open) "Show less" else "Show all of it") { open = !open } }
        Canvas(Modifier.padding(top = Std.TITLE, bottom = if (open) Std.TITLE - Std.ROW_V else Std.TITLE).fillMaxWidth().height(12.dp)) {
            val room = size.width - (few.size - 1) * 3.dp.toPx()
            var x = 0f
            few.forEachIndexed { i, (_, v) ->
                val w = (maxOf(0.0, v) / sum * room).toFloat().coerceAtLeast(6.dp.toPx())
                drawRoundRect(p.acc, Offset(x, 0f), Size(w.coerceAtMost((size.width - x).coerceAtLeast(0f)), size.height), CornerRadius(3.dp.toPx()), alpha = SHADES[i.coerceAtMost(SHADES.size - 1)])
                x += w + 3.dp.toPx()
            }
        }
        if (open) {
            all.forEachIndexed { i, (k, v) ->
                if (i > 0) Rule(p)
                RowOf(
                    p, k.replaceFirstChar { it.uppercase() }, when (k.lowercase()) {
                        "futures" -> "Autopilot and the bots trade with this"
                        "spot" -> "Coins and USDT; pots use this"
                        "earn" -> "Lent to Binance, earns interest"
                        "pledged for loans" -> "Yours, but held by Binance until the loan is repaid"
                        else -> ""
                    }, num(v, 0),
                )
            }
            data.owed?.let { o ->
                val gross = parts.sumOf { Math.round(it.second) }      // (the rows as they are shown add up)
                Rule(p)
                RowOf(p, "Loans outstanding", "Not taken off above", num(o, 0))
                Rule(p)
                RowOf(p, "After loans", "What is left when all of it is repaid", num((gross - Math.round(o)).toDouble(), 0))
            }
            if (data.owed == null && data.under.isNotEmpty()) Tx(Ty.NOTE, data.under, p.mut, Modifier.padding(vertical = Std.ROW_V))      // (the loans could not be read: said, never shown as none)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                few.forEachIndexed { i, (k, v) ->
                    val side = if (i == 0) Alignment.Start else if (i == few.size - 1) Alignment.End else Alignment.CenterHorizontally
                    Column(horizontalAlignment = side) {
                        Tx(Ty.NOTE, k.replaceFirstChar { it.uppercase() }, p.mut, lines = 1)
                        Tx(Ty.ROW, num(v, 0), p.ink, lines = 1)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(Std.GAP))
}

private val SHADES = listOf(1f, 0.7f, 0.45f, 0.25f)
private const val HOME = "home"

private var heroAt by mutableStateOf(Rect.Zero)
private var heroSize by mutableFloatStateOf(Ty.HERO.size)      // smaller where the number did not fit

/** Home's header: the big number travels into its middle while he scrolls, and the sign makes room for it. Only place, size and transparency change. */
@Composable
private fun HomeBar(p: Palette, inset: PaddingValues, total: Double, scroll: ScrollState, air: Modifier, onMenu: () -> Unit, onFind: (() -> Unit)?) {
    val gone by remember { derivedStateOf { scroll.value > 2 } }      // (the scroll itself is read only while drawing)
    fun way(px: Float): Float {
        val k = ((scroll.value - 2) / px).coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }
    val view = LocalView.current
    val top = inset.calculateTopPadding()
    val made = !Store.connected
    TopBar(
        p, top, null, Store.connected && Live.home == null && Live.trouble.isEmpty(), enter = true, logo = Modifier.graphicsLayer { alpha = 1f - (way(64.dp.toPx()) * 1.6f).coerceIn(0f, 1f) }, ground = air, onLeft = onMenu, onFind = onFind,
    ) {
        val start = heroAt
        val large = heroSize
        val text = num(total)
        if (gone && start != Rect.Zero) BasicText(
            buildAnnotatedString {
                append(text.substringBeforeLast('.'))
                withStyle(SpanStyle(p.mut)) { append("." + text.substringAfterLast('.')) }
            },
            Modifier.align(Alignment.Center).graphicsLayer {
                val e = way(64.dp.toPx())
                val s = mix(1f, Ty.TITLE.size / large, e)
                scaleX = s
                scaleY = s
                val middle = (top + Std.HEAD / 2).toPx()
                translationX = mix(start.center.x - view.width / 2f, 0f, e)
                translationY = mix((start.center.y - scroll.value).coerceAtLeast(middle) - middle, if (made) UNDER_MARK.toPx() else 0f, e)
            },
            style(p.ink, large, Ty.HERO.weight, tight = Ty.HERO.tight, height = Ty.HERO.line / Ty.HERO.size), softWrap = false, maxLines = 1,
        )
    }
}

/** The five signs, on the closed and on the open phone. */
@Composable
private fun BottomBar(p: Palette, inset: PaddingValues, at: String, more: List<Section>, modifier: Modifier, pick: (String) -> Unit) {
    val tabs = (1.4f / LocalDensity.current.fontScale).coerceAtMost(1f)      // a fifth of the width is what a name has: beyond that its letters grow no more, and none is cut
    Column(modifier.fillMaxWidth().background(p.bg)) {
        Rule(p)
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = inset.calculateBottomPadding() + 4.dp)) {
            (listOf(HOME to "Home") + more.map { it.sign to it.name } + listOf(SETTINGS to "Settings")).forEach { (i, n) ->
                Column(
                    Modifier.weight(1f).height(56.dp).touch(p, round = 16.dp) { pick(i) }.semantics {
                        role = Role.Tab
                        selected = i == at
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Box(Modifier.size(56.dp, 30.dp).pill(if (i == at) p.accSoft else Color.Transparent, 15.dp), contentAlignment = Alignment.Center) { SignOf(i, if (i == at) p.ink else p.mut) }
                    T(n, if (i == at) p.ink else p.mut, size = Ty.TAB.size * tabs, weight = Ty.TAB.weight, lines = 1, height = Ty.TAB.line / Ty.TAB.size)
                }
            }
        }
    }
}

/** What waits for him, before everything else: folded under the big number, unfolded at the top of the right column. */
@Composable
private fun Asks(p: Palette, data: Shown, see: (String) -> Unit) {
    val h = data.home ?: return
    if (h.setup != null) SetupWaits(p, h)
    if (h.paused.isNotEmpty()) {
        Sheet(p) {
            CardTitle(p, plain(h.paused))
            Tx(Ty.TEXT, "Nothing new is opened. Stops and targets keep working.", p.mut, Modifier.padding(top = 2.dp))
            stopsOf(h).firstOrNull { it.ask[0] == "resume" }?.let {
                Spacer(Modifier.height(Std.TITLE))
                Quick(p, it, Modifier)
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }
    val now = h.next.filter { it.value in ASKS }
    if (now.isNotEmpty()) {
        RowCard(p) {
            now.forEachIndexed { i, r ->
                if (i > 0) Rule(p)
                LineRow(p, r, now.any { it.go.isNotEmpty() }, go = see)
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }
    if (h.needs > 0) {
        val c = LocalContext.current
        Sheet(p) {
            CardTitle(p, if (h.needs == 1) "1 thing waits for your yes" else "${h.needs} things wait for your yes")
            Tx(Ty.TEXT, if (h.needs == 1) "The card is in Telegram." else "The cards are in Telegram.", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
            Press(p, "Open Telegram", quiet = true) { openTelegram(c) }
        }
        Spacer(Modifier.height(Std.GAP))
    }
}

/** What stands after the positions. */
@Composable
private fun Beside(a: MainActivity, p: Palette, data: Shown, see: (String) -> Unit) {
    val h = data.home
    if (h == null) {
        TodayCard(p)
        Spacer(Modifier.height(Std.GAP))
        Press(p, "Connect your own Axiom") { a.tour = false }
        Spacer(Modifier.height(Std.GAP))
        Press(p, "See the first setup", quiet = true) { Setup.look(a.applicationContext) }
        Looks(p, "Connected to your own Axiom, you trade and change everything from here.")
        return
    }
    if (h.setup == null) SetupWaits(p, h)      // (the testing ground's card; a setup that waits stands above)
    if (h.app > BuildConfig.VERSION_CODE) {
        Sheet(p) {
            CardTitle(p, "Version 0.${h.app} of this app is ready")
            Tx(Ty.TEXT, "Your own server has it.", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
            Press(p, "Update") { see(PHONE) }
        }
        Spacer(Modifier.height(Std.GAP))
    }
    val later = h.next.filter { it.value !in ASKS }      // the next day that matters (what asks him stands above)
    if (later.isNotEmpty() || h.agent != null) {
        RowCard(p) {
            later.forEachIndexed { i, r ->
                if (i > 0) Rule(p, Std.SIGN + Std.SIGN_GAP)
                RowOf(p, r.title, r.under, r.value, sign = "calendar", arrows = true, go = if (r.go.isEmpty()) null else ({ see(r.go) }))
            }
            h.agent?.let {
                if (later.isNotEmpty()) Rule(p, Std.SIGN + Std.SIGN_GAP)
                RowOf(p, "The agent", it.words.ifEmpty { it.state }, sign = "agent", arrows = true, go = { see("agent") })
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }
    if (h.bots.isNotEmpty()) Items(p, "Bots", h.bots) { see("bots") }
    if (h.messages.isNotEmpty()) Items(p, "Last messages", h.messages) { see("messages") }
    if (h.can.isEmpty()) Looks(p, "To trade or change something: Telegram or the terminal, until your Axiom is updated.")
    else Doing(p, h.can - stopsOf(h).toSet())      // (those stand in the sheet under the number)
}

/** Whether the five signs are away: he scrolls down. Only a low window asks. */
private class Hides : NestedScrollConnection {
    var away by mutableStateOf(false)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y < -2f) away = true else if (available.y > 2f) away = false
        return Offset.Zero
    }
}

/** Said where he might look for a button: made-up numbers, or an older Axiom that takes no action from the app. */
@Composable
private fun Looks(p: Palette, words: String) {
    Tx(Ty.NOTE, words, p.mut, Modifier.fillMaxWidth().padding(vertical = Std.GAP), TextAlign.Center)
}

private var warmed = false

/** The last few of something; a touch opens all of it. */
@Composable
private fun Items(p: Palette, title: String, list: List<Item>, open: () -> Unit) {
    RowCard(p, title) {
        list.forEachIndexed { i, it ->
            if (i > 0) Rule(p)
            RowOf(p, plain(it.title), it.under, it.value?.let { v -> signed(v) }.orEmpty(), if ((it.value ?: 0.0) < 0) p.down else p.up, go = open)
        }
    }
    Spacer(Modifier.height(Std.GAP))
}

@Composable
private fun Rows(p: Palette, all: List<Position>, rows: MutableMap<String, Rect>, pick: (String) -> Unit) {
    if (all.isEmpty()) {
        Sheet(p) {
            CardTitle(p, "Nothing is open")
            Tx(Ty.TEXT, "When a trade opens, it shows up here.", p.mut, Modifier.padding(top = 2.dp))
        }
    } else {
        RowCard(p, "Open positions") {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val lane = laneOf(all, maxWidth)
                Column {
                    all.forEachIndexed { i, o ->
                        if (i > 0) Rule(p, Std.COIN + Std.SIGN_GAP)
                        PositionRow(p, o, lane, Modifier.onGloballyPositioned { rows[o.id] = Rect(it.positionInRoot(), it.size.toSize()) }) { pick(o.id) }      // its true place, also when a part of it is scrolled away
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(Std.GAP))
}

/** One position as a row. The same thing stands in the list and in the box that grows out of it: at the start and at the end they are the same picture. */
@Composable
private fun PositionRow(p: Palette, o: Position, lane: Lane, modifier: Modifier, go: (() -> Unit)? = null) {
    val c = if (o.result < 0) p.down else p.up
    val list = o.candles.ifEmpty { Live.candles[o.id].orEmpty() }
    val prices = remember(list, o.now) { if (list.size < 2) emptyList() else list.map { it.close } + o.now }
    val line: (@Composable () -> Unit)? = if (prices.isEmpty() || lane.line == 0.dp) null else ({ SmallLine(prices, c, lane.line) })
    RowOf(p, o.name, o.by, signed(o.result), c, coin = o.id, arrow = false, middle = line, valueWide = lane.value, modifier = modifier, go = go)
}

@Composable
fun Coin(p: Palette, id: String) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(p.soft), contentAlignment = Alignment.Center) { T(id, p.ink, size = 11f, weight = FontWeight.SemiBold) }
}

/** The page over everything on the closed phone. [grip]: its head can be pulled down, and then it goes back into its row. */
@Composable
private fun PositionPage(
    p: Palette, o: Position, scroll: ScrollState, modifier: Modifier, inset: PaddingValues, grip: Boolean,
    onBack: () -> Unit, onFind: () -> Unit, onPull: (Float) -> Unit = {}, onLet: (Float, Float) -> Unit = { _, _ -> }, onCatch: () -> Unit = {}, onFull: (Rect?) -> Unit = {},
) {
    val far = with(LocalDensity.current) { 120.dp.toPx() }
    val drag = rememberDraggableState { onPull(it) }
    val held = Modifier.draggable(drag, Orientation.Vertical, enabled = grip, onDragStopped = { v -> onLet(v, far) })
    Box(modifier.fillMaxSize().ground { onCatch() }) {
        OnePage(inset, scroll, true) {
            Box(held) { PositionFigure(p, o) }
            PositionBody(p, o, onFull)
        }
        TopBar(p, inset.calculateTopPadding(), o.name, modifier = held, onLeft = onBack, onFind = onFind)
    }
}

/** What it earns now, and where it stands between its stop and its target. */
@Composable
private fun PositionFigure(p: Palette, o: Position) {
    Figure(p, "Result now", signed(o.result), "USDT", if (o.result < 0) p.down else p.up) {
        Tx(Ty.TEXT, if (o.short) "Short: it earns when the price falls" else "Long: it earns when the price rises", p.mut, align = TextAlign.Center)
    }
}

@Composable
private fun PositionBody(p: Palette, o: Position, onFull: (Rect?) -> Unit) {
    LaunchedEffect(o.id) { if (o.candles.isEmpty()) Live.want(o.id) }
    val place = remember { arrayOfNulls<Rect>(1) }
    Sheet(p, Modifier.onGloballyPositioned { place[0] = it.boundsInRoot() }.spread { onFull(place[0]) }) {
        CardTitle(p, if (o.stop != null || o.target != null) "Price, and where it closes" else "Price") { EndSign(p, "grow", "Fill the screen") { onFull(place[0]) } }
        Tx(Ty.TEXT, "4-hour candles: hollow rose, filled fell", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
        val list = o.candles.ifEmpty { Live.candles[o.id] }
        if (list.isNullOrEmpty()) {
            Box(Modifier.fillMaxWidth().height(268.dp), contentAlignment = Alignment.Center) {
                Tx(Ty.TEXT, if (list == null) "Reading the prices" else "There are no prices for ${o.name} here.", p.mut, align = TextAlign.Center)
            }
        } else {
            Candles(p, o, list)
        }
        if (o.target != null) Rail(p, o, Modifier.padding(top = Std.TITLE))
    }
    Spacer(Modifier.height(Std.GAP))
    RowCard(p, foot = o.why) {
        val rows = listOfNotNull(
            "Worth now" to "${num(o.worth)} USDT", "Amount" to "${amount(o.qty)} ${o.id}", (if (o.short) "Sold at" else "Bought at") to price(o.entry),
            o.stop?.let { "Stop" to price(it) }, o.target?.let { "Target" to price(it) },      // (no row says "none": the server does not send every order that lies at the exchange)
        )
        rows.forEachIndexed { i, (k, v) ->
            if (i > 0) Rule(p)
            RowOf(p, k, value = v)
        }
    }
    Spacer(Modifier.height(Std.GAP))
    Live.home?.canPos?.get(o.id)?.let { (can, note) -> Doing(p, can, note) }
}

/** A name and its value on a card that asks for his yes. */
@Composable
fun Fact(p: Palette, a: String, b: String, first: Boolean = false) {
    if (!first) Rule(p)
    RowOf(p, a, value = b)
}
