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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoGeometryTransform
import net.foxmediax.app.npc.GeckoUvMapper
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import net.foxmediax.app.npc.PngTextureHeader

private const val MAX_TEXTURE_FILE_BYTES = 64L * 1024L * 1024L

/**
 * Ищет локальную PNG-текстуру по ссылке customs:<имя>.
 */
fun resolveNpcTextureFile(
    textureReference: String,
    textureFiles: List<File>
): File? {
    if (!textureReference.startsWith("customs:", ignoreCase = true)) {
        return null
    }

    val name = textureReference
        .substringAfter(':')
        .substringAfterLast('/')
        .trim()

    if (!Regex("^[a-zA-Z0-9_-]{1,64}$").matches(name)) {
        return null
    }

    return textureFiles.firstOrNull { file ->
        file.isFile &&
                file.name.equals("$name.png", ignoreCase = true)
    }
}

private data class TexturePreviewState(
    val image: ImageBitmap? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

@Composable
private fun rememberTexturePreviewState(
    textureFile: File?
): TexturePreviewState {
    val path = textureFile?.absolutePath
    val modified = textureFile?.lastModified() ?: 0L
    val length = textureFile?.length() ?: 0L

    val initialState = if (textureFile == null) {
        TexturePreviewState(
            message = "PNG-текстура не подключена."
        )
    } else {
        TexturePreviewState(loading = true)
    }

    return produceState(
        initialValue = initialState,
        key1 = path,
        key2 = modified,
        key3 = length
    ) {
        if (textureFile == null) {
            value = initialState
            return@produceState
        }

        value = TexturePreviewState(loading = true)

        try {
            val bitmap = withContext(Dispatchers.IO) {
                if (!textureFile.isFile) {
                    throw IOException(
                        "Файл текстуры не найден: ${textureFile.name}"
                    )
                }

                val fileSize = textureFile.length()

                if (fileSize < PngTextureHeader.HEADER_SIZE.toLong()) {
                    throw IOException(
                        "Файл не содержит полного PNG-заголовка."
                    )
                }

                if (fileSize > MAX_TEXTURE_FILE_BYTES) {
                    throw IOException(
                        "Текстура превышает лимит 64 MB."
                    )
                }

                val bytes = textureFile.readBytes()

                if (bytes.size.toLong() != fileSize) {
                    throw IOException(
                        "Файл текстуры изменился во время чтения."
                    )
                }

                if (bytes.size.toLong() > MAX_TEXTURE_FILE_BYTES) {
                    throw IOException(
                        "Текстура превышает лимит 64 MB."
                    )
                }

                // Проверяем сигнатуру и размеры до декодирования.
                val dimensions = PngTextureHeader.read(bytes)

                val decoded = Image.makeFromEncoded(bytes)

                require(
                    decoded.width == dimensions.width &&
                            decoded.height == dimensions.height
                ) {
                    "Размеры декодированной текстуры не совпадают с PNG-заголовком."
                }

                decoded.toComposeImageBitmap()
            }

            value = TexturePreviewState(
                image = bitmap
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = TexturePreviewState(
                message = error.message
                    ?: "Не удалось загрузить PNG-текстуру.",
                isError = true
            )
        }
    }.value
}

private data class RenderCube(
    val boneName: String,
    val vertices: List<GeckoGeometryLoader.Vec3>,
    val sourceCube: GeckoGeometryLoader.Cube
)

private data class ProjectedVertex(
    val x: Float,
    val y: Float,
    val depth: Float
)

private data class RenderFace(
    val points: List<ProjectedVertex>,
    val uvPoints: List<Offset>,
    val depth: Float,
    val shade: Float
)

private data class FaceSpec(
    val face: GeckoUvMapper.Face,
    val indices: IntArray
)

private val FACE_SPECS = listOf(
    FaceSpec(
        GeckoUvMapper.Face.NORTH,
        intArrayOf(0, 1, 2, 3)
    ),
    FaceSpec(
        GeckoUvMapper.Face.SOUTH,
        intArrayOf(5, 4, 7, 6)
    ),
    FaceSpec(
        GeckoUvMapper.Face.WEST,
        intArrayOf(4, 0, 3, 7)
    ),
    FaceSpec(
        GeckoUvMapper.Face.EAST,
        intArrayOf(1, 5, 6, 2)
    ),
    FaceSpec(
        GeckoUvMapper.Face.UP,
        intArrayOf(3, 2, 6, 7)
    ),
    FaceSpec(
        GeckoUvMapper.Face.DOWN,
        intArrayOf(4, 5, 1, 0)
    )
)

@Composable
fun NpcModelViewport(
    geometry: GeckoGeometryLoader.Geometry?,
    textureFile: File? = null,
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
        if (geometry == null) {
            emptyList()
        } else {
            val transformed = GeckoGeometryTransform.transform(geometry)
            val sourceCubes = geometry.bones.flatMap { it.cubes }

            check(transformed.size == sourceCubes.size) {
                "Количество преобразованных кубов не совпадает с исходной геометрией."
            }

            transformed.zip(sourceCubes).map { (result, source) ->
                RenderCube(
                    boneName = result.boneName,
                    vertices = result.vertices,
                    sourceCube = source
                )
            }
        }
    }

    val textureState = rememberTexturePreviewState(textureFile)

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
                    texture = textureState.image,
                    textureWidth = geometry?.description?.textureWidth ?: 64,
                    textureHeight = geometry?.description?.textureHeight ?: 64,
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

            if (
                textureState.loading ||
                textureState.message != null
            ) {
                Text(
                    text = textureState.message
                        ?: "Загрузка PNG-текстуры...",
                    color = if (textureState.isError) {
                        StudioColors.Warning
                    } else {
                        StudioColors.TextMuted
                    },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .background(
                            StudioColors.Surface.copy(alpha = 0.94f),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(
                            horizontal = 9.dp,
                            vertical = 6.dp
                        )
                )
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

private fun DrawScope.drawModelViewport(
    cubes: List<RenderCube>,
    texture: ImageBitmap?,
    textureWidth: Int,
    textureHeight: Int,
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

    val uvScaleX = if (texture != null) {
        texture.width.toFloat() / textureWidth.coerceAtLeast(1)
    } else {
        1f
    }

    val uvScaleY = if (texture != null) {
        texture.height.toFloat() / textureHeight.coerceAtLeast(1)
    } else {
        1f
    }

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

        val resolvedUvs = GeckoUvMapper.resolve(cube.sourceCube)

        val boneTint = if (
            cube.boneName.contains("head", ignoreCase = true)
        ) {
            1.05f
        } else {
            1f
        }

        FACE_SPECS.forEach faceLoop@ { spec ->
            val faceUv = resolvedUvs[spec.face]
                ?: return@faceLoop

            val points = spec.indices.map {
                projected[it]
            }

            val uvPoints = GeckoUvMapper.corners(faceUv).map {
                Offset(
                    x = it.x * uvScaleX,
                    y = it.y * uvScaleY
                )
            }

            val depth = points.sumOf {
                it.depth.toDouble()
            }.toFloat() / points.size

            val baseShade = when (spec.face) {
                GeckoUvMapper.Face.UP -> 1.12f
                GeckoUvMapper.Face.WEST -> 0.78f
                GeckoUvMapper.Face.EAST -> 0.92f
                GeckoUvMapper.Face.DOWN -> 0.55f
                GeckoUvMapper.Face.SOUTH -> 0.66f
                else -> 1f
            }

            faces += RenderFace(
                points = points,
                uvPoints = uvPoints,
                depth = depth,
                shade = baseShade * boneTint
            )
        }
    }

    // Painter's algorithm: farther faces are drawn first.
    faces.sortedBy { it.depth }.forEach { face ->
        drawFace(
            face = face,
            texture = texture
        )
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

    val yawX = x * cos(yaw) - z * sin(yaw)
    val yawZ = x * sin(yaw) + z * cos(yaw)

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
    face: RenderFace,
    texture: ImageBitmap?
) {
    if (face.points.size != 4) {
        return
    }

    val screenPoints = face.points.map {
        Offset(it.x, it.y)
    }

    if (texture != null && face.uvPoints.size == 4) {
        drawTexturedQuad(
            texture = texture,
            screenPoints = screenPoints,
            uvPoints = face.uvPoints,
            shade = face.shade
        )
    } else {
        val path = Path().apply {
            moveTo(
                screenPoints[0].x,
                screenPoints[0].y
            )

            screenPoints.drop(1).forEach {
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
    }

    val outline = Path().apply {
        moveTo(
            screenPoints[0].x,
            screenPoints[0].y
        )

        screenPoints.drop(1).forEach {
            lineTo(it.x, it.y)
        }

        close()
    }

    drawPath(
        path = outline,
        color = Color(0xFF302B45),
        style = Stroke(width = 1f)
    )
}

/**
 * Делит четырёхугольную грань на два треугольника.
 * Каждый треугольник получает собственное аффинное
 * преобразование из координат текстуры в экранные.
 */
private fun DrawScope.drawTexturedQuad(
    texture: ImageBitmap,
    screenPoints: List<Offset>,
    uvPoints: List<Offset>,
    shade: Float
) {
    if (screenPoints.size != 4 || uvPoints.size != 4) {
        return
    }

    val colorFilter = createTextureShadeFilter(shade)

    drawTexturedTriangle(
        texture = texture,
        source0 = uvPoints[0],
        source1 = uvPoints[1],
        source2 = uvPoints[2],
        target0 = screenPoints[0],
        target1 = screenPoints[1],
        target2 = screenPoints[2],
        colorFilter = colorFilter
    )

    drawTexturedTriangle(
        texture = texture,
        source0 = uvPoints[0],
        source1 = uvPoints[2],
        source2 = uvPoints[3],
        target0 = screenPoints[0],
        target1 = screenPoints[2],
        target2 = screenPoints[3],
        colorFilter = colorFilter
    )
}

private fun DrawScope.drawTexturedTriangle(
    texture: ImageBitmap,
    source0: Offset,
    source1: Offset,
    source2: Offset,
    target0: Offset,
    target1: Offset,
    target2: Offset,
    colorFilter: ColorFilter?
) {
    val sx1 = source1.x - source0.x
    val sy1 = source1.y - source0.y

    val sx2 = source2.x - source0.x
    val sy2 = source2.y - source0.y

    val determinant = sx1 * sy2 - sx2 * sy1

    if (abs(determinant) < 0.000001f) {
        return
    }

    val dx1 = target1.x - target0.x
    val dy1 = target1.y - target0.y

    val dx2 = target2.x - target0.x
    val dy2 = target2.y - target0.y

    val a = (dx1 * sy2 - dx2 * sy1) / determinant
    val c = (dx2 * sx1 - dx1 * sx2) / determinant

    val b = (dy1 * sy2 - dy2 * sy1) / determinant
    val d = (dy2 * sx1 - dy1 * sx2) / determinant

    val translateX = target0.x -
            a * source0.x -
            c * source0.y

    val translateY = target0.y -
            b * source0.x -
            d * source0.y

    val matrix = Matrix(
        floatArrayOf(
            a, b, 0f, 0f,
            c, d, 0f, 0f,
            0f, 0f, 1f, 0f,
            translateX, translateY, 0f, 1f
        )
    )

    val triangleClip = Path().apply {
        moveTo(target0.x, target0.y)
        lineTo(target1.x, target1.y)
        lineTo(target2.x, target2.y)
        close()
    }

    withTransform({
        clipPath(triangleClip)
        transform(matrix)
    }) {
        drawImage(
            image = texture,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(
                texture.width,
                texture.height
            ),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(
                texture.width,
                texture.height
            ),
            colorFilter = colorFilter,
            filterQuality = FilterQuality.None
        )
    }
}

/**
 * Затемняет RGB-каналы текстуры, сохраняя исходный alpha.
 *
 * Благодаря этому прозрачные участки PNG остаются
 * прозрачными и продолжают показывать фон и задние грани.
 */
private fun createTextureShadeFilter(
    shade: Float
): ColorFilter? {
    val multiplier = shade.coerceIn(0.35f, 1.2f)

    if (abs(multiplier - 1f) < 0.0001f) {
        return null
    }

    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                multiplier, 0f, 0f, 0f, 0f,
                0f, multiplier, 0f, 0f, 0f,
                0f, 0f, multiplier, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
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
            start = Offset(x, 0f),
            end = Offset(x, height),
            strokeWidth = 1f
        )

        x += spacing
    }

    x = centerX - spacing

    while (x >= 0f) {
        drawLine(
            color = gridColor,
            start = Offset(x, 0f),
            end = Offset(x, height),
            strokeWidth = 1f
        )

        x -= spacing
    }

    var y = centerY

    while (y < height) {
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(width, y),
            strokeWidth = 1f
        )

        y += spacing
    }

    y = centerY - spacing

    while (y >= 0f) {
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(width, y),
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
        color = marker,
        start = Offset(x - 6f, y),
        end = Offset(x + 6f, y),
        strokeWidth = 1f
    )

    drawLine(
        color = marker,
        start = Offset(x, y - 6f),
        end = Offset(x, y + 6f),
        strokeWidth = 1f
    )
}