package axiom.lite.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Found
import axiom.lite.app.core.Pages

/** The lens at the top: it finds every page, every bot and every explanation, and for the rest it names the command in Telegram. */
@Composable
fun Lens(p: Palette, modifier: Modifier, tap: () -> Unit) {
    val view = LocalView.current
    Box(
        modifier.size(46.dp).clickable(interactionSource = null, indication = null) {
            Knock.tap(view)
            tap()
        }.semantics { contentDescription = "Search" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(22.dp)) {
            val u = size.width / 24f
            drawCircle(p.ink, 6.2f * u, Offset(10.5f * u, 10.5f * u), style = Stroke(1.9f * u))
            drawLine(p.ink, Offset(15.2f * u, 15.2f * u), Offset(20 * u, 20 * u), 1.9f * u, StrokeCap.Round)
        }
    }
}

/** What fits the words, the best first: in the title before elsewhere, what the app can show before what only Telegram can do. */
internal fun fitting(all: List<Found>, asked: String): List<Found> {
    val words = asked.lowercase().split(' ', '/').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    val fit = all.filter { f -> words.all { it in f.all } }
    val named = fit.filter { f -> words.all { it in f.title.lowercase() || it in f.under.lowercase() } }
    return (if (named.size >= 5) named else fit).sortedBy { f ->      // what only mentions the word far down counts when little else has it
        val t = f.title.lowercase().removePrefix("/")
        (if (t == words[0]) 0 else if (t.startsWith(words[0])) 1 else if (words[0] in t) 2 else 4) + if (f.go.isEmpty()) 1 else 0
    }.take(40)
}

