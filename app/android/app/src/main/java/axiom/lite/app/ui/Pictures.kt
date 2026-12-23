package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Figures that roll digit by digit. Only a translation moves. */
@Composable
fun Rolling(text: String, p: Palette, size: Float, modifier: Modifier = Modifier, still: Boolean = false) {
    val line = (size * 1.12f * LocalDensity.current.fontScale).dp
    Row(modifier.semantics { contentDescription = text }) {
        text.forEachIndexed { i, ch ->
            if (ch in '0'..'9' && !still) {
                val at = remember { Animatable(0f) }
                LaunchedEffect(ch) {
                    delay(i * 24L)
                    at.animateTo((ch - '0').toFloat(), Springs.soft())
                }
                Box(Modifier.height(line).clipToBounds()) {
                    Column(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).graphicsLayer { translationY = -at.value * line.toPx() }) {
                        for (d in 0..9) T(d.toString(), p.ink, Modifier.height(line), size, FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
                    }
                }
            } else {
                T(ch.toString(), p.ink, Modifier.height(line), size, FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
            }
        }
    }
}

fun DrawScope.words(m: TextMeasurer, t: String, x: Float, y: Float, c: Color, right: Boolean = false, strong: Boolean = false) {
    val l = m.measure(t, style(c, 12f, if (strong) FontWeight.SemiBold else FontWeight.Normal, height = 1.2f), softWrap = false, maxLines = 1)
    drawText(l, topLeft = Offset(if (right) x - l.size.width else x, y - l.size.height / 2f))
}

private fun DrawScope.dash(on: Float, off: Float): PathEffect = PathEffect.dashPathEffect(floatArrayOf(on.dp.toPx(), off.dp.toPx()))

/** The balance line. A new period does not replace it, the same line becomes the new one. Slide a finger along it. */
@Composable
fun BalanceCard(p: Palette, period: Int, onPeriod: (Int) -> Unit, onTouch: (Int?) -> Unit) {
    val view = LocalView.current
    val cur = Sample.curves[period]
    val t = remember { Animatable(1f) }
    var from by remember { mutableStateOf(cur.values) }
    var to by remember { mutableStateOf(cur.values) }
    var touch by remember { mutableIntStateOf(-1) }
    LaunchedEffect(period) {
        val next = Sample.curves[period].values
        if (next !== to) {
            val k = t.value
            val a = from
            val b = to
            t.snapTo(0f)
            from = FloatArray(next.size) { a[it] + (b[it] - a[it]) * k }
            to = next
            t.animateTo(1f, Springs.line())
        }
    }
    val m = rememberTextMeasurer()
    Card(p) {
        Choice(p, Sample.curves.map { it.name }, period, onPeriod)
        Canvas(
            Modifier
                .padding(top = 12.dp)
                .fillMaxWidth()
                .height(176.dp)
                .semantics { contentDescription = "Balance ${cur.words}, now ${num(Sample.TOTAL)} USDT" }
                .pointerInput(period) {
                    val right = 46.dp.toPx()
                    fun set(x: Float) {
                        val i = (x / (size.width - right) * (Sample.POINTS - 1)).roundToInt().coerceIn(0, Sample.POINTS - 1)
                        if (i != touch) {
                            if (touch >= 0 && i % 3 == 0) Knock.tick(view)
                            touch = i
                            onTouch(i)
                        }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { set(it.x) },
                        onDragEnd = {
                            touch = -1
                            onTouch(null)
                        },
                        onDragCancel = {
                            touch = -1
                            onTouch(null)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            set(change.position.x)
                        },
                    )
                },
        ) {
            val w = size.width - 46.dp.toPx()
            val h = size.height - 28.dp.toPx()
            val top = 6.dp.toPx()
            val q = t.value
            val v = FloatArray(from.size) { from[it] + (to[it] - from[it]) * q }
            var lo = v.min()
            var hi = v.max()
            val pad = (hi - lo) * 0.08f
            lo -= pad
            hi += pad
            fun y(a: Float): Float = top + (hi - a) / (hi - lo) * (h - top)
            fun x(i: Int): Float = i / (v.size - 1f) * (w - 4.dp.toPx())
            val step = if (hi - lo < 100f) 25f else if (hi - lo < 200f) 50f else 100f
            var g = ceil(lo / step) * step
            while (g < hi) {
                drawLine(p.line, Offset(0f, y(g)), Offset(w, y(g)), 1.dp.toPx())
                words(m, num(g.toDouble(), 0), size.width, y(g), p.mut, right = true)
                g += step
            }
            drawLine(p.mut, Offset(0f, y(v[0])), Offset(w, y(v[0])), 1.5.dp.toPx(), pathEffect = dash(6f, 4f))
            val path = Path()
            for (i in v.indices) if (i == 0) path.moveTo(x(0), y(v[0])) else path.lineTo(x(i), y(v[i]))
            drawPath(path, p.acc, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            words(m, cur.labels(0), 0f, size.height - 8.dp.toPx(), p.mut)
            words(m, cur.labels(v.size - 1), w, size.height - 8.dp.toPx(), p.mut, right = true)
            val e = if (touch >= 0) touch else v.size - 1
            val o = Offset(x(e), y(v[e]))
            if (touch >= 0) drawLine(p.ink, Offset(o.x, 0f), Offset(o.x, h), 1.dp.toPx())
            drawCircle(p.card, 7.dp.toPx(), o)
            drawCircle(p.acc, 5.dp.toPx(), o)
        }
    }
}

/** A row of choices with one moving light under the chosen one. */
@Composable
fun Choice(p: Palette, names: List<String>, at: Int, onPick: (Int) -> Unit) {
    val view = LocalView.current
    val x = remember { Animatable(at.toFloat()) }
    LaunchedEffect(at) { x.animateTo(at.toFloat(), Springs.snap()) }
    Box(Modifier.fillMaxWidth().height(44.dp).pill(p.soft, 12.dp).padding(3.dp)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width / names.size
            drawRoundRect(p.card, Offset(x.value * w, 0f), Size(w, size.height), CornerRadius(9.dp.toPx()))
        }
        Row(Modifier.matchParentSize()) {
            names.forEachIndexed { i, n ->
                Box(
                    Modifier.weight(1f).height(38.dp).clickable(interactionSource = null, indication = null) {
                        Knock.tap(view)
                        onPick(i)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    T(n, if (i == at) p.ink else p.mut, size = 14f, weight = if (i == at) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
    }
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

/** Candles with the orders that rest at the exchange. */
@Composable
fun Candles(p: Palette, o: Position, modifier: Modifier = Modifier) {
    val m = rememberTextMeasurer()
    val show = remember(o.id) { Animatable(0f) }
    LaunchedEffect(o.id) {
        delay(160)
        show.animateTo(1f, Springs.soft())
    }
    Canvas(modifier.fillMaxWidth().height(268.dp).semantics { contentDescription = "${o.name}, 4-hour candles with entry, stop and target" }) {
        val w = size.width - 66.dp.toPx()
        val all = o.candles.map { it.high } + o.candles.map { it.low } + listOfNotNull(o.stop, o.target)
        val pad = (all.max() - all.min()) * 0.06
        val lo = all.min() - pad
        val hi = all.max() + pad
        val h = size.height - 12.dp.toPx()
        fun y(v: Double): Float = ((hi - v) / (hi - lo)).toFloat() * h
        val st = w / o.candles.size
        val seen = (o.candles.size * show.value).roundToInt().coerceIn(0, o.candles.size)
        for (i in 0 until seen) {
            val c = o.candles[i]
            val up = c.close >= c.open
            val col = if (up) p.up else p.down
            val x = i * st + st / 2
            drawLine(col, Offset(x, y(c.high)), Offset(x, y(c.low)), 1.2.dp.toPx())
            val top = y(maxOf(c.open, c.close))
            val s = Size(st * 0.64f, (y(minOf(c.open, c.close)) - top).coerceAtLeast(1.5.dp.toPx()))
            val at = Offset(x - s.width / 2, top)
            drawRect(if (up) p.card else col, at, s)
            if (up) drawRect(col, at, s, style = Stroke(1.2.dp.toPx()))
        }
        val marks = buildList {
            add(Mark("Target", o.target, false))
            add(Mark(if (o.short) "Sold at" else "Entry", o.entry, false))
            add(Mark("Now", o.now, true))
            if (o.stop != null) add(Mark("Stop", o.stop, false))
        }.sortedByDescending { it.at }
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
        marks.forEachIndexed { i, k ->
            val yy = y(k.at)
            val c = if (k.now) p.acc else p.ink
            val e = if (k.now) null else if (k.name == "Entry" || k.name == "Sold at") dash(1.5f, 4f) else dash(6f, 4f)
            drawLine(c, Offset(0f, yy), Offset(w * show.value, yy), 1.5.dp.toPx(), pathEffect = e)
            val ly = ys[i].coerceIn(14.dp.toPx(), size.height - 14.dp.toPx())
            words(m, k.name, size.width, ly - 7.dp.toPx(), p.mut, right = true)
            words(m, price(k.at), size.width, ly + 7.dp.toPx(), c, right = true, strong = true)
        }
    }
}

/** Where a trade stands: stop on the left, target on the right, whatever its direction. */
@Composable
fun Rail(p: Palette, o: Position, modifier: Modifier = Modifier) {
    val m = rememberTextMeasurer()
    Canvas(modifier.fillMaxWidth().height(38.dp)) {
        val far = o.stop ?: (o.entry - (o.target - o.entry) * 2.2)
        val a = 4.dp.toPx()
        val b = size.width - a
        fun x(v: Double): Float = (a + ((v - far) / (o.target - far)).toFloat() * (b - a)).coerceIn(a, b)
        val y = 9.dp.toPx()
        val six = 6.dp.toPx()
        val c = if (o.result >= 0) p.up else p.down
        val e = x(o.entry)
        val n = x(o.now)
        if (o.stop != null) {
            drawLine(p.soft, Offset(a, y), Offset(b, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(p.ink, Offset(a, y - six), Offset(a, y + six), 2.dp.toPx())
        } else {
            drawLine(p.mut, Offset(a, y), Offset(e, y), 2.dp.toPx(), pathEffect = dash(2f, 5f))
            drawLine(p.soft, Offset(e, y), Offset(b, y), 4.dp.toPx())
        }
        drawLine(c, Offset(e, y), Offset(n, y), 4.dp.toPx())
        drawLine(p.ink, Offset(b, y - six), Offset(b, y + six), 2.dp.toPx())
        drawLine(p.mut, Offset(e, y - 5.dp.toPx()), Offset(e, y + 5.dp.toPx()), 2.dp.toPx())
        drawCircle(p.card, 8.dp.toPx(), Offset(n, y))
        drawCircle(c, six, Offset(n, y))
        words(m, if (o.stop != null) "stop ${price(o.stop)}" else "no stop", 0f, 28.dp.toPx(), p.mut)
        words(m, "target ${price(o.target)}", size.width, 28.dp.toPx(), p.mut, right = true)
    }
}
