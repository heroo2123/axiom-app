package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Store
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Figures that roll digit by digit. One small picture: the ten digits are measured once, and while they roll only their place changes. */
@Composable
fun Rolling(text: String, p: Palette, size: Float, modifier: Modifier = Modifier, still: Boolean = false) {
    val density = LocalDensity.current
    val m = rememberTextMeasurer(24)
    val st = style(p.ink, size, FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
    val digits = remember(density, p, size) { List(10) { m.measure(it.toString(), st) } }
    val signs = remember(density, p, size, text) { text.filter { it !in '0'..'9' }.toSet().associateWith { m.measure(it.toString(), st) } }
    val at = remember { List(16) { Animatable(0f) } }      // counted from the right, so that a longer number does not move the others
    LaunchedEffect(text, still) {
        text.reversed().forEachIndexed { i, ch ->
            if (ch in '0'..'9' && i < at.size) launch {
                if (still) at[i].snapTo((ch - '0').toFloat()) else at[i].animateTo((ch - '0').toFloat(), Springs.soft())
            }
        }
    }
    val wide = text.sumOf { if (it in '0'..'9') digits[0].size.width else signs[it]?.size?.width ?: 0 }
    val high = digits[0].size.height
    Canvas(modifier.size(with(density) { wide.toDp() }, with(density) { high.toDp() }).semantics { contentDescription = text }) {
        var x = 0f
        clipRect {
            text.forEachIndexed { i, ch ->
                val place = text.length - 1 - i
                if (ch in '0'..'9' && place < at.size) {
                    val v = at[place].value.coerceIn(0f, 9f)
                    val d = v.toInt()
                    drawText(digits[d], topLeft = Offset(x, (d - v) * high))
                    if (d < 9 && v > d) drawText(digits[d + 1], topLeft = Offset(x, (d + 1 - v) * high))
                    x += digits[0].size.width
                } else {
                    signs[ch]?.let {
                        drawText(it, topLeft = Offset(x, 0f))
                        x += it.size.width
                    }
                }
            }
        }
    }
}

/** A text that is measured already, with its place. */
private class Put(val text: TextLayoutResult, val at: Offset)

private fun put(m: TextMeasurer, t: String, x: Float, y: Float, c: Color, right: Boolean = false, strong: Boolean = false): Put {
    val l = m.measure(t, style(c, 12f, if (strong) FontWeight.SemiBold else FontWeight.Normal, height = 1.2f), softWrap = false, maxLines = 1)
    return Put(l, Offset(if (right) x - l.size.width else x, y - l.size.height / 2f))
}

private fun DrawScope.show(l: List<Put>) = l.forEach { drawText(it.text, topLeft = it.at) }

private fun Density.dash(on: Float, off: Float): PathEffect = PathEffect.dashPathEffect(floatArrayOf(on.dp.toPx(), off.dp.toPx()))

/** Lines of the grid: round numbers, about three of them; on the percent scale 1, 2, 5, 10 … */
private fun grid(lo: Float, hi: Float, log: Boolean): List<Float> {
    if (log) {
        val out = mutableListOf<Float>()
        var ten = 10f.pow(floor(log10(lo.coerceAtLeast(1f))))
        while (ten < hi) {
            for (k in listOf(1f, 2f, 5f)) if (k * ten > lo && k * ten < hi) out += k * ten
            ten *= 10f
        }
        return if (out.size > 5) out.filterIndexed { i, _ -> (out.size - 1 - i) % 2 == 0 } else out
    }
    val raw = (hi - lo) / 3f
    val ten = 10f.pow(floor(log10(raw.coerceAtLeast(0.01f))))
    val step = ten * (listOf(1f, 2f, 2.5f, 5f, 10f).firstOrNull { it * ten >= raw } ?: 10f)
    return generateSequence(ceil(lo / step) * step) { it + step }.takeWhile { it < hi }.toList()
}

/** Where everything of the balance picture lies: worked out when the lines change, not when the finger moves. */
private class Geo(val v: FloatArray, val c: FloatArray, val w: Float, val h: Float, val top: Float, private val lo: Float, private val hi: Float, private val even: Float, private val tail: Float) {
    private val span = ln(hi / lo.coerceAtLeast(1f))
    fun y(a: Float): Float {
        val plain = (hi - a) / (hi - lo)
        val part = if (even == 0f) plain else plain + (ln(hi / a.coerceAtLeast(1f)) / span - plain) * even
        return top + part * (h - top)
    }

    fun x(i: Int): Float = i / (v.size - 1f) * (w - tail)
    fun lines(): List<Float> = grid(lo, hi, even > 0.5f)
}

private const val RIGHT = 46f

private fun Density.geo(size: Size, from: FloatArray, to: FloatArray, fromB: FloatArray, toB: FloatArray, q: Float, n: Float, even: Float, real: Boolean): Geo {
    val v = FloatArray(from.size) { from[it] + (to[it] - from[it]) * q }
    val c = FloatArray(fromB.size) { fromB[it] + (toB[it] - fromB[it]) * q }
    var lo = v.min()
    var hi = v.max()
    lo += (minOf(lo, c.min()) - lo) * n
    hi += (maxOf(hi, c.max()) - hi) * n
    val pad = ((hi - lo) * 0.08f).coerceAtLeast(hi * 0.0005f).coerceAtLeast(0.01f)
    return Geo(v, c, size.width - RIGHT.dp.toPx(), size.height - 28.dp.toPx(), 16.dp.toPx(), if (real) lo * 0.9f else lo - pad, hi + pad, even, 4.dp.toPx())
}

/** Where a name can stand beside its line without lying on any line: the free place nearest to the line's end, not beyond the other line. */
internal fun clearOf(own: List<Float>, other: List<Float>, top: Float, bottom: Float, unit: Float): Float {
    val all = own + other
    val end = own.last()
    val mate = other.last()
    var best = Float.NaN
    var far = Float.MAX_VALUE
    var y = top
    while (y <= bottom) {
        if (all.none { it > y - 10 * unit && it < y + 10 * unit }) {
            val d = abs(y - end) + if ((mate - end) * (mate - y) < 0) 70 * unit else 0f
            if (d < far) {
                far = d
                best = y
            }
        }
        y += unit
    }
    return if (best.isNaN()) top else best
}

/**
 * The balance and, thinner and in Bitcoin's orange beside it, the same money in Bitcoin. A new period does not replace the lines, the same lines become the new ones.
 * Slide a finger along them: both are read at once. The lines are one kept picture; the finger moves only what lies above it.
 */
@Composable
fun BalanceCard(p: Palette, curves: List<Curve>, quote: String, period: Int, onPeriod: (Int) -> Unit, compact: Boolean = false, onFull: (Rect?) -> Unit = {}) {
    val coin = Store.coin
    val percent = Store.percent
    val cur = curves[period]
    val t = remember { Animatable(1f) }
    val b = remember { Animatable(if (coin) 1f else 0f) }
    val g = remember { Animatable(0f) }
    var from by remember { mutableStateOf(cur.values) }
    var to by remember { mutableStateOf(cur.values) }
    var fromB by remember { mutableStateOf(cur.btc) }
    var toB by remember { mutableStateOf(cur.btc) }
    var why by remember { mutableStateOf(false) }
    LaunchedEffect(cur) {
        if (cur.values !== to) {
            val k = t.value
            val a = from
            val c = to
            val a2 = fromB
            val c2 = toB
            t.snapTo(0f)
            from = FloatArray(a.size) { a[it] + (c[it] - a[it]) * k }
            fromB = FloatArray(a2.size) { a2[it] + (c2[it] - a2[it]) * k }
            to = cur.values
            toB = cur.btc
            Frames.begin("period")
            t.animateTo(1f, Springs.line())
            Frames.end()
        }
    }
    LaunchedEffect(coin) { b.animateTo(if (coin) 1f else 0f, Springs.line()) }
    LaunchedEffect(percent, cur.real > 0) { g.animateTo(if (percent && cur.real > 0) 1f else 0f, Springs.line()) }
    val m = rememberTextMeasurer(32)
    val place = remember { arrayOfNulls<Rect>(1) }      // where the card lies now; no state, so that scrolling draws nothing anew
    Card(p, Modifier.onGloballyPositioned { place[0] = it.boundsInRoot() }) {
        Choice(p, curves.map { it.name }, period, onPeriod)
        val room = Modifier.padding(top = 10.dp).fillMaxWidth().height(if (compact) 150.dp else 200.dp)
        if (cur.empty.isNotEmpty()) {
            Box(room, contentAlignment = Alignment.Center) { T(cur.empty, p.mut, size = 14f, align = TextAlign.Center) }
        } else {
            Box(room.spread { onFull(place[0]) }.semantics { contentDescription = "Balance ${cur.words}, now ${num(cur.values.last().toDouble())} $quote. ${if (coin) cur.beside(cur.values.size - 1, quote) else ""}" }) {
                Spacer(
                    Modifier.matchParentSize().drawWithCache {
                        val n = b.value
                        val o = geo(size, from, to, fromB, toB, t.value, n, g.value, cur.real > 0)
                        val end = o.v.size - 1
                        fun path(a: FloatArray, first: Int, last: Int) = Path().apply { for (i in first..last) if (i == first) moveTo(o.x(i), o.y(a[i])) else lineTo(o.x(i), o.y(a[i])) }
                        val btc = path(o.c, 0, end)
                        val old = if (cur.real > 0) path(o.v, 0, cur.real) else null
                        val now = path(o.v, cur.real, end)
                        val lines = o.lines()
                        val near = (0..end).filter { o.x(it) > o.w - 74.dp.toPx() }
                        val name = clearOf(near.map { o.y(o.c[it]) }, near.map { o.y(o.v[it]) }, 6.dp.toPx(), o.h - 4.dp.toPx(), 1.dp.toPx())
                        val texts = lines.map { put(m, num(it.toDouble(), if (it < 10f) 2 else 0), size.width, o.y(it), p.mut, right = true) } + listOf(
                            put(m, cur.labels(0), 0f, size.height - 8.dp.toPx(), p.mut), put(m, cur.labels(end), o.w, size.height - 8.dp.toPx(), p.mut, right = true),
                        )
                        val coinName = put(m, "Bitcoin", o.w - 10.dp.toPx(), name, p.btc, right = true, strong = true)
                        val thin = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dashed = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round, pathEffect = dash(4f, 3f))
                        val solid = Stroke(2.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dots = dash(2f, 5f)
                        onDrawBehind {
                            for (a in lines) drawLine(p.line, Offset(0f, o.y(a)), Offset(o.w, o.y(a)), 1.dp.toPx())
                            if (cur.real == 0) drawLine(p.mut, Offset(0f, o.y(o.v[0])), Offset(o.w, o.y(o.v[0])), 1.dp.toPx(), pathEffect = dots, alpha = 0.7f)
                            if (n > 0.01f) {
                                drawPath(btc, p.btc, alpha = n.coerceIn(0f, 1f), style = thin)
                                drawText(coinName.text, topLeft = coinName.at, alpha = n.coerceIn(0f, 1f))
                            }
                            if (old != null) {
                                drawPath(old, p.acc, alpha = 0.8f, style = dashed)
                                val y = o.y(o.v[cur.real])
                                drawLine(p.mut, Offset(o.x(cur.real), y - 10.dp.toPx()), Offset(o.x(cur.real), y + 10.dp.toPx()), 1.dp.toPx())
                            }
                            drawPath(now, p.acc, style = solid)
                            show(texts)
                        }
                    },
                )
                Finger(p, cur) { size -> geo(size, from, to, fromB, toB, t.value, b.value, g.value, cur.real > 0) }
            }
            if (coin) Beside(p, cur, quote)
        }
        if (!compact && cur.more.isNotEmpty()) LongText(p, cur.more, p.mut, Modifier.padding(top = 8.dp), 13f, 3)
        Row(Modifier.fillMaxWidth().padding(top = if (compact) 2.dp else 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Switch(p, "Bitcoin", coin) { Store.flipCoin() }
            if (cur.real > 0) Switch(p, if (compact) "%" else "Percent scale", percent, "Percent scale") { Store.flipPercent() }
            if (!compact || cur.real == 0) Box(
                Modifier.size(44.dp).semantics { contentDescription = "What are these lines?" }.clickable(interactionSource = null, indication = null) { why = !why },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(24.dp).pill(p.soft, 12.dp), contentAlignment = Alignment.Center) { T("i", p.mut, size = 13f, weight = FontWeight.SemiBold) } }
            Spacer(Modifier.weight(1f))
            Sign(p, "Fill the screen", FULL) { onFull(place[0]) }
        }
        if (why) {
            T(
                "Blue: your whole account. Orange: the same money at the start, all put into Bitcoin and left alone. Money that comes in or goes out without being a gain (a deposit, a withdrawal, " +
                    "the first day of a coin) buys or sells Bitcoin in the orange line at that moment. Fees and funding are in your line, not in Bitcoin's." +
                    (if (cur.real > 0) "\nPercent scale: the same height is the same percent, so the early years can be read too." else ""),
                p.mut, Modifier.padding(top = 4.dp), 13f,
            )
        }
    }
}

/** Two fingers spread on a small chart open it to the whole screen. */
fun Modifier.spread(open: () -> Unit): Modifier = this.pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var wide = 1f
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val fingers = e.changes.count { it.pressed }
            if (fingers == 0) break
            if (fingers >= 2) {
                wide *= e.calculateZoom()
                e.changes.forEach { it.consume() }
                if (wide > 1.2f) {
                    open()
                    break
                }
            }
        }
    }
}

