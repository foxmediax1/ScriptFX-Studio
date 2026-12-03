
package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

private const val MAX_UV_TEXTURE_BYTES = 64L * 1024L * 1024L

private const val MIN_UV_SIZE = 0.25f
private const val MIN_UV_ZOOM = 0.5f
private const val MAX_UV_ZOOM = 8f

private const val UV_HANDLE_RADIUS = 6f
private const val UV_HANDLE_HIT_RADIUS = 13f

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

private enum class UvDragMode {
    NONE,
    MOVE_FACE,
    RESIZE_FACE,
    PAN
}

/**
 * 2D UV-редактор выбранного куба.
 *
 * Возможности:
 * - отображение PNG-текстуры;
 * - отображение UV-развёртки всех граней;
 * - выбор UV-грани;
 * - перемещение UV-граней;
 * - изменение размера UV мышью;
 * - маркеры изменения размера;
 * - Box UV и per-face UV;
 * - сохранение отрицательных UV-размеров;
 * - сохранение UV-поворотов;
 * - масштабирование текстуры;
 * - панорамирование текстуры;
 * - сброс масштаба и положения.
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

    var zoom by remember(
        textureFile?.absolutePath,
        textureWidth,
        textureHeight
    ) {
        mutableFloatStateOf(1f)
    }

    var panOffset by remember(
        textureFile?.absolutePath,
        textureWidth,
        textureHeight
    ) {
        mutableStateOf(Offset.Zero)
    }

    val latestCube = rememberUpdatedState(cube)
    val latestTextureState = rememberUpdatedState(textureState)
    val latestOnUvChanged = rememberUpdatedState(onUvChanged)
    val latestZoom = rememberUpdatedState(zoom)
    val latestPanOffset = rememberUpdatedState(panOffset)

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
        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                .height(125.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(StudioColors.Background)
                .pointerInput(
                    textureFile?.absolutePath,
                    textureWidth,
                    textureHeight
                ) {
                    detectTapGestures(
                        onTap = { position ->
                            if (latestTextureState.value.image == null) {
                                selectedFace = null
                                return@detectTapGestures
                            }

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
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
                    var dragMode = UvDragMode.NONE

                    var draggingFace: GeckoUvMapper.Face? = null
                    var draggingBaseCorner: Int? = null

                    var dragStartPosition = Offset.Zero
                    var dragStartPan = Offset.Zero

                    detectDragGestures(
                        onDragStart = { position ->
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingBaseCorner = null

                            if (latestTextureState.value.image == null) {
                                return@detectDragGestures
                            }

                            val currentCube = latestCube.value

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
                            ) ?: return@detectDragGestures

                            dragStartPosition = position
                            dragStartPan = latestPanOffset.value

                            // Сначала проверяем маркеры
                            // выбранной грани.
                            val activeFace = selectedFace

                            val handleIndex = activeFace?.let {
                                findHandleAt(
                                    position = position,
                                    cube = currentCube,
                                    face = it,
                                    transform = transform
                                )
                            }

                            if (
                                activeFace != null &&
                                handleIndex != null
                            ) {
                                val currentFaceUv =
                                    GeckoUvMapper.resolve(currentCube)
                                [activeFace]
                                    ?: return@detectDragGestures

                                draggingFace = activeFace

                                draggingBaseCorner =
                                    screenCornerToBaseCorner(
                                        screenCornerIndex = handleIndex,
                                        rotation = currentFaceUv.rotation
                                    )

                                dragMode = UvDragMode.RESIZE_FACE

                                return@detectDragGestures
                            }

                            // Если курсор находится над UV-гранью,
                            // начинаем её перемещение.
                            val face = findFaceAt(
                                position = position,
                                cube = currentCube,
                                transform = transform
                            )

                            if (face != null) {
                                selectedFace = face
                                draggingFace = face
                                dragMode = UvDragMode.MOVE_FACE
                            } else {
                                // Пустая область используется
                                // для панорамирования текстуры.
                                dragMode = UvDragMode.PAN
                            }
                        },
                        onDragEnd = {
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingBaseCorner = null
                        },
                        onDragCancel = {
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingBaseCorner = null
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()

                            when (dragMode) {
                                UvDragMode.NONE -> {
                                    return@detectDragGestures
                                }

                                UvDragMode.PAN -> {
                                    val delta = change.position -
                                            dragStartPosition

                                    panOffset = Offset(
                                        x = (dragStartPan.x + delta.x)
                                            .coerceIn(-10000f, 10000f),
                                        y = (dragStartPan.y + delta.y)
                                            .coerceIn(-10000f, 10000f)
                                    )

                                    return@detectDragGestures
                                }

                                else -> Unit
                            }

                            val face = draggingFace
                                ?: return@detectDragGestures

                            if (latestTextureState.value.image == null) {
                                return@detectDragGestures
                            }

                            val transform = createUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
                            ) ?: return@detectDragGestures

                            val currentCube = latestCube.value

                            val updatedUv = when (dragMode) {
                                UvDragMode.MOVE_FACE -> {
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

                                    translateFaceUv(
                                        cube = currentCube,
                                        face = face,
                                        deltaU = deltaU,
                                        deltaV = deltaV
                                    )
                                }

                                UvDragMode.RESIZE_FACE -> {
                                    val baseCorner =
                                        draggingBaseCorner
                                            ?: return@detectDragGestures

                                    val targetUv = transform.toUv(
                                        change.position
                                    )

                                    resizeFaceUv(
                                        cube = currentCube,
                                        face = face,
                                        baseCornerIndex = baseCorner,
                                        targetUv = targetUv
                                    )
                                }

                                else -> {
                                    return@detectDragGestures
                                }
                            }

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
                textureHeight = textureHeight,
                zoom = zoom,
                panOffset = panOffset
            ) ?: return@Canvas

            // PNG-текстура.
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
                filterQuality = if (zoom >= 1f) {
                    FilterQuality.None
                } else {
                    FilterQuality.Low
                }
            )

            // Сетка текстуры.
            val gridColor = Color(
                red = 0.15f,
                green = 0.15f,
                blue = 0.20f,
                alpha = 0.45f
            )

            if (textureWidth <= 1024 && transform.scale >= 0.15f) {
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

            if (textureHeight <= 1024 && transform.scale >= 0.15f) {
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
                val uvCorners = GeckoUvMapper.corners(faceUv)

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

                // Маркеры изменения размера
                // рисуются только у выбранной грани.
                if (isSelected) {
                    for (corner in screenCorners) {
                        drawCircle(
                            color = Color(0xFFFFD166),
                            radius = UV_HANDLE_RADIUS + 1.5f,
                            center = corner
                        )

                        drawCircle(
                            color = Color(0xFF24232E),
                            radius = UV_HANDLE_RADIUS - 1f,
                            center = corner
                        )
                    }
                }
            }
        }

        // Управление масштабом.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "${(zoom * 100f).roundToInt()}%",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Slider(
                value = zoom,
                onValueChange = {
                    zoom = it.coerceIn(
                        MIN_UV_ZOOM,
                        MAX_UV_ZOOM
                    )
                },
                valueRange = MIN_UV_ZOOM..MAX_UV_ZOOM,
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            )

            TextButton(
                onClick = {
                    zoom = 1f
                    panOffset = Offset.Zero
                },
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    "Сброс",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        val faceStatus = selectedFace?.let {
            "Грань: ${faceLabel(it)}"
        } ?: "Выбери грань щелчком мыши."

        val footerMessage = when {
            textureState.loading -> "Загрузка текстуры..."

            textureState.message != null ->
                textureState.message

            else ->
                "$faceStatus Перетаскивай грань или маркеры. Пустая область — перемещение."
        }

        Text(
            footerMessage,
            color = when {
                textureState.isError -> StudioColors.Error
                selectedFace != null -> StudioColors.AccentHover
                else -> StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2
        )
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
 * Рассчитывает масштабирование текстуры
 * с сохранением пропорций.
 */
