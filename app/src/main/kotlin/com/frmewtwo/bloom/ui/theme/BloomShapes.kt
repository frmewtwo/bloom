package com.frmewtwo.bloom.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Organic Soft Botanical shape vocabulary:
 * - Large feature cards: 28dp
 * - Standard containers: 20dp
 * - Connected internal corners: 6dp
 * - Small controls / icon tiles: 14dp
 */
object BloomShapeTokens {
    val FeatureRadius = 28.dp
    val ContainerRadius = 20.dp
    val ControlRadius = 14.dp
    val InnerRadius = 6.dp
    val NavCapsuleRadius = 32.dp

    val FeatureCard = RoundedCornerShape(FeatureRadius)
    val StandardCard = RoundedCornerShape(ContainerRadius)
    val SmallControl = RoundedCornerShape(ControlRadius)
    val Artwork = RoundedCornerShape(18.dp)
    val IconTile = RoundedCornerShape(12.dp)

    fun segmentedItemShape(index: Int, count: Int): RoundedCornerShape {
        if (count <= 1) return StandardCard
        return when (index) {
            0 -> RoundedCornerShape(
                topStart = ContainerRadius,
                topEnd = ContainerRadius,
                bottomStart = InnerRadius,
                bottomEnd = InnerRadius,
            )
            count - 1 -> RoundedCornerShape(
                topStart = InnerRadius,
                topEnd = InnerRadius,
                bottomStart = ContainerRadius,
                bottomEnd = ContainerRadius,
            )
            else -> RoundedCornerShape(InnerRadius)
        }
    }
}

val BloomShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
