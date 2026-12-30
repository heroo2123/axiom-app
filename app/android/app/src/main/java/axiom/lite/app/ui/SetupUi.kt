package axiom.lite.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Acts
import axiom.lite.app.core.Answers
import axiom.lite.app.core.Bars
import axiom.lite.app.core.Block
import axiom.lite.app.core.Fact
import axiom.lite.app.core.Facts
import axiom.lite.app.core.Field
import axiom.lite.app.core.Group
import axiom.lite.app.core.Home
import axiom.lite.app.core.Live
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Setup
import axiom.lite.app.core.SetupStep
import axiom.lite.app.core.Way
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.delay

/**
 * The few words that are the app's own. Every title, sentence, name, amount and reason comes from the server (first_setup.py there), so a changed text needs no new app.
 */
private object Word {
    const val LATER = "Later"
    const val WATCH = "Nothing yet, only watch"
    const val OTHER_PLACE = "Another place"
    const val MORE = "Fine adjustment"
    const val STRATEGIES = "Tested strategies"
    const val STRATEGIES_SAY = "Each has a style of its own."
    const val TOUCH = "You read it once more, then your finger is the yes."
    const val LOCKED_PAGE = "You type it on a locked page of your own server. It never passes through this app."
    const val ON = "Axiom is on"
    const val ON_SAY = "It works by the rules you chose, and writes to you when something happens. That can take days."
    const val ON_WHAT = "What stands now"
    const val ACCOUNT = "See my account"
    const val MADE_UP = "Made-up numbers"
    const val WHAT = "What they are"
    const val HERE = "Your keys"
}

private const val STRATEGIES = "strategies"

