package axiom.lite.app.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import axiom.lite.app.R
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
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
    Color(0xFF0B5FD0), Color(0xFFFFFFFF), Color(0xFFDBE8FA), Color(0xFF0A7A53), Color(0xFFB3202C), Color(0xFFC96A00), false,
)

@OptIn(ExperimentalTextApi::class)
private fun geist(w: FontWeight) = Font(resId = R.font.geist, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))

val Geist = FontFamily(geist(FontWeight.Normal), geist(FontWeight.Medium), geist(FontWeight.SemiBold))

fun style(
    c: Color, size: Float, weight: FontWeight = FontWeight.Normal, align: TextAlign = TextAlign.Start, tight: Float = 0f, height: Float = 1.4f,
) = TextStyle(
    color = c, fontSize = size.sp, fontWeight = weight, fontFamily = Geist, textAlign = align, lineHeight = (size * height).sp,
    letterSpacing = (size * tight).sp, fontFeatureSettings = "tnum", lineBreak = if (align == TextAlign.Center) LineBreak.Heading else LineBreak.Unspecified,      // in the middle all lines are about equally long: no word stands alone under the others
)

/** Text in the app's one typeface, digits of equal width. */
@Composable
fun T(
    text: String, c: Color, modifier: Modifier = Modifier, size: Float = 15f, weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Start, lines: Int = Int.MAX_VALUE, tight: Float = 0f, height: Float = 1.4f, least: Int = 1,
) {
    BasicText(text = typo(text), modifier = modifier, style = style(c, size, weight, align, tight, height), overflow = TextOverflow.Ellipsis, maxLines = lines, minLines = least)
}

private val less = Regex("(?<![\\w)\\]\u2019'.:/-])-(?=[$\u20ac]?\\d)")
private val mark = Regex("(?<=\\p{L})'(?=\\p{L})")

/** The one way every word of the app is set, wherever it comes from: a real minus before a number and a round apostrophe. */
fun typo(t: String): String {
    val a = if ('-' in t) less.replace(t, "\u2212") else t
    return if ('\'' in a) mark.replace(a, "\u2019") else a
}

private val two = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.US))
private val one = DecimalFormat("#,##0.0", DecimalFormatSymbols(Locale.US))
private val none = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
fun num(v: Double, d: Int = 2): String = (if (v < (if (d == 0) -0.5 else if (d == 1) -0.05 else -0.005)) "\u2212" else "") + (if (d == 0) none else if (d == 1) one else two).format(abs(v))      // (nothing is never "-0")
fun signed(v: Double, d: Int = 2): String = (if (v > 0.004) "+" else "") + num(v, d)
private val fine = DecimalFormat("#,##0.######", DecimalFormatSymbols(Locale.US))

/** How much of a coin: four digits that say something are enough to read; the card that asks for his yes has all of them. */
fun amount(v: Double): String = fine.format(if (abs(v) >= 1000 || !v.isFinite()) Math.rint(v) else BigDecimal(v).round(MathContext(4, RoundingMode.HALF_UP)).toDouble())
fun exact(v: Double): String = fine.format(v)
fun price(v: Double): String = if (abs(v) < 1) fine.format(v) else num(v, if (abs(v) < 1000) 2 else 0)


/** A number at the side of a picture: as many digits as the picture is high, none for show. */
fun axis(v: Double, span: Double): String {
    if (span < 0.2) return price(v)
    val d = if (span >= 20) 0 else if (span >= 2) 1 else 2
    return if (abs(v) < (if (d == 0) 0.5 else if (d == 1) 0.05 else 0.005)) "0" else num(v, d)
}

/** The server's words without the signs that the chat puts before them. */
fun plain(t: String): String = t.trimStart().dropWhile { !it.isLetterOrDigit() && it !in "+-\u2212\u00b1(/\"\u201c@$" }.ifEmpty { t }

/** A long text shows its beginning; the rest comes with one touch. [more]: what else there is to say, under it, also only after the touch. */
@Composable
fun LongText(p: Palette, text: String, c: Color, modifier: Modifier = Modifier, ty: Ty = Ty.TEXT, lines: Int = 6, more: String = "") {
    val long = text.length > lines * 48
    if (!long && more.isEmpty()) return Tx(ty, text, c, modifier)
    var all by rememberSaveable(text) { mutableStateOf(false) }
    Column(modifier) {
        Tx(ty, text, c, lines = if (all || !long) Int.MAX_VALUE else lines)
        if (all && more.isNotEmpty()) Tx(ty, more, p.mut, Modifier.padding(top = 8.dp))
        Box(Modifier.padding(top = 8.dp).widthIn(min = Std.TOUCH), contentAlignment = Alignment.CenterStart) {      // as high as its words; what can be touched goes 12 further
            Box(Modifier.matchParentSize().requiredHeight(Std.TOUCH).touch(p, if (all) "Show less" else "Read all", out = 8.dp) { all = !all })
            Tx(Ty.ROW, if (all) "Show less" else "Read all", p.acc)
        }
    }
}

/** On Home the light behind the top shines a little through the cards, and their upper edge catches it. */
val LocalGlass = staticCompositionLocalOf { false }

private fun Modifier.glass(p: Palette): Modifier = this.clip(RoundedCornerShape(Std.ROUND)).drawWithCache {
    val round = CornerRadius(Std.ROUND.toPx())
    fun card(down: Float) = Path().apply { addRoundRect(RoundRect(0f, down, size.width, size.height + down, round)) }
    val edge = Path.combine(PathOperation.Difference, card(0f), card(1.dp.toPx()))
    onDrawBehind {
        drawRect(p.card, alpha = 0.88f)
        drawPath(edge, p.ink, alpha = 0.05f)
    }
}

@Composable
fun Card(p: Palette, modifier: Modifier = Modifier, pad: PaddingValues = PaddingValues(Std.INNER), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().then(if (LocalGlass.current) Modifier.glass(p) else Modifier.pill(p.card, Std.ROUND)).padding(pad), content = content)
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
