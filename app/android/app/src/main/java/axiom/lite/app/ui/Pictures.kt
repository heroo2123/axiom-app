package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Bars
import axiom.lite.app.core.Block
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Share
import axiom.lite.app.core.Store
import kotlin.math.abs
import kotlin.math.ln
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
    val l = m.measure(typo(t), style(c, 12f, if (strong) FontWeight.SemiBold else FontWeight.Normal, height = 1.2f), softWrap = false, maxLines = 1)
    val left = if (right) x - l.size.width else x
    return Put(l, Offset(left, y - l.size.height / 2f))
}

private fun DrawScope.show(l: List<Put>) = l.forEach { drawText(it.text, topLeft = it.at) }

private fun Density.dash(on: Float, off: Float): PathEffect = PathEffect.dashPathEffect(floatArrayOf(on.dp.toPx(), off.dp.toPx()))

/** Where everything of the balance picture lies: worked out when the lines change, not when the finger moves. */
private class Geo(val v: FloatArray, val c: FloatArray, val w: Float, val h: Float, val top: Float, private val lo: Float, private val hi: Float, private val even: Float, private val tail: Float) {
    private val span = ln(hi / lo.coerceAtLeast(1f))
    fun y(a: Float): Float {
        val plain = (hi - a) / (hi - lo)
        val part = if (even == 0f) plain else plain + (ln(hi / a.coerceAtLeast(1f)) / span - plain) * even
        return top + part * (h - top)
    }

    fun x(i: Int): Float = i / (v.size - 1f) * (w - tail)
}