/** On Home, while a setup is open and he went away from it; and the way to begin with real money, for an Axiom that is still tried out. */
@Composable
internal fun SetupWaits(p: Palette, h: Home) {
    val w = h.setup
    if (w != null) {
        Card(p) {
            T("The first setup waits", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("Step ${w.n} of ${w.of}: ${w.title}. ${w.say}", p.mut, Modifier.padding(top = 4.dp, bottom = 12.dp), 14f)
            Press(p, "Go on") { Setup.open(w) }
        }
        Spacer(Modifier.height(12.dp))
    } else if (h.ground) {
        Card(p) {
            T("Testing ground", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("No real money is traded here. Start fresh to begin with real money: empty records, then a setup step by step.", p.mut, Modifier.padding(top = 4.dp, bottom = 12.dp), 14f)
            Press(p, "Start fresh") { Acts.begin(Setup.FRESH) }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** What is on the screen: a step, one thing in it, and a stage (the key is there or not). Another place = the page turns. */
private data class Place(val step: String, val n: Int, val inner: String, val stage: Int) {
    val depth: Int get() = n * 100 + stage * 10 + if (inner.isEmpty()) 0 else inner.count { it == '|' } + 1
}

private fun stage(s: SetupStep): Int = if ((s.step == "key" || s.step == "welcome") && s.f.why.isEmpty()) 1 else 0

/** Over everything, from the first step to "Axiom is on". */
@Composable
internal fun SetupOver(p: Palette, wide: Boolean, inset: PaddingValues, see: (String) -> Unit) {
    val home = Live.home
    LaunchedEffect(home) { if (home != null) Setup.meet(home.setup) }
    LaunchedEffect(Acts.step) { Setup.ended() }
    if (!Setup.open) return
    val view = LocalView.current
    var inner by rememberSaveable(Setup.at) { mutableStateOf("") }      // choose: "strategies|strategy.A" is a thing inside the strategies
    val now = Setup.now
    val waits = now != null && (now.f.why.isNotEmpty() || now.ways.any { !it.done })
    LaunchedEffect(Setup.at, waits) {      // what is done elsewhere (the key, a helper, another phone) shows by itself
        while (true) {
            delay(if (waits) 4_000L else 15_000L)
            if (MainActivity.visible && Setup.on == null && Setup.now != null && !Setup.behind && Acts.step == Acts.Step.REST) Setup.again()
        }
    }
    fun back() {
        if (inner.isNotEmpty()) inner = inner.substringBeforeLast('|', "")
        else if (Setup.on != null) Setup.finish()
        else if (now != null && now.back.isNotEmpty()) Setup.go(now.back)
        else Setup.leave()
    }
    BackHandler(enabled = Acts.step == Acts.Step.REST) { back() }

    Box(Modifier.fillMaxSize().background(p.bg).clickable(interactionSource = null, indication = null) { }.imePadding()) {
        val on = Setup.on
        if (on != null) {
            LaunchedEffect(Unit) { Knock.yes(view) }
            Frame(
                p, wide, inset, true, { SignArt(p, 128, rings = true) }, Word.ON, Word.ON_SAY,
                { if (on.isNotEmpty()) Questions(p, listOf(Word.ON_WHAT to on)) },
            ) { Big(p, Word.ACCOUNT) { Setup.finish() } }
        } else if (now == null) {
            Column(Modifier.align(Alignment.Center).widthIn(max = 370.dp).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Plumb(p, 72, busy = Setup.trouble.isEmpty())
                if (Setup.trouble.isNotEmpty()) {
                    T(Setup.trouble, p.mut, Modifier.padding(top = 18.dp, bottom = 18.dp), 15f, align = TextAlign.Center)
                    Big(p, "Try again") { Setup.go(home?.setup?.step ?: "welcome") }
                }
            }
        } else {
            val place = Place(now.step, now.n, inner, stage(now))
            val far = with(LocalDensity.current) { 34.dp.roundToPx() }
            AnimatedContent(
                place, Modifier.fillMaxSize(),
                transitionSpec = {
                    val deeper = targetState.depth >= initialState.depth
                    (fadeIn(tween(300, 60)) + slideInHorizontally(tween(460, easing = GLIDE)) { if (deeper) far else -far }) togetherWith
                        (fadeOut(tween(110)) + slideOutHorizontally(tween(260, easing = GLIDE)) { if (deeper) -far else far }) using null
                },
                label = "step",
            ) { at ->
                val held = remember { arrayOf(now) }      // the page that leaves stays as it was
                if (at == place) held[0] = now
                StepPage(p, wide, inset, held[0], at.inner, { inner = it }, see)
            }
        }
        if (on == null) Top(p, inset, now, inner.isNotEmpty() || now?.back.orEmpty().isNotEmpty()) { back() }
    }
}

private val GLIDE = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)

/** Back, how far he is, and the way out: nothing is lost by it. */
@Composable
private fun Top(p: Palette, inset: PaddingValues, s: SetupStep?, back: Boolean, go: () -> Unit) {
    val view = LocalView.current
    Box(Modifier.fillMaxWidth().padding(top = inset.calculateTopPadding() + 6.dp).height(48.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
        if (back) {
            Box(
                Modifier.align(Alignment.CenterStart).size(48.dp).clip(CircleShape).clickable {
                    Knock.tap(view)
                    go()
                }.semantics { contentDescription = "Back" },
                contentAlignment = Alignment.Center,
            ) { T("\u2039", p.ink, Modifier.padding(bottom = 4.dp), 34f, height = 1f) }
        }
        if (s != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Dots(p, s.names, s.n)
                if (Setup.sample) T(Word.MADE_UP, p.mut, size = 12f, height = 1.2f)
            }
        }
        Box(
            Modifier.align(Alignment.CenterEnd).height(48.dp).clip(CircleShape).clickable {
                Knock.tap(view)
                Setup.leave()
            }.padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) { T(if (Setup.sample) "Close" else Word.LATER, p.mut, size = 15f, weight = FontWeight.Medium) }
    }
}

/**
 * The frame of every step. Folded: picture, title, one sentence, what he does, and the button always in sight. Unfolded: the thought on the left, what he does on the right, and the
 * fold between them stays empty. [middle]: one thought alone, in the middle of both.
 */
@Composable
private fun Frame(
    p: Palette, wide: Boolean, inset: PaddingValues, middle: Boolean, art: (@Composable () -> Unit)?, title: String, say: String, acts: @Composable () -> Unit, foot: @Composable () -> Unit,
) {
    val top = inset.calculateTopPadding() + 58.dp
    val bottom = inset.calculateBottomPadding() + if (wide) 28.dp else 14.dp
    if (wide && !middle) {
        Row(Modifier.fillMaxSize().padding(top = top, bottom = bottom)) {
            Tall(Modifier.weight(1f).fillMaxHeight(), 34.dp, 32.dp, Arrangement.Center) {
                Box(Modifier.fillMaxWidth().padding(bottom = 30.dp), contentAlignment = Alignment.BottomStart) { if (art != null) art() else Plumb(p, 64) }
                Words(p, title, say, 36f, false)
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 30.dp), verticalArrangement = Arrangement.Center) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { acts() }
                Column(Modifier.fillMaxWidth().padding(top = 18.dp)) { foot() }
            }
        }
        return
    }
    val most = if (wide) 418.dp else Dp.Infinity
    Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom), horizontalAlignment = Alignment.CenterHorizontally) {
        Tall(Modifier.weight(1f).widthIn(max = most).fillMaxWidth(), 24.dp, 24.dp, Arrangement.Top) {
            if (art != null) {      // the picture stands in the middle of what is left over
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { art() }
                Spacer(Modifier.weight(1f))
            }
            Words(p, title, say, 33f, middle)
            Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp)) { acts() }
        }
        Column(Modifier.widthIn(max = most).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 10.dp)) { foot() }
    }
}

