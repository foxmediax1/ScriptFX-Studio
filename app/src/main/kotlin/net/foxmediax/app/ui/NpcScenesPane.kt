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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.NpcDefinition
import net.foxmediax.app.npc.NpcMode
import net.foxmediax.app.npc.NpcScene
import net.foxmediax.app.npc.NpcScenePlacement
import net.foxmediax.app.npc.NpcSceneScenarioGenerator
import net.foxmediax.app.npc.NpcSceneStore
import net.foxmediax.app.npc.NpcStore
import java.io.File
import java.util.Locale

@Composable
fun NpcScenesPane(
    projectRoot: File
) {
    val sceneStore = remember(projectRoot) {
        NpcSceneStore(projectRoot)
    }

    val npcStore = remember(projectRoot) {
        NpcStore(projectRoot)
    }

    var scenes by remember(projectRoot) {
        mutableStateOf(emptyList<NpcScene>())
    }

    var npcDefinitions by remember(projectRoot) {
        mutableStateOf(emptyList<NpcDefinition>())
    }

    var selectedScene by remember(projectRoot) {
        mutableStateOf<NpcScene?>(null)
    }

    var selectedPlacementIndex by remember(projectRoot) {
        mutableIntStateOf(-1)
    }

    var selectedNpcToAdd by remember(projectRoot) {
        mutableStateOf("")
    }

    var sceneSearchQuery by remember(projectRoot) {
        mutableStateOf("")
    }

    var status by remember(projectRoot) {
        mutableStateOf("Редактор сцен NPC готов.")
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

    var newSceneId by remember {
        mutableStateOf("")
    }

    var newSceneName by remember {
        mutableStateOf("")
    }

    var npcMenuExpanded by remember {
        mutableStateOf(false)
    }

    fun setStatus(
        message: String,
        error: Boolean = false
    ) {
        status = message
        statusIsError = error
    }

    fun reloadData() {
        try {
            npcDefinitions = npcStore.list()
            scenes = sceneStore.list()

            val currentId = selectedScene?.id

            selectedScene = scenes.firstOrNull {
                it.id == currentId
            } ?: scenes.firstOrNull()

            if (selectedScene == null) {
                selectedPlacementIndex = -1
            } else if (
                selectedPlacementIndex !in selectedScene!!.placements.indices
            ) {
                selectedPlacementIndex = -1
            }

            if (npcDefinitions.none { it.id == selectedNpcToAdd }) {
                selectedNpcToAdd = npcDefinitions.firstOrNull()?.id.orEmpty()
            }

            setStatus(
                "Загружено сцен: ${scenes.size}. NPC в проекте: ${npcDefinitions.size}."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось загрузить данные: ${error.message}",
                true
            )
        }
    }

    LaunchedEffect(projectRoot) {
        reloadData()
    }

    fun updateScene(
        transform: (NpcScene) -> NpcScene
    ) {
        val current = selectedScene ?: return
        selectedScene = transform(current)
    }

    fun updatePlacement(
        transform: (NpcScenePlacement) -> NpcScenePlacement
    ) {
        val current = selectedScene ?: return

        val placement = current.placements.getOrNull(
            selectedPlacementIndex
        ) ?: return

        val updated = current.placements.toMutableList()
        updated[selectedPlacementIndex] = transform(placement)

        selectedScene = current.copy(
            placements = updated
        )
    }

    fun createScene() {
        val id = newSceneId.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]"), "_")
            .trim('_', '-')

        val name = newSceneName.trim().ifBlank { id }

        if (id.isBlank()) {
            setStatus("Укажи корректный ID сцены.", true)
            return
        }

        if (scenes.any { it.id == id }) {
            setStatus(
                "Сцена с ID '$id' уже существует.",
                true
            )
            return
        }

        val scene = NpcScene(
            id = id,
            name = name
        )

        val issues = sceneStore.validate(
            scene,
            npcDefinitions.map { it.id }.toSet()
        )

        if (issues.isNotEmpty()) {
            setStatus(issues.joinToString(" "), true)
            return
        }

        selectedScene = scene
        selectedPlacementIndex = -1

        showCreateDialog = false
        newSceneId = ""
        newSceneName = ""

        setStatus("Создана новая сцена. Не забудь сохранить её.")
    }

    fun addNpc() {
        val current = selectedScene

        val npc = npcDefinitions.firstOrNull {
            it.id == selectedNpcToAdd
        }

        if (current == null) {
            setStatus("Сначала выбери или создай сцену.", true)
            return
        }

        if (npc == null) {
            setStatus("Выбранное определение NPC не найдено.", true)
            return
        }

        if (current.placements.any { it.npcId == npc.id }) {
            setStatus(
                "NPC '${npc.id}' уже размещён в этой сцене.",
                true
            )
            return
        }

        val placement = NpcScenePlacement(
            npcId = npc.id,
            animation = npc.defaultAnim,
            mode = npc.defaultMode
        )

        selectedScene = current.copy(
            placements = current.placements + placement
        )

        selectedPlacementIndex = current.placements.size

        setStatus(
            "NPC '${npc.displayName}' добавлен в сцену."
        )
    }

    fun removePlacement() {
        val current = selectedScene ?: return

        if (
            selectedPlacementIndex !in current.placements.indices
        ) {
            return
        }

        val updated = current.placements.toMutableList()
        val removed = updated.removeAt(selectedPlacementIndex)

        selectedScene = current.copy(
            placements = updated
        )

        selectedPlacementIndex = -1

        setStatus(
            "NPC '${removed.npcId}' удалён из сцены."
        )
    }

    fun saveScene() {
        val current = selectedScene ?: return
        val knownNpcIds = npcDefinitions.map { it.id }.toSet()

        val issues = sceneStore.validate(
            current,
            knownNpcIds
        )

        if (issues.isNotEmpty()) {
            setStatus(
                "Сохранение отменено: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            sceneStore.save(current)

            scenes = sceneStore.list()
            selectedScene = sceneStore.get(current.id)

            setStatus(
                "Сцена '${current.name}' сохранена."
            )
        } catch (error: Exception) {
            setStatus(
                "Ошибка сохранения сцены: ${error.message}",
                true
            )
        }
    }

    fun generateScenario() {
        val current = selectedScene ?: run {
            setStatus("Сначала выбери сцену NPC.", true)
            return
        }

        val knownNpcIds = npcDefinitions.map { it.id }.toSet()

        val issues = sceneStore.validate(
            current,
            knownNpcIds
        )

        if (issues.isNotEmpty()) {
            setStatus(
                "Генерация отменена: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            // Сначала сохраняем исходную сцену, чтобы она
            // соответствовала созданному игровому сценарию.
            sceneStore.save(current)

            val generatedFile = NpcSceneScenarioGenerator.generate(
                projectRoot = projectRoot,
                scene = current,
                knownNpcIds = knownNpcIds
            )

            scenes = sceneStore.list()
            selectedScene = sceneStore.get(current.id) ?: current

            val relativePath = runCatching {
                generatedFile.relativeTo(projectRoot).invariantSeparatorsPath
            }.getOrDefault(generatedFile.absolutePath)

            setStatus(
                "Сценарий создан: $relativePath. " +
                        "Он появится в предпросмотре экспорта."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось создать сценарий: ${error.message}",
                true
            )
        }
    }

    fun deleteScene() {
        val current = selectedScene ?: return

        try {
            sceneStore.delete(current.id)

            scenes = sceneStore.list()
            selectedScene = scenes.firstOrNull()
            selectedPlacementIndex = -1

            showDeleteDialog = false

            setStatus(
                "Сцена '${current.name}' удалена."
            )
        } catch (error: Exception) {
            setStatus(
                "Не удалось удалить сцену: ${error.message}",
                true
            )
        }
    }

    val filteredScenes = remember(scenes, sceneSearchQuery) {
        scenes.filter { scene ->
            scene.name.contains(
                sceneSearchQuery,
                ignoreCase = true
            ) || scene.id.contains(
                sceneSearchQuery,
                ignoreCase = true
            )
        }
    }

    val placement = selectedScene
        ?.placements
        ?.getOrNull(selectedPlacementIndex)

    val selectedNpc = placement?.let { current ->
        npcDefinitions.firstOrNull {
            it.id == current.npcId
        }
    }

    val validationIssues = remember(
        selectedScene,
        npcDefinitions
    ) {
        selectedScene?.let {
            sceneStore.validate(
                it,
                npcDefinitions.map { npc -> npc.id }.toSet()
            )
        }.orEmpty()
    }

    val generatedScript = remember(
        selectedScene,
        validationIssues
    ) {
        val current = selectedScene

        if (
            current == null ||
            validationIssues.isNotEmpty()
        ) {
            ""
        } else {
            runCatching {
                sceneStore.toScript(current)
            }.getOrDefault("")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // -------------------------------------------------
            // LEFT: SCENE LIBRARY
            // -------------------------------------------------

            Surface(
                modifier = Modifier
                    .width(235.dp)
                    .fillMaxHeight(),
                color = StudioColors.Surface,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    StudioColors.Border
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(11.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "Библиотека сцен",
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                "Сцены NPC проекта",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        TextButton(
                            onClick = {
                                newSceneId = ""
                                newSceneName = ""
                                showCreateDialog = true
                            }
                        ) {
                            Text("+ Создать")
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = sceneSearchQuery,
                        onValueChange = {
                            sceneSearchQuery = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                "Поиск сцен...",
                                color = StudioColors.TextDisabled
                            )
                        }
                    )

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (sceneSearchQuery.isBlank()) {
                                "ВСЕ СЦЕНЫ"
                            } else {
                                "РЕЗУЛЬТАТЫ"
                            },
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )

                        Spacer(Modifier.weight(1f))

                        Text(
                            "${filteredScenes.size} / ${scenes.size}",
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Spacer(Modifier.height(7.dp))

                    if (filteredScenes.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    if (scenes.isEmpty()) {
                                        "Сцен пока нет"
                                    } else {
                                        "Ничего не найдено"
                                    },
                                    color = StudioColors.Text,
                                    style = MaterialTheme.typography.titleSmall
                                )

                                Text(
                                    if (scenes.isEmpty()) {
                                        "Создай первую сцену NPC."
                                    } else {
                                        "Попробуй изменить поисковый запрос."
                                    },
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            filteredScenes.forEach { scene ->
                                NpcSceneLibraryItem(
                                    scene = scene,
                                    selected = selectedScene?.id == scene.id,
                                    onClick = {
                                        selectedScene = scene
                                        selectedPlacementIndex = -1
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(9.dp))

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Spacer(Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = ::reloadData,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Обновить список")
                    }

                    OutlinedButton(
                        onClick = {
                            showDeleteDialog = true
                        },
                        enabled = selectedScene != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Удалить сцену")
                    }
                }
            }

            // -------------------------------------------------
            // CENTER: SCENE EDITOR
            // -------------------------------------------------

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                color = StudioColors.Surface,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    StudioColors.Border
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                selectedScene?.name ?: "Сцена не выбрана",
                                color = StudioColors.Text,
                                style = MaterialTheme.typography.titleLarge
                            )

                            Text(
                                selectedScene?.let {
                                    "ID: ${it.id}"
                                } ?: "Создай сцену или выбери её в библиотеке",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Spacer(Modifier.weight(1f))

                        OutlinedButton(
                            onClick = ::generateScenario,
                            enabled = generatedScript.isNotBlank() &&
                                    validationIssues.isEmpty() &&
                                    selectedScene != null
                        ) {
                            Text("Создать сценарий")
                        }

                        Spacer(Modifier.width(7.dp))

                        Button(
                            onClick = ::saveScene,
                            enabled = selectedScene != null
                        ) {
                            Text("Сохранить")
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    selectedScene?.let { scene ->
                        // Scene information.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            NpcSceneMetric(
                                title = "NPC",
                                value = scene.placements.size.toString(),
                                modifier = Modifier.weight(1f)
                            )

                            NpcSceneMetric(
                                title = "ПРОВЕРКА",
                                value = if (validationIssues.isEmpty()) {
                                    "Пройдена"
                                } else {
                                    "${validationIssues.size} ошибок"
                                },
                                modifier = Modifier.weight(1f),
                                valueColor = if (validationIssues.isEmpty()) {
                                    StudioColors.Success
                                } else {
                                    StudioColors.Warning
                                }
                            )

                            NpcSceneMetric(
                                title = "КОД",
                                value = if (generatedScript.isBlank()) {
                                    "Не готов"
                                } else {
                                    "Готов"
                                },
                                modifier = Modifier.weight(1f),
                                valueColor = if (generatedScript.isBlank()) {
                                    StudioColors.TextMuted
                                } else {
                                    StudioColors.AccentHover
                                }
                            )
                        }

                        Spacer(Modifier.height(13.dp))

                        SceneField(
                            label = "Название сцены",
                            value = scene.name,
                            onValueChange = {
                                updateScene { current ->
                                    current.copy(name = it)
                                }
                            }
                        )

                        Spacer(Modifier.height(13.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "Размещение персонажей",
                                    color = StudioColors.Text,
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    "Добавляй NPC и настраивай их состав в сцене.",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            if (npcDefinitions.isNotEmpty()) {
                                Box {
                                    OutlinedButton(
                                        onClick = {
                                            npcMenuExpanded = true
                                        }
                                    ) {
                                        Text(
                                            npcDefinitions.firstOrNull {
                                                it.id == selectedNpcToAdd
                                            }?.let {
                                                "Добавить: ${it.displayName}"
                                            } ?: "Выбрать NPC"
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = npcMenuExpanded,
                                        onDismissRequest = {
                                            npcMenuExpanded = false
                                        }
                                    ) {
                                        npcDefinitions.forEach { npc ->
                                            DropdownMenuItem(
                                                text = {
                                                    Column {
                                                        Text(
                                                            npc.displayName,
                                                            color = StudioColors.Text
                                                        )

                                                        Text(
                                                            npc.id,
                                                            color = StudioColors.TextMuted,
                                                            style = MaterialTheme.typography.labelSmall
                                                        )
                                                    }
                                                },
                                                onClick = {
                                                    selectedNpcToAdd = npc.id
                                                    npcMenuExpanded = false
                                                    addNpc()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        if (npcDefinitions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Нет доступных NPC",
                                        color = StudioColors.Text,
                                        style = MaterialTheme.typography.titleSmall
                                    )

                                    Text(
                                        "Сначала создай персонажа во вкладке NPC.",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        } else if (scene.placements.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Сцена пока пустая",
                                        color = StudioColors.Text,
                                        style = MaterialTheme.typography.titleSmall
                                    )

                                    Text(
                                        "Добавь NPC через меню выше.",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                scene.placements.forEachIndexed { index, item ->
                                    val npc = npcDefinitions.firstOrNull {
                                        it.id == item.npcId
                                    }

                                    NpcScenePlacementItem(
                                        name = npc?.displayName ?: item.npcId,
                                        id = item.npcId,
                                        dimension = item.dimension,
                                        x = item.x,
                                        y = item.y,
                                        z = item.z,
                                        mode = item.mode,
                                        selected = selectedPlacementIndex == index,
                                        onClick = {
                                            selectedPlacementIndex = index
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        Spacer(Modifier.height(9.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "Предпросмотр ScriptFX",
                                    color = StudioColors.Text,
                                    style = MaterialTheme.typography.titleSmall
                                )

                                Text(
                                    "Код, который будет создан для этой сцены.",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            Text(
                                if (generatedScript.isBlank()) {
                                    "НЕТ КОДА"
                                } else {
                                    "ГОТОВ"
                                },
                                color = if (generatedScript.isBlank()) {
                                    StudioColors.TextMuted
                                } else {
                                    StudioColors.Success
                                },
                                style = MaterialTheme.typography.labelSmall
                            )
                        }

                        Spacer(Modifier.height(7.dp))

                        OutlinedTextField(
                            value = generatedScript,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(
                                    min = 85.dp,
                                    max = 140.dp
                                ),
                            placeholder = {
                                Text(
                                    if (validationIssues.isNotEmpty()) {
                                        "Исправь ошибки сцены для генерации кода."
                                    } else {
                                        "Добавь NPC для генерации команд."
                                    }
                                )
                            },
                            textStyle = MaterialTheme.typography.bodySmall
                        )

                        Spacer(Modifier.height(7.dp))

                        Text(
                            "Результат будет создан в scenarios/npc_scene_${scene.id}.sfxs. " +
                                    "Существующий файл не перезаписывается.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    } ?: run {
                        Box(
                            modifier = Modifier
                                .fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Сцена не выбрана",
                                    color = StudioColors.Text,
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    "Выбери сцену из библиотеки или создай новую.",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )

                                Button(
                                    onClick = {
                                        newSceneId = ""
                                        newSceneName = ""
                                        showCreateDialog = true
                                    }
                                ) {
                                    Text("Создать сцену")
                                }
                            }
                        }
                    }
                }
            }

            // -------------------------------------------------
            // RIGHT: PLACEMENT INSPECTOR
            // -------------------------------------------------

            Surface(
                modifier = Modifier
                    .width(315.dp)
                    .fillMaxHeight(),
                color = StudioColors.Panel,
                shape = RoundedCornerShape(10.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    StudioColors.Border
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                ) {
                    Text(
                        "Инспектор размещения",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        "Положение и параметры персонажа",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Spacer(Modifier.height(12.dp))

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    if (placement == null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Text(
                                    "Ничего не выбрано",
                                    color = StudioColors.Text,
                                    style = MaterialTheme.typography.titleSmall
                                )

                                Text(
                                    "Выбери NPC в центральном списке, чтобы изменить его положение и параметры.",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                color = StudioColors.AccentSoft,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    Text(
                                        selectedNpc?.displayName ?: placement.npcId,
                                        color = StudioColors.AccentHover,
                                        style = MaterialTheme.typography.titleSmall
                                    )

                                    Text(
                                        placement.npcId,
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }

                            NpcSceneInspectorSection("ПОЗИЦИЯ")

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                SceneField(
                                    label = "X",
                                    value = placement.x.toString(),
                                    modifier = Modifier.weight(1f)
                                ) { value ->
                                    value.toDoubleOrNull()?.let { number ->
                                        updatePlacement {
                                            it.copy(x = number)
                                        }
                                    }
                                }

                                SceneField(
                                    label = "Y",
                                    value = placement.y.toString(),
                                    modifier = Modifier.weight(1f)
                                ) { value ->
                                    value.toDoubleOrNull()?.let { number ->
                                        updatePlacement {
                                            it.copy(y = number)
                                        }
                                    }
                                }

                                SceneField(
                                    label = "Z",
                                    value = placement.z.toString(),
                                    modifier = Modifier.weight(1f)
                                ) { value ->
                                    value.toDoubleOrNull()?.let { number ->
                                        updatePlacement {
                                            it.copy(z = number)
                                        }
                                    }
                                }
                            }

                            NpcSceneInspectorSection("ПОВОРОТ")

                            SceneField(
                                label = "Yaw — поворот",
                                value = placement.yaw.toString()
                            ) { value ->
                                value.toFloatOrNull()?.let { number ->
                                    updatePlacement {
                                        it.copy(yaw = number)
                                    }
                                }
                            }

                            SceneField(
                                label = "Pitch — наклон",
                                value = placement.pitch.toString()
                            ) { value ->
                                value.toFloatOrNull()?.let { number ->
                                    updatePlacement {
                                        it.copy(pitch = number)
                                    }
                                }
                            }

                            NpcSceneInspectorSection("ИЗМЕРЕНИЕ")

                            listOf(
                                "overworld" to "Обычный мир",
                                "nether" to "Незер",
                                "end" to "Энд"
                            ).forEach { (id, label) ->
                                NpcSceneChoice(
                                    label = label,
                                    selected = placement.dimension == id,
                                    onClick = {
                                        updatePlacement {
                                            it.copy(dimension = id)
                                        }
                                    }
                                )
                            }

                            NpcSceneInspectorSection("АНИМАЦИЯ")

                            SceneField(
                                label = "Название анимации",
                                value = placement.animation
                            ) { value ->
                                updatePlacement {
                                    it.copy(animation = value)
                                }
                            }

                            NpcSceneInspectorSection("РЕЖИМ NPC")

                            NpcMode.entries.forEach { mode ->
                                NpcSceneChoice(
                                    label = mode.label,
                                    selected = placement.mode == mode.id,
                                    onClick = {
                                        updatePlacement {
                                            it.copy(mode = mode.id)
                                        }
                                    }
                                )
                            }

                            Spacer(Modifier.height(4.dp))

                            OutlinedButton(
                                onClick = ::removePlacement,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Убрать NPC из сцены")
                            }
                        }
                    }

                    if (validationIssues.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        Text(
                            "ПРОБЛЕМЫ СЦЕНЫ",
                            modifier = Modifier.padding(vertical = 7.dp),
                            color = StudioColors.Warning,
                            style = MaterialTheme.typography.labelSmall
                        )

                        Column(
                            modifier = Modifier
                                .heightIn(max = 125.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            validationIssues.forEach { issue ->
                                Text(
                                    "• $issue",
                                    color = StudioColors.Warning,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    } else if (selectedScene != null) {
                        Spacer(Modifier.height(8.dp))

                        Surface(
                            color = StudioColors.Success.copy(alpha = 0.09f),
                            shape = RoundedCornerShape(7.dp)
                        ) {
                            Text(
                                "Проверка сцены пройдена.",
                                modifier = Modifier.padding(9.dp),
                                color = StudioColors.Success,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // -----------------------------------------------------
        // STATUS BAR
        // -----------------------------------------------------

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioColors.Panel)
                .border(
                    width = 1.dp,
                    color = StudioColors.Border.copy(alpha = 0.6f)
                )
                .padding(
                    horizontal = 14.dp,
                    vertical = 7.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = if (statusIsError) {
                    StudioColors.Error.copy(alpha = 0.13f)
                } else {
                    StudioColors.Success.copy(alpha = 0.10f)
                },
                shape = RoundedCornerShape(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(
                            if (statusIsError) {
                                StudioColors.Error
                            } else {
                                StudioColors.Success
                            },
                            RoundedCornerShape(50)
                        )
                )
            }

            Spacer(Modifier.width(9.dp))

            Text(
                status,
                color = if (statusIsError) {
                    StudioColors.Warning
                } else {
                    StudioColors.TextMuted
                },
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.weight(1f))

            Text(
                "NPC SCENE EDITOR",
                color = StudioColors.TextDisabled,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }

    // ---------------------------------------------------------
    // CREATE SCENE DIALOG
    // ---------------------------------------------------------

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                showCreateDialog = false
            },
            title = {
                Text("Новая сцена NPC")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    SceneField(
                        label = "ID сцены",
                        value = newSceneId,
                        onValueChange = {
                            newSceneId = it.lowercase(Locale.ROOT)
                        }
                    )

                    SceneField(
                        label = "Название",
                        value = newSceneName,
                        onValueChange = {
                            newSceneName = it
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = ::createScene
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

    // ---------------------------------------------------------
    // DELETE SCENE DIALOG
    // ---------------------------------------------------------

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            title = {
                Text("Удалить сцену?")
            },
            text = {
                Text(
                    "Сцена «${selectedScene?.name.orEmpty()}» будет удалена из проекта. " +
                            "Определения NPC и их ресурсы останутся без изменений."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = ::deleteScene
                ) {
                    Text("Удалить")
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
private fun NpcSceneLibraryItem(
    scene: NpcScene,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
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
                width = 1.dp,
                color = if (selected) {
                    StudioColors.Accent.copy(alpha = 0.65f)
                } else {
                    StudioColors.BorderSoft
                },
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                scene.name,
                modifier = Modifier.weight(1f),
                color = if (selected) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.Text
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )

            Text(
                scene.placements.size.toString(),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Spacer(Modifier.height(4.dp))

        Text(
            scene.id,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
        )

        Spacer(Modifier.height(7.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(
                        if (scene.placements.isEmpty()) {
                            StudioColors.TextDisabled
                        } else {
                            StudioColors.Success
                        },
                        RoundedCornerShape(50)
                    )
            )

            Spacer(Modifier.width(6.dp))

            Text(
                if (scene.placements.isEmpty()) {
                    "Пустая сцена"
                } else {
                    "NPC: ${scene.placements.size}"
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun NpcSceneMetric(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = StudioColors.Text
) {
    Surface(
        modifier = modifier,
        color = StudioColors.SurfaceAlt,
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            StudioColors.BorderSoft
        )
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 8.dp
            )
        ) {
            Text(
                title,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.height(3.dp))

            Text(
                value,
                color = valueColor,
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

@Composable
private fun NpcScenePlacementItem(
    name: String,
    id: String,
    dimension: String,
    x: Double,
    y: Double,
    z: Double,
    mode: String,
    selected: Boolean,
    onClick: () -> Unit
) {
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
                width = 1.dp,
                color = if (selected) {
                    StudioColors.Accent.copy(alpha = 0.7f)
                } else {
                    StudioColors.BorderSoft
                },
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                name,
                color = if (selected) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.Text
                },
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )

            Text(
                id,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )

            Spacer(Modifier.height(5.dp))

            Text(
                "X: $x    Y: $y    Z: $z",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Spacer(Modifier.width(8.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            NpcSceneSmallTag(dimension)

            Text(
                mode,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun NpcSceneSmallTag(
    value: String
) {
    Surface(
        color = StudioColors.AccentSoft,
        shape = RoundedCornerShape(5.dp)
    ) {
        Text(
            value,
            modifier = Modifier.padding(
                horizontal = 7.dp,
                vertical = 4.dp
            ),
            color = StudioColors.AccentHover,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun NpcSceneInspectorSection(
    title: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Spacer(Modifier.width(8.dp))

        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = StudioColors.Border
        )
    }
}

@Composable
private fun NpcSceneChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (selected) {
                    StudioColors.AccentSoft
                } else {
                    Color.Transparent
                },
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = 5.dp,
                vertical = 1.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick
        )

        Text(
            label,
            color = if (selected) {
                StudioColors.AccentHover
            } else {
                StudioColors.Text
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun SceneField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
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
            singleLine = true
        )
    }
}