package axiom.lite.app.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import axiom.lite.app.core.Guide
import axiom.lite.app.core.Live
import axiom.lite.app.core.Pages
import axiom.lite.app.core.Setup

/** Words he may type when it falls fast. Then what stops the trading stands first, whether its words fit or not, and ending Axiom for good last. */
private val URGENT = listOf("stop", "close", "sell", "pause", "panic", "halt", "emergency", "exit", "liquidate")
private val FIRST = listOf("/pause", "/closeall")

/** What fits the words, the best first: in the title before elsewhere, what the app can show before what only Telegram can do. */
internal fun fitting(all: List<Found>, asked: String): List<Found> {
    val words = asked.lowercase().split(' ', '/').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    val fit = all.filter { f -> words.all { it in f.all } }
    val named = fit.filter { f -> words.all { it in f.title.lowercase() || it in f.under.lowercase() } }
    val best = (if (named.size >= 5) named else fit).sortedBy { f ->      // what only mentions the word far down counts when little else has it
        val t = f.title.lowercase().removePrefix("/")
        (if (t == words[0]) 0 else if (t.startsWith(words[0])) 1 else if (words[0] in t) 2 else 4) + if (f.go.isEmpty()) 1 else 0
    }
    if (words.none { w -> w.length >= 3 && URGENT.any { it.startsWith(w) || w.startsWith(it) } }) return best.take(40)
    val first = FIRST.mapNotNull { c -> all.firstOrNull { it.go == HOME_KEY && it.words.startsWith("$c ") } }
    val (end, rest) = best.filter { it !in first }.partition { it.go == END_KEY }
    return first + rest.take(37) + end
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
 * Over everything but the five signs: the question, what fits, and the page he opens from it. With nothing typed it lists how everything works. On the open phone the left page
 * stays (the list, or the page he came to), and what he opens stands on the right. [start]: a page from the menu or from Home; then back leads there, not to the question.
 * [settings]: to a page of the settings, "" their list.
 */
@Composable
fun Search(p: Palette, wide: Boolean, inset: PaddingValues, start: String, settings: (String) -> Unit, home: () -> Unit, close: () -> Unit) {
    var asked by rememberSaveable { mutableStateOf("") }
    var base by rememberSaveable { mutableStateOf(start) }      // the page he came to; empty: the question
    var path by rememberSaveable { mutableStateOf("") }          // what he opened from there
    var copied by remember { mutableStateOf("") }
    val open = path.substringAfterLast('|').ifEmpty { base }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    val scrolls = remember { HashMap<String, ScrollState>() }
    fun scroll(k: String) = scrolls.getOrPut(if (wide) "w:$k" else k) { ScrollState(0) }
    val here = LocalContext.current
    val own = remember {      // what only the app itself has
        listOf(
            Found("This phone", "in Settings", PHONE, "app settings disconnect remove forget pictures screen"), Found("Dark or light", "in Settings, This phone", PHONE, "look night day"),
            Found("Notifications", "in Settings, This phone", PHONE, "messages sound allow"), Found("Update the app", "in Settings, This phone", PHONE, "version new"),
            Found("Confirm with your finger", "in Settings, This phone", PHONE, "fingerprint yes"), Found(titleOf(CHECK), "in Settings", CHECK, "test smooth works"),
        )
    }
    val hits = remember(asked, Pages.find) { fitting(Pages.find.map { onHome(it) } + own, asked) }
    fun show(new: String) {
        focus.clearFocus()
        val k = new.substringAfterLast('|')
        when (k) {
            SETTINGS -> settings("")
            PHONE, CHECK -> settings(k)
            HOME_KEY -> home()
            base -> path = ""
            Guide.KEY -> {      // it lies over everything by itself
                Guide.start()
                close()
            }
            SETUP -> {
                Live.home?.setup?.let { Setup.open(it) }
                close()
            }
            else -> {
                if (k.isNotEmpty() && (new.length > path.length || k !in path.split('|'))) {
                    scrolls.remove(k)
                    scrolls.remove("w:$k")
                }
                path = new
            }
        }
    }
    val beside = if (wide) path.substringAfterLast('|').ifEmpty { firstOf(Pages.pages[base]) } else open
    LaunchedEffect(base, beside) { Pages.look(setOf(Pages.FIND, "learn", base, beside)) }
    LaunchedEffect(Unit) { if (base.isEmpty() && path.isEmpty()) field.requestFocus() }
    /** Android's back goes one page back; the sign at the top left does the same on the closed phone, and on the open one it leaves the page on the left. */
    fun back() {
        if (path.isEmpty() || wide && '|' !in path && base.isNotEmpty() && firstOf(Pages.pages[base]).isNotEmpty()) close() else path = path.substringBeforeLast('|', "")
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
            PageBody(p, "learn", Pages.pages["learn"], lit = path.substringBefore('|'), go = { show(if (wide) it else deeper(path, it)) })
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
                    val lit = wide && !command && f.go == path.substringBefore('|')
                    RowOf(p, f.title, f.under, if (!command) "" else if (copied == f.title) "Copied" else "In Telegram", p.acc, arrows = true, arrow = !command, lit = lit, go = {
                        if (command) {
                            Clip.put(here, f.title)
                            copied = f.title
                        } else {
                            show(if (wide) f.go else deeper(path, f.go))
                        }
                    })
                }
            }
        }
        Spacer(Modifier.height(Std.GAP))
    }

    Box(Modifier.fillMaxSize().background(p.bg).ground()) {
        if (wide && base.isEmpty()) {      // the question, and beside it what he opened from it
            Row(Modifier.fillMaxSize()) {
                Half(true, inset, scroll(""), true, content = list)
                if (path.isEmpty()) Half(false, inset, scroll("-"), true) {
                    Sheet(p) {
                        CardTitle(p, "Everything is here")
                        Tx(Ty.TEXT, "Type a word: pages, bots, settings, and what each thing means. What you open stands on this side.", p.mut, Modifier.padding(top = 2.dp))
                    }
                } else Right(p, inset, open, path.count { it == '|' }, true, ::scroll, if ('|' in path) ({ show(path.substringBeforeLast('|', "")) }) else null) { show(deeper(path, it)) }
            }
        } else if (wide) {
            Halves(p, inset, base, path, true, ::scroll, go = ::show)
        } else {
            Turning(open, path.split('|').count { it.isNotEmpty() }, Modifier.fillMaxSize()) { k ->
                Written(p, inset, k, true, scroll(k), Modifier.fillMaxSize(), { show(deeper(path, it)) }) {
                    OnePage(inset, scroll(k), true) { if (k.isEmpty()) list() else PageBody(p, k, Pages.pages[k]) { show(deeper(path, it)) } }
                }
            }
        }
        val named = if (wide) base else open
        TopBar(p, inset.calculateTopPadding(), if (named.isEmpty()) "Search" else titleOf(named), onLeft = { if (wide) close() else back() }, onFind = if (named.isEmpty()) null else ({
            base = ""
            path = ""
            asked = ""
        }))
    }
}

/** The way to the first setup while it is open. */
internal const val SETUP = "setup"
private const val END_KEY = "tool-shutdown"
private const val HOME_KEY = ":home"
private const val ON_HOME = "on Home: "

/** What the buttons on Home do: the server names it with its command and says where it is, and a touch goes there. */
private fun onHome(f: Found): Found =
    if (f.go.isNotEmpty() || !f.under.startsWith(ON_HOME)) f else Found(f.under.removePrefix(ON_HOME).replaceFirstChar { it.uppercase() }, "on Home", HOME_KEY, "${f.title} ${f.all}")
