package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoGeometryTransform
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

@Composable
fun NpcModelViewport(
    geometry: GeckoGeometryLoader.Geometry?,
    modifier: Modifier = Modifier
) {
    var yaw by remember {
        mutableFloatStateOf(-35f)
    }

    var pitch by remember {
        mutableFloatStateOf(-15f)
    }

    var zoom by remember {
        mutableFloatStateOf(1f)
    }

    val transformedCubes = remember(geometry) {
        geometry?.let {
            GeckoGeometryTransform.transform(it)
        }.orEmpty()
    }

    Column(
        modifier = modifier
            .background(
                StudioColors.Background,
                RoundedCornerShape(8.dp)
            )
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = geometry?.description?.identifier
                    ?: "3D предпросмотр",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            Text(
                text = "${transformedCubes.size} куб.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(geometry) {
                        detectDragGestures { change, drag ->
                            change.consume()

                            yaw += drag.x * 0.65f

                            pitch = (
                                    pitch + drag.y * 0.45f
                                    ).coerceIn(-89f, 89f)
                        }
                    }
            ) {
                drawModelViewport(
                    cubes = transformedCubes,
                    yaw = yaw,
                    pitch = pitch,
                    zoom = zoom
                )
            }

            if (transformedCubes.isEmpty()) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "Модель не загружена",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    Text(
                        "Импортируй GeckoLib .geo.json",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "−",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelLarge
            )

            Slider(
                value = zoom,
                onValueChange = {
                    zoom = it
                },
                valueRange = 0.35f..3.5f,
                modifier = Modifier.weight(1f)
            )

            Text(
                "+",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelLarge
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "ЛКМ + движение — вращение",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            androidx.compose.material3.TextButton(
                onClick = {
                    yaw = -35f
                    pitch = -15f
                    zoom = 1f
                }
            ) {
                Text("Сброс камеры")
            }
        }
    }
}

private data class ProjectedVertex(
    val x: Float,
    val y: Float,
    val depth: Float
)

private data class RenderFace(
    val points: List<ProjectedVertex>,
    val depth: Float,
    val shade: Float
)

private val FACE_INDICES = listOf(
    intArrayOf(0, 1, 2, 3), // front
    intArrayOf(5, 4, 7, 6), // back
    intArrayOf(4, 0, 3, 7), // left
    intArrayOf(1, 5, 6, 2), // right
    intArrayOf(3, 2, 6, 7), // top
    intArrayOf(4, 5, 1, 0)  // bottom
)

private fun DrawScope.drawModelViewport(
    cubes: List<GeckoGeometryTransform.TransformedCube>,
    yaw: Float,
    pitch: Float,
    zoom: Float
) {
    val width = size.width
    val height = size.height

    drawGrid(width, height)

    if (cubes.isEmpty()) {
        return
    }

    val allVertices = cubes.flatMap {
        it.vertices
    }

    if (allVertices.isEmpty()) {
        return
    }

    // Bounds are calculated after bone and cube transformations.
    val minX = allVertices.minOf { it.x }
    val minY = allVertices.minOf { it.y }
    val minZ = allVertices.minOf { it.z }

    val maxX = allVertices.maxOf { it.x }
    val maxY = allVertices.maxOf { it.y }
    val maxZ = allVertices.maxOf { it.z }

    val centerX = (minX + maxX) * 0.5f
    val centerY = (minY + maxY) * 0.5f
    val centerZ = (minZ + maxZ) * 0.5f

    val extent = max(
        maxX - minX,
        max(
            maxY - minY,
            maxZ - minZ
        )
    ).coerceAtLeast(1f)

    val fitScale = min(width, height) * 0.62f / extent
    val scale = fitScale * zoom

    val cameraDistance = extent * 4.5f

    val yawRadians = Math.toRadians(
        yaw.toDouble()
    ).toFloat()

    val pitchRadians = Math.toRadians(
        pitch.toDouble()
    ).toFloat()

    val faces = mutableListOf<RenderFace>()

    cubes.forEach { cube ->
        if (cube.vertices.size != 8) {
            return@forEach
        }

        val projected = cube.vertices.map { vertex ->
            projectVertex(
                vertex = vertex,
                centerX = centerX,
                centerY = centerY,
                centerZ = centerZ,
                yaw = yawRadians,
                pitch = pitchRadians,
                scale = scale,
                cameraDistance = cameraDistance,
                screenCenterX = width * 0.5f,
                screenCenterY = height * 0.56f
            )
        }

        val boneTint = if (
            cube.boneName.contains("head", ignoreCase = true)
        ) {
            1.05f
        } else {
            1f
        }

        FACE_INDICES.forEachIndexed { faceIndex, indices ->
            val facePoints = indices.map {
                projected[it]
            }

            val depth = facePoints.sumOf {
                it.depth.toDouble()
            }.toFloat() / facePoints.size

            val baseShade = when (faceIndex) {
                4 -> 1.12f
                2 -> 0.78f
                3 -> 0.92f
                5 -> 0.55f
                1 -> 0.66f
                else -> 1f
            }

            faces += RenderFace(
                points = facePoints,
                depth = depth,
                shade = baseShade * boneTint
            )
        }
    }

    // Negative depth is farther from the camera.
    faces.sortedBy { it.depth }.forEach { face ->
        drawFace(face)
    }

    drawCenterMarker(
        x = width * 0.5f,
        y = height * 0.56f
    )
}

