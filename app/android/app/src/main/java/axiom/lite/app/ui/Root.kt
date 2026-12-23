package axiom.lite.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun mix(a: Float, b: Float, q: Float) = a + (b - a) * q

/**
 * The one thing that moves between a row and its page: a box. At q = 0 it lies exactly on the row, at q = 1 it is the whole screen. The texts keep their real size
 * and stand in its top left corner; the row's words go early, the page's words come after them. So nothing is drawn twice and nothing is ever stretched.
 */
private fun boxOf(row: Rect?, q: Float, pull: Float, whole: Size): Rect {
    val side = (pull * q * 0.06f).coerceIn(0f, whole.width * 0.07f)
    val full = Rect(side, pull * q, whole.width - side, whole.height + pull * q)
    val r = row ?: return full
    return Rect(mix(r.left, full.left, q), mix(r.top, full.top, q), mix(r.right, full.right, q), mix(r.bottom, full.bottom, q))
}

/** What is seen of the box: round while it is on its way, and at its start not over the header and the signs below, which lie above the row. */
private class Seen(private val box: Rect, private val round: Float, private val top: Float, private val bottom: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val t = maxOf(box.top, top)
        val b = maxOf(t, minOf(box.bottom, size.height - bottom))
        return Outline.Rounded(RoundRect(box.left, t, box.right, b, CornerRadius(round)))
    }
}

@Composable
fun Root(a: MainActivity) {
    val p = Night
    Box(Modifier.fillMaxSize().background(p.bg)) {
        if (a.locked) Door(a, p) else Inside(a, p)
    }
}

@Composable
private fun Door(a: MainActivity, p: Palette) {
    Column(
        Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { a.unlock() }.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Sign(p, 56)
        T("Axiom", p.ink, Modifier.padding(top = 18.dp), 28f, FontWeight.SemiBold)
        T(a.words.ifEmpty { "Locked. Touch here to open." }, p.mut, Modifier.padding(top = 8.dp), 15f, align = TextAlign.Center)
    }
}

/** The app's sign. */
@Composable
fun Sign(p: Palette, size: Int) {
    Canvas(Modifier.size(size.dp).pill(p.ink, (size * 0.3f).dp)) {
        val u = this.size.width / 28f
        val s = Stroke(2.2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(8f * u, 19.5f * u)
            lineTo(14f * u, 8f * u)
            lineTo(20f * u, 19.5f * u)
            moveTo(10.8f * u, 15.6f * u)
            lineTo(17.2f * u, 15.6f * u)
        }
        drawPath(path, p.bg, style = s)
    }
}

