
package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import net.foxmediax.app.npc.GeckoUvGroupEditor
import net.foxmediax.app.npc.GeckoUvSelection
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import kotlin.math.abs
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

private data class UvSelectionRectangle(
    val start: Offset,
    val end: Offset
) {
    val left: Float
        get() = minOf(start.x, end.x)

    val top: Float
        get() = minOf(start.y, end.y)

    val right: Float
        get() = maxOf(start.x, end.x)

    val bottom: Float
        get() = maxOf(start.y, end.y)

    val width: Float
        get() = right - left

    val height: Float
        get() = bottom - top
}

private enum class UvDragMode {
    NONE,
    MOVE_FACE,
    RESIZE_FACE,
    SELECT_RECT,
    PAN
}

/**
 * 2D UV-редактор выбранного куба.
 *
 * Поддерживает:
 * - отображение PNG-текстуры;
 * - выбор UV-граней;
 * - рамочное выделение UV-граней;
 * - перемещение UV-граней;
 * - изменение размеров UV мышью;
 * - маркеры изменения размера;
 * - Box UV и per-face UV;
 * - отрицательные UV-размеры;
 * - UV-повороты;
 * - масштабирование текстуры;
 * - панорамирование;
 * - сброс масштаба и положения;
 * - множественное выделение UV-граней;
 * - совместное перемещение выбранных граней;
 * - выравнивание граней по краям и центрам;
 * - равномерное распределение граней;
 * - групповое масштабирование;
 * - групповой поворот.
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

    var selectedFaces by remember(
        textureFile?.absolutePath,
        cube.sourceIndex,
        cube.origin,
        cube.size
    ) {
        mutableStateOf<Set<GeckoUvMapper.Face>>(emptySet())
    }

    var activeFace by remember(
        textureFile?.absolutePath,
        cube.sourceIndex,
        cube.origin,
        cube.size
    ) {
        mutableStateOf<GeckoUvMapper.Face?>(null)
    }

    var marqueeSelectionEnabled by remember(
        textureFile?.absolutePath,
        cube.sourceIndex,
        cube.origin,
        cube.size
    ) {
        mutableStateOf(false)
    }

    var marqueeSelectionRectangle by remember {
        mutableStateOf<UvSelectionRectangle?>(null)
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
    val latestSelectedFaces = rememberUpdatedState(selectedFaces)
    val latestActiveFace = rememberUpdatedState(activeFace)
    val latestMarqueeSelectionEnabled =
        rememberUpdatedState(marqueeSelectionEnabled)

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
            .padding(8.dp)
            .verticalScroll(rememberScrollState()),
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

                            val tappedFace = findFaceAt(
                                position = position,
                                cube = latestCube.value,
                                transform = transform
                            ) ?: return@detectTapGestures

                            // Щелчок переключает грань
                            // в групповом выделении.
                            val nextSelection =
                                latestSelectedFaces.value.toMutableSet()

                            if (!nextSelection.add(tappedFace)) {
                                nextSelection.remove(tappedFace)
                            }

                            selectedFaces = nextSelection.toSet()

                            activeFace = if (tappedFace in nextSelection) {
                                tappedFace
                            } else {
                                nextSelection.lastOrNull()
                            }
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
                    var draggingFaces: Set<GeckoUvMapper.Face> = emptySet()
                    var draggingBaseCorner: Int? = null

                    var dragStartPosition = Offset.Zero
                    var dragStartPan = Offset.Zero

                    detectDragGestures(
                        onDragStart = { position ->
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingFaces = emptySet()
                            draggingBaseCorner = null
                            marqueeSelectionRectangle = null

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

                            // Рамочное выделение имеет приоритет
                            // над перемещением и изменением размера граней.
                            if (latestMarqueeSelectionEnabled.value) {
                                dragMode = UvDragMode.SELECT_RECT

                                marqueeSelectionRectangle =
                                    UvSelectionRectangle(
                                        start = position,
                                        end = position
                                    )

                                return@detectDragGestures
                            }

                            // Маркеры доступны, когда выбрана одна грань.
                            val currentActiveFace = latestActiveFace.value
                            val currentSelection = latestSelectedFaces.value

                            val handleIndex =
                                if (currentSelection.size == 1) {
                                    currentActiveFace?.let { face ->
                                        findHandleAt(
                                            position = position,
                                            cube = currentCube,
                                            face = face,
                                            transform = transform
                                        )
                                    }
                                } else {
                                    null
                                }

                            if (
                                currentActiveFace != null &&
                                handleIndex != null
                            ) {
                                val currentFaceUv = GeckoUvMapper
                                    .resolve(currentCube)
                                    .get(currentActiveFace)
                                    ?: return@detectDragGestures

                                draggingFace = currentActiveFace
                                draggingFaces = setOf(currentActiveFace)

                                draggingBaseCorner = screenCornerToBaseCorner(
                                    screenCornerIndex = handleIndex,
                                    rotation = currentFaceUv.rotation
                                )

                                dragMode = UvDragMode.RESIZE_FACE

                                return@detectDragGestures
                            }

                            // Если курсор над гранью — начинаем перемещение.
                            val face = findFaceAt(
                                position = position,
                                cube = currentCube,
                                transform = transform
                            )

                            if (face != null) {
                                val currentSelection =
                                    latestSelectedFaces.value

                                if (face !in currentSelection) {
                                    // Новая грань заменяет прежнюю группу.
                                    selectedFaces = setOf(face)
                                    activeFace = face
                                    draggingFaces = setOf(face)
                                } else {
                                    // Перетаскивание члена группы перемещает группу.
                                    activeFace = face
                                    draggingFaces = currentSelection
                                }

                                draggingFace = face
                                dragMode = UvDragMode.MOVE_FACE
                            } else {
                                dragMode = UvDragMode.PAN
                            }
                        },
                        onDragEnd = {
                            if (dragMode == UvDragMode.SELECT_RECT) {
                                val rectangle = marqueeSelectionRectangle

                                if (
                                    rectangle != null &&
                                    latestTextureState.value.image != null
                                ) {
                                    val transform = createUvTransform(
                                        canvasWidth = size.width.toFloat(),
                                        canvasHeight = size.height.toFloat(),
                                        textureWidth = textureWidth,
                                        textureHeight = textureHeight,
                                        zoom = latestZoom.value,
                                        panOffset = latestPanOffset.value
                                    )

                                    if (transform != null) {
                                        val firstUv = transform.toUv(
                                            Offset(
                                                rectangle.left,
                                                rectangle.top
                                            )
                                        )

                                        val secondUv = transform.toUv(
                                            Offset(
                                                rectangle.right,
                                                rectangle.bottom
                                            )
                                        )

                                        val selection =
                                            GeckoUvSelection.selectFullyContainedFaces(
                                                cube = latestCube.value,
                                                first = firstUv,
                                                second = secondUv
                                            )

                                        selectedFaces = selection
                                        activeFace = selection.lastOrNull()
                                    }
                                }
                            }

                            marqueeSelectionRectangle = null
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingFaces = emptySet()
                            draggingBaseCorner = null
                        },
                        onDragCancel = {
                            marqueeSelectionRectangle = null
                            dragMode = UvDragMode.NONE
                            draggingFace = null
                            draggingFaces = emptySet()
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

                                UvDragMode.SELECT_RECT -> {
                                    marqueeSelectionRectangle =
                                        UvSelectionRectangle(
                                            start = dragStartPosition,
                                            end = change.position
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

                                    GeckoUvGroupEditor.translateFaces(
                                        cube = currentCube,
                                        faces = draggingFaces.ifEmpty {
                                            setOf(face)
                                        },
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

            // UV-грани текущего куба.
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

                val isSelected = face in selectedFaces
                val isActive = face == activeFace

                drawPath(
                    path = path,
                    color = when {
                        isActive -> Color(0x665E55E8)
                        isSelected -> Color(0x554D46C8)
                        else -> Color(0x443A91D0)
                    }
                )

                drawPath(
                    path = path,
                    color = when {
                        isActive -> Color(0xFFFFD166)
                        isSelected -> Color(0xFFB79CFF)
                        else -> Color(0xFF58B7EF)
                    },
                    style = Stroke(
                        width = when {
                            isActive -> 2.5f
                            isSelected -> 2f
                            else -> 1.5f
                        }
                    )
                )

                // Маркеры доступны только для единственной активной грани.
                if (isActive && selectedFaces.size == 1) {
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

            // Визуализация рамки выделения поверх UV-граней.
            marqueeSelectionRectangle?.let { rectangle ->
                val topLeft = Offset(
                    rectangle.left,
                    rectangle.top
                )

                val rectangleSize = Size(
                    rectangle.width,
                    rectangle.height
                )

                drawRect(
                    color = Color(0x335B9EFF),
                    topLeft = topLeft,
                    size = rectangleSize
                )

                drawRect(
                    color = Color(0xFF75B8FF),
                    topLeft = topLeft,
                    size = rectangleSize,
                    style = Stroke(
                        width = 1.5f
                    )
                )
            }
        }

        // Управление групповым выделением.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "Граней: ${selectedFaces.size}/${GeckoUvMapper.resolve(cube).size}",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = {
                    val allFaces = GeckoUvMapper.resolve(cube).keys.toSet()
                    selectedFaces = allFaces
                    activeFace = allFaces.lastOrNull()
                },
                enabled = selectedFaces.size != GeckoUvMapper.resolve(cube).size,
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    "Все",
                    style = MaterialTheme.typography.labelSmall
                )
            }

            TextButton(
                onClick = {
                    selectedFaces = emptySet()
                    activeFace = null
                },
                enabled = selectedFaces.isNotEmpty(),
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    "Снять",
                    style = MaterialTheme.typography.labelSmall
                )
            }

            TextButton(
                onClick = {
                    marqueeSelectionEnabled = !marqueeSelectionEnabled
                    marqueeSelectionRectangle = null
                },
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    if (marqueeSelectionEnabled) {
                        "Рамка: вкл."
                    } else {
                        "Рамка"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (marqueeSelectionEnabled) {
                        StudioColors.AccentHover
                    } else {
                        StudioColors.Text
                    }
                )
            }
        }

        // Выравнивание выбранных UV-граней по горизонтали.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "X:",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_LEFT
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Лево", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_CENTER_X
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Центр", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_RIGHT
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Право", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.DISTRIBUTE_X
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 3,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Распред.", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Выравнивание выбранных UV-граней по вертикали.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Y:",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_TOP
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Верх", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_CENTER_Y
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Центр", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.ALIGN_BOTTOM
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Низ", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.apply(
                        cube,
                        selectedFaces,
                        GeckoUvGroupEditor.Operation.DISTRIBUTE_Y
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 3,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("Распред.", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Масштабирование UV-группы по горизонтали и вертикали.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "Масштаб:",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.scale(
                        cube = cube,
                        faces = selectedFaces,
                        scaleU = 0.9f,
                        scaleV = 1f
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text("X 90%", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.scale(
                        cube = cube,
                        faces = selectedFaces,
                        scaleU = 1.1f,
                        scaleV = 1f
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text("X 110%", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.scale(
                        cube = cube,
                        faces = selectedFaces,
                        scaleU = 1f,
                        scaleV = 0.9f
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text("Y 90%", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.scale(
                        cube = cube,
                        faces = selectedFaces,
                        scaleU = 1f,
                        scaleV = 1.1f
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
            ) {
                Text("Y 110%", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Поворот выбранной группы на 90 градусов.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Поворот:",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.rotate(
                        cube = cube,
                        faces = selectedFaces,
                        quarterTurnsClockwise = -1
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("↶ 90°", style = MaterialTheme.typography.labelSmall)
            }

            TextButton(
                onClick = {
                    GeckoUvGroupEditor.rotate(
                        cube = cube,
                        faces = selectedFaces,
                        quarterTurnsClockwise = 1
                    )?.let(latestOnUvChanged.value)
                },
                enabled = selectedFaces.size >= 2,
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp)
            ) {
                Text("↷ 90°", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Управление масштабом отображения текстуры.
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

        val faceStatus = when {
            selectedFaces.size > 1 ->
                "Выделено граней: ${selectedFaces.size}."

            activeFace != null ->
                "Грань: ${faceLabel(activeFace!!)}."

            else ->
                "Щёлкай по граням, чтобы добавлять их в выделение."
        }

        Text(
            when {
                textureState.loading -> "Загрузка текстуры..."
                textureState.message != null -> textureState.message
                marqueeSelectionEnabled ->
                    "$faceStatus Рамкой выделяй полностью попавшие в неё грани."
                else ->
                    "$faceStatus Перетаскивание двигает группу. Масштаб и поворот работают с несколькими гранями."
            },
            color = when {
                textureState.isError -> StudioColors.Error
                marqueeSelectionEnabled -> StudioColors.AccentHover
                selectedFaces.isNotEmpty() -> StudioColors.AccentHover
                else -> StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 2
        )
    }
}

/**
 * Асинхронно загружает PNG.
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
 */
