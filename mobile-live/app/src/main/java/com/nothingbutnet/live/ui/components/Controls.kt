package com.nothingbutnet.live.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothingbutnet.live.ui.theme.CalSansDisplay
import com.nothingbutnet.live.ui.theme.CameraGlass
import com.nothingbutnet.live.ui.theme.Chalk
import com.nothingbutnet.live.ui.theme.Down
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.EmberDeep
import com.nothingbutnet.live.ui.theme.EmberLight
import com.nothingbutnet.live.ui.theme.Inter
import com.nothingbutnet.live.ui.theme.Silver
import com.nothingbutnet.live.ui.theme.Smoke

/** Everything that can be pressed gives a little under the finger, as the website's buttons do. */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    label: String? = null,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.96f else 1f, tween(if (pressed) 90 else 220, easing = EaseOut), label = "press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }.clickable(source, indication = null, enabled = enabled, onClickLabel = label, role = role, onClick = onClick)
}

/**
 * PRIMARY is the website's ember gradient pill. SECONDARY is its frosted pill. OVERLAY is the frosted
 * pill made dense enough to sit on the camera picture. DANGER and DANGER_SOLID are for deleting.
 */
enum class ButtonStyle { PRIMARY, SECONDARY, OVERLAY, DANGER, DANGER_SOLID }

private val Pill = RoundedCornerShape(percent = 50)

/** The website's dark secondary pill: navy glass, a little lighter than the page. */
private val SecondaryFill = Color(0xFF1E1E2F).copy(alpha = 0.72f)

@Composable
fun NbnButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    trailing: ImageVector? = null,
    compact: Boolean = false,
    busy: Boolean = false,
    description: String? = null,
) {
    val solid = style == ButtonStyle.PRIMARY || style == ButtonStyle.DANGER_SOLID
    val glow = when (style) {
        ButtonStyle.PRIMARY -> Ember
        ButtonStyle.DANGER_SOLID -> Down
        else -> Color.Transparent
    }
    // A solid button that cannot be pressed yet goes grey rather than a faded orange, which looks muddy.
    val waiting = solid && !enabled
    val content = when {
        waiting -> Smoke
        style == ButtonStyle.DANGER -> Down
        else -> Chalk
    }
    Row(
        modifier
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .pressable(enabled && !busy, onClick = onClick)
            .graphicsLayer { alpha = if (enabled || waiting) 1f else 0.42f }
            .then(if (solid && enabled) Modifier.shadow(if (compact) 8.dp else 14.dp, Pill, ambientColor = glow, spotColor = glow) else Modifier)
            .clip(Pill)
            .then(
                when {
                    waiting -> Modifier.background(Color.White.copy(alpha = 0.06f)).border(1.dp, Color.White.copy(alpha = 0.10f), Pill)
                    else -> when (style) {
                    ButtonStyle.PRIMARY -> Modifier.background(Brush.linearGradient(listOf(Color(0xFFE5571F), Ember, EmberDeep)))
                    ButtonStyle.DANGER_SOLID -> Modifier.background(Brush.linearGradient(listOf(Color(0xFFEF5350), Color(0xFFC62828))))
                    ButtonStyle.SECONDARY -> Modifier.background(SecondaryFill).border(1.dp, Color.White.copy(alpha = 0.16f), Pill)
                    ButtonStyle.OVERLAY -> Modifier.background(CameraGlass).border(1.dp, Color.White.copy(alpha = 0.18f), Pill)
                    ButtonStyle.DANGER -> Modifier.background(Down.copy(alpha = 0.08f)).border(1.dp, Down.copy(alpha = 0.32f), Pill)
                    }
                },
            )
            .then(if (solid && !waiting) Modifier.volumetric() else Modifier)
            .defaultMinSize(minHeight = if (compact) 44.dp else 56.dp)
            .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = if (compact) 10.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) Spinner(content, 18.dp)
        else if (icon != null) Icon(icon, null, Modifier.size(if (compact) 18.dp else 20.dp), tint = content)
        Text(
            text,
            // A fuller description replaces the short label for screen readers rather than adding to it.
            if (description != null) Modifier.clearAndSetSemantics { } else Modifier,
            style = if (compact) MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp) else MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null && !busy) Icon(trailing, null, Modifier.size(18.dp), tint = content.copy(alpha = 0.9f))
    }
}

/** The light catching the top edge of a solid button and the shade under its lower edge. */
private fun Modifier.volumetric() = drawWithContent {
    drawContent()
    val r = size.height / 2
    drawRoundRect(
        Brush.verticalGradient(0f to Color.White.copy(alpha = 0.38f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.18f)),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(r),
        style = Stroke(1.5.dp.toPx()),
    )
}

/** The website's round nav buttons. [overlay] makes them dense enough for the camera picture. */
@Composable
fun CircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    active: Boolean = false,
    size: Dp = 48.dp,
) {
    Box(
        modifier
            .semantics { contentDescription = label }
            .pressable(onClick = onClick)
            .size(size)
            .clip(CircleShape)
            .background(
                when {
                    active -> Brush.linearGradient(listOf(Color(0xFFE5571F), EmberDeep))
                    overlay -> SolidColor(CameraGlass)
                    else -> SolidColor(Color.White.copy(alpha = 0.06f))
                },
            )
            .border(1.dp, Color.White.copy(alpha = if (active) 0.28f else if (overlay) 0.18f else 0.12f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(size * 0.46f), tint = Chalk)
    }
}

/** A back button and a title, at the top of every page but home. */
@Composable
fun TopBar(title: String?, onBack: () -> Unit, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CircleButton(Icons.Back, "Back", onBack, size = 44.dp)
        if (title != null) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Chalk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else {
            Box(Modifier.weight(1f))
        }
        trailing()
    }
}

