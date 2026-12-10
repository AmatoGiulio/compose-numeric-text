package com.numerictext.compose

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import java.util.Locale

/** Opt in to Numeric Text on [Text]. This marker is resolved into a drawing node by [Text]. */
fun Modifier.animateNumericText(
    locale: Locale? = null,
    countsDown: Boolean? = null,
): Modifier = animateNumericText(locale, countsDown, responsive = false)

/** When [responsive] is true, start each roll as soon as the new value is drawn. */
fun Modifier.animateNumericText(
    locale: Locale? = null,
    countsDown: Boolean? = null,
    responsive: Boolean,
): Modifier = animateNumericText(locale, countsDown, responsive, animateInitial = false)

/** Opt into rolling the first numeric value into view when the text enters composition. */
fun Modifier.animateNumericText(
    locale: Locale? = null,
    countsDown: Boolean? = null,
    responsive: Boolean = false,
    animateInitial: Boolean,
): Modifier = then(NumericTextMarker(locale, countsDown, responsive, animateInitial))

private data class NumericTextMarker(
    val locale: Locale?,
    val countsDown: Boolean?,
    val responsive: Boolean,
    val animateInitial: Boolean,
) : ModifierNodeElement<UnboundMarkerNode>() {
    override fun create() = UnboundMarkerNode()
    override fun update(node: UnboundMarkerNode) = Unit
    override fun InspectorInfo.inspectableProperties() { name = "animateNumericText" }
}

private class UnboundMarkerNode : Modifier.Node() {
    override fun onAttach() {
        android.util.Log.w("NumericText", "Use com.numerictext.compose.Text or the explicit onTextLayout bridge.")
    }
}

/**
 * Material 3 Text with opt-in numeric content transitions. Same String API, same underlying
 * composable and layout callback, no custom text measurement at rest.
 *
 * The animation is applied inside all caller modifiers, immediately outside the text renderer.
 * Only single-line, non-overflowing, plain numeric strings are animated in this version.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    val marker = modifier.foldIn<NumericTextMarker?>(null) { acc, element ->
        if (element is NumericTextMarker) element else acc
    }
    val base = if (marker != null) modifier.foldIn<Modifier>(Modifier) { acc, element ->
        if (element is NumericTextMarker) acc else acc.then(element)
    } else modifier
    val resolvedColor = when {
        color.isSpecified -> color
        style.color.isSpecified -> style.color
        else -> LocalContentColor.current
    }
    val transition = if (marker != null) rememberNumericTextTransition() else null
    val animationModifier = if (transition != null && marker != null) {
        base.then(NumericTextElement(
            transition, resolvedColor,
            marker.locale ?: Locale.getDefault(Locale.Category.FORMAT),
            marker.countsDown,
            marker.responsive,
            marker.animateInitial,
        ))
    } else base
    val layoutCallback: ((TextLayoutResult) -> Unit)? = if (transition == null) {
        onTextLayout
    } else {
        { layout: TextLayoutResult ->
            transition.onTextLayout(layout)
            onTextLayout?.invoke(layout)
        }
    }
    MaterialText(
        text = text,
        modifier = animationModifier,
        color = color, fontSize = fontSize, fontStyle = fontStyle, fontWeight = fontWeight,
        fontFamily = fontFamily, letterSpacing = letterSpacing, textDecoration = textDecoration,
        textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap,
        maxLines = maxLines, minLines = minLines, style = style,
        onTextLayout = layoutCallback,
    )
}

/** Explicit bridge for users who prefer the official Material3 Text or Foundation BasicText. */
class NumericTextTransition internal constructor() {
    internal var latest: TextLayoutResult? = null
        private set
    internal var listener: (() -> Unit)? = null
    fun onTextLayout(result: TextLayoutResult) {
        latest = result
        listener?.invoke()
    }
}

@Composable
fun rememberNumericTextTransition(): NumericTextTransition = remember { NumericTextTransition() }

/** Use with `onTextLayout = transition::onTextLayout` on the underlying text composable. */
fun Modifier.animateNumericText(
    transition: NumericTextTransition,
    color: Color = Color.Unspecified,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT),
    countsDown: Boolean? = null,
): Modifier = animateNumericText(transition, color, locale, countsDown, responsive = false)

/** Layout bridge with optional immediate retargeting for values driven by user input. */
fun Modifier.animateNumericText(
    transition: NumericTextTransition,
    color: Color = Color.Unspecified,
    locale: Locale = Locale.getDefault(Locale.Category.FORMAT),
    countsDown: Boolean? = null,
    responsive: Boolean,
): Modifier = then(NumericTextElement(transition, color, locale, countsDown, responsive))
