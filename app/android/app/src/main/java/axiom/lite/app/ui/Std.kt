package axiom.lite.app.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import axiom.lite.app.core.Can

/**
 * The one layout of the app. Every measure is here, on a grid of 4; no screen sets its own. The same numbers draw the pictures that are measured before a version goes out
 * (Axiom's own notes, APP_LAYOUT_027.md).
 */
object Std {
    val PAGE = 16.dp        // left and right of a page, and between two columns
    val GAP = 12.dp         // between two cards, and between a card and a button
    val INNER = 20.dp       // inside a card, on all four sides
    val TITLE = 16.dp       // from the title of a card to what follows
    val ROW_V = 12.dp       // above and below the words of a row
    val ROW = 48.dp         // a row is at least that high
    val LIST = 8.dp         // what a card gives its rows above and below: with the row's own 12 it is 20 again
    val SIGN = 24.dp        // a sign before a row, and 12 after it
    val COIN = 36.dp
    val SIGN_GAP = 12.dp
    val ARROW = 20.dp       // the column of the arrows: its right edge is the inner margin of the card
    val HEAD = 56.dp        // the header
    val BAR = 64.dp         // the five signs
    val TOUCH = 48.dp       // nothing that can be touched is smaller
    val PRESS = 52.dp       // a button with a colour of its own
    val ROUND = 20.dp       // the corner of a card
    val SMALL = 12.dp       // the corner of what stands inside a card
    const val LONG = 18     // a value with more letters is a sentence: it stands under its name,
    const val BOTH = 34     // unless both fit on one line

    /** Whether [value] stands under its [name]; a capital letter takes more room than a small one. */
    fun long(name: String, value: String, scale: Float): Boolean {
        fun room(t: String) = (t.length + 0.3f * t.count { it.isUpperCase() }) * scale
        return room(value) > LONG && room(name) + room(value) > BOTH
    }

    private const val MS = 250

    /** The one movement of pages, sheets and the menu; none when Android's movement is switched off. */
    fun <T> move(): AnimationSpec<T> = tween(if (moves) MS else 0)
}

/** The few sizes of letters there are. */
enum class Ty(val size: Float, val line: Float, val weight: FontWeight, val tight: Float = 0f) {
    HERO(54f, 60f, FontWeight.SemiBold, -0.045f), FIGURE(40f, 48f, FontWeight.SemiBold, -0.03f), LARGE(28f, 36f, FontWeight.SemiBold, -0.02f), TITLE(17f, 24f, FontWeight.SemiBold, -0.01f),
    ROW(15f, 24f, FontWeight.Medium), BODY(15f, 24f, FontWeight.Normal), TEXT(15f, 20f, FontWeight.Normal), NOTE(13f, 18f, FontWeight.Normal), TAB(11f, 16f, FontWeight.Medium),
}

@Composable
fun Tx(t: Ty, text: String, c: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE, weight: FontWeight = t.weight) =
    T(text, c, modifier, t.size, weight, align, lines, t.tight, t.line / t.size)

/** A title on one line. Where it does not fit (large letters, a long name) it gets a little smaller before anything of it is cut. */
@Composable
fun OneLine(text: String, c: Color, modifier: Modifier = Modifier, align: TextAlign = TextAlign.Start) = BasicText(
    typo(text), modifier, style(c, Ty.TITLE.size, Ty.TITLE.weight, align, Ty.TITLE.tight, Ty.TITLE.line / Ty.TITLE.size), overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = Ty.TITLE.size.sp, stepSize = 0.5.sp),
)

/** What lies over the page keeps its touches to itself, and does [go] where nothing else stands. It is no button: so TalkBack reads what stands on it piece by piece, not all of it as one. */
@Composable
fun Modifier.ground(go: () -> Unit = {}): Modifier {
    val now by rememberUpdatedState(go)
    return pointerInput(Unit) { detectTapGestures { now() } }
}

/** Wider than the page lets it: over its margins, so far at the left and at the right. */
fun Modifier.beyond(left: Dp, right: Dp): Modifier = this.layout { m, c ->
    val l = left.roundToPx()
    val w = c.maxWidth + l + right.roundToPx()
    val b = m.measure(c.copy(minWidth = w, maxWidth = w))
    layout(c.maxWidth, b.height) { b.place(-l, 0) }
}

