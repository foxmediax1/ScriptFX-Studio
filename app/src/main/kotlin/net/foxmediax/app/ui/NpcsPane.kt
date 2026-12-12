package net.foxmediax.app.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.NpcDefinition
import net.foxmediax.app.npc.NpcMode
import net.foxmediax.app.npc.NpcModelPreset
import net.foxmediax.app.npc.NpcStore
import java.awt.Desktop
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

@Composable
fun NpcsPane(projectRoot: File) {
    val store = remember(projectRoot) {
        NpcStore(projectRoot)
    }

    var npcList by remember(projectRoot) {
        mutableStateOf(runCatching { store.list() }.getOrDefault(emptyList()))
    }

    var selectedId by remember(projectRoot) {
        mutableStateOf(npcList.firstOrNull()?.id)
    }

    var definition by remember(projectRoot) {
        mutableStateOf(
            npcList.firstOrNull() ?: NpcDefinition.create("npc")
        )
    }

    var isNew by remember {
        mutableStateOf(npcList.isEmpty())
    }

    var status by remember {
        mutableStateOf("Редактор NPC готов")
    }

    var statusColor by remember {
        mutableStateOf(StudioColors.TextMuted)
    }

    var propertyTab by remember {
        mutableStateOf(NpcPropertyTab.GENERAL)
    }

    var npcSearchQuery by remember {
        mutableStateOf("")
    }

    var assets by remember(projectRoot) {
        mutableStateOf(
            runCatching {
                selectedId?.let(store::assetFiles)
            }.getOrNull()
        )
    }

    var previewRevision by remember(projectRoot) {
        mutableIntStateOf(0)
    }

    var showDeleteDialog by remember {
        mutableStateOf(false)
    }

    fun setStatus(message: String, error: Boolean = false) {
        status = message
        statusColor = if (error) StudioColors.Error else StudioColors.Success
    }

    fun reloadList(selectId: String? = selectedId) {
        npcList = store.list()
        val selected = npcList.firstOrNull { it.id == selectId }
            ?: npcList.firstOrNull()

        selectedId = selected?.id

        if (selected != null) {
            definition = selected
            isNew = false
            assets = store.assetFiles(selected.id)
            previewRevision++
        } else {
            assets = null
        }
    }

    fun chooseNpc(id: String) {
        val selected = npcList.firstOrNull { it.id == id } ?: return

        selectedId = selected.id
        definition = selected
        isNew = false

        assets = runCatching {
            store.assetFiles(selected.id)
        }.getOrNull()

        previewRevision++

        setStatus("Выбран NPC: ${selected.displayName}")
    }

    fun createNpc() {
        val base = "npc"
        var id = base
        var suffix = 1

        while (npcList.any { it.id == id }) {
            id = "${base}_$suffix"
            suffix++
        }

        definition = NpcDefinition.create(id)
        selectedId = id
        isNew = true
        assets = null
        previewRevision++

        setStatus("Создан новый NPC. Заполни свойства и нажми «Сохранить».")
    }

    fun saveNpc() {
        try {
            val issues = definition.validationIssues()

            if (issues.isNotEmpty()) {
                setStatus(issues.joinToString(" "), true)
                return
            }

            val file = store.save(definition)

            reloadList(definition.id)

            setStatus("NPC сохранён: ${file.name}")
        } catch (error: Exception) {
            setStatus("Ошибка сохранения: ${error.message}", true)
        }
    }

    fun importAsset(type: NpcStore.AssetType) {
        try {
            val chooser = JFileChooser().apply {
                dialogTitle = when (type) {
                    NpcStore.AssetType.MODEL -> "Импорт модели GeckoLib"
                    NpcStore.AssetType.ANIMATION -> "Импорт анимации GeckoLib"
                    NpcStore.AssetType.TEXTURE -> "Импорт текстуры NPC"
                }

                isAcceptAllFileFilterUsed = false

                fileFilter = when (type) {
                    NpcStore.AssetType.MODEL ->
                        FileNameExtensionFilter(
                            "GeckoLib model (*.geo.json, *.json)",
                            "json"
                        )

                    NpcStore.AssetType.ANIMATION ->
                        FileNameExtensionFilter(
                            "GeckoLib animation (*.animation.json, *.json)",
                            "json"
                        )

                    NpcStore.AssetType.TEXTURE ->
                        FileNameExtensionFilter(
                            "PNG texture (*.png)",
                            "png"
                        )
                }
            }

            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
                return
            }

            val source = chooser.selectedFile
            val result = store.importAsset(
                definition.id,
                source,
                type
            )

            definition = when (type) {
                NpcStore.AssetType.MODEL ->
                    definition.copy(model = result.reference)

                NpcStore.AssetType.ANIMATION ->
                    definition.copy(animation = result.reference)

                NpcStore.AssetType.TEXTURE ->
                    definition.copy(texture = result.reference)
            }

            assets = store.assetFiles(definition.id)

            if (type == NpcStore.AssetType.MODEL) {
                previewRevision++
            }

            val replacement = if (result.replacedExisting) {
                " (ресурс заменён)"
            } else {
                ""
            }

            setStatus(
                "Импортировано: ${result.file.name}$replacement. Сохрани NPC."
            )
        } catch (error: Exception) {
            setStatus("Ошибка импорта: ${error.message}", true)
        }
    }

    fun importBlockbench() {
        try {
            val chooser = JFileChooser().apply {
                dialogTitle = "Импорт проекта Blockbench"
                isAcceptAllFileFilterUsed = false

                fileFilter = FileNameExtensionFilter(
                    "Blockbench project (*.bbmodel)",
                    "bbmodel"
                )
            }

            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) {
                return
            }

            val file = store.importBlockbenchProject(
                definition.id,
                chooser.selectedFile
            )

            assets = store.assetFiles(definition.id)

            setStatus("Исходный проект сохранён: ${file.name}")
        } catch (error: Exception) {
            setStatus("Ошибка импорта Blockbench: ${error.message}", true)
        }
    }

    fun openBlockbenchProject() {
        try {
            val file = store.blockbenchProject(definition.id)

            if (file == null) {
                setStatus("Сначала импортируй проект .bbmodel.", true)
                return
            }

            if (!Desktop.isDesktopSupported()) {
                setStatus(
                    "Открытие файлов через рабочий стол не поддерживается.",
                    true
                )
                return
            }

            Desktop.getDesktop().open(file)

            setStatus("Открываем проект Blockbench.")
        } catch (error: Exception) {
            setStatus(
                "Не удалось открыть Blockbench: ${error.message}",
                true
            )
        }
    }

    fun deleteNpc() {
        try {
            if (isNew) {
                reloadList()
                setStatus("Создание NPC отменено.")
            } else {
                store.delete(definition.id)
                reloadList()
                setStatus("NPC удалён.")
            }
        } catch (error: Exception) {
            setStatus("Ошибка удаления: ${error.message}", true)
        }

        showDeleteDialog = false
    }

    val assetIssues = remember(definition, assets) {
        runCatching {
            store.validateAssets(definition)
        }.getOrElse {
            listOf(it.message ?: "Не удалось проверить ресурсы.")
        }
    }

    val previewState = rememberNpcModelPreviewState(
        npcId = definition.id,
        modelReference = definition.model,
        modelFiles = assets?.models.orEmpty(),
        reloadToken = previewRevision
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // LEFT: NPC LIBRARY
        Column(
            modifier = Modifier
                .width(230.dp)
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
                    "NPC",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(Modifier.weight(1f))

                TextButton(onClick = ::createNpc) {
                    Text("+ Создать")
                }
            }

            HorizontalDivider(color = StudioColors.Border)

            Spacer(Modifier.height(8.dp))

            OutlinedTextField(
                value = npcSearchQuery,
                onValueChange = { npcSearchQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = {
                    Text(
                        "Поиск по имени или ID...",
                        color = StudioColors.TextDisabled
                    )
                }
            )

            Spacer(Modifier.height(8.dp))

            val filteredNpcs = npcList.filter { npc ->
                npc.displayName.contains(npcSearchQuery, ignoreCase = true) ||
                        npc.id.contains(npcSearchQuery, ignoreCase = true)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (npcSearchQuery.isBlank()) "ВСЕ ПЕРСОНАЖИ" else "РЕЗУЛЬТАТЫ ПОИСКА",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Spacer(Modifier.weight(1f))

                Text(
                    "${filteredNpcs.size} / ${npcList.size}",
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            HorizontalDivider(color = StudioColors.Border)

            if (filteredNpcs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (npcList.isEmpty()) {
                            "В проекте пока нет NPC.\nСоздай первого персонажа."
                        } else {
                            "По запросу ничего не найдено."
                        },
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    filteredNpcs.forEach { npc ->
                        val selected = npc.id == selectedId

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (selected) StudioColors.AccentSoft
                                    else Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (selected) {
                                        StudioColors.Accent.copy(alpha = 0.48f)
                                    } else {
                                        Color.Transparent
                                    },
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    chooseNpc(npc.id)
                                }
                                .padding(
                                    horizontal = 9.dp,
                                    vertical = 9.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier.size(32.dp),
                                color = if (selected) {
                                    StudioColors.Accent.copy(alpha = 0.18f)
                                } else {
                                    StudioColors.SurfaceAlt
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        npc.displayName.firstOrNull()?.uppercase() ?: "N",
                                        color = if (selected) {
                                            StudioColors.AccentHover
                                        } else {
                                            StudioColors.TextMuted
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }

                            Spacer(Modifier.width(9.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    npc.displayName,
                                    color = if (selected) {
                                        StudioColors.Text
                                    } else {
                                        StudioColors.TextMuted
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )

                                Text(
                                    npc.id,
                                    color = StudioColors.TextDisabled,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1
                                )
                            }

                            if (selected) {
                                Text(
                                    "●",
                                    color = StudioColors.AccentHover,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = { reloadList() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Обновить список")
            }
        }

        // CENTER: MODEL VIEWPORT AND ASSETS
        Column(
            modifier = Modifier
                .weight(1.25f)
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
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Рабочая область NPC",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(Modifier.weight(1f))

                Text(
                    if (isNew) "НОВЫЙ NPC" else "РЕДАКТИРОВАНИЕ",
                    color = StudioColors.Accent,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(
                        StudioColors.Background,
                        RoundedCornerShape(8.dp)
                    )
                    .border(
                        1.dp,
                        StudioColors.BorderSoft,
                        RoundedCornerShape(8.dp)
                    )
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    NpcModelWorkspace(
                        geometry = previewState.geometry,
                        textureFile = resolveNpcTextureFile(
                            textureReference = definition.texture,
                            textureFiles = assets?.textures.orEmpty()
                        ),
                        modelFile = previewState.sourceFile,
                        onModelSaved = { file ->
                            previewRevision++
                            setStatus("Модель сохранена: ${file.name}")
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    val previewMessage = when {
                        previewState.loading ->
                            "Загрузка геометрии модели..."

                        previewState.message != null ->
                            previewState.message

                        else -> null
                    }

                    if (previewMessage != null) {
                        Text(
                            text = previewMessage,
                            color = if (previewState.isError) {
                                StudioColors.Warning
                            } else {
                                StudioColors.TextMuted
                            },
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .background(
                                    StudioColors.Surface.copy(alpha = 0.96f),
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(
                                    horizontal = 10.dp,
                                    vertical = 7.dp
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = ::importBlockbench,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Импортировать .bbmodel")
                    }

                    OutlinedButton(
                        onClick = ::openBlockbenchProject,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Открыть в Blockbench")
                    }
                }

                previewState.geometry?.let { geometry ->
                    Text(
                        text = buildString {
                            append("Геометрия: ")
                            append(geometry.description.identifier)
                            append("  ·  Костей: ")
                            append(geometry.bones.size)
                            append("  ·  Кубов: ")
                            append(geometry.cubeCount)
                        },
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                "Ресурсы NPC",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssetRow(
                    title = "Модели",
                    files = assets?.models.orEmpty(),
                    onImport = {
                        importAsset(NpcStore.AssetType.MODEL)
                    },
                    modifier = Modifier.weight(1f)
                )

                AssetRow(
                    title = "Анимации",
                    files = assets?.animations.orEmpty(),
                    onImport = {
                        importAsset(NpcStore.AssetType.ANIMATION)
                    },
                    modifier = Modifier.weight(1f)
                )

                AssetRow(
                    title = "Текстуры",
                    files = assets?.textures.orEmpty(),
                    onImport = {
                        importAsset(NpcStore.AssetType.TEXTURE)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            if (assets?.blockbenchProjects.orEmpty().isNotEmpty()) {
                Text(
                    "Исходники: ${
                        assets?.blockbenchProjects?.joinToString { it.name }
                    }",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // RIGHT: TAB-BASED NPC INSPECTOR
        Surface(
            modifier = Modifier
                .width(330.dp)
                .fillMaxHeight(),
            color = StudioColors.Panel,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                Text(
                    "Свойства NPC",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    "Параметры выбранного персонажа",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            StudioColors.SurfaceAlt,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    NpcPropertyTab.entries.forEach { tab ->
                        val selected = propertyTab == tab

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(
                                    if (selected) StudioColors.AccentSoft
                                    else Color.Transparent,
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    propertyTab = tab
                                }
                                .padding(
                                    horizontal = 4.dp,
                                    vertical = 9.dp
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                tab.label,
                                color = if (selected) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.TextMuted
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    when (propertyTab) {
                        NpcPropertyTab.GENERAL -> {
                            Text(
                                "ОСНОВНОЕ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            EditorField(
                                "ID",
                                definition.id,
                                enabled = isNew
                            ) {
                                definition = definition.copy(
                                    id = it.lowercase().replace(" ", "_")
                                )
                            }

                            EditorField(
                                "Имя NPC",
                                definition.displayName
                            ) {
                                definition = definition.copy(displayName = it)
                            }

                            HorizontalDivider(color = StudioColors.Border)

                            Text(
                                "РЕСУРСЫ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            EditorField(
                                "Модель",
                                definition.model
                            ) {
                                definition = definition.copy(model = it)
                            }

                            EditorField(
                                "Текстура",
                                definition.texture
                            ) {
                                definition = definition.copy(texture = it)
                            }

                            EditorField(
                                "Анимация",
                                definition.animation
                            ) {
                                definition = definition.copy(animation = it)
                            }

                            HorizontalDivider(color = StudioColors.Border)

                            Text(
                                "ПРЕСЕТ МОДЕЛИ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            NpcModelPreset.entries.forEach { preset ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (definition.model == preset.model) {
                                                StudioColors.AccentSoft
                                            } else {
                                                Color.Transparent
                                            },
                                            RoundedCornerShape(7.dp)
                                        )
                                        .clickable {
                                            definition = definition.copy(
                                                model = preset.model,
                                                texture = preset.texture,
                                                animation = preset.animation
                                            )
                                        }
                                        .padding(horizontal = 5.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = definition.model == preset.model,
                                        onClick = {
                                            definition = definition.copy(
                                                model = preset.model,
                                                texture = preset.texture,
                                                animation = preset.animation
                                            )
                                        }
                                    )

                                    Text(
                                        preset.label,
                                        color = StudioColors.Text,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }

                        NpcPropertyTab.BEHAVIOR -> {
                            Text(
                                "ПОВЕДЕНИЕ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            Text(
                                "Режим",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            NpcMode.entries.forEach { mode ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            definition = definition.copy(defaultMode = mode.id)
                                        }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = definition.defaultMode == mode.id,
                                        onClick = {
                                            definition = definition.copy(defaultMode = mode.id)
                                        }
                                    )

                                    Text(
                                        mode.label,
                                        color = StudioColors.Text,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }

                            HorizontalDivider(color = StudioColors.Border)

                            EditorField(
                                "Анимация по умолчанию",
                                definition.defaultAnim
                            ) {
                                definition = definition.copy(defaultAnim = it)
                            }

                            EditorField(
                                "Клавиша взаимодействия",
                                definition.interactKey
                            ) {
                                definition = definition.copy(interactKey = it)
                            }

                            EditorField(
                                "Сценарий взаимодействия",
                                definition.onInteractScript
                            ) {
                                definition = definition.copy(onInteractScript = it)
                            }

                            EditorField(
                                "Здоровье",
                                definition.maxHealth.toString()
                            ) {
                                it.toFloatOrNull()?.let { value ->
                                    definition = definition.copy(maxHealth = value)
                                }
                            }

                            EditorField(
                                "Скорость",
                                definition.speed.toString()
                            ) {
                                it.toFloatOrNull()?.let { value ->
                                    definition = definition.copy(speed = value)
                                }
                            }
                        }

                        NpcPropertyTab.DISPLAY -> {
                            Text(
                                "ФИЗИКА И ОТОБРАЖЕНИЕ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            NpcToggle(
                                "Неуязвимость",
                                definition.invulnerable
                            ) {
                                definition = definition.copy(invulnerable = it)
                            }

                            NpcToggle(
                                "Смотрит на игрока",
                                definition.lookAtPlayer
                            ) {
                                definition = definition.copy(lookAtPlayer = it)
                            }

                            NpcToggle(
                                "Гравитация",
                                definition.gravity
                            ) {
                                definition = definition.copy(gravity = it)
                            }

                            NpcToggle(
                                "Столкновения",
                                definition.collide
                            ) {
                                definition = definition.copy(collide = it)
                            }

                            NpcToggle(
                                "Отображать имя",
                                definition.nametag
                            ) {
                                definition = definition.copy(nametag = it)
                            }

                            NpcToggle(
                                "Без звуков",
                                definition.silent
                            ) {
                                definition = definition.copy(silent = it)
                            }

                            HorizontalDivider(color = StudioColors.Border)

                            Text(
                                "ПРОВЕРКА РЕСУРСОВ",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )

                            if (assetIssues.isNotEmpty()) {
                                assetIssues.forEach { issue ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                StudioColors.Warning.copy(alpha = 0.09f),
                                                RoundedCornerShape(7.dp)
                                            )
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Text(
                                            "!",
                                            color = StudioColors.Warning,
                                            style = MaterialTheme.typography.labelLarge
                                        )

                                        Spacer(Modifier.width(7.dp))

                                        Text(
                                            issue,
                                            color = StudioColors.Warning,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    color = StudioColors.Success.copy(alpha = 0.10f),
                                    shape = RoundedCornerShape(7.dp)
                                ) {
                                    Text(
                                        "Ресурсы NPC проверены.",
                                        modifier = Modifier.padding(9.dp),
                                        color = StudioColors.Success,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                HorizontalDivider(color = StudioColors.Border)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (isNew) "Отмена" else "Удалить")
                    }

                    Button(
                        onClick = ::saveNpc,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Сохранить")
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioColors.Panel)
            .padding(
                horizontal = 14.dp,
                vertical = 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            status,
            color = statusColor,
            style = MaterialTheme.typography.labelSmall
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
                        "Отменить создание NPC?"
                    } else {
                        "Удалить NPC?"
                    }
                )
            },
            text = {
                Text(
                    if (isNew) {
                        "Несохранённые изменения будут потеряны."
                    } else {
                        "NPC «${definition.displayName}» и его локальные ресурсы будут удалены из проекта."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = ::deleteNpc) {
                    Text(if (isNew) "Отменить" else "Удалить")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                    }
                ) {
                    Text("Назад")
                }
            }
        )
    }
}

private enum class NpcPropertyTab(val label: String) {
    GENERAL("Основное"),
    BEHAVIOR("Поведение"),
    DISPLAY("Отображение")
}

private data class NpcModelPreviewState(
    val geometry: GeckoGeometryLoader.Geometry? = null,
    val sourceFile: File? = null,
    val loading: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

@Composable
private fun rememberNpcModelPreviewState(
    npcId: String,
    modelReference: String,
    modelFiles: List<File>,
    reloadToken: Int
): NpcModelPreviewState {
    val normalizedReference = modelReference.trim()

    val isCustomReference = normalizedReference.startsWith(
        "customs:",
        ignoreCase = true
    )

    val rawAssetName = if (isCustomReference) {
        normalizedReference
            .substringAfter(':')
            .substringAfterLast('/')
            .trim()
    } else {
        null
    }

    val assetName = rawAssetName?.takeIf {
        Regex("^[a-zA-Z0-9_-]{1,64}$").matches(it)
    }

    val modelFile = remember(
        npcId,
        normalizedReference,
        modelFiles,
        reloadToken
    ) {
        assetName?.let { name ->
            modelFiles.firstOrNull { file ->
                file.name.equals("$name.geo.json", ignoreCase = true) ||
                        file.name.equals("$name.json", ignoreCase = true)
            }
        }
    }

    val initialState = when {
        !isCustomReference -> {
            NpcModelPreviewState(
                message = "Для предпросмотра импортируй пользовательскую модель GeckoLib (.geo.json). Встроенные пресеты пока не загружаются в Studio."
            )
        }

        assetName == null -> {
            NpcModelPreviewState(
                message = "Некорректная ссылка на пользовательскую модель.",
                isError = true
            )
        }

        modelFile == null -> {
            NpcModelPreviewState(
                message = "Файл модели '$assetName' не найден в ресурсах этого NPC.",
                isError = true
            )
        }

        else -> {
            NpcModelPreviewState(
                sourceFile = modelFile,
                loading = true
            )
        }
    }

    return produceState(
        initialState,
        npcId,
        normalizedReference,
        modelFile,
        modelFile?.lastModified() ?: 0L,
        modelFile?.length() ?: 0L,
        reloadToken
    ) {
        if (modelFile == null) {
            value = initialState
            return@produceState
        }

        value = NpcModelPreviewState(
            sourceFile = modelFile,
            loading = true
        )

        try {
            val geometry = withContext(Dispatchers.IO) {
                GeckoGeometryLoader.load(modelFile)
                    .geometries
                    .firstOrNull()
                    ?: throw IllegalArgumentException(
                        "Файл модели не содержит геометрий."
                    )
            }

            value = if (geometry.cubeCount == 0) {
                NpcModelPreviewState(
                    geometry = geometry,
                    sourceFile = modelFile,
                    message = "Геометрия загружена, но не содержит кубов.",
                    isError = true
                )
            } else {
                NpcModelPreviewState(
                    geometry = geometry,
                    sourceFile = modelFile
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            value = NpcModelPreviewState(
                sourceFile = modelFile,
                message = error.message
                    ?: "Не удалось загрузить геометрию модели.",
                isError = true
            )
        }
    }.value
}

@Composable
private fun AssetRow(
    title: String,
    files: List<File>,
    onImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = StudioColors.SurfaceAlt,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            StudioColors.BorderSoft
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 10.dp,
                    vertical = 8.dp
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    title,
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1
                )

                Spacer(Modifier.weight(1f))

                Surface(
                    color = StudioColors.AccentSoft,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        files.size.toString(),
                        modifier = Modifier.padding(
                            horizontal = 7.dp,
                            vertical = 2.dp
                        ),
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            Text(
                if (files.isEmpty()) {
                    "Нет файлов"
                } else {
                    files.take(2).joinToString { it.name } +
                            if (files.size > 2) " и ещё ${files.size - 2}" else ""
                },
                modifier = Modifier.heightIn(min = 30.dp),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2
            )

            TextButton(
                onClick = onImport,
                modifier = Modifier
                    .align(Alignment.End)
                    .height(32.dp),
                contentPadding = PaddingValues(
                    horizontal = 8.dp,
                    vertical = 0.dp
                )
            ) {
                Text("Импортировать")
            }
        }
    }
}

@Composable
private fun EditorField(
    label: String,
    value: String,
    enabled: Boolean = true,
    onValueChange: (String) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true
        )
    }
}

@Composable
private fun NpcToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}