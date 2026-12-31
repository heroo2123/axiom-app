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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import axiom.lite.app.core.Guide
import axiom.lite.app.core.Home
import axiom.lite.app.core.Lines
import axiom.lite.app.core.Live
import axiom.lite.app.core.Page
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Setup
import axiom.lite.app.core.Store
import axiom.lite.app.core.Walk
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
    const val WATCH = "Go on without any"
    const val OTHER_PLACE = "Another place"
    const val MORE = "Fine adjustment"
    const val STRATEGIES = "Tested strategies"
    const val STRATEGIES_SAY = "Each has a style of its own."
    const val TOUCH = "You read it once more, then you confirm with your finger."
    const val LOCKED_PAGE = "That page is on your own server. A key never passes through this app."
    const val ON = "Axiom is on"
    const val ON_SAY = "It works by the rules you chose, and writes to you when something happens. That can take days."
    const val ON_CALM = "It only watches for now: your account is shown, and nothing is traded."
    const val ON_MORE = "Guided start, in the menu, leads you through all of it whenever you want."
    const val ON_WHAT = "What stands now"
    const val ACCOUNT = "See my account"
    const val WHAT = "What they are"
    const val HERE = "Your keys"
}

private const val STRATEGIES = "strategies"

/** On Home, while a setup is open and he went away from it; and the way to begin with real money, for an Axiom that is still tried out. */
@Composable
internal fun SetupWaits(p: Palette, h: Home) {
    val w = h.setup
    if (w != null) {
        Sheet(p) {
            CardTitle(p, "The first setup waits")
            Tx(Ty.TEXT, "Step ${w.n} of ${w.of}: ${w.title}${if (w.title.endsWith("?")) "" else "."} ${w.say}", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
            Press(p, "Go on") { Setup.open(w) }
        }
        Spacer(Modifier.height(Std.GAP))
    } else if (h.ground) {
        Sheet(p) {
            CardTitle(p, "Testing ground")
            Tx(Ty.TEXT, "No real money is traded here. Start fresh to begin with real money: empty records, then a setup step by step.", p.mut, Modifier.padding(top = 2.dp, bottom = Std.TITLE))
            Press(p, "Start fresh", quiet = true) { Acts.begin(Setup.FRESH) }
        }
        Spacer(Modifier.height(Std.GAP))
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

    Box(Modifier.fillMaxSize().background(p.bg).ground().imePadding()) {
        val on = Setup.on
        if (on != null) {
            LaunchedEffect(Unit) { Knock.yes(view) }
            Frame(
                p, wide, inset, true, { SignArt(p, 128, rings = true) }, Word.ON, "${if (Setup.calm) Word.ON_CALM else Word.ON_SAY} ${Word.ON_MORE}",
                { if (on.isNotEmpty()) Questions(p, listOf(Word.ON_WHAT to on)) },
            ) { Big(p, Word.ACCOUNT) { Setup.finish() } }
        } else if (now == null) {
            Column(Modifier.align(Alignment.Center).widthIn(max = 370.dp).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Plumb(p, 72, busy = Setup.trouble.isEmpty())
                if (Setup.trouble.isNotEmpty()) {
                    Tx(Ty.TEXT, Setup.trouble, p.mut, Modifier.padding(vertical = Std.INNER), TextAlign.Center)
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
                    (fadeIn(tween(200, 50)) + slideInHorizontally(tween(250, easing = GLIDE)) { if (deeper) far else -far }) togetherWith
                        (fadeOut(tween(90)) + slideOutHorizontally(tween(200, easing = GLIDE)) { if (deeper) -far else far }) using null
                },
                label = "step",
            ) { at ->
                val held = remember { arrayOf(now) }      // the page that leaves stays as it was
                if (at == place) held[0] = now
                StepPage(p, wide, inset, held[0], at.inner, { inner = it }, see)
            }
        }
        if (on == null) Top(p, inset, now?.names.orEmpty(), now?.n ?: 1, Setup.sample, if (Setup.sample) "Close" else Word.LATER, inner.isNotEmpty() || now?.back.orEmpty().isNotEmpty(), { Setup.leave() }) { back() }
    }
}

private val GLIDE = CubicBezierEasing(0.2f, 0.9f, 0.25f, 1f)

/** Back, how far he is, and the way out: nothing is lost by it. */
@Composable
private fun Top(p: Palette, inset: PaddingValues, names: List<Triple<String, String, String>>, n: Int, made: Boolean, out: String, back: Boolean, leave: () -> Unit, go: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(p.bg).padding(top = inset.calculateTopPadding()).height(Std.HEAD), contentAlignment = Alignment.Center) {
        if (back) {
            Box(Modifier.align(Alignment.CenterStart).offset(x = 1.dp).size(Std.TOUCH).touch(p, "Back", round = 24.dp, go = go), contentAlignment = Alignment.Center) { SignOf("back", p.ink) }
        }
        if (names.isNotEmpty()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (made) Mark(p)
                Dots(p, names, n)
            }
        }
        Box(Modifier.align(Alignment.CenterEnd).height(Std.TOUCH).touch(p, round = 24.dp, go = leave).padding(horizontal = Std.PAGE), contentAlignment = Alignment.Center) {
            Tx(Ty.ROW, out, p.mut)
        }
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
    val top = inset.calculateTopPadding() + Std.HEAD
    val bottom = inset.calculateBottomPadding() + Std.PAGE
    if (wide && !middle) {
        Row(Modifier.fillMaxSize().padding(top = top, bottom = bottom)) {
            Tall(Modifier.weight(1f).fillMaxHeight(), Std.PAGE, Std.PAGE / 2, Arrangement.Center) {
                Box(Modifier.fillMaxWidth().padding(bottom = 24.dp), contentAlignment = Alignment.Center) { if (art != null) art() else Plumb(p, 64) }
                Words(p, title, say)
            }
            Column(Modifier.weight(1f).fillMaxHeight().padding(start = Std.PAGE / 2, end = Std.PAGE), verticalArrangement = Arrangement.Center) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { acts() }
                Column(Modifier.fillMaxWidth().padding(top = Std.GAP)) { foot() }
            }
        }
        return
    }
    val most = if (wide) 420.dp else Dp.Infinity
    Column(Modifier.fillMaxSize().padding(top = top, bottom = bottom), horizontalAlignment = Alignment.CenterHorizontally) {
        Tall(Modifier.weight(1f).widthIn(max = most).fillMaxWidth(), Std.PAGE, Std.PAGE, Arrangement.Top) {
            if (art != null) {      // the picture stands in the middle of what is left over
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().padding(vertical = Std.GAP), contentAlignment = Alignment.Center) { art() }
                Spacer(Modifier.weight(1f))
            }
            Words(p, title, say)
            Column(Modifier.fillMaxWidth().padding(top = Std.INNER)) { acts() }
        }
        Column(Modifier.widthIn(max = most).fillMaxWidth().padding(start = Std.PAGE, end = Std.PAGE, top = Std.GAP)) { foot() }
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

/** What a step is about: in the middle, as on every page that asks one thing. */
@Composable
private fun Words(p: Palette, title: String, say: String) {
    Tx(Ty.LARGE, title, p.ink, Modifier.fillMaxWidth(), TextAlign.Center)
    if (say.isNotEmpty()) Tx(Ty.BODY, say, p.mut, Modifier.fillMaxWidth().padding(top = 8.dp), TextAlign.Center)
}

/** The one button of a step; [quiet]: another way, in words only. */
@Composable
private fun Big(p: Palette, text: String, quiet: Boolean = false, busy: Boolean = false, go: () -> Unit) {
    if (!quiet) return Press(p, if (busy) "One moment" else text, on = !busy, quiet = busy, go = go)
    Box(Modifier.fillMaxWidth().heightIn(min = Std.TOUCH).touch(p, on = !busy, go = go).padding(horizontal = Std.PAGE), contentAlignment = Alignment.Center) { Tx(Ty.ROW, text, p.acc, align = TextAlign.Center) }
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
                        Tx(Ty.TEXT, m.name, p.mut, align = TextAlign.Center)
                        Amount(p, m.words)
                        if (m.under.isNotEmpty()) Tx(Ty.NOTE, m.under, p.mut, align = TextAlign.Center)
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
            title = title.replace(Regex("[0-9]{1,2}:[0-9]{2}"), LocalTime.now(z ?: ZoneId.systemDefault()).format(CLOCK))      // asked for the time that the clock shows, not for the one when the step was sent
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
                        Tx(Ty.FIGURE, num(used, 0), p.ink, lines = 1)
                        Tx(Ty.TEXT, "of ${num(all, 0)} $unit", p.mut, lines = 1)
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
            if (note.isNotEmpty()) Tx(Ty.NOTE, note, p.mut, Modifier.fillMaxWidth().padding(bottom = Std.GAP), TextAlign.Center)
            picture.forEach { b ->
                val d = b.drawing
                if (d is Answers) Questions(p, d.rows, b.title.ifEmpty { if (s.step == "helpers") Word.WHAT else "" }) else if (d is Facts) FactsCard(p, b, d) else BlockCard(p, b) { }
                Spacer(Modifier.height(Std.GAP))
            }
            val rest = if (s.step == "key" || s.step == "agent" || s.step == "welcome") emptyList() else s.ways      // (there the door stands at the button)
            if (rest.isNotEmpty()) Ways(p, rest, if (s.step == "helpers") Word.HERE else "") { walk(it, see) }
            Fine(p, s, put)
            val lose = s.f.lose
            if (s.f.loseSay.isNotEmpty() && lose != null) {
                RowCard(p, foot = s.f.loseSay) { RowOf(p, "The most it may lose with futures", value = "About ${num(lose, if (lose < 100) 2 else 0)} ${s.f.loseUnit}", c = p.down) }
                Spacer(Modifier.height(Std.GAP))
            }
        }
    }) { Foot(p, s, door, see) }
}

