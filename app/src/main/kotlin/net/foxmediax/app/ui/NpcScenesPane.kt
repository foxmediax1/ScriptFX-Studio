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
        val placement = current.placements.getOrNull(selectedPlacementIndex)
            ?: return

        val updated = current.placements.toMutableList()
        updated[selectedPlacementIndex] = transform(placement)
        selectedScene = current.copy(placements = updated)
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
            setStatus("Сцена с ID '$id' уже существует.", true)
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
            setStatus("NPC '${npc.id}' уже размещён в этой сцене.", true)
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
        setStatus("NPC '${npc.displayName}' добавлен в сцену.")
    }

    fun removePlacement() {
        val current = selectedScene ?: return

        if (selectedPlacementIndex !in current.placements.indices) {
            return
        }

        val updated = current.placements.toMutableList()
        val removed = updated.removeAt(selectedPlacementIndex)

        selectedScene = current.copy(placements = updated)
        selectedPlacementIndex = -1
        setStatus("NPC '${removed.npcId}' удалён из сцены.")
    }

    fun saveScene() {
        val current = selectedScene ?: return
        val knownNpcIds = npcDefinitions.map { it.id }.toSet()

        val issues = sceneStore.validate(current, knownNpcIds)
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
            setStatus("Сцена '${current.name}' сохранена.")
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
        val issues = sceneStore.validate(current, knownNpcIds)

        if (issues.isNotEmpty()) {
            setStatus(
                "Генерация отменена: ${issues.joinToString(" ")}",
                true
            )
            return
        }

        try {
            // Сначала сохраняем исходную сцену, чтобы она соответствовала
            // созданному игровому сценарию.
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
            setStatus("Сцена '${current.name}' удалена.")
        } catch (error: Exception) {
            setStatus(
                "Не удалось удалить сцену: ${error.message}",
                true
            )
        }
    }

    val placement = selectedScene
        ?.placements
        ?.getOrNull(selectedPlacementIndex)

    val selectedNpc = placement?.let { current ->
        npcDefinitions.firstOrNull { it.id == current.npcId }
    }

    val validationIssues = remember(selectedScene, npcDefinitions) {
        selectedScene?.let {
            sceneStore.validate(
                it,
                npcDefinitions.map { npc -> npc.id }.toSet()
            )
        }.orEmpty()
    }

    val generatedScript = remember(selectedScene, validationIssues) {
        val current = selectedScene

        if (current == null || validationIssues.isNotEmpty()) {
            ""
        } else {
            runCatching {
                sceneStore.toScript(current)
            }.getOrDefault("")
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Левая колонка: список сцен.
        Column(
            modifier = Modifier
                .width(225.dp)
                .fillMaxHeight()
                .background(StudioColors.Surface, RoundedCornerShape(10.dp))
                .border(1.dp, StudioColors.Border, RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Сцены",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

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

            HorizontalDivider(color = StudioColors.Border)
            Spacer(Modifier.height(8.dp))

            if (scenes.isEmpty()) {
                Text(
                    "Сохранённых сцен пока нет.",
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
                    scenes.forEach { scene ->
                        val active = selectedScene?.id == scene.id

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (active) StudioColors.AccentSoft
                                    else Color.Transparent,
                                    RoundedCornerShape(7.dp)
                                )
                                .clickable {
                                    selectedScene = scene
                                    selectedPlacementIndex = -1
                                }
                                .padding(9.dp)
                        ) {
                            Text(
                                scene.name,
                                color = if (active) {
                                    StudioColors.AccentHover
                                } else {
                                    StudioColors.Text
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                scene.id,
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                "NPC: ${scene.placements.size}",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            OutlinedButton(
                onClick = ::reloadData,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Обновить")
            }

            OutlinedButton(
                onClick = { showDeleteDialog = true },
                enabled = selectedScene != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Удалить сцену")
            }
        }

        // Центральная колонка: размещения NPC и генерация сценария.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(StudioColors.Surface, RoundedCornerShape(10.dp))
                .border(1.dp, StudioColors.Border, RoundedCornerShape(10.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    selectedScene?.name ?: "Сцена не выбрана",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Spacer(Modifier.weight(1f))

                Button(
                    onClick = ::saveScene,
                    enabled = selectedScene != null
                ) {
                    Text("Сохранить")
                }
            }

            selectedScene?.let { scene ->
                Text(
                    "ID: ${scene.id}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Spacer(Modifier.height(8.dp))

                SceneField(
                    label = "Название сцены",
                    value = scene.name,
                    onValueChange = {
                        updateScene { current ->
                            current.copy(name = it)
                        }
                    }
                )

                Spacer(Modifier.height(12.dp))

                Text(
                    "Добавить NPC",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleSmall
                )

                if (npcDefinitions.isEmpty()) {
                    Text(
                        "Сначала создай NPC во вкладке NPC.",
                        color = StudioColors.Warning,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        var npcMenuExpanded by remember {
                            mutableStateOf(false)
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { npcMenuExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    npcDefinitions.firstOrNull {
                                        it.id == selectedNpcToAdd
                                    }?.let {
                                        "${it.displayName} (${it.id})"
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
                                                Text(npc.displayName)
                                                Text(
                                                    npc.id,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = StudioColors.TextMuted
                                                )
                                            }
                                        },
                                        onClick = {
                                            selectedNpcToAdd = npc.id
                                            npcMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        Button(
                            onClick = ::addNpc,
                            enabled = selectedNpcToAdd.isNotBlank()
                        ) {
                            Text("Добавить")
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    "Размещение NPC",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleSmall
                )

                HorizontalDivider(color = StudioColors.Border)

                if (scene.placements.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "В этой сцене пока нет NPC.",
                            color = StudioColors.TextMuted
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        scene.placements.forEachIndexed { index, item ->
                            val npc = npcDefinitions.firstOrNull {
                                it.id == item.npcId
                            }
                            val active = selectedPlacementIndex == index

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (active) StudioColors.AccentSoft
                                        else StudioColors.SurfaceAlt,
                                        RoundedCornerShape(7.dp)
                                    )
                                    .clickable {
                                        selectedPlacementIndex = index
                                    }
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        npc?.displayName ?: item.npcId,
                                        color = if (active) {
                                            StudioColors.AccentHover
                                        } else {
                                            StudioColors.Text
                                        },
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        "${item.npcId} • ${item.dimension} • " +
                                                "${item.x}, ${item.y}, ${item.z}",
                                        color = StudioColors.TextMuted,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }

                                Text(
                                    item.mode,
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    "Генерируемый ScriptFX-код",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleSmall
                )

                OutlinedTextField(
                    value = generatedScript,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp, max = 150.dp),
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

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = ::generateScenario,
                    enabled = generatedScript.isNotBlank() &&
                            validationIssues.isEmpty(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сохранить сцену и создать сценарий .sfxs")
                }

                Text(
                    "Файл будет создан в scenarios/npc_scene_${scene.id}.sfxs. " +
                            "Существующий файл не перезаписывается.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            } ?: run {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Создай новую сцену или выбери существующую.",
                        color = StudioColors.TextMuted
                    )
                }
            }
        }

        // Правая колонка: свойства выбранного NPC.
        Column(
            modifier = Modifier
                .width(315.dp)
                .fillMaxHeight()
                .background(StudioColors.Surface, RoundedCornerShape(10.dp))
                .border(1.dp, StudioColors.Border, RoundedCornerShape(10.dp))
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Свойства размещения",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleMedium
            )

            if (placement == null) {
                Text(
                    "Выбери NPC в списке сцены, чтобы редактировать его положение и параметры.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text(
                    selectedNpc?.displayName ?: placement.npcId,
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.titleSmall
                )

                Text(
                    "ID: ${placement.npcId}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                SceneField("X", placement.x.toString()) { value ->
                    value.toDoubleOrNull()?.let { number ->
                        updatePlacement { it.copy(x = number) }
                    }
                }

                SceneField("Y", placement.y.toString()) { value ->
                    value.toDoubleOrNull()?.let { number ->
                        updatePlacement { it.copy(y = number) }
                    }
                }

                SceneField("Z", placement.z.toString()) { value ->
                    value.toDoubleOrNull()?.let { number ->
                        updatePlacement { it.copy(z = number) }
                    }
                }

                SceneField("Yaw — поворот", placement.yaw.toString()) { value ->
                    value.toFloatOrNull()?.let { number ->
                        updatePlacement { it.copy(yaw = number) }
                    }
                }

                SceneField("Pitch — наклон", placement.pitch.toString()) { value ->
                    value.toFloatOrNull()?.let { number ->
                        updatePlacement { it.copy(pitch = number) }
                    }
                }

                Text(
                    "Измерение",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                listOf(
                    "overworld" to "Обычный мир",
                    "nether" to "Незер",
                    "end" to "Энд"
                ).forEach { (id, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                updatePlacement {
                                    it.copy(dimension = id)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = placement.dimension == id,
                            onClick = {
                                updatePlacement {
                                    it.copy(dimension = id)
                                }
                            }
                        )
                        Text(
                            label,
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                SceneField("Анимация", placement.animation) { value ->
                    updatePlacement { it.copy(animation = value) }
                }

                Text(
                    "Режим NPC",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                NpcMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                updatePlacement {
                                    it.copy(mode = mode.id)
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = placement.mode == mode.id,
                            onClick = {
                                updatePlacement {
                                    it.copy(mode = mode.id)
                                }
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

                OutlinedButton(
                    onClick = ::removePlacement,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Убрать NPC из сцены")
                }
            }

            if (validationIssues.isNotEmpty()) {
                HorizontalDivider(color = StudioColors.Border)

                Text(
                    "Ошибки проверки",
                    color = StudioColors.Warning,
                    style = MaterialTheme.typography.titleSmall
                )

                validationIssues.forEach { issue ->
                    Text(
                        "• $issue",
                        color = StudioColors.Warning,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else if (selectedScene != null) {
                Text(
                    "Проверка сцены пройдена.",
                    color = StudioColors.Success,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioColors.Panel)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            status,
            color = if (statusIsError) {
                StudioColors.Warning
            } else {
                StudioColors.TextMuted
            },
            style = MaterialTheme.typography.labelSmall
        )
    }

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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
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
                TextButton(onClick = ::createScene) {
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
                Text("Удалить сцену?")
            },
            text = {
                Text(
                    "Сцена «${selectedScene?.name.orEmpty()}» будет удалена из проекта. " +
                            "Определения NPC и их ресурсы останутся без изменений."
                )
            },
            confirmButton = {
                TextButton(onClick = ::deleteScene) {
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
private fun SceneField(
    label: String,
    value: String,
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
            singleLine = true
        )
    }
}