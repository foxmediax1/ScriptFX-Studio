package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoBonePivotTransform
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.NpcBonePivotViewportProjection
import kotlin.math.roundToInt

/**
 * Слой маркеров Pivot костей поверх 3D viewport.
 *
 * Сам слой не перехватывает нажатия по всей площади:
 * интерактивными являются только небольшие области маркеров.
 * Поэтому обычное вращение камеры и выбор кубов продолжают
 * обрабатываться существующим NpcModelViewport.
 */
@Composable
fun NpcBonePivotOverlay(
    geometry: GeckoGeometryLoader.Geometry?,
    cubeVertices: List<GeckoGeometryLoader.Vec3>,
    viewportSize: IntSize,
    yaw: Float,
    pitch: Float,
    zoom: Float,
    selectedBoneName: String?,
    onBoneSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val transformedBones = remember(geometry) {
        geometry?.let {
            GeckoBonePivotTransform.transform(it)
        }.orEmpty()
    }

    val projectedPivots = remember(
        transformedBones,
        cubeVertices,
        viewportSize,
        yaw,
        pitch,
        zoom
    ) {
        NpcBonePivotViewportProjection.project(
            bones = transformedBones,
            cubeVertices = cubeVertices,
            viewportWidth = viewportSize.width.toFloat(),
            viewportHeight = viewportSize.height.toFloat(),
            yaw = yaw,
            pitch = pitch,
            zoom = zoom
        )
    }

    if (projectedPivots.isEmpty()) {
        return
    }

    val density = LocalDensity.current
    val hitSize = 20.dp
    val hitRadiusPx = with(density) {
        hitSize.toPx() * 0.5f
    }

    /*
     * Рисуем дальние точки первыми.
     * Выбранную кость дополнительно выводим поверх остальных.
     */
    val orderedPivots = remember(
        projectedPivots,
        selectedBoneName
    ) {
        projectedPivots.sortedWith(
            compareBy<NpcBonePivotViewportProjection.ProjectedPivot> {
                it.boneName == selectedBoneName
            }.thenBy {
                it.depth
            }
        )
    }

    /*
     * Не создаём интерактивные элементы для точек,
     * находящихся далеко за пределами viewport.
     */
    val visiblePivots = remember(
        orderedPivots,
        viewportSize,
        hitRadiusPx
    ) {
        orderedPivots.filter { pivot ->
            pivot.x >= -hitRadiusPx &&
                    pivot.x <= viewportSize.width + hitRadiusPx &&
                    pivot.y >= -hitRadiusPx &&
                    pivot.y <= viewportSize.height + hitRadiusPx
        }
    }

    Box(
        modifier = modifier
    ) {
        Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            visiblePivots.forEach { pivot ->
                val center = Offset(
                    x = pivot.x,
                    y = pivot.y
                )

                val selected = pivot.boneName == selectedBoneName

                if (selected) {
                    drawCircle(
                        color = Color(0x553C8DFF),
                        radius = 11f,
                        center = center
                    )

                    drawCircle(
                        color = Color(0xFFE6D5FF),
                        radius = 8f,
                        center = center,
                        style = Stroke(width = 2f)
                    )

                    drawCircle(
                        color = Color(0xFFB68CFF),
                        radius = 4.5f,
                        center = center
                    )

                    drawLine(
                        color = Color.White,
                        start = Offset(center.x - 12f, center.y),
                        end = Offset(center.x + 12f, center.y),
                        strokeWidth = 1f
                    )

                    drawLine(
                        color = Color.White,
                        start = Offset(center.x, center.y - 12f),
                        end = Offset(center.x, center.y + 12f),
                        strokeWidth = 1f
                    )
                } else {
                    drawCircle(
                        color = Color(0xDDDED6F2),
                        radius = 4f,
                        center = center
                    )

                    drawCircle(
                        color = Color(0xFF51466A),
                        radius = 6f,
                        center = center,
                        style = Stroke(width = 1.3f)
                    )
                }
            }
        }

        /*
         * Небольшие прозрачные области клика.
         * За их пределами события проходят к основному Canvas.
         */
        visiblePivots.forEach { pivot ->
            key(pivot.boneName) {
                val interactionSource = remember(pivot.boneName) {
                    MutableInteractionSource()
                }

                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (pivot.x - hitRadiusPx).roundToInt(),
                                y = (pivot.y - hitRadiusPx).roundToInt()
                            )
                        }
                        .size(hitSize)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            onBoneSelected(pivot.boneName)
                        }
                )
            }
        }
    }
}