@Composable
private fun Amount(p: Palette, words: String) {
    val v = sum(words)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Tx(if (v == null) Ty.LARGE else Ty.FIGURE, if (v == null) words else num(v.first, if (v.first % 1.0 == 0.0) 0 else 2), p.ink, Modifier.alignByBaseline(), lines = 1)
        if (v != null) Tx(Ty.ROW, v.second, p.mut, Modifier.alignByBaseline())
    }
}

/** Why it cannot go on, or the way on. */
@Composable
private fun Foot(p: Palette, s: SetupStep, door: Way?, see: (String) -> Unit) {
    if (Setup.trouble.isNotEmpty()) Tx(Ty.TEXT, Setup.trouble, p.down, Modifier.fillMaxWidth().padding(bottom = Std.GAP), TextAlign.Center)
    if (s.f.why.isNotEmpty()) {
        Tx(Ty.TEXT, s.f.why, p.ink, Modifier.fillMaxWidth().padding(bottom = Std.GAP), TextAlign.Center)
        val there = if (s.step == "summary") s.names.firstOrNull { "\u201c${it.second}\u201d" in s.f.why } else null
        if (there != null) {
            Big(p, "Go to that step") { Setup.go(there.first) }
        } else if (door != null && (s.step == "key" || s.step == "welcome")) {
            Big(p, door.words) { walk(door, see) }
            if (s.step == "key") Tx(Ty.NOTE, listOf(door.under, Word.LOCKED_PAGE).filter { it.isNotEmpty() }.joinToString(" "), p.mut, Modifier.fillMaxWidth().padding(top = Std.GAP), TextAlign.Center)
            else Big(p, "Come back later", quiet = true) { Setup.leave() }
        }
        Skip(p, s)
        return
    }
    if (s.f.ask == Setup.START) {      // the only yes that lets it trade
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(104.dp).clip(CircleShape).background(p.accSoft).touch(p, s.f.yes, round = 52.dp) { if (Setup.sample) Setup.begun() else if (!Setup.behind) Acts.begin(s.f.ask) },
                contentAlignment = Alignment.Center,
            ) { Box(Modifier.size(84.dp).clip(CircleShape).background(p.acc), contentAlignment = Alignment.Center) { Finger(p.accInk, 46) } }
            Tx(Ty.TITLE, s.f.yes, p.ink, Modifier.padding(top = 8.dp))
            Tx(Ty.NOTE, Word.TOUCH, p.mut, align = TextAlign.Center)
        }
        return
    }
    val nothing = s.groups.isNotEmpty() && s.groups.none { it.on }
    Big(p, if (nothing) Word.WATCH else s.f.yes, busy = Setup.keeping) { Setup.next() }
    if (door != null && (s.step == "key" || s.step == "agent")) Big(p, door.words, quiet = true) { walk(door, see) }
    Skip(p, s)
}

