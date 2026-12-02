
package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoUvMapper
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val MAX_UV_TEXTURE_BYTES =
    64L * 1024L * 1024L

private data class UvTextureState(
    val image: ImageBitmap? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

private data class UvTextureTransform(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val textureWidth: Int,
    val textureHeight: Int
) {
    val displayWidth: Float
        get() = textureWidth * scale

    val displayHeight: Float
        get() = textureHeight * scale

    fun toScreen(
        uv: GeckoGeometryLoader.Vec2
    ): Offset {
        return Offset(
            x = offsetX + uv.x * scale,
            y = offsetY + uv.y * scale
        )
    }

    fun toUv(
        position: Offset
    ): GeckoGeometryLoader.Vec2 {
        return GeckoGeometryLoader.Vec2(
            x = (position.x - offsetX) / scale,
            y = (position.y - offsetY) / scale
        )
    }
}

/**
 * 2D UV-редактор выбранного куба.
 *
 * Возможности:
 * - отображение PNG-текстуры;
 * - отображение UV-развёртки всех граней;
 * - выбор UV-грани щелчком мыши;
 * - перемещение UV перетаскиванием;
 * - поддержка Box UV;
 * - поддержка отдельных UV-граней;
 * - поддержка отрицательных размеров UV;
 * - автоматическое масштабирование текстуры.
 *
 * Изменения передаются наружу через onUvChanged.
 */
@Composable
fun NpcUvViewport(
    cube: GeckoGeometryLoader.Cube,
    textureFile: File?,
    textureWidth: Int,
    textureHeight: Int,
    onUvChanged: (GeckoGeometryLoader.CubeUv) -> Unit,
    modifier: Modifier = Modifier
) {
    val textureState = rememberUvTextureState(
        textureFile = textureFile
    )

    var selectedFace by remember(
        textureFile?.absolutePath,
        cube.sourceIndex,
        cube.origin,
        cube.size
    ) {
        mutableStateOf<GeckoUvMapper.Face?>(null)
    }

    val latestCube = rememberUpdatedState(cube)
    val latestTextureState = rememberUpdatedState(textureState)
    val latestOnUvChanged = rememberUpdatedState(onUvChanged)

    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(8.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(8.dp)
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "UV-развёртка",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )

            Text(
                if (cube.uv.boxUv != null) {
                    "Box UV"
                } else {
                    "UV граней"
                },
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(StudioColors.Background)
                .pointerInput(
                    textureFile?.absolutePath,
                    textureWidth,
                    textureHeight
                ) {
                    detectTapGestures(
                        onTap = { position ->
                            if (
                                latestTextureState.value.image == null
                            ) {
                                selectedFace = null
                                return@detectTapGestures
                            }

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight
                            ) ?: return@detectTapGestures

                            selectedFace = findFaceAt(
                                position = position,
                                cube = latestCube.value,
                                transform = transform
                            )
                        }
                    )
                }
                .pointerInput(
                    textureFile?.absolutePath,
                    textureWidth,
                    textureHeight
                ) {
                    var draggingFace: GeckoUvMapper.Face? = null

                    detectDragGestures(
                        onDragStart = { position ->
                            draggingFace = null

                            if (
                                latestTextureState.value.image == null
                            ) {
                                return@detectDragGestures
                            }

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight
                            ) ?: return@detectDragGestures

                            val face = findFaceAt(
                                position = position,
                                cube = latestCube.value,
                                transform = transform
                            )

                            draggingFace = face
                            selectedFace = face
                        },
                        onDragEnd = {
                            draggingFace = null
                        },
                        onDragCancel = {
                            draggingFace = null
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()

                            val face = draggingFace
                                ?: return@detectDragGestures

                            if (
                                latestTextureState.value.image == null
                            ) {
                                return@detectDragGestures
                            }

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight
                            ) ?: return@detectDragGestures

                            val deltaU =
                                dragAmount.x / transform.scale

                            val deltaV =
                                dragAmount.y / transform.scale

                            if (
                                !deltaU.isFinite() ||
                                !deltaV.isFinite()
                            ) {
                                return@detectDragGestures
                            }

                            val currentCube = latestCube.value

                            val updatedUv = translateFaceUv(
                                cube = currentCube,
                                face = face,
                                deltaU = deltaU,
                                deltaV = deltaV
                            )

                            if (updatedUv != currentCube.uv) {
                                latestOnUvChanged.value(updatedUv)
                            }
                        }
                    )
                }
        ) {
            drawRect(
                color = Color(0xFF101016)
            )

            val image = textureState.image
                ?: return@Canvas

            val transform = createUvTransform(
                canvasWidth = size.width,
                canvasHeight = size.height,
                textureWidth = textureWidth,
                textureHeight = textureHeight
            ) ?: return@Canvas

            drawImage(
                image = image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(
                    image.width,
                    image.height
                ),
                dstOffset = IntOffset(
                    transform.offsetX.roundToInt(),
                    transform.offsetY.roundToInt()
                ),
                dstSize = IntSize(
                    transform.displayWidth
                        .roundToInt()
                        .coerceAtLeast(1),
                    transform.displayHeight
                        .roundToInt()
                        .coerceAtLeast(1)
                ),
                filterQuality = FilterQuality.None
            )

            // Сетка текстуры.
            val gridColor = Color(
                red = 0.15f,
                green = 0.15f,
                blue = 0.20f,
                alpha = 0.45f
            )

            if (textureWidth <= 1024) {
                for (u in 16..textureWidth step 16) {
                    val x = transform.offsetX +
                            u * transform.scale

                    drawLine(
                        color = gridColor,
                        start = Offset(
                            x,
                            transform.offsetY
                        ),
                        end = Offset(
                            x,
                            transform.offsetY +
                                    transform.displayHeight
                        ),
                        strokeWidth = 0.5f
                    )
                }
            }

            if (textureHeight <= 1024) {
                for (v in 16..textureHeight step 16) {
                    val y = transform.offsetY +
                            v * transform.scale

                    drawLine(
                        color = gridColor,
                        start = Offset(
                            transform.offsetX,
                            y
                        ),
                        end = Offset(
                            transform.offsetX +
                                    transform.displayWidth,
                            y
                        ),
                        strokeWidth = 0.5f
                    )
                }
            }

            // Граница текстуры.
            drawRect(
                color = Color(0xFF8A899C),
                topLeft = Offset(
                    transform.offsetX,
                    transform.offsetY
                ),
                size = Size(
                    transform.displayWidth,
                    transform.displayHeight
                ),
                style = Stroke(
                    width = 1f
                )
            )

            // Все UV-грани текущего куба.
            val resolvedFaces = GeckoUvMapper.resolve(
                latestCube.value
            )

            for ((face, faceUv) in resolvedFaces) {
                val uvCorners = GeckoUvMapper.corners(
                    faceUv
                )

                if (uvCorners.size != 4) {
                    continue
                }

                val screenCorners = uvCorners.map {
                    transform.toScreen(it)
                }

                val path = Path().apply {
                    moveTo(
                        screenCorners[0].x,
                        screenCorners[0].y
                    )

                    for (index in 1 until screenCorners.size) {
                        lineTo(
                            screenCorners[index].x,
                            screenCorners[index].y
                        )
                    }

                    close()
                }

                val isSelected = face == selectedFace

                val fillColor = if (isSelected) {
                    Color(0x665E55E8)
                } else {
                    Color(0x443A91D0)
                }

                val borderColor = if (isSelected) {
                    Color(0xFFFFD166)
                } else {
                    Color(0xFF58B7EF)
                }

                drawPath(
                    path = path,
                    color = fillColor
                )

                drawPath(
                    path = path,
                    color = borderColor,
                    style = Stroke(
                        width = if (isSelected) 2.5f else 1.5f
                    )
                )
            }
        }

        val selectedFaceText = selectedFace?.let {
            "Выбрана грань: ${faceLabel(it)}"
        } ?: "Выбери UV-грань щелчком мыши."

        Text(
            selectedFaceText,
            color = StudioColors.AccentHover,
            style = MaterialTheme.typography.labelSmall
        )

        Text(
            "Перетаскивай рамку, чтобы переместить UV. Размеры меняются в инспекторе.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        when {
            textureState.loading -> {
                Text(
                    "Загрузка текстуры...",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            textureState.message != null -> {
                Text(
                    textureState.message,
                    color = if (textureState.isError) {
                        StudioColors.Error
                    } else {
                        StudioColors.TextMuted
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

/**
 * Загружает PNG асинхронно, не блокируя UI.
 */
@Composable
private fun rememberUvTextureState(
    textureFile: File?
): UvTextureState {
    val path = textureFile?.absolutePath
    val modified = textureFile?.lastModified() ?: 0L
    val length = textureFile?.length() ?: 0L

    val initialState = if (textureFile == null) {
        UvTextureState(
            message = "PNG-текстура не подключена."
        )
    } else {
        UvTextureState(
            loading = true
        )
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

        value = UvTextureState(
            loading = true
        )

        try {
            val image = withContext(Dispatchers.IO) {
                if (!textureFile.isFile) {
                    throw IOException(
                        "Файл текстуры не найден."
                    )
                }

                val fileSize = textureFile.length()

                if (fileSize <= 0L) {
                    throw IOException(
                        "Файл текстуры пуст."
                    )
                }

                if (fileSize > MAX_UV_TEXTURE_BYTES) {
                    throw IOException(
                        "Текстура превышает лимит 64 MB."
                    )
                }

                val bytes = textureFile.readBytes()

                if (
                    bytes.size.toLong() != fileSize ||
                    bytes.size.toLong() > MAX_UV_TEXTURE_BYTES
                ) {
                    throw IOException(
                        "Размер текстуры изменился во время чтения."
                    )
                }

                Image.makeFromEncoded(
                    bytes
                ).toComposeImageBitmap()
            }

            value = UvTextureState(
                image = image
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = UvTextureState(
                message = error.message
                    ?: "Не удалось загрузить PNG-текстуру.",
                isError = true
            )
        }
    }.value
}

/**
 * Рассчитывает масштабирование текстуры с сохранением пропорций.
 */
private fun createUvTransform(
    canvasWidth: Float,
    canvasHeight: Float,
    textureWidth: Int,
    textureHeight: Int
): UvTextureTransform? {
    if (
        canvasWidth <= 0f ||
        canvasHeight <= 0f ||
        textureWidth <= 0 ||
        textureHeight <= 0
    ) {
        return null
    }

    val scale = min(
        canvasWidth / textureWidth,
        canvasHeight / textureHeight
    )

    if (!scale.isFinite() || scale <= 0f) {
        return null
    }

    val displayWidth = textureWidth * scale
    val displayHeight = textureHeight * scale

    return UvTextureTransform(
        scale = scale,
        offsetX = (canvasWidth - displayWidth) * 0.5f,
        offsetY = (canvasHeight - displayHeight) * 0.5f,
        textureWidth = textureWidth,
        textureHeight = textureHeight
    )
}

/**
 * Находит UV-грань, находящуюся под курсором.
 *
 * При пересечении нескольких UV-областей выбирается
 * самая маленькая область.
 */
private fun findFaceAt(
    position: Offset,
    cube: GeckoGeometryLoader.Cube,
    transform: UvTextureTransform
): GeckoUvMapper.Face? {
    val uvPosition = transform.toUv(position)

    val candidates = GeckoUvMapper.resolve(cube)
        .mapNotNull { (face, faceUv) ->
            val corners = GeckoUvMapper.corners(faceUv)

            if (!isPointInsidePolygon(uvPosition, corners)) {
                return@mapNotNull null
            }

            face to polygonBoundsArea(corners)
        }

    return candidates.minByOrNull {
        it.second
    }?.first
}

/**
 * Проверяет, находится ли точка внутри UV-полигона.
 */
private fun isPointInsidePolygon(
    point: GeckoGeometryLoader.Vec2,
    polygon: List<GeckoGeometryLoader.Vec2>
): Boolean {
    if (polygon.size < 3) {
        return false
    }

    var inside = false
    var previousIndex = polygon.lastIndex

    for (index in polygon.indices) {
        val current = polygon[index]
        val previous = polygon[previousIndex]

        val intersects = (
                (current.y > point.y) !=
                        (previous.y > point.y)
                ) && (
                point.x <
                        (previous.x - current.x) *
                        (point.y - current.y) /
                        (previous.y - current.y) +
                        current.x
                )

        if (intersects) {
            inside = !inside
        }

        previousIndex = index
    }

    return inside
}

/**
 * Площадь ограничивающего прямоугольника полигона.
 */
private fun polygonBoundsArea(
    polygon: List<GeckoGeometryLoader.Vec2>
): Float {
    if (polygon.isEmpty()) {
        return Float.MAX_VALUE
    }

    val minX = polygon.minOf { it.x }
    val maxX = polygon.maxOf { it.x }

    val minY = polygon.minOf { it.y }
    val maxY = polygon.maxOf { it.y }

    return abs(
        (maxX - minX) * (maxY - minY)
    )
}

/**
 * Перемещает выбранную UV-грань.
 *
 * Для Box UV меняется общая начальная координата.
 * Для отдельных UV меняется только выбранная грань.
 */
private fun translateFaceUv(
    cube: GeckoGeometryLoader.Cube,
    face: GeckoUvMapper.Face,
    deltaU: Float,
    deltaV: Float
): GeckoGeometryLoader.CubeUv {
    val uv = cube.uv

    val boxUv = uv.boxUv

    if (boxUv != null) {
        return uv.copy(
            boxUv = GeckoGeometryLoader.Vec2(
                x = boxUv.x + deltaU,
                y = boxUv.y + deltaV
            )
        )
    }

    val faceName = face.key
    val currentFace = uv.faces[faceName]
        ?: return uv

    val updatedFaces = uv.faces.toMutableMap()

    updatedFaces[faceName] = currentFace.copy(
        uv = GeckoGeometryLoader.Vec2(
            x = currentFace.uv.x + deltaU,
            y = currentFace.uv.y + deltaV
        )
    )

    return uv.copy(
        faces = updatedFaces
    )
}

private fun faceLabel(
    face: GeckoUvMapper.Face
): String {
    return when (face) {
        GeckoUvMapper.Face.NORTH -> "Северная"
        GeckoUvMapper.Face.SOUTH -> "Южная"
        GeckoUvMapper.Face.EAST -> "Восточная"
        GeckoUvMapper.Face.WEST -> "Западная"
        GeckoUvMapper.Face.UP -> "Верхняя"
        GeckoUvMapper.Face.DOWN -> "Нижняя"
    }
}
