package axiom.lite.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import axiom.lite.app.core.Api
import axiom.lite.app.core.Store
import axiom.lite.app.core.Vault
import axiom.lite.app.push.Push
import axiom.lite.app.ui.Root
import axiom.lite.app.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

/** Counts how the screen keeps up: every frame, and those that came later than the screen wanted them. Written down every 1200 frames (10 s of movement at 120 Hz). */
object Frames {
    var rate = 60
    private var all = 0
    private var late = 0

    fun one(m: FrameMetrics) {
        if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L) return
        val allowed = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE) else 1_000_000_000L / rate * 2
        all++
        if (m.getMetric(FrameMetrics.TOTAL_DURATION) > allowed) late++
        if (all % 1200 == 0) {
            val bad = late * 100.0 / all
            Store.prove("smooth", bad < 5, String.format(Locale.US, "%d Hz, %.1f%% late of %d pictures", rate, bad, all))
        }
    }
}

class MainActivity : ComponentActivity() {
    companion object {
        @Volatile
        var visible = false
    }

    private val ui = CoroutineScope(Dispatchers.Main)
    private var left = 0L

    /** Locked: only the door is drawn. */
    var locked by mutableStateOf(true)

    /** A connection that waits for his finger: address and code. */
    var wants by mutableStateOf<Pair<String, String>?>(null)
    var words by mutableStateOf("")
    private var asking = false
    private var via = ""

    private val meter = Window.OnFrameMetricsAvailableListener { _, m, _ -> Frames.one(m) }
    private var fresh = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        // (the real app sets FLAG_SECURE here: nothing in the app switcher. Not in the test, so that he can send pictures of it)
        window.addOnFrameMetricsAvailableListener(meter, Handler(Looper.getMainLooper()))
        Updater.arrived()
        locked = Store.connected && Vault.secret == null
        setContent { Root(this) }
        take(intent)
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
        if (Store.connected && left > 0 && System.currentTimeMillis() - left > 60_000) {
            Vault.secret = null
            locked = true
        }
        fresh = true
    }

    override fun onResume() {
        super.onResume()
        if (fresh && locked && wants == null) unlock()      // asked once each time the app comes up, not again after a "cancel"
        fresh = false
    }

    override fun onStop() {
        visible = false
        left = System.currentTimeMillis()
        super.onStop()
    }

    /** The highest rate this screen has at its present size (the two screens of a Fold are different ones). */
    fun fastest() {
        @Suppress("DEPRECATION")
        val d = (if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay) ?: return
        val now = d.mode
        val best = d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate } ?: now
        Frames.rate = best.refreshRate.toInt().coerceAtLeast(30)
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    // ---- the way in
    private fun take(i: Intent?) {
        val u = i?.data ?: return
        i.data = null
        offer(u.toString())
    }

    /** axiomlite://pair?u=https://…&c=…&w=… , from the button or pasted. */
    fun offer(text: String) {
        val u = Uri.parse(text.trim())
        val base = if (u.isHierarchical && u.scheme == "axiomlite") u.getQueryParameter("u")?.trimEnd('/') else null
        val code = if (base != null) u.getQueryParameter("c") else null
        if (base == null || code == null || !Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?/a/[0-9a-f]{32}").matches(base) || !Regex("[0-9a-f]{32}").matches(code)) {
            words = "That is not a code of an Axiom."
            return
        }
        via = u.getQueryParameter("w") ?: "pasted"
        wants = base to code
        connect()
    }

    /** His finger is the yes. Only then the code is used, and the answer is locked at once with the key his finger opened. */
    fun connect() {
        val (base, code) = wants ?: return
        if (asking) return
        val c = try {
            Vault.toSeal()
        } catch (_: Exception) {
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
            words = "Connecting"
            ui.launch {
                try {
                    val a = withContext(Dispatchers.IO) { Api.post("$base/api/pair", JSONObject().put("code", code).put("name", Build.MODEL.take(40))) }
                    Vault.seal(open, a.getString("secret"))
                    Store.put("base", base)
                    Store.put("vapid", a.getString("vapid"))
                    Store.put("endpoint.sent", null as String?)      // this server does not know the push address yet
                    wants = null
                    locked = false
                    words = ""
                    Store.prove("connect", true, if (via == "pasted") "pasted" else "by the button, way $via")
                    Store.prove("finger", how == "finger", how)
                    Push.register(this@MainActivity)?.let { Store.prove("push", false, it) }
                } catch (e: Exception) {
                    wants = null
                    words = "Not connected: ${e.message ?: "no answer"}"
                    if (!Store.connected) Store.forget()
                }
            }
        }
    }

    fun unlock() {
        if (asking || !Store.connected) return
        val c = Vault.toOpen()
        if (c == null) {
            Store.forget()
            locked = false
            words = "The phone's fingerprints were changed. Connect once more."
            return
        }
        asking = true
        Vault.ask(this, "Axiom", "Open the app", c) { open, how ->
            asking = false
            if (open != null && Vault.unseal(open)) {
                locked = false
                words = ""
                Store.prove("finger", how == "finger", how)
                Push.hand()
            } else {
                words = how
            }
        }
    }
}