/** What goes on below the lower edge ends softly there, so that he sees that there is more; at its end nothing lies over it. It stands before the scrolling. [c]: the ground it lies on. */
fun Modifier.fades(roll: ScrollState, c: Color): Modifier = this.drawWithContent {
    drawContent()
    val rest = if (roll.maxValue == Int.MAX_VALUE) 0 else roll.maxValue - roll.value
    val high = 28.dp.toPx().coerceAtMost(size.height)
    if (rest > 0 && high > 0f) {
        val from = size.height - high
        drawRect(Brush.verticalGradient(listOf(c.copy(alpha = 0f), c), startY = from, endY = size.height), Offset(0f, from), Size(size.width, high), alpha = (rest / high).coerceAtMost(1f))
    }
}

/** Words of the server with points in them: a point hangs on its dot, and a short line over more lines is the name of what follows. */
@Composable
internal fun Listed(p: Palette, text: String, c: Color, modifier: Modifier = Modifier) {
    val rows = text.split('\n')
    if (rows.none { it.startsWith("\u2022 ") }) return Tx(Ty.TEXT, text, c, modifier)
    Column(modifier) {
        rows.forEachIndexed { i, r ->
            val first = i == 0 || rows[i - 1].isBlank()
            val more = i + 1 < rows.size && rows[i + 1].isNotBlank()
            if (r.isBlank()) Spacer(Modifier.height(Std.GAP))
            else if (r.startsWith("\u2022 ")) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Tx(Ty.TEXT, "\u2022", p.mut, Modifier.width(16.dp))
                Tx(Ty.TEXT, r.drop(2), c, Modifier.weight(1f))
            }
            else if (first && more && r.length <= 24 && r.last().isLetterOrDigit()) Tx(Ty.ROW, r, p.ink)
            else Tx(Ty.TEXT, r, c, Modifier.padding(top = if (first) 0.dp else 4.dp))
        }
    }
}

/** What can be touched: a knock, and as long as the finger lies on it, it is a little brighter (or darker in the light look). [out]: how far that light goes over its left and right edge. */
@Composable
fun Modifier.touch(p: Palette, name: String = "", round: Dp = Std.SMALL, out: Dp = 0.dp, on: Boolean = true, go: () -> Unit): Modifier {
    val view = LocalView.current
    val from = remember { MutableInteractionSource() }
    val down by from.collectIsPressedAsState()
    val lit by animateFloatAsState(if (down) 1f else 0f, tween(if (down || !moves) 0 else 180), label = "touched")
    val shade = if (p.dark) Color.White else Color.Black
    return this.drawBehind {
        if (lit > 0f) drawRoundRect(shade, Offset(-out.toPx(), 0f), Size(size.width + 2 * out.toPx(), size.height), CornerRadius(round.toPx()), alpha = 0.07f * lit)
    }.clickable(interactionSource = from, indication = null, enabled = on) {
        Knock.tap(view)
        go()
    }.then(if (name.isEmpty()) Modifier else Modifier.semantics { contentDescription = name })
}

