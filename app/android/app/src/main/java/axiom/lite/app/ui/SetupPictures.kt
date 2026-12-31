package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Fact
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * The pictures of the first setup (the drawings are design/setup.html in Axiom's own repository). Every one is drawn from what the server said, and stands still when he has switched movement off.
 */

/** A drawing on a grid of [w] by [h] units, as wide as there is room, at most [w] dp. */
@Composable
private fun Pic(w: Int, h: Int, what: String, modifier: Modifier = Modifier, draw: DrawScope.() -> Unit) {
    Canvas(modifier.widthIn(max = w.dp).fillMaxWidth().aspectRatio(w.toFloat() / h).semantics { contentDescription = what }) {
        val k = size.width / w
        withTransform({ scale(k, k, Offset.Zero) }) { draw() }
    }
}

private fun line(d: String): Path = PathParser().parsePathString(d).toPath()
private fun pen(w: Float, dots: FloatArray? = null) = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dots?.let { PathEffect.dashPathEffect(it) })

/** From nothing to one, once, when a picture comes. */
@Composable
private fun come(): Animatable<Float, *> {
    val a = remember { Animatable(if (moves) 0f else 1f) }
    LaunchedEffect(Unit) { a.animateTo(1f, Springs.soft()) }
    return a
}

/** The sign, large, in a soft light; the weight swings in. [rings]: it is on. */
@Composable
internal fun SignArt(p: Palette, size: Int, rings: Boolean = false) {
    val a = come()
    Box(Modifier.size(268.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = this.size.minDimension / 2
            if (rings) {
                drawCircle(p.accSoft, r * 0.80f * a.value, style = Stroke(2.dp.toPx()))
                drawCircle(p.accSoft, r * 0.98f * a.value, style = Stroke(1.dp.toPx()))
            } else {
                drawCircle(Brush.radialGradient(0f to p.accSoft, 0.68f to p.accSoft.copy(alpha = 0f), radius = r), r, alpha = a.value.coerceIn(0f, 1f))
            }
        }
        Plumb(p, size, enter = true)
    }
}

/** Three quarters of a ring: how much of the money. */
@Composable
internal fun RingArt(p: Palette, part: Float, what: String, middle: @Composable () -> Unit) {
    val a by animateFloatAsState(part.coerceIn(0f, 1f), if (moves) Springs.snap() else androidx.compose.animation.core.snap(), label = "ring")
    val c = come()
    Box(Modifier.size(232.dp, 206.dp).semantics { contentDescription = what }, contentAlignment = Alignment.TopCenter) {
        Canvas(Modifier.size(232.dp)) {
            val w = 16.dp.toPx()
            val at = Offset(20.dp.toPx(), 20.dp.toPx())
            val s = Size(192.dp.toPx(), 192.dp.toPx())
            drawArc(p.line, 135f, 270f, false, at, s, style = Stroke(w, cap = StrokeCap.Round))
            if (a > 0.002f) drawArc(p.acc, 135f, 270f * a * c.value.coerceIn(0f, 1f), false, at, s, style = Stroke(w, cap = StrokeCap.Round))
        }
        Column(Modifier.height(232.dp).width(168.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) { middle() }
    }
}

/** A balance that falls, and the line where Axiom stops. [deep]: percent that may be lost in all; a bolder choice puts the line lower. */
@Composable
internal fun FallArt(p: Palette, deep: Float) {
    val b by animateFloatAsState(104f + deep.coerceIn(0f, 60f) * 1.5f, if (moves) Springs.snap() else androidx.compose.animation.core.snap(), label = "stop")
    val c = come()
    Box(Modifier.widthIn(max = 296.dp).fillMaxWidth()) {
        Pic(296, 212, "A falling balance, and the line at which Axiom stops") {
            val s = Path().apply {
                moveTo(0f, 40f)
                cubicTo(30f, 34f, 46f, 26f, 70f, 30f)
                cubicTo(94f, 34f, 108f, 58f, 128f, 52f)
                cubicTo(148f, 46f, 150f, 42f, 166f, 62f)
                cubicTo(182f, 82f, 190f, b - 26f, 212f, b - 7f)
                lineTo(222f, b)
            }
            val area = Path().apply {
                addPath(s)
                lineTo(222f, 212f)
                lineTo(0f, 212f)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(p.acc.copy(alpha = 0.3f), p.acc.copy(alpha = 0f)), 0f, 212f), alpha = c.value.coerceIn(0f, 1f))
            drawLine(p.down, Offset(0f, b), Offset(214f, b), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f)))
            drawPath(s, p.acc, style = pen(3f))
            drawLine(p.acc, Offset(236f, b), Offset(294f, b), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.1f, 9f)))
            drawCircle(p.bg, 7f, Offset(222f, b))
            drawCircle(p.acc, 7f, Offset(222f, b), style = Stroke(3f))
        }
        Tx(Ty.NOTE, "Here it stops", p.mut, Modifier.graphicsLayer { translationY = (b + 5f) * 1.dp.toPx() })
    }
}

