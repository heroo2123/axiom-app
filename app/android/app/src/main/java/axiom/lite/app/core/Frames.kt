package axiom.lite.app.core

import android.os.Build
import android.view.FrameMetrics
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * How the screen keeps up while something moves. Android reports every picture with the time it took and the time it had; the ones of a movement are counted under
 * its name. Counted beside the main thread and kept in memory only: a meter that wrote to the phone's storage would cost the very pictures it counts.
 */
object Frames {
    class Count {
        @Volatile var all = 0
        @Volatile var late = 0
        @Volatile var worst = 0L
    }

    private class Span(val name: String, val from: Long, @Volatile var to: Long = Long.MAX_VALUE)

    val counts = ConcurrentHashMap<String, Count>()

    @Volatile var rate = 60

    @Volatile private var spans: List<Span> = emptyList()

    val names = listOf("open" to "Opening a position", "back" to "Going back", "scroll" to "Scrolling", "finger" to "Finger on the chart", "period" to "Changing the period", "chart" to "Full-screen chart")

    @Synchronized
    fun begin(name: String) {
        end()
        spans = (spans + Span(name, System.nanoTime())).takeLast(6)
    }

    @Synchronized
    fun end() {
        spans.lastOrNull()?.let { if (it.to == Long.MAX_VALUE) it.to = System.nanoTime() }
    }

    fun one(m: FrameMetrics) {
        if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) != 0L) return
        val at = m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
        val s = spans.lastOrNull { at >= it.from && at <= it.to } ?: return
        val took = m.getMetric(FrameMetrics.TOTAL_DURATION)
        val had = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE) else 2_000_000_000L / rate
        val c = counts.getOrPut(s.name) { Count() }
        c.all++
        if (took > had) c.late++
        if (took > c.worst) c.worst = took
    }

    fun line(name: String): String {
        val c = counts[name] ?: return "not measured yet"
        return String.format(Locale.US, "%d pictures, %d late, slowest %.0f ms", c.all, c.late, c.worst / 1e6)
    }

    /** Written down when he looks at the test page or leaves the app: enough pictures, and under 5 % late. */
    fun prove() {
        val all = counts.values.sumOf { it.all }
        val late = counts.values.sumOf { it.late }
        if (all >= 400) Store.prove("smooth", late * 20 < all, String.format(Locale.US, "%d Hz, %d late of %d pictures", rate, late, all))
    }
}
