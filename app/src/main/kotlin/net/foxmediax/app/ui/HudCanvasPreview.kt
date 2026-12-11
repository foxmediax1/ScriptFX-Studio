package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.foxmediax.app.hud.HudDefinition
import net.foxmediax.app.hud.HudElement
import net.foxmediax.app.hud.HudElementType
import net.foxmediax.app.hud.HudImageResolver
import net.foxmediax.app.npc.PngTextureHeader
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import java.nio.file.Files
import androidx.compose.foundation.layout.fillMaxSize

private const val HUD_CANVAS_SCREEN_WIDTH = 640f
private const val HUD_CANVAS_SCREEN_HEIGHT = 360f

private const val MAX_HUD_IMAGE_BYTES = 64L * 1024L * 1024L
private const val MAX_HUD_TOTAL_IMAGE_BYTES = 128L * 1024L * 1024L
private const val MAX_HUD_IMAGE_COUNT = 64
private const val MAX_HUD_TOTAL_PIXELS = 16_777_216L

private data class HudCanvasTransform(
    val scale: Float,
    val screenOrigin: Offset,
    val panelOrigin: Offset
)

private data class HudPreviewImageState(
    val bitmap: ImageBitmap? = null,
    val error: String? = null
)

private fun calculateHudCanvasTransform(
    viewWidth: Float,
    viewHeight: Float,
    definition: HudDefinition
): HudCanvasTransform {
    val availableWidth = (viewWidth - 32f).coerceAtLeast(1f)
    val availableHeight = (viewHeight - 32f).coerceAtLeast(1f)

    val scale = minOf(
        availableWidth / HUD_CANVAS_SCREEN_WIDTH,
        availableHeight / HUD_CANVAS_SCREEN_HEIGHT
    ).coerceAtLeast(0.01f)

    val screenOrigin = Offset(
        x = (viewWidth - HUD_CANVAS_SCREEN_WIDTH * scale) / 2f,
        y = (viewHeight - HUD_CANVAS_SCREEN_HEIGHT * scale) / 2f
    )

    val panelX = when (definition.anchor) {
        net.foxmediax.app.hud.HudAnchor.TOP_LEFT,
        net.foxmediax.app.hud.HudAnchor.CENTER_LEFT,
        net.foxmediax.app.hud.HudAnchor.BOTTOM_LEFT ->
            definition.offsetX

        net.foxmediax.app.hud.HudAnchor.TOP_CENTER,
        net.foxmediax.app.hud.HudAnchor.CENTER,
        net.foxmediax.app.hud.HudAnchor.BOTTOM_CENTER ->
            (HUD_CANVAS_SCREEN_WIDTH - definition.width) / 2f +
                    definition.offsetX

        net.foxmediax.app.hud.HudAnchor.TOP_RIGHT,
        net.foxmediax.app.hud.HudAnchor.CENTER_RIGHT,
        net.foxmediax.app.hud.HudAnchor.BOTTOM_RIGHT ->
            HUD_CANVAS_SCREEN_WIDTH - definition.width -
                    definition.offsetX
    }

    val panelY = when (definition.anchor) {
        net.foxmediax.app.hud.HudAnchor.TOP_LEFT,
        net.foxmediax.app.hud.HudAnchor.TOP_CENTER,
        net.foxmediax.app.hud.HudAnchor.TOP_RIGHT ->
            definition.offsetY

        net.foxmediax.app.hud.HudAnchor.CENTER_LEFT,
        net.foxmediax.app.hud.HudAnchor.CENTER,
        net.foxmediax.app.hud.HudAnchor.CENTER_RIGHT ->
            (HUD_CANVAS_SCREEN_HEIGHT - definition.height) / 2f +
                    definition.offsetY

        net.foxmediax.app.hud.HudAnchor.BOTTOM_LEFT,
        net.foxmediax.app.hud.HudAnchor.BOTTOM_CENTER,
        net.foxmediax.app.hud.HudAnchor.BOTTOM_RIGHT ->
            HUD_CANVAS_SCREEN_HEIGHT - definition.height -
                    definition.offsetY
    }

    return HudCanvasTransform(
        scale = scale,
        screenOrigin = screenOrigin,
        panelOrigin = Offset(panelX, panelY)
    )
}

