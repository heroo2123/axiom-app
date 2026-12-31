package axiom.lite.app.ui

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GraphicsCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Bar
import axiom.lite.app.core.Charts
import axiom.lite.app.core.Day
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Live
import axiom.lite.app.core.Store
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DAY = 86_400.0
private const val FIRST = 1_502_928_000.0      // 17 Aug 2017: the first day there are prices for
private const val AXIS = 58f

/** What is seen: from [a] to [b], in seconds. */
internal class Look(val a: Double, val b: Double) {
    val span get() = b - a
}

/** One line of the balance picture at one moment. */
internal class Point(val t: Double, val v: Double, val btc: Double, val eth: Double, val sol: Double, val moved: Double, val measured: Boolean, val borrowed: Double = 0.0, val owed: Double = 0.0) {
    /** What he moved himself, without the loan. */
    val own: Double get() = moved - borrowed

    /** A loan was taken or repaid here; interest and the price of a borrowed coin change it a little every day, and that is not worth a word. */
    val lent: Boolean get() = abs(borrowed) >= max(1.0, abs(v) / 100)
}

/** Everything one picture needs, so that the same picture can be drawn on the screen and into a file to share. */
private class Scene(
    val look: Look, val points: List<Point>, val falls: List<Triple<Double, Double, Double>>, val bars: List<Bar>, val step: Long, val pos: Position?, val coin: String, val zone: ZoneId,
    val log: Boolean, val hide: Boolean, val cross: Offset?, val on: (String) -> Boolean,
)

private val switches = mapOf("btc" to true, "moved" to true, "trades" to true, "levels" to true, "volume" to true)
private fun on(k: String) = Store.option(k, switches[k] ?: false)

/**
 * The chart that fills the screen: the balance ([coin] null) or a coin. Drag with run-out, two fingers zoom around the point between them, holding reads. What he does not look at
 * now stands behind one button.
 */
