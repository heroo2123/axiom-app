package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Answers
import axiom.lite.app.core.Bands
import axiom.lite.app.core.Bars
import axiom.lite.app.core.Block
import axiom.lite.app.core.Course
import axiom.lite.app.core.Facts
import axiom.lite.app.core.Ladder
import axiom.lite.app.core.Line
import axiom.lite.app.core.Lines
import axiom.lite.app.core.Months
import axiom.lite.app.core.Stand
import axiom.lite.app.core.Steps
import axiom.lite.app.core.Talk
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One block of a page: a title, one line, the picture, one plain sentence, and behind the small i what the picture means. */
@Composable
fun BlockCard(p: Palette, b: Block, whole: Boolean = false, go: (String) -> Unit) {
    val d = b.drawing
    if (d is Talk) return TalkView(p, d)
    val list = d is Lines || d is Facts || d is Answers
    val grow = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, Springs.soft()) }
    var about by rememberSaveable(b.title) { mutableStateOf(false) }
    val view = LocalView.current
    Card(p, Modifier.fillMaxWidth(), if (list && d !is Answers && b.title.isEmpty() && b.say.isEmpty()) PaddingValues(horizontal = 16.dp, vertical = 4.dp) else PaddingValues(16.dp)) {
        if (b.title.isNotEmpty() || b.about.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                T(b.title, p.ink, Modifier.weight(1f), 15f, FontWeight.SemiBold)
                if (b.about.isNotEmpty()) {
                    Box(
                        Modifier.size(48.dp, 44.dp).clickable(interactionSource = null, indication = null) {
                            Knock.tap(view)
                            about = !about
                        }.semantics { contentDescription = "What this shows" },
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(if (about) p.acc else p.soft), contentAlignment = Alignment.Center) { T("i", if (about) p.accInk else p.mut, size = 13f, weight = FontWeight.SemiBold) }
                    }
                }
            }
        }
        if (about) T(b.about, p.ink, Modifier.padding(top = 2.dp, bottom = 10.dp).fillMaxWidth().pill(p.soft, 12.dp).padding(horizontal = 12.dp, vertical = 10.dp), 14f)
        if (b.lead.isNotEmpty()) T(b.lead, p.ink, Modifier.padding(top = 2.dp, bottom = 10.dp), 14f)
        if (d != null) {
            val spoken = if (list || d is Bars) Modifier else Modifier.semantics { contentDescription = "Picture. ${b.lead}. ${b.say}" }
            val near = b.title.isNotEmpty() && b.lead.isEmpty() && b.about.isEmpty() && d !is Lines && d !is Facts      // (the title would stand on the first line)
            Box(Modifier.fillMaxWidth().padding(top = if (near) 8.dp else 0.dp).then(spoken)) {
                when (d) {
                    is Bars -> BarsView(p, d, grow)
                    is Ladder -> LadderView(p, d, grow)
                    is Steps -> StepsView(p, d, grow)
                    is Stand -> StandView(p, d, grow)
                    is Bands -> BandsView(p, d, grow)
                    is Course -> CourseView(p, d, grow)
                    is Months -> MonthsView(p, d, grow)
                    is Lines -> Column { d.rows.forEachIndexed { i, r -> LineRow(p, r, i > 0, go) } }
                    is Facts -> Column {
                        d.rows.forEachIndexed { i, f ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                            Column(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
                                Named(p, f.name, f.words, hue(p, f.tone, p.ink))
                                if (f.under.isNotEmpty()) T(f.under, p.mut, Modifier.padding(top = 2.dp), 13f)
                            }
                        }
                    }
                    is Talk -> Unit      // (it has no card around it)
                    is Answers -> Column {
                        d.rows.forEachIndexed { i, (q, a) ->
                            Column(Modifier.padding(top = if (i > 0) 14.dp else 0.dp)) {
                                if (q.isNotEmpty()) T(q, p.ink, size = 15f, weight = FontWeight.SemiBold)
                                T(a, p.mut, Modifier.padding(top = 2.dp), 15f)
                            }
                        }
                    }
                }
            }
        }
        if (b.say.isNotEmpty()) {
            if (d == null && !whole) LongText(p, b.say, p.ink, Modifier.padding(top = if (b.title.isEmpty()) 0.dp else 4.dp))
            else T(b.say, if (d == null) p.ink else p.mut, Modifier.padding(top = if (d == null) 0.dp else 10.dp), if (d == null) 15f else 14f)
        }
    }
}

