package axiom.lite.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Answers
import axiom.lite.app.core.Bars
import axiom.lite.app.core.Block
import axiom.lite.app.core.Can
import axiom.lite.app.core.Facts
import axiom.lite.app.core.Lines
import axiom.lite.app.core.Page
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Section
import axiom.lite.app.core.Talk

/** Where a page begins under the header, and where it ends over the five signs or, without them, over the edge of the screen. */
internal fun head(inset: PaddingValues): Dp = inset.calculateTopPadding() + Std.HEAD + 8.dp
internal fun foot(inset: PaddingValues, bar: Boolean): Dp = inset.calculateBottomPadding() + if (bar) Std.BAR + 20.dp else 24.dp

/** A page on the closed phone, or one that stands alone on the open one: in the middle, never wider than can be read well. */
@Composable
internal fun OnePage(inset: PaddingValues, scroll: ScrollState, bar: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(scroll).padding(start = Std.PAGE, end = Std.PAGE, top = head(inset), bottom = foot(inset, bar)), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), content = content)
    }
}

/** One of the two equal columns of the open phone: 16, column, 16, column, 16. */
@Composable
internal fun RowScope.Half(left: Boolean, inset: PaddingValues, scroll: ScrollState, bar: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.weight(1f).fillMaxHeight().verticalScroll(scroll).padding(start = if (left) Std.PAGE else Std.PAGE / 2, end = if (left) Std.PAGE / 2 else Std.PAGE, top = head(inset), bottom = foot(inset, bar)),
        content = content,
    )
}

/** A page of the app itself: its two halves beside each other on the open phone, one after the other on the closed one. */
@Composable
internal fun Two(wide: Boolean, inset: PaddingValues, bar: Boolean, left: @Composable ColumnScope.() -> Unit, right: @Composable ColumnScope.() -> Unit) {
    val a = rememberScrollState()
    val b = rememberScrollState()
    if (wide) Row(Modifier.fillMaxSize()) {
        Half(true, inset, a, bar, content = left)
        Half(false, inset, b, bar, content = right)
    } else OnePage(inset, a, bar) {
        left()
        right()
    }
}

/** The name of what stands in the right column; as high as the choice of pages beside it. */
@Composable
internal fun ColTitle(p: Palette, title: String, back: (() -> Unit)?) {
    Box(Modifier.fillMaxWidth().height(Std.TOUCH), contentAlignment = Alignment.Center) {
        if (back != null) Box(Modifier.align(Alignment.CenterStart).offset(x = (-15).dp).size(Std.TOUCH).touch(p, "Back", round = 24.dp, go = back), contentAlignment = Alignment.Center) { SignOf("back", p.ink) }
        OneLine(title, p.ink, Modifier.padding(horizontal = 36.dp), TextAlign.Center)
    }
    Spacer(Modifier.height(Std.GAP))
}

/** What the page mostly is: a list of things to open (then the first of them stands beside it on the open phone), or something to read. */
internal fun firstOf(page: Page?): String {
    if (page == null) return ""
    val open = page.blocks.flatMap { (it.drawing as? Lines)?.rows.orEmpty() }.filter { it.go.isNotEmpty() }
    val whole = page.blocks.sumOf { b ->
        when (val d = b.drawing) {
            is Lines -> d.rows.size
            is Facts -> d.rows.size
            is Answers -> d.rows.size
            null -> 2
            else -> 4
        }
    }
    return if (open.size * 10 >= whole * 3) open.firstOrNull()?.go.orEmpty() else ""
}

/** About how high a block is. */
private fun high(b: Block): Int {
    val said = (b.say.length + b.lead.length) / 44 * 20 + if (b.title.isEmpty()) 16 else 56
    return 12 + said + when (val d = b.drawing) {
        is Bars -> 48 * d.rows.size
        is Lines -> d.rows.sumOf { (if (it.under.isEmpty()) 48 else 66) + if (it.bar == null) 0 else 34 }
        is Facts -> d.rows.sumOf { 48 + it.under.length / 44 * 18 }
        is Answers -> d.rows.sumOf { 40 + it.second.length / 44 * 20 }
        is Talk -> 90 * d.rows.size
        null -> 0
        else -> 300
    }
}