/** A column as high as its room, and longer when it must be: then it scrolls. */
@Composable
private fun Tall(modifier: Modifier, start: Dp, end: Dp, how: Arrangement.Vertical, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier) {
        val least = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = least).padding(start = start, end = end), verticalArrangement = how, content = content)
    }
}

@Composable
private fun Words(p: Palette, title: String, say: String, size: Float, middle: Boolean) {
    val how = if (middle) TextAlign.Center else TextAlign.Start
    T(title, p.ink, Modifier.fillMaxWidth(), size, FontWeight.SemiBold, how, tight = -0.032f, height = 1.12f)
    if (say.isNotEmpty()) T(say, p.mut, Modifier.fillMaxWidth().padding(top = 12.dp), 17f, align = how, height = 1.42f)
}

/** The one button of a step. */
@Composable
private fun Big(p: Palette, text: String, quiet: Boolean = false, busy: Boolean = false, go: () -> Unit) {
    val view = LocalView.current
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val k by animateFloatAsState(if (down && moves) 0.97f else 1f, Springs.snap(), label = "press")
    Box(
        Modifier.fillMaxWidth().graphicsLayer {
            scaleX = k
            scaleY = k
        }.heightIn(min = if (quiet) 46.dp else 56.dp).pill(if (quiet) Color.Transparent else p.acc, 18.dp).clickable(interactionSource = touch, indication = null, enabled = !busy, role = Role.Button) {
            Knock.tap(view)
            go()
        }.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(if (busy) "One moment" else text, if (quiet) p.acc else p.accInk, size = if (quiet) 16f else 17f, weight = if (quiet) FontWeight.Medium else FontWeight.SemiBold, align = TextAlign.Center)
    }
}

// ================================================================================================ the steps
private val SUM = Regex("^[\u2212-]?([0-9,]+(?:\\.[0-9]+)?) ([A-Z]{3,5})$")

/** "1,234.50 USDT" as a number and its unit; null when it is no such thing. */
private fun sum(t: String): Pair<Double, String>? {
    val m = SUM.find(t.trim()) ?: return null
    val v = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
    return v to m.groupValues[2]
}

private fun zone(id: String?): ZoneId? = if (id == null) null else runCatching { ZoneId.of(id) }.getOrNull()