/** What the finger touches on the line; -1 = nothing. Shown in the big number too. */
var touched by mutableIntStateOf(-1)

/** Only this is drawn anew while the finger slides. */
@Composable
private fun BoxScope.Finger(p: Palette, cur: Curve, where: Density.(Size) -> Geo) {
    val view = LocalView.current
    Canvas(
        Modifier.matchParentSize().pointerInput(cur) {
            fun set(x: Float) {
                val i = (x / (size.width - RIGHT.dp.toPx()) * (Curve.POINTS - 1)).roundToInt().coerceIn(0, Curve.POINTS - 1)
                if (i != touched) {
                    if (touched >= 0 && (i % 3 == 0 || cur.real > 0 && i == cur.best)) Knock.tick(view)
                    touched = i
                }
            }
            fun gone() {
                touched = -1
                Frames.end()
            }
            detectHorizontalDragGestures(
                onDragStart = {
                    Frames.begin("finger")
                    set(it.x)
                },
                onDragEnd = { gone() }, onDragCancel = { gone() },
                onHorizontalDrag = { change, _ ->
                    change.consume()
                    set(change.position.x)
                },
            )
        },
    ) {
        val o = this.where(size)
        val i = if (touched in o.v.indices) touched else o.v.size - 1
        if (touched >= 0) {
            drawLine(p.ink, Offset(o.x(i), 0f), Offset(o.x(i), o.h), 1.dp.toPx())
            if (Store.coin) {
                drawCircle(p.card, 6.dp.toPx(), Offset(o.x(i), o.y(o.c[i])))
                drawCircle(p.btc, 4.dp.toPx(), Offset(o.x(i), o.y(o.c[i])))
            }
        }
        drawCircle(p.card, 7.dp.toPx(), Offset(o.x(i), o.y(o.v[i])))
        drawCircle(p.acc, 5.dp.toPx(), Offset(o.x(i), o.y(o.v[i])))
    }
}

