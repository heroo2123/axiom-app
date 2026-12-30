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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Field
import axiom.lite.app.core.Form
import axiom.lite.app.core.Forms
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** A form over everything: the questions, the picture that follows them, and at the bottom, always in sight, the most it can lose and the way to the card. */
@Composable
fun FormPage(p: Palette, wide: Boolean, inset: PaddingValues) {
    val f = Forms.form
    BackHandler(enabled = Acts.step == Acts.Step.REST) { Forms.close() }
    Column(Modifier.fillMaxSize().background(p.bg).clickable(interactionSource = null, indication = null) { }.imePadding()) {
        Box(Modifier.fillMaxWidth().padding(top = inset.calculateTopPadding() + 8.dp, start = 16.dp, end = 16.dp)) { Title(p, f?.title ?: "One moment") { Forms.close() } }
        if (f == null) {
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Card(p) { T(Forms.trouble.ifEmpty { "Your server works it out." }, p.mut, size = 15f) }
            }
            return@Column
        }
        val first = f.fields.filter { !it.more }
        val more = f.fields.filter { it.more }
        if (wide) {
            Row(Modifier.weight(1f)) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 12.dp, bottom = 24.dp)) {
                    first.forEach { One(p, it) }
                    More(p, more)
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {      // the way on stands under the picture, at the right thumb
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 16.dp, bottom = 24.dp)) { Picture(p, f) }
                    Foot(p, f, inset)
                }
            }
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 560.dp)) {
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
            Foot(p, f, inset)
        }
    }
}

/** The most it can lose never leaves the screen; the button is there only when it can be started, otherwise the reason is. */
@Composable
private fun Foot(p: Palette, f: Form, inset: PaddingValues) {
    var say by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = inset.calculateBottomPadding() + 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp)) {
            val trouble = Forms.trouble.ifEmpty { f.why }
            if (f.loseSay.isNotEmpty()) {      // also while nothing can be done yet; a new name has nothing to lose
                Row(Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { say = !say }.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("The most it can lose", p.mut, Modifier.weight(1f), 14f)
                    T(if (f.lose == null) "no limit" else "about ${num(f.lose)} ${f.loseUnit}", p.down, size = 20f, weight = FontWeight.SemiBold)
                    Box(Modifier.padding(start = 10.dp).size(24.dp).pill(p.soft, 12.dp), contentAlignment = Alignment.Center) { T("i", p.mut, size = 13f, weight = FontWeight.SemiBold) }
                }
                if (say || f.lose == null) T(f.loseSay, p.mut, Modifier.padding(bottom = 10.dp), 14f)
            }
            if (trouble.isNotEmpty()) Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {      // what is still in the way
                Box(Modifier.size(22.dp).pill(p.accSoft, 11.dp), contentAlignment = Alignment.Center) { T("!", p.acc, size = 14f, weight = FontWeight.SemiBold, height = 1f) }
                T(trouble, p.ink, Modifier.weight(1f), 15f)
            }
            else if (Forms.behind || f.ask.isEmpty()) Press(p, "Working it out", quiet = true) { }
            else Press(p, f.yes) { Acts.begin(f.ask, f.chosen) }
        }
    }
}