/** The clock of the place he chose, and it goes. */
@Composable
internal fun ClockArt(p: Palette, zone: ZoneId?) {
    var t by remember(zone) { mutableStateOf(LocalTime.now(zone ?: ZoneId.systemDefault())) }
    LaunchedEffect(zone) {
        while (true) {
            t = LocalTime.now(zone ?: ZoneId.systemDefault())
            delay(1000L - System.currentTimeMillis() % 1000)
        }
    }
    val c = come()
    Pic(232, 232, "It is ${t.format(CLOCK)}") {
        val m = Offset(116f, 116f)
        fun at(turn: Double, r: Float) = Offset(116f + (sin(turn * 2 * PI) * r).toFloat(), 116f - (cos(turn * 2 * PI) * r).toFloat())
        for (i in 0 until 60) drawLine(if (i % 5 == 0) p.mut else p.line, at(i / 60.0, if (i % 5 == 0) 97f else 101f), at(i / 60.0, 106f), if (i % 5 == 0) 2.5f else 1.5f, StrokeCap.Round)
        val q = c.value.coerceIn(0f, 1f)      // the hands grow out of the middle
        drawLine(p.ink, m, at((t.hour % 12 + t.minute / 60.0) / 12, 54f * q), 7f, StrokeCap.Round)
        drawLine(p.ink, m, at((t.minute + t.second / 60.0) / 60, 80f * q), 5f, StrokeCap.Round)
        drawLine(p.acc, m, at(t.second / 60.0, 88f * q), 2f, StrokeCap.Round)
        drawCircle(p.acc, 6f, m)
    }
}

internal val CLOCK: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

private val BANK by lazy { line("M26 54h32M26 46h32M30 46V34M38 46V34M46 46V34M54 46V34M24 32l18-10 18 10z") }

/** Axiom and the exchange, and what goes between them. */
@Composable
internal fun LinkArt(p: Palette) {
    val c = come()
    Row(Modifier.widthIn(max = 290.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(74.dp).pill(p.card, 23.dp), contentAlignment = Alignment.Center) { Plumb(p, 42) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Tx(Ty.NOTE, "looks, trades", p.ink, align = TextAlign.Center, weight = FontWeight.Medium)
            Canvas(Modifier.fillMaxWidth().height(14.dp)) { drawLine(p.up, Offset(4f, center.y), Offset(4f + (size.width - 8f) * c.value.coerceIn(0f, 1f), center.y), 3.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(0.1f, 9.dp.toPx()))) }
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val d = 6.dp.toPx()
                val w = 3.dp.toPx()
                drawLine(p.line, Offset(4f, center.y), Offset(center.x - 2 * d, center.y), w, StrokeCap.Round)
                drawLine(p.line, Offset(center.x + 2 * d, center.y), Offset(size.width - 4f, center.y), w, StrokeCap.Round)
                drawLine(p.down, Offset(center.x - d, center.y - d), Offset(center.x + d, center.y + d), w, StrokeCap.Round)
                drawLine(p.down, Offset(center.x + d, center.y - d), Offset(center.x - d, center.y + d), w, StrokeCap.Round)
            }
            Tx(Ty.NOTE, "never takes out", p.mut, align = TextAlign.Center)
        }
        Canvas(Modifier.size(74.dp).pill(p.card, 23.dp)) { withTransform({ scale(size.width / 84f, size.width / 84f, Offset.Zero) }) { drawPath(BANK, p.ink, style = pen(3f)) } }
    }
}

