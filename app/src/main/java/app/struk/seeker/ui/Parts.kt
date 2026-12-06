@file:OptIn(ExperimentalMaterial3Api::class)

package app.struk.seeker.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.struk.seeker.R
import app.struk.seeker.data.Format
import app.struk.seeker.ui.theme.InnerShape
import app.struk.seeker.ui.theme.SlipType
import app.struk.seeker.ui.theme.SurfaceShape
import app.struk.seeker.ui.theme.strukColors
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToInt

/** True when the system has animations removed (animator duration scale 0): everything lands at once. */
val LocalReduceMotion = compositionLocalOf { false }

/** The slip is this wide at most; wider screens centre it. */
val PaperMaxWidth = 440.dp
val PaperMargin = 20.dp
val ToothWidth = 10.dp
val ToothDepth = 5.dp

/** The band under the top bar that holds the printer slot; paper comes out at its middle. */
val SlotBand = 16.dp

// Haptics: platform constants only, with the nearest older constant below the API that added each.

class Haptics(private val view: View) {
    fun tick() = perform(if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK)
    fun confirm() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)
    fun reject() = perform(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
    private fun perform(constant: Int) {
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val view = LocalView.current
    return remember(view) { Haptics(view) }
}

// Paper

/** A till slip: straight top (it sits in the slot), perforated bottom edge. */
fun paperPath(size: Size, tooth: Float, depth: Float): Path = Path().apply {
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width, size.height - depth)
    val teeth = max(1, (size.width / tooth).roundToInt())
    val w = size.width / teeth
    for (i in 0 until teeth) {
        val x = size.width - i * w
        lineTo(x - w / 2, size.height)
        lineTo(x - w, size.height - depth)
    }
    close()
}

/** Paper fill with a hairline edge. Content should leave [ToothDepth] free at the bottom. */
fun Modifier.paper(paper: Color, line: Color): Modifier = drawBehind {
    val path = paperPath(size, ToothWidth.toPx(), ToothDepth.toPx())
    drawPath(path, paper)
    drawPath(path, line, style = Stroke(1.dp.toPx()))
}

/** The printer slot: a dark slit the paper comes out of. In dark a hairline lip keeps it readable. */
@Composable
fun Slot(modifier: Modifier = Modifier) {
    val c = strukColors
    Canvas(modifier.fillMaxWidth().height(SlotBand)) {
        // Above the slit is plain ground: paper scrolling up disappears into the slot.
        drawRect(c.ground, size = Size(size.width, size.height / 2))
        val inset = (PaperMargin - 10.dp).toPx()
        val slotWidth = (size.width - 2 * inset).coerceAtMost((PaperMaxWidth + 20.dp).toPx())
        val left = (size.width - slotWidth) / 2
        val h = 6.dp.toPx()
        val top = (size.height - h) / 2
        val radius = androidx.compose.ui.geometry.CornerRadius(h / 2)
        drawRoundRect(c.slotLip, Offset(left, top), Size(slotWidth, h + 1.dp.toPx()), radius)
        drawRoundRect(c.slot, Offset(left, top), Size(slotWidth, h), radius)
    }
}

/** A dashed hairline, as a till prints between blocks. */
@Composable
fun DashedRule(modifier: Modifier = Modifier) {
    val color = strukColors.outline
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color,
            Offset(0f, size.height / 2),
            Offset(size.width, size.height / 2),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
        )
    }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    val color = strukColors.line
    Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx())
    }
}

// Stamps

/**
 * A stamp pressed on paper: sentence case, mono, a ruled edge, a few degrees off level.
 * [progress] 0 to 1 lands it (scale 1.12 to 1 with fade); 1 is the stamp at rest.
 */
@Composable
fun Stamp(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    progress: () -> Float = { 1f },
    style: TextStyle = SlipType.stamp,
    edge: Dp = 1.5.dp,
    tilt: Float = -3f,
    from: Float = 1.12f,
) {
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .graphicsLayer {
                val p = progress()
                val s = from + (1f - from) * p
                scaleX = s
                scaleY = s
                alpha = p.coerceIn(0f, 1f)
                rotationZ = tilt
            }
            .border(edge, color, InnerShape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

// Touch targets

/**
 * Gives a compact mark a 48 dp tall touch target without changing the row it sits in: the content
 * is measured at least 48 dp tall but takes only its own height in the row, so the target overflows
 * evenly above and below one line of text. Rows that use it are kept 48 dp apart from each other.
 */
fun Modifier.tallTarget(): Modifier = layout { measurable, constraints ->
    val natural = measurable.minIntrinsicHeight(constraints.maxWidth)
    val target = max(48.dp.roundToPx(), natural)
    val placeable = measurable.measure(constraints.copy(minHeight = target, maxHeight = max(target, constraints.maxHeight)))
    layout(placeable.width, natural) { placeable.place(0, (natural - placeable.height) / 2) }
}

// Copy

private fun copyToClipboard(context: Context, label: String, value: String) {
    // Addresses and hashes are public: no sensitive flag, so Android 13+ shows its own confirmation.
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, value))
}