@Composable
fun Full(a: MainActivity, p: Palette, coin: String?, pos: Position?, total: Double, quote: String, from: Rect?, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val zone = Live.home?.zone ?: ZoneId.systemDefault()
    val q = remember { Animatable(0f) }
    val now = System.currentTimeMillis() / 1000.0
    val periods = if (coin == null) listOf("1W" to 7.0, "1M" to 30.0, "3M" to 91.0, "1Y" to 365.0, "All" to 0.0) else listOf("1D" to 1.0, "1W" to 7.0, "1M" to 30.0, "1Y" to 365.0, "All" to 0.0)
    var look by remember { mutableStateOf(Look(now - 30 * DAY, now + DAY)) }
    var period by rememberSaveable { mutableStateOf("") }
    var size by rememberSaveable { mutableIntStateOf(2) }
    var cross by remember { mutableStateOf<Offset?>(null) }
    var menu by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf<Boolean?>(null) }
    var width by remember { mutableIntStateOf(1) }
    var side by rememberSaveable { mutableStateOf(false) }
    var glide by remember { mutableStateOf<Job?>(null) }
    val m = rememberTextMeasurer(8)
    val ink = remember(m) { Ink(m) }
    val memo = remember { Memo() }
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val sample = remember { if (Store.connected) emptyList() else Charts.sampleDays() }
    var days by remember { mutableStateOf(if (Store.connected) Charts.days() else sample) }
    var falls by remember { mutableStateOf<List<Triple<Double, Double, Double>>>(emptyList()) }
    LaunchedEffect(Unit) {      // thousands of days are put together beside the main thread; pieces that come together are taken together
        snapshotFlow { Charts.news }.conflate().collect {
            if (coin == null) {
                val (d, f) = withContext(Dispatchers.Default) { (if (Store.connected) Charts.days() else sample).let { it to deepest(it) } }
                days = d
                falls = f
            }
            delay(150)
        }
    }
    var told by remember { mutableStateOf(look) }      // the words above follow the finger ten times a second, not with every picture
    LaunchedEffect(Unit) {
        snapshotFlow { look }.conflate().collect {
            told = it
            delay(100)
        }
    }
    val first = if (coin == null) days.firstOrNull()?.t?.toDouble() ?: FIRST else FIRST

    fun fit(span: Double): Int = Charts.sizes.indexOfFirst { span / it.s <= max(60f, width / density.density / 4.4f) }.let { if (it < 0) Charts.sizes.size - 1 else it }

    fun bound(l: Look): Look {
        val end = System.currentTimeMillis() / 1000.0
        val least = if (coin == null) 5 * DAY else 3 * 3600.0
        val w = l.span.coerceIn(least, (end - first) * 1.1 + least)
        var x = (l.a + l.b) / 2 - w / 2
        x = min(x, end + w * 0.35 - w)
        x = max(x, first - w * 0.1)
        return Look(x, x + w)
    }

    fun stop() {
        glide?.cancel()
        glide = null
    }

    fun go(to: Look) {
        stop()
        val was = look
        glide = scope.launch {
            Frames.begin("chart")
            Animatable(0f).animateTo(1f, Springs.grow()) { look = Look(was.a + (to.a - was.a) * value, was.b + (to.b - was.b) * value) }
            Frames.end()
        }
    }

    fun pick(name: String, quick: Boolean = false) {
        val end = System.currentTimeMillis() / 1000.0
        val d = periods.first { it.first == name }.second * DAY
        val w = if (d == 0.0) end - first else d
        period = name
        if (coin != null) size = fit(w)
        val to = Look(end - w, end + w * 0.03)
        if (quick) look = to else go(to)
    }

    fun leave() {
        a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        menu = false
        scope.launch {
            q.animateTo(0f, Springs.shrink())
            close()
        }
    }

    LaunchedEffect(Unit) {
        if (period.isEmpty()) pick("1M", true)
        q.animateTo(1f, Springs.grow())
    }
    LaunchedEffect(width) { if (coin != null && width > 1 && period.isNotEmpty()) pick(period, true) }
    LaunchedEffect(coin) {      // what he looks at before the loaded part is asked for while he drags
        if (coin == null) Charts.needDays() else Charts.needTrades(coin)
        snapshotFlow { Triple(look, size, Charts.news) }.conflate().collect { (l, s, _) ->
            if (coin != null) Charts.need(coin, Charts.sizes[s], l.a.toLong(), l.b.toLong())
            delay(60)
        }
    }
    BackHandler { if (share != null) share = null else if (menu) menu = false else leave() }
    DisposableEffect(Unit) { onDispose { a.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }

    fun scene(hide: Boolean, c: Offset?, l: Look = look): Scene {
        val s = Charts.sizes[size]
        return Scene(
            l, if (coin == null) memo.points(days, l) else emptyList(), if (coin == null && on("falls")) falls else emptyList(),
            if (coin == null) emptyList() else Charts.bars(coin, s, (l.a - 200 * s.s * (if (on("averages")) 1 else 0) - s.s).toLong(), l.b.toLong()), s.s, pos, coin ?: "", zone,
            on(if (coin == null) "log.balance" else "log.coin"), hide, c, ::on,
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val whole = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val low = maxHeight < 480.dp
        val roomy = maxWidth >= 600.dp
        val inset = WindowInsets.safeDrawing.asPaddingValues()
        Column(
            Modifier.fillMaxSize().graphicsLayer {
                val k = q.value.coerceIn(0f, 1f)
                clip = true
                shape = Seen(boxOf(from, k, 0f, whole), 4f * k * (1f - k) * 26.dp.toPx(), 0f, 0f)
                alpha = (k * 5f).coerceIn(0f, 1f)
            }.background(p.bg).ground().padding(inset),
        ) {
            // ---- the head: what it is, and what happened in the part that is seen
            val made = !Store.connected
            val least = if (low) Std.TOUCH else Std.HEAD
            Row(Modifier.fillMaxWidth().then(if (made) Modifier.heightIn(min = least).padding(vertical = 4.dp) else Modifier.height(least)).padding(horizontal = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                Sign(p, "Close", "close") { leave() }
                val title = if (coin == null) "Account  ${num(total)}" else "${pos?.name ?: coin}  ${price(pos?.now ?: 0.0)}"
                val part by remember(days, falls, pos, quote, coin, total) { derivedStateOf {
                    Charts.news      // (a piece that has come changes the words too)
                    (if (coin == null) asOnHome(period, total) else null) ?: result(scene(false, null, told), quote)
                } }
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    if (made) Mark(p)
                    OneLine(title, p.ink)
                    Tx(Ty.NOTE, if (LocalDensity.current.fontScale > 1.15f) part.second.substringBefore(" since ") else part.second, if (part.first.isNaN()) p.ink else if (part.first < 0) p.down else p.up, lines = 1, weight = FontWeight.Medium)
                }
                if (!roomy || low) {
                    Sign(p, "Turn sideways", "turn") {
                        side = !side
                        a.requestedOrientation = if (side) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
                Sign(p, "What is shown", "settings") { menu = !menu }
            }
            // ---- the picture
            Box(Modifier.weight(1f).fillMaxWidth().padding(start = Std.PAGE, end = Std.PAGE - 4.dp)) {      // (the numbers keep 4 more: 16 like everything)
                val said by remember(days, falls, pos, quote, coin) { derivedStateOf { cross?.let { read(scene(false, it), width.toFloat(), density.density, quote) } } }
                Canvas(
                    Modifier.fillMaxSize().semantics { contentDescription = "Chart. Drag to move, two fingers to zoom, hold to read." }.pointerInput(coin) {
                        width = this.size.width
                        awaitEachGesture {
                            val w = this.size.width - AXIS.dp.toPx()
                            fun move(dx: Float) {
                                look = bound(Look(look.a - dx / w * look.span, look.b - dx / w * look.span))
                            }
                            val down = awaitFirstDown(requireUnconsumed = false)
                            stop()
                            cross = null
                            val speed = VelocityTracker()
                            speed.addPosition(down.uptimeMillis, down.position)
                            val begun: PointerEvent? = withTimeoutOrNull(260L) {
                                var e = awaitPointerEvent()
                                while (e.changes.count { it.pressed } == 1 && (e.changes.first { it.pressed }.position - down.position).getDistance() < viewConfiguration.touchSlop) e = awaitPointerEvent()
                                e
                            }
                            val reading = begun == null
                            val lift = 34.dp.toPx()
                            if (reading) {
                                Knock.tap(view)
                                cross = Offset(down.position.x, down.position.y - lift)
                            }
                            Frames.begin("chart")
                            var e = begun ?: awaitPointerEvent()
                            var two = false
                            while (true) {
                                val fingers = e.changes.filter { it.pressed }
                                if (fingers.isEmpty()) break
                                if (reading) {
                                    cross = Offset(fingers[0].position.x, fingers[0].position.y - lift)
                                } else if (fingers.size >= 2) {
                                    two = true
                                    move(e.calculatePan().x)
                                    val z = e.calculateZoom()
                                    val c = e.calculateCentroid(useCurrent = false)
                                    if (z > 0f && z != 1f && c != Offset.Unspecified) {
                                        val at = look.a + c.x / w * look.span
                                        val span = look.span / z
                                        look = bound(Look(at - c.x / w * span, at - c.x / w * span + span))
                                        period = ""
                                        if (coin != null) (look.span / Charts.sizes[size].s).let { n -> if (n > 420 || n < 14) size = fit(look.span) }
                                    }
                                } else if (!two) {
                                    move(fingers[0].positionChange().x)
                                    speed.addPosition(fingers[0].uptimeMillis, fingers[0].position)
                                    period = ""
                                }
                                e.changes.forEach { it.consume() }
                                e = awaitPointerEvent()
                            }
                            val v = speed.calculateVelocity().x
                            if (!reading && !two && abs(v) > 200) {
                                glide = scope.launch {
                                    var last = 0f
                                    AnimationState(0f, v).animateDecay(exponentialDecay(1.4f)) {
                                        move(value - last)
                                        last = value
                                    }
                                    Frames.end()
                                }
                            } else {
                                Frames.end()
                            }
                        }
                    },
                ) {
                    Charts.news      // (read here: a piece that has come draws the picture anew)
                    paint(scene(false, cross), p, ink)
                }
                said?.let { l ->
                    Column(Modifier.padding(end = AXIS.dp).pill(p.card.copy(alpha = 0.92f), 12.dp).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        l.forEachIndexed { i, (t, c) ->
                            Tx(Ty.NOTE, t, if (c == 1) p.acc else if (c == 2) p.btc else if (c == 3) p.mut else p.ink, weight = if (i == 0 || c in 1..2) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                val old = if (Charts.trouble.isNotEmpty()) Charts.trouble else if (Charts.loading) "Loading" else ""
                if (old.isNotEmpty()) Box(Modifier.align(Alignment.BottomStart).padding(bottom = 34.dp).pill(p.soft, 8.dp).padding(horizontal = 9.dp, vertical = 5.dp)) { Tx(Ty.NOTE, old, p.mut) }
                val away by remember { derivedStateOf { look.b < System.currentTimeMillis() / 1000.0 - look.span * 0.02 } }
                if (away) {
                    Box(
                        Modifier.align(Alignment.BottomEnd).padding(end = (AXIS + 8).dp, bottom = 30.dp).height(Std.TOUCH).pill(p.soft, Std.SMALL).touch(p) {
                            val end = System.currentTimeMillis() / 1000.0
                            go(Look(end - look.span * 0.97, end + look.span * 0.03))
                        }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Tx(Ty.NOTE, "Now", p.ink, weight = FontWeight.SemiBold) }
                }
            }
            // ---- the calm bar
            Row(Modifier.fillMaxWidth().padding(horizontal = Std.PAGE, vertical = if (low) 4.dp else 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Choice(p, periods.map { it.first }, periods.indexOfFirst { it.first == period }) { pick(periods[it].first) } }
                if (coin != null) {
                    Column(
                        Modifier.width(52.dp).height(Std.TOUCH).pill(p.soft, 14.dp).touch(p, "Candle size, now ${Charts.sizes[size].name}") {
                            size = (size + 1) % Charts.sizes.size
                            val s = Charts.sizes[size].s
                            val n = look.span / s
                            if (n > 420 || n < 14) {
                                val span = s * n.coerceIn(30.0, 200.0)
                                look = bound(Look(look.b - span, look.b))
                                period = ""
                            }
                        },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Tx(Ty.TAB, "Candle", p.mut)
                        Tx(Ty.NOTE, Charts.sizes[size].name, p.ink, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (menu) {
            Box(Modifier.fillMaxSize().semantics { contentDescription = "Close" }.clickable(interactionSource = null, indication = null) { menu = false })
            Menu(
                p, coin, Modifier.align(if (roomy || low) Alignment.BottomEnd else Alignment.BottomCenter).padding(inset).padding(8.dp).then(if (roomy || low) Modifier.width(400.dp) else Modifier.fillMaxWidth()), maxHeight - 90.dp,
                day = {
                    menu = false
                    val d = Instant.ofEpochSecond(((look.a + look.b) / 2).toLong()).atZone(zone)
                    DatePickerDialog(a, { _, y, mo, dd ->
                        val at = LocalDate.of(y, mo + 1, dd).atStartOfDay(zone).toEpochSecond().toDouble()
                        period = ""
                        go(bound(Look(at - look.span / 2, at + look.span / 2)))
                    }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                },
                share = {
                    menu = false
                    share = true
                },
            )
        }
        share?.let { hide ->
            val picture = remember(hide) { picture(scene(hide, null), p, fonts, density.density, if (coin == null) "Account beside only Bitcoin" else pos?.name ?: coin) }
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).semantics { contentDescription = "Close" }.clickable(interactionSource = null, indication = null) { share = null })
            Column(Modifier.align(Alignment.BottomCenter).padding(inset).padding(8.dp).widthIn(max = 460.dp).fillMaxWidth().pill(p.card, Std.ROUND).ground().padding(Std.INNER)) {
                CardTitle(p, "Share as a picture")
                Image(picture, "Preview", Modifier.padding(vertical = Std.TITLE).fillMaxWidth().heightIn(max = 300.dp))
                Option(p, "Without amounts", "Percent instead of $quote", hide) { share = !hide }
                Spacer(Modifier.height(Std.GAP))
                Press(p, "Share") {
                    send(a, picture)
                    share = null
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Menu(p: Palette, coin: String?, modifier: Modifier, most: Dp, day: () -> Unit, share: () -> Unit) {
    val list = if (coin == null) {
        listOf(
            Triple("btc", "Only Bitcoin", "the same money, all in Bitcoin"), Triple("eth", "Only Ether", ""), Triple("sol", "Only Solana", "from its first day"), Triple("moved", "Money in and out", "loans too"),
            Triple("falls", "Deepest falls", ""), Triple("log.balance", "Percent scale", "same height, same percent"),
        )
    } else {
        listOf(
            Triple("line", "Line, no candles", ""), Triple("trades", "What was bought and sold", ""), Triple("levels", "Entry, stop, target", ""), Triple("volume", "Volume", ""),
            Triple("averages", "Averages", "of 20, 50 and 200 candles"), Triple("log.coin", "Percent scale", "same height, same percent"),
        )
    }
    Column(modifier.heightIn(max = most).pill(p.card, Std.ROUND).ground().verticalScroll(rememberScrollState()).padding(Std.INNER)) {
        CardTitle(p, "What the picture shows")
        Spacer(Modifier.height(Std.TITLE))
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), maxItemsInEachRow = 2) {
            list.forEach { (k, t, u) -> Option(p, t, u, on(k), Modifier.weight(1f)) { Store.flip(k, switches[k] ?: false) } }
        }
        Row(Modifier.fillMaxWidth().padding(top = Std.TITLE), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { Press(p, "Go to a day", quiet = true) { day() } }
            Box(Modifier.weight(1f)) { Press(p, "Share", quiet = true) { share() } }
        }
    }
}

/** A choice that is on or off: its sign says it, not only its colour. The sign's room is always there, so no word moves. */
@Composable
private fun Option(p: Palette, name: String, under: String, on: Boolean, modifier: Modifier = Modifier, flip: () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = Std.PRESS).pill(if (on) p.accSoft else p.soft, Std.SMALL).touch(p, "$name, ${if (on) "on" else "off"}", go = flip).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Tx(Ty.NOTE, name, if (on) p.ink else p.mut, weight = FontWeight.Medium)
            if (under.isNotEmpty()) Tx(Ty.TAB, under, p.mut, weight = FontWeight.Normal)
        }
        Box(Modifier.size(16.dp)) { if (on) SignOf("ok", p.acc, Modifier.size(16.dp)) }
    }
}

/** A button that is one sign. */
@Composable
fun Sign(p: Palette, name: String, sign: String, tap: () -> Unit) {
    Box(Modifier.size(Std.TOUCH).touch(p, name, round = 24.dp, go = tap), contentAlignment = Alignment.Center) { SignOf(sign, p.ink) }
}

// ================================================================================================ the numbers behind the picture
/**
 * The days that are seen, and the same money in each coin from the first of them, by the server's rule (lifeline.py): money in or out moves every line by the same amount; where
 * more goes out than a line holds, the same share leaves both; at the step from what-if to measured the lines keep their proportion. So no line can fall to zero or below.
 */
internal fun reckon(days: List<Day>, l: Look): List<Point> {
    val week = Live.week
    if (week.size > 2 && l.span <= 9 * DAY && l.a >= week[0][0] - 0.6 * DAY) {      // the last week was measured every quarter of an hour
        return week.filter { it[0] in l.a - 3600..l.b }.map { Point(it[0], it[1], it[2], 0.0, 0.0, it[3], true, it[4], it[5]) }
    }
    if (days.isEmpty()) return emptyList()
    var i0 = days.binarySearchBy(l.a.toLong()) { it.t }.let { if (it < 0) -it - 2 else it }.coerceIn(0, days.size - 1)
    if (i0 == days.size - 1 && i0 > 0) i0--
    val out = ArrayList<Point>()
    val units = DoubleArray(3)
    val last = DoubleArray(3)
    val begun = BooleanArray(3)
    var i = i0
    while (i < days.size && days[i].t <= l.b) {
        val d = days[i]
        val c = doubleArrayOf(d.btc, d.eth, d.sol)
        val had = if (i > i0) days[i - 1].value else 0.0
        val step = i > i0 && d.measured && !days[i - 1].measured
        for (k in 0..2) {
            val was = last[k]
            if (c[k] > 0) last[k] = c[k]
            if (last[k] <= 0) continue
            if (!begun[k]) {
                units[k] = d.value / last[k]
                begun[k] = true
            } else if (step && had > 0) {
                units[k] = units[k] * was / last[k] * d.value / had
            } else if (i > i0 && d.moved != 0.0) {
                val then = units[k] + d.moved / last[k]
                units[k] = if (then >= 0) then else if (had > 0) units[k] * max(0.0, 1 + d.moved / had) else 0.0
            }
        }
        out += Point(d.t.toDouble(), d.value, units[0] * last[0], units[1] * last[1], units[2] * last[2], if (i > i0) d.moved else 0.0, d.measured, if (i > i0) d.borrowed else 0.0, d.owed)
        i++
    }
    return out
}

/** The three deepest falls, from the top to the deepest day, without the money that moved: (from, to, how deep). */
internal fun deepest(days: List<Day>): List<Triple<Double, Double, Double>> {
    val out = ArrayList<Triple<Double, Double, Double>>()
    var index = 1.0
    var top = 1.0
    var topAt = days.firstOrNull()?.t ?: return out
    var deep = 0.0
    var deepAt = topAt
    days.zipWithNext().forEach { (x, y) ->
        val own = x.value - x.owed      // (a fall is a share of what was his own; borrowing and repaying is none)
        if (own > 0) index *= ((y.value - y.moved - x.owed) / own).coerceAtLeast(0.0)
        if (index >= top) {
            if (deep > 0.1) out += Triple(topAt.toDouble(), deepAt.toDouble(), deep)
            top = index
            topAt = y.t
            deep = 0.0
        } else if (1 - index / top > deep) {
            deep = 1 - index / top
            deepAt = y.t
        }
    }
    if (deep > 0.1) out += Triple(topAt.toDouble(), deepAt.toDouble(), deep)
    return out.sortedByDescending { it.third }.take(3)
}

private fun short(v: Double): String = num(v, if (abs(v) < 10) 2 else if (abs(v) < 200) 1 else 0)
private fun percent(x: Double, d: Int = 1): String = (if (x > 0) "+" else "") + num(x * 100, d) + "%"
private val clocks = HashMap<String, DateTimeFormatter>()
private fun date(t: Double, zone: ZoneId, pattern: String): String = clocks.getOrPut("$pattern $zone") { DateTimeFormatter.ofPattern(pattern, Locale.US).withZone(zone) }.format(Instant.ofEpochSecond(t.toLong()))

/** Home shows a week, a month and all time too: while one of them is picked here, the very same numbers stand here. Not a number (ink instead of green): "what if", nobody earned it. */
private fun asOnHome(period: String, total: Double): Pair<Double, String>? {
    val c = (if (Store.connected) Live.lines else Sample.curves)?.getOrNull(mapOf("1W" to 1, "1M" to 2, "All" to 3)[period] ?: return null)?.takeIf { it.empty.isEmpty() } ?: return null
    val r = total - c.values[0] - c.moved
    val part = r / (c.values[0] - c.owed).coerceAtLeast(1e-9)
    return (if (c.real > 0) Double.NaN else r) to "${if (r > 0) "+" else ""}${short(r)} (${percent(part, if (abs(part) > 1) 0 else 1)}) since ${c.labels(0).substringBefore(",")}"
}

/** What happened in the part that is seen, for the line under the name. */
private fun result(s: Scene, quote: String): Pair<Double, String> {
    val a: Double
    val b: Double
    val t: Double
    var moved = 0.0
    var owed = 0.0
    if (s.coin.isEmpty()) {
        val l = s.points.filter { it.t >= s.look.a - DAY }
        if (l.size < 2) return 0.0 to "Nothing measured here"
        a = l.first().v
        b = l.last().v
        t = l.first().t
        moved = l.drop(1).sumOf { it.moved }      // (what moved before the first point is in it already)
        owed = l.first().owed
    } else {
        val l = s.bars.filter { it.t + s.step > s.look.a }
        if (l.isEmpty()) return 0.0 to "Reading the prices"
        a = l.first().open
        b = l.last().close
        t = l.first().t.toDouble()
    }
    val r = b - a - moved
    val part = r / (a - owed).coerceAtLeast(1e-9)
    val year = date(t, s.zone, "yyyy") != date(System.currentTimeMillis() / 1000.0, s.zone, "yyyy")
    return r to "${if (r > 0) "+" else ""}${short(r)} (${percent(part, if (abs(part) > 1) 0 else 1)}) since ${date(t, s.zone, if (year) "d MMM yyyy" else "d MMM")}"
}

/** All values where the finger is: words and their kind (0 plain, 1 his line, 2 Bitcoin's, 3 quiet). */
private fun read(s: Scene, width: Float, unit: Float, quote: String): List<Pair<String, Int>>? {
    val x = (s.cross ?: return null).x.coerceIn(0f, width - AXIS * unit)
    val t = s.look.a + x / (width - AXIS * unit) * s.look.span
    if (s.coin.isEmpty()) {
        val o = s.points.minByOrNull { abs(it.t - t) } ?: return null
        val d = o.v - o.btc
        val step = o.measured && s.points.getOrNull(s.points.indexOf(o) - 1)?.measured == false      // the first measured day: what differs is no money he moved
        return buildList {
            add(date(o.t, s.zone, if (s.look.span <= 9 * DAY) "d MMM yyyy, HH:mm" else "d MMM yyyy") to 0)
            add("You ${num(o.v)} $quote" to 1)
            if (s.on("btc") && o.btc > 0) {
                add("Bitcoin ${num(o.btc)}" to 2)
                add("${num(abs(d), 0)} ${if (d > 0) "ahead" else "behind"} (${num(abs(d) / o.btc * 100, 1)}%)" to 3)
            } else if (s.on("btc")) {
                add("Cannot be compared with Bitcoin here" to 3)
            }
            if (s.on("eth") && o.eth > 0) add("Ether ${num(o.eth, 0)}" to 3)
            if (s.on("sol") && o.sol > 0) add("Solana ${num(o.sol, 0)}" to 3)
            if (abs(o.own) >= 1 && !step) add((if (o.measured) "You moved ${signed(o.own, 0)}" else "${num(o.moved, 0)} came in: a coin's first day") to 3)
            if (o.owed >= 1) add("Loans ${num(o.owed, 0)}" + (if (o.lent && !step) " (${signed(o.borrowed, 0)})" else "") to 3)
            add((if (o.measured) "measured" else "what if: today's coins at that day's prices") to 3)
        }
    }
    val o = s.bars.minByOrNull { abs(it.t + s.step / 2.0 - t) } ?: return null
    return buildList {
        add(date(o.t.toDouble(), s.zone, if (s.step < 86_400) "d MMM yyyy, HH:mm" else "d MMM yyyy") to 0)
        add("Open ${price(o.open)}   High ${price(o.high)}" to 0)
        add("Low ${price(o.low)}   Close ${price(o.close)}   ${percent(o.close / o.open - 1, 2)}" to 0)
        if (s.on("trades")) {
            Charts.trades(s.coin).filter { it.t >= o.t && it.t < o.t + s.step }.takeLast(3).forEach { add("${if (it.qty > 0) "Bought" else "Sold"} ${amount(abs(it.qty))} at ${price(it.price)}, ${it.who}" to 1) }
        }
    }
}

// ================================================================================================ the picture
/**
 * The words of the picture. Each is laid out once and kept; numbers that change with every picture are put together from single signs of equal width, so nothing is laid out
 * while the finger moves.
 */
private class Ink(private val m: TextMeasurer) {
    private val kept = object : LinkedHashMap<String, TextLayoutResult>(400, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TextLayoutResult>?) = size > 300
    }
    private val plain = style(Color.White, 12f, FontWeight.Normal, height = 1.2f)
    private val heavy = style(Color.White, 12f, FontWeight.SemiBold, height = 1.2f)

    fun of(t: String, strong: Boolean): TextLayoutResult = kept.getOrPut(if (strong) "!$t" else t) { m.measure(t, if (strong) heavy else plain, softWrap = false, maxLines = 1) }
}

private fun DrawScope.word(m: Ink, t: String, x: Float, y: Float, c: Color, how: Int = 0, strong: Boolean = false) {
    val l = m.of(t, strong)
    drawText(l, c, Offset(if (how == 0) x else if (how == 1) x - l.size.width / 2f else x - l.size.width, y - l.size.height / 2f))
}

/** A number that changes with every picture, its right end at [x]. */
private fun DrawScope.running(m: Ink, t: String, x: Float, y: Float, c: Color) {
    val signs = t.map { m.of(it.toString(), true) }
    var at = x - signs.sumOf { it.size.width }
    for (l in signs) {
        drawText(l, c, Offset(at, y - l.size.height / 2f))
        at += l.size.width
    }
}

/** The days that are seen change only when another day comes in or goes out, not with every pixel. */
private class Memo {
    private var of: List<Day>? = null
    private var from = -1
    private var to = -1
    private var week: Any? = null
    private var was: List<Point> = emptyList()

    fun points(days: List<Day>, l: Look): List<Point> {
        val a = days.binarySearchBy(l.a.toLong()) { it.t }
        val b = days.binarySearchBy(l.b.toLong()) { it.t }
        if (l.span <= 9 * DAY) return reckon(days, l)
        if (days !== of || a != from || b != to || week !== Live.week) {
            was = reckon(days, l)
            of = days
            from = a
            to = b
            week = Live.week
        }
        return was
    }
}

private fun DrawScope.paint(s: Scene, p: Palette, m: Ink) {
    val u = density
    val w = size.width - AXIS * u
    val balance = s.coin.isEmpty()
    val bars = if (balance) emptyList() else s.bars
    if (balance && s.points.size < 2 || !balance && bars.isEmpty()) {
        word(m, if (Charts.loading || Charts.trouble.isEmpty()) "Reading" else "Nothing here", w / 2, size.height / 2, p.mut, 1)
        return
    }
    val bottom = size.height - 26 * u
    val vh = if (!balance && s.on("volume")) min(70 * u, bottom * 0.16f) else 0f
    val low = bottom - vh - (if (vh > 0) 8 else 4) * u
    val top = 14 * u
    fun x(t: Double): Float = ((t - s.look.a) / s.look.span).toFloat() * w
    val seenBars = bars.filter { it.t + s.step > s.look.a && it.t < s.look.b }.ifEmpty { bars.takeLast(1) }
    var lo = Double.MAX_VALUE
    var hi = -Double.MAX_VALUE
    fun eat(v: Double) {
        if (v > 0) {
            lo = min(lo, v)
            hi = max(hi, v)
        }
    }
    if (balance) {
        for (o in s.points) {
            eat(o.v)
            if (s.on("btc")) eat(o.btc)
            if (s.on("eth")) eat(o.eth)
            if (s.on("sol")) eat(o.sol)
        }
    } else {
        for (o in seenBars) {
            eat(o.high)
            eat(o.low)
        }
        if (s.pos != null && s.on("levels") && s.look.span < 45 * DAY) {      // the levels are drawn in when they do not press the candles flat
            val l0 = lo
            val h0 = hi
            listOfNotNull(s.pos.entry, s.pos.stop, s.pos.target).forEach { if (max(h0, it) - min(l0, it) < (h0 - l0) * 2.1) eat(it) }
        }
    }
    if (hi <= 0) return
    fun f(v: Double) = if (s.log) ln(max(v, 1e-9)) else v
    fun back(v: Double) = if (s.log) exp(v) else v
    var l = f(lo)
    var h = f(hi)
    val pad = ((h - l) * 0.07).let { if (it <= 0) abs(h) * 0.01 + 1e-9 else it }
    l -= pad
    h += pad
    fun y(v: Double): Float = low - ((f(v) - l) / (h - l)).toFloat() * (low - top)
    val base = if (balance) s.points.first().v else seenBars.first().open
    fun label(v: Double) = if (s.hide) percent(v / base - 1, 0) else short(v)
    val levels = if (s.pos == null || !s.on("levels")) emptyList() else listOfNotNull(
        s.pos.target?.let { Triple("Target", it, 1) }, Triple(if (s.pos.short) "Sold at" else "Entry", s.pos.entry, 2), Triple("Now", s.pos.now, 0), s.pos.stop?.let { Triple("Stop", it, 1) },
    ).sortedByDescending { it.second }
    val tags = levels.map { y(it.second) }

    // ---- the grid
    for (v in marks(back(l.coerceAtMost(h)), back(h), max(3, ((low - top) / (70 * u)).toInt()), s.log)) {
        val at = y(v)
        if (at < top - 4 * u || at > low + 2 * u) continue
        drawLine(p.line, Offset(0f, at), Offset(w, at), 1 * u)
        if (tags.none { abs(it - at) < 15 * u }) word(m, label(v), size.width - 4 * u, at, p.mut, 2)
    }
    val steps = doubleArrayOf(3600.0, 3 * 3600.0, 6 * 3600.0, 12 * 3600.0, DAY, 2 * DAY, 7 * DAY, 14 * DAY, 30.4 * DAY, 91.3 * DAY, 182.6 * DAY, 365.25 * DAY, 730.5 * DAY)
    val step = steps.firstOrNull { it / s.look.span * w > 78 * u } ?: steps.last()
    var t = ceil(s.look.a / step) * step
    val pattern = if (s.look.span < 2.5 * DAY) "HH:mm" else if (s.look.span < 300 * DAY) "d MMM" else if (s.look.span < 1500 * DAY) "MMM yyyy" else "yyyy"
    while (t < s.look.b) {
        val at = x(t)
        if (at > 26 * u && at < w - 22 * u) word(m, date(t, s.zone, pattern), at, size.height - 11 * u, p.mut, 1)
        t += step
    }
    clipRect(right = w) { if (balance) lines(s, p, m, u, top, low, bottom, w, ::x, ::y) else candles(s, bars, seenBars, p, m, u, vh, bottom, w, ::x, ::y) }

    // ---- the levels, with their price at the edge
    val above = ArrayList<String>()
    val below = ArrayList<String>()
    val used = ArrayList<Float>()
    for ((name, v, kind) in levels) {
        val at = y(v)
        if (at < top - 2 * u) {
            above += name
            continue
        }
        if (at > low + 2 * u) {
            below += name
            continue
        }
        val c = if (kind == 0) p.acc else p.ink
        drawLine(c, Offset(0f, at), Offset(w, at), 1.2f * u, pathEffect = if (kind == 0) null else PathEffect.dashPathEffect(if (kind == 1) floatArrayOf(6 * u, 4 * u) else floatArrayOf(1.5f * u, 4 * u)))
        var place = at
        for (z in used) if (abs(z - place) < 16 * u) place = z + 16 * u
        used += place
        drawRect(c, Offset(w + 2 * u, place - 8 * u), Size(AXIS * u - 2 * u, 16 * u))
        word(m, if (s.hide) percent(v / base - 1) else price(v), size.width - 5 * u, place, p.bg, 2, true)
        val wide = m.of(name, false).size.width
        drawRoundRect(p.bg, Offset(2 * u, place - 18 * u), Size(wide + 8 * u, 16 * u), CornerRadius(4 * u), alpha = 0.85f)      // the candles run behind it
        word(m, name, 6 * u, place - 10 * u, c)
    }
    if (above.isNotEmpty()) word(m, "\u25B2 ${above.joinToString(", ")} above", 6 * u, top + 2 * u, p.mut)
    if (below.isNotEmpty()) word(m, "\u25BC ${below.joinToString(", ")} below", 6 * u, low - 6 * u, p.mut)

    // ---- where the finger reads
    val c = s.cross ?: return
    val want = s.look.a + c.x.coerceIn(0f, w) / w * s.look.span
    val dash = PathEffect.dashPathEffect(floatArrayOf(3 * u, 3 * u))
    val at = if (balance) s.points.minByOrNull { abs(it.t - want) }?.t else seenBars.minByOrNull { abs(it.t + s.step / 2.0 - want) }?.let { it.t + s.step / 2.0 }
    if (at != null) drawLine(p.ink, Offset(x(at), top), Offset(x(at), bottom), 1 * u, pathEffect = dash)
    val cy = c.y.coerceIn(top, low)
    drawLine(p.ink, Offset(0f, cy), Offset(w, cy), 1 * u, pathEffect = dash)
    drawRect(p.ink, Offset(w + 2 * u, cy - 9 * u), Size(AXIS * u - 2 * u, 18 * u))
    running(m, label(back(l + (low - cy) / (low - top) * (h - l))), size.width - 5 * u, cy, p.bg)
    if (balance) {
        s.points.minByOrNull { abs(it.t - want) }?.let { o ->
            if (s.on("btc") && o.btc > 0) {
                drawCircle(p.bg, 6 * u, Offset(x(o.t), y(o.btc)))
                drawCircle(p.btc, 4 * u, Offset(x(o.t), y(o.btc)))
            }
            drawCircle(p.bg, 7 * u, Offset(x(o.t), y(o.v)))
            drawCircle(p.acc, 5 * u, Offset(x(o.t), y(o.v)))
        }
    }
}

/** Not more points than the picture can show: of each two dots of width the first, the highest and the lowest stay, so no top and no fall is lost. */
private fun few(all: List<Point>, columns: Int, l: Look): List<Point> {
    if (all.size <= columns * 2) return all
    val out = ArrayList<Point>(columns * 4)
    var i = 0
    while (i < all.size) {
        val c = floor((all[i].t - l.a) / l.span * columns)
        var hi = i
        var lo = i
        var j = i + 1
        var turn = -1
        while (j < all.size && floor((all[j].t - l.a) / l.span * columns) == c) {
            if (all[j].v > all[hi].v) hi = j
            if (all[j].v < all[lo].v) lo = j
            if (all[j].measured && !all[j - 1].measured) turn = j
            j++
        }
        for (k in sortedSetOf(i, hi, lo).apply { if (turn >= 0) add(turn) }) out += all[k]
        i = j
    }
    if (out.last() !== all.last()) out += all.last()
    return out
}

/** Round numbers for the lines of the grid. */
private fun marks(lo: Double, hi: Double, n: Int, log: Boolean): List<Double> {
    if (hi <= lo) return emptyList()
    if (!log || hi / lo.coerceAtLeast(1e-9) < 1.5) {
        val raw = (hi - lo) / n
        val ten = 10.0.pow(floor(log10(raw)))
        val step = ten * (listOf(1.0, 2.0, 2.5, 5.0, 10.0).firstOrNull { it * ten >= raw } ?: 10.0)
        val first = ceil(lo / step)
        return (0..40).map { (first + it) * step }.takeWhile { it < hi }
    }
    val out = ArrayList<Double>()
    var ten = 10.0.pow(floor(log10(lo.coerceAtLeast(1e-6))))
    val each = if (hi / lo > 20) listOf(1.0, 3.0) else if (hi / lo > 3) listOf(1.0, 2.0, 5.0) else listOf(1.0, 1.5, 2.0, 3.0, 4.0, 5.0, 7.0)
    while (ten < hi) {
        for (k in each) if (k * ten > lo && k * ten < hi) out += k * ten
        ten *= 10
    }
    return out
}

private fun DrawScope.lines(
    s: Scene, p: Palette, m: Ink, u: Float, top: Float, low: Float, bottom: Float, w: Float, x: (Double) -> Float, y: (Double) -> Float,
) {
    for ((a, b, d) in s.falls) {
        val from = x(a)
        val to = x(b)
        if (to < 0 || from > w) continue
        drawRect(p.down, Offset(from, top), Size(max(2 * u, to - from), low - top), alpha = 0.13f)
        if (to - from > 28 * u) word(m, "\u2212${num(d * 100, 0)}%", ((from + to) / 2).coerceIn(30 * u, w - 30 * u), top + 9 * u, p.down, 1, true)
    }
    val seen = few(s.points, max(1, (w / (2 * u)).toInt()), s.look)
    fun path(of: (Point) -> Double, on: (Point) -> Boolean = { true }): Path {
        val out = Path()
        var pen = false
        for (o in seen) {
            val v = of(o)
            if (v <= 0 || !on(o)) {
                pen = false
                continue
            }
            if (pen) out.lineTo(x(o.t), y(v)) else out.moveTo(x(o.t), y(v))
            pen = true
        }
        return out
    }
    val last = s.points.last()
    val round = { width: Float, dash: PathEffect? -> Stroke(width * u, cap = if (dash == null) StrokeCap.Round else StrokeCap.Butt, join = StrokeJoin.Round, pathEffect = dash) }
    val names = ArrayList<Triple<String, (Point) -> Double, Color>>()
    if (s.on("btc")) {
        drawPath(path({ it.btc }), p.btc, style = round(1.4f, null))
        names += Triple("Bitcoin", { o: Point -> o.btc }, p.btc)
    }
    if (s.on("eth")) {
        drawPath(path({ it.eth }), p.mut, style = round(1.3f, PathEffect.dashPathEffect(floatArrayOf(7 * u, 3 * u))))
        names += Triple("Ether", { o: Point -> o.eth }, p.mut)
    }
    if (s.on("sol")) {
        drawPath(path({ it.sol }), p.mut, style = round(1.3f, PathEffect.dashPathEffect(floatArrayOf(2 * u, 3 * u))))
        names += Triple("Solana", { o: Point -> o.sol }, p.mut)
    }
    val turn = seen.firstOrNull { it.measured }?.t
    drawPath(path({ it.v }, { !it.measured || it.t == turn }), p.acc, style = round(2f, PathEffect.dashPathEffect(floatArrayOf(5 * u, 4 * u))))
    drawPath(path({ it.v }, { it.measured }), p.acc, style = round(2.4f, null))
    if (turn != null && turn > seen.first().t) {
        val at = x(turn)
        drawLine(p.mut, Offset(at, top), Offset(at, low), 1 * u, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2 * u, 4 * u)))
        if (at > 60 * u) word(m, "what if", at - 8 * u, low - 8 * u, p.mut, 2)
        if (at < w - 70 * u) word(m, "measured", at + 8 * u, low - 8 * u, p.mut)
    }
    if (s.on("moved")) {
        for (o in s.points) {
            val sum = (if (abs(o.own) >= 1) o.own else 0.0) + if (o.lent) o.borrowed else 0.0
            if (!o.measured || abs(sum) < 1 || o.t == turn) continue
            val at = x(o.t)
            val dir = if (sum > 0) -1 else 1
            val c = bottom - 6 * u
            drawPath(
                Path().apply {
                    moveTo(at - 5 * u, c - dir * 4 * u)
                    lineTo(at + 5 * u, c - dir * 4 * u)
                    lineTo(at, c + dir * 5 * u)
                    close()
                },
                p.ink,
            )
            if (s.look.span < 260 * DAY && !s.hide) word(m, signed(sum, 0), at, c - 13 * u, p.mut, 1)
        }
    }
    // ---- the names, clear of every line
    val end = min(x(last.t), w)
    val near = s.points.filter { x(it.t) > end - 74 * u && x(it.t) <= end + 2 * u }
    val put = ArrayList<Float>()
    for ((name, of, c) in names) {
        val own = near.map(of).filter { it > 0 }.map(y)
        if (own.isEmpty()) continue
        val rest = names.filter { it.first != name }.flatMap { o -> near.map(o.second).filter { it > 0 }.map(y) } + put + near.map { y(it.v) }
        val at = clearOf(own, rest, top + 6 * u, low - 6 * u, u)
        put += at
        word(m, name, end - 8 * u, at, c, 2, true)
    }
    drawCircle(p.bg, 7 * u, Offset(x(last.t), y(last.v)))
    drawCircle(p.acc, 5 * u, Offset(x(last.t), y(last.v)))
}

private fun DrawScope.candles(
    s: Scene, all: List<Bar>, seen: List<Bar>, p: Palette, m: Ink, u: Float, vh: Float, bottom: Float, w: Float, x: (Double) -> Float, y: (Double) -> Float,
) {
    val cw = (s.step / s.look.span).toFloat() * w
    if (vh > 0) {
        val most = seen.maxOf { it.volume }.coerceAtLeast(1e-9)
        for (o in seen) {
            val tall = (o.volume / most).toFloat() * vh
            drawRect(if (o.close >= o.open) p.up else p.down, Offset(x(o.t.toDouble()) + cw * 0.15f, bottom - tall), Size(max(1f, cw * 0.7f), tall), alpha = 0.35f)
        }
    }
    if (s.on("line") || cw < 2.2f * u) {
        val path = Path()
        seen.forEachIndexed { i, o -> if (i == 0) path.moveTo(x(o.t.toDouble()) + cw, y(o.close)) else path.lineTo(x(o.t.toDouble()) + cw, y(o.close)) }
        drawPath(path, p.acc, style = Stroke(2 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
        val wick = arrayOf(Path(), Path())
        val body = arrayOf(Path(), Path())
        val half = max(0.8f * u, cw * 0.32f)
        for (o in seen) {
            val k = if (o.close >= o.open) 0 else 1
            val at = x(o.t.toDouble()) + cw / 2
            wick[k].moveTo(at, y(o.high))
            wick[k].lineTo(at, y(o.low))
            val high = y(max(o.open, o.close))
            body[k].addRect(Rect(at - half, high, at + half, max(high + 1.4f * u, y(min(o.open, o.close)))))
        }
        val line = Stroke(1.2f * u)
        drawPath(wick[1], p.down, style = line)
        drawPath(body[1], p.down)
        drawPath(wick[0], p.up, style = line)
        drawPath(body[0], if (half > 1.8f * u) p.bg else p.up)
        drawPath(body[0], p.up, style = line)
    }
    if (s.on("averages")) {
        listOf(20 to null, 50 to floatArrayOf(6 * u, 3 * u), 200 to floatArrayOf(2 * u, 3 * u)).forEachIndexed { i, (n, d) ->
            if (all.size <= n) return@forEachIndexed
            val path = Path()
            var sum = 0.0
            var pen = false
            var named = false
            all.forEachIndexed { j, o ->
                sum += o.close
                if (j >= n) sum -= all[j - n].close
                val at = x(o.t.toDouble()) + cw / 2
                if (j >= n - 1 && at > -cw) {
                    val v = y(sum / n)
                    if (pen) path.lineTo(at, v) else path.moveTo(at, v)
                    pen = true
                    if (!named && at > (8 + i * 40) * u) {
                        named = true
                        word(m, "$n", at + 4 * u, v - 9 * u, p.ink)
                    }
                }
            }
            drawPath(path, p.ink, alpha = 0.8f - i * 0.15f, style = Stroke(1.3f * u, join = StrokeJoin.Round, pathEffect = d?.let { PathEffect.dashPathEffect(it) }))
        }
    }
    if (s.on("trades")) {
        for (o in Charts.trades(s.coin)) {
            if (o.t < s.look.a || o.t > s.look.b) continue
            val bar = seen.firstOrNull { o.t >= it.t && o.t < it.t + s.step } ?: continue
            val at = x(bar.t.toDouble()) + cw / 2
            val buy = o.qty > 0
            val c = if (buy) y(bar.low) + 14 * u else y(bar.high) - 14 * u
            val k = if (buy) 1 else -1
            val sign = Path().apply {
                moveTo(at, c - k * 7 * u)
                lineTo(at + 7 * u, c + k * 5 * u)
                lineTo(at - 7 * u, c + k * 5 * u)
                close()
            }
            drawPath(sign, p.bg, style = Stroke(3 * u, join = StrokeJoin.Round))
            drawPath(sign, p.acc)
            if (s.look.span < 12 * DAY && at > 50 * u && at < w - 40 * u) word(m, if (buy) "bought" else "sold", at, c + k * 14 * u, p.ink, 1)
        }
    }
}

// ================================================================================================ sharing
private fun picture(s: Scene, p: Palette, fonts: FontFamily.Resolver, unit: Float, title: String): ImageBitmap {
    val w = (720 * unit).toInt().coerceAtMost(2160)
    val h = w * 500 / 720
    val out = ImageBitmap(w, h)
    val u = w / 720f
    val scale = Density(u * 1.35f, 1f)
    CanvasDrawScope().draw(scale, LayoutDirection.Ltr, GraphicsCanvas(out), Size(w.toFloat(), h.toFloat())) {
        drawRect(p.bg)
        val k = this.density
        val a = Ink(TextMeasurer(fonts, scale, LayoutDirection.Ltr, 32))      // the same letters, measured for the picture's own scale
        word(a, title, 14 * k, 18 * k, p.ink, 0, true)
        word(a, if (s.hide) "in percent" else "", size.width - 14 * k, 18 * k, p.mut, 2)
        word(a, "${date(max(s.look.a, FIRST), s.zone, "d MMM yyyy")} to ${date(min(s.look.b, System.currentTimeMillis() / 1000.0), s.zone, "d MMM yyyy")}", 14 * k, size.height - 14 * k, p.mut)
        if (!Store.connected) word(a, MADE_UP, size.width - 14 * k, size.height - 14 * k, p.mut, 2)
        val inner = Size(size.width - 14 * k, size.height - 62 * k)
        drawContext.transform.translate(14 * k, 34 * k)
        val was = drawContext.size
        drawContext.size = inner
        paint(s, p, a)
        drawContext.size = was
        drawContext.transform.translate(-14 * k, -34 * k)
    }
    return out
}

private fun send(a: MainActivity, picture: ImageBitmap) {
    val dir = File(a.cacheDir, "share").apply { mkdirs() }
    val f = File(dir, "axiom.png")
    f.outputStream().use { picture.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(a, "${a.packageName}.share", f)
    val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    i.clipData = ClipData.newRawUri(null, uri)
    a.startActivity(Intent.createChooser(i, null))
}