/** One step: which picture belongs to it, and what of its data the picture has already said. A step this app does not know is shown all the same, without a picture. */
@Composable
private fun StepPage(p: Palette, wide: Boolean, inset: PaddingValues, s: SetupStep, inner: String, to: (String) -> Unit, see: (String) -> Unit) {
    val put: (String, String) -> Unit = { k, v -> Setup.set(k, v) }
    if (inner == STRATEGIES) {
        Frame(p, wide, inset, false, null, Word.STRATEGIES, Word.STRATEGIES_SAY, { Things(p, s.groups.filter { it.id.startsWith("strategy.") }, put) { to("$STRATEGIES|$it") } }) { Big(p, "Done") { to("") } }
        return
    }
    val thing = if (inner.isEmpty()) null else s.groups.firstOrNull { it.id == inner.substringAfterLast('|') }
    if (thing != null) {
        Thing(p, wide, inset, s, thing, put) { to(inner.substringBeforeLast('|', "")) }
        return
    }

    val first = s.f.picture.firstOrNull { it.drawing is Facts }
    val facts = (first?.drawing as? Facts)?.rows.orEmpty()
    var picture = s.f.picture      // what the picture above has not said already
    var title = s.f.title
    var say = s.say
    var art: (@Composable () -> Unit)? = null
    var middle = false
    var note = ""
    val door = s.ways.firstOrNull { !it.done } ?: s.ways.firstOrNull()

    when (s.step) {
        "welcome" -> {
            middle = true
            art = { SignArt(p, 148) }
            if (first != null && s.f.why.isNotEmpty()) {      // the agent's test still works with real money: that comes first
                title = first.title.ifEmpty { title }
                say = first.say.ifEmpty { say }
                picture = emptyList()
                val m = facts.firstOrNull()
                if (m != null) art = {
                    RingArt(p, 0.62f, "${m.name}: ${m.words}") {
                        T(m.name, p.mut, size = 15f, align = TextAlign.Center)
                        Amount(p, m.words)
                        if (m.under.isNotEmpty()) T(m.under, p.mut, size = 14f, align = TextAlign.Center)
                    }
                }
            }
        }
        "key" -> {
            val money = facts.mapNotNull { r -> sum(r.words)?.let { r.name to it } }
            if (s.f.why.isNotEmpty() || money.isEmpty()) {
                art = { LinkArt(p) }
            } else {      // the key is there: this is what Axiom sees
                val name = facts.firstOrNull { sum(it.words) == null }
                picture = picture.filter { it !== first }
                if (name != null && name.under.isNotEmpty()) say = name.under.replaceFirstChar { it.uppercase() } + "."
                art = { StackArt(p, name?.words ?: "Your account", num(money.sumOf { it.second.first }, 0), money[0].second.second, money.map { it.first to it.second.first.toFloat() }) }
            }
        }
        "time" -> {
            middle = true
            val z = zone(s.own["time.zone"])
            picture = picture.filter { it !== first }
            art = { ClockArt(p, z) }
        }
        "money" -> {
            val b = s.f.picture.firstOrNull { it.drawing is Bars }
            val rows = (b?.drawing as? Bars)?.rows.orEmpty()
            val all = rows.sumOf { it.value }
            if (b != null && rows.size >= 2 && all > 0) {
                val used = rows[0].value
                picture = picture.filter { it !== b }
                note = b.say
                val unit = sum(rows[0].words)?.second.orEmpty()
                art = {
                    RingArt(p, (used / all).toFloat(), b.lead) {
                        T(num(used, 0), p.ink, size = if (used >= 100_000) 38f else 50f, weight = FontWeight.SemiBold, lines = 1, tight = -0.045f, height = 1.1f)
                        T("of ${num(all, 0)} $unit", p.mut, size = 15f, lines = 1)
                    }
                }
            }
        }
        "limits" -> {
            val deep = s.own["limits.all"]?.toFloatOrNull() ?: 10f
            art = { FallArt(p, deep) }
        }
        "agent" -> art = { TalkArt(p) }
        "phone" -> art = { NoteArt(p) }
    }

    Frame(p, wide, inset, middle, art, title, say, {
        Column(Modifier.animateContentSize(tween(220))) {
            if (s.step == "time") Where(p, s, put)
            else if (s.groups.isNotEmpty()) Choose(p, s, put, to)
            else s.f.fields.filter { !it.more }.forEach { One(p, it, s, put) }
            if (note.isNotEmpty()) T(note, p.mut, Modifier.padding(top = 2.dp, bottom = 12.dp), 14f)
            picture.forEach { b ->
                val d = b.drawing
                if (d is Answers) Questions(p, d.rows, b.title.ifEmpty { if (s.step == "helpers") Word.WHAT else "" }) else if (d is Facts) FactsCard(p, b, d) else BlockCard(p, b) { }
                Spacer(Modifier.height(12.dp))
            }
            val rest = if (s.step == "key" || s.step == "agent" || s.step == "welcome") emptyList() else s.ways      // (there the door stands at the button)
            if (rest.isNotEmpty()) Ways(p, rest, if (s.step == "helpers") Word.HERE else "") { walk(it, see) }
            Fine(p, s, put)
            val lose = s.f.lose
            if (s.f.loseSay.isNotEmpty() && lose != null) {
                Card(p) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        T("The most it may lose with futures", p.ink, Modifier.weight(1f).padding(end = 12.dp), 15f, FontWeight.Medium)
                        T("about ${num(lose, if (lose < 100) 2 else 0)} ${s.f.loseUnit}", p.down, size = 16f, weight = FontWeight.SemiBold)
                    }
                    T(s.f.loseSay, p.mut, Modifier.padding(top = 4.dp), 14f)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }) { Foot(p, s, door, see) }
}

@Composable
private fun Amount(p: Palette, words: String) {
    val v = sum(words)
    Row(verticalAlignment = Alignment.Bottom) {
        T(if (v == null) words else num(v.first, if (v.first % 1.0 == 0.0) 0 else 2), p.ink, size = if (v == null) 24f else 42f, weight = FontWeight.SemiBold, lines = 1, tight = -0.04f, height = 1.15f)
        if (v != null) T(v.second, p.mut, Modifier.padding(start = 6.dp, bottom = 7.dp), 15f, FontWeight.Medium)
    }
}

/** Why it cannot go on, or the way on. */
@Composable
private fun Foot(p: Palette, s: SetupStep, door: Way?, see: (String) -> Unit) {
    if (Setup.trouble.isNotEmpty()) T(Setup.trouble, p.down, Modifier.fillMaxWidth().padding(bottom = 10.dp), 15f, align = TextAlign.Center)
    if (s.f.why.isNotEmpty()) {
        T(s.f.why, p.ink, Modifier.fillMaxWidth().padding(bottom = 12.dp), 15f, align = TextAlign.Center)
        val there = if (s.step == "summary") s.names.firstOrNull { "\u201c${it.second}\u201d" in s.f.why } else null
        if (there != null) {
            Big(p, "Go to that step") { Setup.go(there.first) }
        } else if (door != null && (s.step == "key" || s.step == "welcome")) {
            Big(p, door.words) { walk(door, see) }
            if (s.step == "key") T(listOf(door.under, Word.LOCKED_PAGE).filter { it.isNotEmpty() }.joinToString("\n"), p.mut, Modifier.fillMaxWidth().padding(top = 10.dp), 14f, align = TextAlign.Center)
            else Big(p, "Come back later", quiet = true) { Setup.leave() }
        }
        return
    }
    if (s.f.ask == Setup.START) {      // the only yes that lets it trade
        val view = LocalView.current
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(104.dp).clip(CircleShape).background(p.accSoft).clickable(role = Role.Button) {
                    Knock.tap(view)
                    if (Setup.sample) Setup.begun() else if (!Setup.behind) Acts.begin(s.f.ask)
                }.semantics { contentDescription = s.f.yes },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(84.dp).clip(CircleShape).background(p.acc), contentAlignment = Alignment.Center) { Finger(p.accInk, 46) } }
            T(s.f.yes, p.ink, Modifier.padding(top = 8.dp), 19f, FontWeight.SemiBold)
            T(Word.TOUCH, p.mut, size = 14f, align = TextAlign.Center)
        }
        return
    }
    val nothing = s.groups.isNotEmpty() && s.groups.none { it.on }
    Big(p, if (nothing) Word.WATCH else s.f.yes, busy = Setup.keeping) { Setup.next() }
    if (door != null && (s.step == "key" || s.step == "agent")) Big(p, door.words, quiet = true) { walk(door, see) }
}

