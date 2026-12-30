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
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Facts
import axiom.lite.app.core.Lines
import axiom.lite.app.core.Page
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Section

/**
 * One sign of the bar with its pages. Folded: a list, and what he taps comes over it. Unfolded: the list stays on the left, what he taps stands on the right; until he taps
 * something, the first thing of the list does. Folding and unfolding keeps the place: only ``path`` says what is open.
 */
@Composable
fun SectionScreen(p: Palette, s: Section, wide: Boolean, half: Dp, rail: Dp, inset: PaddingValues, seen: Boolean) {
    var at by rememberSaveable(s.sign) { mutableIntStateOf(0) }
    var path by rememberSaveable(s.sign) { mutableStateOf("") }      // what is open, one key after the other, the last one is seen
    val (key, _) = s.pages[at.coerceIn(0, s.pages.size - 1)]
    val list = Pages.pages[key]
    val open = path.substringAfterLast('|')
    val first = remember(list) { list?.blocks?.asSequence()?.mapNotNull { it.drawing as? Lines }?.flatMap { it.rows.asSequence() }?.map { it.go }?.firstOrNull { it.isNotEmpty() } ?: "" }
    val beside = if (wide) open.ifEmpty { first } else open
    val scrolls = remember { HashMap<String, ScrollState>() }
    fun scroll(k: String) = scrolls.getOrPut(k) { ScrollState(0) }
    fun go(k: String) {
        path = if (path.isEmpty() || (wide && !k.startsWith("learn-"))) k else "$path|$k"
        scrolls.remove(k)
    }
    fun back() {
        path = path.substringBeforeLast('|', "")
    }
    LaunchedEffect(key, beside, seen) { if (seen) Pages.look(setOf(key, beside).filter { it.isNotEmpty() }.toSet()) }
    BackHandler(enabled = path.isNotEmpty()) { back() }

    val top = inset.calculateTopPadding() + 68.dp
    val choose: @Composable () -> Unit = {
        if (s.pages.size > 1) {
            Choice(p, s.pages.map { it.second }, at) {
                at = it
                path = ""
            }
            Spacer(Modifier.height(14.dp))
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize()) {
            // two columns of blocks when nothing can be opened (money): the right half is never empty
            val split = first.isEmpty() && path.isEmpty() && (list?.blocks?.size ?: 0) > 1
            val n = ((list?.blocks?.size ?: 0) + 1) / 2
            Column(Modifier.width(half).fillMaxHeight().verticalScroll(scroll(key)).padding(start = rail + 8.dp, end = 12.dp, top = top, bottom = 40.dp)) {
                choose()
                PageBody(p, key, list, if (split) 0 until n else null) { go(it) }
            }
            if (split && list != null) {
                Column(Modifier.width(half).fillMaxHeight().verticalScroll(scroll("$key+")).padding(start = 12.dp, end = 16.dp, top = top, bottom = 40.dp)) { Blocks(p, list, n until list.blocks.size) { go(it) } }
            } else if (beside.isNotEmpty()) {
                Turning(beside, path.count { it == '|' }, Modifier.width(half).fillMaxHeight()) { k ->
                    Column(Modifier.fillMaxSize().verticalScroll(scroll(k)).padding(start = 12.dp, end = 16.dp, top = top, bottom = 40.dp)) {
                        Title(p, Pages.pages[k]?.title ?: "", if ('|' in path) ({ back() }) else null)
                        PageBody(p, k, Pages.pages[k], null) { go(it) }
                    }
                }
            }
        }
    } else {
        Turning(open, if (path.isEmpty()) 0 else path.count { it == '|' } + 1, Modifier.fillMaxSize()) { k ->
            val here = k.ifEmpty { key }
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll(here)).padding(start = 16.dp, end = 16.dp, top = top, bottom = inset.calculateBottomPadding() + 96.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp)) {
                    if (k.isEmpty()) choose() else Title(p, Pages.pages[k]?.title ?: "") { back() }
                    PageBody(p, here, Pages.pages[here], null) { go(it) }
                }
            }
        }
    }
}