private fun hitTestHudCanvasElement(
    pointer: Offset,
    viewWidth: Float,
    viewHeight: Float,
    definition: HudDefinition
): HudElement? {
    val transform = calculateHudCanvasTransform(
        viewWidth = viewWidth,
        viewHeight = viewHeight,
        definition = definition
    )

    val screenX =
        (pointer.x - transform.screenOrigin.x) / transform.scale

    val screenY =
        (pointer.y - transform.screenOrigin.y) / transform.scale

    // Не ограничиваем координаты виртуальным экраном 640 × 360.
    // Элементы могут выходить за его границы.

    val localX = screenX - transform.panelOrigin.x
    val localY = screenY - transform.panelOrigin.y

    return definition.elements
        .asReversed()
        .firstOrNull { element ->
            element.visible &&
                    localX >= element.x &&
                    localY >= element.y &&
                    localX <= element.x + element.w &&
                    localY <= element.y + element.h
        }
}

private fun loadHudPreviewImage(
    projectRoot: File,
    imagePath: String
): HudPreviewImageState {
    val file = HudImageResolver.resolve(
        projectRoot = projectRoot,
        imagePath = imagePath
    ) ?: throw IOException(
        "PNG не найден: $imagePath"
    )

    if (
        Files.isSymbolicLink(file.toPath()) ||
        !file.isFile
    ) {
        throw IOException(
            "Путь изображения недоступен."
        )
    }

    val initialSize = file.length()

    if (initialSize < PngTextureHeader.HEADER_SIZE.toLong()) {
        throw IOException(
            "PNG-файл слишком короткий."
        )
    }

    if (initialSize > MAX_HUD_IMAGE_BYTES) {
        throw IOException(
            "PNG превышает лимит 64 MB."
        )
    }

    val bytes = file.readBytes()

    if (bytes.size.toLong() != initialSize) {
        throw IOException(
            "Файл PNG изменился во время чтения."
        )
    }

    val dimensions = PngTextureHeader.read(bytes)

    val decoded = Image.makeFromEncoded(bytes)

    require(
        decoded.width == dimensions.width &&
                decoded.height == dimensions.height
    ) {
        "Размеры декодированного PNG не совпадают с заголовком."
    }

    return HudPreviewImageState(
        bitmap = decoded.toComposeImageBitmap()
    )
}