/** What is there, in one bar that adds up to [total]. [lines]: what is no piece of it, as rows under it (what he owes, and what is left after that). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StackArt(p: Palette, caption: String, total: String, unit: String, parts: List<Pair<String, Float>>, lines: List<Fact> = emptyList()) {
    val c = come()
    val hues = listOf(p.acc, p.up, p.btc, p.mut)
    val cents = if (parts.sumOf { it.second.toDouble() } < 100) 2 else 0
    Column(Modifier.fillMaxWidth()) {
        Tx(Ty.TEXT, caption, p.mut)
        Row(Modifier.padding(bottom = Std.TITLE), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tx(Ty.FIGURE, total, p.ink, Modifier.alignByBaseline(), lines = 1)
            Tx(Ty.ROW, unit, p.mut, Modifier.alignByBaseline())
        }
        Canvas(Modifier.fillMaxWidth().height(26.dp).clip(RoundedCornerShape(9.dp))) {
            val all = parts.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.01f)
            val gap = 4.dp.toPx()
            var x = 0f
            drawRect(p.soft)
            parts.forEachIndexed { i, (_, v) ->
                val w = size.width * v / all * c.value.coerceIn(0f, 1f)
                if (w > gap) drawRoundRect(hues[i % hues.size], Offset(x, 0f), Size(w - if (i < parts.size - 1) gap else 0f, size.height), CornerRadius(4.dp.toPx()))
                x += w
            }
        }
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            parts.forEachIndexed { i, (n, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(hues[i % hues.size]))
                    Tx(Ty.NOTE, "$n ${num(v.toDouble(), cents)}", p.mut, Modifier.padding(start = 12.dp))      // (its words begin where those in a card do)
                }
            }
        }
        if (lines.isNotEmpty()) Spacer(Modifier.height(Std.TITLE))
        lines.forEach { l ->
            Rule(p)
            RowOf(p, l.name, l.under, l.words)
        }
    }
}

/** Axiom in the middle, and round it what it can do. All of it in the same quiet colour: nothing here is switched on. */
@Composable
internal fun MapArt(p: Palette) {
    val c = come()
    Box(Modifier.widthIn(max = 296.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Pic(296, 196, "Axiom in the middle, and around it what it can do") {
            val q = c.value.coerceIn(0f, 1f)
            AROUND.forEachIndexed { i, id ->
                val turn = (i + 0.5) / AROUND.size * 2 * PI
                val at = Offset(148f + (cos(turn) * 124 * q).toFloat(), 98f + (sin(turn) * 76 * q).toFloat())
                drawLine(p.line, Offset(148f, 98f), at, 2f, StrokeCap.Round)
                drawRoundRect(p.card, Offset(at.x - 20f, at.y - 20f), Size(40f, 40f), CornerRadius(13f))
                withTransform({ translate(at.x - 10f, at.y - 10f) }) { drawPath(SIGNS.getValue(id), p.ink, alpha = q, style = pen(1.7f)) }
            }
            drawCircle(p.bg, 42f, Offset(148f, 98f))
        }
        Plumb(p, 64)
    }
}

private val AROUND = listOf("grid", "pot", "dca", "savings", "strategy", "autopilot", "shield", "signal")

/** How a talk with the agent looks. An example, and it says so. */
@Composable
internal fun TalkArt(p: Palette) {
    @Composable
    fun say(words: String, mine: Boolean) = Column(Modifier.fillMaxWidth(), horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
        Box(Modifier.widthIn(max = 250.dp).clip(RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp)).background(if (mine) p.acc else p.card).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Tx(Ty.TEXT, words, if (mine) p.accInk else p.ink)
        }
    }
    Column(Modifier.widthIn(max = 290.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Tx(Ty.NOTE, "An example", p.mut, Modifier.fillMaxWidth(), TextAlign.Center)
        say("Why did you not buy today?", true)
        say("Ether fell on rising volume. My plan says: wait for two calm days. I look again tonight.", false)
    }
}

/** A message on the locked phone. */
@Composable
internal fun NoteArt(p: Palette) {
    val c = come()
    Box(Modifier.widthIn(max = 281.dp).fillMaxWidth().height(172.dp)) {
        Canvas(Modifier.matchParentSize().padding(horizontal = 24.dp)) {
            drawRoundRect(
                Brush.verticalGradient(0f to p.line, 0.55f to p.line, 1f to p.line.copy(alpha = 0f)), Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height + 40.dp.toPx()), CornerRadius(34.dp.toPx()),
                style = Stroke(2.dp.toPx()),
            )
        }
        Tx(Ty.FIGURE, LocalTime.now().format(CLOCK), p.ink, Modifier.fillMaxWidth().padding(top = 24.dp), TextAlign.Center)
        Row(
            Modifier.padding(top = 88.dp).fillMaxWidth().graphicsLayer {
                translationY = (1f - c.value) * -22.dp.toPx()
                alpha = c.value.coerceIn(0f, 1f)
            }.pill(p.soft, 20.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(38.dp).pill(p.bg, 11.dp), contentAlignment = Alignment.Center) { Plumb(p, 27) }
            Column {
                Tx(Ty.NOTE, "Axiom", p.ink, weight = FontWeight.SemiBold)
                Tx(Ty.NOTE, "Today\u2019s limit is reached. I wait for you.", p.mut)
            }
        }
    }
}

