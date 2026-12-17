package com.thumbpad.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.thumbpad.ui.theme.ThumbpadTheme

/** Connection-like states, each with its token color. */
enum class Tone { Active, Pending, Idle, Error }

@Composable
fun Tone.color(): Color = when (this) {
    Tone.Active -> ThumbpadTheme.colors.accent
    Tone.Pending -> ThumbpadTheme.colors.warning
    Tone.Idle -> ThumbpadTheme.colors.textTertiary
    Tone.Error -> ThumbpadTheme.colors.error
}

/** Small round status indicator; pulses while [Tone.Pending]. */
@Composable
fun StatusDot(tone: Tone, modifier: Modifier = Modifier) {
    val alpha = if (tone == Tone.Pending) {
        val t = rememberInfiniteTransition(label = "pulse")
        val a by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "alpha")
        a
    } else 1f
    Box(
        modifier
            .size(ThumbpadTheme.sizes.statusDot)
            .alpha(alpha)
            .clip(ThumbpadTheme.shapes.circle)
            .background(tone.color())
    )
}

/** Dot + label in a pill: "Connected", "Connecting…". */
@Composable
fun StatusPill(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(ThumbpadTheme.shapes.pill)
            .background(ThumbpadTheme.colors.surfaceHigh)
            .padding(horizontal = ThumbpadTheme.spacing.md, vertical = ThumbpadTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(tone)
        Text(text, style = ThumbpadTheme.type.label, color = ThumbpadTheme.colors.textPrimary)
    }
}

/**
 * Inline message with a colored edge: a problem the user can fix ([Tone.Error]) or a heads-up
 * ([Tone.Pending]). Optional [action] below the text.
 */
@Composable
fun Banner(
    title: String,
    message: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    action: @Composable () -> Unit = {},
) {
    val color = tone.color()
    Row(
        modifier
            .fillMaxWidth()
            .clip(ThumbpadTheme.shapes.card)
            .background(ThumbpadTheme.colors.surface)
            .border(ThumbpadTheme.sizes.border, color, ThumbpadTheme.shapes.card)
            .padding(ThumbpadTheme.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.md),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(ThumbpadTheme.sizes.icon), tint = color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.xs)) {
            Text(title, style = ThumbpadTheme.type.body, color = ThumbpadTheme.colors.textPrimary)
            Text(message, style = ThumbpadTheme.type.bodySmall, color = ThumbpadTheme.colors.textSecondary)
            action()
        }
    }
}

/** Indeterminate spinner in the accent color. */
@Composable
fun Spinner(modifier: Modifier = Modifier) {
    CircularProgressIndicator(
        modifier.size(ThumbpadTheme.sizes.icon),
        color = ThumbpadTheme.colors.accent,
        strokeWidth = ThumbpadTheme.sizes.progressStroke,
    )
}

/** Thin determinate progress bar (downloads). */
@Composable
fun ProgressBar(progress: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(ThumbpadTheme.sizes.progressStroke)
            .clip(ThumbpadTheme.shapes.pill)
            .background(ThumbpadTheme.colors.outline)
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(ThumbpadTheme.sizes.progressStroke)
                .background(ThumbpadTheme.colors.accent)
        )
    }
}

/** Short confirmation pill ("Paired with Pixel 9"), shown over content near the bottom. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .clip(ThumbpadTheme.shapes.pill)
            .background(ThumbpadTheme.colors.textPrimary)
            .padding(horizontal = ThumbpadTheme.spacing.lg, vertical = ThumbpadTheme.spacing.sm),
        style = ThumbpadTheme.type.label,
        color = ThumbpadTheme.colors.background,
    )
}