/** From the step about money on: nothing of the rest has to be answered. */
@Composable
private fun Skip(p: Palette, s: SetupStep) {
    if (s.skip.isNotEmpty()) Big(p, s.skip, quiet = true, busy = Setup.keeping) { Setup.skip() }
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
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (z != null) Tx(Ty.FIGURE, LocalTime.now(z).format(CLOCK), p.ink)
        Tx(Ty.TITLE, q.value.substringAfterLast('/').replace('_', ' '), p.ink)
        Spacer(Modifier.height(8.dp))
        if (!open) {
            Big(p, Word.OTHER_PLACE, quiet = true) { open = true }
        } else {
            q.options.chunked(2).forEach { two ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    two.forEach { o ->
                        Box(
                            Modifier.weight(1f).heightIn(min = Std.TOUCH).pill(if (o.value == q.value) p.accSoft else p.card, Std.SMALL).touch(p) { put(q.key, o.value) }.semantics {
                                role = Role.RadioButton
                                selected = o.value == q.value
                            },
                            contentAlignment = Alignment.Center,
                        ) { Tx(Ty.ROW, o.name, p.ink, lines = 1) }
                    }
                    if (two.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            Typed(p, if (q.options.any { it.value == q.value }) "" else q.value, q.say, false) { put(q.key, it) }
        }
    }
}

/** One question, in a card. Few short answers stand beside each other; longer ones under each other. */
@Composable
private fun One(p: Palette, q: Field, s: SetupStep, put: (String, String) -> Unit) {
    if (q.options.map { it.value } == listOf("keep", "leave")) {
        Sheet(p) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = Std.GAP)) {
                    Tx(Ty.ROW, q.name, p.ink)
                    if (q.say.isNotEmpty()) Tx(Ty.NOTE, q.say, p.mut)
                }
                Switch(p, q.value == "keep", "Keep it") { put(q.key, if (it) "keep" else "leave") }
            }
        }
        Spacer(Modifier.height(Std.GAP))
        return
    }
    val few = q.options.size in 2..3 && q.options.all { it.name.length <= 10 }
    if (q.kind != "slide" && q.kind != "text" && !few) return Fold(p, q, put)
    val ring = q.key == "money.share"      // (the picture above shows this number already)
    val named = !ring && (q.kind == "slide" || q.kind == "text" || s.f.fields.count { !it.more } > 1)
    var under = q.say
    Sheet(p) {
        if (named) {
            CardTitle(p, q.name)
            Spacer(Modifier.height(Std.GAP))
        }
        if (q.kind == "slide") {
            Slide(p, q, big = !ring, behind = Setup.behind, put = put)
            val some = if (ring) listOf(10.0, 25.0, 50.0, 100.0).filter { it in q.stops } else emptyList()
            if (some.size > 1) {
                val at = some.indexOf(q.value.toDoubleOrNull() ?: 0.0)
                Spacer(Modifier.height(8.dp))
                Choice(p, some.map { v -> q.options.firstOrNull { it.value.toDoubleOrNull() == v }?.name?.substringBefore(' ') ?: "${num(v, 0)}%" }, at) { put(q.key, num(some[it], 0)) }
            }
        } else if (q.kind == "text") {
            Typed(p, q.value, q.say, false) { put(q.key, it) }
            under = ""
        } else {
            val i = q.options.indexOfFirst { it.value == q.value }
            Choice(p, q.options.map { it.name }, i.coerceAtLeast(0)) { put(q.key, q.options[it].value) }
            under = q.options.getOrNull(i)?.under.orEmpty()
        }
        if (under.isNotEmpty()) Tx(Ty.NOTE, under, p.mut, Modifier.padding(top = Std.GAP))
    }
    Spacer(Modifier.height(Std.GAP))
}