/** A row in a settings card. The whole row is the switch's target. */
@Composable
fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit, icon: ImageVector? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .defaultMinSize(minHeight = 64.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) IconWell(icon, size = 36.dp)
        RowText(title, detail, Modifier.weight(1f))
        NbnSwitch(checked)
    }
}

@Composable
fun SettingRow(
    title: String,
    detail: String? = null,
    icon: ImageVector? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) IconWell(icon, size = 36.dp)
        RowText(title, detail, Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun RowText(title: String, detail: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = Chalk)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp), color = Silver)
    }
}

/** Ember gradient track when on, frosted when off. Only drawn: the row around it takes the touch. */
@Composable
fun NbnSwitch(checked: Boolean) {
    val travel by animateDpAsState(if (checked) 20.dp else 0.dp, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow), label = "thumb")
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(180, easing = EaseOut), label = "on")
    Box(
        Modifier
            .clearAndSetSemantics { }
            .width(52.dp)
            .height(32.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.14f * (1 - on)), CircleShape)
            .drawWithContent {
                drawRoundRect(
                    Brush.linearGradient(listOf(Color(0xFFE5571F).copy(alpha = on), EmberDeep.copy(alpha = on))),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                )
                drawContent()
            }
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .offset(x = travel)
                .size(24.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.72f + 0.28f * on)),
        )
    }
}

/** A frosted capsule: minus, the value, plus. */
@Composable
fun Stepper(value: String, onLess: () -> Unit, onMore: () -> Unit, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(Icons.Minus, "Less $label", onLess)
        Text(
            value,
            Modifier.defaultMinSize(minWidth = 58.dp),
            color = Chalk,
            style = TextStyle(fontFamily = CalSansDisplay, fontSize = 17.sp, fontFeatureSettings = "tnum"),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        StepButton(Icons.Plus, "More $label", onMore)
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .semantics { contentDescription = label }
            .pressable(onClick = onClick)
            .size(44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = EmberLight)
    }
}

/** A row whose value is changed in steps, laid out like a switch row with the stepper on the right. */
@Composable
fun StepperRow(title: String, detail: String?, icon: ImageVector?, value: String, onLess: () -> Unit, onMore: () -> Unit, label: String) {
    SettingRow(title, detail, icon) { Stepper(value, onLess, onMore, label) }
}

/**
 * The website's form field: dark glass with an icon, and a label that rises out of the way and turns
 * ember while the field has focus.
 */
@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    options: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    transformation: VisualTransformation = VisualTransformation.None,
    trailing: @Composable (() -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val raised by animateFloatAsState(if (focused || value.isNotEmpty()) 1f else 0f, tween(200, easing = EaseOut), label = "label")
    val edge by animateColorAsState(if (focused) Ember else Color.White.copy(alpha = 0.15f), tween(200), label = "edge")
    val ring by animateFloatAsState(if (focused) 1f else 0f, tween(200), label = "ring")
    val shape = RoundedCornerShape(16.dp)
    val resting = MaterialTheme.typography.bodyLarge.copy(color = Smoke)
    val floated = TextStyle(fontFamily = Inter, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 14.sp, color = if (focused) EmberLight else Silver)
    BasicTextField(
        value,
        onChange,
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = label }
            .drawWithContent {
                // The website's 3px focus halo.
                if (ring > 0f) {
                    val grow = 3.dp.toPx()
                    drawRoundRect(
                        Ember.copy(alpha = 0.25f * ring),
                        topLeft = Offset(-grow, -grow),
                        size = androidx.compose.ui.geometry.Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx() + grow),
                    )
                }
                drawContent()
            },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Chalk),
        singleLine = true,
        keyboardOptions = options,
        keyboardActions = actions,
        visualTransformation = transformation,
        interactionSource = source,
        cursorBrush = SolidColor(Ember),
        decorationBox = { inner ->
            Row(
                Modifier
                    .clip(shape)
                    .background(Color.Black.copy(alpha = 0.28f))
                    .border(1.dp, edge, shape)
                    .height(62.dp)
                    .padding(start = 16.dp, end = if (trailing != null) 6.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = if (focused) EmberLight else Smoke)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        label,
                        Modifier.align(Alignment.CenterStart).offset(y = (-11).dp * raised),
                        style = lerp(resting, floated, raised),
                    )
                    Box(Modifier.align(Alignment.CenterStart).offset(y = 9.dp * raised)) { inner() }
                }
                trailing?.invoke()
            }
        },
    )
}

/** A small turning ember arc, for work that takes a while. */
@Composable
fun Spinner(color: Color = EmberLight, size: Dp = 20.dp) {
    val turn = rememberInfiniteTransition("spin").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn")
    Canvas(Modifier.size(size)) {
        val w = 2.2.dp.toPx()
        drawCircle(color.copy(alpha = 0.2f), radius = this.size.minDimension / 2 - w / 2, style = Stroke(w))
        drawArc(
            color, turn.value, 100f, false,
            topLeft = Offset(w / 2, w / 2),
            size = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w),
            style = Stroke(w, cap = StrokeCap.Round),
        )
    }
}
