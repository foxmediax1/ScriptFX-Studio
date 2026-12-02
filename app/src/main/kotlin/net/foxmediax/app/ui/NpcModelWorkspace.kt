package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoGeometryEditor
import net.foxmediax.app.npc.GeckoGeometryHistory
import net.foxmediax.app.npc.GeckoGeometryLoader
import java.io.File
import kotlin.math.abs

@Composable
fun NpcModelWorkspace(
    geometry: GeckoGeometryLoader.Geometry?,
    textureFile: File?,
    modifier: Modifier = Modifier
) {
    var editableGeometry by remember(geometry) {
        mutableStateOf(geometry)
    }

    var selectedBoneName by remember(geometry) {
        mutableStateOf<String?>(null)
    }

    var selectedCubeIndex by remember(geometry) {
        mutableStateOf<Int?>(null)
    }

    val history = remember(geometry) {
        GeckoGeometryHistory(maxEntries = 100)
    }

    var historyRevision by remember(geometry) {
        mutableStateOf(0)
    }

    // Привязка возможностей Undo/Redo к Compose.
    val canUndo = remember(historyRevision) {
        history.canUndo
    }

    val canRedo = remember(historyRevision) {
        history.canRedo
    }

    /**
     * Единая точка применения изменений геометрии.
     *
     * mergeKey передаётся только для повторяющихся
     * событий манипулятора.
     */
    fun commitGeometry(
        updatedGeometry: GeckoGeometryLoader.Geometry,
        mergeKey: String? = null
    ) {
        val current = editableGeometry ?: return

        if (current == updatedGeometry) {
            return
        }

        history.record(
            before = current,
            after = updatedGeometry,
            mergeKey = mergeKey
        )

        editableGeometry = updatedGeometry
        historyRevision++
    }

    fun updateBoneTransform(
        boneName: String,
        pivot: GeckoGeometryLoader.Vec3,
        rotation: GeckoGeometryLoader.Vec3?
    ) {
        val current = editableGeometry ?: return

        commitGeometry(
            GeckoGeometryEditor.updateBoneTransform(
                geometry = current,
                boneName = boneName,
                pivot = pivot,
                rotation = rotation
            )
        )
    }

    fun restoreBoneTransform(
        boneName: String
    ) {
        val current = editableGeometry ?: return
        val original = geometry ?: return

        commitGeometry(
            GeckoGeometryEditor.restoreBoneTransform(
                geometry = current,
                originalGeometry = original,
                boneName = boneName
            )
        )
    }

    fun updateCube(
        boneName: String,
        cubeIndex: Int,
        origin: GeckoGeometryLoader.Vec3,
        size: GeckoGeometryLoader.Vec3,
        pivot: GeckoGeometryLoader.Vec3?,
        rotation: GeckoGeometryLoader.Vec3?,
        inflate: Float?
    ) {
        val current = editableGeometry ?: return

        commitGeometry(
            GeckoGeometryEditor.updateCube(
                geometry = current,
                boneName = boneName,
                cubeIndex = cubeIndex,
                origin = origin,
                size = size,
                pivot = pivot,
                rotation = rotation,
                inflate = inflate
            )
        )
    }

    fun restoreCube(
        boneName: String,
        cubeIndex: Int
    ) {
        val current = editableGeometry ?: return
        val original = geometry ?: return

        commitGeometry(
            GeckoGeometryEditor.restoreCube(
                geometry = current,
                originalGeometry = original,
                boneName = boneName,
                cubeIndex = cubeIndex
            )
        )
    }

    /**
     * Обработчик манипуляторов.
     *
     * Меняет только Origin и Rotation выбранного куба.
     * Size, Pivot, Inflate и UV остаются нетронутыми,
     * за исключением переноса явного Pivot вместе с Origin.
     *
     * Последовательные обновления одного куба объединяются
     * в одну запись истории.
     */
    fun updateCubeTransform(
        boneName: String,
        cubeIndex: Int,
        origin: GeckoGeometryLoader.Vec3,
        rotation: GeckoGeometryLoader.Vec3
    ) {
        val current = editableGeometry ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val cube = bone.cubes.getOrNull(cubeIndex)
            ?: return

        val deltaX = origin.x - cube.origin.x
        val deltaY = origin.y - cube.origin.y
        val deltaZ = origin.z - cube.origin.z

        val updatedPivot = cube.pivot?.let { pivot ->
            GeckoGeometryLoader.Vec3(
                x = pivot.x + deltaX,
                y = pivot.y + deltaY,
                z = pivot.z + deltaZ
            )
        }

        val updated = GeckoGeometryEditor.updateCube(
            geometry = current,
            boneName = boneName,
            cubeIndex = cubeIndex,
            origin = origin,
            size = cube.size,
            pivot = updatedPivot,
            rotation = rotation,
            inflate = cube.inflate
        )

        commitGeometry(
            updatedGeometry = updated,
            mergeKey = "gizmo:$boneName:$cubeIndex"
        )
    }

    fun undoGeometry() {
        val current = editableGeometry ?: return

        val restored = history.undo(current)
            ?: return

        editableGeometry = restored
        historyRevision++
    }

    fun redoGeometry() {
        val current = editableGeometry ?: return

        val restored = history.redo(current)
            ?: return

        editableGeometry = restored
        historyRevision++
    }

    Column(
        modifier = modifier
    ) {
        // Панель истории геометрии.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 8.dp,
                    vertical = 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "История модели",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = ::undoGeometry,
                enabled = canUndo
            ) {
                Text("↶ Отменить")
            }

            TextButton(
                onClick = ::redoGeometry,
                enabled = canRedo
            ) {
                Text("↷ Повторить")
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NpcModelViewport(
                geometry = editableGeometry,
                textureFile = textureFile,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                selectedBoneName = selectedBoneName,
                selectedCubeIndex = selectedCubeIndex,
                onBoneSelected = { boneName ->
                    selectedBoneName = boneName
                    selectedCubeIndex = null
                },
                onCubeSelected = { cubeIndex ->
                    selectedCubeIndex = cubeIndex
                },
                onCubeTransformChanged = ::updateCubeTransform
            )

            NpcBoneInspector(
                geometry = editableGeometry,
                originalGeometry = geometry,
                selectedBoneName = selectedBoneName,
                selectedCubeIndex = selectedCubeIndex,
                onClearSelection = {
                    selectedBoneName = null
                    selectedCubeIndex = null
                },
                onSelectCube = {
                    selectedCubeIndex = it
                },
                onUpdateTransform = ::updateBoneTransform,
                onRestoreTransform = ::restoreBoneTransform,
                onUpdateCube = ::updateCube,
                onRestoreCube = ::restoreCube,
                modifier = Modifier
                    .width(310.dp)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
fun NpcBoneInspector(
    geometry: GeckoGeometryLoader.Geometry?,
    originalGeometry: GeckoGeometryLoader.Geometry?,
    selectedBoneName: String?,
    selectedCubeIndex: Int?,
    onClearSelection: () -> Unit,
    onSelectCube: (Int?) -> Unit,
    onUpdateTransform: (
        String,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?
    ) -> Unit,
    onRestoreTransform: (String) -> Unit,
    onUpdateCube: (
        String,
        Int,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?,
        GeckoGeometryLoader.Vec3?,
        Float?
    ) -> Unit,
    onRestoreCube: (String, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedBone = remember(
        geometry,
        selectedBoneName
    ) {
        geometry?.bones?.firstOrNull {
            it.name == selectedBoneName
        }
    }

    val originalBone = remember(
        originalGeometry,
        selectedBoneName
    ) {
        originalGeometry?.bones?.firstOrNull {
            it.name == selectedBoneName
        }
    }

    val selectedCube = selectedBone
        ?.cubes
        ?.getOrNull(selectedCubeIndex ?: -1)

    val originalCube = originalBone
        ?.cubes
        ?.getOrNull(selectedCubeIndex ?: -1)

    val hasTransformChanges = selectedBone != null &&
            originalBone != null &&
            (
                    selectedBone.pivot != originalBone.pivot ||
                            selectedBone.rotation != originalBone.rotation
                    )

    val hasCubeChanges = selectedCube != null &&
            originalCube != null &&
            selectedCube != originalCube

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
            .padding(10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Инспектор модели",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = onClearSelection,
                enabled = selectedBone != null,
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 2.dp
                )
            ) {
                Text("Снять")
            }
        }

        when {
            geometry == null -> {
                InspectorHint(
                    "Геометрия модели не загружена."
                )
            }

            selectedBone == null -> {
                InspectorHint(
                    "Щёлкни по модели, чтобы выбрать кость. После этого можно будет выбрать её кубы."
                )
            }

            else -> {
                Text(
                    selectedBone.name,
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.titleMedium
                )

                if (hasTransformChanges || hasCubeChanges) {
                    Text(
                        "Есть несохранённые изменения",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                BoneParameter(
                    label = "Родитель",
                    value = selectedBone.parent ?: "Нет"
                )

                BoneParameter(
                    label = "Количество кубов",
                    value = selectedBone.cubes.size.toString()
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Трансформация кости",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge
                )

                Vector3Editor(
                    key = "${selectedBone.name}:bone:pivot",
                    label = "Pivot",
                    value = selectedBone.pivot,
                    onApply = { newPivot ->
                        onUpdateTransform(
                            selectedBone.name,
                            newPivot,
                            selectedBone.rotation
                        )
                    }
                )

                Vector3Editor(
                    key = "${selectedBone.name}:bone:rotation",
                    label = "Rotation",
                    value = selectedBone.rotation
                        ?: GeckoGeometryLoader.Vec3.ZERO,
                    onApply = { newRotation ->
                        onUpdateTransform(
                            selectedBone.name,
                            selectedBone.pivot,
                            newRotation
                        )
                    }
                )

                OutlinedButton(
                    onClick = {
                        onRestoreTransform(selectedBone.name)
                    },
                    enabled = hasTransformChanges,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сбросить трансформацию кости")
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Кубы",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge
                )

                if (selectedBone.cubes.isEmpty()) {
                    InspectorHint(
                        "У выбранной кости нет кубов."
                    )
                } else {
                    selectedBone.cubes.forEachIndexed { index, cube ->
                        val isSelected = index == selectedCubeIndex

                        TextButton(
                            onClick = {
                                onSelectCube(
                                    if (isSelected) null else index
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(
                                horizontal = 8.dp,
                                vertical = 4.dp
                            )
                        ) {
                            Text(
                                text = buildString {
                                    append(
                                        if (isSelected) "● " else "○ "
                                    )
                                    append("Куб №${index + 1}")
                                    append("  ·  ")
                                    append(
                                        "${cube.size.x} × ${cube.size.y} × ${cube.size.z}"
                                    )
                                },
                                color = if (isSelected) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (selectedCube != null && selectedCubeIndex != null) {
                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    CubeInspector(
                        boneName = selectedBone.name,
                        cubeIndex = selectedCubeIndex,
                        cube = selectedCube,
                        originalCube = originalCube,
                        inheritedInflate = selectedBone.inflate,
                        hasChanges = hasCubeChanges,
                        onUpdate = onUpdateCube,
                        onRestore = onRestoreCube
                    )
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                BoneParameter(
                    label = "Bone Inflate",
                    value = selectedBone.inflate.toString()
                )

                BoneParameter(
                    label = "Mirror UV",
                    value = booleanText(selectedBone.mirror)
                )

                BoneParameter(
                    label = "Reset",
                    value = booleanText(selectedBone.reset)
                )

                Text(
                    "Изменения хранятся в текущем предпросмотре. Исходный файл модели не перезаписывается.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun CubeInspector(
    boneName: String,
    cubeIndex: Int,
    cube: GeckoGeometryLoader.Cube,
    originalCube: GeckoGeometryLoader.Cube?,
    inheritedInflate: Float,
    hasChanges: Boolean,
    onUpdate: (
        String,
        Int,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?,
        GeckoGeometryLoader.Vec3?,
        Float?
    ) -> Unit,
    onRestore: (String, Int) -> Unit
) {
    val effectivePivot = cube.pivot ?: GeckoGeometryLoader.Vec3(
        x = cube.origin.x + cube.size.x * 0.5f,
        y = cube.origin.y + cube.size.y * 0.5f,
        z = cube.origin.z + cube.size.z * 0.5f
    )

    val effectiveRotation = cube.rotation
        ?: GeckoGeometryLoader.Vec3.ZERO

    Text(
        "Редактирование куба №${cubeIndex + 1}",
        color = StudioColors.AccentHover,
        style = MaterialTheme.typography.titleSmall
    )

    Vector3Editor(
        key = "$boneName:$cubeIndex:origin",
        label = "Origin",
        value = cube.origin,
        onApply = { newValue ->
            onUpdate(
                boneName,
                cubeIndex,
                newValue,
                cube.size,
                cube.pivot,
                cube.rotation,
                cube.inflate
            )
        }
    )

    Vector3Editor(
        key = "$boneName:$cubeIndex:size",
        label = "Size",
        value = cube.size,
        minimum = 0f,
        onApply = { newValue ->
            onUpdate(
                boneName,
                cubeIndex,
                cube.origin,
                newValue,
                cube.pivot,
                cube.rotation,
                cube.inflate
            )
        }
    )

    Vector3Editor(
        key = "$boneName:$cubeIndex:pivot",
        label = "Pivot",
        value = effectivePivot,
        onApply = { newValue ->
            onUpdate(
                boneName,
                cubeIndex,
                cube.origin,
                cube.size,
                newValue,
                cube.rotation,
                cube.inflate
            )
        }
    )

    Vector3Editor(
        key = "$boneName:$cubeIndex:rotation",
        label = "Rotation",
        value = effectiveRotation,
        onApply = { newValue ->
            onUpdate(
                boneName,
                cubeIndex,
                cube.origin,
                cube.size,
                cube.pivot,
                newValue,
                cube.inflate
            )
        }
    )

    ScalarEditor(
        key = "$boneName:$cubeIndex:inflate",
        label = "Inflate",
        value = cube.inflate ?: inheritedInflate,
        onApply = { newValue ->
            onUpdate(
                boneName,
                cubeIndex,
                cube.origin,
                cube.size,
                cube.pivot,
                cube.rotation,
                newValue
            )
        }
    )

    if (cube.inflate == null) {
        Text(
            "Inflate наследуется от кости: $inheritedInflate",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )
    } else {
        OutlinedButton(
            onClick = {
                onUpdate(
                    boneName,
                    cubeIndex,
                    cube.origin,
                    cube.size,
                    cube.pivot,
                    cube.rotation,
                    null
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Наследовать Inflate кости")
        }
    }

    OutlinedButton(
        onClick = {
            onRestore(boneName, cubeIndex)
        },
        enabled = hasChanges && originalCube != null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Сбросить параметры куба")
    }
}

@Composable
private fun Vector3Editor(
    key: String,
    label: String,
    value: GeckoGeometryLoader.Vec3,
    minimum: Float = -1_000_000f,
    onApply: (GeckoGeometryLoader.Vec3) -> Unit
) {
    var x by remember(key, value) {
        mutableStateOf(value.x.toString())
    }

    var y by remember(key, value) {
        mutableStateOf(value.y.toString())
    }

    var z by remember(key, value) {
        mutableStateOf(value.z.toString())
    }

    val parsedVector = remember(x, y, z) {
        val parsedX = parseCoordinate(x, minimum)
        val parsedY = parseCoordinate(y, minimum)
        val parsedZ = parseCoordinate(z, minimum)

        if (
            parsedX != null &&
            parsedY != null &&
            parsedZ != null
        ) {
            GeckoGeometryLoader.Vec3(
                parsedX,
                parsedY,
                parsedZ
            )
        } else {
            null
        }
    }

    val canApply = parsedVector != null &&
            parsedVector != value

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        AxisInput(
            axis = "X",
            value = x,
            onValueChange = { x = it }
        )

        AxisInput(
            axis = "Y",
            value = y,
            onValueChange = { y = it }
        )

        AxisInput(
            axis = "Z",
            value = z,
            onValueChange = { z = it }
        )

        Button(
            onClick = {
                parsedVector?.let(onApply)
            },
            enabled = canApply,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Применить")
        }

        if (parsedVector == null) {
            Text(
                if (minimum == 0f) {
                    "Размеры должны быть числами от 0 до 1 000 000."
                } else {
                    "Введи корректные числа в допустимом диапазоне."
                },
                color = StudioColors.Warning,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun ScalarEditor(
    key: String,
    label: String,
    value: Float,
    onApply: (Float) -> Unit
) {
    var text by remember(key, value) {
        mutableStateOf(value.toString())
    }

    val parsed = remember(text) {
        text.trim()
            .replace(',', '.')
            .toFloatOrNull()
            ?.takeIf {
                it.isFinite() && it in -64f..64f
            }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = StudioColors.Text
            ),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    StudioColors.Background,
                    RoundedCornerShape(5.dp)
                )
                .border(
                    1.dp,
                    StudioColors.Border,
                    RoundedCornerShape(5.dp)
                )
                .padding(
                    horizontal = 9.dp,
                    vertical = 8.dp
                )
        )

        Button(
            onClick = {
                parsed?.let(onApply)
            },
            enabled = parsed != null && parsed != value,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Применить")
        }

        if (parsed == null) {
            Text(
                "Inflate должен быть числом от -64 до 64.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun AxisInput(
    axis: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            axis,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(12.dp)
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = StudioColors.Text
            ),
            modifier = Modifier
                .weight(1f)
                .background(
                    StudioColors.Background,
                    RoundedCornerShape(5.dp)
                )
                .border(
                    1.dp,
                    StudioColors.Border,
                    RoundedCornerShape(5.dp)
                )
                .padding(
                    horizontal = 9.dp,
                    vertical = 8.dp
                )
        )
    }
}

@Composable
private fun InspectorHint(
    message: String
) {
    Text(
        message,
        color = StudioColors.TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun BoneParameter(
    label: String,
    value: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Text(
            value,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun parseCoordinate(
    value: String,
    minimum: Float
): Float? {
    val parsed = value
        .trim()
        .replace(',', '.')
        .toFloatOrNull()
        ?: return null

    if (!parsed.isFinite()) {
        return null
    }

    if (parsed < minimum || parsed > 1_000_000f) {
        return null
    }

    return parsed
}

private fun booleanText(value: Boolean): String {
    return if (value) "Включено" else "Выключено"
}