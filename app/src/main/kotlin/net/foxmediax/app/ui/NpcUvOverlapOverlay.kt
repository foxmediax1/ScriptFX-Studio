package net.foxmediax.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoUvOverlapDetector

/**
 * Подсветка пересечений UV-граней.
 *
 * Красная заливка обозначает область пересечения,
 * красная рамка показывает её границы.
 */
internal fun DrawScope.drawUvOverlapHighlights(
    overlaps: List<GeckoUvOverlapDetector.Overlap>,
    transformToScreen: (GeckoGeometryLoader.Vec2) -> Offset
) {
    for (overlap in overlaps) {
        val bounds = overlap.intersection

        val topLeft = transformToScreen(
            GeckoGeometryLoader.Vec2(
                x = bounds.left,
                y = bounds.top
            )
        )

        val bottomRight = transformToScreen(
            GeckoGeometryLoader.Vec2(
                x = bounds.right,
                y = bounds.bottom
            )
        )

        val width = bottomRight.x - topLeft.x
        val height = bottomRight.y - topLeft.y

        if (
            !topLeft.x.isFinite() ||
            !topLeft.y.isFinite() ||
            !width.isFinite() ||
            !height.isFinite() ||
            width <= 0f ||
            height <= 0f
        ) {
            continue
        }

        val rectSize = Size(
            width = width,
            height = height
        )

        drawRect(
            color = Color(0x66FF263F),
            topLeft = topLeft,
            size = rectSize
        )

        drawRect(
            color = Color(0xFFFF4058),
            topLeft = topLeft,
            size = rectSize,
            style = Stroke(
                width = 2f
            )
        )
    }
}