/** A row that names what is chosen; a touch shows the others. */
@Composable
private fun Fold(p: Palette, q: Field, put: (String, String) -> Unit) {
    var open by rememberSaveable(q.key) { mutableStateOf(false) }
    val now = q.options.firstOrNull { it.value == q.value }
    RowCard(p) {
        Row(Modifier.fillMaxWidth().touch(p, out = 8.dp) { open = !open }.padding(vertical = Std.ROW_V), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.GAP)) {
            Column(Modifier.weight(1f)) {
                Tx(Ty.NOTE, q.name, p.mut)
                Tx(Ty.ROW, now?.name ?: q.value, p.ink)
            }
            Tx(Ty.ROW, if (open) "Close" else "Change", p.acc)
        }
        if (open) q.options.forEach { o ->
            Rule(p)
            Row(
                Modifier.fillMaxWidth().touch(p, out = 8.dp) {
                    put(q.key, o.value)
                    open = false
                }.semantics {
                    role = Role.RadioButton
                    selected = o.value == q.value
                }.heightIn(min = Std.ROW).padding(vertical = Std.ROW_V),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.GAP),
            ) {
                Column(Modifier.weight(1f)) {
                    Tx(Ty.ROW, o.name, p.ink)
                    if (o.under.isNotEmpty()) Tx(Ty.NOTE, o.under, p.mut)
                }
                if (o.value == q.value) SignOf("ok", p.acc, ink = true)
            }
        }
    }
    Spacer(Modifier.height(Std.GAP))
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
    RowCard(p) {
        if (strategies.isNotEmpty()) {
            val on = strategies.filter { it.on }
            ThingRow(p, "strategy", Word.STRATEGIES, if (on.isEmpty()) "${strategies.size} of them. ${Word.STRATEGIES_SAY}" else on.joinToString(", ") { it.name }, on.isNotEmpty(), { to(STRATEGIES) }) {
                Box(Modifier.size(52.dp, 24.dp), contentAlignment = Alignment.CenterEnd) { Arrow(p) }
            }
        }
        more.forEachIndexed { i, g -> Switched(p, g, i > 0 || strategies.isNotEmpty(), put, to) }
    }
    Spacer(Modifier.height(Std.GAP))
}

