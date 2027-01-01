package com.frmewtwo.bloom.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.frmewtwo.bloom.brand.BloomMark
import com.frmewtwo.bloom.brand.BloomPresence
import com.frmewtwo.bloom.ui.theme.rememberReducedMotion

/**
 * Purpose-built organic botanical empty-state illustration using subtle translucent arcs
 * and the living BloomMark — never generic sparkle graphics.
 */
@Composable
fun BloomEmptyIllustration(
    state: BloomPresence,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    androidx.compose.foundation.layout.Box(
        modifier = modifier.size(92.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(92.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.44f
            drawCircle(color = primary.copy(alpha = 0.08f), radius = r, center = c)
            drawCircle(color = secondary.copy(alpha = 0.07f), radius = r * 0.72f, center = Offset(c.x + 6f, c.y - 5f))
            drawCircle(color = tertiary.copy(alpha = 0.08f), radius = r * 0.56f, center = Offset(c.x - 8f, c.y + 6f))
            rotate(-22f, pivot = c) {
                drawLine(
                    color = primary.copy(alpha = 0.22f),
                    start = Offset(c.x - r * 0.78f, c.y + r * 0.48f),
                    end = Offset(c.x - r * 0.42f, c.y + r * 0.18f),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round,
                )
            }
        }
        BloomMark(
            state = state,
            reducedMotion = reducedMotion,
            color = primary.copy(alpha = 0.85f),
            modifier = Modifier.size(40.dp),
        )
    }
}
