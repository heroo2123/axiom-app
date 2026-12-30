package axiom.lite.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import axiom.lite.app.core.Api
import axiom.lite.app.core.Frames
import axiom.lite.app.core.Live
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
import axiom.lite.app.push.Notes
import axiom.lite.app.push.Push
import axiom.lite.app.ui.Clip
import axiom.lite.app.ui.Root
import axiom.lite.app.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

/** One question that fills the screen. [words]: two words that must be the same as in his chat; empty: a plain question. */
class Ask(val title: String, val before: String, val words: String, val after: String, val yes: String, val no: String, val onYes: () -> Unit, val onNo: () -> Unit)

class MainActivity : ComponentActivity() {
    companion object {
        @Volatile
        var visible = false

        /** Kept as long as the process: going back out of Home ends this window on some ways into the app, and a second touch too many is no wish to leave the made-up account. */
        private var around by mutableStateOf(false)
    }

    private val ui = CoroutineScope(Dispatchers.Main)
    private var left = 0L

    /** Locked: only the door is drawn. */
    var locked by mutableStateOf(true)
        private set
    var ask by mutableStateOf<Ask?>(null)
        private set
    var words by mutableStateOf("")
        private set

    /** Pictures of the screen are forbidden while it shows real numbers; he may allow them until the app locks. */
    var pictures by mutableStateOf(false)
        private set

    /** He looks around with made-up numbers, before anything is connected. */
    var tour: Boolean
        get() = around
        set(on) {
            around = on
        }

    /** May Android show Axiom's messages here? */
    var notes by mutableStateOf(false)
        private set