@Composable
private fun Things(p: Palette, all: List<Group>, put: (String, String) -> Unit, to: (String) -> Unit) {
    if (all.isEmpty()) return
    RowCard(p) { all.forEachIndexed { i, g -> Switched(p, g, i > 0, put, to) } }
    Spacer(Modifier.height(Std.GAP))
}

@Composable
private fun Switched(p: Palette, g: Group, above: Boolean, put: (String, String) -> Unit, to: (String) -> Unit) {
    if (above) Rule(p, Std.COIN + Std.SIGN_GAP)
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
    Row(
        Modifier.fillMaxWidth().touch(p, out = 8.dp, go = go).padding(vertical = Std.ROW_V),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.SIGN_GAP),
    ) {
        ThingSign(p, id, on)
        Column(Modifier.weight(1f)) {
            Tx(Ty.ROW, name, p.ink)
            Tx(Ty.NOTE, say, p.mut)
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
                FactsCard(p, Block("", "", "", "", null), Facts(g.facts))
                Spacer(Modifier.height(Std.GAP))
            }
        }
    }) {
        val no = g.why.ifEmpty { if (g.on) s.f.why else "" }.ifEmpty { Setup.trouble }
        if (no.isNotEmpty()) Tx(Ty.TEXT, no, p.ink, Modifier.fillMaxWidth().padding(bottom = Std.GAP), TextAlign.Center)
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
private fun FactsCard(p: Palette, b: Block, d: Facts) {
    val copies = d.rows.filter { it.tone == "copy" }
    if (copies.isEmpty()) return BlockCard(p, Block(b.title, "", b.say, "", d)) { }
    RowCard(p, b.title) { copies.forEachIndexed { i, f -> if (i > 0) Rule(p); CopyRow(p, f) } }
    val rest = d.rows - copies.toSet()
    if (rest.isNotEmpty() || b.say.isNotEmpty()) BlockCard(p, Block("", "", b.say, "", Facts(rest))) { }
}

/** What he has to type somewhere else (the address of his server, nothing secret): a touch copies it. */
@Composable
private fun CopyRow(p: Palette, f: Fact) {
    val c = LocalContext.current
    var done by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().touch(p, out = 8.dp) {
            Clip.put(c, f.words, stays = true)
            done = true
        }.heightIn(min = Std.ROW).padding(vertical = Std.ROW_V),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.GAP),
    ) {
        Column(Modifier.weight(1f)) {
            Tx(Ty.NOTE, f.name, p.mut)
            Tx(Ty.ROW, f.words, p.ink)
            if (f.under.isNotEmpty()) Tx(Ty.NOTE, f.under, p.mut)
        }
        if (done) Tx(Ty.NOTE, "Copied", p.mut)
        SignOf(if (done) "ok" else "copy", p.acc, Modifier.size(20.dp))
    }
}