@Composable
private fun Beside(p: Palette, cur: Curve, quote: String) {
    T(cur.beside(if (touched in cur.values.indices) touched else cur.values.size - 1, quote), p.ink, Modifier.padding(top = 8.dp), 14f, least = 2, lines = 3)
}

/** A small switch with its name: filled = on. Its sign says it too, so it does not depend on the colour. */
@Composable
private fun Switch(p: Palette, name: String, on: Boolean, said: String = name, flip: () -> Unit) {
    val view = LocalView.current
    Row(
        Modifier.height(44.dp).semantics { contentDescription = "$said, ${if (on) "on" else "off"}" }.clickable(interactionSource = null, indication = null) {
            Knock.tap(view)
            flip()
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.height(32.dp).pill(if (on) p.accSoft else p.soft, 10.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T(if (on) "\u2713 $name" else name, if (on) p.ink else p.mut, size = 13f, weight = FontWeight.Medium, lines = 1)
        }
    }
}

/** A row of choices with one moving light under the chosen one. */
@Composable
fun Choice(p: Palette, names: List<String>, at: Int, onPick: (Int) -> Unit) {
    val view = LocalView.current
    val x = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { x.animateTo(at.toFloat(), Springs.snap()) }
    val m = rememberTextMeasurer(16)
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp).pill(p.soft, 12.dp).padding(3.dp)) {
        val all = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val (letters, wide) = remember(names, all, density) { roomFor(names, all, with(density) { 12.dp.toPx() }) { t, s -> m.measure(t, style(p.ink, s, FontWeight.SemiBold), softWrap = false, maxLines = 1).size.width.toFloat() } }
        Canvas(Modifier.matchParentSize()) {
            val i = x.value.toInt().coerceIn(0, (names.size - 2).coerceAtLeast(0))
            val q = x.value - i
            val left = wide.take(i).sum()
            val next = wide.getOrElse(i + 1) { wide[i] }
            drawRoundRect(p.card, Offset(left + q * wide[i], 0f), Size((wide[i] + q * (next - wide[i])).coerceAtLeast(0f), size.height), CornerRadius(9.dp.toPx()))
        }
        Row(Modifier.matchParentSize()) {
            names.forEachIndexed { i, n ->
                Box(
                    Modifier.weight(wide[i].coerceAtLeast(1f)).height(38.dp).clickable(interactionSource = null, indication = null) {
                        Knock.tap(view)
                        onPick(i)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    T(n, if (i == at) p.ink else p.mut, size = letters, weight = if (i == at) FontWeight.SemiBold else FontWeight.Medium, lines = 1)
                }
            }
        }
    }
}