@Composable
private fun Inside(a: MainActivity, p: Palette) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val inset = WindowInsets.safeDrawing.asPaddingValues()
    var tab by rememberSaveable { mutableIntStateOf(if (Store.connected) 0 else 1) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var period by rememberSaveable { mutableIntStateOf(0) }
    val q = remember { Animatable(if (open != null) 1f else 0f) }      // folded: 0 = the row, 1 = the page. One number drives everything
    val pull = remember { Animatable(0f) }                               // folded: how far the finger has pulled the page down
    val hand = remember { Animatable(0f) }                               // unfolded: how far the back gesture has gone
    val rows = remember { mutableStateMapOf<String, Rect>() }
    val pages = remember { mutableMapOf<String, ScrollState>() }
    val narrow = rememberScrollState()
    val right = rememberScrollState()

    fun show(id: String, wide: Boolean) {
        Knock.tap(view)
        if (open != id) pages[id] = ScrollState(0)
        scope.launch {
            pull.snapTo(0f)
            q.snapTo(if (wide) 1f else 0f)
            open = id
            if (!wide) q.animateTo(1f, Springs.grow())
        }
    }

    fun back(wide: Boolean, speed: Float = 0f) {
        scope.launch {
            if (wide) {
                open = null
                hand.animateTo(0f, Springs.shrink())
            } else {
                q.animateTo(0f, Springs.shrink(), speed)      // caught on the way (another animateTo): the next lines are never reached
                open = null
                pull.snapTo(0f)
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxHeight >= 480.dp
        val half = maxWidth / 2
        val whole = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        Turned(a, wide, open != null) { narrow.value }

        PredictiveBackHandler(enabled = open != null) { steps ->
            try {
                steps.collect { e: BackEventCompat -> if (wide) hand.snapTo(e.progress) else q.snapTo(1f - e.progress * 0.22f) }
                back(wide)
            } catch (c: CancellationException) {
                scope.launch { if (wide) hand.animateTo(0f, Springs.shrink()) else q.animateTo(1f, Springs.grow()) }
                throw c
            }
        }

        // ---- the board
        val rail = if (wide) 64.dp else 0.dp
        if (tab == 0) {
            if (wide) {
                val come = remember { Animatable(1f) }
                LaunchedEffect(Unit) {
                    come.snapTo(0f)
                    come.animateTo(1f, Springs.sheet())
                }
                Row(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.width(half).fillMaxHeight().graphicsLayer {
                            translationX = (1f - come.value) * 90.dp.toPx()
                            alpha = come.value.coerceIn(0f, 1f)
                        }.verticalScroll(narrow).padding(start = rail + 8.dp, end = 12.dp, top = inset.calculateTopPadding() + 68.dp, bottom = 40.dp),
                    ) {
                        Hero(p, period, narrow, true)
                        Rows(p, rows, open) { show(it, true) }
                    }
                    // the right half stays where it is; only what stands in it changes
                    val step = with(LocalDensity.current) { 12.dp.roundToPx() }
                    AnimatedContent(
                        open,
                        Modifier.width(half).fillMaxHeight().graphicsLayer {
                            translationX = -hand.value * 28.dp.toPx()
                            alpha = 1f - 0.35f * hand.value
                        },
                        transitionSpec = {
                            val from = if (targetState == null) step else -step
                            (fadeIn(tween(160, 60)) + slideInHorizontally(tween(220, 40)) { from }) togetherWith fadeOut(tween(90)) using null
                        },
                        label = "right half",
                    ) { id ->
                        val o = Sample.positions.firstOrNull { it.id == id }
                        if (o == null) {
                            Column(Modifier.fillMaxSize().verticalScroll(right).padding(start = 12.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = 40.dp)) {
                                BalanceCard(p, period, { period = it }) { touched = it }
                                Spacer(Modifier.height(12.dp))
                                TodayCard(p)
                            }
                        } else {
                            PositionPage(p, o, pages.getOrPut(o.id) { ScrollState(0) }, Modifier, inset.calculateTopPadding(), inset.calculateBottomPadding(), false, onBack = { back(true) })
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(narrow).padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 96.dp)) {
                    Hero(p, period, narrow, false)
                    BalanceCard(p, period, { period = it }) { touched = it }
                    Spacer(Modifier.height(12.dp))
                    Rows(p, rows, null) { show(it, false) }
                    TodayCard(p)
                }
            }
        } else {
            Checks(a, p, wide, Modifier.fillMaxSize().padding(start = rail), inset)
        }

        // ---- above it: the header with the travelling number, and the two signs
        Header(p, wide, tab == 0, narrow, inset.calculateTopPadding(), Modifier.width(if (wide) half else maxWidth).padding(start = rail))
        if (wide) {
            Column(Modifier.width(64.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Signs(p, tab) { tab = it }
            }
        } else {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.bg).padding(top = 6.dp, bottom = inset.calculateBottomPadding() + 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) { Signs(p, tab) { tab = it } }
        }

        // ---- folded: the page grows out of its row. Its width is that of the right half, so nothing in it moves when the phone opens
        val o = if (wide || tab != 0) null else Sample.positions.firstOrNull { it.id == open }
        if (o != null) {
            val r = rows[o.id]
            val head = inset.calculateTopPadding() + 60.dp
            val foot = inset.calculateBottomPadding() + 68.dp
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * q.value.coerceIn(0f, 1f)) }) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val k = q.value.coerceIn(0f, 1f)
                        clip = true
                        shape = Seen(
                            boxOf(r, k, pull.value, whole), maxOf(4f * k * (1f - k), (pull.value / 200.dp.toPx()).coerceIn(0f, 1f) * k) * 26.dp.toPx(),
                            if (narrow.value > 0) mix(head.toPx(), 0f, k) else 0f, mix(foot.toPx(), 0f, k),
                        )
                    }.drawBehind {
                        drawRect(p.card)
                        drawRect(p.bg, alpha = (q.value * 3f).coerceIn(0f, 1f))
                    },
                ) {
                    if (r != null) {
                        PositionRow(
                            p, o,
                            Modifier.width(with(LocalDensity.current) { r.width.toDp() }).graphicsLayer {
                                val at = boxOf(r, q.value.coerceIn(0f, 1f), pull.value, whole)
                                translationX = at.left
                                translationY = at.top
                                alpha = (1f - q.value * 4f).coerceIn(0f, 1f)
                            },
                        )
                    }
                    PositionPage(
                        p, o, pages.getOrPut(o.id) { ScrollState(0) },
                        Modifier.graphicsLayer {
                            val at = boxOf(r, q.value.coerceIn(0f, 1f), pull.value, whole)
                            translationX = at.left
                            translationY = at.top
                            alpha = ((q.value - 0.22f) * 3f).coerceIn(0f, 1f)
                        },
                        inset.calculateTopPadding(), inset.calculateBottomPadding(), true,
                        onBack = { back(false) },
                        onPull = { dy -> scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) } },
                        onLet = { v, far ->
                            if (pull.value > far || v > far * 5) back(false, -(v / (far * 12f)).coerceIn(0f, 6f)) else scope.launch { pull.animateTo(0f, Springs.page(), v) }
                        },
                        onCatch = {
                            if (q.targetValue == 0f) {
                                scope.launch { pull.animateTo(0f, Springs.page()) }
                                scope.launch { q.animateTo(1f, Springs.grow()) }
                            }
                        },
                    )
                }
            }
        }
        if (wide) Box(Modifier.align(Alignment.Center).width(1.dp).fillMaxHeight().padding(vertical = 60.dp).background(p.line))
    }
}