/** What is done elsewhere. The page for keys opens in the browser, by his finger and for one use; a page of the app lies over the setup, and back leads here again. */
private fun walk(w: Way, see: (String) -> Unit) {
    if (Setup.sample) Setup.pretended()
    else if (w.go != "keys" && Pages.sections.orEmpty().any { x -> x.pages.any { it.first == w.go } }) see(w.go)
    else Acts.begin(listOf("screen", "open", w.go.ifEmpty { "keys" }))
}

// ================================================================================================ choices
/** Where he is: the phone has said it already, so mostly one touch on the button is all. */
@Composable
private fun Where(p: Palette, s: SetupStep, put: (String, String) -> Unit) {
    val q = s.f.fields.firstOrNull() ?: return
    var open by rememberSaveable { mutableStateOf(false) }
    val z = zone(q.value)
    val view = LocalView.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (z != null) T(LocalTime.now(z).format(CLOCK), p.ink, size = 44f, weight = FontWeight.SemiBold, tight = -0.04f, height = 1.1f)
        T(q.value.substringAfterLast('/').replace('_', ' '), p.ink, Modifier.padding(top = 2.dp), 17f, FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        if (!open) {
            Big(p, Word.OTHER_PLACE, quiet = true) { open = true }
        } else {
            q.options.chunked(2).forEach { two ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    two.forEach { o ->
                        Box(
                            Modifier.weight(1f).heightIn(min = 48.dp).pill(if (o.value == q.value) p.accSoft else p.card, 14.dp).clickable(role = Role.RadioButton) {
                                Knock.tap(view)
                                put(q.key, o.value)
                            },
                            contentAlignment = Alignment.Center,
                        ) { T(o.name, p.ink, size = 15f, weight = FontWeight.Medium, lines = 1) }
                    }
                    if (two.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Typed(p, if (q.options.any { it.value == q.value }) "" else q.value, q.say, false) { put(q.key, it) }
        }
    }
}

/** One question. Few short answers stand beside each other; longer ones under each other. */
@Composable
private fun One(p: Palette, q: Field, s: SetupStep, put: (String, String) -> Unit) {
    if (q.kind == "slide") {
        val ring = q.key == "money.share"      // (the picture above shows this number already)
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            if (!ring) T(q.name, p.ink, size = 16f, weight = FontWeight.Medium)
            Slide(p, q, big = !ring, behind = Setup.behind, put = put)
            val few = if (ring) listOf(10.0, 25.0, 50.0, 100.0).filter { it in q.stops } else emptyList()
            if (few.size > 1) {
                val at = few.indexOf(q.value.toDoubleOrNull() ?: 0.0)
                Choice(p, few.map { v -> q.options.firstOrNull { it.value.toDoubleOrNull() == v }?.name?.substringBefore(' ') ?: "${num(v, 0)}%" }, at) { put(q.key, num(few[it], 0)) }
            }
            if (q.say.isNotEmpty()) T(q.say, p.mut, Modifier.padding(top = 8.dp), 14f)
        }
    } else if (q.kind == "text") {
        T(q.name, p.ink, Modifier.padding(bottom = 6.dp), 16f, FontWeight.Medium)
        Typed(p, q.value, q.say, false) { put(q.key, it) }
        Spacer(Modifier.height(12.dp))
    } else if (q.options.map { it.value } == listOf("keep", "leave")) {
        Card(p) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    T(q.name, p.ink, size = 15f)
                    if (q.say.isNotEmpty()) T(q.say, p.mut, Modifier.padding(top = 2.dp), 13f)
                }
                Switch(p, q.value == "keep", "Keep it") { put(q.key, if (it) "keep" else "leave") }
            }
        }
        Spacer(Modifier.height(8.dp))
    } else if (q.options.size in 2..3 && q.options.all { it.name.length <= 10 }) {
        val i = q.options.indexOfFirst { it.value == q.value }
        val under = q.options.getOrNull(i)?.under.orEmpty()
        Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            if (s.f.fields.count { !it.more } > 1) T(q.name, p.ink, Modifier.padding(bottom = 8.dp), 16f, FontWeight.Medium)
            Choice(p, q.options.map { it.name }, i.coerceAtLeast(0)) { put(q.key, q.options[it].value) }
            if (under.isNotEmpty()) T(under, p.mut, Modifier.padding(top = 8.dp), 14f)
        }
    } else {
        Fold(p, q, put)
    }
}

