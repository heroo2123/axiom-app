package axiom.lite.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import axiom.lite.app.R
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** The only springs there are (app/PLAN.md 3a): ratio = damping / (2 * sqrt(stiffness)). */
object Springs {
    fun <T> snap(): AnimationSpec<T> = spring(dampingRatio = 0.83f, stiffness = 420f)
    fun <T> page(): AnimationSpec<T> = spring(dampingRatio = 0.89f, stiffness = 300f)
    fun <T> sheet(): AnimationSpec<T> = spring(dampingRatio = 0.85f, stiffness = 290f)
    /** Between a row and its page: no overshoot, and it rests only when less than a pixel is left (the usual 0.01 would jump 23 pixels at the end). */
    fun grow(): AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = 0.0004f)
    fun shrink(): AnimationSpec<Float> = spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = 0.0004f)
    fun <T> line(): AnimationSpec<T> = spring(dampingRatio = 0.92f, stiffness = 170f)
    fun <T> soft(): AnimationSpec<T> = spring(dampingRatio = 0.96f, stiffness = 120f)
}

class Palette(
    val bg: Color, val card: Color, val ink: Color, val mut: Color, val line: Color, val soft: Color,
    val acc: Color, val accInk: Color, val accSoft: Color, val up: Color, val down: Color, val btc: Color, val dark: Boolean,
)

val Night = Palette(
    Color(0xFF0A0D10), Color(0xFF14191E), Color(0xFFEEF2F5), Color(0xFF98A4AF), Color(0xFF262E35), Color(0xFF1D242A),
    Color(0xFF62A8FF), Color(0xFF06121F), Color(0xFF14283F), Color(0xFF5FE0B0), Color(0xFFF0555C), Color(0xFFF7931A), true,
)
val Day = Palette(
    Color(0xFFF2F4F6), Color(0xFFFFFFFF), Color(0xFF0E1216), Color(0xFF59636D), Color(0xFFDFE4E8), Color(0xFFE9EDF0),
    Color(0xFF0B5FD0), Color(0xFFFFFFFF), Color(0xFFDBE8FA), Color(0xFF0C8259), Color(0xFFB3202C), Color(0xFFC96A00), false,
)

@OptIn(ExperimentalTextApi::class)
private fun geist(w: FontWeight) = Font(resId = R.font.geist, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

val Geist = FontFamily(geist(FontWeight.Normal), geist(FontWeight.Medium), geist(FontWeight.SemiBold))

fun style(
    c: Color, size: Float, weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Start, tight: Float = 0f, height: Float = 1.4f,
) = TextStyle(
    color = c, fontSize = size.sp, fontWeight = weight, fontFamily = Geist, textAlign = align, lineHeight = (size * height).sp,
    letterSpacing = (size * tight).sp, fontFeatureSettings = "tnum",
)

/** Text in the app's one typeface, digits of equal width. */
@Composable
fun T(
    text: String, c: Color, modifier: Modifier = Modifier, size: Float = 15f, weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE, tight: Float = 0f, height: Float = 1.4f, least: Int = 1,
) {
    BasicText(text = text, modifier = modifier, style = style(c, size, weight, align, tight, height), overflow = TextOverflow.Ellipsis, maxLines = lines, minLines = least)
}

private val two = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
private val one = DecimalFormat("#,##0.0", DecimalFormatSymbols(Locale.US))
private val none = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
fun num(v: Double, d: Int = 2): String = (if (v < 0) "\u2212" else "") + (if (d == 0) none else if (d == 1) one else two).format(abs(v))
fun signed(v: Double, d: Int = 2): String = (if (v > 0.004) "+" else "") + num(v, d)
private val fine = DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale.US))
fun amount(v: Double): String = fine.format(v)
fun price(v: Double): String = if (abs(v) < 1) fine.format(v) else num(v, if (abs(v) < 1000) 2 else 0)

@Composable
fun Card(p: Palette, modifier: Modifier = Modifier, pad: PaddingValues = PaddingValues(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.card).padding(pad), content = content)
}

fun Modifier.pill(c: Color, r: Dp = 10.dp): Modifier = this.clip(RoundedCornerShape(r)).background(c)

/** The few knocks of the phone. */
object Knock {
    fun tick(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    fun tap(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun yes(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
    }

    fun no(v: View) {
        v.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    }
}
