
package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.app.quest.QuestDefinition
import net.foxmediax.app.quest.QuestEdge
import net.foxmediax.app.quest.QuestGraphEditor
import net.foxmediax.app.quest.QuestObjective
import net.foxmediax.app.quest.QuestStore
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

@Composable
fun QuestPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        QuestStore(projectRoot)
    }

    var questList by remember(projectRoot) {
        mutableStateOf(emptyList<QuestDefinition>())
    }

    var selectedQuestId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<QuestDefinition?>(null)
    }

    var selectedObjectiveId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var isNew by remember(projectRoot) {
        mutableStateOf(false)
    }

    var connectMode by remember(projectRoot) {
        mutableStateOf(false)
    }

    var connectionSourceId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор квестов готов.")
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

    var newQuestId by remember {
        mutableStateOf("")
    }

    var newQuestTitle by remember {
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
        preferredId: String? = selectedQuestId
    ) {
        try {
            questList = store.list()

            val selected = questList.firstOrNull {
                it.id == preferredId
            } ?: questList.firstOrNull()

            selectedQuestId = selected?.id
            definition = selected
            selectedObjectiveId = selected?.objectives?.firstOrNull()?.id
            isNew = false

            connectMode = false
            connectionSourceId = null

            setStatus(
                "Загружено квестов: ${questList.size}."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить квесты: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData()
    }

    fun updateDefinition(
        transform: (QuestDefinition) -> QuestDefinition
    ) {
        val current = definition
            ?: return

        definition = transform(current)
    }

    fun chooseQuest(
        id: String
    ) {
        val selected = questList.firstOrNull {
            it.id == id
        } ?: return

        definition = selected
        selectedQuestId = selected.id
        selectedObjectiveId = selected.objectives.firstOrNull()?.id
        isNew = false

        connectMode = false
        connectionSourceId = null

        setStatus("Выбран квест: ${selected.title}")
    }

    fun createQuest() {
        val id = newQuestId.trim()
            .lowercase(Locale.ROOT)

        val title = newQuestTitle.trim()

        if (!QuestDefinition.isValidId(id)) {
            setStatus("Некорректный ID квеста.", true)
            return
        }

        if (questList.any { it.id == id }) {
            setStatus("Квест с ID '$id' уже существует.", true)
            return
        }

        val created = QuestDefinition.create(
            id = id,
            title = title.ifBlank { id }
        )

        definition = created
        selectedQuestId = id
        selectedObjectiveId = created.objectives.firstOrNull()?.id
        isNew = true

        connectMode = false
        connectionSourceId = null

        showCreateDialog = false
        newQuestId = ""
        newQuestTitle = ""

        setStatus(
            "Создан новый квест. Отредактируй его и нажми «Сохранить»."
        )
    }

    fun saveQuest() {
        val current = definition
            ?: return

        try {
            val issues = current.validationIssues()

            if (issues.isNotEmpty()) {
                setStatus(
                    issues.joinToString(" "),
                    true
                )
                return
            }

            val file = store.save(current)

            questList = store.list()
            selectedQuestId = current.id
            isNew = false

            setStatus(
                "Квест сохранён: ${file.name}"
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения квеста: ${error.message}",
                true
            )
        }
    }

    fun deleteQuest() {
        val current = definition
            ?: return

        try {
            if (isNew) {
                reloadData()
                setStatus("Создание квеста отменено.")
            } else {
                store.delete(current.id)
                reloadData()
                setStatus("Квест '${current.id}' удалён.")
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка удаления квеста: ${error.message}",
                true
            )
        }

        showDeleteDialog = false
    }

    fun addObjective() {
        val current = definition
            ?: return

        var index = current.objectives.size + 1
        var id = "objective_$index"

        val existingIds = current.objectives
            .map { it.id }
            .toSet()

        while (id in existingIds) {
            index++
            id = "objective_$index"
        }

        val newObjective = QuestObjective(
            id = id,
            text = "Новая цель",
            target = 1,
            x = 100f + current.objectives.size * 45f,
            y = 180f + (current.objectives.size % 4) * 55f
        )

        val updated = QuestGraphEditor.addObjective(
            current,
            newObjective
        )

        if (updated == null) {
            setStatus(
                "Не удалось добавить цель. Проверь ID и лимит узлов.",
                true
            )
            return
        }

        definition = updated
        selectedObjectiveId = id

        setStatus("Добавлена цель '$id'.")
    }

    fun removeSelectedObjective() {
        val current = definition
            ?: return

        val id = selectedObjectiveId
            ?: return

        val updated = QuestGraphEditor.removeObjective(
            current,
            id
        )

        if (updated == null) {
            setStatus(
                "Нельзя удалить последнюю цель или неизвестную цель.",
                true
            )
            return
        }

        definition = updated
        selectedObjectiveId = updated.objectives.firstOrNull()?.id

        setStatus(
            "Цель '$id' и связанные с ней зависимости удалены."
        )
    }

    fun connectNodes(
        id: String
    ) {
        val current = definition
            ?: return

        if (connectionSourceId == null) {
            connectionSourceId = id
            setStatus(
                "Выбрана исходная цель '$id'. Теперь выбери целевую цель."
            )
            return
        }

        val from = connectionSourceId!!

        val updated = QuestGraphEditor.connect(
            current,
            from,
            id
        )

        if (updated == null) {
            setStatus(
                "Связь создать нельзя: возможно, она повторяется " +
                        "или образует цикл.",
                true
            )

            connectionSourceId = null
            return
        }

        definition = updated
        connectionSourceId = null
        connectMode = false

        setStatus(
            "Создана зависимость: $from → $id."
        )
    }

    fun onNodeTap(
        id: String
    ) {
        if (connectMode) {
            connectNodes(id)
        } else {
            selectedObjectiveId = id
        }
    }

    fun moveObjective(
        id: String,
        x: Float,
        y: Float
    ) {
        val current = definition
            ?: return

        val updated = QuestGraphEditor.moveObjective(
            current,
            id,
            x,
            y
        ) ?: return

        definition = updated
    }

    fun updateObjective(
        objectiveId: String,
        transform: (QuestObjective) -> QuestObjective
    ) {
        val current = definition
            ?: return

        val objective = current.objectives.firstOrNull {
            it.id == objectiveId
        } ?: return

        val updated = QuestGraphEditor.replaceObjective(
            current,
            objectiveId,
            transform(objective.copy())
        ) ?: return

        definition = updated
    }

    fun removeConnection(
        edge: QuestEdge
    ) {
        val current = definition
            ?: return

        val updated = QuestGraphEditor.disconnect(
            current,
            edge.from,
            edge.to
        )

        if (updated != null) {
            definition = updated
            setStatus(
                "Удалена связь ${edge.from} → ${edge.to}."
            )
        }
    }

    val current = definition

    val selectedObjective = current
        ?.objectives
        ?.firstOrNull {
            it.id == selectedObjectiveId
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

            // =====================================================
            // QUEST LIST
            // =====================================================

            Column(
                modifier = Modifier
                    .width(225.dp)
                    .fillMaxHeight()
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
                        "Квесты",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            newQuestId = ""
                            newQuestTitle = ""
                            showCreateDialog = true
                        }
                    ) {
                        Text("+ Создать")
                    }
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Spacer(Modifier.height(8.dp))

                if (questList.isEmpty() && !isNew) {
                    Text(
                        "В проекте пока нет квестов.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        questList.forEach { quest ->
                            val active = quest.id == selectedQuestId && !isNew

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (active) {
                                            StudioColors.AccentSoft
                                        } else {
                                            Color.Transparent
                                        },
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable {
                                        chooseQuest(quest.id)
                                    }
                                    .padding(9.dp)
                            ) {
                                Text(
                                    quest.title,
                                    color = if (active) {
                                        StudioColors.AccentHover
                                    } else {
                                        StudioColors.Text
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )

                                Text(
                                    quest.id,
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )

                                Text(
                                    "${quest.objectives.size} целей · ${quest.edges.size} связей",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        if (isNew && current != null) {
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
                                    current.title,
                                    color = StudioColors.AccentHover,
                                    style = MaterialTheme.typography.labelLarge
                                )

                                Text(
                                    "${current.id} · Новый",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = {
                        reloadData()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Обновить список")
                }
            }

            // =====================================================
            // GRAPH WORKSPACE
            // =====================================================

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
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
                        "Граф целей",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        enabled = current != null,
                        onClick = ::addObjective
                    ) {
                        Text("+ Цель")
                    }

                    TextButton(
                        enabled = current != null,
                        onClick = {
                            connectMode = !connectMode
                            connectionSourceId = null

                            setStatus(
                                if (connectMode) {
                                    "Режим соединения выключен."
                                } else {
                                    "Выбери исходную и целевую цель."
                                }
                            )
                        }
                    ) {
                        Text(
                            if (connectMode) {
                                "Отмена связи"
                            } else {
                                "Связать"
                            }
                        )
                    }

                    Button(
                        enabled = current != null,
                        onClick = ::saveQuest
                    ) {
                        Text("Сохранить")
                    }
                }

                if (connectMode) {
                    Text(
                        connectionSourceId?.let {
                            "Связь: $it → выбери целевую цель"
                        } ?: "Режим соединения: выбери исходную цель",
                        color = StudioColors.Warning,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Spacer(Modifier.height(6.dp))
                }

                if (current == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Создай квест или выбери существующий.",
                            color = StudioColors.TextMuted
                        )
                    }
                } else {
                    QuestGraphCanvas(
                        definition = current,
                        selectedObjectiveId = selectedObjectiveId,
                        connectMode = connectMode,
                        connectionSourceId = connectionSourceId,
                        onNodeTap = ::onNodeTap,
                        onMoveObjective = ::moveObjective,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }

            // =====================================================
            // INSPECTOR
            // =====================================================

            Column(
                modifier = Modifier
                    .width(285.dp)
                    .fillMaxHeight()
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
                    "Свойства квеста",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                if (current == null) {
                    Text(
                        "Выбери или создай квест.",
                        color = StudioColors.TextMuted
                    )
                } else {
                    OutlinedTextField(
                        value = current.title,
                        onValueChange = { value ->
                            updateDefinition {
                                it.copy(title = value)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text("Название")
                        },
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = current.description,
                        onValueChange = { value ->
                            updateDefinition {
                                it.copy(description = value)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text("Описание")
                        },
                        minLines = 3,
                        maxLines = 5
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Выбранная цель",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (selectedObjective == null) {
                        Text(
                            "Выбери узел на графе.",
                            color = StudioColors.TextMuted
                        )
                    } else {
                        OutlinedTextField(
                            value = selectedObjective.id,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("ID")
                            },
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = selectedObjective.text,
                            onValueChange = { value ->
                                updateObjective(selectedObjective.id) {
                                    it.copy(text = value)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("Текст цели")
                            },
                            minLines = 2,
                            maxLines = 4
                        )

                        OutlinedTextField(
                            value = selectedObjective.target.toString(),
                            onValueChange = { value ->
                                val target = value.toIntOrNull()
                                    ?: return@OutlinedTextField

                                updateObjective(selectedObjective.id) {
                                    it.copy(target = target)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("Необходимое количество")
                            },
                            singleLine = true
                        )

                        Text(
                            "Позиция: %.1f, %.1f".format(
                                Locale.ROOT,
                                selectedObjective.x,
                                selectedObjective.y
                            ),
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )

                        OutlinedButton(
                            onClick = ::removeSelectedObjective,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Удалить цель",
                                color = StudioColors.Error
                            )
                        }
                    }

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Зависимости",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (current.edges.isEmpty()) {
                        Text(
                            "Связей пока нет.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        current.edges.forEach { edge ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${edge.from} → ${edge.to}",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.weight(1f)
                                )

                                TextButton(
                                    onClick = {
                                        removeConnection(edge)
                                    }
                                ) {
                                    Text(
                                        "×",
                                        color = StudioColors.Error
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Проверка квеста",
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

                    OutlinedButton(
                        onClick = {
                            showDeleteDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isNew) {
                                "Отменить создание"
                            } else {
                                "Удалить квест"
                            },
                            color = StudioColors.Error
                        )
                    }
                }
            }
        }

        // =====================================================
        // STATUS
        // =====================================================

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

    // =====================================================
    // CREATE DIALOG
    // =====================================================

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
            },
            title = {
                Text("Новый квест")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newQuestId,
                        onValueChange = {
                            newQuestId = it.lowercase(Locale.ROOT)
                        },
                        label = {
                            Text("ID квеста")
                        },
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = newQuestTitle,
                        onValueChange = {
                            newQuestTitle = it
                        },
                        label = {
                            Text("Название")
                        },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createQuest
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
    // DELETE DIALOG
    // =====================================================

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
                        "Удалить квест?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "Квест будет удалён из папки проекта."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteQuest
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

/**
 * Визуальный граф целей.
 *
 * Поддерживает:
 * - перемещение узлов;
 * - выделение узлов;
 * - выбор узлов для создания зависимости;
 * - масштабирование кнопками;
 * - перемещение рабочего поля перетаскиванием пустого места.
 */
@Composable
private fun QuestGraphCanvas(
    definition: QuestDefinition,
    selectedObjectiveId: String?,
    connectMode: Boolean,
    connectionSourceId: String?,
    onNodeTap: (String) -> Unit,
    onMoveObjective: (String, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    var pan by remember(definition.id) {
        mutableStateOf(Offset(70f, 60f))
    }

    var zoom by remember(definition.id) {
        mutableFloatStateOf(1f)
    }

    val latestDefinition = rememberUpdatedState(definition)
    val latestOnNodeTap = rememberUpdatedState(onNodeTap)
    val latestOnMoveObjective = rememberUpdatedState(onMoveObjective)

    Column(
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(
                onClick = {
                    zoom = (zoom / 1.15f).coerceIn(0.35f, 2.5f)
                }
            ) {
                Text("−")
            }

            Text(
                "${(zoom * 100).toInt()}%",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            TextButton(
                onClick = {
                    zoom = (zoom * 1.15f).coerceIn(0.35f, 2.5f)
                }
            ) {
                Text("+")
            }

            TextButton(
                onClick = {
                    zoom = 1f
                    pan = Offset(70f, 60f)
                }
            ) {
                Text("Сброс")
            }
        }

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .background(StudioColors.Panel)
                .pointerInput(connectMode) {
                    detectTapGestures { screenPosition ->
                        val currentDefinition = latestDefinition.value

                        val worldX =
                            (screenPosition.x - pan.x) / zoom

                        val worldY =
                            (screenPosition.y - pan.y) / zoom

                        val hit = currentDefinition.objectives
                            .asReversed()
                            .firstOrNull { objective ->
                                worldX >= objective.x &&
                                        worldX <= objective.x + NODE_WIDTH &&
                                        worldY >= objective.y &&
                                        worldY <= objective.y + NODE_HEIGHT
                            }

                        hit?.let {
                            latestOnNodeTap.value(it.id)
                        }
                    }
                }
                .pointerInput(connectMode) {
                    var draggingId: String? = null

                    detectDragGestures(
                        onDragStart = { screenPosition ->
                            val worldX =
                                (screenPosition.x - pan.x) / zoom

                            val worldY =
                                (screenPosition.y - pan.y) / zoom

                            val hit = latestDefinition.value.objectives
                                .asReversed()
                                .firstOrNull { objective ->
                                    worldX >= objective.x &&
                                            worldX <= objective.x + NODE_WIDTH &&
                                            worldY >= objective.y &&
                                            worldY <= objective.y + NODE_HEIGHT
                                }

                            draggingId = if (connectMode) {
                                null
                            } else {
                                hit?.id
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()

                            val id = draggingId

                            if (id == null) {
                                pan += dragAmount
                            } else {
                                val objective = latestDefinition.value
                                    .objectives
                                    .firstOrNull {
                                        it.id == id
                                    } ?: return@detectDragGestures

                                latestOnMoveObjective.value(
                                    id,
                                    (objective.x + dragAmount.x / zoom)
                                        .coerceIn(
                                            -QuestDefinition.MAX_GRAPH_COORDINATE,
                                            QuestDefinition.MAX_GRAPH_COORDINATE
                                        ),
                                    (objective.y + dragAmount.y / zoom)
                                        .coerceIn(
                                            -QuestDefinition.MAX_GRAPH_COORDINATE,
                                            QuestDefinition.MAX_GRAPH_COORDINATE
                                        )
                                )
                            }
                        },
                        onDragEnd = {
                            draggingId = null
                        },
                        onDragCancel = {
                            draggingId = null
                        }
                    )
                }
        ) {
            // =====================================================
            // GRID
            // =====================================================

            val gridSize = 36f * zoom

            if (gridSize > 4f) {
                var x = pan.x % gridSize

                while (x < size.width) {
                    drawLine(
                        color = StudioColors.BorderSoft,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f
                    )
                    x += gridSize
                }

                var y = pan.y % gridSize

                while (y < size.height) {
                    drawLine(
                        color = StudioColors.BorderSoft,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += gridSize
                }
            }

            // =====================================================
            // CONNECTIONS
            // =====================================================

            definition.edges.forEach { edge ->
                val from = definition.objectives.firstOrNull {
                    it.id == edge.from
                } ?: return@forEach

                val to = definition.objectives.firstOrNull {
                    it.id == edge.to
                } ?: return@forEach

                val start = Offset(
                    pan.x + (from.x + NODE_WIDTH) * zoom,
                    pan.y + (from.y + NODE_HEIGHT / 2f) * zoom
                )

                val end = Offset(
                    pan.x + to.x * zoom,
                    pan.y + (to.y + NODE_HEIGHT / 2f) * zoom
                )

                val curve = max(
                    35f * zoom,
                    kotlin.math.abs(end.x - start.x) * 0.4f
                )

                val path = Path().apply {
                    moveTo(start.x, start.y)
                    cubicTo(
                        start.x + curve,
                        start.y,
                        end.x - curve,
                        end.y,
                        end.x,
                        end.y
                    )
                }

                drawPath(
                    path = path,
                    color = StudioColors.Accent,
                    style = Stroke(
                        width = 2.2f * zoom
                    )
                )

                drawCircle(
                    color = StudioColors.Accent,
                    radius = 4f * zoom,
                    center = end
                )
            }

            // =====================================================
            // NODES
            // =====================================================

            definition.objectives.forEach { objective ->
                val left = pan.x + objective.x * zoom
                val top = pan.y + objective.y * zoom

                val nodeSize = Size(
                    NODE_WIDTH * zoom,
                    NODE_HEIGHT * zoom
                )

                val selected = objective.id == selectedObjectiveId

                val isConnectionSource =
                    objective.id == connectionSourceId

                val background = when {
                    isConnectionSource ->
                        StudioColors.NodeYellow

                    selected ->
                        StudioColors.AccentSoft

                    else ->
                        StudioColors.SurfaceAlt
                }

                drawRoundRect(
                    color = background,
                    topLeft = Offset(left, top),
                    size = nodeSize,
                    cornerRadius = CornerRadius(
                        12f * zoom,
                        12f * zoom
                    )
                )

                drawRoundRect(
                    color = when {
                        isConnectionSource ->
                            StudioColors.Warning

                        selected ->
                            StudioColors.AccentHover

                        else ->
                            StudioColors.Border
                    },
                    topLeft = Offset(left, top),
                    size = nodeSize,
                    cornerRadius = CornerRadius(
                        12f * zoom,
                        12f * zoom
                    ),
                    style = Stroke(
                        width = if (selected || isConnectionSource) {
                            2.2f * zoom
                        } else {
                            1f
                        }
                    )
                )

                drawText(
                    textMeasurer = textMeasurer,
                    text = objective.id,
                    topLeft = Offset(
                        left + 13f * zoom,
                        top + 10f * zoom
                    ),
                    style = TextStyle(
                        color = StudioColors.AccentHover,
                        fontSize = (12f * zoom).coerceAtLeast(8f).sp,
                        fontWeight = FontWeight.Bold
                    )
                )

                drawText(
                    textMeasurer = textMeasurer,
                    text = objective.text.take(28),
                    topLeft = Offset(
                        left + 13f * zoom,
                        top + 33f * zoom
                    ),
                    style = TextStyle(
                        color = StudioColors.Text,
                        fontSize = (13f * zoom).coerceAtLeast(8f).sp
                    )
                )

                drawText(
                    textMeasurer = textMeasurer,
                    text = "Количество: ${objective.target}",
                    topLeft = Offset(
                        left + 13f * zoom,
                        top + 76f * zoom
                    ),
                    style = TextStyle(
                        color = StudioColors.TextMuted,
                        fontSize = (10f * zoom).coerceAtLeast(7f).sp
                    )
                )

                // Входной порт.
                drawCircle(
                    color = StudioColors.Accent,
                    radius = 5f * zoom,
                    center = Offset(
                        left,
                        top + NODE_HEIGHT * zoom / 2f
                    )
                )

                // Выходной порт.
                drawCircle(
                    color = StudioColors.Accent,
                    radius = 5f * zoom,
                    center = Offset(
                        left + NODE_WIDTH * zoom,
                        top + NODE_HEIGHT * zoom / 2f
                    )
                )
            }
        }
    }
}

private const val NODE_WIDTH = 210f
private const val NODE_HEIGHT = 112f