private fun projectVertex(
    vertex: GeckoGeometryLoader.Vec3,
    centerX: Float,
    centerY: Float,
    centerZ: Float,
    yaw: Float,
    pitch: Float,
    scale: Float,
    cameraDistance: Float,
    screenCenterX: Float,
    screenCenterY: Float
): ProjectedVertex {
    val x = vertex.x - centerX
    val y = vertex.y - centerY
    val z = vertex.z - centerZ

    // Camera rotation around Y.
    val yawX = x * cos(yaw) - z * sin(yaw)
    val yawZ = x * sin(yaw) + z * cos(yaw)

    // Camera rotation around X.
    val pitchY = y * cos(pitch) - yawZ * sin(pitch)
    val pitchZ = y * sin(pitch) + yawZ * cos(pitch)

    val depth = pitchZ

    val denominator = (
            cameraDistance - depth
            ).coerceAtLeast(cameraDistance * 0.25f)

    val perspective = cameraDistance / denominator

    return ProjectedVertex(
        x = screenCenterX + yawX * scale * perspective,
        y = screenCenterY - pitchY * scale * perspective,
        depth = depth
    )
}

private fun DrawScope.drawFace(
    face: RenderFace
) {
    if (face.points.size < 3) {
        return
    }

    val path = Path().apply {
        moveTo(
            face.points.first().x,
            face.points.first().y
        )

        face.points.drop(1).forEach {
            lineTo(it.x, it.y)
        }

        close()
    }

    val shade = face.shade.coerceIn(0.35f, 1.2f)

    val base = Color(0xFF9C91C8)

    val fill = Color(
        red = (base.red * shade).coerceIn(0f, 1f),
        green = (base.green * shade).coerceIn(0f, 1f),
        blue = (base.blue * shade).coerceIn(0f, 1f),
        alpha = 0.96f
    )

    drawPath(
        path = path,
        color = fill
    )

    drawPath(
        path = path,
        color = Color(0xFF302B45),
        style = Stroke(width = 1f)
    )
}

private fun DrawScope.drawGrid(
    width: Float,
    height: Float
) {
    val spacing = 28f

    val centerX = width * 0.5f
    val centerY = height * 0.68f

    val gridColor = Color(0xFF282630)

    var x = centerX

    while (x < width) {
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(x, 0f),
            end = androidx.compose.ui.geometry.Offset(x, height),
            strokeWidth = 1f
        )

        x += spacing
    }

    x = centerX - spacing

    while (x >= 0f) {
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(x, 0f),
            end = androidx.compose.ui.geometry.Offset(x, height),
            strokeWidth = 1f
        )

        x -= spacing
    }

    var y = centerY

    while (y < height) {
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(0f, y),
            end = androidx.compose.ui.geometry.Offset(width, y),
            strokeWidth = 1f
        )

        y += spacing
    }

    y = centerY - spacing

    while (y >= 0f) {
        drawLine(
            color = gridColor,
            start = androidx.compose.ui.geometry.Offset(0f, y),
            end = androidx.compose.ui.geometry.Offset(width, y),
            strokeWidth = 1f
        )

        y -= spacing
    }
}

private fun DrawScope.drawCenterMarker(
    x: Float,
    y: Float
) {
    val marker = Color(0xFF655C84)

    drawLine(
        marker,
        androidx.compose.ui.geometry.Offset(
            x - 6f,
            y
        ),
        androidx.compose.ui.geometry.Offset(
            x + 6f,
            y
        ),
        1f
    )

    drawLine(
        marker,
        androidx.compose.ui.geometry.Offset(
            x,
            y - 6f
        ),
        androidx.compose.ui.geometry.Offset(
            x,
            y + 6f
        ),
        1f
    )
}