@Composable
fun HudCanvasPreview(
    projectRoot: File,
    definition: HudDefinition,
    imageRevision: Int,
    selectedElementId: String?,
    onSelectElement: (String?) -> Unit,
    onMoveElement: (String, Float, Float) -> Unit,
    showSnapGrid: Boolean = false,
    snapGridSize: Int = 8
) {
    val textMeasurer = rememberTextMeasurer()

    val latestDefinition by rememberUpdatedState(definition)
    val latestOnSelectElement by rememberUpdatedState(onSelectElement)
    val latestOnMoveElement by rememberUpdatedState(onMoveElement)
    val latestSelectedElementId by rememberUpdatedState(selectedElementId)

    // Ключ зависит только от ID и пути, а не от координат.
    // Перетаскивание поэтому не запускает повторную загрузку PNG.
    val imageSources = remember(definition.elements) {
        definition.elements
            .filter {
                it.type == HudElementType.IMAGE
            }
            .map {
                it.id to it.imagePath
            }
    }

    val imageStates by produceState(
        initialValue = emptyMap<String, HudPreviewImageState>(),
        key1 = projectRoot.absolutePath,
        key2 = imageSources,
        key3 = imageRevision
    ) {
        value = withContext(Dispatchers.IO) {
            val result =
                linkedMapOf<String, HudPreviewImageState>()

            var totalBytes = 0L
            var totalPixels = 0L

            imageSources.forEachIndexed { index, source ->
                val (elementId, imagePath) = source

                if (index >= MAX_HUD_IMAGE_COUNT) {
                    result[elementId] = HudPreviewImageState(
                        error = "Превышено количество PNG для предпросмотра."
                    )
                    return@forEachIndexed
                }

                val imageFile = HudImageResolver.resolve(
                    projectRoot = projectRoot,
                    imagePath = imagePath
                )

                val imageState = try {
                    val file = imageFile
                        ?: throw IOException(
                            "PNG не найден: $imagePath"
                        )

                    if (
                        Files.isSymbolicLink(file.toPath()) ||
                        !file.isFile
                    ) {
                        throw IOException(
                            "PNG имеет недопустимый тип."
                        )
                    }

                    val fileSize = file.length()

                    if (
                        fileSize < PngTextureHeader.HEADER_SIZE.toLong()
                    ) {
                        throw IOException(
                            "PNG слишком короткий."
                        )
                    }

                    if (fileSize > MAX_HUD_IMAGE_BYTES) {
                        throw IOException(
                            "PNG превышает лимит 64 MB."
                        )
                    }

                    if (
                        totalBytes + fileSize >
                        MAX_HUD_TOTAL_IMAGE_BYTES
                    ) {
                        throw IOException(
                            "Превышен общий лимит размера PNG."
                        )
                    }

                    val bytes = file.readBytes()

                    if (bytes.size.toLong() != fileSize) {
                        throw IOException(
                            "PNG изменился во время чтения."
                        )
                    }

                    val dimensions = PngTextureHeader.read(bytes)

                    val pixels =
                        dimensions.width.toLong() *
                                dimensions.height.toLong()

                    if (
                        totalPixels + pixels >
                        MAX_HUD_TOTAL_PIXELS
                    ) {
                        throw IOException(
                            "Превышен общий лимит пикселей предпросмотра."
                        )
                    }

                    val decoded = Image.makeFromEncoded(bytes)

                    require(
                        decoded.width == dimensions.width &&
                                decoded.height == dimensions.height
                    ) {
                        "Некорректные размеры PNG."
                    }

                    totalBytes += fileSize
                    totalPixels += pixels

                    HudPreviewImageState(
                        bitmap = decoded.toComposeImageBitmap()
                    )
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    HudPreviewImageState(
                        error = error.message
                            ?: "Не удалось загрузить PNG."
                    )
                }

                result[elementId] = imageState
            }

            result
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(definition.id) {
                detectTapGestures { pointer ->
                    val current = latestDefinition

                    val hit = hitTestHudCanvasElement(
                        pointer = pointer,
                        viewWidth = size.width.toFloat(),
                        viewHeight = size.height.toFloat(),
                        definition = current
                    )

                    latestOnSelectElement(hit?.id)
                }
            }
            .pointerInput(definition.id) {
                var draggingElementId: String? = null

                var dragStartPointer = Offset.Zero

                var dragStartElementX = 0f
                var dragStartElementY = 0f

                var dragScale = 1f

                detectDragGestures(
                    onDragStart = { pointer ->
                        val current = latestDefinition

                        // Сначала пытаемся выбрать элемент непосредственно под курсором.
                        val hit = hitTestHudCanvasElement(
                            pointer = pointer,
                            viewWidth = size.width.toFloat(),
                            viewHeight = size.height.toFloat(),
                            definition = current
                        )

                        // Если курсор находится на пустом участке,
                        // разрешаем перемещать ранее выделенный элемент.
                        // Это позволяет вернуть полностью вышедший за границы элемент.
                        val dragTarget = hit ?: current.elements.firstOrNull {
                            it.id == latestSelectedElementId
                        }

                        draggingElementId = dragTarget?.id

                        if (dragTarget != null) {
                            dragStartPointer = pointer

                            dragStartElementX = dragTarget.x
                            dragStartElementY = dragTarget.y

                            dragScale = calculateHudCanvasTransform(
                                viewWidth = size.width.toFloat(),
                                viewHeight = size.height.toFloat(),
                                definition = current
                            ).scale.coerceAtLeast(0.01f)

                            latestOnSelectElement(dragTarget.id)
                        } else {
                            latestOnSelectElement(null)
                        }
                    },

                    onDragEnd = {
                        draggingElementId = null
                    },

                    onDragCancel = {
                        draggingElementId = null
                    },

                    onDrag = { change, _ ->
                        val elementId = draggingElementId
                            ?: return@detectDragGestures

                        val pointerDelta =
                            change.position - dragStartPointer

                        val newX = dragStartElementX +
                                pointerDelta.x / dragScale

                        val newY = dragStartElementY +
                                pointerDelta.y / dragScale

                        latestOnMoveElement(
                            elementId,
                            newX,
                            newY
                        )

                        change.consume()
                    }
                )
            }
    ) {
        val transform = calculateHudCanvasTransform(
            viewWidth = size.width,
            viewHeight = size.height,
            definition = definition
        )

        val scale = transform.scale

        val screenWidth =
            HUD_CANVAS_SCREEN_WIDTH * scale

        val screenHeight =
            HUD_CANVAS_SCREEN_HEIGHT * scale

        val screenLeft = transform.screenOrigin.x
        val screenTop = transform.screenOrigin.y

        // Minecraft screen background.
        drawRect(
            color = Color(0xFF11141D),
            topLeft = transform.screenOrigin,
            size = Size(
                screenWidth,
                screenHeight
            )
        )

        // Preview grid.
        var gridX = 0f

        while (gridX <= HUD_CANVAS_SCREEN_WIDTH) {
            val x = screenLeft + gridX * scale

            drawLine(
                color = Color(0xFF252A35),
                start = Offset(x, screenTop),
                end = Offset(
                    x,
                    screenTop + screenHeight
                ),
                strokeWidth = 0.6f
            )

            gridX += 32f
        }

        var gridY = 0f

        while (gridY <= HUD_CANVAS_SCREEN_HEIGHT) {
            val y = screenTop + gridY * scale

            drawLine(
                color = Color(0xFF252A35),
                start = Offset(screenLeft, y),
                end = Offset(
                    screenLeft + screenWidth,
                    y
                ),
                strokeWidth = 0.6f
            )

            gridY += 32f
        }

        // Дополнительная сетка для точного позиционирования.
        if (showSnapGrid) {
            val step = snapGridSize.coerceIn(1, 256).toFloat()

            var snapX = step

            while (snapX < HUD_CANVAS_SCREEN_WIDTH) {
                val x = screenLeft + snapX * scale

                drawLine(
                    color = Color(0x223A4660),
                    start = Offset(x, screenTop),
                    end = Offset(
                        x,
                        screenTop + screenHeight
                    ),
                    strokeWidth = 0.5f
                )

                snapX += step
            }

            var snapY = step

            while (snapY < HUD_CANVAS_SCREEN_HEIGHT) {
                val y = screenTop + snapY * scale

                drawLine(
                    color = Color(0x223A4660),
                    start = Offset(screenLeft, y),
                    end = Offset(
                        screenLeft + screenWidth,
                        y
                    ),
                    strokeWidth = 0.5f
                )

                snapY += step
            }
        }

        drawRect(
            color = Color(0xFF454A58),
            topLeft = transform.screenOrigin,
            size = Size(screenWidth, screenHeight),
            style = Stroke(1f)
        )

        // HUD panel background.
        val panelOrigin = Offset(
            x = screenLeft + transform.panelOrigin.x * scale,
            y = screenTop + transform.panelOrigin.y * scale
        )

        drawRect(
            color = Color(definition.background),
            topLeft = panelOrigin,
            size = Size(
                definition.width * scale,
                definition.height * scale
            )
        )

        definition.elements.forEach { element ->
            if (!element.visible) {
                return@forEach
            }

            val elementOrigin = Offset(
                x = panelOrigin.x + element.x * scale,
                y = panelOrigin.y + element.y * scale
            )

            val elementWidth = element.w * scale
            val elementHeight = element.h * scale

            val elementSize = Size(
                elementWidth,
                elementHeight
            )

            when (element.type) {
                HudElementType.RECT -> {
                    drawRect(
                        color = Color(element.color),
                        topLeft = elementOrigin,
                        size = elementSize
                    )
                }

                HudElementType.TEXT -> {
                    val textOrigin = elementOrigin

                    if (
                        textOrigin.x.isFinite() &&
                        textOrigin.y.isFinite() &&
                        textOrigin.x >= 0f &&
                        textOrigin.x < size.width &&
                        textOrigin.y >= 0f &&
                        textOrigin.y < size.height
                    ) {
                        drawText(
                            textMeasurer = textMeasurer,
                            text = element.text,
                            topLeft = textOrigin,
                            style = TextStyle(
                                color = Color(element.color),
                                fontSize = (
                                        element.fontSize * scale
                                        ).coerceIn(6f, 44f).sp
                            )
                        )
                    }
                }

                HudElementType.IMAGE -> {
                    val image = imageStates[element.id]?.bitmap

                    if (image != null) {
                        drawImage(
                            image = image,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(
                                image.width,
                                image.height
                            ),
                            dstOffset = IntOffset(
                                elementOrigin.x.toInt(),
                                elementOrigin.y.toInt()
                            ),
                            dstSize = IntSize(
                                elementWidth.toInt().coerceAtLeast(1),
                                elementHeight.toInt().coerceAtLeast(1)
                            ),
                            filterQuality = FilterQuality.Medium
                        )
                    } else {
                        drawRect(
                            color = Color(0x553B77B8),
                            topLeft = elementOrigin,
                            size = elementSize
                        )

                        drawRect(
                            color = Color(0xFF6B9DD1),
                            topLeft = elementOrigin,
                            size = elementSize,
                            style = Stroke(1f)
                        )

                        val labelOrigin = Offset(
                            elementOrigin.x + 4f * scale,
                            elementOrigin.y + 4f * scale
                        )

                        if (
                            labelOrigin.x.isFinite() &&
                            labelOrigin.y.isFinite() &&
                            labelOrigin.x >= 0f &&
                            labelOrigin.x < size.width &&
                            labelOrigin.y >= 0f &&
                            labelOrigin.y < size.height
                        ) {
                            drawText(
                                textMeasurer = textMeasurer,
                                text = "PNG",
                                topLeft = labelOrigin,
                                style = TextStyle(
                                    color = Color.White,
                                    fontSize = (10f * scale)
                                        .coerceIn(6f, 16f).sp
                                )
                            )
                        }
                    }
                }
            }

            if (element.id == selectedElementId) {
                drawRect(
                    color = StudioColors.Accent,
                    topLeft = elementOrigin,
                    size = elementSize,
                    style = Stroke(2f)
                )
            }
        }
    }
}