/** Equal parts as long as every word fits; then each word gets the room it needs, and only when that is not enough the letters get smaller. No word is cut. */
internal fun roomFor(names: List<String>, all: Float, edge: Float, measure: (String, Float) -> Float): Pair<Float, List<Float>> {
    var letters = 14f
    var need = names.map { measure(it, letters) }
    if (need.all { it + edge <= all / names.size }) return letters to names.map { all / names.size }
    while (need.sum() + edge * names.size > all && letters > 9f) {
        letters -= 0.5f
        need = names.map { measure(it, letters) }
    }
    val rest = (all - need.sum()) / names.size
    return letters to need.map { (it + rest).coerceAtLeast(1f) }
}

/** What made today: bars left and right of one zero line. */
@Composable
fun TodayCard(p: Palette) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, Springs.soft()) }
    Card(p) {
        T("What made today", p.ink, size = 15f, weight = FontWeight.SemiBold)
        T("Together ${signed(Sample.TOTAL - Sample.START)} USDT", p.mut, Modifier.padding(top = 8.dp, bottom = 8.dp), 14f)
        Sample.today.forEach { (n, v) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                T(n, p.ink, size = 14f)
                T(signed(v), if (v < 0) p.down else p.up, size = 14f, weight = FontWeight.SemiBold)
            }
            Canvas(Modifier.fillMaxWidth().height(22.dp)) {
                val lo = -6.25f
                val hi = 34.5f
                val z = -lo / (hi - lo) * size.width
                val l = v.toFloat() / (hi - lo) * size.width * grow.value
                drawRoundRect(
                    if (v < 0) p.down else p.up, Offset(if (l < 0) z + l else z, 3.dp.toPx()),
                    Size(abs(l).coerceAtLeast(2f), 12.dp.toPx()), CornerRadius(4.dp.toPx()),
                )
                drawLine(p.mut, Offset(z, 0f), Offset(z, 18.dp.toPx()), 1.5.dp.toPx())
            }
        }
        T("Autopilot brought the most; your own trade in SOL cost the most.", p.mut, Modifier.padding(top = 4.dp), 14f)
    }
}

