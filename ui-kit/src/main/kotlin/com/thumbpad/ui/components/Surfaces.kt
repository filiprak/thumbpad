package com.thumbpad.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.thumbpad.ui.theme.ThumbpadTheme

/** Rounded `surface` container for grouped content (lists, status). */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(ThumbpadTheme.shapes.card)
            .background(ThumbpadTheme.colors.surface)
            .border(ThumbpadTheme.sizes.border, ThumbpadTheme.colors.outline, ThumbpadTheme.shapes.card)
            .padding(vertical = ThumbpadTheme.spacing.sm), // first and last rows clear of the border
        content = content,
    )
}

/** Small uppercase label above a group. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().padding(top = ThumbpadTheme.spacing.xl, bottom = ThumbpadTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text.uppercase(),
            style = ThumbpadTheme.type.overline,
            color = ThumbpadTheme.colors.textTertiary,
            modifier = Modifier.weight(1f),
        )
        trailing()
    }
}

/**
 * A row inside a [Card]: leading icon, title, optional subtitle (and its color), trailing
 * content. Clickable when [onClick] is set.
 */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleColor: Color = ThumbpadTheme.colors.textSecondary,
    leading: ImageVector? = null,
    leadingTint: Color = ThumbpadTheme.colors.textSecondary,
    onClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ThumbpadTheme.sizes.rowMinHeight)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = ThumbpadTheme.spacing.lg, vertical = ThumbpadTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Icon(leading, null, Modifier.size(ThumbpadTheme.sizes.icon), tint = leadingTint)
            Spacer(Modifier.width(ThumbpadTheme.spacing.lg))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = ThumbpadTheme.type.body, color = ThumbpadTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = ThumbpadTheme.type.bodySmall, color = subtitleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

/** Hairline between rows of a [Card], inset to the text. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = ThumbpadTheme.spacing.lg)
            .height(ThumbpadTheme.sizes.divider)
            .background(ThumbpadTheme.colors.outline)
    )
}

/** Icon, title, message and an optional action, centered: empty lists and errors. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().padding(ThumbpadTheme.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ThumbpadTheme.spacing.sm),
    ) {
        Icon(icon, null, Modifier.size(ThumbpadTheme.sizes.emptyStateIcon), tint = ThumbpadTheme.colors.textTertiary)
        Spacer(Modifier.height(ThumbpadTheme.spacing.xs))
        Text(title, style = ThumbpadTheme.type.title, color = ThumbpadTheme.colors.textPrimary, textAlign = TextAlign.Center)
        Text(message, style = ThumbpadTheme.type.bodySmall, color = ThumbpadTheme.colors.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(ThumbpadTheme.spacing.sm))
        action()
    }
}
