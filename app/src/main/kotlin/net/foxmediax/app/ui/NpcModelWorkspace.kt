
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
import net.foxmediax.app.npc.GeckoGeometryBoneStructureEditor
import net.foxmediax.app.npc.GeckoGeometryCubeStructureEditor
import net.foxmediax.app.npc.GeckoGeometryBoneStructureExporter
import net.foxmediax.app.npc.GeckoGeometryEditor
import net.foxmediax.app.npc.GeckoGeometryEmptyBranchEditor
import net.foxmediax.app.npc.GeckoGeometryGroupEditor
import net.foxmediax.app.npc.GeckoGeometryHistory
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoGeometryUvEditor
import java.io.File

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

    /**
     * Проверяет выделение после изменения структуры и Undo/Redo.
     *
     * Если кость была переименована, ищет её по sourceName:
     * это сохраняет выделение при отмене или повторе переименования.
     */
    fun reconcileCubeSelection(
        geometry: GeckoGeometryLoader.Geometry,
        previousGeometry: GeckoGeometryLoader.Geometry? = null
    ) {
        val selectedName = selectedBoneName ?: return

        var bone = geometry.bones.firstOrNull {
            it.name == selectedName
        }

        if (bone == null) {
            val previousSourceName = previousGeometry
                ?.bones
                ?.firstOrNull {
                    it.name == selectedName
                }
                ?.sourceName

            if (previousSourceName != null) {
                bone = geometry.bones.firstOrNull {
                    it.sourceName == previousSourceName
                }
            }
        }

        if (bone == null) {
            clearModelSelection()
            return
        }

        selectedBoneName = bone.name

        val validSelection = selectedCubeIndices
            .filter { it in bone.cubes.indices }
            .toSet()

        val validActiveIndex = selectedCubeIndex
            ?.takeIf { it in bone.cubes.indices }

        val fallbackActiveIndex = if (bone.cubes.isNotEmpty()) {
            selectedCubeIndex?.coerceIn(
                0,
                bone.cubes.lastIndex
            )
        } else {
            null
        }

        val activeIndex = validActiveIndex
            ?: validSelection.maxOrNull()
            ?: fallbackActiveIndex

        selectedCubeIndex = activeIndex

        selectedCubeIndices = if (activeIndex == null) {
            validSelection
        } else {
            validSelection + activeIndex
        }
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

    /**
     * Создаёт новую корневую кость.
     */
    fun addRootBone(name: String) {
        if (isSavingModel) return

        val current = editableGeometry ?: return
        val normalizedName = name.trim()

        try {
            val updated = GeckoGeometryBoneStructureEditor.addBone(
                geometry = current,
                name = normalizedName
            )

            commitGeometry(updated)
            selectBone(normalizedName)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось создать корневую кость."
            saveError = true
        }
    }

    /**
     * Создаёт дочернюю кость с Pivot родителя.
     */
    fun addChildBone(
        parentName: String,
        name: String
    ) {
        if (isSavingModel) return

        val current = editableGeometry ?: return
        val normalizedName = name.trim()

        val parent = current.bones.firstOrNull {
            it.name == parentName
        } ?: return

        try {
            val updated = GeckoGeometryBoneStructureEditor.addBone(
                geometry = current,
                name = normalizedName,
                parentName = parentName,
                pivot = parent.pivot
            )

            commitGeometry(updated)
            selectBone(normalizedName)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось создать дочернюю кость."
            saveError = true
        }
    }

    /**
     * Переименовывает кость и обновляет её выделение.
     */
    fun renameModelBone(
        currentName: String,
        newName: String
    ) {
        if (isSavingModel) return

        val current = editableGeometry ?: return
        val normalizedName = newName.trim()

        try {
            val updated = GeckoGeometryBoneStructureEditor.renameBone(
                geometry = current,
                currentName = currentName,
                newName = normalizedName
            )

            commitGeometry(updated)
            selectBone(normalizedName)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось переименовать кость."
            saveError = true
        }
    }

    /**
     * Изменяет родителя кости с проверкой на циклы
     * внутри GeckoGeometryBoneStructureEditor.
     */
    fun reparentModelBone(
        boneName: String,
        parentName: String?
    ) {
        if (isSavingModel) return

        val current = editableGeometry ?: return

        try {
            val updated = GeckoGeometryBoneStructureEditor.reparentBone(
                geometry = current,
                boneName = boneName,
                parentName = parentName
            )

            commitGeometry(updated)
            selectBone(boneName)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось изменить родителя кости."
            saveError = true
        }
    }

    /**
     * Удаляет пустую ветку костей вместе со всеми потомками.
     *
     * Удаление выполняется одной операцией истории.
     * После удаления выделяется родительская кость,
     * либо первая доступная кость за пределами удалённой ветки.
     */
    fun removeModelBone(
        boneName: String
    ) {
        if (isSavingModel) return

        val current = editableGeometry ?: return

        val target = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        try {
            val branchNames = GeckoGeometryEmptyBranchEditor
                .branchBoneNames(
                    bones = current.bones,
                    rootBoneName = boneName
                )
                .toSet()

            val updated = GeckoGeometryEmptyBranchEditor.removeEmptyBranch(
                geometry = current,
                rootBoneName = boneName
            )

            val nextSelection = target.parent
                ?.takeIf { it !in branchNames }
                ?: current.bones.firstOrNull {
                    it.name !in branchNames
                }?.name

            commitGeometry(updated)
            selectBone(nextSelection)

        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось удалить ветку костей."

            saveError = true
        }
    }

    /**
     * Обновляет все редактируемые свойства выбранной кости.
     *
     * Изменения Pivot, Rotation, Inflate, Mirror UV и Reset
     * объединяются в одну операцию истории.
     */
    fun updateBoneState(
        boneName: String,
        pivot: GeckoGeometryLoader.Vec3,
        rotation: GeckoGeometryLoader.Vec3?,
        inflate: Float,
        mirror: Boolean,
        reset: Boolean
    ) {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return

        val updatedTransform = GeckoGeometryEditor.updateBoneTransform(
            geometry = current,
            boneName = boneName,
            pivot = pivot,
            rotation = rotation
        )

        val updatedGeometry = GeckoGeometryEditor.updateBoneProperties(
            geometry = updatedTransform,
            boneName = boneName,
            inflate = inflate,
            mirror = mirror,
            reset = reset
        )

        commitGeometry(updatedGeometry)
    }

    /**
     * Восстанавливает исходную трансформацию кости.
     *
     * Для переименованных костей исходная запись ищется
     * через sourceName.
     */
    fun restoreBoneTransform(
        boneName: String
    ) {
        val current = editableGeometry ?: return
        val original = originalGeometryState ?: return

        val currentBone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val sourceName = currentBone.sourceName

        val originalBone = original.bones.firstOrNull {
            it.name == boneName ||
                    (sourceName != null && it.name == sourceName)
        } ?: return

        commitGeometry(
            GeckoGeometryEditor.updateBoneTransform(
                geometry = current,
                boneName = boneName,
                pivot = originalBone.pivot,
                rotation = originalBone.rotation
            )
        )
    }

    /**
     * Обновляет UV выбранного куба.
     *
     * Последовательные движения одной UV-развёртки
     * объединяются в одну операцию истории.
     */
    fun updateCubeUv(
        boneName: String,
        cubeIndex: Int,
        uv: GeckoGeometryLoader.CubeUv
    ) {
        val current = editableGeometry ?: return

        val updated = GeckoGeometryUvEditor.updateCubeUv(
            geometry = current,
            boneName = boneName,
            cubeIndex = cubeIndex,
            uv = uv
        )

        commitGeometry(
            updatedGeometry = updated,
            mergeKey = "uv:$boneName:$cubeIndex"
        )
    }

    /**
     * Формирует единый ключ для UV-группы.
     *
     * Индексы нормализуются, чтобы порядок элементов
     * в Set или Map не влиял на результат.
     */
    fun uvGroupMergeKey(
        boneName: String,
        cubeIndices: Collection<Int>
    ): String {
        val normalizedIndices = cubeIndices
            .distinct()
            .sorted()

        return buildString {
            append("uv-group:")
            append(boneName)
            append(":")
            append(normalizedIndices.joinToString("-"))
        }
    }

    /**
     * Начинает отдельную сессию истории перед UV-ресайзом.
     *
     * Все последующие кадры изменения одних и тех же кубов
     * будут объединены в одну операцию Undo/Redo.
     */
    fun beginUvResizeHistory(
        boneName: String,
        cubeIndices: Set<Int>
    ) {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry
            ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val validIndices = cubeIndices
            .filter { it in bone.cubes.indices }
            .distinct()
            .sorted()

        if (validIndices.isEmpty()) {
            return
        }

        history.beginMergeGroup(
            uvGroupMergeKey(
                boneName = boneName,
                cubeIndices = validIndices
            )
        )
    }

    /**
     * Завершает текущую сессию UV-ресайза.
     *
     * Следующее перетаскивание маркера станет отдельной
     * операцией Undo/Redo даже при том же наборе кубов.
     */
    fun finishUvResizeHistory() {
        history.endMergeGroup()
    }

    /**
     * Обновляет UV сразу нескольких кубов.
     *
     * Все UV-изменения сначала применяются к одной
     * промежуточной геометрии, после чего записываются
     * в историю одной общей операцией.
     *
     * Во время активного UV-ресайза обновления объединяются
     * по явной сессии, а не по временному окну.
     */
    fun updateCubeUvs(
        boneName: String,
        updates: Map<Int, GeckoGeometryLoader.CubeUv>
    ) {
        if (updates.isEmpty() || isSavingModel) {
            return
        }

        val current = editableGeometry ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        // Защита от устаревших индексов после изменения структуры.
        val validUpdates = updates
            .toSortedMap()
            .filterKeys {
                it in bone.cubes.indices
            }

        if (validUpdates.isEmpty()) {
            return
        }

        val updated = try {
            validUpdates.entries.fold(current) { geometryState, entry ->
                GeckoGeometryUvEditor.updateCubeUv(
                    geometry = geometryState,
                    boneName = boneName,
                    cubeIndex = entry.key,
                    uv = entry.value
                )
            }
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось обновить UV выбранных кубов."

            saveError = true
            return
        }

        val mergeKey = uvGroupMergeKey(
            boneName = boneName,
            cubeIndices = validUpdates.keys
        )

        commitGeometry(
            updatedGeometry = updated,
            mergeKey = mergeKey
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

    /**
     * Восстанавливает параметры исходного куба по sourceIndex.
     *
     * Восстанавливаются геометрические параметры и UV.
     * Позиция куба в списке может отличаться от исходной.
     */
    fun restoreCube(
        boneName: String,
        cubeIndex: Int
    ) {
        val current = editableGeometry ?: return
        val original = originalGeometryState ?: return

        val currentBone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val currentCube = currentBone.cubes.getOrNull(cubeIndex)
            ?: return

        val sourceIndex = currentCube.sourceIndex
            ?: return

        val sourceName = currentBone.sourceName

        val originalBone = original.bones.firstOrNull {
            it.name == boneName ||
                    (sourceName != null && it.name == sourceName)
        } ?: return

        val originalCube = originalBone.cubes.firstOrNull {
            it.sourceIndex == sourceIndex
        } ?: return

        val restored = GeckoGeometryEditor.updateCube(
            geometry = current,
            boneName = boneName,
            cubeIndex = cubeIndex,
            origin = originalCube.origin,
            size = originalCube.size,
            pivot = originalCube.pivot,
            rotation = originalCube.rotation,
            inflate = originalCube.inflate
        )

        val restoredWithUv = GeckoGeometryUvEditor.updateCubeUv(
            geometry = restored,
            boneName = boneName,
            cubeIndex = cubeIndex,
            uv = originalCube.uv
        )

        commitGeometry(restoredWithUv)
    }

    /**
     * Добавляет новый куб рядом с активным.
     *
     * Если куб не выбран, новый создаётся около Pivot кости.
     */
    fun addModelCube() {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return
        val boneName = selectedBoneName ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        try {
            val referenceCube = selectedCubeIndex
                ?.let { bone.cubes.getOrNull(it) }

            val origin = if (referenceCube != null) {
                GeckoGeometryLoader.Vec3(
                    x = referenceCube.origin.x +
                            maxOf(referenceCube.size.x, 1f) + 1f,
                    y = referenceCube.origin.y,
                    z = referenceCube.origin.z
                )
            } else {
                GeckoGeometryLoader.Vec3(
                    x = bone.pivot.x - 0.5f,
                    y = bone.pivot.y - 0.5f,
                    z = bone.pivot.z - 0.5f
                )
            }

            val updated = GeckoGeometryCubeStructureEditor.addCube(
                geometry = current,
                boneName = boneName,
                origin = origin,
                size = GeckoGeometryLoader.Vec3(
                    1f,
                    1f,
                    1f
                )
            )

            val newIndex = updated.bones
                .first { it.name == boneName }
                .cubes
                .lastIndex

            commitGeometry(updated)
            selectSingleCube(newIndex)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось добавить куб."

            saveError = true
        }
    }

    /**
     * Дублирует активный куб.
     *
     * Дубликат получает sourceIndex = null.
     * Для удобства он смещается по X, чтобы не совпадать
     * полностью с исходным кубом.
     */
    fun duplicateModelCube() {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return
        val boneName = selectedBoneName ?: return
        val cubeIndex = selectedCubeIndex ?: return

        val bone = current.bones.firstOrNull {
            it.name == boneName
        } ?: return

        val sourceCube = bone.cubes.getOrNull(cubeIndex)
            ?: return

        try {
            val duplicatedGeometry =
                GeckoGeometryCubeStructureEditor.duplicateCube(
                    geometry = current,
                    boneName = boneName,
                    cubeIndex = cubeIndex
                )

            val duplicateIndex = duplicatedGeometry.bones
                .first { it.name == boneName }
                .cubes
                .lastIndex

            val offset = maxOf(sourceCube.size.x, 1f) + 1f

            val shiftedGeometry = runCatching {
                GeckoGeometryEditor.updateCube(
                    geometry = duplicatedGeometry,
                    boneName = boneName,
                    cubeIndex = duplicateIndex,
                    origin = GeckoGeometryLoader.Vec3(
                        x = sourceCube.origin.x + offset,
                        y = sourceCube.origin.y,
                        z = sourceCube.origin.z
                    ),
                    size = sourceCube.size,
                    pivot = sourceCube.pivot?.let {
                        it.copy(
                            x = it.x + offset
                        )
                    },
                    rotation = sourceCube.rotation,
                    inflate = sourceCube.inflate
                )
            }.getOrElse {
                duplicatedGeometry
            }

            commitGeometry(shiftedGeometry)
            selectSingleCube(duplicateIndex)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось дублировать куб."

            saveError = true
        }
    }

    /**
     * Удаляет активный куб.
     *
     * После удаления выбирается куб на той же позиции,
     * а если его больше нет — предыдущий последний куб.
     */
    fun removeModelCube() {
        if (isSavingModel) {
            return
        }

        val current = editableGeometry ?: return
        val boneName = selectedBoneName ?: return
        val cubeIndex = selectedCubeIndex ?: return

        try {
            val updated = GeckoGeometryCubeStructureEditor.removeCube(
                geometry = current,
                boneName = boneName,
                cubeIndex = cubeIndex
            )

            val updatedBone = updated.bones.first {
                it.name == boneName
            }

            val nextIndex = if (updatedBone.cubes.isEmpty()) {
                null
            } else {
                minOf(
                    cubeIndex,
                    updatedBone.cubes.lastIndex
                )
            }

            commitGeometry(updated)
            selectSingleCube(nextIndex)
        } catch (error: Exception) {
            saveMessage = error.message
                ?: "Не удалось удалить куб."

            saveError = true
        }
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

        reconcileCubeSelection(
            geometry = restored,
            previousGeometry = current
        )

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

        reconcileCubeSelection(
            geometry = restored,
            previousGeometry = current
        )

        historyRevision++

        saveMessage = null
        saveError = false
    }

    /**
     * Сохраняет модель, а затем заново загружает её из JSON.
     *
     * Это важно для новых костей и кубов: после сохранения
     * модель повторно загружается из реального JSON-файла.
     */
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
                val saveResult = withContext(Dispatchers.IO) {
                    val savedFile = GeckoGeometryBoneStructureExporter.save(
                        sourceFile = sourceFile,
                        originalGeometry = original,
                        updatedGeometry = updated
                    )

                    val reloadedGeometry = GeckoGeometryLoader
                        .load(savedFile)
                        .geometries
                        .firstOrNull {
                            it.description.identifier ==
                                    updated.description.identifier
                        }
                        ?: throw IllegalStateException(
                            "После сохранения геометрия не найдена в JSON."
                        )

                    savedFile to reloadedGeometry
                }

                val savedFile = saveResult.first
                val savedGeometry = saveResult.second

                originalGeometryState = savedGeometry
                editableGeometry = savedGeometry

                history.clear()
                historyRevision++

                reconcileCubeSelection(savedGeometry)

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

    val structureBone = editableGeometry
        ?.bones
        ?.firstOrNull {
            it.name == selectedBoneName
        }

    val hasActiveCube = selectedCubeIndex
        ?.let { index ->
            structureBone?.cubes?.indices?.contains(index) == true
        } == true

    val canAddCube = structureBone != null &&
            (editableGeometry?.cubeCount ?: 0) <
            GeckoGeometryLoader.MAX_CUBES &&
            !isSavingModel

    val canDuplicateCube = hasActiveCube &&
            (editableGeometry?.cubeCount ?: 0) <
            GeckoGeometryLoader.MAX_CUBES &&
            !isSavingModel

    val canRemoveCube = hasActiveCube &&
            !isSavingModel

    // Фиксируем значения делегированных Compose-state
    // в локальных неизменяемых переменных.
    val activeBoneName = selectedBoneName
    val activeCubeIndex = selectedCubeIndex

    val uvSelectedCube = structureBone
        ?.cubes
        ?.getOrNull(activeCubeIndex ?: -1)

    // Создаём снимок выбранного куба для UV-редактора.
    // В дальнейшем callback использует только значения из этого снимка.
    val uvSelection = if (
        activeBoneName != null &&
        activeCubeIndex != null
    ) {
        uvSelectedCube?.let { cube ->
            Triple(
                activeBoneName,
                activeCubeIndex,
                cube
            )
        }
    } else {
        null
    }

    // Собираем все выбранные кубы активной кости.
    // Активный куб принудительно добавляется в выборку,
    // даже если состояние группы временно не содержит его.
    val uvSelectedCubes = if (structureBone != null) {
        val validIndices = selectedCubeIndices
            .filter { it in structureBone.cubes.indices }
            .toMutableSet()

        activeCubeIndex
            ?.takeIf { it in structureBone.cubes.indices }
            ?.let(validIndices::add)

        validIndices
            .sorted()
            .mapNotNull { index ->
                structureBone.cubes
                    .getOrNull(index)
                    ?.let { cube ->
                        IndexedValue(
                            index,
                            cube
                        )
                    }
            }
    } else {
        emptyList()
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
            NpcBoneTreePanel(
                bones = editableGeometry?.bones.orEmpty(),
                selectedBoneName = selectedBoneName,
                enabled = editableGeometry != null && !isSavingModel,
                onSelectBone = ::selectBone,
                onAddRoot = ::addRootBone,
                onAddChild = ::addChildBone,
                onRenameBone = ::renameModelBone,
                onReparentBone = ::reparentModelBone,
                onRemoveBone = ::removeModelBone,
                modifier = Modifier
                    .width(230.dp)
                    .fillMaxHeight()
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NpcModelViewport(
                    geometry = editableGeometry,
                    textureFile = textureFile,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    selectedBoneName = selectedBoneName,
                    selectedCubeIndex = selectedCubeIndex,
                    selectedCubeIndices = selectedCubeIndices,
                    onBoneSelected = ::selectBone,
                    onCubeSelected = ::selectSingleCube,
                    onCubeTransformChanged = ::updateCubeTransform
                )

                uvSelection?.let { (boneName, cubeIndex, cube) ->
                    val uvTextureWidth = editableGeometry
                        ?.description
                        ?.textureWidth
                        ?: 64

                    val uvTextureHeight = editableGeometry
                        ?.description
                        ?.textureHeight
                        ?: 64

                    if (uvSelectedCubes.size > 1) {
                        NpcUvMultiCubeViewport(
                            cubes = uvSelectedCubes,
                            textureFile = textureFile,
                            textureWidth = uvTextureWidth,
                            textureHeight = uvTextureHeight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(230.dp),
                            onUvsChanged = { updates ->
                                updateCubeUvs(
                                    boneName,
                                    updates
                                )
                            },
                            onResizeStarted = { cubeIndices ->
                                beginUvResizeHistory(
                                    boneName = boneName,
                                    cubeIndices = cubeIndices
                                )
                            },
                            onResizeFinished = {
                                finishUvResizeHistory()
                            }
                        )
                    } else {
                        NpcUvViewport(
                            cube = cube,
                            textureFile = textureFile,
                            textureWidth = uvTextureWidth,
                            textureHeight = uvTextureHeight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(230.dp),
                            onUvChanged = { updatedUv ->
                                updateCubeUv(
                                    boneName,
                                    cubeIndex,
                                    updatedUv
                                )
                            }
                        )
                    }
                }
            }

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
                onUpdateBoneState = ::updateBoneState,
                onRestoreTransform = ::restoreBoneTransform,
                onUpdateCube = ::updateCube,
                onUpdateCubeUv = ::updateCubeUv,
                onRestoreCube = ::restoreCube,
                modifier = Modifier
                    .width(310.dp)
                    .fillMaxHeight()
            )
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 8.dp,
                    vertical = 6.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "Структура кубов",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge
                )

                Text(
                    structureBone?.let {
                        "Кость: ${it.name} · Кубов: ${it.cubes.size}"
                    } ?: "Выбери кость для редактирования кубов.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Button(
                onClick = ::addModelCube,
                enabled = canAddCube
            ) {
                Text("Добавить куб")
            }

            OutlinedButton(
                onClick = ::duplicateModelCube,
                enabled = canDuplicateCube
            ) {
                Text("Дублировать")
            }

            OutlinedButton(
                onClick = ::removeModelCube,
                enabled = canRemoveCube
            ) {
                Text("Удалить")
            }
        }
    }
}

