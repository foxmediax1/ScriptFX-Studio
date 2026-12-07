package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoUvMapper
import net.foxmediax.app.npc.GeckoUvSelection
import net.foxmediax.app.npc.GeckoUvMultiCubeEditor
import net.foxmediax.app.npc.GeckoUvMultiCubeResizeEditor
import net.foxmediax.app.npc.GeckoUvGroupEditor
import net.foxmediax.app.npc.GeckoUvOverlapDetector
import net.foxmediax.app.npc.GeckoUvSelection.FaceRef
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private const val MULTI_UV_MAX_TEXTURE_BYTES =
    64L * 1024L * 1024L

private const val MULTI_UV_MIN_ZOOM = 0.5f
private const val MULTI_UV_MAX_ZOOM = 8f
private const val MULTI_UV_ZOOM_STEP = 1.25f
private const val MULTI_UV_MAX_PAN = 10000f

private data class MultiUvTextureState(
    val image: ImageBitmap? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

private data class MultiUvTransform(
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
        point: GeckoGeometryLoader.Vec2
    ): Offset {
        return Offset(
            x = offsetX + point.x * scale,
            y = offsetY + point.y * scale
        )
    }

    fun toUv(
        point: Offset
    ): GeckoGeometryLoader.Vec2 {
        return GeckoGeometryLoader.Vec2(
            x = (point.x - offsetX) / scale,
            y = (point.y - offsetY) / scale
        )
    }
}