// ================================================================================================ the things that can be switched on
private val WAVE by lazy { line("M0 96C20 84 34 104 54 92L92 58C112 40 126 54 142 42L160 40C184 42 190 84 214 90S262 104 296 112") }
private val WAVE_IN by lazy { line("M54 92L92 58C112 40 126 54 142 42L160 40") }

/** What it does, without a word: [id] is the server's name of it. One it does not know gets the moving line. */
@Composable
internal fun ThingArt(p: Palette, id: String) {
    val c = come()
    when (id) {
        "pot" -> Pic(296, 132, "Many small buys while the coin is cheap, sales while it is dear") {
            // the price goes down and up again; the slices are large where it is low, and it sells where it is high
            val ys = listOf(40f, 56f, 78f, 96f, 104f, 98f, 78f, 52f, 34f, 26f)
            ys.forEachIndexed { i, y ->
                val x = 16f + i * 29.3f
                val r = (if (y > 90f) 9f else if (y > 70f) 6f else if (y < 45f && i > 5) 6f else 0f) * c.value.coerceIn(0f, 1.1f)
                if (i > 0) drawLine(p.line, Offset(x - 29.3f, ys[i - 1]), Offset(x, y), 3f, StrokeCap.Round)
                if (r > 0f) drawCircle(if (y < 45f) p.up else p.acc, r, Offset(x, y))
            }
        }
        "dca" -> Pic(296, 132, "One buy each week") {
            drawLine(p.line, Offset(8f, 104f), Offset(288f, 104f), 2f, StrokeCap.Round)
            for (i in 0 until 8) {
                val h = listOf(22f, 34f, 52f, 64f, 58f, 38f, 26f, 18f)[i] * c.value.coerceIn(0f, 1.1f)
                drawRoundRect(p.acc, Offset(17f + i * 34f, 100f - h), Size(20f, h), CornerRadius(5f))
            }
        }
        "savings" -> Pic(296, 132, "Idle money grows slowly") {
            for (i in 0 until 9) {
                val h = (40f + i * 5.5f) * c.value.coerceIn(0f, 1.1f)
                drawRoundRect(p.up, Offset(10f + i * 31f, 112f - h), Size(22f, h), CornerRadius(5f), alpha = 0.45f + i * 0.06f)
            }
        }
        "grid" -> Pic(296, 132, "It buys a step lower and sells a step higher, again and again") {
            for (i in 0 until 5) drawLine(p.line, Offset(8f, 20f + i * 23f), Offset(288f, 20f + i * 23f), 2f, StrokeCap.Round)
            val ys = listOf(66f, 89f, 66f, 43f, 66f, 89f, 112f, 89f, 66f, 43f)
            ys.forEachIndexed { i, y -> if (i > 0) drawLine(p.mut, Offset(17f + (i - 1) * 29f, ys[i - 1]), Offset(17f + i * 29f, y), 3f, StrokeCap.Round) }
            ys.forEachIndexed { i, y -> if (i > 0) drawCircle(if (y > ys[i - 1]) p.acc else p.up, 6f * c.value.coerceIn(0f, 1.1f), Offset(17f + i * 29f, y)) }
        }
        "dcabot" -> Pic(296, 132, "It buys more while the price falls, and sells all of it a little above its average") {
            val ys = listOf(28f, 52f, 76f, 104f, 66f)
            ys.forEachIndexed { i, y -> if (i > 0) drawLine(p.line, Offset(24f + (i - 1) * 62f, ys[i - 1]), Offset(24f + i * 62f, y), 3f, StrokeCap.Round) }
            ys.forEachIndexed { i, y -> drawCircle(if (i == 4) p.up else p.acc, (if (i == 4) 11f else 5f + i * 2.5f) * c.value.coerceIn(0f, 1.1f), Offset(24f + i * 62f, y)) }
        }
        "signal" -> Pic(296, 132, "A sign from outside comes in, and it does what the sign says") {
            for (i in 1..3) drawArc(p.acc, -40f, 80f, false, Offset(70f - i * 26f, 66f - i * 26f), Size(i * 52f, i * 52f), alpha = c.value.coerceIn(0f, 1f) * (1.15f - i * 0.25f), style = pen(4f))
            drawCircle(p.acc, 7f, Offset(70f, 66f))
            drawLine(p.line, Offset(172f, 92f), Offset(214f, 66f), 3f, StrokeCap.Round)
            drawLine(p.up, Offset(214f, 66f), Offset(268f, 34f), 4f, StrokeCap.Round)
            drawCircle(p.up, 6f, Offset(214f, 66f))
        }
        "smart" -> Pic(296, 132, "One trade with its ends set at once: where it gains, and where it stops") {
            drawLine(p.up, Offset(8f, 26f), Offset(288f, 26f), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2f, 10f)))
            drawLine(p.down, Offset(8f, 108f), Offset(288f, 108f), 3f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(2f, 10f)))
            drawLine(p.line, Offset(24f, 80f), Offset(100f, 66f), 3f, StrokeCap.Round)
            drawLine(p.acc, Offset(100f, 66f), Offset(100f + 160f * c.value.coerceIn(0f, 1f), 66f - 40f * c.value.coerceIn(0f, 1f)), 4f, StrokeCap.Round)
            drawCircle(p.acc, 7f, Offset(100f, 66f))
        }
        "carry" -> Pic(296, 132, "It owns a coin and bets against it with the same amount: the two cancel out, and a fee is left") {
            val q = c.value.coerceIn(0f, 1f)
            val ys = listOf(20f, -14f, 8f, -22f, 12f, -6f)
            for (way in listOf(1f, -1f)) for (i in 1 until ys.size) drawLine(p.line, Offset(18f + (i - 1) * 52f, 44f + ys[i - 1] * way), Offset(18f + i * 52f, 44f + ys[i] * way), 3f, StrokeCap.Round)
            for (i in 0 until 9) {
                val h = (8f + i * 3f) * q
                drawRoundRect(p.up, Offset(10f + i * 31f, 118f - h), Size(22f, h), CornerRadius(4f))
            }
        }
        "shield" -> Pic(296, 132, "The coin falls a long way, and with the shield a part of that is caught") {
            val q = c.value.coerceIn(0f, 1f)
            drawLine(p.line, Offset(16f, 34f), Offset(112f, 26f), 3f, StrokeCap.Round)
            drawLine(p.line, Offset(112f, 26f), Offset(280f, 114f), 3f, StrokeCap.Round)
            drawLine(p.acc, Offset(112f, 26f), Offset(112f + 168f * q, 26f + 46f * q), 4f, StrokeCap.Round)
            drawCircle(p.bg, 6f, Offset(112f, 26f))
            drawCircle(p.acc, 6f, Offset(112f, 26f), style = Stroke(3f))
        }
        else -> Pic(296, 132, "It goes along with a long move, and gets out when it turns") {
            withTransform({ translate(0f, -8f) }) {
                drawPath(WAVE, p.line, style = pen(3f))
                drawPath(WAVE_IN, p.acc, alpha = c.value.coerceIn(0f, 1f), style = pen(4f))
                for (o in listOf(Offset(54f, 92f), Offset(160f, 40f))) {
                    drawCircle(p.bg, 6f, o)
                    drawCircle(p.acc, 6f, o, style = Stroke(3f))
                }
            }
        }
    }
}