@Composable
private fun LegacyNpcBoneInspector(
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
    onUpdateCubeUv: (String, Int, GeckoGeometryLoader.CubeUv) -> Unit,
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

    val selectedBoneSourceName = selectedBone?.sourceName

    val originalBone = remember(
        originalGeometry,
        selectedBoneName,
        selectedBoneSourceName
    ) {
        originalGeometry?.bones?.firstOrNull {
            it.name == selectedBoneName ||
                    (
                            selectedBoneSourceName != null &&
                                    it.name == selectedBoneSourceName
                            )
        }
    }

    val selectedCube = selectedBone
        ?.cubes
        ?.getOrNull(selectedCubeIndex ?: -1)

    val originalCube = selectedCube
        ?.sourceIndex
        ?.let { sourceIndex ->
            originalBone?.cubes?.firstOrNull {
                it.sourceIndex == sourceIndex
            }
        }

    val hasTransformChanges = selectedBone != null &&
            originalBone != null &&
            (
                    selectedBone.pivot != originalBone.pivot ||
                            selectedBone.rotation != originalBone.rotation
                    )

    val hasCubeChanges = selectedCube != null &&
            originalCube != null &&
            selectedCube != originalCube

    val textureWidth = geometry?.description?.textureWidth ?: 64
    val textureHeight = geometry?.description?.textureHeight ?: 64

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
                        textureWidth = textureWidth,
                        textureHeight = textureHeight,
                        onUpdate = onUpdateCube,
                        onUpdateUv = onUpdateCubeUv,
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
    textureWidth: Int,
    textureHeight: Int,
    onUpdateUv: (String, Int, GeckoGeometryLoader.CubeUv) -> Unit,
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

    CubeUvInspector(
        uv = cube.uv,
        textureWidth = textureWidth,
        textureHeight = textureHeight,
        onApply = { updatedUv ->
            onUpdateUv(
                boneName,
                cubeIndex,
                updatedUv
            )
        }
    )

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