// ================================================================================================ signs
/** One family: a grid of 24, a line of 1.7, round ends. */
object LineSigns {
    private val drawn = HashMap<String, Path>()
    private val lines = mapOf(
        "menu" to "M4 7H20M4 12H20M4 17H20",
        "search" to "M4.5 10.5A6 6 0 1 0 16.5 10.5A6 6 0 1 0 4.5 10.5M15 15L20 20",
        "back" to "M14.5 5L7.5 12L14.5 19",
        "close" to "M6 6L18 18M18 6L6 18",
        "ok" to "M5 12.5L10 17.5L19.5 7",
        "more" to "M5.5 9L12 15.5L18.5 9",
        "less" to "M5.5 15.5L12 9L18.5 15.5",
        "next" to "M9.5 5L16.5 12L9.5 19",
        "home" to "M4 11L12 4L20 11V18.5Q20 20 18.5 20H5.5Q4 20 4 18.5Z",
        "trades" to "M8 20V5M4 9L8 5L12 9M16 4V19M12 15L16 19L20 15",
        "agent" to "M8 5H16Q20 5 20 9V12.5Q20 16.5 16 16.5H13L9 20V16.5H8Q4 16.5 4 12.5V9Q4 5 8 5M9.5 10.8h.01M14.5 10.8h.01",
        "chat" to "M8 4.5H16Q20 4.5 20 8.5V12.5Q20 16.5 16 16.5H13L9 20V16.5H8Q4 16.5 4 12.5V8.5Q4 4.5 8 4.5M8.5 9H15.5M8.5 12.5H12.5",
        "money" to "M6.5 7H17.5Q20.5 7 20.5 10V16.5Q20.5 19.5 17.5 19.5H6.5Q3.5 19.5 3.5 16.5V10Q3.5 7 6.5 7M5 7L15.5 4V7M16.5 13.2h.01",
        "settings" to "M4 8H12.5M17.5 8H20M4 16H6.5M11.5 16H20M17.5 8A2.5 2.5 0 1 1 12.5 8A2.5 2.5 0 1 1 17.5 8M11.5 16A2.5 2.5 0 1 1 6.5 16A2.5 2.5 0 1 1 11.5 16",
        "messages" to "M6 17V11A6 6 0 0 1 18 11V17L19.5 18.5H4.5ZM10 21H14",
        "calendar" to "M6.5 5.5H17.5Q20 5.5 20 8V17.5Q20 20 17.5 20H6.5Q4 20 4 17.5V8Q4 5.5 6.5 5.5M8.5 3.5V7M15.5 3.5V7M4 10.5H20",
        "lab" to "M9 4H15M10 4V10L4.8 18Q4 20 6 20H18Q20 20 19.2 18L14 10V4M7.5 15H16.5",
        "research" to "M4 19V13M9.3 19V8M14.6 19V11M20 19V5",
        "signal" to "M12 13.5h.01M8.5 17A5 5 0 0 1 8.5 10M15.5 10A5 5 0 0 1 15.5 17M5.5 20A9.3 9.3 0 0 1 5.5 7M18.5 7A9.3 9.3 0 0 1 18.5 20",
        "alarm" to "M5 13A7 7 0 1 0 19 13A7 7 0 1 0 5 13M12 9V13L14.5 15M3.5 7.5L6.5 4.5M20.5 7.5L17.5 4.5",
        "autopilot" to "M4 6H9V11H14V16H20",
        "papers" to "M7 3.5H14L18.5 8V18.5Q18.5 20.5 16.5 20.5H7.5Q5.5 20.5 5.5 18.5V5.5Q5.5 3.5 7 3.5M14 3.5V8H18.5M9 13H15M9 16.5H13",
        "accounts" to "M5.5 8.5A3.5 3.5 0 1 0 12.5 8.5A3.5 3.5 0 1 0 5.5 8.5M3 19.5Q3 14.5 9 14.5Q15 14.5 15 19.5M15.5 5.3A3.5 3.5 0 0 1 15.5 11.7M18 14.9Q21 15.9 21 19.5",
        "server" to "M6 4.5H18Q20 4.5 20 6.5V9Q20 11 18 11H6Q4 11 4 9V6.5Q4 4.5 6 4.5M6 13H18Q20 13 20 15V17.5Q20 19.5 18 19.5H6Q4 19.5 4 17.5V15Q4 13 6 13M7.5 7.75h.01M7.5 16.25h.01",
        "learn" to "M12 6.5Q9 4.5 4 5V18.5Q9 18 12 20Q15 18 20 18.5V5Q15 4.5 12 6.5V20",
        "phone" to "M9 3.5H15Q17.5 3.5 17.5 6V18Q17.5 20.5 15 20.5H9Q6.5 20.5 6.5 18V6Q6.5 3.5 9 3.5M11 17.5H13",
        "lock" to "M7 11H17Q19 11 19 13V18Q19 20 17 20H7Q5 20 5 18V13Q5 11 7 11M8 11V8A4 4 0 0 1 16 8V11",
        "plus" to "M12 5V19M5 12H19",
        "pen" to "M5 19L6 15L16 5L19 8L9 18ZM13.5 7.5L16.5 10.5",
        "copy" to "M10.5 8.5H17.5Q19.5 8.5 19.5 10.5V17.5Q19.5 19.5 17.5 19.5H10.5Q8.5 19.5 8.5 17.5V10.5Q8.5 8.5 10.5 8.5M5.5 15.5Q4.5 15 4.5 13.5V6.5Q4.5 4.5 6.5 4.5H13.5Q15 4.5 15.5 5.5",
        "tag" to "M4.5 5.5V12L12.5 20L20 12.5L12 4.5H5.5Q4.5 4.5 4.5 5.5M8.5 8.5h.01",
        "keep" to "M7 4.5H17V20L12 16L7 20Z",
        "pause" to "M9 6V18M15 6V18",
        "play" to "M8 5.5L18.5 12L8 18.5Z",
        "stop" to "M4 12A8 8 0 1 0 20 12A8 8 0 1 0 4 12M9.5 9.5H14.5V14.5H9.5Z",
        "layers" to "M12 4L20 8.5L12 13L4 8.5ZM4 12.5L12 17L20 12.5M4 16.5L12 21L20 16.5",
        "past" to "M5 12A7.5 7.5 0 1 0 7.5 6.5L5 9M5 5V9H9M12.5 8.5V12.5L15.5 14",
        "level" to "M4.5 17A8.5 8.5 0 1 1 19.5 17M12 13.5L15.5 9.5",
        "list" to "M9 6.5H20M9 12H20M9 17.5H20M4.5 6.5h.01M4.5 12h.01M4.5 17.5h.01",
        "grow" to "M9 4H4V9M15 4H20V9M9 20H4V15M15 20H20V15",
        "turn" to "M4 9V4H20V9M4 15V20H20V15M8 12H16M13 9L16 12L13 15",
        "power" to "M12 4V11.5M8 6.4A7.3 7.3 0 1 0 16 6.4",
        "moon" to "M19.5 14.5A8 8 0 1 1 10 4.5A6.4 6.4 0 0 0 19.5 14.5",
        "shield" to "M12 3.8L19 6.3V11.8Q19 17.3 12 20.3Q5 17.3 5 11.8V6.3Z",
        "target" to "M4.5 12A7.5 7.5 0 1 0 19.5 12A7.5 7.5 0 1 0 4.5 12M8.7 12A3.3 3.3 0 1 0 15.3 12A3.3 3.3 0 1 0 8.7 12M12 12h.01",
        "send" to "M12 19V5M6 11L12 5L18 11",
        "look" to "M3.5 12Q12 4.5 20.5 12Q12 19.5 3.5 12M9.6 12A2.4 2.4 0 1 0 14.4 12A2.4 2.4 0 1 0 9.6 12",
        "health" to "M3.5 12H8L10.5 6L13.5 18L16 12H20.5",
        "none" to "",
        "route" to "M4.5 18.5A2 2 0 1 0 8.5 18.5A2 2 0 1 0 4.5 18.5M15.5 5.5A2 2 0 1 0 19.5 5.5A2 2 0 1 0 15.5 5.5M8.5 18.5H15A3.25 3.25 0 0 0 15 12H9A3.25 3.25 0 0 1 9 5.5H15.5",
        "info" to "M12 11V16M12 8h.01M4 12A8 8 0 1 0 20 12A8 8 0 1 0 4 12",
    )