private val SIGNS by lazy {
    mapOf(
        "autopilot" to "M3 15l4.5-5 4 3L17 5M17 5h-4M17 5v4", "pot" to "M4 8h12l-1.2 8H5.2zM7 8V5.5a3 3 0 0 1 6 0V8", "strategy" to "M4 16V9M10 16V4M16 16v-5",
        "dca" to "M10 3.5v13M13.4 6.2c-.8-1-2-1.4-3.4-1.4-2 0-3.3 1-3.3 2.6 0 3.6 6.8 1.8 6.8 5.4 0 1.6-1.4 2.6-3.5 2.6-1.6 0-2.9-.6-3.6-1.7", "savings" to "M10 17V9M10 9c0-3 2-5 6-5 0 4-2 5-6 5zM10 12c0-2.4-1.600-4-5-4 0 3 1.600 4 5 4z",
        "grid" to "M3 5h14M3 10h14M3 15h14M7 3v14M13 3v14", "dcabot" to "M3 5l4 4 3 4 3-1 4-7M17 5h-3.500M17 5v3.500", "signal" to "M10 10h.01M6.500 13.500a5 5 0 0 1 0-7M13.500 6.500a5 5 0 0 1 0 7M4 16a8.500 8.500 0 0 1 0-12M16 4a8.500 8.500 0 0 1 0 12",
        "smart" to "M3 5h14M3 15h14M5 11l4-2 3 1 3-3", "carry" to "M3 7h13M13 4l3 3-3 3M17 13H4M7 10l-3 3 3 3", "shield" to "M10 3.2L15.800 5.300V9.800Q15.800 14.400 10 17Q4.200 14.400 4.200 9.800V5.300Z",
    ).mapValues { line(it.value) }
}
private val FINGER by lazy {
    line(
        "M17 50c3-6 3.500-12 3.500-18a11.500 11.500 0 0 1 23 0c0 9-1 15-3.200 21M32 32c0 10-1.300 17-5 23M12 40c1.300-4 1.500-7 1.500-9A18.500 18.500 0 0 1 42 15.500M48.500 23c1.300 3 2 5.500 2 9 0 5-.3 9-1 13M25.500 32a6.500 6.500 0 0 1 13 0c0 8-.8 14-2.600 19.500",
    )
}