/** How many blocks stand in the left column when a page to read is cut into two about equally long ones; 0: there is not enough for two. */
internal fun cut(page: Page): Int {
    if (page.key == TALK || page.blocks.size + (if (page.can.any { !leads(it) }) 1 else 0) < 2) return 0
    val all = page.blocks.map(::high)
    val end = page.can.count { !leads(it) } * 48
    var left = if (page.head == null) 0 else 110
    var best = 1
    var least = Int.MAX_VALUE
    for (i in 1..all.size) {
        left += all[i - 1]
        val off = kotlin.math.abs(left - (all.drop(i).sum() + end))
        if ((i < all.size || end > 0) && off < least) {
            least = off
            best = i
        }
    }
    return best
}

/**
 * The open phone. Left the page [key], right what was opened from it ([open]); until something is, the first thing of a list stands there, and a page to read goes on there.
 * [top]: what stands over the left page. [back]: the way out of what is open.
 */
@Composable
internal fun Halves(
    p: Palette, inset: PaddingValues, key: String, open: String, depth: Int, bar: Boolean, scroll: (String) -> ScrollState, back: (() -> Unit)?, top: @Composable ColumnScope.() -> Unit = {}, go: (String) -> Unit,
) {
    val page = Pages.pages[key]
    val first = remember(page) { firstOf(page) }
    val beside = open.ifEmpty { first }
    val n = remember(page) { if (page == null) 1 else cut(page) }
    if (beside.isEmpty() && n == 0) {
        OnePage(inset, scroll(key), bar) {
            top()
            PageBody(p, key, page, go = go)
        }
        return
    }
    Row(Modifier.fillMaxSize()) {
        Half(true, inset, scroll(key), bar) {
            top()
            PageBody(p, key, page, if (beside.isEmpty()) Part.LEFT else Part.ALL, beside, go)
        }
        if (beside.isEmpty()) Half(false, inset, scroll("$key+"), bar) { PageBody(p, key, page, Part.RIGHT, "", go) }
        else Turning(beside, depth, Modifier.weight(1f).fillMaxHeight()) { k ->
            Row(Modifier.fillMaxSize()) {
                Half(false, inset, scroll(k), bar) {
                    ColTitle(p, Pages.pages[k]?.title.orEmpty(), if (k == open) back else null)
                    PageBody(p, k, Pages.pages[k], go = go)
                }
            }
        }
    }
}

/**
 * One sign of the bar with its pages. Folded: a list, and what he taps comes over it. Unfolded: the list stays on the left, what he taps stands on the right; until he taps
 * something, the first thing of the list does. Folding and unfolding keeps the place: only ``path`` says what is open. [start]: the page it begins with, "" the first;
 * [turn]: another one leads there anew. [again]: counts the touches on its own sign: they lead back to the list, and there to its top.
 */