/** What the finger touches on the line: shown in the big number. */
private var touched by mutableStateOf<Int?>(null)

@Composable
private fun Hero(p: Palette, period: Int, scroll: ScrollState, wide: Boolean) {
    val i = touched
    val c = Sample.curves[period]
    T(if (i == null) "Made-up numbers, for the feel" else c.labels(i), p.mut, size = 14f)
    val v = if (i == null) Sample.TOTAL else c.values[i].toDouble()
    Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.onGloballyPositioned { heroAt = it.boundsInRoot() }.graphicsLayer { alpha = if (scroll.value > 2) 0f else 1f }) {
        Rolling(num(v), p, HERO, still = i != null)
        T("USDT", p.mut, Modifier.padding(start = 7.dp, bottom = 7.dp), 15f, FontWeight.Medium)
    }
    val d = v - c.values[0]
    Row(Modifier.padding(top = 4.dp, bottom = 16.dp)) {
        T(signed(d), if (d < 0) p.down else p.up, size = 16f, weight = FontWeight.Medium)
        T(if (i == null) "  ${c.words}" else "  since ${c.labels(0)}", p.mut, size = 16f)
    }
    if (wide) Spacer(Modifier.height(4.dp))
}

private const val HERO = 42f
private var heroAt by mutableStateOf(Rect.Zero)