/** What is typed inside is not to be learned by the keyboard: a bot's name shall not come back as a suggestion in another app. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Unlearned(content: @Composable () -> Unit) = InterceptPlatformTextInput(
    interceptor = { request, next ->
        next.startInputMethod(object : PlatformTextInputMethodRequest {
            override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                val c = request.createInputConnection(outAttributes)
                outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                return c
            }
        })
    },
    content = content,
)

/** Over everything: the question, what fits, and the page he opens from it. With nothing typed it lists how everything works. */
@Composable
fun Search(p: Palette, inset: PaddingValues, start: String, settings: () -> Unit, home: () -> Unit, close: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf(start) }      // (from Home it opens with a page: then back leads home, not to the question)
    var copied by remember { mutableStateOf("") }
    val open = path.substringAfterLast('|')
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scrolls = remember { HashMap<String, ScrollState>() }
    val clip = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val own = remember {      // what only the app itself has
        listOf(
            Triple("Settings", "of this phone", "notifications version update disconnect pictures screen"), Triple("Notifications", "in Settings", "messages sound allow"), Triple("Update the app", "in Settings", "version new"),
            Triple("Check this phone", "in Settings", "test smooth works"), Triple("Disconnect this phone", "in Settings", "remove forget"),
        ).map { Found(it.first, it.second, SETTINGS_KEY, it.third) }
    }
    val hits = remember(asked, Pages.find) { fitting(Pages.find.map { onHome(it) } + own, asked) }
    fun go(k: String) {
        focus.clearFocus()
        if (k == SETTINGS_KEY) {
            settings()
        } else if (k == HOME_KEY) {
            home()
        } else {
            scrolls.remove(k)
            path = if (path.isEmpty()) k else "$path|$k"
        }
    }
    LaunchedEffect(open) { Pages.look(setOf(Pages.FIND, "learn", open).filter { it.isNotEmpty() }.toSet()) }
    LaunchedEffect(Unit) { if (path.isEmpty()) field.requestFocus() }
    fun back() {
        if (path.isEmpty() || start.isNotEmpty() && '|' !in path) close() else path = path.substringBeforeLast('|', "")
    }
    BackHandler { back() }

    Box(Modifier.fillMaxSize().background(p.bg).clickable(interactionSource = null, indication = null) {}, contentAlignment = Alignment.TopCenter) {
        Turning(open, if (path.isEmpty()) 0 else path.count { it == '|' } + 1, Modifier.fillMaxSize()) { k ->
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(scrolls.getOrPut(k) { ScrollState(0) })
                    .padding(start = 16.dp, end = 16.dp, top = inset.calculateTopPadding() + (if (k.isEmpty()) 76 else 18).dp, bottom = inset.calculateBottomPadding() + 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp)) {
                    if (k.isNotEmpty()) {
                        Title(p, Pages.pages[k]?.title ?: "") { back() }
                        PageBody(p, k, Pages.pages[k], null) { go(it) }
                    } else if (asked.isBlank()) {
                        T("How everything works", p.ink, Modifier.padding(start = 2.dp, bottom = 12.dp), 20f, FontWeight.SemiBold)
                        PageBody(p, "learn", Pages.pages["learn"], null) { go(it) }
                    } else if (hits.isEmpty()) {
                        T("Nothing has that name", p.ink, size = 15f, weight = FontWeight.SemiBold)
                        T("Try another word, or ask Axiom in Telegram: /help and the word.", p.mut, Modifier.padding(top = 4.dp), 14f)
                    } else {
                        Card(p, Modifier.fillMaxWidth(), PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                            hits.forEachIndexed { i, f ->
                                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                                val command = f.go.isEmpty()
                                Row(
                                    Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) {
                                        if (command) {
                                            clip.setPrimaryClip(ClipData.newPlainText("Axiom", f.title))
                                            copied = f.title
                                        } else {
                                            go(f.go)
                                        }
                                    }.heightIn(min = 54.dp).padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        T(f.title, p.ink, size = 15f, weight = FontWeight.Medium)
                                        if (f.under.isNotEmpty()) T(f.under, p.mut, Modifier.padding(top = 1.dp), 13f)
                                    }
                                    T(if (!command) "\u203a" else if (copied == f.title) "copied" else "in Telegram", if (command) p.acc else p.mut, Modifier.padding(start = 10.dp), if (command) 13f else 20f)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        if (hits.any { it.go.isEmpty() }) T("\u201cIn Telegram\u201d: only the chat has it. A touch copies the command; paste it in the chat with your Axiom.", p.mut, size = 13f)
                    }
                }
            }
        }
        // the question stays at the top while the answers scroll
        if (path.isEmpty()) {
            Box(Modifier.fillMaxWidth().background(p.bg).padding(top = inset.calculateTopPadding() + 12.dp, bottom = 10.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.Center) {
                Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().height(48.dp).pill(p.soft, 14.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        if (asked.isEmpty()) T("Search: a word or a bot", p.mut, size = 15f, lines = 1)
                        Unlearned {
                            BasicTextField(
                                asked, { asked = it.take(60) }, Modifier.fillMaxWidth().focusRequester(field), textStyle = style(p.ink, 15f), cursorBrush = SolidColor(p.acc), singleLine = true,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                            )
                        }
                    }
                    Box(
                        Modifier.size(48.dp).clickable(interactionSource = null, indication = null) { if (asked.isEmpty()) close() else asked = "" }.semantics { contentDescription = if (asked.isEmpty()) "Close" else "Empty the field" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(16.dp)) {
                            drawLine(p.mut, Offset(0f, 0f), Offset(size.width, size.height), 1.9.dp.toPx(), StrokeCap.Round)
                            drawLine(p.mut, Offset(size.width, 0f), Offset(0f, size.height), 1.9.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
}

private const val SETTINGS_KEY = ":settings"
private const val HOME_KEY = ":home"
private const val ON_HOME = "on Home: "

/** What the buttons on Home do: the server names it with its command and says where it is, and a touch goes there. */
private fun onHome(f: Found): Found =
    if (f.go.isNotEmpty() || !f.under.startsWith(ON_HOME)) f else Found(f.under.removePrefix(ON_HOME).replaceFirstChar { it.uppercase() }, "on Home", HOME_KEY, "${f.title} ${f.all}")