@Composable
fun SectionScreen(p: Palette, s: Section, start: String, turn: Int, again: Int, wide: Boolean, inset: PaddingValues, seen: Boolean, onMenu: () -> Unit, onFind: () -> Unit) {
    var at by rememberSaveable(s.sign, start, turn) { mutableIntStateOf(s.pages.indexOfFirst { it.first == start }.coerceAtLeast(0)) }
    var path by rememberSaveable(s.sign, start, turn) { mutableStateOf("") }      // what is open, one key after the other, the last one is seen
    val key = s.pages[at.coerceIn(0, s.pages.size - 1)].first
    val open = path.substringAfterLast('|')
    val scrolls = remember { HashMap<String, ScrollState>() }
    fun scroll(k: String) = scrolls.getOrPut(if (wide) "w:$k" else k) { ScrollState(0) }      // folded and unfolded each keep their own place: a page is much shorter in two columns
    fun go(k: String) {
        path = if (path.isEmpty() || (wide && !k.startsWith("learn-"))) k else "$path|$k"
        scrolls.remove(k)
        scrolls.remove("w:$k")
    }
    fun back() {
        path = path.substringBeforeLast('|', "")
    }
    val counted = remember { intArrayOf(again) }
    LaunchedEffect(again) {
        if (again == counted[0]) return@LaunchedEffect
        counted[0] = again
        if (path.isEmpty()) scroll(key).animateScrollTo(0) else path = ""
    }
    val beside = if (wide) open.ifEmpty { firstOf(Pages.pages[key]) } else open
    LaunchedEffect(key, beside, seen) { if (seen) Pages.look(setOf(key, beside).filter { it.isNotEmpty() }.toSet()) }
    BackHandler(enabled = path.isNotEmpty()) { back() }

    val choose: @Composable ColumnScope.() -> Unit = {
        if (s.pages.size > 1) {
            Choice(p, s.pages.map { it.second }, at) {
                at = it
                path = ""
            }
            Spacer(Modifier.height(Std.GAP))
        }
    }
    if (wide) {
        Halves(p, inset, key, open, path.count { it == '|' }, true, ::scroll, if (path.isEmpty()) null else ({ back() }), choose, ::go)
    } else {
        Turning(open, if (path.isEmpty()) 0 else path.count { it == '|' } + 1, Modifier.fillMaxSize()) { k ->
            val here = k.ifEmpty { key }
            OnePage(inset, scroll(here), true) {
                if (k.isEmpty()) choose()
                PageBody(p, here, Pages.pages[here], go = ::go)
            }
        }
    }
    val inner = !wide && path.isNotEmpty()
    TopBar(p, inset.calculateTopPadding(), if (inner) Pages.pages[open]?.title.orEmpty() else null, onLeft = { if (inner) back() else onMenu() }, onFind = onFind)
}

/** From one page to the next: deeper comes from the right, back goes to the right. Short, and nothing with movement switched off. */
@Composable
internal fun Turning(key: String, depth: Int, modifier: Modifier, content: @Composable (String) -> Unit) {
    val step = with(LocalDensity.current) { 26.dp.roundToPx() }
    AnimatedContent(
        key to depth, modifier,
        transitionSpec = {
            val deeper = targetState.second >= initialState.second
            (fadeIn(tween(200, 50)) + slideInHorizontally(tween(250)) { if (deeper) step else -step }) togetherWith
                (fadeOut(tween(90)) + slideOutHorizontally(tween(200)) { if (deeper) -step else step }) using null
        },
        label = "page",
    ) { (k, _) -> content(k) }
}

/** Which part of a page stands here: all of it, or on the open phone its left or its right column. */
internal enum class Part { ALL, LEFT, RIGHT }

/** What is meant to be done first on a page: it is the one blue button, under the number. */
internal fun leads(c: Can): Boolean = c.words.startsWith("Write to it") || c.words.startsWith("Resume")

