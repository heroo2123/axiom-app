package axiom.lite.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Field
import axiom.lite.app.core.Form
import axiom.lite.app.core.Forms
import axiom.lite.app.core.Option
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A form over everything: the questions, the picture that follows them, and at the bottom, always in sight, the most it can lose and the way to the card. */
@Composable
fun FormPage(p: Palette, wide: Boolean, inset: PaddingValues) {
    val f = Forms.form
    BackHandler(enabled = Acts.step == Acts.Step.REST) { Forms.close() }
    val a = rememberScrollState()
    val b = rememberScrollState()
    Box(Modifier.fillMaxSize().background(p.bg).ground().imePadding()) {
        if (f == null) {
            OnePage(inset, a, false) {
                if (Forms.trouble.isEmpty()) Skeleton(p, figure = false) else Sheet(p) {
                    CardTitle(p, "Nothing to show")
                    Tx(Ty.TEXT, Forms.trouble, p.mut, Modifier.padding(top = 2.dp))
                }
            }
        } else {
            val first = f.fields.filter { !it.more }
            val more = f.fields.filter { it.more }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    val none = PaddingValues(top = inset.calculateTopPadding())      // (the bottom is the foot's)
                    if (wide) Row(Modifier.fillMaxSize()) {      // left what he is asked, right what it means and the way to the card
                        Half(true, inset, a, false) {
                            first.forEach { One(p, it) }
                            More(p, more)
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(Modifier.weight(1f)) { Half(false, none, b, false) { Picture(p, f) } }
                            Foot(p, f, true, inset)
                        }
                    } else OnePage(none, a, false) {
                        // the picture stands right under the sliders that move it
                        val last = first.indexOfLast { it.kind == "slide" }
                        first.forEachIndexed { i, q ->
                            One(p, q)
                            if (i == last) Picture(p, f)
                        }
                        if (last < 0) Picture(p, f)
                        More(p, more)
                    }
                }
                if (!wide) Foot(p, f, false, inset)
            }
        }
        TopBar(p, inset.calculateTopPadding(), f?.title ?: if (Forms.trouble.isEmpty()) "One moment" else "No answer", onLeft = { Forms.close() }, onFind = null)
    }
}

/** The most it can lose never leaves the screen; the button is there only when it can be started, otherwise the reason is. */
@Composable
private fun Foot(p: Palette, f: Form, wide: Boolean, inset: PaddingValues) {
    var say by remember { mutableStateOf(false) }
    val large = LocalDensity.current.fontScale > 1.15f
    val trouble = Forms.trouble.ifEmpty { if (taken(f.why) && f.fields.any { it.key == "symbol" }) "Choose another coin." else f.why }
    val lose: @Composable ColumnScope.() -> Unit = {
        if (f.loseSay.isNotEmpty()) {      // also while nothing can be done yet; a new name has nothing to lose
            Row(Modifier.fillMaxWidth().heightIn(min = Std.TOUCH).touch(p, out = 8.dp) { say = !say }, verticalAlignment = Alignment.CenterVertically) {
                val sum: @Composable () -> Unit = { Tx(Ty.ROW, if (f.lose == null) "No limit" else "About ${num(f.lose)} ${f.loseUnit}", p.down, weight = FontWeight.SemiBold) }
                Column(Modifier.weight(1f)) {
                    Tx(Ty.TEXT, "The most it can lose", p.mut)
                    if (large) sum()      // large letters: the sum under the words, not beside them
                }
                if (!large) sum()
                Spacer(Modifier.width(Std.GAP))
                SignOf("info", if (say) p.acc else p.mut, ink = true)
            }
            if (say || f.lose == null) Tx(Ty.NOTE, f.loseSay, p.mut, Modifier.padding(bottom = 8.dp))
        }
    }
    val way: @Composable ColumnScope.() -> Unit = {
        if (trouble.isNotEmpty()) Row(Modifier.fillMaxWidth().heightIn(min = Std.PRESS), horizontalArrangement = Arrangement.spacedBy(Std.GAP), verticalAlignment = Alignment.CenterVertically) {      // what is still in the way
            SignOf("info", p.acc, ink = true)
            Tx(Ty.TEXT, trouble, p.ink, Modifier.weight(1f))
        }
        else if (Forms.behind || f.ask.isEmpty()) Press(p, "Working it out", quiet = true, on = false) { }
        else Press(p, f.yes) { if (!Forms.take()) Acts.begin(f.ask, f.chosen) }      // (what he typed and did not end with Done counts first: then the numbers above are worked out anew)
    }
    Column(Modifier.fillMaxWidth().background(p.bg)) {
        Rule(p)
        val low = inset.calculateBottomPadding() + 8.dp
        Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp).padding(start = if (wide) Std.PAGE / 2 else Std.PAGE, end = Std.PAGE, top = 8.dp, bottom = low)) {
            lose()
            way()
        }
    }
}