@Composable
private fun Picture(p: Palette, f: Form) {
    f.picture.forEach {
        BlockCard(p, it) { }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun More(p: Palette, all: List<Field>) {
    if (all.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val view = LocalView.current
    Card(p, Modifier.clickable(interactionSource = null, indication = null) {
        Knock.tap(view)
        open = !open
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("More choices", p.ink, size = 15f, weight = FontWeight.SemiBold)
                T("It works well without them.", p.mut, size = 13f)
            }
            T(if (open) "Close" else "Open", p.acc, size = 14f, weight = FontWeight.Medium)
        }
    }
    Spacer(Modifier.height(12.dp))
    if (open) all.forEach { One(p, it) }
}

/** One question with its answer. */
@Composable
private fun One(p: Palette, q: Field) {
    Card(p) {
        T(q.name, p.ink, size = 15f, weight = FontWeight.SemiBold)
        if (q.say.isNotEmpty()) T(q.say, p.mut, Modifier.padding(top = 2.dp), 14f)
        Spacer(Modifier.height(10.dp))
        when (q.kind) {
            "slide" -> Slide(p, q)
            "text" -> Write(p, q)
            "long" -> Sentences(p, q)
            "photo" -> Photo(p, q)
            else -> Picks(p, q)
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Picks(p: Palette, q: Field) {
    val view = LocalView.current
    q.options.forEach { o ->
        val on = o.value == q.value
        Row(
            Modifier.fillMaxWidth().padding(bottom = 6.dp).pill(if (on) p.accSoft else p.soft, 14.dp).clickable(interactionSource = null, indication = null) {
                if (!on) {
                    Knock.tap(view)
                    Forms.set(q.key, o.value)
                }
            }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp).semantics { contentDescription = o.name + if (on) ", chosen" else "" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                T(o.name, p.ink, size = 15f, weight = FontWeight.Medium)
                if (o.under.isNotEmpty()) T(o.under, p.mut, size = 13f)
            }
            if (on) T("\u2713", p.acc, Modifier.padding(start = 10.dp), 16f, FontWeight.SemiBold)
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
    if (q.value.isNotEmpty()) T("The picture is there.", p.up, Modifier.padding(bottom = 8.dp), 14f, FontWeight.Medium)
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

/** Something to type, with a few answers offered first. */
@Composable
private fun Write(p: Palette, q: Field) {
    val view = LocalView.current
    q.options.chunked(4).forEach { four ->
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            four.forEach { o ->
                val on = o.value == q.value
                Column(
                    Modifier.weight(1f).pill(if (on) p.accSoft else p.soft, 12.dp).clickable(interactionSource = null, indication = null) {
                        if (!on) {
                            Knock.tap(view)
                            Forms.set(q.key, o.value)
                        }
                    }.heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    T(o.name, p.ink, size = 14f, weight = FontWeight.Medium, lines = 1)
                    if (o.under.isNotEmpty()) T(o.under, p.mut, size = 12f, lines = 1)
                }
            }
            repeat(if (q.options.size > 4) 4 - four.size else 0) { Spacer(Modifier.weight(1f)) }
        }
    }
    Typed(p, if (q.options.isEmpty()) q.value else if (q.options.any { it.value == q.value }) "" else q.value, if (q.options.isEmpty()) "" else if (q.key == "symbol") "Another one: type its name" else "Another value: type it", false) { Forms.set(q.key, it) }
}

/** Whole sentences: words to the agent, an idea for the lab. */
@Composable
private fun Sentences(p: Palette, q: Field) {
    var now by remember { mutableStateOf(q.value) }
    LaunchedEffect(now) {      // the server hears it when he pauses, so the way to the card opens while the keyboard is still there
        kotlinx.coroutines.delay(500)
        if (now.trim() != q.value.trim()) Forms.set(q.key, now.trim())
    }
    Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).pill(p.soft, 14.dp).padding(14.dp)) {
        if (now.isEmpty()) T("Write here", p.mut, size = 16f)
        Unlearned {
            BasicTextField(
                now, { now = it.take(900) }, Modifier.fillMaxWidth(), textStyle = style(p.ink, 16f), cursorBrush = SolidColor(p.acc),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Text),
            )
        }
    }
}

/** A field to type in. What was typed counts when he is done, not with each letter. */
@Composable
internal fun Typed(p: Palette, value: String, hint: String, number: Boolean, done: (String) -> Unit) {
    var now by remember(value) { mutableStateOf(value) }
    val focus = LocalFocusManager.current
    fun take() {
        if (now.isNotBlank() && now != value) done(now.trim())
    }
    Box(Modifier.fillMaxWidth().height(48.dp).pill(p.soft, 12.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        if (now.isEmpty()) T(hint, p.mut, size = 15f, lines = 1)
        Unlearned {
            BasicTextField(
                now, { now = it.take(40) }, Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) take() }, textStyle = style(p.ink, 15f), cursorBrush = SolidColor(p.acc), singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    take()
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
    val here = q.stops.indices.minByOrNull { abs(q.stops[it] - (q.value.toDoubleOrNull() ?: q.stops[0])) } ?: 0
    var held by remember { mutableIntStateOf(-1) }      // where his finger is; -1: it is not on it
    var at by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val i = if (held >= 0) held.coerceIn(0, q.stops.size - 1) else here
    LaunchedEffect(q.value, behind) { if (!behind) held = -1 }
    fun to(k: Int) {
        val n = k.coerceIn(0, q.stops.size - 1)
        if (n == i) return
        held = n
        Knock.tick(view)
        put(q.key, q.stops[n].let { if (it == Math.rint(it)) it.toLong().toString() else it.toString() })
    }
    val latest by rememberUpdatedState<(Int) -> Unit> { to(it) }      // (the gestures live longer than one drawing)
    fun near(x: Float) = (x / width.coerceAtLeast(1f) * (q.stops.size - 1)).roundToInt()
    val v = q.stops[i]
    val special = q.options.firstOrNull { it.value.toDoubleOrNull() == v }?.name
    if (big) T(
        if (special != null) special else (if (q.key == "range") "\u00b1" else "") + (if (v == Math.rint(v)) num(v, 0) else amount(v)) + (if (q.unit == "%") "%" else " ${q.unit}"),
        p.ink, Modifier.padding(bottom = 4.dp), 28f, FontWeight.SemiBold, tight = -0.03f, height = 1.15f,
    )
    if (q.stops.size == 1) {      // nothing to move
        T("That is all that fits now.", p.mut, Modifier.padding(top = 4.dp), 14f)
        return
    }
    val drag = rememberDraggableState {
        at += it
        latest(near(at))
    }
    Canvas(
        Modifier.fillMaxWidth().height(44.dp)
            .pointerInput(q.stops) { detectTapGestures { latest(near(it.x)) } }
            .draggable(drag, Orientation.Horizontal, onDragStarted = { at = it.x })
            .semantics {
                contentDescription = q.name
                progressBarRangeInfo = ProgressBarRangeInfo(i.toFloat(), 0f..(q.stops.size - 1).toFloat(), (q.stops.size - 2).coerceAtLeast(0))
                setProgress { to(it.roundToInt()); true }
            },
    ) {
        width = size.width
        val part = if (q.stops.size > 1) i.toFloat() / (q.stops.size - 1) else 0f
        val y = size.height / 2
        val h = 8.dp.toPx()
        val r = 13.dp.toPx()
        val x = r + part * (size.width - 2 * r)
        drawRoundRect(p.soft, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(p.acc, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
        drawCircle(p.ink, r, Offset(x, y))
    }
    if (q.key == "amount") {
        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            T(num(q.stops.first(), 0), p.mut, size = 13f)
            T(num(q.stops.last(), 0), p.mut, size = 13f)
        }
        Spacer(Modifier.height(8.dp))
        Typed(p, "", "Another amount: type it", true) { Forms.set(q.key, it.replace(",", "")) }
    }
}
