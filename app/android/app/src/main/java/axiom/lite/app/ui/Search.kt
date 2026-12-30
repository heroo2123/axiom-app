package axiom.lite.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import axiom.lite.app.core.Found
import axiom.lite.app.core.Pages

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

/**
 * Over everything: the question, what fits, and the page he opens from it. With nothing typed it lists how everything works. On the open phone the list stays on the left and
 * what he opens stands on the right. [start]: a page from the menu or from Home; then back leads there, not to the question.
 */
@Composable
fun Search(p: Palette, wide: Boolean, inset: PaddingValues, start: String, settings: () -> Unit, home: () -> Unit, close: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf("") }
    var path by rememberSaveable { mutableStateOf(start) }
    var copied by remember { mutableStateOf("") }
    val open = path.substringAfterLast('|')
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scrolls = remember { HashMap<String, ScrollState>() }
    fun scroll(k: String) = scrolls.getOrPut(if (wide) "w:$k" else k) { ScrollState(0) }
    val clip = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val own = remember {      // what only the app itself has
        listOf(
            Triple("App settings", "of this phone", "notifications version update disconnect pictures screen dark light"), Triple("Notifications", "in App settings", "messages sound allow"),
            Triple("Update the app", "in App settings", "version new"), Triple("Check this phone", "in App settings", "test smooth works"), Triple("Disconnect this phone", "in App settings", "remove forget"),
        ).map { Found(it.first, it.second, SETTINGS_KEY, it.third) }
    }
    val hits = remember(asked, Pages.find) { fitting(Pages.find.map { onHome(it) } + own, asked) }
    val listed = start.isEmpty()      // the question lies under the pages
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
    val steps = path.split('|').filter { it.isNotEmpty() }
    // open phone: what was opened stands right of what it was opened from
    val left = if (steps.size < 2) (if (listed) "" else open) else steps[steps.size - 2]
    val right = if (steps.size < 2 && !listed) "" else open
    LaunchedEffect(open, wide, left, Pages.pages[left]) { Pages.look(setOf(Pages.FIND, "learn", open, if (wide) left else "", if (wide && right.isEmpty()) firstOf(Pages.pages[left]) else "").filter { it.isNotEmpty() }.toSet()) }
    LaunchedEffect(Unit) { if (path.isEmpty()) field.requestFocus() }
    fun back() {
        if (path.isEmpty() || !listed && '|' !in path) close() else path = path.substringBeforeLast('|', "")
    }
    BackHandler { back() }

    val list: @Composable ColumnScope.() -> Unit = {
        Row(Modifier.fillMaxWidth().height(Std.TOUCH).pill(p.soft, 14.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (asked.isEmpty()) Tx(Ty.TEXT, "A word, a page or a bot", p.mut, lines = 1)
                Unlearned {
                    BasicTextField(
                        asked, { asked = it.take(60) }, Modifier.fillMaxWidth().focusRequester(field).semantics { contentDescription = "Search" }, textStyle = style(p.ink, 15f, height = 20f / 15f), cursorBrush = SolidColor(p.acc), singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    )
                }
            }
            Box(Modifier.size(Std.TOUCH).touch(p, if (asked.isEmpty()) "Search" else "Empty the field", round = 24.dp) { if (asked.isEmpty()) field.requestFocus() else asked = "" }, contentAlignment = Alignment.Center) {
                SignOf(if (asked.isEmpty()) "search" else "close", p.mut, ink = true)
            }
        }
        Spacer(Modifier.height(Std.GAP))
        if (asked.isBlank()) {
            PageBody(p, "learn", Pages.pages["learn"], lit = right, go = ::go)
        } else if (hits.isEmpty()) {
            Sheet(p) {
                CardTitle(p, "Nothing has that name")
                Tx(Ty.TEXT, "Try another word, or ask Axiom in Telegram: /help and the word.", p.mut, Modifier.padding(top = 2.dp))
            }
        } else {
            val told = hits.any { it.go.isEmpty() }
            RowCard(p, foot = if (told) "\u201cIn Telegram\u201d: only the chat has it. A touch copies the command; paste it in the chat with your Axiom." else "") {
                hits.forEachIndexed { i, f ->
                    if (i > 0) Rule(p)
                    val command = f.go.isEmpty()
                    RowOf(p, f.title, f.under, if (!command) "" else if (copied == f.title) "Copied" else "In Telegram", p.acc, arrows = true, arrow = !command, lit = wide && !command && f.go == right, go = {
                        if (command) {
                            clip.setPrimaryClip(ClipData.newPlainText("Axiom", f.title))
                            copied = f.title
                        } else {
                            go(f.go)
                        }
                    })
                }
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }

    Box(Modifier.fillMaxSize().background(p.bg).ground().imePadding()) {
        if (wide && left.isEmpty()) {      // the question, and beside it what he opened from it
            Row(Modifier.fillMaxSize()) {
                Half(true, inset, scroll(""), false, content = list)
                Turning(right, steps.size, Modifier.weight(1f).fillMaxHeight()) { k ->
                    Row(Modifier.fillMaxSize()) {
                        Half(false, inset, scroll(k.ifEmpty { "-" }), false) {
                            if (k.isEmpty()) Sheet(p) {
                                CardTitle(p, "Everything is here")
                                Tx(Ty.TEXT, "Type a word: pages, bots, settings, and what each thing means. What you open stands on this side.", p.mut, Modifier.padding(top = 2.dp))
                            } else {
                                ColTitle(p, Pages.pages[k]?.title.orEmpty(), null)
                                PageBody(p, k, Pages.pages[k], go = ::go)
                            }
                        }
                    }
                }
            }
        } else if (wide) {
            Turning(left, steps.size, Modifier.fillMaxSize()) { k -> if (k.isNotEmpty()) Halves(p, inset, k, right, steps.size, false, ::scroll, if (right.isEmpty()) null else ({ back() }), go = ::go) }
        } else {
            Turning(open, steps.size, Modifier.fillMaxSize()) { k ->
                OnePage(inset, scroll(k), false) { if (k.isEmpty()) list() else PageBody(p, k, Pages.pages[k], go = ::go) }
            }
        }
        val named = if (wide) left else open
        TopBar(p, inset.calculateTopPadding(), if (named.isEmpty()) "Search" else Pages.pages[named]?.title.orEmpty(), onLeft = { if (wide && named.isEmpty()) close() else back() }, onFind = if (named.isEmpty()) null else ({
            path = ""
            asked = ""
        }))
    }
}

private const val SETTINGS_KEY = ":settings"
private const val HOME_KEY = ":home"
private const val ON_HOME = "on Home: "

/** What the buttons on Home do: the server names it with its command and says where it is, and a touch goes there. */
private fun onHome(f: Found): Found =
    if (f.go.isNotEmpty() || !f.under.startsWith(ON_HOME)) f else Found(f.under.removePrefix(ON_HOME).replaceFirstChar { it.uppercase() }, "on Home", HOME_KEY, "${f.title} ${f.all}")