@Composable
internal fun PageBody(p: Palette, key: String, page: Page?, part: Part = Part.ALL, lit: String = "", go: (String) -> Unit) {
    if (page == null) {
        val why = Pages.trouble[key]
        if (why == null) Skeleton(p, figure = part != Part.RIGHT)
        else if (part != Part.RIGHT) Sheet(p) {
            CardTitle(p, "Nothing to show")
            Tx(Ty.TEXT, why, p.mut, Modifier.padding(top = 2.dp))
        }
        return
    }
    if (page.key == TALK) {      // a chat: what was said, then the place to write, then the rest
        Blocks(p, page, 0..0, lit, go)
        Say(p)
        Blocks(p, page, 1 until page.blocks.size, lit, go)
        Doing(p, page.can.filter { it.ask.firstOrNull() != "form" }, late = Pages.late(key))
        return
    }
    val main = page.can.firstOrNull(::leads)
    val rest = page.can.filter { it !== main }
    if (part != Part.RIGHT) {
        page.head?.let { h ->
            val v = h.value
            val c = if (h.tone == "up") p.up else if (h.tone == "down") p.down else p.ink
            Figure(p, h.caption, if (v == null) "No price now" else if (h.signed) signed(v) else num(v, if (v >= 100_000 || h.unit == "%") 0 else 2), if (v == null) "" else h.unit, c) {
                if (h.chip.isNotEmpty()) Chip(p, h.chip)
            }
        }
        if (main != null) {
            Main(p, main, Pages.late(key))
            Spacer(Modifier.height(Std.GAP))
        }
    }
    val n = if (part == Part.ALL) 0 else cut(page)
    if (part == Part.LEFT) return Blocks(p, page, 0 until n, lit, go)
    if (part == Part.RIGHT) {
        Blocks(p, page, n until page.blocks.size, lit, go)
        Doing(p, rest, late = Pages.late(key))
        return
    }
    if (rest.isEmpty()) return Blocks(p, page, page.blocks.indices, lit, go)
    if (page.key == AGENT) {      // what it has, its plan and what it waits for come before the doors, and ending it stands alone at the end
        val upTo = page.blocks.indexOfLast { it.title == "What it waits for" || it.title == "Its plan" || it.title == "What it holds" }
        val (end, doors) = rest.partition { it.words.startsWith("End it") }
        Blocks(p, page, 0..upTo, lit, go)
        Doing(p, doors, late = Pages.late(key))
        Blocks(p, page, upTo + 1 until page.blocks.size, lit, go)
        if (end.isNotEmpty()) Doing(p, end, late = Pages.late(key))
        return
    }
    // the first picture with the rows that belong to it (a block without a title), what can be done, and then the rest
    val second = page.blocks.getOrNull(1)
    val top = if (second != null && second.title.isEmpty() && (second.drawing is Lines || second.drawing is Facts)) 1 else 0
    Blocks(p, page, 0..top, lit, go)
    Doing(p, rest, late = Pages.late(key))
    Blocks(p, page, top + 1 until page.blocks.size, lit, go)
}

private const val TALK = "talk"
private const val AGENT = "agent"

/** His words to the agent. They go out after his finger, like everything the app does. */
@Composable
private fun Say(p: Palette) {
    var now by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Acts.step) { if (Acts.step == Acts.Step.END && Acts.ending == "told") now = "" }
    Box(Modifier.fillMaxWidth().heightIn(min = Std.PRESS).pill(p.soft, 16.dp).padding(16.dp)) {
        if (now.isEmpty()) Tx(Ty.TEXT, "Write to the agent", p.mut)
        Unlearned {
            BasicTextField(
                now, { now = it.take(900) }, Modifier.fillMaxWidth().semantics { contentDescription = "Write to the agent" }, textStyle = style(p.ink, 15f, height = 20f / 15f), cursorBrush = SolidColor(p.acc), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
        }
    }
    Spacer(Modifier.height(Std.GAP))
    if (now.isNotBlank()) {
        Press(p, "Send") { Acts.begin(listOf("cmd", "agent"), mapOf("words" to now.trim())) }
        Spacer(Modifier.height(Std.GAP))
    }
}

@Composable
private fun Blocks(p: Palette, page: Page, some: IntRange, lit: String, go: (String) -> Unit) {
    val at = if (lit.isEmpty()) -1 else page.blocks.indexOfFirst { b -> (b.drawing as? Lines)?.rows?.any { it.go == lit } == true }      // two rows may lead to one page: one of them is lit
    page.blocks.forEachIndexed { i, b ->
        if (i in some) {
            BlockCard(p, b, lit = if (i == at) lit else "", go = go)
            Spacer(Modifier.height(Std.GAP))
        }
    }
}