private fun Density.geo(size: Size, from: FloatArray, to: FloatArray, fromB: FloatArray, toB: FloatArray, q: Float, n: Float, even: Float, real: Boolean): Geo {
    val v = FloatArray(from.size) { from[it] + (to[it] - from[it]) * q }
    val c = FloatArray(fromB.size) { fromB[it] + (toB[it] - fromB[it]) * q }
    var lo = v.min()
    var hi = v.max()
    lo += (minOf(lo, c.min()) - lo) * n
    hi += (maxOf(hi, c.max()) - hi) * n
    val pad = ((hi - lo) * 0.08f).coerceAtLeast(hi * 0.0005f).coerceAtLeast(0.01f)
    return Geo(v, c, size.width, size.height - 44.dp.toPx(), 24.dp.toPx(), if (real) lo * 0.9f else lo - pad, hi + pad, even, 5.dp.toPx())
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
 * Only the highest and the lowest value are named; every other one is read with a finger along the lines, or in the full screen. The lines are one kept picture; the finger
 * moves only what lies above it.
 */
@Composable
fun BalanceCard(p: Palette, curves: List<Curve>, quote: String, period: Int, onPeriod: (Int) -> Unit, onFull: (Rect?) -> Unit = {}) {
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
            if (moves) t.animateTo(1f, Springs.line()) else t.snapTo(1f)
            Frames.end()
        }
    }
    LaunchedEffect(coin) { b.animateTo(if (coin) 1f else 0f, Springs.line()) }
    LaunchedEffect(percent, cur.real > 0) { g.animateTo(if (percent && cur.real > 0) 1f else 0f, Springs.line()) }
    val m = rememberTextMeasurer(32)
    val place = remember { arrayOfNulls<Rect>(1) }      // where the card lies now; no state, so that scrolling draws nothing anew
    Sheet(p, Modifier.onGloballyPositioned { place[0] = it.boundsInRoot() }) {
        CardTitle(p, "How it went") {
            EndSign(p, "info", "What are these lines?", why) { why = !why }
            EndSign(p, "grow", "Fill the screen") { onFull(place[0]) }
        }
        Spacer(Modifier.height(Std.TITLE))
        Choice(p, curves.map { it.name }, period, onPeriod)
        val room = Modifier.padding(vertical = Std.GAP).fillMaxWidth().height(196.dp)
        if (cur.empty.isNotEmpty()) {
            Box(room, contentAlignment = Alignment.Center) { Tx(Ty.NOTE, cur.empty, p.mut, align = TextAlign.Center) }
        } else {
            Box(room.spread { onFull(place[0]) }.semantics { contentDescription = "Balance ${cur.words}, now ${num(cur.values.last().toDouble())} $quote. ${if (coin) cur.beside(cur.values.size - 1, quote) else ""}" }) {
                Spacer(
                    Modifier.matchParentSize().drawWithCache {
                        val n = b.value
                        val o = geo(size, from, to, fromB, toB, t.value, n, g.value, cur.real > 0)
                        val end = o.v.size - 1
                        val low = size.height - 24.dp.toPx()
                        fun path(a: FloatArray, first: Int, last: Int) = Path().apply { for (i in first..last) if (i == first) moveTo(o.x(i), o.y(a[i])) else lineTo(o.x(i), o.y(a[i])) }
                        val btc = path(o.c, 0, end)
                        val old = if (cur.real > 0) path(o.v, 0, cur.real) else null
                        val now = path(o.v, cur.real, end)
                        val under = path(o.v, 0, end).apply {
                            lineTo(o.x(end), low)
                            lineTo(o.x(0), low)
                            close()
                        }
                        val fill = Brush.verticalGradient(listOf(p.acc.copy(alpha = if (p.dark) 0.16f else 0.12f), p.acc.copy(alpha = 0f)), 24.dp.toPx(), low)
                        /**
                         * The highest or the lowest value, close to its own point and on no line. Never beyond the other line, where it would read as the other's value; unless both run so close
                         * together that this says nothing wrong. Without such a place, and for the value of now, which is the large number of the page and has its dot here, there is none.
                         */
                        fun name(i: Int, up: Boolean): Put? {
                            if (o.v[i] == o.v[end]) return null
                            val t = put(m, num(o.v[i].toDouble(), if (o.v.max() < 10f) 2 else 0), 0f, 0f, p.acc, strong = true)
                            val wide = t.text.size.width.toFloat()
                            val half = t.text.size.height / 2f
                            val me = Offset(o.x(i), o.y(o.v[i]))
                            val dot = Offset(o.x(end), o.y(o.v[end]))
                            val air = 2.dp.toPx()
                            val lines = if (n > 0.5f) listOf(o.v, o.c) else listOf(o.v)
                            fun free(r: Rect) = !r.inflate(8.dp.toPx()).contains(dot) && lines.none { a -> (1..end).any { o.x(it) >= r.left && o.x(it - 1) <= r.right && maxOf(o.y(a[it - 1]), o.y(a[it])) > r.top && minOf(o.y(a[it - 1]), o.y(a[it])) < r.bottom } }
                            var best: Rect? = null
                            var least = Float.MAX_VALUE
                            for ((k, left) in listOf((me.x - wide / 2).coerceIn(0f, (size.width - wide).coerceAtLeast(0f)), me.x - wide - 8.dp.toPx(), me.x + 8.dp.toPx()).withIndex()) {
                                if (left < 0f || left + wide > size.width) continue
                                for (step in 0..16) {
                                    val away = (if (k == 0) half + 6.dp.toPx() else 0f) + step * 2.dp.toPx()
                                    val y = if (up) me.y - away else me.y + away
                                    if (y < 8.dp.toPx() || y > low - 6.dp.toPx()) break
                                    val r = Rect(left, y - half, left + wide, y + half)
                                    if (!free(r.inflate(air))) continue
                                    val near = Offset(me.x.coerceIn(r.left, r.right), me.y.coerceIn(r.top, r.bottom))
                                    val far = (near - me).getDistance()
                                    val beside = (near.x / (o.x(end) / end)).roundToInt().coerceIn(0, end)
                                    val beyond = n > 0.5f && (o.y(o.c[i]) - me.y) * (o.y(o.c[beside]) - near.y) < 0f
                                    if (beyond && far > 16.dp.toPx()) continue
                                    val cost = far + (if (beyond) 40.dp.toPx() else 0f) + (if (k > 0) 4.dp.toPx() else 0f)
                                    if (cost < least) {
                                        least = cost
                                        best = r
                                    }
                                }
                            }
                            return best?.let { Put(t.text, it.topLeft) }
                        }
                        val hi = o.v.indices.maxBy { o.v[it] }
                        val lo = o.v.indices.minBy { o.v[it] }
                        val texts = listOfNotNull(
                            name(hi, true), if (o.v[hi] > o.v[lo]) name(lo, false) else null,
                            put(m, cur.labels(0), 0f, size.height - 7.dp.toPx(), p.mut), put(m, cur.labels(end), size.width, size.height - 7.dp.toPx(), p.mut, right = true),
                        )
                        val thin = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dashed = Stroke(1.8.dp.toPx(), join = StrokeJoin.Round, pathEffect = dash(4f, 3f))
                        val solid = Stroke(2.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        val dots = dash(2f, 5f)
                        onDrawBehind {
                            drawPath(under, fill)
                            if (cur.real == 0) drawLine(p.mut, Offset(0f, o.y(o.v[0])), Offset(o.x(end), o.y(o.v[0])), 1.dp.toPx(), pathEffect = dots, alpha = 0.7f)
                            if (n > 0.01f) drawPath(btc, p.btc, alpha = n.coerceIn(0f, 1f), style = thin)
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
        }
        if (LocalDensity.current.fontScale > 1.2f) {      // large letters: one under the other
            Key(p, "Your account", p.acc, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Key(p, "Bitcoin", p.btc, Modifier.fillMaxWidth(), coin) { Store.flipCoin() }
        } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Key(p, "Your account", p.acc, Modifier.weight(1f))
            Key(p, "Bitcoin", p.btc, Modifier.weight(1f), coin) { Store.flipCoin() }
        }
        if (cur.real > 0) {
            Spacer(Modifier.height(8.dp))
            Key(p, "Percent scale", null, Modifier.fillMaxWidth(), percent) { Store.flipPercent() }
        }
        // the help stands under the picture that it explains
        if (why) About(
            p,
            "Blue is your whole account, orange the same money put into Bitcoin on the first day and left alone. A deposit or a withdrawal is no result: both lines take it in. " +
                "Slide a finger along the line to read any day." + (if (cur.real > 0) " Percent scale: the same height is the same percent." else ""),
        )
        if (coin && cur.empty.isEmpty()) {
            T(cur.beside(if (touched in cur.values.indices) touched else cur.values.size - 1, quote), p.mut, Modifier.padding(top = Std.TITLE), Ty.TEXT.size, least = 2, lines = 3, height = Ty.TEXT.line / Ty.TEXT.size)
        }
        if (cur.more.isNotEmpty()) LongText(p, cur.more, p.mut, Modifier.padding(top = Std.TITLE), Ty.NOTE, 3)
    }
}

/** What a line of the picture is; with [flip] it can be switched off and on, and its sign says which, not only a colour. */
@Composable
private fun Key(p: Palette, name: String, c: Color?, modifier: Modifier, on: Boolean = true, flip: (() -> Unit)? = null) {
    val tap = if (flip == null) Modifier else Modifier.touch(p, "$name, ${if (on) "on" else "off"}", go = flip)
    Row(modifier.height(Std.TOUCH).pill(p.soft, Std.SMALL).then(tap), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (c != null) Box(Modifier.size(16.dp, 3.dp).pill(if (on) c else p.mut, 2.dp))
        Tx(Ty.NOTE, name, if (on) p.ink else p.mut, lines = 1, weight = FontWeight.Medium)
        if (flip != null && on) SignOf("ok", p.ink, Modifier.size(16.dp))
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
                val i = (x / (size.width - 5.dp.toPx()) * (Curve.POINTS - 1)).roundToInt().coerceIn(0, Curve.POINTS - 1)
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
            drawLine(p.ink, Offset(o.x(i), 0f), Offset(o.x(i), o.h + 20.dp.toPx()), 1.dp.toPx())
            if (Store.coin) {
                drawCircle(p.card, 6.dp.toPx(), Offset(o.x(i), o.y(o.c[i])))
                drawCircle(p.btc, 4.dp.toPx(), Offset(o.x(i), o.y(o.c[i])))
            }
        }
        drawCircle(p.card, 7.dp.toPx(), Offset(o.x(i), o.y(o.v[i])))
        drawCircle(p.acc, 5.dp.toPx(), Offset(o.x(i), o.y(o.v[i])))
    }
}

/** A row of choices, all equally wide, with one moving light under the chosen one. */
@Composable
fun Choice(p: Palette, names: List<String>, at: Int, onPick: (Int) -> Unit) {
    val x = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { if (at >= 0) x.animateTo(at.toFloat(), if (moves) Springs.snap() else tween(0)) }
    val m = rememberTextMeasurer(16)
    BoxWithConstraints(Modifier.fillMaxWidth().height(Std.TOUCH).pill(p.soft, 14.dp).padding(4.dp)) {
        val all = constraints.maxWidth.toFloat()
        val density = LocalDensity.current
        val (letters, wide) = remember(names, all, density) { roomFor(names, all, with(density) { 10.dp.toPx() }) { t, s -> m.measure(t, style(p.ink, s, FontWeight.SemiBold), softWrap = false, maxLines = 1).size.width.toFloat() } }
        if (at >= 0) Canvas(Modifier.matchParentSize()) {
            val i = x.value.toInt().coerceIn(0, (names.size - 2).coerceAtLeast(0))
            val q = (x.value - i).coerceIn(0f, 1f)
            val left = wide.take(i).sum() + q * wide[i]
            val next = wide.getOrElse(i + 1) { wide[i] }
            drawRoundRect(if (p.dark) Color(0xFF2B343C) else p.card, Offset(left, 0f), Size((wide[i] + q * (next - wide[i])).coerceAtLeast(0f), size.height), CornerRadius(10.dp.toPx()))
        }
        Row(Modifier.matchParentSize()) {
            names.forEachIndexed { i, n ->
                Box(Modifier.weight(wide[i].coerceAtLeast(1f)).fillMaxHeight().touch(p, round = 10.dp) { onPick(i) }.semantics {
                    role = Role.Tab
                    selected = i == at
                }, contentAlignment = Alignment.Center) {
                    T(n, if (i == at) p.ink else p.mut, size = letters, weight = if (i == at) FontWeight.SemiBold else FontWeight.Medium, lines = 1)
                }
            }
        }
    }
}

/** Equal parts, and letters as small as that needs; only when they would be too small to read each word gets the room it needs. No word is cut. */
internal fun roomFor(names: List<String>, all: Float, edge: Float, measure: (String, Float) -> Float): Pair<Float, List<Float>> {
    var letters = 13.5f
    var need = names.map { measure(it, letters) }
    while (need.any { it + edge > all / names.size } && letters > 10f) {
        letters -= 0.25f
        need = names.map { measure(it, letters) }
    }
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
fun TodayCard(p: Palette) = BlockCard(
    p, Block(
        "What made today", "Together ${signed(Sample.TOTAL - Sample.START)} USDT", "${Sample.today.maxBy { it.second }.first} brought the most, a trade ${Sample.today.minBy { it.second }.first.lowercase()} cost the most.", "",
        Bars(Sample.today.map { (n, v) -> Share(n, v, signed(v), if (v < 0) "down" else "up") }, true),
    ),
) { }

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
            val large = fontScale.coerceIn(1f, 1.4f)      // the name and the price under it keep their distance when the letters are large
            val gap = 33.dp.toPx() * large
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
                val ly = ys[i].coerceIn(14.dp.toPx() * large, size.height - 14.dp.toPx() * large)
                listOf(put(m, k.name, size.width, ly - 7.dp.toPx() * large, p.mut, right = true), put(m, price(k.at), size.width, ly + 7.dp.toPx() * large, if (k.now) p.acc else p.ink, right = true, strong = true))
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

/** Where a trade stands: stop on the left, target on the right, whatever its direction. The two prices stand in the chart above it. Without a target there is nothing to draw. */
@Composable
fun Rail(p: Palette, o: Position, modifier: Modifier = Modifier) {
    val target = o.target ?: return
    val said = if (o.stop == null) "It has no stop. Target ${price(target)}" else "Between the stop at ${price(o.stop)} and the target at ${price(target)}"
    Spacer(
        modifier.fillMaxWidth().height(18.dp).semantics { contentDescription = said }.drawWithCache {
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
            }
        },
    )
}
