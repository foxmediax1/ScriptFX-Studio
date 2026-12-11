package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import net.foxmediax.app.hud.HudAnchor
import net.foxmediax.app.hud.HudAnimation
import net.foxmediax.app.hud.HudDefinition
import net.foxmediax.app.hud.HudElement
import net.foxmediax.app.hud.HudElementType
import net.foxmediax.app.hud.HudStore
import net.foxmediax.app.hud.HudImageImportService
import net.foxmediax.app.hud.HudElementAlignment
import net.foxmediax.app.hud.HudElementLayoutEditor
import net.foxmediax.app.hud.HudLayerAction
import net.foxmediax.app.hud.HudLayerEditor
import net.foxmediax.app.hud.HudGroup
import net.foxmediax.app.hud.HudGroupEditor
import net.foxmediax.app.hud.HudGroupStore
import java.io.File
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import net.foxmediax.app.hud.HudGroupTransformEditor

@Composable
fun HudPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        HudStore(projectRoot)
    }

    val groupStore = remember(projectRoot) {
        HudGroupStore()
    }

    // =====================================================
    // STATE
    // =====================================================

    var hudList by remember(projectRoot) {
        mutableStateOf(emptyList<HudDefinition>())
    }

    var selectedHudId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<HudDefinition?>(null)
    }

    var selectedElementId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var isNew by remember(projectRoot) {
        mutableStateOf(false)
    }

    var hasChanges by remember(projectRoot) {
        mutableStateOf(false)
    }

    var previewRevision by remember(projectRoot) {
        mutableIntStateOf(0)
    }

    var snapToGrid by remember(projectRoot) {
        mutableStateOf(false)
    }

    var gridSize by remember(projectRoot) {
        mutableIntStateOf(8)
    }

    var alignmentReferenceId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var hudGroups by remember(projectRoot) {
        mutableStateOf(emptyList<HudGroup>())
    }

    var selectedGroupId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var showCreateGroupDialog by remember {
        mutableStateOf(false)
    }

    var showRenameGroupDialog by remember {
        mutableStateOf(false)
    }

    var groupNameDraft by remember {
        mutableStateOf("")
    }

    var groupMoveX by remember(projectRoot) {
        mutableStateOf(16f)
    }

    var groupMoveY by remember(projectRoot) {
        mutableStateOf(16f)
    }

    var groupAlignmentTargetKey by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор HUD готов.")
    }

    var statusIsError by remember(projectRoot) {
        mutableStateOf(false)
    }

    // =====================================================
    // DIALOG STATE
    // =====================================================

    var showCreateDialog by remember {
        mutableStateOf(false)
    }

    var showDeleteDialog by remember {
        mutableStateOf(false)
    }

    var newHudId by remember {
        mutableStateOf("")
    }

    var newHudTitle by remember {
        mutableStateOf("")
    }

    // =====================================================
    // STATUS
    // =====================================================

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

    // =====================================================
    // LOAD GROUPS
    // =====================================================

    fun loadGroupsForHud(
        hud: HudDefinition?
    ): String? {
        if (hud == null || isNew) {
            hudGroups = emptyList()
            selectedGroupId = null
            return null
        }

        return try {
            val availableIds = hud.elements.mapTo(
                linkedSetOf()
            ) {
                it.id
            }

            hudGroups = groupStore.load(
                projectRoot = projectRoot,
                hudId = hud.id,
                availableElementIds = availableIds
            )

            selectedGroupId = selectedGroupId?.takeIf { id ->
                hudGroups.any { it.id == id }
            } ?: hudGroups.firstOrNull()?.id

            null
        } catch (error: Exception) {
            hudGroups = emptyList()
            selectedGroupId = null

            error.message ?: "Неизвестная ошибка"
        }
    }

    // =====================================================
    // SAVE GROUPS
    // =====================================================

    fun persistGroupChanges(
        updatedGroups: List<HudGroup>,
        successMessage: String
    ) {
        val current = definition ?: return

        if (isNew) {
            hudGroups = updatedGroups
            return
        }

        val availableIds = current.elements.mapTo(
            linkedSetOf()
        ) {
            it.id
        }

        try {
            groupStore.save(
                projectRoot = projectRoot,
                hudId = current.id,
                groups = updatedGroups,
                availableElementIds = availableIds
            )

            hudGroups = updatedGroups

            selectedGroupId = selectedGroupId?.takeIf { id ->
                updatedGroups.any { it.id == id }
            } ?: updatedGroups.firstOrNull()?.id

            setStatus(successMessage)
        } catch (error: Exception) {
            setStatus(
                "Не удалось сохранить группы HUD: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // CREATE GROUP
    // =====================================================

    fun createHudGroup() {
        if (definition == null) {
            return
        }

        if (isNew) {
            setStatus(
                "Сначала сохрани HUD.",
                true
            )
            return
        }

        val elementId = selectedElementId

        if (elementId == null) {
            setStatus(
                "Сначала выбери элемент HUD.",
                true
            )
            return
        }

        try {
            val updatedGroups = HudGroupEditor.create(
                groups = hudGroups,
                name = groupNameDraft,
                elementIds = setOf(elementId)
            )

            val created = updatedGroups.last()

            persistGroupChanges(
                updatedGroups,
                "Создана группа '${created.name}'."
            )

            selectedGroupId = created.id
            groupNameDraft = ""
            showCreateGroupDialog = false
        } catch (error: Exception) {
            setStatus(
                "Не удалось создать группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // OPEN GROUP RENAME
    // =====================================================

    fun openRenameGroupDialog() {
        val selected = hudGroups.firstOrNull {
            it.id == selectedGroupId
        } ?: return

        groupNameDraft = selected.name
        showRenameGroupDialog = true
    }

    // =====================================================
    // RENAME GROUP
    // =====================================================

    fun renameHudGroup() {
        val id = selectedGroupId ?: return

        try {
            val updatedGroups = HudGroupEditor.rename(
                groups = hudGroups,
                groupId = id,
                name = groupNameDraft
            )

            persistGroupChanges(
                updatedGroups,
                "Название группы обновлено."
            )

            groupNameDraft = ""
            showRenameGroupDialog = false
        } catch (error: Exception) {
            setStatus(
                "Не удалось переименовать группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // DELETE GROUP
    // =====================================================

    fun deleteSelectedHudGroup() {
        val id = selectedGroupId ?: return

        try {
            val removedGroup = hudGroups.firstOrNull {
                it.id == id
            }

            val updatedGroups = HudGroupEditor.delete(
                groups = hudGroups,
                groupId = id
            )

            persistGroupChanges(
                updatedGroups,
                "Группа '${removedGroup?.name ?: id}' удалена. Элементы HUD сохранены."
            )

            selectedGroupId = updatedGroups.firstOrNull()?.id
        } catch (error: Exception) {
            setStatus(
                "Не удалось удалить группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // TOGGLE GROUP MEMBERSHIP
    // =====================================================

    fun toggleHudGroupMember(
        elementId: String,
        included: Boolean
    ) {
        val groupId = selectedGroupId ?: return

        try {
            val updatedGroups = HudGroupEditor.setMembership(
                groups = hudGroups,
                groupId = groupId,
                elementId = elementId,
                included = included
            )

            persistGroupChanges(
                updatedGroups,
                if (included) {
                    "Элемент '$elementId' добавлен в группу."
                } else {
                    "Элемент '$elementId' исключён из группы."
                }
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось изменить состав группы: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // GROUP TRANSFORM RESULT
    // =====================================================

    fun applyGroupTransform(
        current: HudDefinition,
        updated: HudDefinition,
        successMessage: String,
        unchangedMessage: String
    ) {
        if (updated === current) {
            setStatus(unchangedMessage)
            return
        }

        definition = updated
        hasChanges = true

        setStatus(successMessage)
    }

    // =====================================================
    // MOVE SELECTED GROUP
    // =====================================================

    fun moveSelectedHudGroup(
        deltaX: Float,
        deltaY: Float
    ) {
        if (isNew) {
            setStatus("Сначала сохрани HUD.", true)
            return
        }

        val current = definition ?: return

        val group = hudGroups.firstOrNull {
            it.id == selectedGroupId
        }

        if (group == null) {
            setStatus("Сначала выбери группу HUD.", true)
            return
        }

        try {
            val updated = HudGroupTransformEditor.move(
                definition = current,
                group = group,
                deltaX = deltaX,
                deltaY = deltaY
            )

            applyGroupTransform(
                current = current,
                updated = updated,
                successMessage = "Группа '${group.name}' перемещена.",
                unchangedMessage = "Положение группы не изменилось."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось переместить группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // ALIGN SELECTED GROUP
    // =====================================================

    fun alignSelectedHudGroup(
        targetKey: String,
        alignment: HudElementAlignment
    ) {
        if (isNew) {
            setStatus("Сначала сохрани HUD.", true)
            return
        }

        val current = definition ?: return

        val group = hudGroups.firstOrNull {
            it.id == selectedGroupId
        }

        if (group == null) {
            setStatus("Сначала выбери группу HUD.", true)
            return
        }

        val separatorIndex = targetKey.indexOf(':')

        if (
            separatorIndex <= 0 ||
            separatorIndex == targetKey.lastIndex
        ) {
            setStatus("Некорректная цель выравнивания.", true)
            return
        }

        val targetType = targetKey.substring(
            0,
            separatorIndex
        )

        val targetId = targetKey.substring(
            separatorIndex + 1
        )

        try {
            val updated = when (targetType) {
                "element" -> {
                    HudGroupTransformEditor.alignToElement(
                        definition = current,
                        group = group,
                        referenceElementId = targetId,
                        alignment = alignment
                    )
                }

                "group" -> {
                    val referenceGroup = hudGroups.firstOrNull {
                        it.id == targetId
                    } ?: throw IllegalArgumentException(
                        "Опорная группа '$targetId' не найдена."
                    )

                    HudGroupTransformEditor.alignToGroup(
                        definition = current,
                        group = group,
                        referenceGroup = referenceGroup,
                        alignment = alignment
                    )
                }

                else -> throw IllegalArgumentException(
                    "Неизвестный тип цели выравнивания."
                )
            }

            applyGroupTransform(
                current = current,
                updated = updated,
                successMessage = "Группа '${group.name}' выровнена.",
                unchangedMessage = "Положение группы не изменилось."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось выровнять группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // SCALE SELECTED GROUP
    // =====================================================

    fun scaleSelectedHudGroup(
        factor: Float
    ) {
        if (isNew) {
            setStatus("Сначала сохрани HUD.", true)
            return
        }

        val current = definition ?: return

        val group = hudGroups.firstOrNull {
            it.id == selectedGroupId
        }

        if (group == null) {
            setStatus("Сначала выбери группу HUD.", true)
            return
        }

        try {
            val updated = HudGroupTransformEditor.scale(
                definition = current,
                group = group,
                factor = factor
            )

            applyGroupTransform(
                current = current,
                updated = updated,
                successMessage = "Масштаб группы '${group.name}' изменён.",
                unchangedMessage = "Масштаб группы не изменился."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось масштабировать группу: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // RELOAD
    // =====================================================

    fun reloadData(
        preferredId: String? = selectedHudId
    ) {
        try {
            hudList = store.list()

            val selected = hudList.firstOrNull {
                it.id == preferredId
            } ?: hudList.firstOrNull()

            definition = selected
            selectedHudId = selected?.id

            selectedElementId =
                selected?.elements?.firstOrNull()?.id

            isNew = false

            val groupLoadError = loadGroupsForHud(selected)

            hasChanges = false
            previewRevision++

            if (groupLoadError == null) {
                setStatus("Загружено HUD: ${hudList.size}.")
            } else {
                setStatus(
                    "HUD загружен, но группы прочитать не удалось: $groupLoadError",
                    true
                )
            }
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить HUD: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData(null)
    }

    // =====================================================
    // DEFINITION UPDATE
    // =====================================================

    fun updateDefinition(
        transform: (HudDefinition) -> HudDefinition
    ) {
        val current = definition ?: return

        definition = transform(current)
        hasChanges = true
    }

    // =====================================================
    // SELECT HUD
    // =====================================================

    fun chooseHud(
        selected: HudDefinition
    ) {
        definition = selected
        selectedHudId = selected.id

        selectedElementId =
            selected.elements.firstOrNull()?.id

        isNew = false

        val groupLoadError = loadGroupsForHud(selected)

        hasChanges = false
        previewRevision++

        setStatus(
            groupLoadError?.let {
                "HUD выбран, но группы загрузить не удалось: $it"
            } ?: "Выбран HUD: ${selected.title}",
            error = groupLoadError != null
        )
    }

    // =====================================================
    // CREATE HUD
    // =====================================================

    fun createHud() {
        val id = newHudId.trim()
            .lowercase(Locale.ROOT)

        val title = newHudTitle.trim()

        if (!HudDefinition.isValidId(id)) {
            setStatus(
                "Некорректный ID HUD.",
                true
            )
            return
        }

        if (hudList.any { it.id == id }) {
            setStatus(
                "HUD с ID '$id' уже существует.",
                true
            )
            return
        }

        val created = HudDefinition.create(
            id = id,
            title = title.ifBlank { id }
        )

        definition = created
        selectedHudId = id

        selectedElementId =
            created.elements.firstOrNull()?.id

        isNew = true
        hudGroups = emptyList()
        selectedGroupId = null
        hasChanges = true

        showCreateDialog = false

        newHudId = ""
        newHudTitle = ""

        previewRevision++

        setStatus(
            "Создан новый HUD. Настрой его и нажми «Сохранить»."
        )
    }

    // =====================================================
    // SAVE HUD
    // =====================================================

    fun saveHud() {
        val current = definition ?: return

        try {
            val issues = current.validationIssues()

            if (issues.isNotEmpty()) {
                setStatus(
                    issues.joinToString(" "),
                    true
                )
                return
            }

            val saved = store.save(current)

            hudList = store.list()
            definition = saved
            selectedHudId = saved.id

            if (
                selectedElementId !in
                saved.elements.map { it.id }
            ) {
                selectedElementId =
                    saved.elements.firstOrNull()?.id
            }

            isNew = false
            hasChanges = false

            val groupLoadError = loadGroupsForHud(saved)

            previewRevision++

            if (groupLoadError != null) {
                setStatus(
                    "HUD сохранён, но группы загрузить не удалось: $groupLoadError",
                    true
                )
            } else {
                setStatus("HUD сохранён: hud/${saved.id}.json")
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения HUD: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // DELETE HUD
    // =====================================================

    fun deleteHud() {
        val current = definition ?: return

        try {
            if (isNew) {
                reloadData(null)

                setStatus(
                    "Создание HUD отменено."
                )
            } else {
                val deleted = store.delete(current)

                if (!deleted) {
                    setStatus(
                        "Не удалось удалить HUD.",
                        true
                    )
                } else {
                    var groupDeleteError: String? = null

                    try {
                        groupStore.delete(
                            projectRoot,
                            current.id
                        )
                    } catch (error: Exception) {
                        groupDeleteError = error.message
                    }

                    reloadData(null)

                    if (groupDeleteError == null) {
                        setStatus(
                            "HUD '${current.id}' удалён."
                        )
                    } else {
                        setStatus(
                            "HUD удалён, но метаданные групп не удалось удалить: $groupDeleteError",
                            true
                        )
                    }
                }
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка удаления HUD: ${error.message}",
                true
            )
        }

        showDeleteDialog = false
    }

    // =====================================================
    // CREATE GROUP DIALOG
    // =====================================================

    if (showCreateGroupDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateGroupDialog = false
            },
            title = {
                Text("Новая группа HUD")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Text(
                        "В группу будет добавлен выбранный элемент. " +
                                "Остальные элементы можно будет добавить после создания.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )

                    OutlinedTextField(
                        value = groupNameDraft,
                        onValueChange = {
                            groupNameDraft = it
                        },
                        label = {
                            Text("Название группы")
                        },
                        placeholder = {
                            Text("Основная панель")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createHudGroup
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateGroupDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // RENAME GROUP DIALOG
    // =====================================================

    if (showRenameGroupDialog) {
        AlertDialog(
            onDismissRequest = {
                showRenameGroupDialog = false
            },
            title = {
                Text("Переименовать группу")
            },
            text = {
                OutlinedTextField(
                    value = groupNameDraft,
                    onValueChange = {
                        groupNameDraft = it
                    },
                    label = {
                        Text("Название группы")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::renameHudGroup
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRenameGroupDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // ELEMENT ID GENERATOR
    // =====================================================

    fun nextElementId(
        current: HudDefinition
    ): String {
        var index = 1

        while (
            current.elements.any {
                it.id == "element_$index"
            }
        ) {
            index++
        }

        return "element_$index"
    }

    // =====================================================
    // ADD ELEMENT
    // =====================================================

    fun addElement(
        type: HudElementType
    ) {
        val current = definition ?: return

        if (
            current.elements.size >=
            HudDefinition.MAX_ELEMENTS
        ) {
            setStatus(
                "Достигнут лимит элементов HUD.",
                true
            )
            return
        }

        val id = nextElementId(current)

        val element = when (type) {
            HudElementType.RECT -> HudElement(
                id = id,
                type = HudElementType.RECT,
                x = 20f,
                y = 20f,
                w = 100f,
                h = 50f,
                color = 0xCC302040.toInt()
            )

            HudElementType.TEXT -> HudElement(
                id = id,
                type = HudElementType.TEXT,
                x = 20f,
                y = 80f,
                w = 180f,
                h = 30f,
                text = "Новый текст",
                color = 0xFFFFFFFF.toInt(),
                fontSize = 14f
            )

            HudElementType.IMAGE -> HudElement(
                id = id,
                type = HudElementType.IMAGE,
                x = 20f,
                y = 125f,
                w = 48f,
                h = 48f,
                imagePath = "textures/image.png"
            )
        }

        definition = current.copy(
            elements = current.elements + element
        )

        selectedElementId = element.id
        hasChanges = true

        setStatus(
            "Добавлен элемент: ${element.id}"
        )
    }

    // =====================================================
    // UPDATE SELECTED ELEMENT
    // =====================================================

    fun updateSelectedElement(
        transform: (HudElement) -> HudElement
    ) {
        val current = definition ?: return
        val id = selectedElementId ?: return

        val selected = current.elements.firstOrNull {
            it.id == id
        } ?: return

        val updated = transform(selected)

        val updatedGroups = try {
            if (
                updated.id != id &&
                hudGroups.any { id in it.elementIds }
            ) {
                HudGroupEditor.replaceElementId(
                    hudGroups,
                    id,
                    updated.id
                )
            } else {
                hudGroups
            }
        } catch (error: Exception) {
            setStatus(
                "Не удалось обновить членство элемента в группе: ${error.message}",
                true
            )
            return
        }

        definition = current.copy(
            elements = current.elements.map { element ->
                if (element.id == id) {
                    updated
                } else {
                    element
                }
            }
        )

        if (updated.id != id) {
            selectedElementId = updated.id
        }

        if (updatedGroups != hudGroups) {
            persistGroupChanges(
                updatedGroups,
                "ID элемента обновлён в группе."
            )
        }

        hasChanges = true
    }

    // =====================================================
    // MOVE ELEMENT
    // =====================================================

    fun moveElement(
        id: String,
        x: Float,
        y: Float
    ) {
        if (!x.isFinite() || !y.isFinite()) {
            return
        }

        val current = definition ?: return

        val element = current.elements.firstOrNull {
            it.id == id
        } ?: return

        val safeX = x.coerceIn(
            -HudDefinition.MAX_POSITION,
            HudDefinition.MAX_POSITION
        )

        val safeY = y.coerceIn(
            -HudDefinition.MAX_POSITION,
            HudDefinition.MAX_POSITION
        )

        val moved = element.copy(
            x = safeX,
            y = safeY
        )

        val positioned = if (snapToGrid) {
            HudElementLayoutEditor.snapPosition(
                element = moved,
                gridSize = gridSize.coerceIn(
                    HudElementLayoutEditor.MIN_GRID_SIZE,
                    HudElementLayoutEditor.MAX_GRID_SIZE
                )
            )
        } else {
            moved
        }

        definition = current.copy(
            elements = current.elements.map { item ->
                if (item.id == id) positioned else item
            }
        )

        hasChanges = true
    }

    // =====================================================
    // DUPLICATE SELECTED ELEMENT
    // =====================================================

    fun duplicateSelectedElement() {
        val current = definition ?: return
        val id = selectedElementId ?: return

        if (current.elements.size >= HudDefinition.MAX_ELEMENTS) {
            setStatus(
                "Достигнут максимальный размер списка элементов HUD.",
                true
            )
            return
        }

        try {
            val result = HudElementLayoutEditor.duplicate(
                definition = current,
                elementId = id
            )

            definition = result.definition

            selectedElementId =
                result.duplicatedElement.id

            alignmentReferenceId = id
            hasChanges = true

            setStatus(
                "Создана копия элемента: ${result.duplicatedElement.id}"
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось дублировать элемент: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // ALIGN SELECTED ELEMENT
    // =====================================================

    fun alignSelectedElement(
        alignment: HudElementAlignment
    ) {
        val current = definition ?: return
        val selectedId = selectedElementId ?: return

        val selected = current.elements.firstOrNull {
            it.id == selectedId
        } ?: return

        val references = current.elements.filter {
            it.id != selectedId
        }

        val reference = references.firstOrNull {
            it.id == alignmentReferenceId
        } ?: references.firstOrNull()

        if (reference == null) {
            setStatus(
                "Для выравнивания добавь ещё один элемент.",
                true
            )
            return
        }

        try {
            val aligned = HudElementLayoutEditor.align(
                element = selected,
                reference = reference,
                alignment = alignment
            )

            definition = current.copy(
                elements = current.elements.map { element ->
                    if (element.id == selectedId) {
                        aligned
                    } else {
                        element
                    }
                }
            )

            hasChanges = true

            setStatus(
                "Элемент выровнен относительно '${reference.id}'."
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка выравнивания: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // MOVE SELECTED LAYER
    // =====================================================

    fun moveSelectedLayer(
        action: HudLayerAction
    ) {
        val current = definition ?: return
        val id = selectedElementId ?: return

        try {
            val updated = HudLayerEditor.move(
                definition = current,
                elementId = id,
                action = action
            )

            if (updated === current) {
                setStatus(
                    when (action) {
                        HudLayerAction.BRING_TO_FRONT ->
                            "Элемент уже находится на переднем плане."

                        HudLayerAction.MOVE_FORWARD ->
                            "Элемент уже находится на переднем плане."

                        HudLayerAction.MOVE_BACKWARD ->
                            "Элемент уже находится на заднем плане."

                        HudLayerAction.SEND_TO_BACK ->
                            "Элемент уже находится на заднем плане."
                    }
                )
                return
            }

            definition = updated
            hasChanges = true

            setStatus(
                when (action) {
                    HudLayerAction.BRING_TO_FRONT ->
                        "Элемент перемещён на передний план."

                    HudLayerAction.MOVE_FORWARD ->
                        "Элемент поднят на один слой."

                    HudLayerAction.MOVE_BACKWARD ->
                        "Элемент опущен на один слой."

                    HudLayerAction.SEND_TO_BACK ->
                        "Элемент перемещён на задний план."
                }
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка изменения слоя: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // REMOVE SELECTED ELEMENT
    // =====================================================

    fun removeSelectedElement() {
        val current = definition ?: return
        val id = selectedElementId ?: return

        val remaining = current.elements.filterNot {
            it.id == id
        }

        if (remaining.size == current.elements.size) {
            return
        }

        definition = current.copy(
            elements = remaining
        )

        selectedElementId =
            remaining.firstOrNull()?.id

        hasChanges = true

        val updatedGroups = HudGroupEditor.removeElement(
            hudGroups,
            id
        )

        if (updatedGroups != hudGroups) {
            persistGroupChanges(
                updatedGroups,
                "Элемент удалён из HUD и его групп."
            )
        }
    }

    // =====================================================
    // IMPORT PNG IMAGE
    // =====================================================

    fun importSelectedImage() {
        val selected = definition
            ?.elements
            ?.firstOrNull {
                it.id == selectedElementId
            }

        if (
            selected == null ||
            selected.type != HudElementType.IMAGE
        ) {
            setStatus(
                "Сначала выбери элемент изображения.",
                true
            )
            return
        }

        val chooser = JFileChooser().apply {
            dialogTitle = "Выбери PNG-текстуру для HUD"
            fileSelectionMode = JFileChooser.FILES_ONLY
            isAcceptAllFileFilterUsed = false

            addChoosableFileFilter(
                FileNameExtensionFilter(
                    "Изображения PNG (*.png)",
                    "png"
                )
            )
        }

        if (
            chooser.showOpenDialog(null) !=
            JFileChooser.APPROVE_OPTION
        ) {
            return
        }

        val source = chooser.selectedFile ?: return

        try {
            val imported = HudImageImportService(
                projectRoot
            ).importPng(source)

            updateSelectedElement { element ->
                element.copy(
                    imagePath = imported.relativePath
                )
            }

            previewRevision++

            setStatus(
                "PNG импортирован: ${imported.relativePath} " +
                        "(${imported.width} × ${imported.height})."
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка импорта PNG: ${error.message}",
                true
            )
        }
    }

    // =====================================================
    // DERIVED STATE
    // =====================================================

    val current = definition

    val selectedElement = current?.elements?.firstOrNull {
        it.id == selectedElementId
    }

    val alignmentReferences = current?.elements
        ?.filter {
            it.id != selectedElementId
        }
        .orEmpty()

    val alignmentReference = alignmentReferences.firstOrNull {
        it.id == alignmentReferenceId
    } ?: alignmentReferences.firstOrNull()

    val validationIssues =
        current?.validationIssues().orEmpty()

    // =====================================================
    // MAIN LAYOUT
    // =====================================================

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {

            // =================================================
            // LEFT PANEL: HUD LIST
            // =================================================

            Column(
                modifier = Modifier
                    .width(220.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Surface)
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "HUD",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Button(
                    onClick = {
                        showCreateDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Создать HUD")
                }

                OutlinedButton(
                    onClick = {
                        reloadData()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Обновить список")
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Определения",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium
                )

                if (hudList.isEmpty()) {
                    Text(
                        "В проекте пока нет HUD.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    hudList.forEach { item ->
                        val active =
                            item.id == selectedHudId

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (active) {
                                        StudioColors.AccentSoft
                                    } else {
                                        StudioColors.SurfaceAlt
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (active) {
                                        StudioColors.Accent
                                    } else {
                                        StudioColors.Border
                                    },
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    chooseHud(item)
                                }
                                .padding(9.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                item.title,
                                color = if (active) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )

                            Text(
                                item.id,
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            Text(
                                "${item.elements.size} элементов",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Файл: ${
                        current?.let {
                            "hud/${it.id}.json"
                        } ?: "не выбран"
                    }",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            // =================================================
            // CENTER PANEL: PREVIEW
            // =================================================

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Surface)
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Предпросмотр",
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            "Экран 640 × 360 · выбери или перетащи элемент",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    if (selectedElement?.type == HudElementType.IMAGE) {
                        OutlinedButton(
                            onClick = ::importSelectedImage
                        ) {
                            Text("Импорт PNG")
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    Text(
                        current?.anchor?.displayName()
                            ?: "HUD не выбран",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                // ELEMENT TOOLBAR

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            addElement(HudElementType.RECT)
                        },
                        enabled = current != null &&
                                current.elements.size <
                                HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Прямоугольник")
                    }

                    OutlinedButton(
                        onClick = {
                            addElement(HudElementType.TEXT)
                        },
                        enabled = current != null &&
                                current.elements.size <
                                HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Текст")
                    }

                    OutlinedButton(
                        onClick = {
                            addElement(HudElementType.IMAGE)
                        },
                        enabled = current != null &&
                                current.elements.size <
                                HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Изображение")
                    }

                    OutlinedButton(
                        onClick = ::duplicateSelectedElement,
                        enabled = selectedElement != null &&
                                current != null &&
                                current.elements.size < HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("Дублировать")
                    }

                    Spacer(Modifier.weight(1f))

                    OutlinedButton(
                        onClick = ::removeSelectedElement,
                        enabled = selectedElement != null
                    ) {
                        Text(
                            "Удалить",
                            color = StudioColors.Error
                        )
                    }
                }

                // CANVAS

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(StudioColors.PanelRaised)
                        .border(
                            1.dp,
                            StudioColors.Border,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp)
                ) {
                    if (current == null) {
                        Text(
                            "Создай HUD или выбери существующий.",
                            color = StudioColors.TextMuted,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        HudCanvasPreview(
                            projectRoot = projectRoot,
                            definition = current,
                            imageRevision = previewRevision,
                            selectedElementId = selectedElementId,
                            onSelectElement = { id ->
                                selectedElementId = id
                            },
                            onMoveElement = ::moveElement,
                            showSnapGrid = snapToGrid,
                            snapGridSize = gridSize
                        )
                    }
                }

                // PREVIEW FOOTER

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        selectedElement?.let {
                            "Выбран: ${it.id} · ${it.type.displayName()}"
                        } ?: "Элемент не выбран",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Spacer(Modifier.weight(1f))

                    if (hasChanges) {
                        Text(
                            "Есть несохранённые изменения",
                            color = StudioColors.Warning,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            // =================================================
            // RIGHT PANEL: INSPECTOR
            // =================================================

            Column(
                modifier = Modifier
                    .width(310.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioColors.Surface)
                    .border(
                        1.dp,
                        StudioColors.Border,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    "Инспектор",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                if (current == null) {
                    Text(
                        "Выбери HUD, чтобы редактировать его параметры.",
                        color = StudioColors.TextMuted
                    )
                } else {

                    // PANEL

                    HudPanelInspector(
                        definition = current,
                        onChange = ::updateDefinition
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // SHOW ANIMATION

                    HudAnimationInspector(
                        title = "Анимация появления",
                        animation = current.showAnim,
                        onChange = { animation ->
                            updateDefinition {
                                it.copy(
                                    showAnim = animation
                                )
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // HIDE ANIMATION

                    HudAnimationInspector(
                        title = "Анимация скрытия",
                        animation = current.hideAnim,
                        onChange = { animation ->
                            updateDefinition {
                                it.copy(
                                    hideAnim = animation
                                )
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // ELEMENT

                    HudElementInspector(
                        element = selectedElement,
                        onChange = { updated ->
                            updateSelectedElement {
                                updated
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // ELEMENT LAYOUT

                    HudLayoutInspector(
                        selectedElement = selectedElement,
                        referenceElements = alignmentReferences,
                        selectedReferenceId = alignmentReference?.id,
                        snapToGrid = snapToGrid,
                        gridSize = gridSize,
                        onSnapToGridChange = { enabled ->
                            snapToGrid = enabled
                        },
                        onGridSizeChange = { value ->
                            gridSize = value.coerceIn(
                                HudElementLayoutEditor.MIN_GRID_SIZE,
                                HudElementLayoutEditor.MAX_GRID_SIZE
                            )
                        },
                        onReferenceChange = { id ->
                            alignmentReferenceId = id
                        },
                        onAlign = ::alignSelectedElement
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // LAYER EDITOR

                    HudLayerInspector(
                        definition = current,
                        selectedElementId = selectedElementId,
                        onSelectElement = { id ->
                            selectedElementId = id
                        },
                        onMoveLayer = ::moveSelectedLayer
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // GROUP EDITOR

                    HudGroupInspector(
                        groups = hudGroups,
                        elements = current.elements,
                        selectedGroupId = selectedGroupId,
                        selectedElementId = selectedElementId,
                        canEdit = !isNew,
                        onSelectGroup = { groupId ->
                            selectedGroupId = groupId

                            val group = hudGroups.firstOrNull {
                                it.id == groupId
                            }

                            val firstMember =
                                group?.elementIds?.firstOrNull()

                            if (
                                firstMember != null &&
                                current.elements.any {
                                    it.id == firstMember
                                }
                            ) {
                                selectedElementId = firstMember
                            }
                        },
                        onCreateGroup = {
                            groupNameDraft = ""
                            showCreateGroupDialog = true
                        },
                        onRenameGroup = ::openRenameGroupDialog,
                        onDeleteGroup = ::deleteSelectedHudGroup,
                        onToggleMember = ::toggleHudGroupMember
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    HudGroupTransformInspector(
                        groups = hudGroups,
                        elements = current.elements,
                        selectedGroupId = selectedGroupId,
                        canEdit = !isNew,
                        moveX = groupMoveX,
                        moveY = groupMoveY,
                        alignmentTargetKey = groupAlignmentTargetKey,
                        onMoveXChange = { value ->
                            groupMoveX = value
                        },
                        onMoveYChange = { value ->
                            groupMoveY = value
                        },
                        onMove = ::moveSelectedHudGroup,
                        onAlignmentTargetChange = { key ->
                            groupAlignmentTargetKey = key
                        },
                        onAlign = ::alignSelectedHudGroup,
                        onScale = ::scaleSelectedHudGroup
                    )

                    // VALIDATION

                    Text(
                        "Проверка данных",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (validationIssues.isEmpty()) {
                        Text(
                            "Ошибок нет.",
                            color = StudioColors.Success,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        validationIssues.forEach { issue ->
                            Text(
                                "• $issue",
                                color = StudioColors.Error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    // SAVE / DELETE

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Button(
                            onClick = ::saveHud,
                            modifier = Modifier.weight(1f),
                            enabled = hasChanges || isNew
                        ) {
                            Text("Сохранить")
                        }

                        OutlinedButton(
                            onClick = {
                                showDeleteDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                if (isNew) {
                                    "Отменить"
                                } else {
                                    "Удалить"
                                },
                                color = StudioColors.Error
                            )
                        }
                    }
                }
            }
        }

        // =================================================
        // STATUS BAR
        // =================================================

        Text(
            status,
            color = if (statusIsError) {
                StudioColors.Error
            } else {
                StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(StudioColors.Surface)
                .padding(
                    horizontal = 10.dp,
                    vertical = 7.dp
                )
        )
    }

    // =====================================================
    // CREATE HUD DIALOG
    // =====================================================

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
            },
            title = {
                Text("Новый HUD")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newHudId,
                        onValueChange = { value ->
                            newHudId = value.lowercase(Locale.ROOT)
                        },
                        label = {
                            Text("ID HUD")
                        },
                        placeholder = {
                            Text("player_status")
                        },
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = newHudTitle,
                        onValueChange = { value ->
                            newHudTitle = value
                        },
                        label = {
                            Text("Название")
                        },
                        singleLine = true
                    )

                    Text(
                        "Разрешены строчные латинские буквы, цифры, дефис и подчёркивание.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createHud
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreateDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // DELETE HUD DIALOG
    // =====================================================

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            title = {
                Text(
                    if (isNew) {
                        "Отменить создание HUD?"
                    } else {
                        "Удалить HUD?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "Файл HUD будет удалён из папки hud текущего проекта."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteHud
                ) {
                    Text("Подтвердить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }
}

// =========================================================
// PANEL INSPECTOR
// =========================================================

@Composable
private fun HudPanelInspector(
    definition: HudDefinition,
    onChange: ((HudDefinition) -> HudDefinition) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Панель",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        HudTextField(
            label = "Название",
            value = definition.title,
            onValueChange = { value ->
                onChange {
                    it.copy(title = value)
                }
            }
        )

        HudDropdown(
            label = "Привязка",
            value = definition.anchor,
            options = HudAnchor.entries,
            optionLabel = {
                it.displayName()
            },
            onSelected = { anchor ->
                onChange {
                    it.copy(anchor = anchor)
                }
            }
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudFloatField(
                label = "Ширина",
                value = definition.width,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange {
                        it.copy(width = value)
                    }
                }
            )

            HudFloatField(
                label = "Высота",
                value = definition.height,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange {
                        it.copy(height = value)
                    }
                }
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudFloatField(
                label = "Смещение X",
                value = definition.offsetX,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange {
                        it.copy(offsetX = value)
                    }
                }
            )

            HudFloatField(
                label = "Смещение Y",
                value = definition.offsetY,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange {
                        it.copy(offsetY = value)
                    }
                }
            )
        }

        HudColorField(
            label = "Фон ARGB",
            value = definition.background,
            onValueChange = { color ->
                onChange {
                    it.copy(background = color)
                }
            }
        )

        Text(
            "Цвет указывается в формате #AARRGGBB.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

// =========================================================
// ELEMENT INSPECTOR
// =========================================================

@Composable
private fun HudElementInspector(
    element: HudElement?,
    onChange: (HudElement) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Элемент",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        if (element == null) {
            Text(
                "Выбери элемент на предпросмотре или добавь новый.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            return
        }

        HudTextField(
            label = "ID элемента",
            value = element.id,
            onValueChange = { value ->
                onChange(
                    element.copy(
                        id = value.lowercase(Locale.ROOT)
                    )
                )
            }
        )

        HudDropdown(
            label = "Тип",
            value = element.type,
            options = HudElementType.entries,
            optionLabel = {
                it.displayName()
            },
            onSelected = { type ->
                val updated = when (type) {
                    HudElementType.IMAGE -> element.copy(
                        type = type,
                        imagePath = element.imagePath.ifBlank {
                            "textures/image.png"
                        },
                        w = element.w.coerceAtLeast(1f),
                        h = element.h.coerceAtLeast(1f)
                    )

                    HudElementType.RECT -> element.copy(
                        type = type,
                        w = element.w.coerceAtLeast(1f),
                        h = element.h.coerceAtLeast(1f)
                    )

                    HudElementType.TEXT -> element.copy(
                        type = type
                    )
                }

                onChange(updated)
            }
        )

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = element.visible,
                onCheckedChange = { visible ->
                    onChange(
                        element.copy(
                            visible = visible
                        )
                    )
                }
            )

            Text(
                "Видимый элемент",
                color = StudioColors.Text,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudFloatField(
                label = "X",
                value = element.x,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        element.copy(x = value)
                    )
                }
            )

            HudFloatField(
                label = "Y",
                value = element.y,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        element.copy(y = value)
                    )
                }
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudFloatField(
                label = "Ширина",
                value = element.w,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        element.copy(w = value)
                    )
                }
            )

            HudFloatField(
                label = "Высота",
                value = element.h,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        element.copy(h = value)
                    )
                }
            )
        }

        if (element.type != HudElementType.IMAGE) {
            HudColorField(
                label = "Цвет ARGB",
                value = element.color,
                onValueChange = { color ->
                    onChange(
                        element.copy(color = color)
                    )
                }
            )
        }

        when (element.type) {
            HudElementType.RECT -> {
                Text(
                    "Прямоугольник отображается как цветная область.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            HudElementType.TEXT -> {
                HudTextField(
                    label = "Текст",
                    value = element.text,
                    minLines = 3,
                    onValueChange = { value ->
                        onChange(
                            element.copy(text = value)
                        )
                    }
                )

                HudFloatField(
                    label = "Размер шрифта",
                    value = element.fontSize,
                    onValueChange = { value ->
                        onChange(
                            element.copy(fontSize = value)
                        )
                    }
                )
            }

            HudElementType.IMAGE -> {
                HudTextField(
                    label = "Путь изображения",
                    value = element.imagePath,
                    onValueChange = { value ->
                        onChange(
                            element.copy(imagePath = value)
                        )
                    }
                )

                Text(
                    "Относительный путь к PNG внутри проекта. Например: textures/logo.png",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

// =========================================================
// LAYOUT INSPECTOR
// =========================================================

@Composable
private fun HudLayoutInspector(
    selectedElement: HudElement?,
    referenceElements: List<HudElement>,
    selectedReferenceId: String?,
    snapToGrid: Boolean,
    gridSize: Int,
    onSnapToGridChange: (Boolean) -> Unit,
    onGridSizeChange: (Int) -> Unit,
    onReferenceChange: (String) -> Unit,
    onAlign: (HudElementAlignment) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Расположение",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        if (selectedElement == null) {
            Text(
                "Выбери элемент для настройки расположения.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            return
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = snapToGrid,
                onCheckedChange = onSnapToGridChange
            )

            Text(
                "Привязка к сетке",
                color = StudioColors.Text,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (snapToGrid) {
            HudIntField(
                label = "Шаг сетки",
                value = gridSize,
                onValueChange = onGridSizeChange
            )

            Text(
                "Перетаскивание будет округлять координаты " +
                        "до ближайшего шага сетки.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Text(
            "Выравнивание относительно",
            color = StudioColors.Text,
            style = MaterialTheme.typography.labelMedium
        )

        if (referenceElements.isEmpty()) {
            Text(
                "Добавь второй элемент, чтобы использовать выравнивание.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            return
        }

        val referenceId = referenceElements
            .firstOrNull {
                it.id == selectedReferenceId
            }
            ?.id
            ?: referenceElements.first().id

        HudDropdown(
            label = "Опорный элемент",
            value = referenceId,
            options = referenceElements.map {
                it.id
            },
            optionLabel = { id ->
                val item = referenceElements.firstOrNull {
                    it.id == id
                }

                if (item != null) {
                    "${item.id} (${item.type.displayName()})"
                } else {
                    id
                }
            },
            onSelected = onReferenceChange
        )

        Text(
            "Горизонтальное выравнивание",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.LEFT)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Лево")
            }

            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.CENTER_X)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Центр")
            }

            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.RIGHT)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Право")
            }
        }

        Text(
            "Вертикальное выравнивание",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.TOP)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Верх")
            }

            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.CENTER_Y)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Центр")
            }

            OutlinedButton(
                onClick = {
                    onAlign(HudElementAlignment.BOTTOM)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Низ")
            }
        }

        Text(
            "Выравнивание изменяет только координату выбранной оси. " +
                    "Размер элемента сохраняется.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

// =========================================================
// HUD LAYER INSPECTOR
// =========================================================

@Composable
private fun HudLayerInspector(
    definition: HudDefinition,
    selectedElementId: String?,
    onSelectElement: (String) -> Unit,
    onMoveLayer: (HudLayerAction) -> Unit
) {
    val selectedIndex = definition.elements.indexOfFirst {
        it.id == selectedElementId
    }

    val canMoveForward =
        selectedIndex >= 0 &&
                selectedIndex < definition.elements.lastIndex

    val canMoveBackward =
        selectedIndex > 0

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Слои HUD",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            "Верхний элемент списка отображается поверх остальных.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )

        if (definition.elements.isEmpty()) {
            Text(
                "Элементов пока нет.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            return
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            definition.elements
                .asReversed()
                .forEachIndexed { displayIndex, element ->

                    val isSelected =
                        element.id == selectedElementId

                    val layerLabel = when (displayIndex) {
                        0 -> "ПЕРЕДНИЙ"
                        definition.elements.lastIndex -> "ЗАДНИЙ"
                        else -> "СЛОЙ ${definition.elements.size - displayIndex}"
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (isSelected) {
                                    StudioColors.AccentSoft
                                } else {
                                    StudioColors.SurfaceAlt
                                }
                            )
                            .border(
                                1.dp,
                                if (isSelected) {
                                    StudioColors.Accent
                                } else {
                                    StudioColors.Border
                                },
                                RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                onSelectElement(element.id)
                            }
                            .padding(
                                horizontal = 9.dp,
                                vertical = 7.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                element.id,
                                color = if (isSelected) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )

                            Text(
                                "${element.type.displayName()} · $layerLabel",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Text(
                            if (element.visible) "ВИДИМ" else "СКРЫТ",
                            color = if (element.visible) {
                                StudioColors.Success
                            } else {
                                StudioColors.TextMuted
                            },
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Text(
            "Порядок выбранного элемента",
            color = StudioColors.Text,
            style = MaterialTheme.typography.labelMedium
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onMoveLayer(HudLayerAction.BRING_TO_FRONT)
                },
                enabled = canMoveForward,
                modifier = Modifier.weight(1f)
            ) {
                Text("На передний")
            }

            OutlinedButton(
                onClick = {
                    onMoveLayer(HudLayerAction.SEND_TO_BACK)
                },
                enabled = canMoveBackward,
                modifier = Modifier.weight(1f)
            ) {
                Text("На задний")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedButton(
                onClick = {
                    onMoveLayer(HudLayerAction.MOVE_FORWARD)
                },
                enabled = canMoveForward,
                modifier = Modifier.weight(1f)
            ) {
                Text("Выше")
            }

            OutlinedButton(
                onClick = {
                    onMoveLayer(HudLayerAction.MOVE_BACKWARD)
                },
                enabled = canMoveBackward,
                modifier = Modifier.weight(1f)
            ) {
                Text("Ниже")
            }
        }
    }
}

// =========================================================
// ANIMATION INSPECTOR
// =========================================================

@Composable
private fun HudAnimationInspector(
    title: String,
    animation: HudAnimation,
    onChange: (HudAnimation) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        HudTextField(
            label = "ID анимации",
            value = animation.id,
            onValueChange = { value ->
                onChange(
                    animation.copy(
                        id = value.lowercase(Locale.ROOT)
                    )
                )
            }
        )

        HudDropdown(
            label = "Тип анимации",
            value = animation.type,
            options = listOf(
                "fade",
                "slide",
                "scale"
            ),
            optionLabel = { type ->
                when (type) {
                    "fade" -> "Плавное появление"
                    "slide" -> "Сглаженное движение"
                    "scale" -> "Масштабирование"
                    else -> type
                }
            },
            onSelected = { type ->
                onChange(
                    animation.copy(type = type)
                )
            }
        )

        HudIntField(
            label = "Длительность, мс",
            value = animation.durationMs,
            onValueChange = { duration ->
                onChange(
                    animation.copy(
                        durationMs = duration
                    )
                )
            }
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            HudFloatField(
                label = "От",
                value = animation.from,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        animation.copy(from = value)
                    )
                }
            )

            HudFloatField(
                label = "До",
                value = animation.to,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(
                        animation.copy(to = value)
                    )
                }
            )
        }
    }
}

// =========================================================
// FORM COMPONENTS
// =========================================================

@Composable
private fun HudTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(label)
        },
        singleLine = minLines == 1,
        minLines = minLines,
        maxLines = if (minLines == 1) 1 else 6
    )
}

@Composable
private fun HudFloatField(
    label: String,
    value: Float,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    OutlinedTextField(
        value = formatHudFloat(value),
        onValueChange = { raw ->
            raw.toFloatOrNull()?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true
    )
}

@Composable
private fun HudIntField(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { raw ->
            raw.toIntOrNull()?.let(onValueChange)
        },
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(label)
        },
        singleLine = true
    )
}

@Composable
private fun HudColorField(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    var draft by remember(value) {
        mutableStateOf(formatHudColor(value))
    }

    OutlinedTextField(
        value = draft,
        onValueChange = { raw ->
            draft = raw

            parseHudColor(raw)?.let(onValueChange)
        },
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(label)
        },
        singleLine = true
    )
}

@Composable
private fun <T> HudDropdown(
    label: String,
    value: T,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelected: (T) -> Unit
) {
    var expanded by remember {
        mutableStateOf(false)
    }

    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedButton(
            onClick = {
                expanded = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label,
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium
                )

                Spacer(Modifier.weight(1f))

                Text(
                    optionLabel(value),
                    color = StudioColors.Text
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(optionLabel(option))
                    },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    }
                )
            }
        }
    }
}

// =========================================================
// HELPERS
// =========================================================

private fun formatHudFloat(
    value: Float
): String {
    if (
        value.isFinite() &&
        value == value.toInt().toFloat()
    ) {
        return value.toInt().toString()
    }

    return value.toString()
}

private fun formatHudColor(
    value: Int
): String {
    return String.format(
        Locale.ROOT,
        "#%08X",
        value
    )
}

private fun parseHudColor(
    value: String
): Int? {
    val raw = value.trim()
        .removePrefix("#")
        .removePrefix("0x")
        .removePrefix("0X")

    val parsed = raw.toLongOrNull(16)
        ?: return null

    return when (raw.length) {
        6 -> (0xFF000000L or parsed).toInt()
        8 -> parsed.toInt()
        else -> null
    }
}

private fun HudAnchor.displayName(): String =
    when (this) {
        HudAnchor.TOP_LEFT -> "Сверху слева"
        HudAnchor.TOP_CENTER -> "Сверху по центру"
        HudAnchor.TOP_RIGHT -> "Сверху справа"

        HudAnchor.CENTER_LEFT -> "По центру слева"
        HudAnchor.CENTER -> "По центру"
        HudAnchor.CENTER_RIGHT -> "По центру справа"

        HudAnchor.BOTTOM_LEFT -> "Снизу слева"
        HudAnchor.BOTTOM_CENTER -> "Снизу по центру"
        HudAnchor.BOTTOM_RIGHT -> "Снизу справа"
    }

private fun HudElementType.displayName(): String =
    when (this) {
        HudElementType.RECT -> "Прямоугольник"
        HudElementType.TEXT -> "Текст"
        HudElementType.IMAGE -> "Изображение"
    }