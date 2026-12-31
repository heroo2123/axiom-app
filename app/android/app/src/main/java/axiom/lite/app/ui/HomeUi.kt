package axiom.lite.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Goal
import axiom.lite.app.core.Guide

/** Light from one place that ends before any edge of it could be seen: an oval, [wide] and [high] to each side. */
private class Glow(c: Color, alpha: Float, private val at: Offset, wide: Float, high: Float, end: Float) {
    private val flat = wide / high
    private val brush = Brush.radialGradient(0f to c.copy(alpha = c.alpha * alpha), end to c.copy(alpha = 0f), center = at, radius = high)

    fun shine(on: DrawScope) = on.withTransform({ scale(flat, 1f, at) }) { drawRect(brush, Offset(at.x - at.x / flat, 0f), Size(size.width / flat, size.height)) }
}

/**
 * What lies behind Home: the ground, and behind its top the light. [mood]: how it stands, from the middle; null: nothing is to be said, then only the blue from the right is there. The header
 * is drawn with the same light, so what goes under it is not seen and the light still goes through. Two kept gradients: they are made anew only while the colour changes.
 */
@Composable
internal fun airOf(p: Palette, mood: Color?, top: Dp): Modifier {
    val c by animateColorAsState(mood ?: p.bg.copy(alpha = 0f), tween(if (moves) 400 else 0), label = "light")
    return Modifier.drawWithCache {
        val w = size.width
        val high = 470.dp.toPx()
        val k = if (p.dark) 1f else 0.75f
        val middle = Glow(c, 0.24f * k, Offset(w * 0.5f, top.toPx() + high * 0.08f), w * 0.9f, high * 0.7f, 0.72f)
        val side = Glow(p.acc, 0.22f * k, Offset(w * 0.92f, top.toPx()), w * 0.7f, high * 0.6f, 0.7f)
        onDrawBehind {
            drawRect(p.bg)
            middle.shine(this)
            side.shine(this)
        }
    }
}

/** What Axiom does now, in a few words, with a dot. A touch opens what stops it ([WorkSheet]). */
@Composable
internal fun WorkSign(p: Palette, words: String, c: Color, beat: State<Float>, go: () -> Unit) {
    Box(Modifier.heightIn(min = Std.TOUCH).touch(p, "$words. Pause, resume or close", round = 24.dp, go = go), contentAlignment = Alignment.Center) {
        Row(
            Modifier.heightIn(min = 34.dp).pill(p.ink.copy(alpha = 0.08f), 17.dp).padding(start = 13.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp)) {
                Ring(c, beat)
                Box(Modifier.matchParentSize().clip(CircleShape).background(c))
            }
            Tx(Ty.NOTE, words, p.ink, Modifier.weight(1f, fill = false), weight = FontWeight.Medium)
            SignOf("more", p.mut, Modifier.size(16.dp))
        }
    }
}