private fun findHandleAt(
    position: Offset,
    cube: GeckoGeometryLoader.Cube,
    face: GeckoUvMapper.Face,
    transform: UvTextureTransform
): Int? {
    val faceUv = GeckoUvMapper.resolve(cube)
        .get(face)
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
 * Изменяет размер UV выбранной грани.
 *
 * Box UV преобразуется в отдельные UV-граням.
 * Координаты остальных граней сохраняются.
 */
private fun resizeFaceUv(
    cube: GeckoGeometryLoader.Cube,
    face: GeckoUvMapper.Face,
    baseCornerIndex: Int,
    targetUv: GeckoGeometryLoader.Vec2
): GeckoGeometryLoader.CubeUv {
    val resolvedFaces = GeckoUvMapper.resolve(cube)

    val currentFace = resolvedFaces
        .get(face)
        ?: return cube.uv

    val resizedFace = resizeFaceRectangle(
        faceUv = currentFace,
        baseCornerIndex = baseCornerIndex,
        targetUv = targetUv
    )

    val updatedFaces: MutableMap<String, GeckoGeometryLoader.CubeFaceUv> =
        linkedMapOf()

    if (cube.uv.boxUv != null) {
        resolvedFaces.forEach { (resolvedFace, faceUv) ->
            updatedFaces[resolvedFace.key] =
                GeckoGeometryLoader.CubeFaceUv(
                    uv = faceUv.uv,
                    uvSize = faceUv.uvSize,
                    uvRotation = faceUv.rotation
                )
        }
    } else {
        updatedFaces.putAll(cube.uv.faces)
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
 * Сохраняет знак размера и не позволяет
 * сделать его нулевым или слишком маленьким.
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