private class Mark(val name: String, val at: Double, val now: Boolean)

/** Candles with the orders that rest at the exchange: drawn once as four shapes, then only uncovered from the left. */
@Composable
fun Candles(p: Palette, o: Position, candles: List<Candle>, modifier: Modifier = Modifier) {
    val m = rememberTextMeasurer(16)
    val show = remember(o.id) { Animatable(0f) }
    LaunchedEffect(o.id) {
        delay(320)      // the page has come to rest
        show.animateTo(1f, Springs.soft())
    }
    Spacer(
        modifier.fillMaxWidth().height(268.dp).semantics { contentDescription = "${o.name}, 4-hour candles with entry${if (o.stop != null) ", stop" else ""}${if (o.target != null) " and target" else ""}" }.drawWithCache {
            val w = size.width - 66.dp.toPx()
            val all = candles.map { it.high } + candles.map { it.low } + listOfNotNull(o.stop, o.target, o.now)
            val pad = ((all.max() - all.min()) * 0.06).coerceAtLeast(o.now * 0.0005)
            val lo = all.min() - pad
            val hi = all.max() + pad
            val h = size.height - 12.dp.toPx()
            fun y(v: Double): Float = ((hi - v) / (hi - lo)).toFloat() * h
            val st = w / candles.size
            val upWick = Path()
            val upBody = Path()
            val downWick = Path()
            val downBody = Path()
            candles.forEachIndexed { i, c ->
                val up = c.close >= c.open
                val x = i * st + st / 2
                (if (up) upWick else downWick).run {
                    moveTo(x, y(c.high))
                    lineTo(x, y(c.low))
                }
                val top = y(maxOf(c.open, c.close))
                val high = (y(minOf(c.open, c.close)) - top).coerceAtLeast(1.5.dp.toPx())
                (if (up) upBody else downBody).addRect(Rect(x - st * 0.32f, top, x + st * 0.32f, top + high))
            }
            val marks = buildList {
                if (o.target != null) add(Mark("Target", o.target, false))
                add(Mark(if (o.short) "Sold at" else "Entry", o.entry, false))
                add(Mark("Now", o.now, true))
                if (o.stop != null) add(Mark("Stop", o.stop, false))
            }.filter { it.at in lo..hi }.sortedByDescending { it.at }
            val gap = 31.dp.toPx()
            val ys = FloatArray(marks.size) { y(marks[it].at) }
            repeat(6) {
                for (i in 1 until ys.size) {
                    val short = gap - (ys[i] - ys[i - 1])
                    if (short > 0) {
                        ys[i] += short / 2
                        ys[i - 1] -= short / 2
                    }
                }
            }
            val texts = marks.flatMapIndexed { i, k ->
                val ly = ys[i].coerceIn(14.dp.toPx(), size.height - 14.dp.toPx())
                listOf(put(m, k.name, size.width, ly - 7.dp.toPx(), p.mut, right = true), put(m, price(k.at), size.width, ly + 7.dp.toPx(), if (k.now) p.acc else p.ink, right = true, strong = true))
            }
            val line = Stroke(1.2.dp.toPx())
            val dots = dash(1.5f, 4f)
            val dashes = dash(6f, 4f)
            onDrawBehind {
                val seen = w * show.value.coerceIn(0f, 1f)
                clipRect(right = seen) {
                    drawPath(downWick, p.down, style = line)
                    drawPath(downBody, p.down)
                    drawPath(upWick, p.up, style = line)
                    drawPath(upBody, p.card)
                    drawPath(upBody, p.up, style = line)
                    marks.forEach { k ->
                        val e = if (k.now) null else if (k.name == "Entry" || k.name == "Sold at") dots else dashes
                        drawLine(if (k.now) p.acc else p.ink, Offset(0f, y(k.at)), Offset(w, y(k.at)), 1.5.dp.toPx(), pathEffect = e)
                    }
                }
                show(texts)
            }
        },
    )
}

