package axiom.lite.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Chat
import axiom.lite.app.core.ChatPart
import axiom.lite.app.core.Page
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Quiet
import axiom.lite.app.core.Said
import axiom.lite.app.core.Talk

/** How high what stays over the chat is (the choice of pages and the line that says who answers): the first word begins below it. */
internal val LocalOver = compositionLocalOf { 0.dp }

/** The one chat of an Axiom from 2.28 on. An older one has a page for the agent's talk only; that is drawn as before. */
internal fun oneChat(key: String): Boolean = key == Chat.KEY && Pages.pages[key]?.chat?.field != null

/** What was said, the oldest at the top, and at the end what is on its way. */
@Composable
internal fun ChatBody(p: Palette, page: Page, c: ChatPart) {
    val said = page.blocks.firstNotNullOfOrNull { it.drawing as? Talk }?.rows.orEmpty()
    val all = Chat.older + said
    val more = Chat.more ?: c.earlier
    Spacer(Modifier.height(LocalOver.current))
    if (more.isNotEmpty()) Middle(p, if (Chat.reading) "Reading\u2026" else "Earlier", on = !Chat.reading) { Chat.earlier(more) }
    if (all.isEmpty() && Chat.sent == null) {
        val b = page.blocks.firstOrNull()
        Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Tx(Ty.LARGE, b?.title.orEmpty(), p.ink, align = TextAlign.Center)
            Tx(Ty.TEXT, b?.say.orEmpty(), p.mut, Modifier.padding(top = 4.dp), align = TextAlign.Center)
        }
        c.tries.forEach { t ->
            Box(Modifier.fillMaxWidth().heightIn(min = Std.PRESS).pill(p.card, Std.ROUND).touch(p, round = Std.ROUND) { c.field?.let { Chat.send(t, it.ask, it.free) } }.padding(horizontal = Std.INNER, vertical = Std.ROW_V), contentAlignment = Alignment.CenterStart) { Tx(Ty.ROW, t, p.ink) }
            Spacer(Modifier.height(8.dp))
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        all.forEach { Bubble(p, it) }
        Chat.sent?.let { Bubble(p, Said(true, "", it), fresh = true) }
        if (Chat.waits(page)) Answering(p, if (Chat.sent != null && Chat.toAgent || Chat.sent == null && c.by == "agent") "The agent" else "Axiom")
        if (Chat.note.isNotEmpty()) Tx(Ty.TEXT, Chat.note, p.mut, Modifier.padding(horizontal = 12.dp))
    }
    c.other?.let { o -> if (!Chat.waits(page)) Middle(p, o.say) { Chat.send(o.text, o.ask, true) } }
}

/** One line of the chat: his words on the right, the answer on the left, and small below it who spoke and when. */
@Composable
internal fun Bubble(p: Palette, r: Said, fresh: Boolean = false) {
    val here = remember { Animatable(if (fresh && moves) 0f else 1f) }
    LaunchedEffect(Unit) { here.animateTo(1f, Std.move()) }
    Column(Modifier.fillMaxWidth().graphicsLayer {
        alpha = here.value
        translationY = (1f - here.value) * 12.dp.toPx()
    }, horizontalAlignment = if (r.mine) Alignment.End else Alignment.Start) {
        Box(
            Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp, 18.dp, if (r.mine) 5.dp else 18.dp, if (r.mine) 18.dp else 5.dp)).background(if (r.mine) p.accSoft else p.card)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) { Tx(Ty.TEXT, r.words, p.ink) }
        if (r.who.isNotEmpty()) Tx(Ty.NOTE, r.who, p.mut, Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp))
    }
}

/** An answer is on its way: three points that breathe, and who is at it. */
@Composable
private fun Answering(p: Palette, who: String) {
    val t = if (moves) rememberInfiniteTransition(label = "answering").animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart), label = "answering") else null
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = "$who is answering" }) {
        Box(Modifier.clip(RoundedCornerShape(18.dp, 18.dp, 18.dp, 5.dp)).background(p.card).padding(horizontal = 16.dp, vertical = 16.dp)) {
            Canvas(Modifier.size(32.dp, 8.dp)) {
                for (i in 0..2) {
                    val far = kotlin.math.abs((t?.value ?: 1f) - i - 0.5f)
                    drawCircle(p.mut, 3.dp.toPx(), Offset((4 + 12 * i).dp.toPx(), size.height / 2), alpha = if (t == null) 0.7f else 1f - 0.65f * far.coerceIn(0f, 1f))
                }
            }
        }
        Tx(Ty.NOTE, "$who is answering", p.mut, Modifier.padding(start = 12.dp, top = 4.dp))
    }
}

/** A quiet touch in the middle of the chat. */
@Composable
private fun Middle(p: Palette, words: String, on: Boolean = true, go: () -> Unit) = Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.heightIn(min = Std.TOUCH).touch(p, on = on, go = go).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { Tx(Ty.ROW, words, if (on) p.acc else p.mut) }
}

/** Who answers, in one quiet line over the chat. */
@Composable
internal fun WhoAnswers(p: Palette, q: Quiet, go: (String) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = Std.TOUCH), verticalAlignment = Alignment.CenterVertically) {
    Tx(Ty.NOTE, q.say, p.mut, Modifier.weight(1f).padding(vertical = 4.dp))
    if (q.words.isNotEmpty()) Box(Modifier.padding(start = Std.GAP).heightIn(min = Std.TOUCH).widthIn(max = 150.dp).touch(p, out = 8.dp) { if (q.go.isNotEmpty()) go(q.go) else Acts.begin(q.ask) }, contentAlignment = Alignment.CenterEnd) {
        Tx(Ty.NOTE, q.words, p.acc, weight = Ty.ROW.weight)
    }
}