    private val allow = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        look()
        if (notes) register()
    }

    private var asking = false
    private var fresh = false
    private val meter = HandlerThread("frames")
    private val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> Frames.one(m) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        meter.start()
        window.addOnFrameMetricsAvailableListener(listener, Handler(meter.looper))
        Updater.arrived()
        locked = Store.connected && Vault.secret == null
        if (savedInstanceState?.getBoolean("tour") == true) tour = true      // Android built this window anew: he is still looking around
        cover()
        setContent { Root(this) }
        take(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("tour", tour)
    }

    override fun onDestroy() {
        window.removeOnFrameMetricsAvailableListener(listener)
        meter.quitSafely()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    override fun onStart() {
        super.onStart()
        visible = true
        fastest()
        if (Store.connected && left > 0 && System.currentTimeMillis() - left > 60_000) lock()
        fresh = true
    }

    override fun onResume() {
        super.onResume()
        look()
        if (!locked && Store.connected) {
            goOnUpdating()
            Live.start()
            Notes.seen(this)
        }
        if (fresh && locked && ask == null) unlock()      // asked once each time the app comes up, not again after a "cancel"
        fresh = false
    }

    override fun onStop() {
        visible = false
        left = System.currentTimeMillis()
        Live.stop()
        Frames.prove()
        super.onStop()
    }

    /**
     * The clock, the battery and Android's own buttons stand readable on a light page too. After every change of the screen (folded, unfolded, turned) enableEdgeToEdge puts back the
     * style of the start, which is the dark one: so this is said again each time.
     */
    fun bars(dark: Boolean) {
        val c = WindowCompat.getInsetsController(window, window.decorView)
        c.isAppearanceLightStatusBars = !dark
        c.isAppearanceLightNavigationBars = !dark
    }

    /** In front again: what the app may not see while another one is there. */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) Clip.look(this, front = true)
    }

    /** He locks it himself, from the menu. The finger opens it again. */
    fun lockNow() {
        words = ""
        lock()
    }

    private fun lock() {
        Vault.secret = null
        Clip.over()
        Live.clear()
        pictures = false
        java.io.File(cacheDir, "share").deleteRecursively()      // the last picture he shared
        cover()
        locked = true
    }

    /** Nothing of the account in the list of open apps, in pictures of the screen or in recordings. */
    private fun cover() {
        if (Store.connected && !pictures) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** While a card is open: other apps' windows are hidden (Android 12 and newer), and a touch that came through one is not taken. */
    fun guard(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) window.setHideOverlayWindows(on)
        window.decorView.filterTouchesWhenObscured = on
    }

    fun allowPictures() {
        pictures = !pictures
        cover()
    }

    /** The highest rate this screen has at its present size is asked for (the two screens of a Fold are different ones); the phone may still refuse, and then the page "Check this phone" says why. */
    fun fastest() {
        @Suppress("DEPRECATION")
        val d = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        val now = d.mode
        val same = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.ifEmpty { listOf(now) }
        val best = same.maxBy { it.refreshRate }
        Frames.offered = same.map { it.refreshRate.roundToInt() }.distinct().sorted()
        Frames.asked = best.refreshRate.roundToInt().coerceAtLeast(30)
        Frames.held = when {
            getSystemService(PowerManager::class.java).isPowerSaveMode -> "Battery saving is on: it holds the screen at 60."
            Frames.asked < 90 -> "The phone offers no more now: Android's settings, Display, Motion smoothness, Adaptive."
            else -> ""
        }
        window.attributes = window.attributes.apply {
            preferredDisplayModeId = best.modeId
            preferredRefreshRate = best.refreshRate
        }
    }

    // ================================================================================ messages on this phone
    private fun look() {
        notes = NotificationManagerCompat.from(this).areNotificationsEnabled()
        Api.notes = notes
    }

    fun register() {
        Push.register(this)?.let { Store.prove("push", false, it) }
        Push.hand()
    }

    /** One sentence, then Android's own question. Once by itself, right after connecting; later only from Settings. */
    private fun offerNotes() {
        if (notes || Build.VERSION.SDK_INT < 33 || Store.text("notes.asked") != null) return
        ask = Ask(
            "Messages on this phone?", "Axiom can tell you here when something needs you, or when a trade closes. Android asks you next whether it may.", "",
            "Which messages come here you choose in Telegram: /app.", "Yes", "Not now",
            onYes = {
                ask = null
                allowNotes()
            },
            onNo = {
                ask = null
                Store.put("notes.asked", "no")
            },
        )
    }

    /** Android's question; where it does not ask any more, its page of settings. */
    fun allowNotes() {
        val first = Store.text("notes.asked") != "yes"
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (first || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        ) {
            Store.put("notes.asked", "yes")
            allow.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            sounds()
        }
    }

    fun sounds() = startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))

    /** This phone goes. The server forgets it, and so does the phone; without an answer the phone forgets all the same. */
    fun leave() {
        ask = Ask(
            "Disconnect this phone?", "The app then shows nothing of ${Store.text("axiom") ?: "your Axiom"} any more. Axiom itself goes on as before. To connect again: /app in Telegram.", "", "",
            "Disconnect", "Cancel",
            onYes = {
                val base = Store.base
                val secret = Vault.secret
                ask = null
                Live.clear()
                Vault.secret = null
                Store.forget()
                Notes.seen(this)
                cover()
                tour = false
                ui.launch {
                    val gone = base != null && secret != null && withContext(Dispatchers.IO) { runCatching { Api.post("$base/api/bye", JSONObject(), secret) }.isSuccess }
                    words = if (gone) "Disconnected." else "This phone forgot your Axiom, but your server did not answer. Remove the phone there too: /app in Telegram."
                }
            },
            onNo = { ask = null },
        )
    }

    // ================================================================================ the way in
    private fun take(i: Intent?) {
        val u = i?.data ?: return
        i.data = null
        offer(u.toString())
    }

    fun paste() {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        offer(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString() ?: "")
    }

    /** axiomlite://pair?u=https://…&c=…&w=… , from the button or pasted. First the server is asked who it is; the code is not used up by that. */
    fun offer(text: String) {
        val u = Uri.parse(text.trim())
        val base = if (u.isHierarchical && u.scheme == "axiomlite") u.getQueryParameter("u")?.trimEnd('/') else null
        val code = if (base != null) u.getQueryParameter("c") else null
        if (base == null || code == null || !Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?/t/[0-9a-f]{32}").matches(base) || !Regex("[0-9a-f]{32}").matches(code)) {
            words = "That is not a code of an Axiom."
            return
        }
        val via = u.getQueryParameter("w") ?: "pasted"
        words = "Asking your Axiom"
        ui.launch {
            try {
                val a = withContext(Dispatchers.IO) { Api.post("$base/api/look", JSONObject().put("code", code)) }
                words = ""
                val who = a.getString("axiom")
                val other = if (Store.connected) "\n\nThis takes the place of the connection to ${Store.text("axiom") ?: "your present Axiom"}." else ""
                ask = Ask(
                    "Is this your Axiom?", "$who at ${Uri.parse(base).host}. The message with the button, in Telegram, must show these two words:", a.getString("words").uppercase(),
                    "Other words, or no message? Then it is not your Axiom.$other", "The same words", "Stop",
                    onYes = { connect(base, code, via, who) },
                    onNo = {
                        ask = null
                        words = "Stopped. Nothing was connected."
                    },
                )
            } catch (e: Exception) {
                words = "Not connected: ${e.message ?: "no answer"}"
            }
        }
    }

    /** His finger is the yes. Only then the code is used, and the answer is locked at once with the key his finger opened. */
    private fun connect(base: String, code: String, via: String, who: String) {
        if (asking) return
        val c = try {
            Vault.toSeal()
        } catch (_: Exception) {
            ask = null
            words = "This phone has no screen lock. Set one in Android's settings, then tap the button again."
            return
        }
        asking = true
        Vault.ask(this, "Connect to your Axiom?", Uri.parse(base).host ?: "", c) { open, how ->
            asking = false
            if (open == null) {
                words = how
                return@ask
            }
            ui.launch {
                try {
                    val present = if (Store.base == base) Vault.secret else null      // the present secret goes only to the address it belongs to
                    val a = withContext(Dispatchers.IO) {
                        Api.post("$base/api/pair", JSONObject().put("code", code).put("name", Build.MODEL.take(40)).put("key", Vault.newSigner()), present)
                    }
                    Live.clear()
                    Vault.seal(open, a.getString("secret"))
                    Store.put("base", base)
                    Store.put("axiom", who)
                    Store.put("vapid", a.getString("vapid"))
                    Store.put("endpoint", null as String?)
                    Store.put("endpoint.sent", null as String?)      // this server does not know the push address yet
                    cover()
                    ask = Ask(
                        "Connected", "Axiom has written in Telegram that a phone is connected. That message must show these two words:", a.getString("check").uppercase(),
                        "Other words? Then somebody else was faster: tap Not me in that message.", "The same words", "Not the same",
                        onYes = { done(via, how) },
                        onNo = {
                            Live.clear()
                            Vault.secret = null
                            Store.forget()
                            cover()
                            ask = null
                            locked = false
                            words = "This phone forgot the connection. In Telegram tap Not me, then send /app for a new button."
                        },
                    )
                } catch (e: Exception) {
                    ask = null
                    words = "Not connected: ${e.message ?: "no answer"}"
                }
            }
        }
    }

    private fun done(via: String, how: String) {
        ask = null
        locked = false
        words = ""
        Store.prove("connect", true, if (via == "pasted") "pasted" else "by the button, way $via")
        Store.prove("finger", how == "finger", how)
        Live.start()
        opened()
        register()
        offerNotes()
    }

    fun unlock() {
        if (asking || !Store.connected) return
        val c = Vault.toOpen()
        if (c == null) {
            Store.forget()
            Live.clear()
            cover()
            locked = false
            words = "The phone's fingerprints were changed. Connect once more: /app in Telegram."
            return
        }
        asking = true
        Vault.ask(this, "Axiom", "Open the app", c) { open, how ->
            asking = false
            if (open != null && Vault.unseal(open)) {
                locked = false
                words = ""
                Store.prove("finger", how == "finger", how)
                Live.start()
                Notes.seen(this)
                opened()
                Push.hand()
                offerNotes()
            } else {
                words = how
            }
        }
    }

    /** Tells the server that he himself opened the app: it gives a number, and the key that works only after his finger signs it. A failure changes nothing for him. */
    /** He has just allowed this app to update itself: then it does, without a second touch. */
    private fun goOnUpdating() {
        val want = Store.number("update.want")
        if (want == 0L || !packageManager.canRequestPackageInstalls()) return
        Store.put("update.want", 0L)
        if (System.currentTimeMillis() - want < 300_000) Api.scope.launch { Updater.run(applicationContext) }
    }

    private fun opened() {
        val base = Store.base ?: return
        val secret = Vault.secret ?: return
        goOnUpdating()
        Api.scope.launch {
            val said = try {
                val a = Api.post("$base/api/open", JSONObject(), secret)
                if (!a.optBoolean("ok")) {
                    val n = a.getString("number")
                    Api.post("$base/api/open", JSONObject().put("number", n).put("signed", Vault.sign("axiom-open:$n")), secret)
                }
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            withContext(Dispatchers.Main) { Store.prove("signed", said == null, said ?: "with the key in this phone") }
        }
    }
}