private data class MultiUvRectangle(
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

private enum class MultiUvDragMode {
    NONE,
    MOVE,
    SELECT_RECT,
    PAN,
    RESIZE
}

/**
 * UV-редактор нескольких выбранных кубов одной кости.
 *
 * Поддерживает:
 * - общую текстуру для группы кубов;
 * - отображение UV-граней всех выбранных кубов;
 * - выделение конкретных граней разных кубов;
 * - рамочное выделение по общей текстуре;
 * - перемещение UV-группы между кубами;
 * - панорамирование холста;
 * - масштабирование текстуры;
 * - пиксельную сетку;
 * - привязку UV к целым пикселям;
 * - изменение размеров выделения восемью маркерами;
 * - групповое выравнивание;
 * - групповое распределение;
 * - масштабирование относительно общего центра;
 * - поворот относительно общего центра;
 * - поиск пересечений UV;
 * - подсветку областей пересечения;
 * - Box UV и per-face UV;
 * - отрицательные размеры UV;
 * - UV-повороты.
 *
 * Для редактирования одного куба используется NpcUvViewport.
 */
@Composable
fun NpcUvMultiCubeViewport(
    cubes: List<IndexedValue<GeckoGeometryLoader.Cube>>,
    textureFile: File?,
    textureWidth: Int,
    textureHeight: Int,
    onUvsChanged: (Map<Int, GeckoGeometryLoader.CubeUv>) -> Unit,
    modifier: Modifier = Modifier,
    onResizeStarted: (Set<Int>) -> Unit = {},
    onResizeFinished: () -> Unit = {}
) {
    val visibleCubes = remember(cubes) {
        cubes
            .filter { it.index >= 0 }
            .distinctBy { it.index }
            .sortedBy { it.index }
    }

    val cubeIndices = remember(visibleCubes) {
        visibleCubes.map { it.index }
    }

    val textureState = rememberMultiUvTextureState(
        textureFile = textureFile
    )

    var selectedFaces by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf<Set<FaceRef>>(emptySet())
    }

    var activeFace by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf<FaceRef?>(null)
    }

    var selectionRectangle by remember {
        mutableStateOf<MultiUvRectangle?>(null)
    }

    var activeResizeHandle by remember {
        mutableStateOf<GeckoUvMultiCubeResizeEditor.Handle?>(null)
    }

    var marqueeSelectionEnabled by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf(false)
    }

    var pixelSnapEnabled by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf(false)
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

    var operationError by remember {
        mutableStateOf<String?>(null)
    }

    val latestCubes = rememberUpdatedState(visibleCubes)
    val latestSelectedFaces = rememberUpdatedState(selectedFaces)
    val latestTextureState = rememberUpdatedState(textureState)
    val latestZoom = rememberUpdatedState(zoom)
    val latestPanOffset = rememberUpdatedState(panOffset)

    val latestMarqueeSelectionEnabled =
        rememberUpdatedState(marqueeSelectionEnabled)

    val latestPixelSnapEnabled =
        rememberUpdatedState(pixelSnapEnabled)

    val latestOnUvsChanged = rememberUpdatedState(onUvsChanged)
    val latestOnResizeStarted = rememberUpdatedState(onResizeStarted)
    val latestOnResizeFinished = rememberUpdatedState(onResizeFinished)

    // ------------------------------------------------------------
    // Анализ UV-пересечений.
    // ------------------------------------------------------------

    var overlapAnalysis by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf<GeckoUvOverlapDetector.AnalysisResult?>(null)
    }

    var overlapAnalyzedCubes by remember(
        textureFile?.absolutePath,
        cubeIndices
    ) {
        mutableStateOf<List<IndexedValue<GeckoGeometryLoader.Cube>>?>(null)
    }

    var overlapAnalyzing by remember {
        mutableStateOf(false)
    }

    var overlapError by remember {
        mutableStateOf<String?>(null)
    }

    var showOverlapOverlay by remember {
        mutableStateOf(true)
    }

    val overlapScope = rememberCoroutineScope()

    /*
     * Анализ считается актуальным только тогда, когда список
     * кубов полностью совпадает со снимком на момент проверки.
     *
     * Поэтому после перемещения или изменения UV старые
     * результаты не будут отображаться поверх новой геометрии.
     */
    val currentOverlapAnalysis = overlapAnalysis

    val overlapAnalysisIsCurrent =
        currentOverlapAnalysis != null &&
                overlapAnalyzedCubes == visibleCubes

    fun analyzeUvOverlaps() {
        if (
            overlapAnalyzing ||
            visibleCubes.isEmpty()
        ) {
            return
        }

        val snapshot = latestCubes.value.toList()

        overlapAnalyzing = true
        overlapError = null
        overlapAnalyzedCubes = null

        overlapScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    GeckoUvOverlapDetector.analyze(
                        cubes = snapshot.associate {
                            it.index to it.value
                        }
                    )
                }

                /*
                 * Пока анализ выполнялся, пользователь мог изменить UV.
                 * В таком случае результат не применяется.
                 */
                if (latestCubes.value == snapshot) {
                    overlapAnalysis = result
                    overlapAnalyzedCubes = snapshot
                    showOverlapOverlay = true
                } else {
                    overlapError =
                        "UV изменились во время проверки. Запусти анализ повторно."
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                overlapError = error.message
                    ?: "Не удалось выполнить анализ UV."
            } finally {
                overlapAnalyzing = false
            }
        }
    }

    val overlapStatus = when {
        overlapAnalyzing -> {
            "Проверка UV..."
        }

        overlapError != null -> {
            overlapError ?: "Ошибка анализа UV."
        }

        currentOverlapAnalysis == null -> {
            "UV ещё не проверены"
        }

        !overlapAnalysisIsCurrent -> {
            "UV изменились — требуется повторная проверка"
        }

        currentOverlapAnalysis.overlaps.isEmpty() -> {
            "Пересечений не обнаружено"
        }

        else -> {
            buildString {
                append("Найдено пересечений: ")
                append(currentOverlapAnalysis.overlaps.size)

                if (currentOverlapAnalysis.truncated) {
                    append(" · результат ограничен")
                }
            }
        }
    }

    /**
     * Выполняет операцию над текущим выделением.
     *
     * Результат передаётся наружу одной картой,
     * чтобы NpcModelWorkspace записал все изменения
     * одной операцией в историю модели.
     */
    fun runGroupOperation(
        failureMessage: String,
        operation: (
            Map<Int, GeckoGeometryLoader.Cube>,
            Set<FaceRef>
        ) -> Map<Int, GeckoGeometryLoader.CubeUv>
    ) {
        val currentSelection = latestSelectedFaces.value

        if (currentSelection.size < 2) {
            operationError = "Выдели минимум две UV-грани."
            return
        }

        val currentCubes = latestCubes.value.associate {
            it.index to it.value
        }

        val result = runCatching {
            operation(
                currentCubes,
                currentSelection
            )
        }

        result.onSuccess { updates ->
            if (updates.isEmpty()) {
                operationError = null
                return@onSuccess
            }

            runCatching {
                latestOnUvsChanged.value(updates)
            }.onSuccess {
                operationError = null
            }.onFailure { error ->
                operationError = error.message
                    ?: "Не удалось применить UV-изменения."
            }
        }.onFailure { error ->
            operationError = error.message
                ?: failureMessage
        }
    }

    /**
     * Выполняет групповое выравнивание или распределение.
     */
    fun applyAlignment(
        operation: GeckoUvGroupEditor.Operation
    ) {
        runGroupOperation(
            failureMessage = "Не удалось выполнить операцию выравнивания."
        ) { currentCubes, currentFaces ->
            GeckoUvMultiCubeEditor.apply(
                cubes = currentCubes,
                faces = currentFaces,
                operation = operation
            )
        }
    }

    /**
     * Масштабирует выделенную группу равномерно.
     */
    fun scaleSelection(
        factor: Float
    ) {
        runGroupOperation(
            failureMessage = "Не удалось масштабировать UV-группу."
        ) { currentCubes, currentFaces ->
            GeckoUvMultiCubeEditor.scaleFaces(
                cubes = currentCubes,
                faces = currentFaces,
                scaleU = factor,
                scaleV = factor
            )
        }
    }

    /**
     * Поворачивает выделенную группу.
     */
    fun rotateSelection(
        quarterTurns: Int
    ) {
        runGroupOperation(
            failureMessage = "Не удалось повернуть UV-группу."
        ) { currentCubes, currentFaces ->
            GeckoUvMultiCubeEditor.rotateFaces(
                cubes = currentCubes,
                faces = currentFaces,
                quarterTurnsClockwise = quarterTurns
            )
        }
    }

    val canTransform = selectedFaces.size >= 2
    val canDistribute = selectedFaces.size >= 3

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
                "UV-развёртка группы",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f)
            )

            Text(
                "Кубов: ${visibleCubes.size}",
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(145.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(StudioColors.Background)
                .pointerInput(
                    textureFile?.absolutePath,
                    textureWidth,
                    textureHeight,
                    cubeIndices
                ) {
                    detectTapGestures(
                        onTap = { position ->
                            if (latestTextureState.value.image == null) {
                                return@detectTapGestures
                            }

                            val transform = createMultiUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
                            ) ?: return@detectTapGestures

                            val tappedFace = findMultiUvFaceAt(
                                position = position,
                                cubes = latestCubes.value,
                                transform = transform
                            ) ?: return@detectTapGestures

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

                            operationError = null
                        }
                    )
                }
                .pointerInput(
                    textureFile?.absolutePath,
                    textureWidth,
                    textureHeight,
                    cubeIndices
                ) {
                    var dragMode = MultiUvDragMode.NONE
                    var dragStart = Offset.Zero
                    var dragStartPan = Offset.Zero
                    var draggingFaces: Set<FaceRef> = emptySet()

                    // Суммарное округлённое смещение от начала
                    // перетаскивания. Нужно для плавного pixel snap.
                    var previousSnappedDelta = Offset.Zero

                    // Снимок исходных кубов на момент начала ресайза.
                    var resizeStartCubes =
                        emptyMap<Int, GeckoGeometryLoader.Cube>()

                    var resizeBounds:
                            GeckoUvMultiCubeResizeEditor.Bounds? = null

                    var resizeAnchor: GeckoGeometryLoader.Vec2? = null

                    var resizeHandle:
                            GeckoUvMultiCubeResizeEditor.Handle? = null

                    var resizeTransform: MultiUvTransform? = null

                    var resizeFaces: Set<FaceRef> = emptySet()

                    detectDragGestures(
                        onDragStart = { position ->
                            dragMode = MultiUvDragMode.NONE
                            draggingFaces = emptySet()
                            selectionRectangle = null
                            previousSnappedDelta = Offset.Zero
                            activeResizeHandle = null

                            resizeStartCubes = emptyMap()
                            resizeBounds = null
                            resizeAnchor = null
                            resizeHandle = null
                            resizeTransform = null
                            resizeFaces = emptySet()

                            if (latestTextureState.value.image == null) {
                                return@detectDragGestures
                            }

                            val transform = createMultiUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
                            ) ?: return@detectDragGestures

                            dragStart = position
                            dragStartPan = latestPanOffset.value

                            val currentCubes = latestCubes.value.associate {
                                it.index to it.value
                            }

                            val currentSelection =
                                latestSelectedFaces.value

                            // Маркеры изменения размера имеют приоритет
                            // над обычным перетаскиванием UV-граней.
                            if (currentSelection.isNotEmpty()) {
                                val handle = findMultiUvResizeHandleAt(
                                    position = position,
                                    cubes = currentCubes,
                                    faces = currentSelection,
                                    transform = transform,
                                    hitRadius = 12f
                                )

                                if (handle != null) {
                                    val bounds =
                                        GeckoUvMultiCubeResizeEditor.calculateBounds(
                                            cubes = currentCubes,
                                            faces = currentSelection
                                        )

                                    if (bounds != null) {
                                        resizeStartCubes = currentCubes
                                        resizeBounds = bounds

                                        resizeAnchor =
                                            GeckoUvMultiCubeResizeEditor.oppositeAnchor(
                                                bounds = bounds,
                                                handle = handle
                                            )

                                        resizeHandle = handle
                                        resizeTransform = transform
                                        resizeFaces = currentSelection

                                        activeResizeHandle = handle
                                        draggingFaces = currentSelection
                                        dragMode = MultiUvDragMode.RESIZE

                                        // Начинаем отдельную сессию истории
                                        // для текущего жеста изменения размера.
                                        latestOnResizeStarted.value(
                                            resizeFaces
                                                .map { it.cubeIndex }
                                                .distinct()
                                                .sorted()
                                                .toSet()
                                        )

                                        operationError = null
                                        return@detectDragGestures
                                    }
                                }
                            }

                            val hitFace = findMultiUvFaceAt(
                                position = position,
                                cubes = latestCubes.value,
                                transform = transform
                            )

                            if (hitFace != null) {
                                if (hitFace !in currentSelection) {
                                    selectedFaces = setOf(hitFace)
                                    activeFace = hitFace
                                    draggingFaces = setOf(hitFace)
                                } else {
                                    draggingFaces = currentSelection
                                    activeFace = hitFace
                                }

                                dragMode = MultiUvDragMode.MOVE
                            } else if (
                                latestMarqueeSelectionEnabled.value
                            ) {
                                dragMode = MultiUvDragMode.SELECT_RECT

                                selectionRectangle = MultiUvRectangle(
                                    start = position,
                                    end = position
                                )
                            } else {
                                // Пустое пространство по умолчанию
                                // используется для панорамирования холста.
                                dragMode = MultiUvDragMode.PAN
                            }

                            operationError = null
                        },
                        onDragEnd = {
                            if (
                                dragMode == MultiUvDragMode.SELECT_RECT
                            ) {
                                val rectangle = selectionRectangle

                                if (rectangle != null) {
                                    val transform = createMultiUvTransform(
                                        canvasWidth = size.width.toFloat(),
                                        canvasHeight = size.height.toFloat(),
                                        textureWidth = textureWidth,
                                        textureHeight = textureHeight,
                                        zoom = latestZoom.value,
                                        panOffset = latestPanOffset.value
                                    )

                                    if (transform != null) {
                                        val selected =
                                            GeckoUvSelection.selectFullyContainedFaces(
                                                cubes = latestCubes.value.associate {
                                                    it.index to it.value
                                                },
                                                first = transform.toUv(
                                                    Offset(
                                                        rectangle.left,
                                                        rectangle.top
                                                    )
                                                ),
                                                second = transform.toUv(
                                                    Offset(
                                                        rectangle.right,
                                                        rectangle.bottom
                                                    )
                                                )
                                            )

                                        selectedFaces = selected
                                        activeFace = selected.lastOrNull()
                                    }
                                }
                            }

                            // Завершаем сессию после последнего кадра
                            // изменения размеров UV-группы.
                            if (dragMode == MultiUvDragMode.RESIZE) {
                                latestOnResizeFinished.value()
                            }

                            selectionRectangle = null
                            dragMode = MultiUvDragMode.NONE
                            draggingFaces = emptySet()
                            previousSnappedDelta = Offset.Zero
                            activeResizeHandle = null

                            resizeStartCubes = emptyMap()
                            resizeBounds = null
                            resizeAnchor = null
                            resizeHandle = null
                            resizeTransform = null
                            resizeFaces = emptySet()
                        },
                        onDragCancel = {
                            // Если изменение размеров было прервано,
                            // возвращаем UV к состоянию перед началом жеста.
                            if (dragMode == MultiUvDragMode.RESIZE) {
                                val restore = resizeFaces
                                    .map { it.cubeIndex }
                                    .distinct()
                                    .sorted()
                                    .mapNotNull { cubeIndex ->
                                        resizeStartCubes[cubeIndex]?.uv
                                            ?.let { cubeIndex to it }
                                    }
                                    .toMap()

                                if (restore.isNotEmpty()) {
                                    runCatching {
                                        latestOnUvsChanged.value(restore)
                                    }.onFailure { error ->
                                        operationError = error.message
                                            ?: "Не удалось восстановить исходные UV."
                                    }
                                }

                                // Восстановление исходных UV входит
                                // в ту же сессию истории.
                                latestOnResizeFinished.value()
                            }

                            selectionRectangle = null
                            dragMode = MultiUvDragMode.NONE
                            draggingFaces = emptySet()
                            previousSnappedDelta = Offset.Zero
                            activeResizeHandle = null

                            resizeStartCubes = emptyMap()
                            resizeBounds = null
                            resizeAnchor = null
                            resizeHandle = null
                            resizeTransform = null
                            resizeFaces = emptySet()
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()

                            when (dragMode) {
                                MultiUvDragMode.NONE -> {
                                    return@detectDragGestures
                                }

                                MultiUvDragMode.PAN -> {
                                    val delta = change.position - dragStart

                                    panOffset = Offset(
                                        x = (dragStartPan.x + delta.x)
                                            .coerceIn(
                                                -MULTI_UV_MAX_PAN,
                                                MULTI_UV_MAX_PAN
                                            ),
                                        y = (dragStartPan.y + delta.y)
                                            .coerceIn(
                                                -MULTI_UV_MAX_PAN,
                                                MULTI_UV_MAX_PAN
                                            )
                                    )

                                    return@detectDragGestures
                                }

                                MultiUvDragMode.SELECT_RECT -> {
                                    selectionRectangle = MultiUvRectangle(
                                        start = dragStart,
                                        end = change.position
                                    )

                                    return@detectDragGestures
                                }

                                MultiUvDragMode.RESIZE -> {
                                    val bounds = resizeBounds
                                        ?: return@detectDragGestures

                                    val handle = resizeHandle
                                        ?: return@detectDragGestures

                                    val anchor = resizeAnchor
                                        ?: return@detectDragGestures

                                    val transform = resizeTransform
                                        ?: return@detectDragGestures

                                    if (resizeFaces.isEmpty()) {
                                        return@detectDragGestures
                                    }

                                    val pointer = transform.toUv(
                                        change.position
                                    )

                                    val scaleResult = runCatching {
                                        GeckoUvMultiCubeResizeEditor.calculateScale(
                                            bounds = bounds,
                                            handle = handle,
                                            pointer = pointer,
                                            pixelSnapEnabled =
                                                latestPixelSnapEnabled.value
                                        )
                                    }

                                    if (scaleResult.isFailure) {
                                        operationError =
                                            scaleResult.exceptionOrNull()?.message
                                                ?: "Не удалось рассчитать размер UV-группы."

                                        return@detectDragGestures
                                    }

                                    val scale = scaleResult.getOrThrow()

                                    // Каждый кадр рассчитывается от исходного
                                    // снимка, а не от результата предыдущего кадра.
                                    val resizeResult = runCatching {
                                        GeckoUvMultiCubeResizeEditor.resizeFromAnchor(
                                            cubes = resizeStartCubes,
                                            faces = resizeFaces,
                                            scaleU = scale.u,
                                            scaleV = scale.v,
                                            anchor = anchor
                                        )
                                    }

                                    if (resizeResult.isFailure) {
                                        operationError =
                                            resizeResult.exceptionOrNull()?.message
                                                ?: "Не удалось изменить размер UV-группы."

                                        return@detectDragGestures
                                    }

                                    val updates = resizeResult.getOrThrow()

                                    // Постоянный набор индексов кубов.
                                    // Это позволяет истории объединить весь жест
                                    // в одну операцию Undo/Redo.
                                    val completeUpdates = resizeFaces
                                        .map { it.cubeIndex }
                                        .distinct()
                                        .sorted()
                                        .mapNotNull { cubeIndex ->
                                            val startCube =
                                                resizeStartCubes[cubeIndex]
                                                    ?: return@mapNotNull null

                                            cubeIndex to (
                                                    updates[cubeIndex] ?: startCube.uv
                                                    )
                                        }
                                        .toMap()

                                    if (completeUpdates.isNotEmpty()) {
                                        runCatching {
                                            latestOnUvsChanged.value(completeUpdates)
                                        }.onSuccess {
                                            operationError = null
                                        }.onFailure { error ->
                                            operationError = error.message
                                                ?: "Не удалось сохранить изменение UV."
                                        }
                                    }

                                    return@detectDragGestures
                                }

                                MultiUvDragMode.MOVE -> Unit
                            }

                            val transform = createMultiUvTransform(
                                canvasWidth = size.width.toFloat(),
                                canvasHeight = size.height.toFloat(),
                                textureWidth = textureWidth,
                                textureHeight = textureHeight,
                                zoom = latestZoom.value,
                                panOffset = latestPanOffset.value
                            ) ?: return@detectDragGestures

                            val delta = if (latestPixelSnapEnabled.value) {
                                // Округляем общее смещение, а не каждый
                                // отдельный кадр мыши.
                                val totalDelta = change.position - dragStart

                                val snappedTotal = Offset(
                                    x = (
                                            totalDelta.x / transform.scale
                                            ).roundToInt().toFloat(),
                                    y = (
                                            totalDelta.y / transform.scale
                                            ).roundToInt().toFloat()
                                )

                                val incremental = Offset(
                                    x = snappedTotal.x -
                                            previousSnappedDelta.x,
                                    y = snappedTotal.y -
                                            previousSnappedDelta.y
                                )

                                previousSnappedDelta = snappedTotal
                                incremental
                            } else {
                                Offset(
                                    x = dragAmount.x / transform.scale,
                                    y = dragAmount.y / transform.scale
                                )
                            }

                            val deltaU = delta.x
                            val deltaV = delta.y

                            if (
                                !deltaU.isFinite() ||
                                !deltaV.isFinite() ||
                                draggingFaces.isEmpty()
                            ) {
                                return@detectDragGestures
                            }

                            if (deltaU == 0f && deltaV == 0f) {
                                return@detectDragGestures
                            }

                            val currentCubes = latestCubes.value.associate {
                                it.index to it.value
                            }

                            val result = runCatching {
                                GeckoUvMultiCubeEditor.translateFaces(
                                    cubes = currentCubes,
                                    faces = draggingFaces,
                                    deltaU = deltaU,
                                    deltaV = deltaV
                                )
                            }

                            result.onSuccess { updates ->
                                if (updates.isNotEmpty()) {
                                    runCatching {
                                        latestOnUvsChanged.value(updates)
                                    }.onFailure { error ->
                                        operationError = error.message
                                            ?: "Не удалось обновить UV-группу."
                                    }
                                }
                            }.onFailure { error ->
                                operationError = error.message
                                    ?: "Не удалось переместить UV-группу."
                            }
                        }
                    )
                }
        ) {
            drawRect(
                color = Color(0xFF101016)
            )

            val transform = createMultiUvTransform(
                canvasWidth = size.width,
                canvasHeight = size.height,
                textureWidth = textureWidth,
                textureHeight = textureHeight,
                zoom = zoom,
                panOffset = panOffset
            ) ?: return@Canvas

            val image = textureState.image

            if (image != null) {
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
            }

            // Пиксельная сетка текстуры.
            //
            // При обычном масштабе отображается сетка
            // через каждые 16 пикселей.
            //
            // При сильном увеличении небольшой текстуры
            // отображается граница каждого пикселя.
            val fineGridEnabled =
                textureWidth <= 256 &&
                        textureHeight <= 256 &&
                        transform.scale >= 2f

            val gridStep = if (fineGridEnabled) {
                1
            } else {
                16
            }

            if (
                textureWidth <= 1024 &&
                textureHeight <= 1024 &&
                transform.scale >= 0.15f
            ) {
                for (u in gridStep..textureWidth step gridStep) {
                    val x = transform.offsetX +
                            u * transform.scale

                    val isMajorLine = u % 16 == 0

                    drawLine(
                        color = if (isMajorLine) {
                            Color(0x665F6175)
                        } else {
                            Color(0x224A4A58)
                        },
                        start = Offset(
                            x,
                            transform.offsetY
                        ),
                        end = Offset(
                            x,
                            transform.offsetY +
                                    transform.displayHeight
                        ),
                        strokeWidth = if (isMajorLine) {
                            0.8f
                        } else {
                            0.35f
                        }
                    )
                }
            }

            if (
                textureWidth <= 1024 &&
                textureHeight <= 1024 &&
                transform.scale >= 0.15f
            ) {
                for (v in gridStep..textureHeight step gridStep) {
                    val y = transform.offsetY +
                            v * transform.scale

                    val isMajorLine = v % 16 == 0

                    drawLine(
                        color = if (isMajorLine) {
                            Color(0x665F6175)
                        } else {
                            Color(0x224A4A58)
                        },
                        start = Offset(
                            transform.offsetX,
                            y
                        ),
                        end = Offset(
                            transform.offsetX +
                                    transform.displayWidth,
                            y
                        ),
                        strokeWidth = if (isMajorLine) {
                            0.8f
                        } else {
                            0.35f
                        }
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

            // UV всех выбранных кубов.
            for (indexedCube in visibleCubes) {
                val cubeIndex = indexedCube.index
                val cube = indexedCube.value

                val resolvedFaces = GeckoUvMapper.resolve(cube)

                for ((face, faceUv) in resolvedFaces) {
                    val reference = FaceRef(
                        cubeIndex = cubeIndex,
                        face = face
                    )

                    val corners = GeckoUvMapper.corners(faceUv)

                    if (corners.size != 4) {
                        continue
                    }

                    val screenCorners = corners.map {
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

                    val isSelected = reference in selectedFaces
                    val isActive = reference == activeFace

                    drawPath(
                        path = path,
                        color = when {
                            isActive -> Color(0x885E55E8)
                            isSelected -> Color(0x665B8DE8)
                            else -> Color(0x443A91D0)
                        }
                    )

                    drawPath(
                        path = path,
                        color = when {
                            isActive -> Color(0xFFFFD166)
                            isSelected -> Color(0xFF83B5FF)
                            else -> Color(0xFF58B7EF)
                        },
                        style = Stroke(
                            width = when {
                                isActive -> 2.5f
                                isSelected -> 2f
                                else -> 1.25f
                            }
                        )
                    )
                }
            }

            // Подсветка пересечений UV-граней.
            if (
                showOverlapOverlay &&
                overlapAnalysisIsCurrent
            ) {
                val analysis: GeckoUvOverlapDetector.AnalysisResult? =
                    currentOverlapAnalysis

                if (analysis != null) {
                    drawUvOverlapHighlights(
                        overlaps = analysis.overlaps,
                        transformToScreen = { uvPoint ->
                            transform.toScreen(uvPoint)
                        }
                    )
                }
            }

            // Общая рамка и восемь маркеров изменения размера.
            if (selectedFaces.isNotEmpty()) {
                val bounds = GeckoUvMultiCubeResizeEditor.calculateBounds(
                    cubes = visibleCubes.associate {
                        it.index to it.value
                    },
                    faces = selectedFaces
                )

                if (bounds != null) {
                    val topLeft = transform.toScreen(
                        GeckoGeometryLoader.Vec2(
                            bounds.left,
                            bounds.top
                        )
                    )

                    val bottomRight = transform.toScreen(
                        GeckoGeometryLoader.Vec2(
                            bounds.right,
                            bounds.bottom
                        )
                    )

                    drawRect(
                        color = Color(0xFFFFD166),
                        topLeft = topLeft,
                        size = Size(
                            (bottomRight.x - topLeft.x).coerceAtLeast(0f),
                            (bottomRight.y - topLeft.y).coerceAtLeast(0f)
                        ),
                        style = Stroke(
                            width = 1.5f
                        )
                    )

                    GeckoUvMultiCubeResizeEditor.Handle.values()
                        .forEach { handle ->
                            val markerPosition =
                                GeckoUvMultiCubeResizeEditor.handlePosition(
                                    bounds = bounds,
                                    handle = handle
                                )

                            val center = transform.toScreen(
                                markerPosition
                            )

                            drawCircle(
                                color = Color(0xFF171720),
                                radius = 7f,
                                center = center
                            )

                            drawCircle(
                                color = if (handle == activeResizeHandle) {
                                    Color(0xFFFFB84D)
                                } else {
                                    Color(0xFFFFD166)
                                },
                                radius = 4.5f,
                                center = center
                            )

                            drawCircle(
                                color = Color.White,
                                radius = 5.5f,
                                center = center,
                                style = Stroke(
                                    width = 1f
                                )
                            )
                        }
                }
            }

            // Рамка выделения.
            selectionRectangle?.let { rectangle ->
                drawRect(
                    color = Color(0x335B9EFF),
                    topLeft = Offset(
                        rectangle.left,
                        rectangle.top
                    ),
                    size = Size(
                        rectangle.width,
                        rectangle.height
                    )
                )

                drawRect(
                    color = Color(0xFF75B8FF),
                    topLeft = Offset(
                        rectangle.left,
                        rectangle.top
                    ),
                    size = Size(
                        rectangle.width,
                        rectangle.height
                    ),
                    style = Stroke(
                        width = 1.5f
                    )
                )
            }
        }

        // Управление анализом пересечений UV.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = overlapStatus,
                color = when {
                    overlapError != null -> StudioColors.Error

                    overlapAnalysisIsCurrent &&
                            currentOverlapAnalysis
                                ?.overlaps
                                ?.isNotEmpty() == true -> {
                        StudioColors.Warning
                    }

                    else -> StudioColors.TextMuted
                },
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = {
                    analyzeUvOverlaps()
                },
                enabled = !overlapAnalyzing && visibleCubes.isNotEmpty(),
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    if (overlapAnalyzing) {
                        "Проверка..."
                    } else {
                        "Проверить"
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }

            TextButton(
                onClick = {
                    showOverlapOverlay = !showOverlapOverlay
                },
                enabled = overlapAnalysisIsCurrent &&
                        currentOverlapAnalysis
                            ?.overlaps
                            ?.isNotEmpty() == true,
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    if (showOverlapOverlay) {
                        "Скрыть"
                    } else {
                        "Показать"
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Строка группового выделения.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "UV-граней: ${selectedFaces.size}",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = {
                    selectedFaces = visibleCubes.flatMap { indexed ->
                        GeckoUvMapper.resolve(indexed.value).keys.map { face ->
                            FaceRef(
                                cubeIndex = indexed.index,
                                face = face
                            )
                        }
                    }.toSet()

                    activeFace = selectedFaces.lastOrNull()
                    operationError = null
                },
                enabled = selectedFaces.size != visibleCubes.sumOf {
                    GeckoUvMapper.resolve(it.value).size
                },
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
                    operationError = null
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
                    selectionRectangle = null
                    operationError = null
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

        // Привязка UV к пикселям текстуры.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                "Привязка к пикселям",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = {
                    pixelSnapEnabled = !pixelSnapEnabled
                    operationError = null
                },
                contentPadding = PaddingValues(
                    horizontal = 6.dp,
                    vertical = 0.dp
                )
            ) {
                Text(
                    if (pixelSnapEnabled) {
                        "Включена"
                    } else {
                        "Выключена"
                    },
                    color = if (pixelSnapEnabled) {
                        StudioColors.AccentHover
                    } else {
                        StudioColors.Text
                    },
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // Выравнивание по горизонтали.
        Text(
            "Выравнивание по горизонтали",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MultiUvActionButton(
                text = "Слева",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_LEFT
                )
            }

            MultiUvActionButton(
                text = "Центр",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_CENTER_X
                )
            }

            MultiUvActionButton(
                text = "Справа",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_RIGHT
                )
            }
        }

        // Выравнивание по вертикали.
        Text(
            "Выравнивание по вертикали",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MultiUvActionButton(
                text = "Сверху",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_TOP
                )
            }

            MultiUvActionButton(
                text = "Центр",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_CENTER_Y
                )
            }

            MultiUvActionButton(
                text = "Снизу",
                enabled = canTransform
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.ALIGN_BOTTOM
                )
            }
        }

        // Равномерное распределение.
        Text(
            "Распределение",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MultiUvActionButton(
                text = "По X",
                enabled = canDistribute
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.DISTRIBUTE_X
                )
            }

            MultiUvActionButton(
                text = "По Y",
                enabled = canDistribute
            ) {
                applyAlignment(
                    GeckoUvGroupEditor.Operation.DISTRIBUTE_Y
                )
            }
        }

        // Масштабирование относительно общего центра.
        Text(
            "Масштаб группы",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MultiUvActionButton(
                text = "−10%",
                enabled = canTransform
            ) {
                scaleSelection(0.9f)
            }

            MultiUvActionButton(
                text = "+10%",
                enabled = canTransform
            ) {
                scaleSelection(1.1f)
            }
        }

        // Поворот относительно общего центра.
        Text(
            "Поворот группы",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            MultiUvActionButton(
                text = "90°",
                enabled = canTransform
            ) {
                rotateSelection(1)
            }

            MultiUvActionButton(
                text = "180°",
                enabled = canTransform
            ) {
                rotateSelection(2)
            }

            MultiUvActionButton(
                text = "270°",
                enabled = canTransform
            ) {
                rotateSelection(3)
            }
        }

        // Управление масштабом и положением холста.
        Text(
            "Вид текстуры",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            TextButton(
                onClick = {
                    zoom = (zoom / MULTI_UV_ZOOM_STEP)
                        .coerceIn(
                            MULTI_UV_MIN_ZOOM,
                            MULTI_UV_MAX_ZOOM
                        )
                },
                enabled = zoom > MULTI_UV_MIN_ZOOM,
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 0.dp
                )
            ) {
                Text("−")
            }

            Text(
                "${(zoom * 100f).roundToInt()}%",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    zoom = (zoom * MULTI_UV_ZOOM_STEP)
                        .coerceIn(
                            MULTI_UV_MIN_ZOOM,
                            MULTI_UV_MAX_ZOOM
                        )
                },
                enabled = zoom < MULTI_UV_MAX_ZOOM,
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 0.dp
                )
            ) {
                Text("+")
            }

            Slider(
                value = zoom,
                onValueChange = {
                    zoom = it.coerceIn(
                        MULTI_UV_MIN_ZOOM,
                        MULTI_UV_MAX_ZOOM
                    )
                },
                valueRange = MULTI_UV_MIN_ZOOM..MULTI_UV_MAX_ZOOM,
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

        Text(
            text = when {
                textureState.loading -> "Загрузка текстуры..."
                textureState.message != null -> textureState.message
                operationError != null -> operationError!!
                marqueeSelectionEnabled ->
                    "Рамочное выделение включено. Перетащи рамку по пустому месту."
                pixelSnapEnabled ->
                    "Привязка включена: UV перемещаются с шагом в один пиксель."
                selectedFaces.isEmpty() ->
                    "Перетаскивай пустое место для перемещения холста. Щёлкай по UV-граням для выбора."
                else ->
                    "Перетаскивай маркеры рамки для изменения размеров. Пустое место перемещает холст."
            },
            color = when {
                textureState.isError || operationError != null ->
                    StudioColors.Error
                selectedFaces.isNotEmpty() ->
                    StudioColors.AccentHover
                else ->
                    StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall,
            maxLines = 3
        )
    }
}