private fun createUvTransform(
    canvasWidth: Float,
    canvasHeight: Float,
    textureWidth: Int,
    textureHeight: Int,
    zoom: Float,
    panOffset: Offset
): UvTextureTransform? {
    if (
        canvasWidth <= 0f ||
        canvasHeight <= 0f ||
        textureWidth <= 0 ||
        textureHeight <= 0
    ) {
        return null
    }

    val fitScale = min(
        canvasWidth / textureWidth,
        canvasHeight / textureHeight
    )

    val scale = fitScale * zoom

    if (!scale.isFinite() || scale <= 0f) {
        return null
    }

    val displayWidth = textureWidth * scale
    val displayHeight = textureHeight * scale

    return UvTextureTransform(
        scale = scale,
        offsetX = (canvasWidth - displayWidth) * 0.5f +
                panOffset.x,
        offsetY = (canvasHeight - displayHeight) * 0.5f +
                panOffset.y,
        textureWidth = textureWidth,
        textureHeight = textureHeight
    )
}

/**
 * Находит UV-грань под курсором.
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
 * Находит маркер изменения размера выбранной грани.
 *
 * Возвращается индекс экранного угла.
 */
private fun findHandleAt(
    position: Offset,
    cube: GeckoGeometryLoader.Cube,
    face: GeckoUvMapper.Face,
    transform: UvTextureTransform
): Int? {
    val faceUv = GeckoUvMapper.resolve(cube)[face]
        ?: return null

    val corners = GeckoUvMapper.corners(faceUv)

    val maximumDistanceSquared =
        UV_HANDLE_HIT_RADIUS * UV_HANDLE_HIT_RADIUS

    return corners.mapIndexedNotNull { index, uv ->
        val screen = transform.toScreen(uv)

        val dx = position.x - screen.x
        val dy = position.y - screen.y

        val distanceSquared = dx * dx + dy * dy

        if (distanceSquared <= maximumDistanceSquared) {
            index to distanceSquared
        } else {
            null
        }
    }.minByOrNull {
        it.second
    }?.first
}

/**
 * Преобразует индекс экранного угла
 * в индекс исходного угла до UV-поворота.
 */
