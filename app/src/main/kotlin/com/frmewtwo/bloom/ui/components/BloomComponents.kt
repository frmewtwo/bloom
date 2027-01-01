package com.frmewtwo.bloom.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.BloomTypeTokens

/**
 * Refined lowercase `bloom.` header with optional subtitle, status pill, and profile chip.
 */
@Composable
fun BloomHeader(
    connectionState: BloomPresence,
    subtitle: String? = null,
    showStatusPill: Boolean = true,
    onProfileClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    append("bloom")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                        append(".")
                    }
                },
                style = BloomTypeTokens.Wordmark,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BloomSpacing.xs),
        ) {
            if (showStatusPill) {
                AnimatedStatusPill(state = connectionState)
            }
            if (onProfileClick != null) {
                Surface(
                    onClick = onProfileClick,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = CircleShape,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = "Connection settings",
                        modifier = Modifier.padding(7.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun BloomSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ExpressiveCard(
        modifier = modifier,
        content = content,
    )
}
