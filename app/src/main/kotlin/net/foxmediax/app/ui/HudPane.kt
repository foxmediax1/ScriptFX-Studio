package net.foxmediax.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.app.hud.HudAnchor
import net.foxmediax.app.hud.HudAnimation
import net.foxmediax.app.hud.HudDefinition
import net.foxmediax.app.hud.HudElement
import net.foxmediax.app.hud.HudElementType
import net.foxmediax.app.hud.HudStore
import java.io.File
import java.util.Locale
import kotlin.math.min

private const val HUD_PREVIEW_WIDTH = 640f
private const val HUD_PREVIEW_HEIGHT = 360f

@Composable
fun HudPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        HudStore(projectRoot)
    }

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

    var status by remember(projectRoot) {
        mutableStateOf("Редактор HUD готов.")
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

    var newHudId by remember {
        mutableStateOf("")
    }

    var newHudTitle by remember {
        mutableStateOf("")
    }

    var previewRevision by remember(projectRoot) {
        mutableIntStateOf(0)
    }

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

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
            selectedElementId = selected?.elements?.firstOrNull()?.id

            isNew = false
            hasChanges = false

            setStatus(
                "Загружено HUD: ${hudList.size}."
            )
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

    fun updateDefinition(
        transform: (HudDefinition) -> HudDefinition
    ) {
        val current = definition ?: return

        definition = transform(current)
        hasChanges = true
    }

    fun chooseHud(
        selected: HudDefinition
    ) {
        definition = selected
        selectedHudId = selected.id
        selectedElementId = selected.elements.firstOrNull()?.id

        isNew = false
        hasChanges = false

        setStatus("Выбран HUD: ${selected.title}")
    }

    fun createHud() {
        val id = newHudId.trim()
            .lowercase(Locale.ROOT)

        val title = newHudTitle.trim()

        if (!HudDefinition.isValidId(id)) {
            setStatus("Некорректный ID HUD.", true)
            return
        }

        if (hudList.any { it.id == id }) {
            setStatus("HUD с ID '$id' уже существует.", true)
            return
        }

        val created = HudDefinition.create(
            id = id,
            title = title.ifBlank { id }
        )

        definition = created
        selectedHudId = id
        selectedElementId = created.elements.firstOrNull()?.id

        isNew = true
        hasChanges = true

        showCreateDialog = false
        newHudId = ""
        newHudTitle = ""

        setStatus(
            "Создан новый HUD. Настрой его и нажми «Сохранить»."
        )
    }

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

            setStatus(
                "HUD сохранён: hud/${saved.id}.json"
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения HUD: ${error.message}",
                true
            )
        }
    }

    fun deleteHud() {
        val current = definition ?: return

        try {
            if (isNew) {
                reloadData(null)
                setStatus("Создание HUD отменено.")
            } else {
                val deleted = store.delete(current)

                if (!deleted) {
                    setStatus(
                        "Не удалось удалить HUD.",
                        true
                    )
                } else {
                    reloadData(null)
                    setStatus(
                        "HUD '${current.id}' удалён."
                    )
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

    fun addElement(
        type: HudElementType
    ) {
        val current = definition ?: return

        if (current.elements.size >= HudDefinition.MAX_ELEMENTS) {
            setStatus(
                "Достигнут лимит элементов HUD.",
                true
            )
            return
        }

        val id = nextHudElementId(current)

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

    fun updateSelectedElement(
        transform: (HudElement) -> HudElement
    ) {
        val current = definition ?: return
        val id = selectedElementId ?: return

        val selected = current.elements.firstOrNull {
            it.id == id
        } ?: return

        val updated = transform(selected)

        definition = current.copy(
            elements = current.elements.map { element ->
                if (element.id == id) updated else element
            }
        )

        if (updated.id != id) {
            selectedElementId = updated.id
        }

        hasChanges = true
    }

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

        selectedElementId = remaining.firstOrNull()?.id
        hasChanges = true

        setStatus("Элемент '$id' удалён.")
    }

    val current = definition

    val selectedElement = current?.elements?.firstOrNull {
        it.id == selectedElementId
    }

    val validationIssues = current?.validationIssues().orEmpty()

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
            // HUD LIST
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
                        val active = item.id == selectedHudId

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
                    "Файл: ${current?.let { "hud/${it.id}.json" } ?: "не выбран"}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            // =================================================
            // PREVIEW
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
                            "Экран 640 × 360 · нажми на элемент для выбора",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    Text(
                        current?.anchor?.displayName() ?: "HUD не выбран",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelMedium
                    )
                }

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
                                current.elements.size < HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Прямоугольник")
                    }

                    OutlinedButton(
                        onClick = {
                            addElement(HudElementType.TEXT)
                        },
                        enabled = current != null &&
                                current.elements.size < HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Текст")
                    }

                    OutlinedButton(
                        onClick = {
                            addElement(HudElementType.IMAGE)
                        },
                        enabled = current != null &&
                                current.elements.size < HudDefinition.MAX_ELEMENTS
                    ) {
                        Text("+ Изображение")
                    }

                    Spacer(Modifier.weight(1f))

                    OutlinedButton(
                        onClick = ::removeSelectedElement,
                        enabled = selectedElement != null
                    ) {
                        Text(
                            "Удалить элемент",
                            color = StudioColors.Error
                        )
                    }
                }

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
                        HudPreviewCanvas(
                            definition = current,
                            selectedElementId = selectedElementId,
                            onSelectElement = {
                                selectedElementId = it
                            }
                        )
                    }
                }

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
            // INSPECTOR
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
                    HudPanelInspector(
                        definition = current,
                        onChange = ::updateDefinition
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    HudAnimationInspector(
                        title = "Анимация появления",
                        animation = current.showAnim,
                        onChange = { animation ->
                            updateDefinition {
                                it.copy(showAnim = animation)
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    HudAnimationInspector(
                        title = "Анимация скрытия",
                        animation = current.hideAnim,
                        onChange = { animation ->
                            updateDefinition {
                                it.copy(hideAnim = animation)
                            }
                        }
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Button(
                            onClick = ::saveHud,
                            modifier = Modifier.weight(1f)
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
                                if (isNew) "Отменить" else "Удалить",
                                color = StudioColors.Error
                            )
                        }
                    }
                }
            }
        }

        // =================================================
        // STATUS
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
                Text("Новый HUD")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newHudId,
                        onValueChange = {
                            newHudId = it.lowercase(Locale.ROOT)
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
                        onValueChange = {
                            newHudTitle = it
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
                    element.copy(id = value.lowercase(Locale.ROOT))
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
                        element.copy(visible = visible)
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
                    onChange(element.copy(x = value))
                }
            )

            HudFloatField(
                label = "Y",
                value = element.y,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(element.copy(y = value))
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
                    onChange(element.copy(w = value))
                }
            )

            HudFloatField(
                label = "Высота",
                value = element.h,
                modifier = Modifier.weight(1f),
                onValueChange = { value ->
                    onChange(element.copy(h = value))
                }
            )
        }

        if (element.type != HudElementType.IMAGE) {
            HudColorField(
                label = "Цвет ARGB",
                value = element.color,
                onValueChange = { color ->
                    onChange(element.copy(color = color))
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
                        onChange(element.copy(text = value))
                    }
                )

                HudFloatField(
                    label = "Размер шрифта",
                    value = element.fontSize,
                    onValueChange = { value ->
                        onChange(element.copy(fontSize = value))
                    }
                )
            }

            HudElementType.IMAGE -> {
                HudTextField(
                    label = "Путь изображения",
                    value = element.imagePath,
                    onValueChange = { value ->
                        onChange(element.copy(imagePath = value))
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
            options = listOf("fade", "slide", "scale"),
            optionLabel = {
                when (it) {
                    "fade" -> "Плавное появление"
                    "slide" -> "Сглаженное движение"
                    "scale" -> "Масштабирование"
                    else -> it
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
                    animation.copy(durationMs = duration)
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
// PREVIEW CANVAS
// =========================================================

private data class HudPreviewTransform(
    val scale: Float,
    val screenOrigin: Offset,
    val panelOrigin: Offset
)

private fun calculateHudPreviewTransform(
    viewWidth: Float,
    viewHeight: Float,
    definition: HudDefinition
): HudPreviewTransform {
    val availableWidth = (viewWidth - 32f).coerceAtLeast(1f)
    val availableHeight = (viewHeight - 32f).coerceAtLeast(1f)

    val scale = min(
        availableWidth / HUD_PREVIEW_WIDTH,
        availableHeight / HUD_PREVIEW_HEIGHT
    ).coerceAtLeast(0.01f)

    val screenOrigin = Offset(
        x = (viewWidth - HUD_PREVIEW_WIDTH * scale) / 2f,
        y = (viewHeight - HUD_PREVIEW_HEIGHT * scale) / 2f
    )

    val panelX = when (definition.anchor) {
        HudAnchor.TOP_LEFT,
        HudAnchor.CENTER_LEFT,
        HudAnchor.BOTTOM_LEFT ->
            definition.offsetX

        HudAnchor.TOP_CENTER,
        HudAnchor.CENTER,
        HudAnchor.BOTTOM_CENTER ->
            (HUD_PREVIEW_WIDTH - definition.width) / 2f +
                    definition.offsetX

        HudAnchor.TOP_RIGHT,
        HudAnchor.CENTER_RIGHT,
        HudAnchor.BOTTOM_RIGHT ->
            HUD_PREVIEW_WIDTH - definition.width -
                    definition.offsetX
    }

    val panelY = when (definition.anchor) {
        HudAnchor.TOP_LEFT,
        HudAnchor.TOP_CENTER,
        HudAnchor.TOP_RIGHT ->
            definition.offsetY

        HudAnchor.CENTER_LEFT,
        HudAnchor.CENTER,
        HudAnchor.CENTER_RIGHT ->
            (HUD_PREVIEW_HEIGHT - definition.height) / 2f +
                    definition.offsetY

        HudAnchor.BOTTOM_LEFT,
        HudAnchor.BOTTOM_CENTER,
        HudAnchor.BOTTOM_RIGHT ->
            HUD_PREVIEW_HEIGHT - definition.height -
                    definition.offsetY
    }

    return HudPreviewTransform(
        scale = scale,
        screenOrigin = screenOrigin,
        panelOrigin = Offset(panelX, panelY)
    )
}

@Composable
private fun HudPreviewCanvas(
    definition: HudDefinition,
    selectedElementId: String?,
    onSelectElement: (String?) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(
                definition.id,
                definition.elements,
                definition.anchor,
                definition.offsetX,
                definition.offsetY,
                definition.width,
                definition.height
            ) {
                detectTapGestures { tap ->
                    val transform = calculateHudPreviewTransform(
                        viewWidth = size.width.toFloat(),
                        viewHeight = size.height.toFloat(),
                        definition = definition
                    )

                    val screenX =
                        (tap.x - transform.screenOrigin.x) /
                                transform.scale

                    val screenY =
                        (tap.y - transform.screenOrigin.y) /
                                transform.scale

                    if (
                        screenX !in 0f..HUD_PREVIEW_WIDTH ||
                        screenY !in 0f..HUD_PREVIEW_HEIGHT
                    ) {
                        onSelectElement(null)
                        return@detectTapGestures
                    }

                    val localX =
                        screenX - transform.panelOrigin.x

                    val localY =
                        screenY - transform.panelOrigin.y

                    val hit = definition.elements
                        .asReversed()
                        .firstOrNull { element ->
                            element.visible &&
                                    localX >= element.x &&
                                    localY >= element.y &&
                                    localX <= element.x + element.w &&
                                    localY <= element.y + element.h
                        }

                    onSelectElement(hit?.id)
                }
            }
    ) {
        val transform = calculateHudPreviewTransform(
            viewWidth = size.width,
            viewHeight = size.height,
            definition = definition
        )

        val scale = transform.scale

        val screenWidth = HUD_PREVIEW_WIDTH * scale
        val screenHeight = HUD_PREVIEW_HEIGHT * scale

        val screenLeft = transform.screenOrigin.x
        val screenTop = transform.screenOrigin.y

        // Screen background.
        drawRoundRect(
            color = Color(0xFF11141D),
            topLeft = transform.screenOrigin,
            size = Size(
                screenWidth,
                screenHeight
            ),
            cornerRadius = CornerRadius(7f * scale)
        )

        // Preview grid.
        var gridX = 0f

        while (gridX <= HUD_PREVIEW_WIDTH) {
            val x = screenLeft + gridX * scale

            drawLine(
                color = Color(0xFF252A35),
                start = Offset(x, screenTop),
                end = Offset(x, screenTop + screenHeight),
                strokeWidth = 0.6f
            )

            gridX += 32f
        }

        var gridY = 0f

        while (gridY <= HUD_PREVIEW_HEIGHT) {
            val y = screenTop + gridY * scale

            drawLine(
                color = Color(0xFF252A35),
                start = Offset(screenLeft, y),
                end = Offset(screenLeft + screenWidth, y),
                strokeWidth = 0.6f
            )

            gridY += 32f
        }

        drawRoundRect(
            color = Color(0xFF454A58),
            topLeft = transform.screenOrigin,
            size = Size(
                screenWidth,
                screenHeight
            ),
            cornerRadius = CornerRadius(7f * scale),
            style = Stroke(1f)
        )

        // HUD panel.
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

            val elementSize = Size(
                width = element.w * scale,
                height = element.h * scale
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
                    drawText(
                        textMeasurer = textMeasurer,
                        text = element.text,
                        topLeft = elementOrigin,
                        style = TextStyle(
                            color = Color(element.color),
                            fontSize = (
                                    element.fontSize * scale
                                    ).coerceIn(6f, 44f).sp
                        )
                    )
                }

                HudElementType.IMAGE -> {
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

                    drawText(
                        textMeasurer = textMeasurer,
                        text = "IMAGE",
                        topLeft = Offset(
                            elementOrigin.x + 4f * scale,
                            elementOrigin.y + 4f * scale
                        ),
                        style = TextStyle(
                            color = Color.White,
                            fontSize = (10f * scale).coerceIn(6f, 16f).sp
                        )
                    )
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

private fun nextHudElementId(
    definition: HudDefinition
): String {
    var index = 1

    while (
        definition.elements.any {
            it.id == "element_$index"
        }
    ) {
        index++
    }

    return "element_$index"
}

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
): String =
    String.format(
        Locale.ROOT,
        "#%08X",
        value
    )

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