/**
 * Компактная кнопка операции UV-редактора.
 */
@Composable
private fun MultiUvActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(
            horizontal = 5.dp,
            vertical = 0.dp
        ),
        modifier = Modifier.heightIn(
            min = 28.dp
        )
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

/**
 * Загружает PNG-текстуру.
 */
@Composable
private fun rememberMultiUvTextureState(
    textureFile: File?
): MultiUvTextureState {
    val path = textureFile?.absolutePath
    val modified = textureFile?.lastModified() ?: 0L
    val length = textureFile?.length() ?: 0L

    val initialState = if (textureFile == null) {
        MultiUvTextureState(
            message = "PNG-текстура не подключена."
        )
    } else {
        MultiUvTextureState(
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

        value = MultiUvTextureState(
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

                if (fileSize > MULTI_UV_MAX_TEXTURE_BYTES) {
                    throw IOException(
                        "Текстура превышает лимит 64 MB."
                    )
                }

                val bytes = textureFile.readBytes()

                if (
                    bytes.size.toLong() != fileSize ||
                    bytes.size.toLong() > MULTI_UV_MAX_TEXTURE_BYTES
                ) {
                    throw IOException(
                        "Размер текстуры изменился во время чтения."
                    )
                }

                Image.makeFromEncoded(
                    bytes
                ).toComposeImageBitmap()
            }

            value = MultiUvTextureState(
                image = image
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = MultiUvTextureState(
                message = error.message
                    ?: "Не удалось загрузить PNG-текстуру.",
                isError = true
            )
        }
    }.value
}

/**
 * Рассчитывает трансформацию общей текстуры.
 *
 * Pan offset прибавляется после центрирования,
 * поэтому масштабирование не сбрасывает положение холста.
 */
private fun createMultiUvTransform(
    canvasWidth: Float,
    canvasHeight: Float,
    textureWidth: Int,
    textureHeight: Int,
    zoom: Float,
    panOffset: Offset
): MultiUvTransform? {
    if (
        canvasWidth <= 0f ||
        canvasHeight <= 0f ||
        textureWidth <= 0 ||
        textureHeight <= 0
    ) {
        return null
    }

    if (
        !zoom.isFinite() ||
        !panOffset.x.isFinite() ||
        !panOffset.y.isFinite()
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

    return MultiUvTransform(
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
 * Находит маркер изменения размера рядом с курсором.
 *
 * Возвращает ближайший маркер в пределах hitRadius.
 */
private fun findMultiUvResizeHandleAt(
    position: Offset,
    cubes: Map<Int, GeckoGeometryLoader.Cube>,
    faces: Set<FaceRef>,
    transform: MultiUvTransform,
    hitRadius: Float
): GeckoUvMultiCubeResizeEditor.Handle? {
    if (
        faces.isEmpty() ||
        !hitRadius.isFinite() ||
        hitRadius <= 0f
    ) {
        return null
    }

    val bounds = GeckoUvMultiCubeResizeEditor.calculateBounds(
        cubes = cubes,
        faces = faces
    ) ?: return null

    val hitRadiusSquared = hitRadius * hitRadius

    return GeckoUvMultiCubeResizeEditor.Handle.values()
        .mapNotNull { handle ->
            val uvPosition =
                GeckoUvMultiCubeResizeEditor.handlePosition(
                    bounds = bounds,
                    handle = handle
                )

            val screenPosition = transform.toScreen(uvPosition)

            val dx = position.x - screenPosition.x
            val dy = position.y - screenPosition.y
            val distanceSquared = dx * dx + dy * dy

            if (distanceSquared <= hitRadiusSquared) {
                handle to distanceSquared
            } else {
                null
            }
        }
        .minByOrNull { it.second }
        ?.first
}

/**
 * Находит UV-грань под курсором среди нескольких кубов.
 */
private fun findMultiUvFaceAt(
    position: Offset,
    cubes: List<IndexedValue<GeckoGeometryLoader.Cube>>,
    transform: MultiUvTransform
): FaceRef? {
    val uvPosition = transform.toUv(position)

    val candidates = cubes.flatMap { indexed ->
        GeckoUvMapper.resolve(indexed.value)
            .mapNotNull { (face, faceUv) ->
                val corners = GeckoUvMapper.corners(faceUv)

                if (!isMultiUvPointInsidePolygon(uvPosition, corners)) {
                    return@mapNotNull null
                }

                val minX = corners.minOf { it.x }
                val maxX = corners.maxOf { it.x }
                val minY = corners.minOf { it.y }
                val maxY = corners.maxOf { it.y }

                val area = abs(
                    (maxX - minX) * (maxY - minY)
                )

                Triple(
                    FaceRef(
                        cubeIndex = indexed.index,
                        face = face
                    ),
                    area,
                    indexed.index
                )
            }
    }

    return candidates
        .minWithOrNull(
            compareBy<Triple<FaceRef, Float, Int>> { it.second }
                .thenBy { it.third }
        )
        ?.first
}

/**
 * Проверяет попадание точки внутрь UV-полигона.
 */
private fun isMultiUvPointInsidePolygon(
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