private fun screenCornerToBaseCorner(
    screenCornerIndex: Int,
    rotation: Int
): Int {
    val rotationOffset = when (rotation) {
        90 -> 3
        180 -> 2
        270 -> 1
        else -> 0
    }

    return (screenCornerIndex + rotationOffset) % 4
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

/**
 * Изменяет размер UV выбранной грани.
 *
 * Для Box UV выполняется преобразование всей развёртки
 * в per-face UV. Координаты остальных граней сохраняются.
 */
private fun resizeFaceUv(
    cube: GeckoGeometryLoader.Cube,
    face: GeckoUvMapper.Face,
    baseCornerIndex: Int,
    targetUv: GeckoGeometryLoader.Vec2
): GeckoGeometryLoader.CubeUv {
    val resolvedFaces = GeckoUvMapper.resolve(cube)

    val currentFace = resolvedFaces[face]
        ?: return cube.uv

    val resizedFace = resizeFaceRectangle(
        faceUv = currentFace,
        baseCornerIndex = baseCornerIndex,
        targetUv = targetUv
    )

    val updatedFaces = if (cube.uv.boxUv != null) {
        // Box UV разворачиваем в отдельные UV каждой грани.
        // Используем уже разрешённые координаты Mapper,
        // поэтому сохраняется текущая зеркальность.
        resolvedFaces.mapValues { (_, faceUv) ->
            GeckoGeometryLoader.CubeFaceUv(
                uv = faceUv.uv,
                uvSize = faceUv.uvSize,
                uvRotation = faceUv.rotation
            )
        }.toMutableMap()
    } else {
        cube.uv.faces.toMutableMap()
    }

    updatedFaces[face.key] = resizedFace

    return GeckoGeometryLoader.CubeUv(
        boxUv = null,
        faces = updatedFaces
    )
}

/**
 * Пересчитывает прямоугольную UV-грань.
 *
 * Противоположный угол остаётся неподвижным.
 * Знак исходных размеров сохраняется.
 * Размер не может стать меньше MIN_UV_SIZE.
 */
private fun resizeFaceRectangle(
    faceUv: GeckoUvMapper.FaceUv,
    baseCornerIndex: Int,
    targetUv: GeckoGeometryLoader.Vec2
): GeckoGeometryLoader.CubeFaceUv {
    val originalU = faceUv.uv.x
    val originalV = faceUv.uv.y

    val originalWidth = faceUv.uvSize.x
    val originalHeight = faceUv.uvSize.y

    val baseCorners = listOf(
        GeckoGeometryLoader.Vec2(
            originalU,
            originalV + originalHeight
        ),
        GeckoGeometryLoader.Vec2(
            originalU + originalWidth,
            originalV + originalHeight
        ),
        GeckoGeometryLoader.Vec2(
            originalU + originalWidth,
            originalV
        ),
        GeckoGeometryLoader.Vec2(
            originalU,
            originalV
        )
    )

    val oppositeCorner = baseCorners[
        (baseCornerIndex + 2) % 4
    ]

    var newU = originalU
    var newV = originalV
    var newWidth = originalWidth
    var newHeight = originalHeight

    when (baseCornerIndex) {
        0 -> {
            newU = targetUv.x
            newV = oppositeCorner.y

            newWidth = signedMinimumSize(
                oppositeCorner.x - targetUv.x,
                originalWidth
            )

            newHeight = signedMinimumSize(
                targetUv.y - oppositeCorner.y,
                originalHeight
            )
        }

        1 -> {
            newU = oppositeCorner.x
            newV = oppositeCorner.y

            newWidth = signedMinimumSize(
                targetUv.x - oppositeCorner.x,
                originalWidth
            )

            newHeight = signedMinimumSize(
                targetUv.y - oppositeCorner.y,
                originalHeight
            )
        }

        2 -> {
            newU = oppositeCorner.x
            newV = targetUv.y

            newWidth = signedMinimumSize(
                targetUv.x - oppositeCorner.x,
                originalWidth
            )

            newHeight = signedMinimumSize(
                oppositeCorner.y - targetUv.y,
                originalHeight
            )
        }

        3 -> {
            newU = targetUv.x
            newV = targetUv.y

            newWidth = signedMinimumSize(
                oppositeCorner.x - targetUv.x,
                originalWidth
            )

            newHeight = signedMinimumSize(
                oppositeCorner.y - targetUv.y,
                originalHeight
            )
        }
    }

    return GeckoGeometryLoader.CubeFaceUv(
        uv = GeckoGeometryLoader.Vec2(
            x = newU,
            y = newV
        ),
        uvSize = GeckoGeometryLoader.Vec2(
            x = newWidth,
            y = newHeight
        ),
        uvRotation = faceUv.rotation
    )
}

/**
 * Сохраняет знак размера и не позволяет сделать
 * его нулевым или слишком маленьким.
 */
private fun signedMinimumSize(
    value: Float,
    originalValue: Float
): Float {
    val magnitude = abs(value)
        .coerceAtLeast(MIN_UV_SIZE)

    return if (originalValue < 0f) {
        -magnitude
    } else {
        magnitude
    }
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