/** The big number travels into the header while he scrolls: only place, size and transparency change. */
@Composable
private fun Header(p: Palette, wide: Boolean, home: Boolean, scroll: ScrollState, top: Dp, modifier: Modifier) {
    var start by remember { mutableStateOf(Rect.Zero) }
    LaunchedEffect(scroll) { snapshotFlow { if (scroll.value == 0) heroAt else null }.collect { r -> if (r != null) start = r } }
    val gone by remember(home) { derivedStateOf { home && scroll.value > 2 } }      // (the scroll itself is read only while drawing)
    Box(modifier.height(top + 60.dp)) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = (scroll.value / 24.dp.toPx()).coerceIn(0f, 1f) }.background(p.bg))
        Row(Modifier.padding(top = top + 14.dp, start = 16.dp)) { Sign(p, 30) }
        if (gone && start != Rect.Zero) {
            T(
                num(Sample.TOTAL), p.ink,
                Modifier.graphicsLayer {
                    val k = ((scroll.value - 2) / 58.dp.toPx()).coerceIn(0f, 1f)
                    val e = k * k * (3 - 2 * k)
                    transformOrigin = TransformOrigin(0f, 0f)
                    val s = mix(1f, 19f / HERO, e)
                    scaleX = s
                    scaleY = s
                    val left = if (wide) 64.dp.toPx() else 0f
                    translationX = mix(start.left - left, 62.dp.toPx(), e)
                    translationY = mix((start.top - scroll.value).coerceAtLeast(0f), (top + 18.dp).toPx(), e)
                },
                HERO, FontWeight.SemiBold, lines = 1, tight = -0.04f, height = 1.12f,
            )
        }
    }
}

@Composable
private fun Signs(p: Palette, at: Int, pick: (Int) -> Unit) {
    val view = LocalView.current
    listOf("Home", "Test").forEachIndexed { i, n ->
        Column(
            Modifier.size(72.dp, 56.dp).clickable(interactionSource = null, indication = null) {
                Knock.tap(view)
                pick(i)
            },
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            Canvas(Modifier.size(56.dp, 30.dp).pill(if (i == at) p.accSoft else p.bg, 15.dp)) {
                val c = if (i == at) p.ink else p.mut
                val s = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val u = 1.dp.toPx()
                val ox = 16f * u
                val oy = 3f * u
                val path = Path()
                if (i == 0) {
                    path.moveTo(ox + 4 * u, oy + 11 * u)
                    path.lineTo(ox + 12 * u, oy + 4 * u)
                    path.lineTo(ox + 20 * u, oy + 11 * u)
                    path.lineTo(ox + 20 * u, oy + 20 * u)
                    path.lineTo(ox + 4 * u, oy + 20 * u)
                    path.close()
                } else {
                    path.moveTo(ox + 5 * u, oy + 12.5f * u)
                    path.lineTo(ox + 10 * u, oy + 17.5f * u)
                    path.lineTo(ox + 19.5f * u, oy + 7 * u)
                }
                drawPath(path, c, style = s)
            }
            T(n, if (i == at) p.ink else p.mut, size = 12f, weight = FontWeight.Medium)
        }
    }
}

