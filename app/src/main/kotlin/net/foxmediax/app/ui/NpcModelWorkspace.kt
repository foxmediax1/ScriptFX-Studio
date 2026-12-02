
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryCubeStructureExporter
import net.foxmediax.app.npc.GeckoGeometryEditor
import net.foxmediax.app.npc.GeckoGeometryExporter
import net.foxmediax.app.npc.GeckoGeometryGroupEditor
import net.foxmediax.app.npc.GeckoGeometryHistory
import net.foxmediax.app.npc.GeckoGeometryLoader
import java.io.File
import kotlin.math.abs

@Composable
fun NpcModelWorkspace(
    geometry: GeckoGeometryLoader.Geometry?,
    textureFile: File?,
    modelFile: File? = null,
    onModelSaved: (File) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var editableGeometry by remember(geometry, modelFile) {
        mutableStateOf(geometry)
    }

    var originalGeometryState by remember(geometry, modelFile) {
        mutableStateOf(geometry)
    }

    var isSavingModel by remember(geometry, modelFile) {
        mutableStateOf(false)
    }

    var saveMessage by remember(geometry, modelFile) {
        mutableStateOf<String?>(null)
    }

    var saveError by remember(geometry, modelFile) {
        mutableStateOf(false)
    }

    val coroutineScope = rememberCoroutineScope()

    val hasUnsavedChanges = editableGeometry != null &&
            originalGeometryState != null &&
            editableGeometry != originalGeometryState

    var selectedBoneName by remember(geometry, modelFile) {
        mutableStateOf<String?>(null)
    }

    var selectedCubeIndex by remember(geometry, modelFile) {
        mutableStateOf<Int?>(null)
    }

    var selectedCubeIndices by remember(geometry, modelFile) {
        mutableStateOf<Set<Int>>(emptySet())
    }

    val history = remember(geometry, modelFile) {
        GeckoGeometryHistory(maxEntries = 100)
    }

    var historyRevision by remember(geometry, modelFile) {
        mutableStateOf(0)
    }

    val canUndo = remember(historyRevision) {
        history.canUndo
    }

    val canRedo = remember(historyRevision) {
        history.canRedo
    }

    fun selectBone(boneName: String?) {
        selectedBoneName = boneName
        selectedCubeIndex = null
        selectedCubeIndices = emptySet()
    }

    fun selectSingleCube(cubeIndex: Int?) {
        selectedCubeIndex = cubeIndex

        selectedCubeIndices = if (cubeIndex == null) {
            emptySet()
        } else {
            setOf(cubeIndex)
        }
    }

    fun toggleCubeSelection(cubeIndex: Int) {
        val bone = editableGeometry
            ?.bones
            ?.firstOrNull {
                it.name == selectedBoneName
            } ?: return

        if (cubeIndex !in bone.cubes.indices) {
            return
        }

        val updatedSelection = selectedCubeIndices.toMutableSet()

        if (cubeIndex in updatedSelection) {
            updatedSelection.remove(cubeIndex)
        } else {
            updatedSelection.add(cubeIndex)
        }

        selectedCubeIndices = updatedSelection.toSet()

        selectedCubeIndex = when {
            cubeIndex in updatedSelection -> {
                cubeIndex
            }

            selectedCubeIndex == cubeIndex -> {
                updatedSelection.maxOrNull()
            }

            selectedCubeIndex !in updatedSelection -> {
                updatedSelection.maxOrNull()
            }

            else -> {
                selectedCubeIndex
            }
        }
    }

    fun selectAllCubes() {
        val bone = editableGeometry
            ?.bones
            ?.firstOrNull {
                it.name == selectedBoneName
            } ?: return

        val allIndices = bone.cubes.indices.toSet()

        selectedCubeIndices = allIndices

        selectedCubeIndex = selectedCubeIndex
            ?.takeIf { it in allIndices }
            ?: allIndices.firstOrNull()
    }

    fun clearCubeSelection() {
        selectedCubeIndices = emptySet()
        selectedCubeIndex = null
    }

    fun clearModelSelection() {
        selectedBoneName = null
        selectedCubeIndex = null
        selectedCubeIndices = emptySet()
    }

    fun commitGeometry(
        updatedGeometry: GeckoGeometryLoader.Geometry,
        mergeKey: String? = null
    ) {
        if (isSavingModel) {
            return
        }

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

        saveMessage = null
        saveError = false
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
        val original = originalGeometryState ?: return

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
        val original = originalGeometryState ?: return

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
     * Обработчик манипулятора.
     *
     * Если выбрана группа, применяем трансформацию ко всем
     * её кубам. В противном случае оставляем прежнее
     * редактирование одного куба.
     */
    fun updateCubeTransform(
        boneName: String,
        cubeIndex: Int,
        origin: GeckoGeometryLoader.Vec3,
        rotation: GeckoGeometryLoader.Vec3
    ) {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val cube = bone.cubes.getOrNull(cubeIndex)
            ?: return

        val groupIndices = selectedCubeIndices
            .filter { it in bone.cubes.indices }
            .toSet()

        if (
            groupIndices.size > 1 &&
            cubeIndex in groupIndices &&
            selectedBoneName == boneName
        ) {
            val updated = GeckoGeometryGroupEditor.transformFromActiveCube(
                geometry = current,
                boneName = boneName,
                cubeIndices = groupIndices,
                activeCubeIndex = cubeIndex,
                targetOrigin = origin,
                targetRotation = rotation
            )

            val mergeKey = buildString {
                append("gizmo-group:")
                append(boneName)
                append(":")
                append(groupIndices.sorted().joinToString("-"))
            }

            commitGeometry(
                updatedGeometry = updated,
                mergeKey = mergeKey
            )

            return
        }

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
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return

        val restored = history.undo(current)
            ?: return

        editableGeometry = restored
        historyRevision++

        saveMessage = null
        saveError = false
    }

    fun redoGeometry() {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return

        val restored = history.redo(current)
            ?: return

        editableGeometry = restored
        historyRevision++

        saveMessage = null
        saveError = false
    }

    fun saveGeometry() {
        val sourceFile = modelFile ?: return
        val original = originalGeometryState ?: return
        val updated = editableGeometry ?: return

        if (isSavingModel || original == updated) {
            return
        }

        isSavingModel = true
        saveMessage = "Сохранение модели..."
        saveError = false

        coroutineScope.launch {
            try {
                val savedFile = withContext(Dispatchers.IO) {
                    GeckoGeometryCubeStructureExporter.save(
                        sourceFile = sourceFile,
                        originalGeometry = original,
                        updatedGeometry = updated
                    )
                }

                originalGeometryState = updated

                saveMessage = "Модель сохранена: ${savedFile.name}"
                saveError = false

                onModelSaved(savedFile)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                saveMessage = error.message
                    ?: "Не удалось сохранить модель."

                saveError = true
            } finally {
                isSavingModel = false
            }
        }
    }

    Column(
        modifier = modifier
    ) {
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
                enabled = canUndo && !isSavingModel
            ) {
                Text("↶ Отменить")
            }

            TextButton(
                onClick = ::redoGeometry,
                enabled = canRedo && !isSavingModel
            ) {
                Text("↷ Повторить")
            }

            Button(
                onClick = ::saveGeometry,
                enabled = modelFile != null &&
                        hasUnsavedChanges &&
                        !isSavingModel
            ) {
                Text(
                    if (isSavingModel) {
                        "Сохранение..."
                    } else {
                        "Сохранить модель"
                    }
                )
            }
        }

        if (saveMessage != null) {
            Text(
                text = saveMessage!!,
                color = if (saveError) {
                    StudioColors.Error
                } else {
                    StudioColors.Success
                },
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 3.dp
                )
            )
        } else if (modelFile == null) {
            Text(
                "Сохранение доступно для импортированных моделей GeckoLib.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 3.dp
                )
            )
        } else if (!hasUnsavedChanges) {
            Text(
                "Все изменения сохранены.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(
                    horizontal = 10.dp,
                    vertical = 3.dp
                )
            )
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
                selectedCubeIndices = selectedCubeIndices,
                onBoneSelected = ::selectBone,
                onCubeSelected = ::selectSingleCube,
                onCubeTransformChanged = ::updateCubeTransform
            )

            NpcBoneInspector(
                geometry = editableGeometry,
                originalGeometry = originalGeometryState,
                selectedBoneName = selectedBoneName,
                selectedCubeIndex = selectedCubeIndex,
                selectedCubeIndices = selectedCubeIndices,
                onClearSelection = ::clearModelSelection,
                onToggleCubeSelection = ::toggleCubeSelection,
                onSelectAllCubes = ::selectAllCubes,
                onClearCubeSelection = ::clearCubeSelection,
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
    selectedCubeIndices: Set<Int>,
    onClearSelection: () -> Unit,
    onToggleCubeSelection: (Int) -> Unit,
    onSelectAllCubes: () -> Unit,
    onClearCubeSelection: () -> Unit,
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

    val selectedCount = selectedCubeIndices.size
    val totalCubeCount = selectedBone?.cubes?.size ?: 0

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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Кубы",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        "$selectedCount / $totalCubeCount",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                if (selectedBone.cubes.isEmpty()) {
                    InspectorHint(
                        "У выбранной кости нет кубов."
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextButton(
                            onClick = onSelectAllCubes,
                            enabled = selectedCubeIndices.size != totalCubeCount,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                horizontal = 4.dp,
                                vertical = 4.dp
                            )
                        ) {
                            Text(
                                "Выделить все",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        TextButton(
                            onClick = onClearCubeSelection,
                            enabled = selectedCubeIndices.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(
                                horizontal = 4.dp,
                                vertical = 4.dp
                            )
                        ) {
                            Text(
                                "Снять выделение",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    InspectorHint(
                        "Нажимай на кубы в списке, чтобы добавлять их в группу или убирать из неё. Активный куб открывается для редактирования ниже."
                    )

                    selectedBone.cubes.forEachIndexed { index, cube ->
                        val isSelected = index in selectedCubeIndices
                        val isActive = index == selectedCubeIndex

                        TextButton(
                            onClick = {
                                onToggleCubeSelection(index)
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
                                        when {
                                            isActive -> "● "
                                            isSelected -> "◆ "
                                            else -> "○ "
                                        }
                                    )

                                    append("Куб №${index + 1}")

                                    if (isActive) {
                                        append("  ·  Активный")
                                    }

                                    append("  ·  ")

                                    append(
                                        "${cube.size.x} × ${cube.size.y} × ${cube.size.z}"
                                    )
                                },
                                color = when {
                                    isActive -> StudioColors.AccentHover
                                    isSelected -> StudioColors.Accent
                                    else -> StudioColors.Text
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                if (selectedCubeIndices.size > 1) {
                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Выбрана группа из ${selectedCubeIndices.size} кубов",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelMedium
                    )

                    InspectorHint(
                        "Манипулятор в 3D-окне перемещает и вращает всю выделенную группу."
                    )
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
                    "Изменения можно записать в исходный файл кнопкой «Сохранить модель».",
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