private fun hue(p: Palette, tone: String, other: Color) = if (tone == "up") p.up else if (tone == "down") p.down else other

/** What was said, as in every chat: his words on the right, the agent's on the left. */
@Composable
private fun TalkView(p: Palette, d: Talk) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        d.rows.forEach { r ->
            Column(Modifier.fillMaxWidth(), horizontalAlignment = if (r.mine) Alignment.End else Alignment.Start) {
                T(r.who, p.mut, Modifier.padding(start = 6.dp, end = 6.dp, bottom = 3.dp), 12f)
                Box(
                    Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp, 18.dp, if (r.mine) 5.dp else 18.dp, if (r.mine) 18.dp else 5.dp)).background(if (r.mine) p.accSoft else p.card)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) { T(r.words, p.ink, size = 15f) }
            }
        }
    }
}

/** Words of the server that ask for him. */
internal val ASKS = setOf("asks you", "look", "needs you")

@Composable
internal fun LineRow(p: Palette, r: Line, above: Boolean, go: (String) -> Unit) {
    val view = LocalView.current
    if (above) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
    val tap = if (r.go.isEmpty()) Modifier else Modifier.clickable(interactionSource = null, indication = null) {
        Knock.tap(view)
        go(r.go)
    }
    Column(Modifier.fillMaxWidth().then(tap).heightIn(min = 52.dp).padding(vertical = 10.dp), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (r.value in ASKS) {      // something waits for him: over the title, and not in the red of a loss
                    T(r.value.replaceFirstChar { it.uppercase() }, p.acc, size = 13f, weight = FontWeight.SemiBold)
                    T(r.title, p.ink, size = 15f, weight = FontWeight.Medium)
                } else if (r.value.isEmpty()) {
                    T(r.title, p.ink, size = 15f, weight = FontWeight.Medium)
                } else {
                    Named(p, r.title, r.value, hue(p, r.tone, p.ink), 15f, room = 32)
                }
                if (r.under.isNotEmpty()) T(r.under, p.mut, Modifier.padding(top = 1.dp), 13f)      // the whole width under the name
            }
            if (r.go.isNotEmpty()) T("\u203a", p.mut, Modifier.padding(start = 10.dp), 20f)
        }
        r.bar?.let { b ->
            Canvas(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp)) {
                val round = CornerRadius(4.dp.toPx())
                drawRoundRect(p.accSoft, size = size, cornerRadius = round)
                val part = if (b.of > 0) (b.done / b.of).coerceIn(0.0, 1.0).toFloat() else 0f
                if (part > 0f) drawRoundRect(p.acc, size = Size(max(size.height, size.width * part), size.height), cornerRadius = round)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                T(b.left, p.mut, size = 13f)
                T(b.right, p.mut, size = 13f)
            }
        }
    }
}