@Composable
private fun Picture(p: Palette, f: Form) {
    f.picture.forEach {
        BlockCard(p, it) { }
        Spacer(Modifier.height(Std.GAP))
    }
}

@Composable
private fun More(p: Palette, all: List<Field>) {
    if (all.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    RowCard(p) { RowOf(p, "More choices", "It works well without them.", if (open) "Close" else "Open", p.acc, arrow = false, go = { open = !open }) }
    Spacer(Modifier.height(Std.GAP))
    if (open) all.forEach { One(p, it) }
}

/** The chosen coin is the trouble. */
private fun taken(why: String) = why.contains("choose another coin", ignoreCase = true)

/** One question with its answer. */
@Composable
private fun One(p: Palette, q: Field) {
    Sheet(p) {
        CardTitle(p, q.name)
        if (q.say.isNotEmpty()) Tx(Ty.TEXT, q.say, p.mut, Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(Std.TITLE))
        when (q.kind) {
            "slide" -> Slide(p, q)
            "text" -> Write(p, q)
            "long" -> Sentences(p, q)
            "photo" -> Photo(p, q)
            else -> Picks(p, q)
        }
        // what is wrong with the coin stands at the coin; at the bottom only what to do
        val why = Forms.form?.why.orEmpty()
        if (q.key == "symbol" && taken(why)) Tx(Ty.TEXT, why, p.down, Modifier.padding(top = Std.TITLE))
    }
    Spacer(Modifier.height(Std.GAP))
}

/** One of several answers: the chosen one is lighter and carries a sign. */
@Composable
private fun Picks(p: Palette, q: Field) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        q.options.forEach { o ->
            val on = o.value == q.value
            Row(
                Modifier.fillMaxWidth().pill(if (on) p.accSoft else p.soft, Std.SMALL).touch(p) { if (!on) Forms.set(q.key, o.value) }.semantics {
                    role = Role.RadioButton
                    selected = on
                }.heightIn(min = Std.TOUCH).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Tx(Ty.ROW, o.name, p.ink)
                    if (o.under.isNotEmpty()) Tx(Ty.NOTE, o.under, p.mut)
                }
                Box(Modifier.padding(start = Std.GAP).size(18.dp)) { if (on) SignOf("ok", p.acc, ink = true) }      // (its room is there for every one, so no word moves)
            }
        }
    }
}

/** A picture from the phone. Android's own chooser gives the app this one picture and no way to the others. */
@Composable
private fun Photo(p: Palette, q: Field) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val of = Forms.turn
        if (uri != null) scope.launch { Forms.photo(q.key, withContext(Dispatchers.IO) { runCatching { small(c, uri) }.getOrNull() }, of) }
    }
    if (q.value.isNotEmpty()) Tx(Ty.ROW, "The picture is there.", p.up, Modifier.padding(bottom = Std.GAP))
    Press(p, if (q.value.isEmpty()) "Choose a picture" else "Another picture", quiet = true) { choose.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

/** At most 1600 pixels at the longer side: enough to read a chart or a few lines of code, and small to send. Where and when it was taken is not in it any more. */
private fun small(c: Context, uri: Uri): ByteArray {
    val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
        val most = maxOf(info.size.width, info.size.height)
        if (most > 1600) d.setTargetSize((info.size.width * 1600L / most).toInt().coerceAtLeast(1), (info.size.height * 1600L / most).toInt().coerceAtLeast(1))
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
}

/** Answers in rows of four; one with more words gets half of the width or all of it, so that none is cut. With each row: how many would fit into it. */
private fun inRows(all: List<Option>, scale: Float): List<Pair<Int, List<Option>>> {
    val out = ArrayList<Pair<Int, MutableList<Option>>>()
    for (o in all) {
        val name = o.name.length * scale
        val under = o.under.length * scale
        val most = if (name > 20 || under > 24) 1 else if (name > 8 || under > 10) 2 else 4
        val last = out.lastOrNull()
        if (last != null && last.first == most && last.second.size < most) last.second += o else out += most to mutableListOf(o)
    }
    return out
}

/** Something to type, with a few answers offered first. */
@Composable
private fun Write(p: Palette, q: Field) {
    var taps by remember { mutableIntStateOf(0) }      // one of the offered answers is newer than what was begun in the field
    val scale = LocalDensity.current.fontScale
    val rows = remember(q.options, scale) { inRows(q.options, scale) }
    rows.forEach { (most, four) ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            four.forEach { o ->
                val on = o.value == q.value
                Column(
                    Modifier.weight(1f).fillMaxHeight().pill(if (on) p.accSoft else p.soft, Std.SMALL).touch(p) {
                        taps++
                        if (!on) Forms.set(q.key, o.value)
                    }.semantics {
                        role = Role.RadioButton
                        selected = on
                    }.heightIn(min = Std.TOUCH).padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Tx(Ty.NOTE, o.name, p.ink, lines = 1, weight = FontWeight.Medium)
                    if (o.under.isNotEmpty()) Tx(Ty.TAB, o.under, p.mut, lines = 1, weight = FontWeight.Normal)
                }
            }
            repeat(if (most == 4 && q.options.size > 4) 4 - four.size else 0) { Spacer(Modifier.weight(1f)) }
        }
    }
    Typed(p, if (q.options.isEmpty()) q.value else if (q.options.any { it.value == q.value }) "" else q.value, if (q.options.isEmpty()) "" else if (q.key == "symbol") "Another one: type its name" else "Another value: type it", false, Forms.behind || Forms.trouble.isNotEmpty(), taps) { Forms.set(q.key, it) }
}

