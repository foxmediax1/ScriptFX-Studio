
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
import net.foxmediax.app.triggers.TriggerDefinition
import net.foxmediax.app.triggers.TriggerKind
import net.foxmediax.app.triggers.TriggerStore
import java.io.File
import java.util.Locale

@Composable
fun TriggerPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        TriggerStore(projectRoot)
    }

    var triggers by remember(projectRoot) {
        mutableStateOf(emptyList<TriggerDefinition>())
    }

    var selectedTriggerId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<TriggerDefinition?>(null)
    }

    var isNew by remember(projectRoot) {
        mutableStateOf(false)
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор триггеров готов.")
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

    var newTriggerId by remember {
        mutableStateOf("")
    }

    var newTriggerTitle by remember {
        mutableStateOf("")
    }

    var kindMenuExpanded by remember {
        mutableStateOf(false)
    }

    var dimensionMenuExpanded by remember {
        mutableStateOf(false)
    }

    var xInput by remember(projectRoot) {
        mutableStateOf("0.0")
    }

    var yInput by remember(projectRoot) {
        mutableStateOf("64.0")
    }

    var zInput by remember(projectRoot) {
        mutableStateOf("0.0")
    }

    var radiusInput by remember(projectRoot) {
        mutableStateOf("10.0")
    }

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

    fun setEditorFields(
        value: TriggerDefinition?
    ) {
        xInput = value?.x?.toString() ?: "0.0"
        yInput = value?.y?.toString() ?: "64.0"
        zInput = value?.z?.toString() ?: "0.0"
        radiusInput = value?.radius?.toString() ?: "10.0"
    }

    fun reloadData(
        preferredId: String? = selectedTriggerId
    ) {
        try {
            triggers = store.list()

            val selected = triggers.firstOrNull {
                it.id == preferredId
            } ?: triggers.firstOrNull()

            definition = selected
            selectedTriggerId = selected?.id
            isNew = false

            setEditorFields(selected)

            setStatus(
                "Загружено триггеров: ${triggers.size}."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить триггеры: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData()
    }

    fun updateDefinition(
        transform: (TriggerDefinition) -> TriggerDefinition
    ) {
        val current = definition ?: return
        definition = transform(current)
    }

    fun chooseTrigger(
        id: String
    ) {
        val selected = triggers.firstOrNull {
            it.id == id
        } ?: return

        definition = selected
        selectedTriggerId = selected.id
        isNew = false

        setEditorFields(selected)

        kindMenuExpanded = false
        dimensionMenuExpanded = false

        setStatus("Выбран триггер: ${selected.title}")
    }

    fun createTrigger() {
        val id = newTriggerId.trim()
            .lowercase(Locale.ROOT)

        val title = newTriggerTitle.trim()
            .ifBlank { id }

        if (!TriggerDefinition.isValidId(id)) {
            setStatus(
                "Некорректный ID. Используй строчные латинские буквы, цифры, дефис и подчёркивание.",
                true
            )
            return
        }

        if (triggers.any { it.id == id }) {
            setStatus(
                "Триггер с ID '$id' уже существует.",
                true
            )
            return
        }

        val created = TriggerDefinition.create(
            id = id,
            title = title
        )

        definition = created
        selectedTriggerId = id
        isNew = true

        setEditorFields(created)

        showCreateDialog = false
        newTriggerId = ""
        newTriggerTitle = ""

        setStatus(
            "Создан черновик триггера. Настрой параметры и нажми «Сохранить»."
        )
    }

    fun changeKind(
        kind: TriggerKind
    ) {
        val current = definition ?: return

        definition = current.copy(
            kind = kind,
            itemId = if (kind == TriggerKind.INTERACT) {
                current.itemId ?: "minecraft:stick"
            } else {
                null
            },
            onExit = if (kind == TriggerKind.ZONE) {
                current.onExit
            } else {
                false
            }
        )

        kindMenuExpanded = false

        setStatus(
            "Выбран тип: ${kind.displayName()}"
        )
    }

    fun saveTrigger() {
        val current = definition ?: return

        val candidate = if (current.kind == TriggerKind.ZONE) {
            fun parseNumber(
                label: String,
                raw: String
            ): Double? {
                val value = raw.trim().toDoubleOrNull()

                if (value == null || !value.isFinite()) {
                    setStatus(
                        "Поле '$label' должно содержать конечное число.",
                        true
                    )
                    return null
                }

                return value
            }

            val x = parseNumber("X", xInput) ?: return
            val y = parseNumber("Y", yInput) ?: return
            val z = parseNumber("Z", zInput) ?: return
            val radius = parseNumber("Радиус", radiusInput) ?: return

            current.copy(
                x = x,
                y = y,
                z = z,
                radius = radius
            )
        } else {
            current
        }

        val issues = candidate.validationIssues()

        if (issues.isNotEmpty()) {
            setStatus(
                "Сохранение отменено: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            val file = store.save(candidate)

            definition = candidate
            selectedTriggerId = candidate.id
            isNew = false

            triggers = store.list()

            val warnings = candidate.compatibilityWarnings()

            if (warnings.isNotEmpty()) {
                setStatus(
                    "Триггер сохранён: ${file.name}. " +
                            warnings.joinToString(" "),
                )
            } else {
                setStatus(
                    "Триггер сохранён: ${file.name}"
                )
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения триггера: ${error.message}",
                true
            )
        }
    }

    fun deleteTrigger() {
        val current = definition ?: return

        try {
            if (isNew) {
                reloadData()
                setStatus("Создание триггера отменено.")
            } else {
                val deleted = store.delete(current.id)

                reloadData()

                if (deleted) {
                    setStatus(
                        "Триггер '${current.id}' удалён."
                    )
                } else {
                    setStatus(
                        "Триггер '${current.id}' уже отсутствует.",
                        true
                    )
                }
            }
        } catch (error: Exception) {
            setStatus(
                "Ошибка удаления триггера: ${error.message}",
                true
            )
        }

        showDeleteDialog = false
    }

    val current = definition

    val validationIssues = remember(definition) {
        definition?.validationIssues().orEmpty()
    }

    val compatibilityWarnings = remember(definition) {
        definition?.compatibilityWarnings().orEmpty()
    }

    val numericInputIssue = current?.kind == TriggerKind.ZONE &&
            listOf(
                xInput,
                yInput,
                zInput,
                radiusInput
            ).any {
                val value = it.trim().toDoubleOrNull()
                value == null || !value.isFinite()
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
            // TRIGGER LIST
            // =====================================================

            Column(
                modifier = Modifier
                    .width(235.dp)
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
                        "Триггеры",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            newTriggerId = ""
                            newTriggerTitle = ""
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

                if (triggers.isEmpty() && !isNew) {
                    Text(
                        "В проекте пока нет триггеров.",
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
                    triggers.forEach { trigger ->
                        val selected =
                            trigger.id == selectedTriggerId && !isNew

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
                                    chooseTrigger(trigger.id)
                                }
                                .padding(9.dp)
                        ) {
                            Text(
                                trigger.title,
                                color = if (selected) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.labelLarge
                            )

                            Text(
                                trigger.id,
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    trigger.kind.displayName(),
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.weight(1f)
                                )

                                Text(
                                    if (trigger.active) "Включён" else "Выключен",
                                    color = if (trigger.active) {
                                        StudioColors.Success
                                    } else {
                                        StudioColors.TextMuted
                                    },
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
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

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    onClick = ::reloadData,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Обновить список")
                }
            }

            // =====================================================
            // EDITOR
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
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Настройки триггера",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Spacer(Modifier.weight(1f))

                    Button(
                        enabled = current != null,
                        onClick = ::saveTrigger
                    ) {
                        Text("Сохранить")
                    }
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Spacer(Modifier.height(10.dp))

                if (current == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Создай триггер или выбери существующий из списка.",
                            color = StudioColors.TextMuted
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // ID AND TITLE

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = current.id,
                                onValueChange = {},
                                readOnly = true,
                                modifier = Modifier.weight(0.8f),
                                label = {
                                    Text("ID")
                                },
                                singleLine = true
                            )

                            OutlinedTextField(
                                value = current.title,
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(title = value)
                                    }
                                },
                                modifier = Modifier.weight(1.5f),
                                label = {
                                    Text("Название")
                                },
                                singleLine = true
                            )
                        }

                        // TRIGGER KIND

                        Text(
                            "Тип события",
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.titleSmall
                        )

                        Box {
                            OutlinedButton(
                                onClick = {
                                    kindMenuExpanded = true
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(current.kind.displayName())
                            }

                            DropdownMenu(
                                expanded = kindMenuExpanded,
                                onDismissRequest = {
                                    kindMenuExpanded = false
                                }
                            ) {
                                TriggerKind.values().forEach { kind ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(kind.displayName())
                                        },
                                        onClick = {
                                            changeKind(kind)
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            current.kind.editorDescription(),
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // ZONE SETTINGS

                        if (current.kind == TriggerKind.ZONE) {
                            Text(
                                "Параметры зоны",
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.titleSmall
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TriggerNumberField(
                                    label = "X",
                                    value = xInput,
                                    onValueChange = { value ->
                                        xInput = value
                                        value.toDoubleOrNull()
                                            ?.takeIf { it.isFinite() }
                                            ?.let { number ->
                                                updateDefinition {
                                                    it.copy(x = number)
                                                }
                                            }
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                TriggerNumberField(
                                    label = "Y",
                                    value = yInput,
                                    onValueChange = { value ->
                                        yInput = value
                                        value.toDoubleOrNull()
                                            ?.takeIf { it.isFinite() }
                                            ?.let { number ->
                                                updateDefinition {
                                                    it.copy(y = number)
                                                }
                                            }
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                TriggerNumberField(
                                    label = "Z",
                                    value = zInput,
                                    onValueChange = { value ->
                                        zInput = value
                                        value.toDoubleOrNull()
                                            ?.takeIf { it.isFinite() }
                                            ?.let { number ->
                                                updateDefinition {
                                                    it.copy(z = number)
                                                }
                                            }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        "Измерение",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )

                                    Box {
                                        OutlinedButton(
                                            onClick = {
                                                dimensionMenuExpanded = true
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(current.dimension)
                                        }

                                        DropdownMenu(
                                            expanded = dimensionMenuExpanded,
                                            onDismissRequest = {
                                                dimensionMenuExpanded = false
                                            }
                                        ) {
                                            listOf(
                                                "overworld",
                                                "nether",
                                                "end"
                                            ).forEach { dimension ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(dimension)
                                                    },
                                                    onClick = {
                                                        updateDefinition {
                                                            it.copy(dimension = dimension)
                                                        }
                                                        dimensionMenuExpanded = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }

                                TriggerNumberField(
                                    label = "Радиус",
                                    value = radiusInput,
                                    onValueChange = { value ->
                                        radiusInput = value
                                        value.toDoubleOrNull()
                                            ?.takeIf { it.isFinite() }
                                            ?.let { number ->
                                                updateDefinition {
                                                    it.copy(radius = number)
                                                }
                                            }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            TriggerCheckRow(
                                label = "Запускать при выходе из зоны",
                                checked = current.onExit,
                                onCheckedChange = { checked ->
                                    updateDefinition {
                                        it.copy(onExit = checked)
                                    }
                                }
                            )
                        }

                        // INTERACT SETTINGS

                        if (current.kind == TriggerKind.INTERACT) {
                            Text(
                                "Параметры взаимодействия",
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.titleSmall
                            )

                            OutlinedTextField(
                                value = current.itemId.orEmpty(),
                                onValueChange = { value ->
                                    updateDefinition {
                                        it.copy(itemId = value)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = {
                                    Text("ID предмета")
                                },
                                placeholder = {
                                    Text("minecraft:compass")
                                },
                                singleLine = true
                            )

                            Text(
                                "Укажи предмет, при нажатии которым игроком должен сработать триггер. Namespace minecraft: можно опустить для стандартных предметов.",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        // WORLD START SETTINGS

                        if (current.kind == TriggerKind.WORLD_START) {
                            Text(
                                "Событие подключения игрока к серверу. " +
                                        "Триггер срабатывает при входе игрока.",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        // TIMER SETTINGS

                        if (current.kind == TriggerKind.TIMER) {
                            Text(
                                "Тип TIMER пока не реализован в runtime ScriptFX. " +
                                        "Определение можно сохранить, но оно не будет запускаться в игре.",
                                color = StudioColors.Warning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        // ACTION SCRIPT

                        Text(
                            "Действие",
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.titleSmall
                        )

                        OutlinedTextField(
                            value = current.actionScript,
                            onValueChange = { value ->
                                updateDefinition {
                                    it.copy(actionScript = value)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text("Команда или сценарий")
                            },
                            placeholder = {
                                Text("startscript forest_intro")
                            },
                            minLines = 4,
                            maxLines = 8
                        )

                        Text(
                            "Можно указать startscript имя_сценария или имя сценария без команды. Также поддерживаются команды ScriptFX с аргументами.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // =====================================================
            // INSPECTOR
            // =====================================================

            Column(
                modifier = Modifier
                    .width(270.dp)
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
                    "Свойства и проверка",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    "Проект",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Text(
                    projectRoot.name,
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.bodyMedium
                )

                Text(
                    "Файл: ${current?.id?.let { "triggers/$it.json" } ?: "не выбран"}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                if (current == null) {
                    Text(
                        "Выбери триггер, чтобы увидеть его параметры.",
                        color = StudioColors.TextMuted
                    )
                } else {
                    Text(
                        "Состояние",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    TriggerCheckRow(
                        label = "Активен",
                        checked = current.active,
                        onCheckedChange = { checked ->
                            updateDefinition {
                                it.copy(active = checked)
                            }
                        }
                    )

                    TriggerCheckRow(
                        label = "Однократный запуск",
                        checked = current.once,
                        onCheckedChange = { checked ->
                            updateDefinition {
                                it.copy(once = checked)
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Проверка данных",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    if (numericInputIssue) {
                        Text(
                            "Одно или несколько числовых полей заполнены некорректно.",
                            color = StudioColors.Error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (validationIssues.isEmpty() && !numericInputIssue) {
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

                    if (compatibilityWarnings.isNotEmpty()) {
                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        Text(
                            "Совместимость",
                            color = StudioColors.Warning,
                            style = MaterialTheme.typography.titleSmall
                        )

                        compatibilityWarnings.forEach { warning ->
                            Text(
                                warning,
                                color = StudioColors.Warning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        "Экспорт",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleSmall
                    )

                    Text(
                        "Триггер сохранится в папку активного проекта. После сохранения изменение будет обнаружено автоэкспортом Studio.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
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
                                "Удалить триггер"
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
                Text("Новый триггер")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newTriggerId,
                        onValueChange = {
                            newTriggerId = it.lowercase(Locale.ROOT)
                        },
                        label = {
                            Text("ID триггера")
                        },
                        placeholder = {
                            Text("forest_enter")
                        },
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = newTriggerTitle,
                        onValueChange = {
                            newTriggerTitle = it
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
                    onClick = ::createTrigger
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
                        "Удалить триггер?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "Файл триггера будет удалён из папки текущего проекта."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteTrigger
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
private fun TriggerNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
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
private fun TriggerCheckRow(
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

private fun TriggerKind.displayName(): String =
    when (this) {
        TriggerKind.ZONE -> "Зона"
        TriggerKind.INTERACT -> "Взаимодействие с предметом"
        TriggerKind.TIMER -> "Таймер"
        TriggerKind.WORLD_START -> "Вход игрока"
    }

private fun TriggerKind.editorDescription(): String =
    when (this) {
        TriggerKind.ZONE ->
            "Срабатывает, когда игрок входит в заданную область или покидает её."

        TriggerKind.INTERACT ->
            "Срабатывает при нажатии игроком на предмет указанного типа."

        TriggerKind.TIMER ->
            "Тип присутствует в формате данных, но пока не поддерживается runtime."

        TriggerKind.WORLD_START ->
            "Срабатывает при подключении игрока к серверу."
    }