@Composable
private fun Rows(p: Palette, rows: MutableMap<String, Rect>, picked: String?, pick: (String) -> Unit) {
    Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Sample.positions.forEachIndexed { i, o ->
            val lit by animateFloatAsState(if (picked == o.id) 1f else 0f, tween(160), label = "picked")
            PositionRow(
                p, o,
                Modifier.fillMaxWidth()
                    .onGloballyPositioned {      // its true place, also when a part of it is scrolled away (boundsInRoot would give only the part that is seen)
                        val r = Rect(it.positionInRoot(), it.size.toSize())
                        if (rows[o.id] != r) rows[o.id] = r
                    }
                    .drawBehind {
                        if (lit > 0f) {
                            val x = 8.dp.toPx()
                            val y = 4.dp.toPx()
                            drawRoundRect(p.soft, Offset(-x, y), Size(size.width + 2 * x, size.height - 2 * y), CornerRadius(14.dp.toPx()), alpha = lit)
                        }
                    }
                    .clickable(interactionSource = null, indication = null) { pick(o.id) },
            )
            if (i < Sample.positions.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
    }
    Spacer(Modifier.height(12.dp))
}

/** One position as a row. The same thing stands in the list and in the box that grows out of it: at the start and at the end they are the same picture. */
@Composable
private fun PositionRow(p: Palette, o: Position, modifier: Modifier) {
    Column(modifier.padding(vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Coin(p, o.id)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                T(o.name, p.ink, size = 15f, weight = FontWeight.Medium, lines = 1)
                T(o.by, p.mut, size = 13f, lines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                T(signed(o.result), if (o.result < 0) p.down else p.up, size = 15f, weight = FontWeight.Medium)
                T(price(o.now), p.mut, size = 13f)
            }
        }
        Rail(p, o, Modifier.padding(start = 46.dp, top = 8.dp))
    }
}

@Composable
fun Coin(p: Palette, id: String) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(p.soft), contentAlignment = Alignment.Center) { T(id, p.ink, size = 11f, weight = FontWeight.SemiBold) }
}

@Composable
private fun PositionPage(
    p: Palette, o: Position, scroll: ScrollState, modifier: Modifier, top: Dp, bottom: Dp, grip: Boolean,
    onBack: () -> Unit, onPull: (Float) -> Unit = {}, onLet: (Float, Float) -> Unit = { _, _ -> }, onCatch: () -> Unit = {},
) {
    var far by remember { mutableFloatStateOf(1f) }
    val drag = rememberDraggableState { onPull(it) }
    Column(
        modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { onCatch() }.verticalScroll(scroll)
            .padding(start = 12.dp, end = 16.dp, top = top, bottom = bottom + 40.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().drawBehind { far = 120.dp.toPx() }.draggable(drag, Orientation.Vertical, enabled = grip, onDragStopped = { v -> onLet(v, far) }),
        ) {
            Row(Modifier.height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clickable(interactionSource = null, indication = null) { onBack() }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(22.dp)) {
                        val u = size.width / 24f
                        val path = Path().apply {
                            moveTo(15 * u, 5 * u)
                            lineTo(8 * u, 12 * u)
                            lineTo(15 * u, 19 * u)
                        }
                        drawPath(path, p.ink, style = Stroke(1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
                Coin(p, o.id)
                Spacer(Modifier.width(9.dp))
                T(o.name, p.ink, size = 17f, weight = FontWeight.SemiBold, lines = 1)
            }
            T(if (o.short) "Result now \u00b7 short: it earns when the price falls" else "Result now \u00b7 long: it earns when the price rises", p.mut, Modifier.padding(start = 4.dp), 14f)
            Row(Modifier.padding(start = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
                T(signed(o.result), if (o.result < 0) p.down else p.up, size = HERO, weight = FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
                T("USDT", p.mut, Modifier.padding(start = 7.dp, bottom = 7.dp), 15f, FontWeight.Medium)
            }
        }
        Card(p) {
            T("Price, and where it closes", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("4-hour candles: hollow rose, filled fell", p.mut, Modifier.padding(top = 8.dp, bottom = 8.dp), 14f)
            Candles(p, o)
        }
        Spacer(Modifier.height(12.dp))
        Card(p) {
            Fact(p, "Worth now", "${num(o.worth)} USDT")
            Fact(p, "Bought at", price(o.entry))
            T(o.why, p.mut, Modifier.padding(top = 8.dp), 14f)
        }
    }
}

@Composable
fun Fact(p: Palette, a: String, b: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        T(a, p.ink, size = 15f)
        T(b, p.ink, size = 15f, weight = FontWeight.Medium)
    }
}