/**
 * A middle-truncated address or hash. Tap copies the full value (a tick; "Copied" in place on
 * Android 12 and lower, where the system says nothing); press and hold shows the full value.
 */
@Composable
fun CopyValue(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    style: TextStyle = SlipType.body,
) {
    val c = strukColors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var copies by remember { mutableIntStateOf(0) }
    val copied = remember { Animatable(0f) }
    val reduce = LocalReduceMotion.current
    LaunchedEffect(copies) {
        if (copies > 0 && Build.VERSION.SDK_INT < 33) {
            if (reduce) copied.snapTo(1f) else copied.animateTo(1f, tween(150))
            delay(1_500)
            if (reduce) copied.snapTo(0f) else copied.animateTo(0f, tween(150))
        }
    }
    val description = stringResource(R.string.copy_value, label)
    FullValueTooltip(value, modifier) {
        Row(
            modifier = Modifier
                .tallTarget()
                .clip(InnerShape)
                .clickable(role = Role.Button, onClickLabel = description) {
                    copyToClipboard(context, label, value)
                    haptics.tick()
                    copies++
                }
                .padding(horizontal = 4.dp)
                .semantics { contentDescription = "$label $value" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Icon(StrukIcons.Copy, null, Modifier.size(14.dp), tint = c.muted)
            Box(Modifier.padding(start = 6.dp), contentAlignment = Alignment.CenterEnd) {
                Text(Format.middle(value), style = style, color = c.ink, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = 1f - copied.value })
                // Same box, so the width stays the address's and nothing shifts.
                Text(stringResource(R.string.copy_done), style = style, color = c.ink, maxLines = 1, modifier = Modifier.graphicsLayer { alpha = copied.value })
            }
        }
    }
}

/** A middle-truncated value that opens something (a post, a transaction); hold shows it in full. */
@Composable
fun LinkValue(
    shown: String,
    full: String,
    description: String,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = SlipType.body,
) {
    val c = strukColors
    FullValueTooltip(full, modifier) {
        Row(
            modifier = Modifier
                .tallTarget()
                .clip(InnerShape)
                .clickable(role = Role.Button, onClickLabel = description, onClick = onOpen)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            // The mark sits on the first line when the value wraps. A slash is no place to break:
            // "t.me/" alone on a line reads as a broken link, so a long name breaks inside itself.
            Row(verticalAlignment = Alignment.Top) {
                Icon(StrukIcons.External, null, Modifier.padding(top = 3.dp).size(14.dp), tint = c.accent)
                Text(shown.replace("/", "/\u2060"), style = style, color = c.accent, textAlign = TextAlign.End, modifier = Modifier.weight(1f, fill = false).padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun FullValueTooltip(full: String, modifier: Modifier, content: @Composable () -> Unit) {
    val c = strukColors
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = {
            PlainTooltip(containerColor = c.ink, contentColor = c.onInk, shape = InnerShape) {
                Text(full, style = SlipType.note)
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content,
    )
}

// Buttons: one shape, ink for work, the accent for the user's own stamp and for links.

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
private val ButtonText = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)

@Composable
fun InkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, accent: Boolean = false) {
    val c = strukColors
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = SurfaceShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (accent) c.accent else c.ink,
            contentColor = if (accent) c.onAccent else c.onInk,
            disabledContainerColor = c.line,
            disabledContentColor = c.muted,
        ),
        contentPadding = ButtonPadding,
    ) { Text(text, style = ButtonText, textAlign = TextAlign.Center) }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) {
    val c = strukColors
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        enabled = enabled,
        shape = SurfaceShape,
        border = BorderStroke(1.dp, c.outline),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink, disabledContentColor = c.muted),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = strukColors
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp),
        shape = SurfaceShape,
        colors = ButtonDefaults.textButtonColors(contentColor = c.accent),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(18.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