/** A row that names what is chosen; a touch shows the others. */
@Composable
private fun Fold(p: Palette, q: Field, put: (String, String) -> Unit) {
    var open by rememberSaveable(q.key) { mutableStateOf(false) }
    val view = LocalView.current
    val now = q.options.firstOrNull { it.value == q.value }
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) {
        Column(
            Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) {
                Knock.tap(view)
                open = !open
            }.heightIn(min = 56.dp).padding(vertical = 10.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            T(q.name, p.mut, size = 14f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(now?.name ?: q.value, p.ink, Modifier.weight(1f), 16f, FontWeight.Medium)
                T(if (open) "Close" else "Change", p.acc, size = 14f, weight = FontWeight.Medium)
            }
        }
        if (open) {
            q.options.forEach { o ->
                Thin(p)
                Row(
                    Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, role = Role.RadioButton) {
                        Knock.tap(view)
                        put(q.key, o.value)
                        open = false
                    }.heightIn(min = 52.dp).padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(o.name, p.ink, size = 16f, weight = FontWeight.Medium)
                        if (o.under.isNotEmpty()) T(o.under, p.mut, size = 14f)
                    }
                    if (o.value == q.value) T("\u2713", p.acc, size = 17f, weight = FontWeight.SemiBold)
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Thin(p: Palette) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}

@Composable
private fun Fine(p: Palette, s: SetupStep, put: (String, String) -> Unit) {
    val more = s.f.fields.filter { it.more && it.group.isEmpty() }
    if (more.isEmpty()) return
    var open by rememberSaveable(s.step) { mutableStateOf(false) }
    Big(p, if (open) "Less" else if (s.step == "limits") Word.MORE else "More", quiet = true) { open = !open }
    if (open) more.forEach { One(p, it, s, put) }
}

/** A switch as every phone has it. */
@Composable
private fun Switch(p: Palette, on: Boolean, name: String, can: Boolean = true, flip: (Boolean) -> Unit) {
    val view = LocalView.current
    val x by animateFloatAsState(if (on) 1f else 0f, Springs.snap(), label = "switch")
    Box(
        Modifier.size(56.dp, 48.dp).clickable(interactionSource = null, indication = null, enabled = can, role = Role.Switch) {
            Knock.tap(view)
            flip(!on)
        }.semantics {
            contentDescription = name
            stateDescription = if (on) "on" else "off"
        },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Canvas(Modifier.size(52.dp, 32.dp).graphicsLayer { alpha = if (can) 1f else 0.4f }) {
            val r = size.height / 2
            drawRoundRect(p.line, size = size, cornerRadius = CornerRadius(r))
            drawRoundRect(p.acc, size = size, cornerRadius = CornerRadius(r), alpha = x.coerceIn(0f, 1f))
            drawCircle(Color.White, 13.dp.toPx(), Offset(r + (size.width - 2 * r) * x, r))
        }
    }
}

// ================================================================================================ what to switch on
@Composable
private fun Choose(p: Palette, s: SetupStep, put: (String, String) -> Unit, to: (String) -> Unit) {
    val strategies = s.groups.filter { it.id.startsWith("strategy.") }
    val others = s.groups.filter { !it.id.startsWith("strategy.") }
    val more = others.filter { it.more }
    Things(p, others.filter { !it.more }, put, to)
    if (strategies.isEmpty() && more.isEmpty()) return
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) {
        if (strategies.isNotEmpty()) {
            val on = strategies.filter { it.on }
            ThingRow(p, "strategy", Word.STRATEGIES, if (on.isEmpty()) "${strategies.size} of them. ${Word.STRATEGIES_SAY}" else on.joinToString(", ") { it.name }, on.isNotEmpty(), { to(STRATEGIES) }) {
                T("\u203a", p.mut, size = 24f, height = 1f)
            }
        }
        more.forEachIndexed { i, g -> Switched(p, g, i > 0 || strategies.isNotEmpty(), put, to) }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Things(p: Palette, all: List<Group>, put: (String, String) -> Unit, to: (String) -> Unit) {
    if (all.isEmpty()) return
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) { all.forEachIndexed { i, g -> Switched(p, g, i > 0, put, to) } }
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun Switched(p: Palette, g: Group, above: Boolean, put: (String, String) -> Unit, to: (String) -> Unit) {
    if (above) Thin(p)
    val now = g.facts.firstOrNull()
    val say = if (g.on && now != null) "${now.name}: ${now.words}" else g.say.substringBefore(". ").trimEnd('.')
    ThingRow(p, g.id, g.name, say, g.on, { to(g.id) }) {
        Switch(p, g.on, g.name, g.why.isEmpty()) {
            put(g.id, if (it) "on" else "off")
            if (it) to(g.id)      // switched on: what it works with is seen at once
        }
    }
}

@Composable
private fun ThingRow(p: Palette, id: String, name: String, say: String, on: Boolean, go: () -> Unit, end: @Composable () -> Unit) {
    val view = LocalView.current
    Row(
        Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) {
            Knock.tap(view)
            go()
        }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ThingSign(p, id, on)
        Column(Modifier.weight(1f)) {
            T(name, p.ink, size = 16f, weight = FontWeight.Medium)
            T(say, p.mut, size = 14f, height = 1.35f)
        }
        end()
    }
}

/** One thing, on a page of its own: what it does, what it can cost, with how much, and its switch. */
@Composable
private fun Thing(p: Palette, wide: Boolean, inset: PaddingValues, s: SetupStep, g: Group, put: (String, String) -> Unit, back: () -> Unit) {
    Frame(p, wide, inset, false, { ThingArt(p, g.id) }, g.name, g.say, {
        Column(Modifier.animateContentSize(tween(220))) {
            s.f.fields.filter { it.group == g.id && it.key != g.id }.forEach { One(p, it, s, put) }
            if (g.facts.isNotEmpty()) {
                Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) { g.facts.forEachIndexed { i, f -> FactRow(p, f, i > 0) } }
                Spacer(Modifier.height(12.dp))
            }
        }
    }) {
        val no = g.why.ifEmpty { if (g.on) s.f.why else "" }.ifEmpty { Setup.trouble }
        if (no.isNotEmpty()) T(no, p.ink, Modifier.fillMaxWidth().padding(bottom = 10.dp), 15f, align = TextAlign.Center)
        if (g.on) {
            Big(p, "Done") { back() }
            Big(p, "Switch it off", quiet = true) { put(g.id, "off") }
        } else if (g.why.isEmpty()) {
            Big(p, "Switch it on", busy = Setup.behind) { put(g.id, "on") }
        } else {
            Big(p, "Back", quiet = true) { back() }
        }
    }
}