    /** A sign that a newer server names and this version does not know is an empty place: a wrong one would say something. */
    fun path(name: String): Path = drawn.getOrPut(name) { PathParser().parsePathString(lines[name] ?: "").toPath() }

    /** The sign of an action: from what it asks for, and where that says nothing, from its words. Empty: there is none that says it, and then none stands there. */
    fun of(c: Can): String {
        val what = c.ask.getOrElse(1) { "" }
        return when {
            c.words == "Change it" -> "pen"
            c.words.startsWith("Switch it") -> "power"
            c.words.startsWith("Forget") -> "close"
            c.red || c.words.startsWith("Stop") || c.words.startsWith("End ") -> "stop"
            c.words.startsWith("Pause") -> "pause"
            c.words.startsWith("Resume") || c.words.startsWith("Let it") -> "play"
            what.startsWith("setstop") || what.endsWith("liq_alert_pct") -> "shield"
            what.startsWith("settp") -> "target"
            what == "cmd:quiet" -> "moon"
            what == "cmd:alarm" -> "alarm"
            what == "cmd:dates" || what == "cmd:absence" || what == "dates" -> "calendar"
            what == "health" -> "health"
            what.startsWith("botedit") || what == "agent:words" || c.words.startsWith("Change") || c.words == "Say how it should be" || c.words == "Answer" -> "pen"
            what.startsWith("botcopy") -> "copy"
            what.startsWith("botrename") || c.words.startsWith("Rename") -> "tag"
            what.startsWith("botpreset") || c.words.startsWith("Keep") -> "keep"
            c.words.startsWith("New ") || what == "buy" -> "plus"
            "memory" in c.words -> "layers"
            "talks" in c.words -> "past"
            "level" in c.words -> "level"
            c.words.startsWith("Go") || c.words.startsWith("Start") || c.words == "Copy again" || c.words == "Let Axiom trade here" -> "play"
            c.words.startsWith("Another amount") || c.words == "How much" || c.words == "Give it real money" -> "money"
            c.words == "Another name" -> "tag"
            c.words.startsWith("Look for") || c.words == "Look now" -> "search"
            c.words.startsWith("Send ") -> "send"
            c.words.startsWith("Add ") || c.words == "Give it another coin" -> "plus"
            c.words == "Another coin" -> "turn"
            c.words.startsWith("Leave ") -> "accounts"
            what.startsWith("lab:ask") -> "research"
            what.startsWith("lab:idea") -> "lab"
            what == "tradingview" || what == "alerts" || "TradingView" in c.words || " link" in c.words -> "signal"
            what == "keys" || what == "addaccount" || c.words == "The keys" || c.words == "A new key" -> "lock"
            "arn me" in c.words || what.endsWith("notify_level") -> "messages"
            what == "week" || what == "month" || what == "cmd:since" || c.words == "Its last 30 days" -> "calendar"
            c.words == "Its settings" -> "settings"
            c.words == "Mark as invoiced" || c.words.startsWith("Say yes") -> "ok"
            what == "cmd:statement" || what == "cmd:year" || what == "cmd:ledger" -> "papers"
            c.words.startsWith("Show") || c.words.startsWith("Read") || c.words == "Look" -> "look"
            c.words == "Count these places or not" -> "accounts"
            "choices" in c.words || "screens" in c.words || c.words.startsWith("Choose") || c.words == "How far is too far" -> "list"
            c.words == "What it may cost" -> "money"
            "back" in c.words || c.words.startsWith("Restart") || c.words == "Count anew" -> "past"
            else -> ""
        }
    }
}