// ================================================================================================ the small lines of the positions
/** What a position did in the last days: the prices that are here already, and the one of now at the end. */
@Composable
internal fun SmallLine(prices: List<Double>, c: Color, wide: Dp) = Spacer(
    Modifier.size(wide, 28.dp).drawWithCache {
        val lo = prices.min()
        val span = (prices.max() - lo).coerceAtLeast(prices.max() * 1e-6).coerceAtLeast(1e-12)
        val edge = 2.dp.toPx()
        val path = Path().apply {
            prices.forEachIndexed { i, v ->
                val x = edge + i * (size.width - 2 * edge) / (prices.size - 1)
                val y = edge + ((1 - (v - lo) / span) * (size.height - 2 * edge)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        val line = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind { drawPath(path, c, style = line) }
    },
)

/** The room in a row of positions: how wide its small line is (0: there is none), and how wide the widest result, the same for all rows. */
internal class Lane(val line: Dp, val value: Dp)

/** No name is broken for a picture: with long names the lines are shorter, and with large letters there are none. */
@Composable
internal fun laneOf(all: List<Position>, row: Dp): Lane {
    val m = rememberTextMeasurer(24)
    val density = LocalDensity.current
    val names = all.map { it.name }
    val values = all.map { signed(it.result) }
    return remember(names, values, row, density) {
        with(density) {
            fun wide(t: String): Int = m.measure(t, style(Color.Black, Ty.ROW.size, Ty.ROW.weight), softWrap = false, maxLines = 1).size.width
            val value = values.maxOfOrNull { wide(it) } ?: 0
            val free = (row - Std.COIN - Std.SIGN_GAP - 24.dp).toPx() - (names.maxOfOrNull { wide(it) } ?: 0) - value
            Lane(free.toDp().let { if (it < 40.dp) 0.dp else minOf(it, 62.dp) }, value.toDp())
        }
    }
}

// ================================================================================================ the tools
private val TILES = listOf("tools-research" to "Research", "tools-tradingview" to "TradingView", "tools-autopilot" to "Autopilot", "tools-money" to "Papers", "coming" to "Alarms", "tools-server" to "Backups")

/** How many tiles stand beside each other, and how large their letters are: three, and smaller letters before a word would be cut; else two; else 1, and then they are rows. */
internal fun tiles(names: List<String>, all: Float, gap: Float, edge: Float, measure: (String, Float) -> Float): Pair<Int, Float> {
    for (n in 3 downTo 2) {
        val room = (all - gap * (n - 1)) / n - edge
        var letters = Ty.NOTE.size
        while (letters >= 11f) {
            if (names.all { measure(it, letters) <= room }) return n to letters
            letters -= 0.5f
        }
    }
    return 1 to Ty.NOTE.size
}

/** What he works with, one touch away: the lab large, the others as equal tiles, and the way to everything else. What this server does not have ([menu]) is left out. */
@Composable
internal fun Tools(p: Palette, menu: List<Goal>, go: (String) -> Unit, all: () -> Unit) {
    val lab = menu.firstOrNull { it.key == "lab" }
    val few = remember(menu) { TILES.mapNotNull { (k, name) -> menu.firstOrNull { it.key == k }?.let { Goal(k, name, it.sign) } } }
    if (lab == null && few.isEmpty()) return
    val round = 14.dp
    Card(p, pad = PaddingValues(start = Std.INNER, end = Std.INNER, top = Std.INNER, bottom = Std.LIST)) {
        CardTitle(p, "Tools")
        Spacer(Modifier.height(Std.TITLE))
        if (lab != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 76.dp).background(Brush.horizontalGradient(listOf(p.accSoft, p.soft)), RoundedCornerShape(round)).touch(p, round = round) { go(lab.key) }.padding(16.dp, 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                SignOf(lab.sign, p.acc, Modifier.size(32.dp))
                Column(Modifier.weight(1f)) {
                    Tx(Ty.ROW, "Strategy lab", p.ink)
                    Tx(Ty.NOTE, "Write an idea, test it on years of prices", p.mut)
                }
                Arrow(p)
            }
            Spacer(Modifier.height(8.dp))
        }
        val m = rememberTextMeasurer(16)
        if (few.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val (columns, letters) = remember(few, maxWidth, density) {
                with(density) { tiles(few.map { it.name }, maxWidth.toPx(), 8.dp.toPx(), 14.dp.toPx()) { t, s -> m.measure(t, style(Color.Black, s, FontWeight.Medium), softWrap = false, maxLines = 1).size.width.toFloat() } }
            }
            if (columns == 1) Column {
                few.forEachIndexed { i, g ->
                    if (i > 0) Rule(p, Std.SIGN + Std.SIGN_GAP)
                    RowOf(p, g.name, sign = g.sign, signColor = p.acc, go = { go(g.key) })
                }
            } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                few.chunked(columns).forEach { three ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        three.forEach { g ->
                            Column(Modifier.weight(1f).heightIn(min = 76.dp).pill(p.soft, round).touch(p, round = round) { go(g.key) }.padding(start = 10.dp, end = 4.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                SignOf(g.sign, p.acc)
                                T(g.name, p.ink, Modifier.padding(top = 8.dp), letters, FontWeight.Medium, lines = 1, height = Ty.NOTE.line / Ty.NOTE.size)
                            }
                        }
                        repeat(columns - three.size) { Spacer(Modifier.weight(1f)) }      // all are equally wide, also when one is missing
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        if (menu.any { it.key == Guide.KEY }) {
            RowOf(p, "Guided start", go = { go(Guide.KEY) })
            Rule(p)
        }
        RowOf(p, "Everything in the menu", go = all)
    }
    Spacer(Modifier.height(Std.GAP))
}
