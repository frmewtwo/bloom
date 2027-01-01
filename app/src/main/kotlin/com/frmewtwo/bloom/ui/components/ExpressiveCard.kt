package com.frmewtwo.bloom.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.ui.theme.BloomShapeTokens
import com.frmewtwo.bloom.ui.theme.BloomSpacing
import com.frmewtwo.bloom.ui.theme.LocalBloomSemanticColors

/**
 * Softly elevated botanical surface with delicate tonal border and optional subtle corner ambient glow.
 */
@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    shape: Shape = BloomShapeTokens.StandardCard,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    borderColor: Color = LocalBloomSemanticColors.current.subtleBorder,
    contentPadding: Dp = BloomSpacing.CardPadding,
    ambientTint: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = shape,
        border = BorderStroke(0.5.dp, borderColor),
        modifier = modifier.fillMaxWidth(),
    ) {
        val innerModifier = if (ambientTint != null && ambientTint.alpha > 0f) {
            Modifier.drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(ambientTint, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.14f),
                        radius = size.maxDimension * 0.82f,
                    ),
                )
            }
        } else {
            Modifier
        }
        Column(
            modifier = innerModifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(BloomSpacing.sm),
            content = content,
        )
    }
}

/**
 * Very low-opacity atmospheric corner lighting behind root screen content.
 */
@Composable
fun AtmosphericBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val glowPrimary = MaterialTheme.colorScheme.primary.copy(alpha = 0.075f)
    val glowSecondary = MaterialTheme.colorScheme.secondary.copy(alpha = 0.055f)
    val glowTertiary = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.045f)

    Box(
        modifier = modifier
            .background(bg)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowPrimary, Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.04f),
                        radius = size.maxDimension * 0.55f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowSecondary, Color.Transparent),
                        center = Offset(size.width * 0.92f, size.height * 0.18f),
                        radius = size.maxDimension * 0.45f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowTertiary, Color.Transparent),
                        center = Offset(size.width * 0.50f, size.height * 0.94f),
                        radius = size.maxDimension * 0.50f,
                    ),
                )
            },
        content = content,
    )
}
