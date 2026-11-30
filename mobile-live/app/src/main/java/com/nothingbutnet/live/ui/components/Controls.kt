package com.nothingbutnet.live.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nothingbutnet.live.ui.theme.Ash
import com.nothingbutnet.live.ui.theme.Bone
import com.nothingbutnet.live.ui.theme.EaseOut
import com.nothingbutnet.live.ui.theme.Ember
import com.nothingbutnet.live.ui.theme.Line
import com.nothingbutnet.live.ui.theme.Raised
import com.nothingbutnet.live.ui.theme.RaisedHigh
import com.nothingbutnet.live.ui.theme.Scrim

/** Everything that can be pressed gives a little under the finger. */
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    label: String? = null,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) 0.97f else 1f, tween(if (pressed) 100 else 160, easing = EaseOut), label = "press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }.clickable(source, indication = null, enabled = enabled, onClickLabel = label, role = role, onClick = onClick)
}

/** OVERLAY sits straight on the camera picture, ON_GLASS sits inside a [Glass] panel. */
enum class ButtonStyle { PRIMARY, QUIET, OVERLAY, ON_GLASS }

@Composable
fun NbnButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val background = when (style) {
        ButtonStyle.PRIMARY -> Ember
        ButtonStyle.QUIET -> Raised
        ButtonStyle.OVERLAY -> Scrim
        ButtonStyle.ON_GLASS -> Bone.copy(alpha = 0.16f)
    }
    val content = if (style == ButtonStyle.PRIMARY) Color.White else Bone
    Row(
        modifier
            .pressable(enabled, onClick = onClick)
            .defaultMinSize(minHeight = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) background else background.copy(alpha = 0.4f))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = content)
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) content else content.copy(alpha = 0.5f))
    }
}

@Composable
fun IconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, overlay: Boolean = false) {
    Box(
        modifier
            .semantics { contentDescription = label }
            .pressable(onClick = onClick)
            .size(48.dp)
            .clip(CircleShape)
            .background(if (overlay) Scrim else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = Bone)
    }
}

/** A translucent panel that sits over the camera picture. */
@Composable
fun Glass(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Scrim)
            .border(1.dp, Line, RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) { content() }
}

@Composable
fun SettingRow(
    title: String,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .defaultMinSize(minHeight = 60.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Bone)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, color = Ash)
        }
        trailing()
    }
}

@Composable
fun NbnSwitch(checked: Boolean, onChange: (Boolean) -> Unit, label: String) {
    Switch(
        checked,
        onChange,
        Modifier.semantics { contentDescription = label },
        colors = SwitchDefaults.colors(
            checkedTrackColor = Ember,
            checkedThumbColor = Color.White,
            uncheckedTrackColor = RaisedHigh,
            uncheckedThumbColor = Ash,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun Stepper(value: String, onLess: () -> Unit, onMore: () -> Unit, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", "Less $label", onLess)
        Text(value, Modifier.padding(horizontal = 4.dp).defaultMinSize(minWidth = 64.dp), color = Bone, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StepButton("+", "More $label", onMore)
    }
}

@Composable
private fun StepButton(symbol: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .semantics { contentDescription = label }
            .pressable(onClick = onClick)
            .size(48.dp)
            .clip(CircleShape)
            .background(Raised),
        contentAlignment = Alignment.Center,
    ) { Text(symbol, color = Bone, style = MaterialTheme.typography.titleLarge) }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    options: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    transformation: VisualTransformation = VisualTransformation.None,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Ash)
        BasicTextField(
            value,
            onChange,
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label }
                .clip(RoundedCornerShape(14.dp))
                .background(Raised)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Bone),
            singleLine = true,
            keyboardOptions = options,
            keyboardActions = actions,
            visualTransformation = transformation,
            cursorBrush = SolidColor(Ember),
        )
    }
}