// ================================================================================================ bars
@Composable
private fun BarsView(p: Palette, d: Bars, grow: Animatable<Float, *>) {
    val lo = if (d.zero) min(0.0, d.rows.minOfOrNull { it.value } ?: 0.0) else 0.0
    val hi = if (d.zero) max(0.0, d.rows.maxOfOrNull { it.value } ?: 0.0) else d.rows.maxOfOrNull { it.value } ?: 0.0
    val whole = (hi - lo).takeIf { it > 0 } ?: 1.0
    Column {
        d.rows.forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth().padding(top = if (i > 0) 8.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                T(r.name, p.ink, Modifier.weight(1f), 14f, lines = 1)
                T(r.words, hue(p, r.tone, p.ink), size = 14f, weight = FontWeight.Medium)
            }
            Canvas(Modifier.padding(top = 3.dp).fillMaxWidth().height(14.dp)) {
                val zero = (-lo / whole).toFloat() * size.width
                val long = max(2.dp.toPx(), (abs(r.value) / whole).toFloat() * size.width * grow.value.coerceIn(0f, 1f))
                val c = if (d.zero) (if (r.value < 0) p.down else p.up) else p.acc
                drawRoundRect(c, Offset(if (r.value < 0) zero - long else zero, 1.dp.toPx()), Size(long, 11.dp.toPx()), CornerRadius(4.dp.toPx()), alpha = if (d.zero) 1f else (1f - i * 0.17f).coerceAtLeast(0.35f))
                if (d.zero) drawLine(p.mut, Offset(zero, 0f), Offset(zero, size.height), 1.5.dp.toPx())
            }
        }
    }
}

// ================================================================================================ words in a picture
private const val LABEL = 12f

private fun DrawScope.word(m: TextMeasurer, t: String, x: Float, y: Float, c: Color, right: Boolean = false, middle: Boolean = false, strong: Boolean = false): Float {
    val l = m.measure(t, style(c, LABEL, if (strong) FontWeight.SemiBold else FontWeight.Normal, height = 1.2f), softWrap = false, maxLines = 1)
    val left = if (right) x - l.size.width else if (middle) (x - l.size.width / 2f).coerceIn(0f, max(0f, size.width - l.size.width)) else x
    drawText(l, topLeft = Offset(left, y - l.size.height / 2f))
    return l.size.width.toFloat()
}

/** A label on a filled plate: where the price is now. */
private fun DrawScope.plate(p: Palette, m: TextMeasurer, t: String, right: Float, y: Float) {
    val l = m.measure(t, style(p.bg, LABEL, FontWeight.SemiBold, height = 1.2f), softWrap = false, maxLines = 1)
    val w = l.size.width + 14.dp.toPx()
    val h = 20.dp.toPx()
    val x = (right - w).coerceAtLeast(0f)
    drawRoundRect(p.ink, Offset(x, y - h / 2), Size(w, h), CornerRadius(6.dp.toPx()))
    drawText(l, topLeft = Offset(x + 7.dp.toPx(), y - l.size.height / 2f))
}

/** Places for labels so that none lies on another: each as near to where it belongs as possible. */
internal fun apart(at: List<Float>, room: Float, low: Float, high: Float): List<Float> {
    if (at.isEmpty()) return at
    val order = at.indices.sortedBy { at[it] }
    val out = FloatArray(at.size)
    var last = low - room
    for (i in order) {
        out[i] = max(at[i], last + room)
        last = out[i]
    }
    var next = high + room
    for (i in order.reversed()) {
        out[i] = min(out[i], next - room)
        next = out[i]
    }
    return out.toList()
}