/** [ink]: without the empty room around it, so that its line and not its room stands on the margin (18 wide). */
@Composable
fun SignOf(name: String, c: Color, modifier: Modifier = Modifier, ink: Boolean = false) {
    val path = remember(name) { LineSigns.path(name) }
    Canvas(modifier.size(if (ink) 18.dp else 24.dp)) {      // ([modifier] may give another size)
        val k = size.width / (if (ink) 18f else 24f)
        withTransform({
            scale(k, k, Offset.Zero)
            if (ink) translate(-3f, -3f)
        }) { drawPath(path, c, style = Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

/** A sign at the right end of a title. It is as high as the title, and still 48 by 48 can be touched: the room above it in the card, and 4 below. */
@Composable
fun EndSign(p: Palette, sign: String, name: String, lit: Boolean = false, go: () -> Unit) {
    Box(Modifier.size(18.dp, 24.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.requiredSize(Std.TOUCH).offset(y = (-8).dp).touch(p, name, round = 24.dp, go = go))
        SignOf(sign, if (lit) p.acc else p.mut, ink = true)
    }
}

@Composable
fun Arrow(p: Palette) {
    Canvas(Modifier.size(6.dp, 11.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.14f, size.height * 0.08f)
            lineTo(size.width * 0.86f, size.height * 0.5f)
            lineTo(size.width * 0.14f, size.height * 0.92f)
        }
        drawPath(path, p.mut, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

// ================================================================================================ cards
/** The title of a card: 24 high, whatever stands at its end. */
@Composable
fun CardTitle(p: Palette, title: String, signs: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Tx(Ty.TITLE, title, p.ink, Modifier.weight(1f))
        if (signs != null) Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) { signs() }
    }
}

@Composable
fun Sheet(p: Palette, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(p, modifier, PaddingValues(Std.INNER), content)

/** A card of rows. [foot]: one plain sentence under them. */
@Composable
fun RowCard(p: Palette, title: String = "", under: String = "", foot: String = "", signs: (@Composable () -> Unit)? = null, about: String = "", content: @Composable ColumnScope.() -> Unit) {
    val named = title.isNotEmpty() || signs != null || under.isNotEmpty()
    Card(p, Modifier, PaddingValues(start = Std.INNER, end = Std.INNER, top = if (named) Std.INNER else Std.LIST, bottom = if (foot.isEmpty() && about.isEmpty()) Std.LIST else Std.INNER)) {
        if (named) {
            if (title.isNotEmpty() || signs != null) CardTitle(p, title, signs)
            if (under.isNotEmpty()) Tx(Ty.TEXT, under, p.mut, Modifier.padding(top = 2.dp))
            Spacer(Modifier.height(Std.TITLE - Std.ROW_V))
        }
        content()
        if (about.isNotEmpty()) About(p, about)
        if (foot.isNotEmpty()) Tx(Ty.NOTE, foot, p.mut, Modifier.padding(top = if (about.isEmpty()) 4.dp else Std.TITLE))
    }
}

@Composable
fun About(p: Palette, words: String) = Tx(Ty.TEXT, words, p.ink, Modifier.padding(top = Std.TITLE).fillMaxWidth().pill(p.soft, Std.SMALL).padding(12.dp))

/** The line between two rows; it begins where the words begin. [on] false: beside the lit row there is none, only its place. */
@Composable
fun Rule(p: Palette, from: Dp = 0.dp, on: Boolean = true) = Box(Modifier.padding(start = from).fillMaxWidth().height(1.dp).background(if (on) p.line else Color.Transparent))

/**
 * One row. Left a sign or a coin, then the name and what it is; right the value; behind it the arrow when the row opens something. [arrows]: another row of this card has an
 * arrow, so the numbers of all of them stand on one line. [lit]: it is what stands beside the list now. A value that is a sentence stands under its name ([below]: all of this card do).
 * [middle]: a small picture before the value; [valueWide]: how much room the widest value of the card has, so that these pictures stand under each other.
 */
@Composable
fun RowOf(
    p: Palette, name: String, under: String = "", value: String = "", c: Color = p.ink, valueUnder: String = "", sign: String = "", signColor: Color = p.mut, coin: String = "", ask: String = "",
    nameColor: Color = p.ink, arrows: Boolean = false, below: Boolean = false, go: (() -> Unit)? = null, arrow: Boolean = go != null, lit: Boolean = false, modifier: Modifier = Modifier, middle: (@Composable () -> Unit)? = null, valueWide: Dp = 0.dp, more: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scale = LocalDensity.current.fontScale
    val sentence = value.isNotEmpty() && (below || Std.long(name, value, scale))
    val low = under.isNotEmpty() && value.isNotEmpty() && valueUnder.isEmpty() && coin.isEmpty() && !sentence      // the words under a value get the whole width: so the value stands on the line of the name in every row
    val end = if (arrows || arrow) Std.ARROW else 0.dp
    val on by animateFloatAsState(if (lit) 1f else 0f, tween(if (moves) 160 else 0), label = "lit")
    val glow = Modifier.drawBehind { if (on > 0f) drawRoundRect(p.accSoft, Offset(-8.dp.toPx(), 0f), Size(size.width + 16.dp.toPx(), size.height), CornerRadius(Std.SMALL.toPx()), alpha = on) }
    Column(modifier.fillMaxWidth().then(glow).then(if (go == null) Modifier else Modifier.touch(p, out = 8.dp, go = go))) {
        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = Std.ROW).padding(top = Std.ROW_V, bottom = if (low) 0.dp else Std.ROW_V), verticalAlignment = Alignment.CenterVertically) {
            if (coin.isNotEmpty()) {
                Coin(p, coin)
                Spacer(Modifier.width(Std.SIGN_GAP))
            } else if (sign.isNotEmpty()) {
                Box(Modifier.width(Std.SIGN)) { SignOf(sign, signColor, ink = true) }
                Spacer(Modifier.width(Std.SIGN_GAP))
            }
            Column(Modifier.weight(1f)) {
                if (ask.isNotEmpty()) Tx(Ty.NOTE, ask, p.acc, weight = FontWeight.SemiBold)
                Tx(Ty.ROW, name, nameColor)
                if (sentence) Tx(Ty.TEXT, value, c)
                if (under.isNotEmpty() && !low) Tx(Ty.NOTE, under, p.mut)
            }
            if (middle != null) Box(Modifier.padding(start = 12.dp)) { middle() }
            if (value.isNotEmpty() && !sentence) {
                Column(Modifier.padding(start = 12.dp).widthIn(min = valueWide), horizontalAlignment = Alignment.End) {
                    Tx(Ty.ROW, value, c, align = TextAlign.End, lines = 1)
                    if (valueUnder.isNotEmpty()) Tx(Ty.NOTE, valueUnder, p.mut, align = TextAlign.End, lines = 1)
                }
            }
            if (end > 0.dp) Box(Modifier.width(end), contentAlignment = Alignment.CenterEnd) { if (arrow) Arrow(p) }
        }
        if (low) Tx(Ty.NOTE, under, p.mut, Modifier.padding(start = if (sign.isEmpty()) 0.dp else Std.SIGN + Std.SIGN_GAP, end = end, bottom = Std.ROW_V))
        if (more != null) Column(Modifier.fillMaxWidth().padding(bottom = Std.ROW_V), content = more)
    }
}

/** What can be done here: rows with a sign. What stops or closes something stands apart from them, last and in red. */
@Composable
fun Actions(p: Palette, can: List<Can>, go: (Can) -> Unit) {
    val (red, other) = can.partition { it.red }
    for (part in listOf(other, red)) {
        if (part.isEmpty()) continue
        val signs = part.map { LineSigns.of(it) }
        val room = signs.any { it.isNotEmpty() }      // one of them has a sign: the words of the others stand under its words
        RowCard(p) {
            part.forEachIndexed { i, c ->
                if (i > 0) Rule(p, if (room) Std.SIGN + Std.SIGN_GAP else 0.dp)
                RowOf(p, c.words, c.under, sign = if (room) signs[i].ifEmpty { "none" } else "", signColor = if (c.red) p.down else p.acc, nameColor = if (c.red) p.down else p.ink, arrow = false, go = { go(c) })
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }
}

/** The number at the top of a page, in the middle like the sign above it. */
@Composable
fun Figure(p: Palette, caption: String, number: String, unit: String, c: Color, content: @Composable ColumnScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(top = Std.LIST, bottom = Std.INNER), horizontalAlignment = Alignment.CenterHorizontally) {
        Tx(Ty.NOTE, caption, p.mut, align = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tx(Ty.FIGURE, number, c, Modifier.alignByBaseline(), lines = 1)
            if (unit.isNotEmpty()) Tx(Ty.ROW, unit, p.mut, Modifier.alignByBaseline(), lines = 1)
        }
        content()
    }
}

@Composable
fun Chip(p: Palette, words: String) = Tx(Ty.NOTE, words, p.ink, Modifier.padding(top = 4.dp).pill(p.soft, 14.dp).padding(horizontal = 12.dp, vertical = 5.dp), weight = FontWeight.Medium)

/** While a page is read: its shape in grey, so nothing jumps when it comes. */
@Composable
fun Skeleton(p: Palette, figure: Boolean = true) {
    val a = if (moves) {
        val t = rememberInfiniteTransition(label = "reading")
        t.animateFloat(0.45f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "reading")
    } else null
    @Composable
    fun bar(w: Dp, h: Dp) = Box(Modifier.size(w, h).pill(p.soft, h / 2))
    Column(Modifier.fillMaxWidth().graphicsLayer { alpha = a?.value ?: 1f }.semantics { contentDescription = "Reading" }) {
        if (figure) Column(Modifier.fillMaxWidth().padding(top = Std.LIST, bottom = Std.INNER), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            bar(140.dp, 12.dp)
            bar(200.dp, 36.dp)
        }
        repeat(2) {
            Sheet(p) {
                bar(120.dp, 16.dp)
                Spacer(Modifier.height(Std.TITLE + 4.dp))
                Box(Modifier.fillMaxWidth().height(96.dp).pill(p.soft, Std.SMALL))
                Spacer(Modifier.height(Std.TITLE))
                bar(180.dp, 12.dp)
            }
            Spacer(Modifier.height(Std.GAP))
        }
    }
}