// ================================================================================================ rows
@Composable
private fun FactRow(p: Palette, f: Fact, above: Boolean) {
    if (above) Thin(p)
    val c = if (f.tone == "up") p.up else if (f.tone == "down") p.down else p.ink
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        if (f.words.length <= 18 && (f.name.length + f.words.length) * LocalDensity.current.fontScale <= 27) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                T(f.name, p.ink, Modifier.weight(1f), 16f, FontWeight.Medium)
                T(f.words, c, size = 16f, weight = FontWeight.Medium)
            }
        } else {
            T(f.name, p.mut, size = 14f)
            T(f.words, c, size = 16f, weight = FontWeight.Medium)
        }
        if (f.under.isNotEmpty()) T(f.under, p.mut, Modifier.padding(top = 2.dp), 14f, height = 1.35f)
    }
}

@Composable
private fun FactsCard(p: Palette, b: Block, d: Facts) {
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) {
        if (b.title.isNotEmpty()) T(b.title, p.ink, Modifier.padding(top = 10.dp), 16f, FontWeight.SemiBold)
        d.rows.forEachIndexed { i, f -> FactRow(p, f, i > 0) }
    }
    if (b.say.isNotEmpty()) T(b.say, p.mut, Modifier.padding(top = 10.dp), 14f)
}

