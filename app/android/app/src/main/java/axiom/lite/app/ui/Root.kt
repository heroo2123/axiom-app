package axiom.lite.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import axiom.lite.app.MainActivity
import axiom.lite.app.core.Store
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun mix(a: Float, b: Float, q: Float) = a + (b - a) * q

/** The part of the page that is seen while it grows out of its row: at q = 0 the row, at q = 1 everything. */
private class Window(private val from: Rect?, private val q: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val f = from ?: return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        return Outline.Rectangle(Rect(mix(f.left, 0f, q), mix(f.top, 0f, q), mix(f.right, size.width, q), mix(f.bottom, size.height, q)))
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
    val q = remember { Animatable(if (open != null) 1f else 0f) }      // 0 = the row, 1 = the page. One number drives everything
    val pull = remember { Animatable(0f) }                               // how far the finger has pulled the page down
    val rows = remember { mutableStateMapOf<String, Rect>() }
    val narrow = rememberScrollState()
    val right = rememberScrollState()
    val page = rememberScrollState()

    fun show(id: String) {
        Knock.tap(view)
        scope.launch {
            if (open == null) {
                page.scrollTo(0)
                q.snapTo(0f)
            }
            open = id
            pull.snapTo(0f)
            q.animateTo(1f, Springs.page())
        }
    }

    fun back(speed: Float = 0f) {
        scope.launch { pull.animateTo(0f, Springs.page()) }
        scope.launch {
            q.animateTo(0f, Springs.page(), speed)      // caught on the way (another animateTo): the next line is never reached
            open = null
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp && maxHeight >= 480.dp
        val half = maxWidth / 2
        Turned(a, wide, open != null) { narrow.value }

        PredictiveBackHandler(enabled = open != null) { steps ->
            try {
                steps.collect { e: BackEventCompat -> q.snapTo(1f - e.progress * 0.22f) }
                back()
            } catch (c: CancellationException) {
                scope.launch { q.animateTo(1f, Springs.page()) }
                throw c
            }
        }

        // ---- the board
        val board = Modifier.graphicsLayer {
            if (!wide && tab == 0) {
                val s = 1f - 0.04f * q.value
                scaleX = s
                scaleY = s
                alpha = 1f - 0.5f * q.value
            }
        }
        val rail = if (wide) 64.dp else 0.dp
        if (tab == 0) {
            if (wide) {
                val come = remember { Animatable(1f) }
                LaunchedEffect(Unit) {
                    come.snapTo(0f)
                    come.animateTo(1f, Springs.sheet())
                }
                Row(board.fillMaxSize()) {
                    Column(
                        Modifier.width(half).fillMaxHeight().graphicsLayer {
                            translationX = (1f - come.value) * 90.dp.toPx()
                            alpha = come.value.coerceIn(0f, 1f)
                        }.verticalScroll(narrow).padding(start = rail + 8.dp, end = 12.dp, top = inset.calculateTopPadding() + 68.dp, bottom = 40.dp),
                    ) {
                        Hero(p, period, narrow, true)
                        Rows(p, rows, open, q) { show(it) }
                    }
                    Column(Modifier.width(half).fillMaxHeight().verticalScroll(right).padding(start = 12.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = 40.dp)) {
                        BalanceCard(p, period, { period = it }) { touched = it }
                        Spacer(Modifier.height(12.dp))
                        TodayCard(p)
                    }
                }
            } else {
                Column(board.fillMaxSize().verticalScroll(narrow).padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + 68.dp, bottom = inset.calculateBottomPadding() + 96.dp)) {
                    Hero(p, period, narrow, false)
                    BalanceCard(p, period, { period = it }) { touched = it }
                    Spacer(Modifier.height(12.dp))
                    Rows(p, rows, open, q) { show(it) }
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

        // ---- the page: over everything when folded, the right half when open. Its width stays the same, so nothing in it moves when the phone opens
        val id = open
        if (id != null && tab == 0) {
            val o = Sample.positions.first { it.id == id }
            var place by remember { mutableStateOf(Rect.Zero) }
            Box(
                Modifier.align(Alignment.CenterEnd).width(if (wide) half else maxWidth).fillMaxHeight()
                    .onGloballyPositioned { if (pull.value == 0f) place = it.boundsInRoot() }
                    .graphicsLayer {
                        val r = rows[id]
                        clip = true
                        shape = Window(if (r == null) null else r.translate(-place.left, -place.top), q.value.coerceIn(0f, 1f))
                        translationY = pull.value
                        val s = 1f - (pull.value / 4200f).coerceIn(0f, 0.12f)
                        scaleX = s
                        scaleY = s
                    }
                    .drawBehind { drawRect(p.bg, alpha = (q.value * 2.4f).coerceIn(0f, 1f)) },
            ) {
                PositionPage(
                    p, o, q, rows[id], page, inset.calculateTopPadding(), inset.calculateBottomPadding(),
                    onBack = { back() },
                    onPull = { dy -> scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) } },
                    onLet = { v, far -> if (pull.value > far || v > far * 5) back(-(v / 900f).coerceIn(0f, 8f)) else scope.launch { pull.animateTo(0f, Springs.page(), v) } },
                    onCatch = { if (q.targetValue == 0f) scope.launch { q.animateTo(1f, Springs.page()) } },
                )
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
private fun Rows(p: Palette, rows: MutableMap<String, Rect>, open: String?, q: Animatable<Float, *>, pick: (String) -> Unit) {
    Card(p, pad = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
        Sample.positions.forEachIndexed { i, o ->
            Column(
                Modifier.fillMaxWidth()
                    .onGloballyPositioned {
                        val r = it.boundsInRoot()
                        if (rows[o.id] != r) rows[o.id] = r
                    }
                    .graphicsLayer { alpha = if (open == o.id) (1f - q.value * 6f).coerceIn(0f, 1f) else 1f }
                    .clickable(interactionSource = null, indication = null) { pick(o.id) }
                    .padding(vertical = 12.dp),
            ) {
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
            if (i < Sample.positions.size - 1) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        }
    }
    Spacer(Modifier.height(12.dp))
}

@Composable
fun Coin(p: Palette, id: String) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(p.soft), contentAlignment = Alignment.Center) { T(id, p.ink, size = 11f, weight = FontWeight.SemiBold) }
}

/** One thing that flies from the row to the page: it is drawn at its place in the page and moved back towards the row. */
@Composable
private fun Fly(q: Animatable<Float, *>, row: Rect?, at: (Rect, Density) -> Offset, small: Float, content: @Composable () -> Unit) {
    var here by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier.onGloballyPositioned { if (q.value == 0f || q.value == 1f || here == Rect.Zero) here = it.boundsInRoot() }.graphicsLayer {
            val k = 1f - q.value
            if (row != null && here != Rect.Zero && k != 0f) {
                val o = at(row, this)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = (o.x - here.left) * k
                translationY = (o.y - here.top) * k
                val s = mix(1f, small, k)
                scaleX = s
                scaleY = s
            }
        },
    ) { content() }
}

@Composable
private fun PositionPage(
    p: Palette, o: Position, q: Animatable<Float, *>, row: Rect?, scroll: ScrollState, top: Dp, bottom: Dp,
    onBack: () -> Unit, onPull: (Float) -> Unit, onLet: (Float, Float) -> Unit, onCatch: () -> Unit,
) {
    val fade = Modifier.graphicsLayer { alpha = (q.value * 1.8f - 0.8f).coerceIn(0f, 1f) }
    var far by remember { mutableFloatStateOf(1f) }
    val drag = rememberDraggableState { onPull(it) }
    Column(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { onCatch() }.verticalScroll(scroll).padding(start = 12.dp, end = 16.dp, top = top, bottom = bottom + 40.dp)) {
        Column(
            Modifier.fillMaxWidth().drawBehind { far = 120.dp.toPx() }.draggable(drag, Orientation.Vertical, onDragStopped = { v -> onLet(v, far) }),
        ) {
            Row(Modifier.height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(fade.size(44.dp).clickable(interactionSource = null, indication = null) { onBack() }, contentAlignment = Alignment.Center) {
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
                Fly(q, row, { r, d -> Offset(r.left, r.top + with(d) { 14.dp.toPx() }) }, 1f) { Coin(p, o.id) }
                Spacer(Modifier.width(9.dp))
                Fly(q, row, { r, d -> Offset(r.left + with(d) { 46.dp.toPx() }, r.top + with(d) { 12.dp.toPx() }) }, 15f / 17f) { T(o.name, p.ink, size = 17f, weight = FontWeight.SemiBold) }
            }
            T(if (o.short) "Result now \u00b7 short: it earns when the price falls" else "Result now \u00b7 long: it earns when the price rises", p.mut, fade.padding(start = 4.dp), 14f)
            Row(Modifier.padding(start = 4.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
                Fly(q, row, { r, d -> Offset(r.right - with(d) { 50.dp.toPx() }, r.top + with(d) { 12.dp.toPx() }) }, 15f / HERO) {
                    T(signed(o.result), if (o.result < 0) p.down else p.up, size = HERO, weight = FontWeight.SemiBold, tight = -0.04f, height = 1.12f)
                }
                T("USDT", p.mut, fade.padding(start = 7.dp, bottom = 7.dp), 15f, FontWeight.Medium)
            }
        }
        Card(p, fade) {
            T("Price, and where it closes", p.ink, size = 15f, weight = FontWeight.SemiBold)
            T("4-hour candles: hollow rose, filled fell", p.mut, Modifier.padding(top = 8.dp, bottom = 8.dp), 14f)
            Candles(p, o)
        }
        Spacer(Modifier.height(12.dp))
        Card(p, fade) {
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
