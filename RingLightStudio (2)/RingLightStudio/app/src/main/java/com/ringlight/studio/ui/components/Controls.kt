package com.ringlight.studio.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ringlight.studio.ui.theme.Neon

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Neon.Surface2)
            .border(1.dp, Neon.Outline.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (title != null || trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (title != null) Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = Neon.TextDim, modifier = Modifier.weight(1f))
                trailing?.invoke()
            }
        }
        content()
    }
}

/** Slider with label/value and a haptic tick every [hapticSteps] of travel. */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    onChange: (Float) -> Unit,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    valueText: String,
    accent: Color = Neon.Cyan,
    hapticSteps: Int = 20,
    icon: ImageVector? = null,
    onFinished: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val lastBucket = remember { mutableIntStateOf(-1) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = accent, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { v ->
                val b = (((v - range.start) / (range.endInclusive - range.start)) * hapticSteps).toInt()
                if (b != lastBucket.intValue) {
                    lastBucket.intValue = b
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onChange(v)
            },
            onValueChangeFinished = onFinished,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent, inactiveTrackColor = Neon.Surface3),
        )
    }
}

/** Spring-scaled pressable surface. */
@Composable
fun Pressable(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .scale(scale)
            .clickable(interactionSource = src, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
    ) { content() }
}

enum class BadgeState { OK, WARN, BAD, INFO }

@Composable
fun StatusBadge(state: BadgeState, label: String) {
    val color by animateColorAsState(
        when (state) { BadgeState.OK -> Neon.Lime; BadgeState.WARN -> Neon.Amber; BadgeState.BAD -> Neon.Red; BadgeState.INFO -> Neon.Cyan },
        label = "badge",
    )
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun ColorDot(color: Int, size: Int = 28, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val ring by animateFloatAsState(if (selected) 2.5f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "dot")
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border((ring).dp, if (selected) Color.White else Color.White.copy(alpha = 0.18f), CircleShape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    )
}