/** Questions; a touch shows the answer. So the page stays calm, and nothing is left out. */
@Composable
private fun Questions(p: Palette, rows: List<Pair<String, String>>, title: String = "") {
    val view = LocalView.current
    var open by rememberSaveable(rows.firstOrNull()?.first) { mutableIntStateOf(-1) }
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) {
        if (title.isNotEmpty()) T(title, p.mut, Modifier.padding(top = 10.dp), 14f)
        rows.forEachIndexed { i, (q, x) ->
            if (i > 0) Thin(p)
            Column(
                Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) {
                    Knock.tap(view)
                    open = if (open == i) -1 else i
                }.heightIn(min = 52.dp).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(q, p.ink, Modifier.weight(1f), 16f, FontWeight.Medium)
                    T("\u203a", p.mut, Modifier.padding(start = 10.dp).graphicsLayer { rotationZ = if (open == i) 90f else 0f }, 22f, height = 1f)
                }
                if (open == i) T(x, p.mut, Modifier.padding(top = 6.dp), 15f)
            }
        }
    }
}

@Composable
private fun Ways(p: Palette, all: List<Way>, title: String = "", go: (Way) -> Unit) {
    val view = LocalView.current
    Card(p, pad = PaddingValues(horizontal = 18.dp, vertical = 5.dp)) {
        if (title.isNotEmpty()) T(title, p.mut, Modifier.padding(top = 10.dp), 14f)
        all.forEachIndexed { i, w ->
            if (i > 0) Thin(p)
            Row(
                Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, enabled = !w.done) {
                    Knock.tap(view)
                    go(w)
                }.heightIn(min = 60.dp).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    T(w.words, p.ink, size = 16f, weight = FontWeight.Medium)
                    if (w.under.isNotEmpty()) T(w.under, p.mut, size = 14f, height = 1.35f)
                }
                T(if (w.done) "\u2713" else "Set up", if (w.done) p.up else p.acc, size = if (w.done) 18f else 15f, weight = FontWeight.SemiBold)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}
