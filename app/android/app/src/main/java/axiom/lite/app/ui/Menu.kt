package axiom.lite.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Goal
import axiom.lite.app.core.Store
import kotlinx.coroutines.launch

/** How far the title goes down when the mark stands above it. */
internal val UNDER_MARK = 8.dp
internal const val MADE_UP = "Made-up numbers"

/** On every page, form and full chart as long as no Axiom is connected, always above its title: nobody may take these numbers for his own. With large letters it grows as far as the header has room. */
@Composable
internal fun Mark(p: Palette, modifier: Modifier = Modifier) {
    val k = (1.3f / LocalDensity.current.fontScale).coerceAtMost(1f)
    T(MADE_UP, p.mut, modifier, Ty.TAB.size * k, Ty.TAB.weight, lines = 1, height = Ty.TAB.line / Ty.TAB.size)
}

/** The header, the same on both sides: menu (or back) left, the sign (or the page's title) exactly in the middle, the search right. [middle]: what else moves in it. [ground]: what is seen behind it; never the page that goes under it. */
@Composable
fun TopBar(p: Palette, inset: Dp, title: String?, busy: Boolean = false, modifier: Modifier = Modifier, enter: Boolean = false, logo: Modifier = Modifier, ground: Modifier = Modifier.background(p.bg), onLeft: () -> Unit, onFind: (() -> Unit)?, middle: @Composable BoxScope.() -> Unit = {}) {
    Store.version      // (connected or not is read here: the mark comes and goes with it)
    val under = if (Store.connected) 0.dp else UNDER_MARK
    val side = Std.PAGE - 15.dp      // the lines of a sign begin 15 inside of its 48: so they stand on the margin of the page
    Box(modifier.fillMaxWidth().then(ground).padding(top = inset).height(Std.HEAD)) {
        if (!Store.connected) Mark(p, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))      // before the sign: what stands later is touched first, and the whole of the sign opens the menu
        Box(Modifier.align(Alignment.CenterStart).offset(x = side).size(Std.TOUCH).touch(p, if (title == null) "Menu" else "Back", round = 24.dp, go = onLeft), contentAlignment = Alignment.Center) {
            SignOf(if (title == null) "menu" else "back", p.ink)
        }
        Box(Modifier.align(Alignment.Center).padding(horizontal = 64.dp), contentAlignment = Alignment.Center) {
            if (title != null) OneLine(title, p.ink, Modifier.offset(y = under), TextAlign.Center)
            else Box(Modifier.size(Std.TOUCH).touch(p, "Menu", round = 24.dp, go = onLeft), contentAlignment = Alignment.Center) { Box(Modifier.offset(y = under).then(logo)) { Plumb(p, 32, busy = busy, enter = enter) } }
        }
        middle()
        if (onFind != null) Box(Modifier.align(Alignment.CenterEnd).offset(x = -side).size(Std.TOUCH).touch(p, "Search", round = 24.dp, go = onFind), contentAlignment = Alignment.Center) { SignOf("search", p.ink) }
    }
}

/**
 * Everything there is, from the left: what the server says ([groups], Pages.menu) between Home and what belongs to this phone. It goes away with a swipe to the left, a touch
 * beside it, and Android's back. [at]: the page he is on.
 */
@Composable
fun SideMenu(
    p: Palette, inset: PaddingValues, name: String, state: String, stateColor: Color, groups: List<Pair<String, List<Goal>>>, at: String,
    go: (String) -> Unit, onSettings: () -> Unit, onLock: (() -> Unit)?, onGone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val out = remember { Animatable(0f) }      // 0 = away, 1 = there
    val wide = 304.dp
    val px = with(LocalDensity.current) { wide.toPx() }
    LaunchedEffect(Unit) { out.animateTo(1f, Std.move()) }
    fun close(then: () -> Unit = {}) {
        scope.launch {
            out.animateTo(0f, Std.move())
            onGone()
            then()
        }
    }
    val drag = rememberDraggableState { dx -> scope.launch { out.snapTo((out.value + dx / px).coerceIn(0f, 1f)) } }
    BackHandler { close() }
    Box(Modifier.fillMaxSize().draggable(drag, Orientation.Horizontal, onDragStopped = { v -> if (v < -600f || out.value < 0.6f) close() else scope.launch { out.animateTo(1f, Std.move()) } })) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = out.value }.background(Color.Black.copy(alpha = if (p.dark) 0.6f else 0.4f)).semantics { contentDescription = "Close the menu" }.clickable(interactionSource = null, indication = null) { close() })
        Column(
            Modifier.width(wide).fillMaxHeight().graphicsLayer { translationX = -px * (1f - out.value) }
                .clip(RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)).background(if (p.dark) Color(0xFF10151A) else p.card).ground(),
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = inset.calculateTopPadding() + 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Plumb(p, 40)
                Column(Modifier.weight(1f)) {
                    Tx(Ty.TITLE, name, p.ink, lines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(stateColor))
                        Tx(Ty.NOTE, state, p.mut, lines = 2)
                    }
                }
            }
            val list = rememberScrollState()
            val ground = if (p.dark) Color(0xFF10151A) else p.card
            // more below: the list fades out above the two buttons
            Column(Modifier.weight(1f).drawWithContent {
                drawContent()
                val left = ((list.maxValue - list.value) / 24.dp.toPx()).coerceIn(0f, 1f)
                val high = 40.dp.toPx()
                if (left > 0f) drawRect(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground.copy(alpha = left)), size.height - high, size.height), Offset(0f, size.height - high), Size(size.width, high))
            }.verticalScroll(list).padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                groups.forEach { (group, rows) ->
                    Tx(Ty.NOTE, group, p.mut, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), weight = FontWeight.Medium)
                    rows.forEach { g ->
                        val here = g.key == at
                        Row(
                            Modifier.fillMaxWidth().height(Std.ROW).pill(if (here) p.accSoft else Color.Transparent, Std.SMALL).touch(p) { close { go(g.key) } }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(Std.SIGN)) { SignOf(g.sign, if (here) p.acc else p.mut, ink = true) }
                            Spacer(Modifier.width(Std.SIGN_GAP))
                            Tx(Ty.ROW, g.name, p.ink, lines = 1)
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = inset.calculateBottomPadding() + 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Half(p, "settings", "Settings", Modifier.weight(1f)) { close(onSettings) }
                if (onLock != null) Half(p, "lock", "Lock now", Modifier.weight(1f)) { close(onLock) }
            }
        }
    }
}

/** One of two equal buttons beside each other. */
@Composable
private fun Half(p: Palette, sign: String, words: String, modifier: Modifier, go: () -> Unit) {
    Row(modifier.height(Std.TOUCH).pill(p.soft, Std.SMALL).touch(p, go = go), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        SignOf(sign, p.ink, ink = true)
        Tx(Ty.NOTE, words, p.ink, lines = 1, weight = FontWeight.SemiBold)
    }
}
