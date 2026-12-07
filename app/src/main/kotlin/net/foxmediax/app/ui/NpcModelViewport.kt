package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoGeometryTransform
import net.foxmediax.app.npc.GeckoUvMapper
import net.foxmediax.app.npc.NpcViewportGeometry
import net.foxmediax.app.npc.NpcViewportGizmo
import net.foxmediax.app.npc.NpcViewportGizmo.Axis
import net.foxmediax.app.npc.NpcViewportGizmo.Mode
import net.foxmediax.app.npc.PngTextureHeader
import org.jetbrains.skia.Image
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val MAX_TEXTURE_FILE_BYTES = 64L * 1024L * 1024L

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
    val cubeIndex: Int,
    val vertices: List<GeckoGeometryLoader.Vec3>,
    val sourceCube: GeckoGeometryLoader.Cube,
    val pivot: GeckoGeometryLoader.Vec3,
    val axisX: GeckoGeometryLoader.Vec3,
    val axisY: GeckoGeometryLoader.Vec3,
    val axisZ: GeckoGeometryLoader.Vec3
)

private data class ProjectedVertex(
    val x: Float,
    val y: Float,
    val depth: Float
)

private data class RenderTriangle(
    val boneName: String,
    val cubeIndex: Int,
    val points: List<ProjectedVertex>,
    val uvPoints: List<Offset>,
    val depth: Float,
    val shade: Float,
    val outlineEdges: List<Pair<ProjectedVertex, ProjectedVertex>>,
    val overlapFirstEdge: Boolean
)

private data class FaceSpec(
    val face: GeckoUvMapper.Face,
    val indices: IntArray
)

private data class GizmoProjection(
    val center: Offset,
    val axes: Map<Axis, NpcViewportGizmo.Vector2>
)