// ================================================================================================ a grid's orders
@Composable
private fun LadderView(p: Palette, d: Ladder, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(32)
    val n = d.levels.size
    if (n < 2) return
    val each = if (n <= 14) 22f else max(5f, 300f / n)
    Canvas(Modifier.fillMaxWidth().height((each * n).dp)) {
        val h = each.dp.toPx()
        val left = 64.dp.toPx()
        val skip = ceil(17f / each).toInt().coerceAtLeast(1)
        val tall = (h * 0.62f).coerceAtMost(13.dp.toPx())
        val wide = (size.width - left) * grow.value.coerceIn(0f, 1f)
        d.levels.forEachIndexed { i, (at, kind) ->
            val y = h * (i + 0.5f)
            if (i % skip == 0) word(m, price(at), 0f, y, p.mut)
            when (kind) {
                "sell" -> drawRoundRect(p.acc, Offset(left, y - tall / 2), Size(wide, tall), CornerRadius(min(4.dp.toPx(), tall / 2)))
                "buy" -> {
                    val s = 1.4.dp.toPx()
                    drawRoundRect(p.acc, Offset(left + s / 2, y - tall / 2 + s / 2), Size((wide - s).coerceAtLeast(0f), (tall - s).coerceAtLeast(0.5f)), CornerRadius(min(4.dp.toPx(), tall / 2)), style = Stroke(s))
                }
                else -> drawLine(p.line, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
            }
        }
        d.now?.let { now ->
            // the levels stand at even distances, whatever their prices: so the place of now is worked out between its two neighbours
            val k = d.levels.indexOfFirst { it.first <= now }
            val at = when {
                k < 0 -> n - 0.5f + 0.35f
                k == 0 -> 0.5f - 0.35f
                else -> {
                    val a = d.levels[k - 1].first
                    val b = d.levels[k].first
                    k - 0.5f + ((a - now) / (a - b).coerceAtLeast(1e-12)).toFloat()
                }
            }
            val y = (h * at).coerceIn(10.dp.toPx(), size.height - 10.dp.toPx())
            drawLine(p.ink, Offset(left, y), Offset(size.width, y), 1.5.dp.toPx())
            plate(p, m, "now ${price(now)}", size.width, y)
        }
    }
}

// ================================================================================================ a DCA bot's buys
@Composable
private fun StepsView(p: Palette, d: Steps, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(24)
    if (d.steps.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(224.dp)) {
        val right = 74.dp.toPx()
        val w = size.width - right
        val bottom = size.height - 20.dp.toPx()
        val all = d.steps.map { it.price } + d.marks.map { it.price }
        val lo = all.min()
        val hi = all.max()
        val top = 16.dp.toPx()
        val low = bottom - 18.dp.toPx()
        fun y(v: Double) = if (hi > lo) low - ((v - lo) / (hi - lo)).toFloat() * (low - top) else (top + low) / 2
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val lines = d.marks.map { y(it.price) }
        val places = apart(lines, 29.dp.toPx(), top, bottom - 8.dp.toPx())
        d.marks.forEachIndexed { i, k ->
            val now = k.name == "Now"
            val c = if (now) p.ink else if (k.name == "Stop") p.down else p.mut
            drawLine(c, Offset(0f, lines[i]), Offset(w, lines[i]), (if (now) 1.5f else 1.2f).dp.toPx(), pathEffect = if (now) null else dash)
            word(m, k.name, size.width, places[i] - 7.dp.toPx(), if (k.name == "Stop") p.down else p.mut, right = true)
            word(m, price(k.price), size.width, places[i] + 7.dp.toPx(), p.ink, right = true, strong = true)
        }
        val n = d.steps.size
        val cell = w / n
        val most = d.steps.maxOf { it.amount }.coerceAtLeast(1e-9)
        val big = min(cell * 0.8f, 34.dp.toPx())
        d.steps.forEachIndexed { i, s ->
            val x = cell * (i + 0.5f)
            val a = (big * sqrt((s.amount / most).toFloat().coerceIn(0.08f, 1f))).coerceAtLeast(6.dp.toPx()) * grow.value.coerceIn(0.2f, 1f)
            if (i > 0) {
                val from = Offset(cell * (i - 0.5f), y(d.steps[i - 1].price))
                val path = Path().apply {
                    moveTo(from.x, from.y)
                    lineTo((from.x + x) / 2, from.y)
                    lineTo((from.x + x) / 2, y(s.price))
                    lineTo(x, y(s.price))
                }
                drawPath(path, p.line, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
            }
            val at = Offset(x - a / 2, y(s.price) - a / 2)
            val round = CornerRadius(4.dp.toPx())
            if (s.done) {
                drawRoundRect(p.acc, at, Size(a, a), round)
            } else {
                drawRoundRect(p.card, at, Size(a, a), round)
                drawRoundRect(p.acc, at, Size(a, a), round, style = Stroke(1.6.dp.toPx()))
            }
            if (n <= 6 || i % ceil(n / 6f).toInt() == 0) word(m, if (n <= 4) "step ${i + 1}" else "${i + 1}", x, size.height - 8.dp.toPx(), p.mut, middle = true)
        }
    }
}

// ================================================================================================ one trade between its stop and its targets
@Composable
private fun StandView(p: Palette, d: Stand, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(24)
    Canvas(Modifier.fillMaxWidth().height((92 + 32 * d.marks.size).coerceAtMost(260).dp)) {
        val top = 12.dp.toPx()
        val low = size.height - 12.dp.toPx()
        val span = (d.to - d.from).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = low - ((v - d.from) / span).toFloat().coerceIn(0f, 1f) * (low - top)
        val a = 86.dp.toPx()
        val b = size.width - 78.dp.toPx()
        val entry = d.marks.firstOrNull { it.kind == "entry" }
        val now = d.now
        if (entry != null && now != null) {
            val stop = d.marks.firstOrNull { it.kind == "stop" }
            val target = d.marks.firstOrNull { it.kind == "target" || it.kind == "done" }
            val long = if (target != null) target.price > entry.price else if (stop != null) stop.price < entry.price else true
            val good = if (long) now >= entry.price else now <= entry.price
            val y0 = y(entry.price)
            val y1 = y0 + (y(now) - y0) * grow.value.coerceIn(0f, 1f)
            drawRoundRect(if (good) p.up else p.down, Offset(a, min(y0, y1)), Size(b - a, max(abs(y1 - y0), 2.dp.toPx())), CornerRadius(3.dp.toPx()), alpha = 0.3f)
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()))
        val names = d.marks.map { Triple(if (it.kind == "done") "\u2713 ${it.name}" else it.name, it.price, it.kind) } + (now?.let { listOf(Triple("Now", it, "now")) } ?: emptyList())
        val lines = names.map { y(it.second) }
        val places = apart(lines, 17.dp.toPx(), 8.dp.toPx(), size.height - 8.dp.toPx())
        names.forEachIndexed { i, (name, cost, kind) ->
            val c = when (kind) {
                "stop" -> p.down
                "target", "done" -> p.up
                "now" -> p.ink
                else -> p.mut
            }
            drawLine(c, Offset(a, lines[i]), Offset(b, lines[i]), (if (kind == "now") 2f else 1.3f).dp.toPx(), pathEffect = if (kind == "now" || kind == "entry") null else dash)
            if (abs(places[i] - lines[i]) > 1f) {
                drawLine(c, Offset(a, lines[i]), Offset(a - 6.dp.toPx(), places[i]), 1.dp.toPx(), alpha = 0.6f)
                drawLine(c, Offset(b, lines[i]), Offset(b + 6.dp.toPx(), places[i]), 1.dp.toPx(), alpha = 0.6f)
            }
            word(m, name, a - 9.dp.toPx(), places[i], if (kind == "now") p.ink else p.mut, right = true, strong = kind == "now")
            word(m, price(cost), size.width, places[i], if (kind == "entry") p.mut else c, right = true, strong = kind == "now")
        }
    }
}

// ================================================================================================ what a pot does at which risk
@Composable
private fun BandsView(p: Palette, d: Bands, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(24)
    if (d.rows.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(186.dp)) {
        val from = d.rows.minOf { it.from }
        val to = d.rows.maxOf { it.to }
        fun x(v: Double) = ((v - from) / (to - from).coerceAtLeast(1)).toFloat() * size.width
        val top = 30.dp.toPx()
        val low = size.height - 22.dp.toPx()
        val buys = d.rows.filter { it.kind == "buy" }.maxOfOrNull { it.amount } ?: 0.0
        val sells = d.rows.filter { it.kind == "sell" }.maxOfOrNull { it.amount } ?: 0.0
        val zero = if (sells <= 0) low else if (buys <= 0) top else top + (low - top) * 0.56f
        val gap = 3.dp.toPx()
        val g = grow.value.coerceIn(0f, 1f)
        for (r in d.rows) {
            val a = x(r.from.toDouble()) + gap
            val w = x(r.to.toDouble()) - x(r.from.toDouble()) - 2 * gap
            val round = CornerRadius(4.dp.toPx())
            if (r.kind == "buy" && buys > 0) {
                val h = max(3.dp.toPx(), (r.amount / buys).toFloat() * (zero - top) * g)
                drawRoundRect(p.acc, Offset(a, zero - h), Size(w, h), round)
            } else if (r.kind == "sell" && sells > 0) {
                val h = max(4.dp.toPx(), (r.amount / sells).toFloat() * (low - zero - 4.dp.toPx()) * g)
                drawRoundRect(p.ink, Offset(a, zero), Size(w, h), round, style = Stroke(1.6.dp.toPx()))
            }
        }
        drawLine(p.mut, Offset(0f, zero), Offset(size.width, zero), 1.2.dp.toPx())
        for (v in listOf(0, 20, 40, 60, 80, 100)) if (v in from..to) word(m, "$v", x(v.toDouble()), size.height - 7.dp.toPx(), p.mut, middle = true)
        if (buys > 0) word(m, "buys", 0f, 10.dp.toPx(), p.mut)
        if (sells > 0) word(m, "sells", size.width, 10.dp.toPx(), p.mut, right = true)
        d.now?.let { now ->
            val at = x(now)
            drawLine(p.ink, Offset(at, 20.dp.toPx()), Offset(at, low), 2.dp.toPx())
            val t = "now ${num(now, 0)}"
            val wide = m.measure(t, style(p.bg, LABEL, FontWeight.SemiBold, height = 1.2f)).size.width + 14.dp.toPx()
            plate(p, m, t, (at + wide / 2).coerceIn(wide, size.width), 10.dp.toPx())
        }
    }
}

// ================================================================================================ a price with what was bought under it
@Composable
private fun CourseView(p: Palette, d: Course, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(32)
    val zone = axiom.lite.app.core.Live.home?.zone ?: java.time.ZoneId.systemDefault()
    fun day(t: Double) = java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.US).withZone(zone).format(java.time.Instant.ofEpochSecond(t.toLong()))
    val drawn = d.points.size > 1
    val times = d.points.map { it.first } + d.columns.map { it.first } + (d.columns.lastOrNull()?.let { listOf(it.first + 7 * 86400.0) } ?: emptyList())
    if (times.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(if (!drawn) 110.dp else if (d.columns.isEmpty()) 176.dp else 250.dp)) {
        val right = 58.dp.toPx()
        val w = size.width - right
        val t0 = times.min()
        val t1 = times.max()
        fun x(t: Double) = if (t1 > t0) ((t - t0) / (t1 - t0)).toFloat() * w else 0f
        val g = grow.value.coerceIn(0f, 1f)
        if (drawn) {
            val top = 10.dp.toPx()
            val low = 142.dp.toPx()
            val all = d.points.map { it.second } + listOfNotNull(d.level?.price)
            val lo = all.min()
            val hi = all.max()
            fun y(v: Double) = if (hi > lo) low - ((v - lo) / (hi - lo)).toFloat() * (low - top) else (top + low) / 2
            for (v in listOf(hi, (hi + lo) / 2, lo)) {
                drawLine(p.line, Offset(0f, y(v)), Offset(w, y(v)), 1.dp.toPx())
                word(m, axis(v, hi - lo), size.width, y(v), p.mut, right = true)
            }
            val path = Path()
            d.points.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
            drawPath(path, p.ink, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            d.level?.let {
                val at = y(it.price)
                drawLine(p.acc, Offset(0f, at), Offset(w, at), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                // its words lie where the line is furthest away
                val under = d.points.filter { q -> x(q.first) < w * 0.6f }.count { q -> q.second > it.price } * 2 > d.points.count { q -> x(q.first) < w * 0.6f }
                val t = "${it.name} ${axis(it.price, hi - lo)}"
                val mid = at + (if (under) 11 else -11).dp.toPx()
                val wide = m.measure(t, style(p.acc, LABEL, FontWeight.SemiBold, height = 1.2f)).size.width.toFloat()
                drawRoundRect(p.card, Offset(0f, mid - 8.dp.toPx()), Size(wide + 6.dp.toPx(), 16.dp.toPx()), CornerRadius(4.dp.toPx()), alpha = 0.88f)      // the price may run behind it
                word(m, t, 0f, mid, p.acc, strong = true)
            }
        }
        if (d.columns.isNotEmpty()) {
            val base = size.height - 20.dp.toPx()
            val top = (if (drawn) 180 else 22).dp.toPx()
            val most = d.columns.maxOf { it.second }.coerceAtLeast(1e-9)
            word(m, d.column, 0f, top - 14.dp.toPx(), p.mut)
            word(m, num(most, if (most < 10) 2 else 0), size.width, top, p.mut, right = true)
            val wide = (x(t0 + 7 * 86400.0) - 2.dp.toPx()).coerceIn(2.dp.toPx(), 22.dp.toPx())
            for ((t, v) in d.columns) {
                val h = max(2.dp.toPx(), (v / most).toFloat() * (base - top) * g)
                drawRoundRect(p.acc, Offset(x(t), base - h), Size(wide, h), CornerRadius(2.dp.toPx()))
            }
            drawLine(p.mut, Offset(0f, base), Offset(w, base), 1.dp.toPx())
        }
        word(m, day(t0), 0f, size.height - 7.dp.toPx(), p.mut)
        if (t1 - t0 > 20 * 86400.0) word(m, day((t0 + t1) / 2), w / 2, size.height - 7.dp.toPx(), p.mut, middle = true)
        word(m, day(min(t1, System.currentTimeMillis() / 1000.0)), w, size.height - 7.dp.toPx(), p.mut, right = true)
    }
}

// ================================================================================================ money in and out, month by month
@Composable
private fun MonthsView(p: Palette, d: Months, grow: Animatable<Float, *>) {
    val m = rememberTextMeasurer(24)
    if (d.rows.isEmpty()) return
    Canvas(Modifier.fillMaxWidth().height(170.dp)) {
        val put = d.rows.maxOf { it.put }
        val took = d.rows.maxOf { it.took }
        val whole = (put + took).takeIf { it > 0 } ?: 1.0
        val top = 18.dp.toPx()
        val low = size.height - 24.dp.toPx()
        val zero = top + (put / whole).toFloat() * (low - top)
        val k = (low - top) / whole.toFloat() * grow.value.coerceIn(0f, 1f)
        val cell = size.width / d.rows.size
        val wide = min(cell * 0.62f, 22.dp.toPx())
        val round = CornerRadius(3.dp.toPx())
        drawLine(p.mut, Offset(0f, zero), Offset(size.width, zero), 1.2.dp.toPx())
        val skip = if (cell < 26.dp.toPx()) 2 else 1
        d.rows.forEachIndexed { i, r ->
            val x = cell * (i + 0.5f)
            if (r.put > 0) {
                val h = max(2.dp.toPx(), r.put.toFloat() * k)
                drawRoundRect(p.acc, Offset(x - wide / 2, zero - h), Size(wide, h), round)
                if (r.put >= put * 0.999) word(m, num(r.put, if (r.put < 10) 1 else 0), x, zero - h - 9.dp.toPx(), p.ink, middle = true, strong = true)
            }
            if (r.took > 0) {
                val h = max(3.dp.toPx(), r.took.toFloat() * k)
                drawRoundRect(p.ink, Offset(x - wide / 2, zero), Size(wide, h), round, style = Stroke(1.6.dp.toPx()))
            }
            if (i % skip == 0) word(m, r.name, x, size.height - 7.dp.toPx(), p.mut, middle = true)
        }
    }
}