/** From one page to the next: deeper comes from the right, back goes to the right. Short, and nothing with movement switched off. */
@Composable
internal fun Turning(key: String, depth: Int, modifier: Modifier, content: @Composable (String) -> Unit) {
    val step = with(LocalDensity.current) { 26.dp.roundToPx() }
    AnimatedContent(
        key to depth, modifier,
        transitionSpec = {
            val deeper = targetState.second >= initialState.second
            (fadeIn(tween(180, 50)) + slideInHorizontally(tween(260)) { if (deeper) step else -step }) togetherWith
                (fadeOut(tween(90)) + slideOutHorizontally(tween(200)) { if (deeper) -step else step }) using null
        },
        label = "page",
    ) { (k, _) -> content(k) }
}

@Composable
internal fun Title(p: Palette, title: String, back: (() -> Unit)?) {
    val view = LocalView.current
    val tap = if (back == null) Modifier else Modifier.clickable(interactionSource = null, indication = null) {
        Knock.tap(view)
        back()
    }
    Row(Modifier.fillMaxWidth().then(tap).heightIn(min = 44.dp).padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (back != null) T("\u2039", p.acc, size = 26f, height = 1f)
        T(title, p.ink, size = 20f, weight = FontWeight.SemiBold, tight = -0.015f, height = 1.2f)
    }
}

@Composable
internal fun PageBody(p: Palette, key: String, page: Page?, some: IntRange?, go: (String) -> Unit) {
    if (page == null) {
        val why = Pages.trouble[key]
        Card(p, Modifier.fillMaxWidth()) {
            T(if (why == null) "Reading" else "Nothing to show", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T(why ?: "A moment.", p.mut, Modifier.padding(top = 4.dp), 14f)
        }
        return
    }
    page.head?.let { h ->
        T(h.caption, p.mut, size = 14f)
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(bottom = 6.dp)) {
            val v = h.value
            val c = if (h.tone == "up") p.up else if (h.tone == "down") p.down else p.ink
            T(if (v == null) "no price now" else if (h.signed) signed(v) else num(v, if (v >= 10_000 || h.unit == "%") 0 else 2), c, size = if (v == null) 24f else 38f, weight = FontWeight.SemiBold, tight = -0.04f, height = 1.15f, lines = 1)
            if (v != null) T(h.unit, p.mut, Modifier.padding(start = 7.dp, bottom = 6.dp), 15f, FontWeight.Medium)
        }
        if (h.chip.isNotEmpty()) T(h.chip, p.ink, Modifier.pill(p.soft, 9.dp).padding(horizontal = 10.dp, vertical = 5.dp), 13f, FontWeight.Medium)
        Spacer(Modifier.height(14.dp))
    }
    if (page.key == TALK) {      // a chat: what was said, then the place to write, then the rest
        Blocks(p, page, 0..0, go)
        Say(p)
        Blocks(p, page, 1 until page.blocks.size, go)
        Doing(p, page.can.filter { it.ask.firstOrNull() != "form" }, late = Pages.late(key))
        return
    }
    if (page.can.isNotEmpty()) {
        // the first picture with the rows that belong to it (a block without a title), what can be done, and then the rest
        val second = page.blocks.getOrNull(1)
        val top = if (second != null && second.title.isEmpty() && (second.drawing is Lines || second.drawing is Facts)) 1 else 0
        Blocks(p, page, if (some == null) 0..top else some, go)
        Doing(p, page.can, late = Pages.late(key))
        if (some == null) Blocks(p, page, top + 1 until page.blocks.size, go)
    } else {
        Blocks(p, page, some, go)
    }
}

private const val TALK = "talk"

/** His words to the agent. They go out after his finger, like everything the app does. */
@Composable
private fun Say(p: Palette) {
    var now by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Acts.step) { if (Acts.step == Acts.Step.END && Acts.ending == "told") now = "" }
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).pill(p.soft, 18.dp).padding(14.dp)) {
        if (now.isEmpty()) T("Write to the agent", p.mut, size = 16f)
        Unlearned {
            BasicTextField(
                now, { now = it.take(900) }, Modifier.fillMaxWidth(), textStyle = style(p.ink, 16f), cursorBrush = SolidColor(p.acc), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
        }
    }
    Spacer(Modifier.height(8.dp))
    if (now.isNotBlank()) Press(p, "Send") { Acts.begin(listOf("cmd", "agent"), mapOf("words" to now.trim())) }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Blocks(p: Palette, page: Page, some: IntRange?, go: (String) -> Unit) {
    page.blocks.forEachIndexed { i, b ->
        if (some == null || i in some) {
            BlockCard(p, b, go)
            Spacer(Modifier.height(12.dp))
        }
    }
}