/** Questions; a touch shows the answer. So the page stays calm, and nothing is left out. */
@Composable
private fun Questions(p: Palette, rows: List<Pair<String, String>>, title: String = "") {
    var open by rememberSaveable(rows.firstOrNull()?.first) { mutableIntStateOf(-1) }
    RowCard(p, title) {
        rows.forEachIndexed { i, (q, x) ->
            if (i > 0) Rule(p)
            Column(Modifier.fillMaxWidth().touch(p, out = 8.dp) { open = if (open == i) -1 else i }.heightIn(min = Std.ROW).padding(vertical = Std.ROW_V)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.GAP)) {
                    Tx(Ty.ROW, q, p.ink, Modifier.weight(1f))
                    SignOf(if (open == i) "less" else "more", p.mut, Modifier.size(16.dp))
                }
                if (open == i) Tx(Ty.TEXT, x, p.mut, Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Ways(p: Palette, all: List<Way>, title: String = "", go: (Way) -> Unit) {
    RowCard(p, title) {
        all.forEachIndexed { i, w ->
            if (i > 0) Rule(p)
            Row(
                Modifier.fillMaxWidth().touch(p, out = 8.dp, on = !w.done) { go(w) }.heightIn(min = Std.ROW).padding(vertical = Std.ROW_V),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Std.GAP),
            ) {
                Column(Modifier.weight(1f)) {
                    Tx(Ty.ROW, w.words, p.ink)
                    if (w.under.isNotEmpty()) Tx(Ty.NOTE, w.under, p.mut)
                }
                if (w.done) SignOf("ok", p.up, ink = true) else Tx(Ty.ROW, "Set up", p.acc)
            }
        }
    }
    Spacer(Modifier.height(Std.GAP))
}

// ================================================================================================ the guided start, at any time
/** The same frame for the steps the server made for later ([Guide]). [seen]: nothing lies over it; [see]: to any other page, which opens over it, and back leads here again. */
@Composable
internal fun GuideOver(p: Palette, wide: Boolean, inset: PaddingValues, seen: Boolean, see: (String) -> Unit) {
    if (!Guide.open || Setup.open) return
    val at = Guide.at
    val walk = Pages.pages[at]?.walk
    LaunchedEffect(at, walk?.next, seen) { if (seen) Pages.look(setOf(at, walk?.next.orEmpty(), walk?.back.orEmpty())) }      // (the steps beside it are there before he turns the page)
    fun back() {
        val to = walk?.back ?: if (at == Guide.KEY) "" else Guide.KEY
        if (to.isEmpty()) Guide.later() else Guide.go(to, deeper = false)
    }
    BackHandler(enabled = Acts.step == Acts.Step.REST) { back() }
    Box(Modifier.fillMaxSize().background(p.bg).ground()) {
        val far = with(LocalDensity.current) { 34.dp.roundToPx() }
        AnimatedContent(
            at, Modifier.fillMaxSize(),
            transitionSpec = {
                val d = if (Guide.deeper) far else -far
                (fadeIn(tween(200, 50)) + slideInHorizontally(tween(250, easing = GLIDE)) { d }) togetherWith (fadeOut(tween(90)) + slideOutHorizontally(tween(200, easing = GLIDE)) { -d }) using null
            },
            label = "guide",
        ) { k ->
            val page = Pages.pages[k]
            val w = page?.walk
            if (page != null && w != null) GuidePage(p, wide, inset, k, page, w, see)
            else Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                val why = Pages.trouble[k].orEmpty()
                if (why.isEmpty()) Plumb(p, 72, busy = true) else Tx(Ty.TEXT, why, p.mut, align = TextAlign.Center)
            }
        }
        Top(p, inset, walk?.names.orEmpty(), walk?.n ?: 1, !Store.connected, Word.LATER, walk == null || walk.back.isNotEmpty(), { Guide.later() }) { back() }
    }
}

/** How a thing of the guide is drawn: Smart DCA has the picture of the first setup, and the bot with the similar name its own. */
private fun drawn(k: String): String = when (val id = k.removePrefix(THING)) {
    "smartdca" -> "dca"
    "dca" -> "dcabot"
    "strategies" -> "strategy"
    else -> id
}

private const val THING = "guide-i-"

/** One step, or one thing in it. Nothing starts here: a button leads to the form, the card or the page this thing has everywhere. */
@Composable
private fun GuidePage(p: Palette, wide: Boolean, inset: PaddingValues, k: String, page: Page, w: Walk, see: (String) -> Unit) {
    val go: (String) -> Unit = { if (it.startsWith(Guide.KEY)) Guide.go(it) else see(it) }
    val thing = k.startsWith(THING)
    val share = if (k != Guide.KEY) null else (page.blocks.firstOrNull { it.drawing is Lines }?.drawing as? Lines)?.rows?.firstOrNull()
    val part = share?.value?.removeSuffix("%")?.toFloatOrNull()
    val art: (@Composable () -> Unit)? = when {
        thing -> ({ ThingArt(p, drawn(k)) })
        share != null && part != null -> ({
            RingArt(p, part / 100, "${share.title}: ${share.value}") {
                Tx(Ty.NOTE, share.title, p.mut, align = TextAlign.Center)
                Tx(Ty.FIGURE, share.value, p.ink, lines = 1)
            }
        })
        k == "guide-agent" -> ({ TalkArt(p) })
        k == "guide-reach" -> ({ NoteArt(p) })
        w.next.isEmpty() -> ({ SignArt(p, 128, rings = true) })
        else -> null
    }
    val late = Pages.late(k) || Acts.running
    Frame(p, wide, inset, false, art, page.title, w.say, {
        Column(Modifier.animateContentSize(tween(220))) {
            page.blocks.forEach { b ->
                val rows = (b.drawing as? Lines)?.rows
                if (rows != null && rows.isNotEmpty() && rows.all { it.go.startsWith(THING) }) {
                    RowCard(p, b.title) {
                        rows.forEachIndexed { i, r ->
                            if (i > 0) Rule(p, Std.COIN + Std.SIGN_GAP)
                            val on = r.tone == "up"
                            ThingRow(p, drawn(r.go), r.title, r.under, on, { go(r.go) }) {
                                Tx(Ty.ROW, r.value, if (on) p.up else p.mut)
                                Arrow(p)
                            }
                        }
                    }
                } else {
                    BlockCard(p, b, go = go)
                }
                Spacer(Modifier.height(Std.GAP))
            }
        }
    }) {
        if (!thing) {
            Big(p, if (w.next.isEmpty()) "Done" else "Next") { if (w.next.isEmpty()) Guide.finish() else Guide.go(w.next) }
            page.can.forEach { c -> Big(p, c.words, quiet = true, busy = late) { Acts.begin(c.ask) } }
        } else {      // one blue button: to begin while it is off, and on through the guide when it runs or there is nothing to begin
            val first = if (w.on) null else page.can.firstOrNull()
            if (first != null) Main(p, first, late) else Big(p, "Go on") { Guide.go(w.back, deeper = false) }
            page.can.filter { it !== first }.forEach { c -> Big(p, c.words, quiet = true, busy = late) { Acts.begin(c.ask) } }
        }
    }
}