/** Whole sentences: words to the agent, an idea for the lab. */
@Composable
private fun Sentences(p: Palette, q: Field) {
    var now by remember { mutableStateOf(q.value) }
    var sent by remember { mutableStateOf(q.value.trim()) }
    val mine = remember { Any() }
    fun take(): Boolean {
        val t = now.trim()
        if (t == sent) return false
        sent = t
        Forms.set(q.key, t)
        return true
    }
    LaunchedEffect(now) {      // the server hears it when he pauses, so the way to the card opens while the keyboard is still there
        kotlinx.coroutines.delay(500)
        take()
    }
    DisposableEffect(mine) { onDispose { Forms.drop(mine) } }
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).pill(p.soft, Std.SMALL).padding(16.dp)) {
        if (now.isEmpty()) Tx(Ty.BODY, "Write here", p.mut)
        Unlearned {
            BasicTextField(
                now, {
                    now = it.take(900)
                    Forms.hold(mine) { take() }      // (the button pressed within this half second takes the last words along)
                }, Modifier.fillMaxWidth().semantics { contentDescription = q.name.ifEmpty { "Write here" } }, textStyle = style(p.ink, 15f, height = 24f / 15f), cursorBrush = SolidColor(p.acc),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
            )
        }
    }
}

private val COMMA = Regex("([0-9]+),([0-9]+)")
private val THOUSANDS = Regex("[1-9][0-9]{0,2},[0-9]{3}")

/**
 * What he typed for an amount, as it goes to the server, which reads it. Only one thing is settled here, because an Axiom before 2.29.4 drops every comma and would make 125 of 12,5:
 * one comma that can only be a decimal comma becomes a point. 1,250 stays 1,250, and everything else goes as it was typed; what is not clear the server asks about.
 */
internal fun pointed(typed: String): String = if (COMMA.matches(typed) && !THOUSANDS.matches(typed)) typed.replace(',', '.') else typed

/**
 * A field to type in. What was typed counts when he is done, not with each letter; the button of the form takes it too. [behind]: the server has not answered yet. After its answer the
 * field shows what counts now ([value]), never a number that was not taken. [of]: another number = something else was chosen meanwhile, and what was begun here is dropped.
 */
@Composable
internal fun Typed(p: Palette, value: String, hint: String, number: Boolean, behind: Boolean = false, of: Int = 0, done: (String) -> Unit) {
    var now by remember(value, of) { mutableStateOf(value) }
    var sent by remember(value, of) { mutableStateOf(value) }
    val mine = remember(value, of) { Any() }
    val focus = LocalFocusManager.current
    fun take(again: Boolean = false): Boolean {
        val t = now.trim()
        if (t.isEmpty() || t == value || t == sent && !again) return false
        sent = t
        done(t)
        return true
    }
    DisposableEffect(mine) { onDispose { Forms.drop(mine) } }
    LaunchedEffect(behind) {
        if (!behind && sent != value && now.trim() == sent) {
            now = value
            sent = value
        }
    }
    Box(Modifier.fillMaxWidth().height(Std.TOUCH).pill(p.soft, Std.SMALL).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
        if (now.isEmpty()) Tx(Ty.TEXT, hint, p.mut, lines = 1)
        Unlearned {
            BasicTextField(
                now, {
                    now = it.take(40)
                    Forms.hold(mine) { take() }
                }, Modifier.fillMaxWidth().semantics { contentDescription = hint.ifEmpty { "Your value" } }.onFocusChanged { if (!it.isFocused) take() }, textStyle = style(p.ink, 15f), cursorBrush = SolidColor(p.acc), singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    take(again = true)      // (also once more, when the first time did not arrive)
                    focus.clearFocus()
                }),
            )
        }
    }
}