private data class GizmoDragState(
    val mode: Mode,
    val axis: Axis,
    val boneName: String,
    val cubeIndex: Int,
    val cubeIndices: Set<Int>,
    val startOrigin: GeckoGeometryLoader.Vec3,
    val startRotation: GeckoGeometryLoader.Vec3,
    val axisScreenVector: NpcViewportGizmo.Vector2?,
    val startAngle: Float,
    var totalDragX: Float = 0f,
    var totalDragY: Float = 0f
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
    modifier: Modifier = Modifier,
    selectedBoneName: String? = null,
    selectedCubeIndex: Int? = null,
    selectedCubeIndices: Set<Int> = selectedCubeIndex
        ?.let { setOf(it) }
        ?: emptySet(),
    onBoneSelected: (String?) -> Unit = {},
    onCubeSelected: (Int?) -> Unit = {},
    onCubeTransformChanged: (
        String,
        Int,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3
    ) -> Unit = { _, _, _, _ -> }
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

    var viewportSize by remember {
        mutableStateOf(IntSize.Zero)
    }

    var gizmoMode by remember {
        mutableStateOf(Mode.MOVE)
    }

    var activeGizmoDrag by remember {
        mutableStateOf<GizmoDragState?>(null)
    }

    val transformedCubes = remember(geometry) {
        if (geometry == null) {
            emptyList()
        } else {
            val transformed = GeckoGeometryTransform.transform(geometry)

            val sourceCubes = geometry.bones.flatMap { bone ->
                bone.cubes.mapIndexed { cubeIndex, cube ->
                    Triple(
                        bone.name,
                        cubeIndex,
                        cube
                    )
                }
            }

            check(transformed.size == sourceCubes.size) {
                "Количество преобразованных кубов не совпадает с исходной геометрией."
            }

            transformed.zip(sourceCubes).map { (result, source) ->
                val (sourceBoneName, cubeIndex, sourceCube) = source

                check(result.boneName == sourceBoneName) {
                    "Порядок костей преобразованной геометрии не совпадает с исходным."
                }

                RenderCube(
                    boneName = result.boneName,
                    cubeIndex = cubeIndex,
                    vertices = result.vertices,
                    sourceCube = sourceCube,
                    pivot = result.pivot,
                    axisX = result.axisX,
                    axisY = result.axisY,
                    axisZ = result.axisZ
                )
            }
        }
    }

    val latestYaw = rememberUpdatedState(yaw)
    val latestPitch = rememberUpdatedState(pitch)
    val latestZoom = rememberUpdatedState(zoom)
    val latestCubes = rememberUpdatedState(transformedCubes)

    val latestBoneSelectionCallback = rememberUpdatedState(onBoneSelected)
    val latestCubeSelectionCallback = rememberUpdatedState(onCubeSelected)
    val latestTransformCallback = rememberUpdatedState(onCubeTransformChanged)

    val latestSelectedBoneName = rememberUpdatedState(selectedBoneName)
    val latestSelectedCubeIndex = rememberUpdatedState(selectedCubeIndex)
    val latestSelectedCubeIndices = rememberUpdatedState(selectedCubeIndices)

    val latestGizmoMode = rememberUpdatedState(gizmoMode)
    val latestViewportSize = rememberUpdatedState(viewportSize)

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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                enabled = selectedCubeIndex != null,
                onClick = {
                    gizmoMode = Mode.MOVE
                }
            ) {
                Text(
                    "Перемещение",
                    color = if (gizmoMode == Mode.MOVE) {
                        StudioColors.AccentHover
                    } else {
                        StudioColors.TextMuted
                    }
                )
            }

            TextButton(
                enabled = selectedCubeIndex != null,
                onClick = {
                    gizmoMode = Mode.ROTATE
                }
            ) {
                Text(
                    "Вращение",
                    color = if (gizmoMode == Mode.ROTATE) {
                        StudioColors.AccentHover
                    } else {
                        StudioColors.TextMuted
                    }
                )
            }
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
                    .onSizeChanged {
                        viewportSize = it
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { start ->
                                activeGizmoDrag = null

                                val currentCubes = latestCubes.value
                                val boneName = latestSelectedBoneName.value
                                val cubeIndex = latestSelectedCubeIndex.value
                                val mode = latestGizmoMode.value
                                val viewport = latestViewportSize.value

                                val selectedCube = currentCubes.firstOrNull {
                                    it.boneName == boneName &&
                                            it.cubeIndex == cubeIndex
                                }

                                if (
                                    selectedCube != null &&
                                    viewport.width > 0 &&
                                    viewport.height > 0
                                ) {
                                    val groupIndices = latestSelectedCubeIndices.value
                                        .filter { index ->
                                            currentCubes.any {
                                                it.boneName == boneName &&
                                                        it.cubeIndex == index
                                            }
                                        }
                                        .toSet() + selectedCube.cubeIndex

                                    val projection = buildCubeGizmoProjection(
                                        cubes = currentCubes,
                                        selectedBoneName = boneName,
                                        selectedCubeIndex = cubeIndex,
                                        selectedCubeIndices = groupIndices,
                                        viewportWidth = viewport.width.toFloat(),
                                        viewportHeight = viewport.height.toFloat(),
                                        yaw = latestYaw.value,
                                        pitch = latestPitch.value,
                                        zoom = latestZoom.value
                                    )

                                    if (projection != null) {
                                        val axis = when (mode) {
                                            Mode.MOVE -> {
                                                NpcViewportGizmo.pickMoveAxis(
                                                    pointerX = start.x,
                                                    pointerY = start.y,
                                                    centerX = projection.center.x,
                                                    centerY = projection.center.y,
                                                    axisVectors = projection.axes
                                                )
                                            }

                                            Mode.ROTATE -> {
                                                NpcViewportGizmo.pickRotationAxis(
                                                    pointerX = start.x,
                                                    pointerY = start.y,
                                                    centerX = projection.center.x,
                                                    centerY = projection.center.y
                                                )
                                            }
                                        }

                                        if (axis != null) {
                                            activeGizmoDrag = GizmoDragState(
                                                mode = mode,
                                                axis = axis,
                                                boneName = selectedCube.boneName,
                                                cubeIndex = selectedCube.cubeIndex,
                                                cubeIndices = groupIndices,
                                                startOrigin = selectedCube.sourceCube.origin,
                                                startRotation = selectedCube.sourceCube.rotation
                                                    ?: GeckoGeometryLoader.Vec3.ZERO,
                                                axisScreenVector = projection.axes[axis],
                                                startAngle = NpcViewportGizmo.angleDegrees(
                                                    pointerX = start.x,
                                                    pointerY = start.y,
                                                    centerX = projection.center.x,
                                                    centerY = projection.center.y
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                            onDragEnd = {
                                activeGizmoDrag = null
                            },
                            onDragCancel = {
                                activeGizmoDrag = null
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()

                                val drag = activeGizmoDrag

                                if (drag == null) {
                                    yaw += dragAmount.x * 0.65f

                                    pitch = (
                                            pitch + dragAmount.y * 0.45f
                                            ).coerceIn(-89f, 89f)

                                    return@detectDragGestures
                                }

                                when (drag.mode) {
                                    Mode.MOVE -> {
                                        drag.totalDragX += dragAmount.x
                                        drag.totalDragY += dragAmount.y

                                        val axisVector = drag.axisScreenVector
                                            ?: return@detectDragGestures

                                        val amount =
                                            NpcViewportGizmo.projectDragToAxis(
                                                dragX = drag.totalDragX,
                                                dragY = drag.totalDragY,
                                                axisScreenVector = axisVector
                                            ) ?: return@detectDragGestures

                                        val coordinate =
                                            NpcViewportGizmo.component(
                                                drag.startOrigin,
                                                drag.axis
                                            ) + amount

                                        val newOrigin =
                                            NpcViewportGizmo.withComponent(
                                                vector = drag.startOrigin,
                                                axis = drag.axis,
                                                value = coordinate
                                            )

                                        latestTransformCallback.value(
                                            drag.boneName,
                                            drag.cubeIndex,
                                            newOrigin,
                                            drag.startRotation
                                        )
                                    }

                                    Mode.ROTATE -> {
                                        val viewport = latestViewportSize.value

                                        val projection = buildCubeGizmoProjection(
                                            cubes = latestCubes.value,
                                            selectedBoneName = drag.boneName,
                                            selectedCubeIndex = drag.cubeIndex,
                                            selectedCubeIndices = drag.cubeIndices,
                                            viewportWidth = viewport.width.toFloat(),
                                            viewportHeight = viewport.height.toFloat(),
                                            yaw = latestYaw.value,
                                            pitch = latestPitch.value,
                                            zoom = latestZoom.value
                                        ) ?: return@detectDragGestures

                                        val currentAngle =
                                            NpcViewportGizmo.angleDegrees(
                                                pointerX = change.position.x,
                                                pointerY = change.position.y,
                                                centerX = projection.center.x,
                                                centerY = projection.center.y
                                            )

                                        val delta =
                                            NpcViewportGizmo.angleDeltaDegrees(
                                                startAngle = drag.startAngle,
                                                currentAngle = currentAngle
                                            )

                                        val initialAngle =
                                            NpcViewportGizmo.component(
                                                drag.startRotation,
                                                drag.axis
                                            )

                                        val newRotation =
                                            NpcViewportGizmo.withComponent(
                                                vector = drag.startRotation,
                                                axis = drag.axis,
                                                value = initialAngle + delta
                                            )

                                        latestTransformCallback.value(
                                            drag.boneName,
                                            drag.cubeIndex,
                                            drag.startOrigin,
                                            newRotation
                                        )
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { tap ->
                            val viewport = latestViewportSize.value

                            val hit = pickCubeAtScreenPoint(
                                cubes = latestCubes.value,
                                point = tap,
                                viewportWidth = viewport.width.toFloat(),
                                viewportHeight = viewport.height.toFloat(),
                                yaw = latestYaw.value,
                                pitch = latestPitch.value,
                                zoom = latestZoom.value
                            )

                            latestBoneSelectionCallback.value(
                                hit?.boneName
                            )

                            latestCubeSelectionCallback.value(
                                hit?.cubeIndex
                            )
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
                    zoom = zoom,
                    selectedBoneName = selectedBoneName,
                    selectedCubeIndex = selectedCubeIndex,
                    selectedCubeIndices = selectedCubeIndices,
                    gizmoMode = gizmoMode
                )
            }

            NpcBonePivotOverlay(
                geometry = geometry,
                cubeVertices = transformedCubes.flatMap {
                    it.vertices
                },
                viewportSize = viewportSize,
                yaw = yaw,
                pitch = pitch,
                zoom = zoom,
                selectedBoneName = selectedBoneName,
                onBoneSelected = onBoneSelected,
                modifier = Modifier.fillMaxSize()
            )

            if (
                transformedCubes.isEmpty() &&
                geometry?.bones.isNullOrEmpty()
            ) {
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
                transformedCubes.isEmpty() &&
                !geometry?.bones.isNullOrEmpty()
            ) {
                Text(
                    text = "Кубов пока нет — выбирай кости по маркерам Pivot",
                    color = StudioColors.TextMuted,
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
                text = when (gizmoMode) {
                    Mode.MOVE ->
                        "Перетащи стрелку X, Y или Z для перемещения"

                    Mode.ROTATE ->
                        "Перетащи кольцо X, Y или Z для вращения"
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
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
    zoom: Float,
    selectedBoneName: String?,
    selectedCubeIndex: Int?,
    selectedCubeIndices: Set<Int>,
    gizmoMode: Mode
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

    val triangles = mutableListOf<RenderTriangle>()

    cubes.forEach cubeLoop@ { cube ->
        if (cube.vertices.size != 8) {
            return@cubeLoop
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

        val resolvedUvs = GeckoUvMapper.resolve(
            cube.sourceCube
        )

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

            val facingVertices = points.map {
                NpcViewportGeometry.ScreenVertex(
                    x = it.x,
                    y = it.y,
                    depth = it.depth
                )
            }

            if (!NpcViewportGeometry.isFrontFacing(facingVertices)) {
                return@faceLoop
            }

            val uvPoints = GeckoUvMapper.corners(faceUv).map {
                Offset(
                    x = it.x * uvScaleX,
                    y = it.y * uvScaleY
                )
            }

            val baseShade = when (spec.face) {
                GeckoUvMapper.Face.UP -> 1.12f
                GeckoUvMapper.Face.WEST -> 0.78f
                GeckoUvMapper.Face.EAST -> 0.92f
                GeckoUvMapper.Face.DOWN -> 0.55f
                GeckoUvMapper.Face.SOUTH -> 0.66f
                else -> 1f
            }

            val shade = baseShade * boneTint

            fun addTriangle(
                triangle: NpcViewportGeometry.Triangle,
                outlineIndices: List<Pair<Int, Int>>,
                overlapFirstEdge: Boolean
            ) {
                val indices = triangle.indices()

                val trianglePoints = indices.map {
                    points[it]
                }

                val triangleUvs = indices.map {
                    uvPoints[it]
                }

                val depth = NpcViewportGeometry.triangleDepth(
                    facingVertices,
                    triangle
                )

                val edges = outlineIndices.map { (start, end) ->
                    points[start] to points[end]
                }

                triangles += RenderTriangle(
                    boneName = cube.boneName,
                    cubeIndex = cube.cubeIndex,
                    points = trianglePoints,
                    uvPoints = triangleUvs,
                    depth = depth,
                    shade = shade,
                    outlineEdges = edges,
                    overlapFirstEdge = overlapFirstEdge
                )
            }

            addTriangle(
                triangle = NpcViewportGeometry.QUAD_TRIANGLES[0],
                outlineIndices = listOf(
                    0 to 1,
                    1 to 2
                ),
                overlapFirstEdge = false
            )

            addTriangle(
                triangle = NpcViewportGeometry.QUAD_TRIANGLES[1],
                outlineIndices = listOf(
                    2 to 3,
                    3 to 0
                ),
                overlapFirstEdge = true
            )
        }
    }

    triangles
        .sortedBy { it.depth }
        .forEach { triangle ->
            val isBoneSelected =
                triangle.boneName == selectedBoneName

            val isCubeSelected =
                isBoneSelected &&
                        triangle.cubeIndex in selectedCubeIndices

            val isActiveCube =
                isCubeSelected &&
                        triangle.cubeIndex == selectedCubeIndex

            drawRenderTriangle(
                triangle = triangle,
                texture = texture,
                isBoneSelected = isBoneSelected,
                isCubeSelected = isCubeSelected,
                isActiveCube = isActiveCube
            )
        }

    buildCubeGizmoProjection(
        cubes = cubes,
        selectedBoneName = selectedBoneName,
        selectedCubeIndex = selectedCubeIndex,
        selectedCubeIndices = selectedCubeIndices,
        viewportWidth = width,
        viewportHeight = height,
        yaw = yaw,
        pitch = pitch,
        zoom = zoom
    )?.let { projection ->
        drawCubeGizmo(
            projection = projection,
            mode = gizmoMode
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

/**
 * Строит манипулятор в общем центре выбранной группы.
 *
 * Направления осей берутся от активного куба.
 * Поскольку группа ограничена одной костью, системы
 * локальных координат у всех кубов совпадают.
 */
private fun buildCubeGizmoProjection(
    cubes: List<RenderCube>,
    selectedBoneName: String?,
    selectedCubeIndex: Int?,
    selectedCubeIndices: Set<Int>,
    viewportWidth: Float,
    viewportHeight: Float,
    yaw: Float,
    pitch: Float,
    zoom: Float
): GizmoProjection? {
    if (
        viewportWidth <= 0f ||
        viewportHeight <= 0f ||
        selectedBoneName == null ||
        selectedCubeIndex == null
    ) {
        return null
    }

    val activeCube = cubes.firstOrNull {
        it.boneName == selectedBoneName &&
                it.cubeIndex == selectedCubeIndex
    } ?: return null

    val selectedCubes = cubes.filter {
        it.boneName == selectedBoneName &&
                it.cubeIndex in selectedCubeIndices
    }.ifEmpty {
        listOf(activeCube)
    }

    val groupCenter = GeckoGeometryLoader.Vec3(
        x = selectedCubes.map { it.pivot.x }.average().toFloat(),
        y = selectedCubes.map { it.pivot.y }.average().toFloat(),
        z = selectedCubes.map { it.pivot.z }.average().toFloat()
    )

    val allVertices = cubes.flatMap {
        it.vertices
    }

    if (allVertices.isEmpty()) {
        return null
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

    val scale = min(
        viewportWidth,
        viewportHeight
    ) * 0.62f / extent * zoom

    val cameraDistance = extent * 4.5f

    val yawRadians = Math.toRadians(
        yaw.toDouble()
    ).toFloat()

    val pitchRadians = Math.toRadians(
        pitch.toDouble()
    ).toFloat()

    fun project(
        point: GeckoGeometryLoader.Vec3
    ): ProjectedVertex {
        return projectVertex(
            vertex = point,
            centerX = centerX,
            centerY = centerY,
            centerZ = centerZ,
            yaw = yawRadians,
            pitch = pitchRadians,
            scale = scale,
            cameraDistance = cameraDistance,
            screenCenterX = viewportWidth * 0.5f,
            screenCenterY = viewportHeight * 0.56f
        )
    }

    val projectedPivot = project(groupCenter)

    val center = Offset(
        projectedPivot.x,
        projectedPivot.y
    )

    fun projectAxis(
        direction: GeckoGeometryLoader.Vec3
    ): NpcViewportGizmo.Vector2 {
        val endpoint = project(
            GeckoGeometryLoader.Vec3(
                x = groupCenter.x + direction.x,
                y = groupCenter.y + direction.y,
                z = groupCenter.z + direction.z
            )
        )

        return NpcViewportGizmo.Vector2(
            x = endpoint.x - center.x,
            y = endpoint.y - center.y
        )
    }

    return GizmoProjection(
        center = center,
        axes = mapOf(
            Axis.X to projectAxis(activeCube.axisX),
            Axis.Y to projectAxis(activeCube.axisY),
            Axis.Z to projectAxis(activeCube.axisZ)
        )
    )
}

private fun pickCubeAtScreenPoint(
    cubes: List<RenderCube>,
    point: Offset,
    viewportWidth: Float,
    viewportHeight: Float,
    yaw: Float,
    pitch: Float,
    zoom: Float
): NpcViewportGeometry.PickHit? {
    if (
        viewportWidth <= 0f ||
        viewportHeight <= 0f ||
        cubes.isEmpty()
    ) {
        return null
    }

    val allVertices = cubes.flatMap {
        it.vertices
    }

    if (allVertices.isEmpty()) {
        return null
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

    val scale = min(
        viewportWidth,
        viewportHeight
    ) * 0.62f / extent * zoom

    val cameraDistance = extent * 4.5f

    val yawRadians = Math.toRadians(
        yaw.toDouble()
    ).toFloat()

    val pitchRadians = Math.toRadians(
        pitch.toDouble()
    ).toFloat()

    val candidates = mutableListOf<NpcViewportGeometry.PickTriangle>()

    cubes.forEach cubeLoop@ { cube ->
        if (cube.vertices.size != 8) {
            return@cubeLoop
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
                screenCenterX = viewportWidth * 0.5f,
                screenCenterY = viewportHeight * 0.56f
            )
        }

        FACE_SPECS.forEach faceLoop@ { spec ->
            val points = spec.indices.map {
                projected[it]
            }

            val faceVertices = points.map {
                NpcViewportGeometry.ScreenVertex(
                    x = it.x,
                    y = it.y,
                    depth = it.depth
                )
            }

            if (!NpcViewportGeometry.isFrontFacing(faceVertices)) {
                return@faceLoop
            }

            val boundsMinX = points.minOf { it.x } - 1f
            val boundsMaxX = points.maxOf { it.x } + 1f
            val boundsMinY = points.minOf { it.y } - 1f
            val boundsMaxY = points.maxOf { it.y } + 1f

            if (
                point.x < boundsMinX ||
                point.x > boundsMaxX ||
                point.y < boundsMinY ||
                point.y > boundsMaxY
            ) {
                return@faceLoop
            }

            NpcViewportGeometry.QUAD_TRIANGLES.forEach { triangle ->
                val indices = triangle.indices()

                candidates += NpcViewportGeometry.PickTriangle(
                    boneName = cube.boneName,
                    first = faceVertices[indices[0]],
                    second = faceVertices[indices[1]],
                    third = faceVertices[indices[2]],
                    cubeIndex = cube.cubeIndex
                )
            }
        }
    }

    return NpcViewportGeometry.pickCubeAt(
        triangles = candidates,
        x = point.x,
        y = point.y
    )
}

private fun DrawScope.drawCubeGizmo(
    projection: GizmoProjection,
    mode: Mode
) {
    val center = projection.center

    val colors = mapOf(
        Axis.X to Color(0xFFFF5D6C),
        Axis.Y to Color(0xFF69D68E),
        Axis.Z to Color(0xFF5A9DFF)
    )

    when (mode) {
        Mode.MOVE -> {
            Axis.values().forEach { axis ->
                val vector = projection.axes[axis]
                    ?: return@forEach

                val length = sqrt(
                    vector.x * vector.x +
                            vector.y * vector.y
                )

                if (length < 0.001f) {
                    return@forEach
                }

                val directionX = vector.x / length
                val directionY = vector.y / length

                val end = Offset(
                    center.x + directionX *
                            NpcViewportGizmo.MOVE_HANDLE_LENGTH,
                    center.y + directionY *
                            NpcViewportGizmo.MOVE_HANDLE_LENGTH
                )

                val color = colors.getValue(axis)

                drawLine(
                    color = color,
                    start = center,
                    end = end,
                    strokeWidth = 3.5f
                )

                val perpendicularX = -directionY
                val perpendicularY = directionX

                val arrowBase = Offset(
                    end.x - directionX * 11f,
                    end.y - directionY * 11f
                )

                val arrow = Path().apply {
                    moveTo(end.x, end.y)

                    lineTo(
                        arrowBase.x + perpendicularX * 5f,
                        arrowBase.y + perpendicularY * 5f
                    )

                    lineTo(
                        arrowBase.x - perpendicularX * 5f,
                        arrowBase.y - perpendicularY * 5f
                    )

                    close()
                }

                drawPath(
                    path = arrow,
                    color = color
                )

                drawCircle(
                    color = color,
                    radius = 4f,
                    center = end
                )
            }

            drawCircle(
                color = Color.White,
                radius = 4f,
                center = center
            )
        }

        Mode.ROTATE -> {
            NpcViewportGizmo.ROTATION_RADII.forEach { (axis, radius) ->
                drawCircle(
                    color = colors.getValue(axis).copy(alpha = 0.9f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 2.5f)
                )
            }

            drawCircle(
                color = Color.White,
                radius = 4f,
                center = center
            )
        }
    }
}

private fun DrawScope.drawRenderTriangle(
    triangle: RenderTriangle,
    texture: ImageBitmap?,
    isBoneSelected: Boolean,
    isCubeSelected: Boolean,
    isActiveCube: Boolean
) {
    if (triangle.points.size != 3) {
        return
    }

    val screenPoints = triangle.points.map {
        Offset(it.x, it.y)
    }

    if (texture != null && triangle.uvPoints.size == 3) {
        drawTexturedTriangle(
            texture = texture,
            source0 = triangle.uvPoints[0],
            source1 = triangle.uvPoints[1],
            source2 = triangle.uvPoints[2],
            target0 = screenPoints[0],
            target1 = screenPoints[1],
            target2 = screenPoints[2],
            colorFilter = createTextureShadeFilter(
                triangle.shade
            ),
            overlapFirstEdge = triangle.overlapFirstEdge
        )
    } else {
        val shade = triangle.shade.coerceIn(0.35f, 1.2f)
        val base = Color(0xFF9C91C8)

        val fill = Color(
            red = (base.red * shade).coerceIn(0f, 1f),
            green = (base.green * shade).coerceIn(0f, 1f),
            blue = (base.blue * shade).coerceIn(0f, 1f),
            alpha = 0.96f
        )

        val path = Path().apply {
            moveTo(screenPoints[0].x, screenPoints[0].y)
            lineTo(screenPoints[1].x, screenPoints[1].y)
            lineTo(screenPoints[2].x, screenPoints[2].y)
            close()
        }

        drawPath(
            path = path,
            color = fill
        )
    }

    if (isBoneSelected) {
        val selectionPath = Path().apply {
            moveTo(screenPoints[0].x, screenPoints[0].y)
            lineTo(screenPoints[1].x, screenPoints[1].y)
            lineTo(screenPoints[2].x, screenPoints[2].y)
            close()
        }

        drawPath(
            path = selectionPath,
            color = Color(0x443C8DFF)
        )
    }

    if (isCubeSelected) {
        val cubeSelectionPath = Path().apply {
            moveTo(screenPoints[0].x, screenPoints[0].y)
            lineTo(screenPoints[1].x, screenPoints[1].y)
            lineTo(screenPoints[2].x, screenPoints[2].y)
            close()
        }

        drawPath(
            path = cubeSelectionPath,
            color = if (isActiveCube) {
                Color(0x5542D9FF)
            } else {
                Color(0x3342A5FF)
            }
        )
    }

    val outlineColor = when {
        isActiveCube -> Color(0xFF63E6FF)
        isCubeSelected -> Color(0xFF78A9FF)
        isBoneSelected -> Color(0xFFC7A5FF)
        else -> Color(0xFF302B45)
    }

    val outlineWidth = when {
        isActiveCube -> 2.8f
        isCubeSelected -> 2.2f
        isBoneSelected -> 2.2f
        else -> 1f
    }

    triangle.outlineEdges.forEach { (start, end) ->
        drawLine(
            color = outlineColor,
            start = Offset(start.x, start.y),
            end = Offset(end.x, end.y),
            strokeWidth = outlineWidth
        )
    }
}

private fun DrawScope.drawTexturedTriangle(
    texture: ImageBitmap,
    source0: Offset,
    source1: Offset,
    source2: Offset,
    target0: Offset,
    target1: Offset,
    target2: Offset,
    colorFilter: ColorFilter?,
    overlapFirstEdge: Boolean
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

    val triangleClip = createTriangleClipPath(
        target0 = target0,
        target1 = target1,
        target2 = target2,
        overlapFirstEdge = overlapFirstEdge
    )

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

private fun createTriangleClipPath(
    target0: Offset,
    target1: Offset,
    target2: Offset,
    overlapFirstEdge: Boolean
): Path {
    if (!overlapFirstEdge) {
        return Path().apply {
            moveTo(target0.x, target0.y)
            lineTo(target1.x, target1.y)
            lineTo(target2.x, target2.y)
            close()
        }
    }

    val edgeX = target1.x - target0.x
    val edgeY = target1.y - target0.y

    val edgeLength = sqrt(
        edgeX * edgeX + edgeY * edgeY
    )

    if (edgeLength < 0.0001f) {
        return Path().apply {
            moveTo(target0.x, target0.y)
            lineTo(target1.x, target1.y)
            lineTo(target2.x, target2.y)
            close()
        }
    }

    var normalX = -edgeY / edgeLength
    var normalY = edgeX / edgeLength

    val midpointX = (target0.x + target1.x) * 0.5f
    val midpointY = (target0.y + target1.y) * 0.5f

    val centroidX = (target0.x + target1.x + target2.x) / 3f
    val centroidY = (target0.y + target1.y + target2.y) / 3f

    val direction = (
            normalX * (centroidX - midpointX) +
                    normalY * (centroidY - midpointY)
            )

    if (direction > 0f) {
        normalX = -normalX
        normalY = -normalY
    }

    val overlap = 0.75f

    val extended0 = Offset(
        target0.x + normalX * overlap,
        target0.y + normalY * overlap
    )

    val extended1 = Offset(
        target1.x + normalX * overlap,
        target1.y + normalY * overlap
    )

    return Path().apply {
        moveTo(extended0.x, extended0.y)
        lineTo(extended1.x, extended1.y)
        lineTo(target1.x, target1.y)
        lineTo(target2.x, target2.y)
        lineTo(target0.x, target0.y)
        close()
    }
}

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