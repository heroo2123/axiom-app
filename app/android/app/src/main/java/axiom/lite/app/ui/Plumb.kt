package axiom.lite.app.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** One drawing of the sign on a grid of 48: the frame, what hangs in it, and the height of the point it hangs from. */
private class Drawn(frame: String, vararg hangs: String, val point: Float) {
    val frame: Path = PathParser().parsePathString(frame).toPath()
    val hangs: List<Path> = hangs.map { PathParser().parsePathString(it).toPath() }
}

// the same lines as brand/make.py in Axiom's own repository: large from 40 up, medium below
private val LARGE by lazy {
    Drawn("M18.9 5H29.1L44 42H37.5L24 10.57L10.5 42H4Z", "M21.3 9.7A2.7 2.7 0 1 0 26.7 9.7A2.7 2.7 0 1 0 21.3 9.7Z", "M22.7 9.7H25.3V31H22.7Z", "M24 42L19.83 36.67A5.3 5.3 0 1 1 28.17 36.67Z", point = 9.7f)
}
private val MEDIUM by lazy { Drawn("M19.5 4H28.5L45.5 44H37.5L24 11.5L10.5 44H2.5Z", "M22.2 13.5H25.8V32H22.2Z", "M24 44L19.05 36.80A6 6 0 1 1 28.95 36.80Z", point = 13f) }

/** He may have switched movement off in Android: then the weight simply hangs. */
val moves: Boolean get() = ValueAnimator.areAnimatorsEnabled()

/**
 * Axiom's sign, PLUMB. The weight means something: it swings while something is on its way ([busy]) and hangs still when it is there. [enter]: it swings in once, the frame
 * stands already. Every movement ends in less than 0.7 seconds after its reason has ended.
 */
@Composable
fun Plumb(p: Palette, size: Int, busy: Boolean = false, enter: Boolean = false) {
    val d = if (size >= 40) LARGE else MEDIUM
    val far = if (size >= 40) 8f else 6f      // further, and it would touch the frame
    val turn = remember { Animatable(if (enter && moves) far else 0f) }
    val seen = remember { Animatable(if (enter && moves) 0f else 1f) }
    LaunchedEffect(busy) {
        if (!moves) {
            seen.snapTo(1f)
            turn.snapTo(0f)
            return@LaunchedEffect
        }
        if (seen.value < 1f) {
            delay(60)      // the first picture of Android fades away meanwhile
            seen.animateTo(1f, tween(90, easing = LinearEasing))
        }
        if (busy) {
            var to = if (turn.value > 0f) -far else far
            while (isActive) {
                turn.animateTo(to, tween(700, easing = FastOutSlowInEasing))
                to = -to
            }
        } else {
            val a = turn.value
            if (a != 0f) {
                turn.animateTo(0f, keyframes {
                    durationMillis = 530
                    a at 0 using FastOutSlowInEasing
                    -a * 0.6f at 190 using FastOutSlowInEasing
                    a * 0.28f at 360 using FastOutSlowInEasing
                    -a * 0.08f at 460 using FastOutSlowInEasing
                    0f at 530
                })
            }
        }
    }
    Canvas(Modifier.size(size.dp)) {
        withTransform({ scale(this@Canvas.size.width / 48f, this@Canvas.size.width / 48f, Offset.Zero) }) {
            drawPath(d.frame, p.ink)
            rotate(turn.value, Offset(24f, d.point)) {
                for (x in d.hangs) drawPath(x, p.acc, alpha = seen.value)
            }
        }
    }
}