/**
 * A slider that stands only where the server says it works. The number under the finger is there at once; the picture and the loss follow as soon as the server has answered.
 */
@Composable
internal fun Slide(p: Palette, q: Field, big: Boolean = true, behind: Boolean = Forms.behind, put: (String, String) -> Unit = { k, v -> Forms.set(k, v) }) {
    if (q.stops.isEmpty()) return
    val view = LocalView.current
    val real = q.value.toDoubleOrNull()?.takeIf { it.isFinite() }
    val unread = real == null && q.value.isNotEmpty()      // the server could not read what he typed, and says so: no number is shown in its place
    val here = q.stops.indices.minByOrNull { abs(q.stops[it] - (real ?: q.stops[0])) } ?: 0
    var moved by remember { mutableIntStateOf(0) }
    var held by remember { mutableIntStateOf(-1) }      // where his finger is; -1: it is not on it
    var at by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val i = if (held >= 0) held.coerceIn(0, q.stops.size - 1) else here
    LaunchedEffect(q.value, behind) { if (!behind) held = -1 }
    fun to(k: Int) {
        val n = k.coerceIn(0, q.stops.size - 1)
        if (n == i && (held >= 0 || real == q.stops[n])) return
        held = n
        moved++
        Knock.tick(view)
        put(q.key, q.stops[n].let { if (it == Math.rint(it)) it.toLong().toString() else it.toString() })
    }
    val latest by rememberUpdatedState<(Int) -> Unit> { to(it) }      // (the gestures live longer than one drawing)
    // a percent stands where it belongs on the way: 25% at a quarter. Where the stops lie too close for a finger (1, 2, 3, 5 ... 100) each has its equal step instead
    val far = q.stops.last() - q.stops.first()
    val even = q.unit == "%" && far > 0 && q.stops.zipWithNext().all { (a, b) -> (b - a) / far >= 0.03 }
    fun place(k: Int): Float = if (q.stops.size < 2) 0f else if (even) ((q.stops[k] - q.stops.first()) / far).toFloat() else k.toFloat() / (q.stops.size - 1)
    fun near(x: Float): Int = q.stops.indices.minByOrNull { abs(place(it) - x / width.coerceAtLeast(1f)) } ?: 0
    val v = if (held >= 0) q.stops[i] else real ?: q.stops[i]      // (a number he typed stands as it is, also between two places of the slider)
    val special = q.options.firstOrNull { it.value.toDoubleOrNull() == v }?.name
    if (big) Tx(
        Ty.LARGE,
        if (unread && held < 0) "?" else if (special != null) special else (if (q.key == "range") "\u00b1" else "") + (if (v == Math.rint(v)) num(v, 0) else exact(v)) + (if (q.unit == "%") "%" else " ${q.unit}"),
        p.ink, Modifier.fillMaxWidth(), align = TextAlign.Center,
    )
    if (q.stops.size == 1) {      // nothing to move
        Tx(Ty.NOTE, "That is all that fits now.", p.mut, Modifier.fillMaxWidth(), TextAlign.Center)
        return
    }
    val drag = rememberDraggableState {
        at += it
        latest(near(at))
    }
    Canvas(
        Modifier.fillMaxWidth().height(Std.TOUCH)
            .pointerInput(q.stops) { detectTapGestures { latest(near(it.x)) } }
            .draggable(drag, Orientation.Horizontal, onDragStarted = { at = it.x })
            .semantics {
                contentDescription = q.name
                progressBarRangeInfo = ProgressBarRangeInfo(i.toFloat(), 0f..(q.stops.size - 1).toFloat(), (q.stops.size - 2).coerceAtLeast(0))
                setProgress { to(it.roundToInt()); true }
            },
    ) {
        width = size.width
        val part = place(i)
        val y = size.height / 2
        val h = 8.dp.toPx()
        val r = 13.dp.toPx()
        val x = r + part * (size.width - 2 * r)
        drawRoundRect(p.soft, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(p.acc, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
        drawCircle(p.ink, r, Offset(x, y))
    }
    if (q.key == "amount") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Tx(Ty.NOTE, num(q.stops.first(), 0), p.mut)
            Tx(Ty.NOTE, num(q.stops.last(), 0), p.mut)
        }
        Spacer(Modifier.height(Std.GAP))
        Typed(p, if (unread) q.value else "", "Another amount: type it", true, behind || Forms.trouble.isNotEmpty(), moved) { put(q.key, pointed(it)) }
    }
}
