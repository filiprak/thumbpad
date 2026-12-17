package com.thumbpad.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.thumbpad.ui.theme.ThumbpadTheme

/** Back arrow + title (+ optional subtitle) + trailing actions, for screens opened over another. */
@Composable
fun TopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = ThumbpadTheme.sizes.touchTarget).padding(horizontal = ThumbpadTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.AutoMirrored.Filled.ArrowBack, "Back", onBack)
        Spacer(Modifier.width(ThumbpadTheme.spacing.xs))
        Column(Modifier.weight(1f)) {
            Text(title, style = ThumbpadTheme.type.title, color = ThumbpadTheme.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = ThumbpadTheme.type.caption, color = ThumbpadTheme.colors.textTertiary, maxLines = 1)
        }
        actions()
        Spacer(Modifier.width(ThumbpadTheme.spacing.sm))
    }
}
