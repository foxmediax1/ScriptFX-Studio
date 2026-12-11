
package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import net.foxmediax.app.cutscene.CutsceneDefinition
import net.foxmediax.app.cutscene.CutsceneStep
import net.foxmediax.app.cutscene.CutsceneStepKind
import net.foxmediax.app.cutscene.CutsceneStore
import net.foxmediax.app.cutscene.CutsceneTargetMode
import java.io.File
import java.util.Locale

@Composable
fun CutscenePane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        CutsceneStore(projectRoot)
    }

    var cutscenes by remember(projectRoot) {
        mutableStateOf(emptyList<CutsceneDefinition>())
    }

    var selectedCutsceneId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<CutsceneDefinition?>(null)
    }

    var selectedStepId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var isNew by remember(projectRoot) {
        mutableStateOf(false)
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор катсцен готов.")
    }

    var statusIsError by remember(projectRoot) {
        mutableStateOf(false)
    }

    var showCreateDialog by remember {
        mutableStateOf(false)
    }

    var showDeleteDialog by remember {
        mutableStateOf(false)
    }

    var newCutsceneId by remember {
        mutableStateOf("")
    }

    var newCutsceneTitle by remember {
        mutableStateOf("")
    }

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

    fun reloadData(
        preferredId: String? = selectedCutsceneId
    ) {
        try {
            cutscenes = store.list()

            val selected = cutscenes.firstOrNull {
                it.id == preferredId
            } ?: cutscenes.firstOrNull()

            definition = selected
            selectedCutsceneId = selected?.id
            selectedStepId = selected?.steps?.firstOrNull()?.id
            isNew = false

            setStatus(
                "Загружено катсцен: ${cutscenes.size}."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить катсцены: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData()
    }

    fun chooseCutscene(
        id: String
    ) {
        val selected = cutscenes.firstOrNull {
            it.id == id
        } ?: return

        definition = selected
        selectedCutsceneId = selected.id
        selectedStepId = selected.steps.firstOrNull()?.id
        isNew = false

        setStatus(
            "Выбрана катсцена: ${selected.title}"
        )
    }

    fun createCutscene() {
        val id = newCutsceneId.trim()
            .lowercase(Locale.ROOT)

        val title = newCutsceneTitle.trim()
            .ifBlank { id }

        if (!CutsceneDefinition.isValidId(id)) {
            setStatus(
                "Некорректный ID катсцены.",
                true
            )
            return
        }

        if (cutscenes.any { it.id == id }) {
            setStatus(
                "Катсцена с ID '$id' уже существует.",
                true
            )
            return
        }

        val created = CutsceneDefinition.create(
            id = id,
            title = title
        )

        definition = created
        selectedCutsceneId = id
        selectedStepId = null
        isNew = true

        showCreateDialog = false
        newCutsceneId = ""
        newCutsceneTitle = ""

        setStatus(
            "Создана новая катсцена. Добавь шаги и нажми «Сохранить»."
        )
    }

    fun updateDefinition(
        updated: CutsceneDefinition
    ) {
        definition = updated
    }

    fun updateStep(
        stepId: String,
        transform: (CutsceneStep) -> CutsceneStep
    ) {
        val current = definition ?: return
        val index = current.steps.indexOfFirst {
            it.id == stepId
        }

        if (index < 0) return

        val updatedSteps = current.steps.toMutableList()
        updatedSteps[index] = transform(updatedSteps[index])

        definition = current.copy(
            steps = updatedSteps
        )
    }

    fun addStep(
        kind: CutsceneStepKind
    ) {
        val current = definition ?: return

        if (current.steps.size >= CutsceneDefinition.MAX_STEPS) {
            setStatus(
                "Достигнут лимит шагов катсцены.",
                true
            )
            return
        }

        val prefix = kind.name.lowercase(Locale.ROOT)
        val usedIds = current.steps.map { it.id }.toSet()

        var index = current.steps.size + 1
        var id = "${prefix}_$index"

        while (id in usedIds) {
            index++
            id = "${prefix}_$index"
        }

        val step = CutsceneStep.create(
            id = id,
            kind = kind
        )

        definition = current.copy(
            steps = current.steps + step
        )

        selectedStepId = step.id

        setStatus(
            "Добавлен шаг: ${kind.displayName()}."
        )
    }

    fun moveStep(
        stepId: String,
        offset: Int
    ) {
        val current = definition ?: return
        val index = current.steps.indexOfFirst {
            it.id == stepId
        }

        if (index < 0) return

        val targetIndex = index + offset

        if (targetIndex !in current.steps.indices) {
            return
        }

        val updatedSteps = current.steps.toMutableList()
        val selected = updatedSteps[index]

        updatedSteps[index] = updatedSteps[targetIndex]
        updatedSteps[targetIndex] = selected

        definition = current.copy(
            steps = updatedSteps
        )

        selectedStepId = stepId
    }

    fun removeStep(
        stepId: String
    ) {
        val current = definition ?: return
        val index = current.steps.indexOfFirst {
            it.id == stepId
        }

        if (index < 0) return

        val updatedSteps = current.steps.toMutableList()
        updatedSteps.removeAt(index)

        definition = current.copy(
            steps = updatedSteps
        )

        selectedStepId = updatedSteps
            .getOrNull(index.coerceAtMost(updatedSteps.lastIndex))
            ?.id

        setStatus("Шаг удалён.")
    }

    fun saveCutscene() {
        val current = definition ?: return

        val issues = current.validationIssues()

        if (issues.isNotEmpty()) {
            setStatus(
                "Сохранение отменено: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            val file = store.save(current)

            cutscenes = store.list()
            selectedCutsceneId = current.id
            isNew = false

            setStatus(
                "Катсцена сохранена: ${file.name}. Runtime: scripts/cutscenes/cutscene_${current.id}.sfxs"
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения катсцены: ${error.message}",
                true
            )
        }
    }

    fun deleteCutscene() {
        val current = definition ?: return

        try {
            if (isNew) {
                reloadData()
                setStatus("Создание катсцены отменено.")
            } else {
                val deleted = store.delete(current.id)

                reloadData()

                if (deleted) {
                    setStatus(
                        "Катсцена '${current.id}' удалена."
                    )
                } else {
                    setStatus(
                        "Катсцена '${current.id}' уже отсутствует.",
                        true
                    )
                }
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка удаления катсцены: ${error.message}",
                true
            )
        }

        showDeleteDialog = false
    }

    val current = definition

    val currentStep = current?.steps?.firstOrNull {
        it.id == selectedStepId
    }

    val validationIssues = remember(definition) {
        definition?.validationIssues().orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CutsceneListPanel(
                cutscenes = cutscenes,
                selectedId = selectedCutsceneId,
                isNew = isNew,
                newDefinition = if (isNew) current else null,
                onCreate = {
                    newCutsceneId = ""
                    newCutsceneTitle = ""
                    showCreateDialog = true
                },
                onSelect = ::chooseCutscene,
                onReload = ::reloadData,
                modifier = Modifier
                    .width(230.dp)
                    .fillMaxHeight()
            )

            CutsceneSequencePanel(
                definition = current,
                selectedStepId = selectedStepId,
                onSelectStep = {
                    selectedStepId = it
                },
                onAddStep = ::addStep,
                onMoveStep = ::moveStep,
                onRemoveStep = ::removeStep,
                onSave = ::saveCutscene,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )

            CutsceneInspectorPanel(
                definition = current,
                selectedStep = currentStep,
                validationIssues = validationIssues,
                onDefinitionChange = ::updateDefinition,
                onStepChange = ::updateStep,
                onDelete = {
                    showDeleteDialog = true
                },
                isNew = isNew,
                modifier = Modifier
                    .width(330.dp)
                    .fillMaxHeight()
            )
        }

        Spacer(Modifier.height(8.dp))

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
                .background(
                    StudioColors.Surface,
                    RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
            },
            title = {
                Text("Новая катсцена")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newCutsceneId,
                        onValueChange = {
                            newCutsceneId = it.lowercase(Locale.ROOT)
                        },
                        label = {
                            Text("ID катсцены")
                        },
                        placeholder = {
                            Text("intro")
                        },
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = newCutsceneTitle,
                        onValueChange = {
                            newCutsceneTitle = it
                        },
                        label = {
                            Text("Название")
                        },
                        singleLine = true
                    )

                    Text(
                        "Для запуска в игре используется cutscene_play <ID>.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createCutscene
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

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            title = {
                Text(
                    if (isNew) {
                        "Отменить создание?"
                    } else {
                        "Удалить катсцену?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "Будут удалены описание Studio и созданный runtime-сценарий. Ручные изменения runtime-файла защищены."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteCutscene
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

@Composable
private fun CutsceneListPanel(
    cutscenes: List<CutsceneDefinition>,
    selectedId: String?,
    isNew: Boolean,
    newDefinition: CutsceneDefinition?,
    onCreate: () -> Unit,
    onSelect: (String) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(10.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Катсцены",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.weight(1f))

            TextButton(
                onClick = onCreate
            ) {
                Text("+ Создать")
            }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Spacer(Modifier.height(8.dp))

        if (cutscenes.isEmpty() && !isNew) {
            Text(
                "В проекте пока нет катсцен.",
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
            cutscenes.forEach { cutscene ->
                val selected =
                    cutscene.id == selectedId && !isNew

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (selected) {
                                StudioColors.AccentSoft
                            } else {
                                StudioColors.SurfaceAlt
                            },
                            RoundedCornerShape(7.dp)
                        )
                        .clickable {
                            onSelect(cutscene.id)
                        }
                        .padding(9.dp)
                ) {
                    Text(
                        cutscene.title,
                        color = if (selected) {
                            StudioColors.AccentHover
                        } else {
                            StudioColors.Text
                        },
                        style = MaterialTheme.typography.labelLarge
                    )

                    Text(
                        cutscene.id,
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Text(
                        "${cutscene.steps.size} шагов",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            if (isNew && newDefinition != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            StudioColors.AccentSoft,
                            RoundedCornerShape(7.dp)
                        )
                        .padding(9.dp)
                ) {
                    Text(
                        newDefinition.title,
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelLarge
                    )

                    Text(
                        "${newDefinition.id} · Новый",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        OutlinedButton(
            onClick = onReload,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Обновить список")
        }
    }
}

@Composable
private fun CutsceneSequencePanel(
    definition: CutsceneDefinition?,
    selectedStepId: String?,
    onSelectStep: (String) -> Unit,
    onAddStep: (CutsceneStepKind) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onRemoveStep: (String) -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    var addMenuExpanded by remember {
        mutableStateOf(false)
    }

    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(10.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Последовательность действий",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleMedium
            )

            Spacer(Modifier.weight(1f))

            Box {
                OutlinedButton(
                    enabled = definition != null &&
                            definition.steps.size < CutsceneDefinition.MAX_STEPS,
                    onClick = {
                        addMenuExpanded = true
                    }
                ) {
                    Text("+ Добавить шаг")
                }

                DropdownMenu(
                    expanded = addMenuExpanded,
                    onDismissRequest = {
                        addMenuExpanded = false
                    }
                ) {
                    CutsceneStepKind.values().forEach { kind ->
                        DropdownMenuItem(
                            text = {
                                Text(kind.displayName())
                            },
                            onClick = {
                                addMenuExpanded = false
                                onAddStep(kind)
                            }
                        )
                    }
                }
            }

            Button(
                enabled = definition != null,
                onClick = onSave
            ) {
                Text("Сохранить")
            }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Spacer(Modifier.height(8.dp))

        if (definition == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Создай катсцену или выбери существующую.",
                    color = StudioColors.TextMuted
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Runtime: cutscene_${definition.id}.sfxs",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Spacer(Modifier.weight(1f))

                Text(
                    "${definition.steps.size}/${CutsceneDefinition.MAX_STEPS}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (definition.steps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Добавь первый шаг через «Добавить шаг».",
                        color = StudioColors.TextMuted
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    definition.steps.forEachIndexed { index, step ->
                        val selected = step.id == selectedStepId

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) {
                                        StudioColors.AccentSoft
                                    } else {
                                        StudioColors.SurfaceAlt
                                    },
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    1.dp,
                                    if (selected) {
                                        StudioColors.Accent
                                    } else {
                                        StudioColors.BorderSoft
                                    },
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    onSelectStep(step.id)
                                }
                                .padding(
                                    horizontal = 8.dp,
                                    vertical = 7.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.width(24.dp)
                            )

                            Column(
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    step.kind.displayName(),
                                    color = if (selected) {
                                        StudioColors.AccentHover
                                    } else {
                                        StudioColors.Text
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )

                                Text(
                                    step.summary(),
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )

                                Text(
                                    step.id,
                                    color = StudioColors.TextDisabled,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            TextButton(
                                enabled = index > 0,
                                onClick = {
                                    onMoveStep(step.id, -1)
                                },
                                contentPadding = PaddingValues(
                                    horizontal = 5.dp
                                )
                            ) {
                                Text("↑")
                            }

                            TextButton(
                                enabled = index < definition.steps.lastIndex,
                                onClick = {
                                    onMoveStep(step.id, 1)
                                },
                                contentPadding = PaddingValues(
                                    horizontal = 5.dp
                                )
                            ) {
                                Text("↓")
                            }

                            TextButton(
                                onClick = {
                                    onRemoveStep(step.id)
                                },
                                contentPadding = PaddingValues(
                                    horizontal = 5.dp
                                )
                            ) {
                                Text(
                                    "×",
                                    color = StudioColors.Error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CutsceneInspectorPanel(
    definition: CutsceneDefinition?,
    selectedStep: CutsceneStep?,
    validationIssues: List<String>,
    onDefinitionChange: (CutsceneDefinition) -> Unit,
    onStepChange: (String, (CutsceneStep) -> CutsceneStep) -> Unit,
    onDelete: () -> Unit,
    isNew: Boolean,
    modifier: Modifier = Modifier
) {
    var targetMenuExpanded by remember {
        mutableStateOf(false)
    }

    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(10.dp)
            )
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

        if (definition == null) {
            Text(
                "Выбери или создай катсцену.",
                color = StudioColors.TextMuted
            )
        } else {
            OutlinedTextField(
                value = definition.id,
                onValueChange = {},
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("ID")
                },
                singleLine = true
            )

            OutlinedTextField(
                value = definition.title,
                onValueChange = { value ->
                    onDefinitionChange(
                        definition.copy(title = value)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Название")
                },
                singleLine = true
            )

            OutlinedTextField(
                value = definition.description,
                onValueChange = { value ->
                    onDefinitionChange(
                        definition.copy(description = value)
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Описание")
                },
                minLines = 2,
                maxLines = 4
            )

            Text(
                "Общие настройки",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )

            Box {
                OutlinedButton(
                    onClick = {
                        targetMenuExpanded = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        when (definition.targetMode) {
                            CutsceneTargetMode.PLAYER -> "Один игрок"
                            CutsceneTargetMode.ALL -> "Все игроки"
                        }
                    )
                }

                DropdownMenu(
                    expanded = targetMenuExpanded,
                    onDismissRequest = {
                        targetMenuExpanded = false
                    }
                ) {
                    CutsceneTargetMode.values().forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when (mode) {
                                        CutsceneTargetMode.PLAYER -> "Один игрок"
                                        CutsceneTargetMode.ALL -> "Все игроки"
                                    }
                                )
                            },
                            onClick = {
                                onDefinitionChange(
                                    definition.copy(targetMode = mode)
                                )
                                targetMenuExpanded = false
                            }
                        )
                    }
                }
            }

            CutsceneCheckRow(
                label = "Блокировать управление игроком",
                checked = definition.lockPlayer,
                onCheckedChange = { checked ->
                    onDefinitionChange(
                        definition.copy(lockPlayer = checked)
                    )
                }
            )

            CutsceneCheckRow(
                label = "Скрывать HUD",
                checked = definition.hideHud,
                onCheckedChange = { checked ->
                    onDefinitionChange(
                        definition.copy(hideHud = checked)
                    )
                }
            )

            CutsceneCheckRow(
                label = "Включить letterbox",
                checked = definition.letterboxEnabled,
                onCheckedChange = { checked ->
                    onDefinitionChange(
                        definition.copy(letterboxEnabled = checked)
                    )
                }
            )

            if (definition.letterboxEnabled) {
                CutsceneFloatField(
                    label = "Высота letterbox",
                    fieldKey = "${definition.id}.letterboxHeight",
                    value = definition.letterboxHeight,
                    onValueChange = { value ->
                        onDefinitionChange(
                            definition.copy(letterboxHeight = value)
                        )
                    }
                )
            }

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Выбранный шаг",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )

            if (selectedStep == null) {
                Text(
                    "Выбери шаг в последовательности действий.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                CutsceneStepInspector(
                    step = selectedStep,
                    onChange = { transform ->
                        onStepChange(
                            selectedStep.id,
                            transform
                        )
                    }
                )
            }

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Проверка катсцены",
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
                validationIssues.take(12).forEach { issue ->
                    Text(
                        "• $issue",
                        color = StudioColors.Error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (validationIssues.size > 12) {
                    Text(
                        "Ещё ошибок: ${validationIssues.size - 12}",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Runtime-файл",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )

            Text(
                "scripts/cutscenes/cutscene_${definition.id}.sfxs",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Text(
                "В игре запускать командой: cutscene_play ${definition.id}",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            OutlinedButton(
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (isNew) {
                        "Отменить создание"
                    } else {
                        "Удалить катсцену"
                    },
                    color = StudioColors.Error
                )
            }
        }
    }
}

@Composable
private fun CutsceneStepInspector(
    step: CutsceneStep,
    onChange: ((CutsceneStep) -> CutsceneStep) -> Unit
) {
    var worldMenuExpanded by remember(step.id) {
        mutableStateOf(false)
    }

    Text(
        step.kind.displayName(),
        color = StudioColors.AccentHover,
        style = MaterialTheme.typography.labelLarge
    )

    OutlinedTextField(
        value = step.id,
        onValueChange = {},
        readOnly = true,
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text("ID шага")
        },
        singleLine = true
    )

    when (step.kind) {
        CutsceneStepKind.CAMERA_SET,
        CutsceneStepKind.CAMERA_MOVE,
        CutsceneStepKind.CAMERA_LOOK_AT -> {
            Text(
                "Координаты камеры",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CutsceneDoubleField(
                    label = "X",
                    fieldKey = "${step.id}.x",
                    value = step.x,
                    modifier = Modifier.weight(1f)
                ) { value ->
                    onChange {
                        it.copy(x = value)
                    }
                }

                CutsceneDoubleField(
                    label = "Y",
                    fieldKey = "${step.id}.y",
                    value = step.y,
                    modifier = Modifier.weight(1f)
                ) { value ->
                    onChange {
                        it.copy(y = value)
                    }
                }

                CutsceneDoubleField(
                    label = "Z",
                    fieldKey = "${step.id}.z",
                    value = step.z,
                    modifier = Modifier.weight(1f)
                ) { value ->
                    onChange {
                        it.copy(z = value)
                    }
                }
            }
        }

        else -> Unit
    }

    when (step.kind) {
        CutsceneStepKind.CAMERA_SET,
        CutsceneStepKind.CAMERA_MOVE -> {
            Text(
                "Ориентация камеры",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CutsceneFloatField(
                    label = "Yaw",
                    fieldKey = "${step.id}.yaw",
                    value = step.yaw,
                    modifier = Modifier.weight(1f)
                ) { value ->
                    onChange {
                        it.copy(yaw = value)
                    }
                }

                CutsceneFloatField(
                    label = "Pitch",
                    fieldKey = "${step.id}.pitch",
                    value = step.pitch,
                    modifier = Modifier.weight(1f)
                ) { value ->
                    onChange {
                        it.copy(pitch = value)
                    }
                }
            }
        }

        else -> Unit
    }

    if (step.kind == CutsceneStepKind.CAMERA_SET) {
        Text(
            "Измерение",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Box {
            OutlinedButton(
                onClick = {
                    worldMenuExpanded = true
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    step.world.ifBlank { "Текущее измерение" }
                )
            }

            DropdownMenu(
                expanded = worldMenuExpanded,
                onDismissRequest = {
                    worldMenuExpanded = false
                }
            ) {
                listOf(
                    "" to "Текущее измерение",
                    "overworld" to "Overworld",
                    "nether" to "Nether",
                    "end" to "The End"
                ).forEach { (value, label) ->
                    DropdownMenuItem(
                        text = {
                            Text(label)
                        },
                        onClick = {
                            onChange {
                                it.copy(world = value)
                            }
                            worldMenuExpanded = false
                        }
                    )
                }
            }
        }
    }

    when (step.kind) {
        CutsceneStepKind.CAMERA_MOVE,
        CutsceneStepKind.CAMERA_LOOK_AT,
        CutsceneStepKind.CAMERA_FOV,
        CutsceneStepKind.BIG_TEXT,
        CutsceneStepKind.SMALL_TEXT,
        CutsceneStepKind.FADE_IN -> {
            CutsceneIntField(
                label = "Длительность (тики)",
                fieldKey = "${step.id}.duration",
                value = step.durationTicks
            ) { value ->
                onChange {
                    it.copy(durationTicks = value)
                }
            }
        }

        else -> Unit
    }

    when (step.kind) {
        CutsceneStepKind.CAMERA_FOV -> {
            CutsceneFloatField(
                label = "FOV",
                fieldKey = "${step.id}.value",
                value = step.value
            ) { value ->
                onChange {
                    it.copy(value = value)
                }
            }
        }

        CutsceneStepKind.BIG_TEXT,
        CutsceneStepKind.SMALL_TEXT -> {
            OutlinedTextField(
                value = step.text,
                onValueChange = { value ->
                    onChange {
                        it.copy(text = value)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Текст")
                },
                minLines = 2,
                maxLines = 5
            )
        }

        CutsceneStepKind.PLAYER_LOCK -> {
            CutsceneCheckRow(
                label = "Блокировать управление",
                checked = step.enabled,
                onCheckedChange = { value ->
                    onChange {
                        it.copy(enabled = value)
                    }
                }
            )
        }

        CutsceneStepKind.HUD_HIDE -> {
            CutsceneCheckRow(
                label = "Скрыть HUD",
                checked = step.enabled,
                onCheckedChange = { value ->
                    onChange {
                        it.copy(enabled = value)
                    }
                }
            )
        }

        CutsceneStepKind.LETTERBOX -> {
            CutsceneCheckRow(
                label = "Включить letterbox",
                checked = step.enabled,
                onCheckedChange = { value ->
                    onChange {
                        it.copy(enabled = value)
                    }
                }
            )

            if (step.enabled) {
                CutsceneFloatField(
                    label = "Высота",
                    fieldKey = "${step.id}.value",
                    value = step.value
                ) { value ->
                    onChange {
                        it.copy(value = value)
                    }
                }
            }
        }

        CutsceneStepKind.CAMERA_SET,
        CutsceneStepKind.CAMERA_MOVE,
        CutsceneStepKind.CAMERA_LOOK_AT,
        CutsceneStepKind.FADE_IN,
        CutsceneStepKind.FADE_OUT -> {
            Text(
                step.kind.helpText(),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        CutsceneStepKind.CAMERA_FOV -> Unit
    }
}

@Composable
private fun CutsceneDoubleField(
    label: String,
    fieldKey: String,
    value: Double,
    modifier: Modifier = Modifier,
    onValueChange: (Double) -> Unit
) {
    var text by remember(fieldKey) {
        mutableStateOf(value.toString())
    }

    LaunchedEffect(fieldKey, value) {
        val parsed = text.toDoubleOrNull()

        if (parsed == null || parsed != value) {
            text = value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw

            raw.toDoubleOrNull()
                ?.takeIf { it.isFinite() }
                ?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        )
    )
}

@Composable
private fun CutsceneFloatField(
    label: String,
    fieldKey: String,
    value: Float,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    var text by remember(fieldKey) {
        mutableStateOf(value.toString())
    }

    LaunchedEffect(fieldKey, value) {
        val parsed = text.toFloatOrNull()

        if (parsed == null || parsed != value) {
            text = value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw

            raw.toFloatOrNull()
                ?.takeIf { it.isFinite() }
                ?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal
        )
    )
}

@Composable
private fun CutsceneIntField(
    label: String,
    fieldKey: String,
    value: Int,
    onValueChange: (Int) -> Unit
) {
    var text by remember(fieldKey) {
        mutableStateOf(value.toString())
    }

    LaunchedEffect(fieldKey, value) {
        val parsed = text.toIntOrNull()

        if (parsed == null || parsed != value) {
            text = value.toString()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { raw ->
            text = raw
            raw.toIntOrNull()?.let(onValueChange)
        },
        modifier = Modifier.fillMaxWidth(),
        label = {
            Text(label)
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number
        )
    )
}

@Composable
private fun CutsceneCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange
        )

        Text(
            label,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun CutsceneStepKind.displayName(): String =
    when (this) {
        CutsceneStepKind.CAMERA_SET -> "Установить камеру"
        CutsceneStepKind.CAMERA_MOVE -> "Переместить камеру"
        CutsceneStepKind.CAMERA_LOOK_AT -> "Повернуть на точку"
        CutsceneStepKind.CAMERA_FOV -> "Изменить FOV"
        CutsceneStepKind.BIG_TEXT -> "Крупный текст"
        CutsceneStepKind.SMALL_TEXT -> "Малый текст"
        CutsceneStepKind.FADE_IN -> "Появление (Fade In)"
        CutsceneStepKind.FADE_OUT -> "Затемнение (Fade Out)"
        CutsceneStepKind.PLAYER_LOCK -> "Блокировка игрока"
        CutsceneStepKind.HUD_HIDE -> "Скрыть HUD"
        CutsceneStepKind.LETTERBOX -> "Letterbox"
    }

private fun CutsceneStepKind.helpText(): String =
    when (this) {
        CutsceneStepKind.CAMERA_SET ->
            "Мгновенно устанавливает позицию и направление камеры."

        CutsceneStepKind.CAMERA_MOVE ->
            "Плавно перемещает камеру. Следующая команда ожидает окончания движения."

        CutsceneStepKind.CAMERA_LOOK_AT ->
            "Поворачивает камеру к заданным координатам."

        CutsceneStepKind.FADE_IN ->
            "Плавно убирает затемнение. Генератор добавляет ожидание длительности эффекта."

        CutsceneStepKind.FADE_OUT ->
            "Включает затемнение экрана."

        else -> ""
    }

private fun CutsceneStep.summary(): String =
    when (kind) {
        CutsceneStepKind.CAMERA_SET,
        CutsceneStepKind.CAMERA_MOVE,
        CutsceneStepKind.CAMERA_LOOK_AT ->
            "X ${x.toString()}, Y ${y.toString()}, Z ${z.toString()}"

        CutsceneStepKind.CAMERA_FOV ->
            "FOV ${value} · ${durationTicks} тиков"

        CutsceneStepKind.BIG_TEXT,
        CutsceneStepKind.SMALL_TEXT ->
            "${text.take(36)} · ${durationTicks} тиков"

        CutsceneStepKind.FADE_IN ->
            "${durationTicks} тиков"

        CutsceneStepKind.FADE_OUT ->
            "Затемнение экрана"

        CutsceneStepKind.PLAYER_LOCK ->
            if (enabled) "Управление заблокировано" else "Управление разрешено"

        CutsceneStepKind.HUD_HIDE ->
            if (enabled) "HUD скрыт" else "HUD отображается"

        CutsceneStepKind.LETTERBOX ->
            if (enabled) "Высота ${value}" else "Выключен"
    }