@Composable
internal fun ThingSign(p: Palette, id: String, on: Boolean) {
    val s = SIGNS[id.substringBefore('.')] ?: SIGNS.getValue("strategy")
    Canvas(Modifier.size(36.dp).pill(if (on) p.accSoft else p.soft, 12.dp)) {
        val k = 1.dp.toPx()
        withTransform({
            translate(8f * k, 8f * k)
            scale(k, k, Offset.Zero)
        }) { drawPath(s, if (on) p.acc else p.ink, style = pen(1.7f)) }
    }
}

@Composable
internal fun Finger(c: Color, size: Int) {
    Canvas(Modifier.size(size.dp)) { withTransform({ scale(this@Canvas.size.width / 64f, this@Canvas.size.width / 64f, Offset.Zero) }) { drawPath(FINGER, c, style = pen(3f)) } }
}

private val WEIGHT by lazy { line("M4.5 14L1 9.2A4.4 4.4 0 1 1 8 9.2Z") }

/** How far he is: a point for each step, and the weight of Axiom's sign where he stands. */
@Composable
internal fun Dots(p: Palette, names: List<Triple<String, String, String>>, at: Int) {
    val x by animateFloatAsState((at - 1).toFloat(), if (moves) Springs.snap() else androidx.compose.animation.core.snap(), label = "dots")
    if (names.isEmpty()) return
    Canvas(Modifier.size((names.size * 15).dp, 20.dp).semantics { contentDescription = "Step $at of ${names.size}: ${names.getOrNull(at - 1)?.second.orEmpty()}" }) {
        val w = 15.dp.toPx()
        names.forEachIndexed { i, _ ->
            val near = 1f - kotlin.math.abs(i - x).coerceIn(0f, 1f)
            drawCircle(if (i < at) p.mut else p.line, 3.dp.toPx() * (1f - near), Offset(w * (i + 0.5f), center.y))
        }
        val k = 1.dp.toPx()
        withTransform({
            translate(w * (x + 0.5f) - 4.5f * k, center.y - 7f * k)
            scale(k, k, Offset.Zero)
        }) { drawPath(WEIGHT, p.acc) }
    }
}