/** Where a trade stands: stop on the left, target on the right, whatever its direction. Without a target there is nothing to draw. */
@Composable
fun Rail(p: Palette, o: Position, modifier: Modifier = Modifier) {
    val target = o.target ?: return
    val m = rememberTextMeasurer(8)
    Spacer(
        modifier.fillMaxWidth().height(38.dp).drawWithCache {
            val far = o.stop ?: (o.entry - (target - o.entry) * 2.2)
            val a = 4.dp.toPx()
            val b = size.width - a
            fun x(v: Double): Float = (a + ((v - far) / (target - far)).toFloat() * (b - a)).coerceIn(a, b)
            val y = 9.dp.toPx()
            val six = 6.dp.toPx()
            val c = if (o.result >= 0) p.up else p.down
            val e = x(o.entry)
            val n = x(o.now)
            val dots = dash(2f, 5f)
            val texts = listOf(put(m, if (o.stop != null) "stop ${price(o.stop)}" else "no stop", 0f, 28.dp.toPx(), p.mut), put(m, "target ${price(target)}", size.width, 28.dp.toPx(), p.mut, right = true))
            onDrawBehind {
                if (o.stop != null) {
                    drawLine(p.soft, Offset(a, y), Offset(b, y), 4.dp.toPx(), StrokeCap.Round)
                    drawLine(p.ink, Offset(a, y - six), Offset(a, y + six), 2.dp.toPx())
                } else {
                    drawLine(p.mut, Offset(a, y), Offset(e, y), 2.dp.toPx(), pathEffect = dots)
                    drawLine(p.soft, Offset(e, y), Offset(b, y), 4.dp.toPx())
                }
                drawLine(c, Offset(e, y), Offset(n, y), 4.dp.toPx())
                drawLine(p.ink, Offset(b, y - six), Offset(b, y + six), 2.dp.toPx())
                drawLine(p.mut, Offset(e, y - 5.dp.toPx()), Offset(e, y + 5.dp.toPx()), 2.dp.toPx())
                drawCircle(p.card, 8.dp.toPx(), Offset(n, y))
                drawCircle(c, six, Offset(n, y))
                show(texts)
            }
        },
    )
}
