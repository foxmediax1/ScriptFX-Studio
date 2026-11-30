package net.foxmediax.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.foxmediax.app.npc.NpcDefinition
import net.foxmediax.app.npc.NpcMode
import net.foxmediax.app.npc.NpcModelPreset
import net.foxmediax.app.npc.NpcStore
import java.awt.Desktop
import java.io.File
import java.io.IOException
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

private data class NpcPaneSnapshot(
    val definitions: List<NpcDefinition>,
    val selected: NpcDefinition?,
    val assets: NpcStore.NpcAssetFiles,
    val assetIssues: List<String>
)

private fun emptyNpcAssets() = NpcStore.NpcAssetFiles(
    models = emptyList(),
    animations = emptyList(),
    textures = emptyList(),
    blockbenchProjects = emptyList()
)

@Composable
fun NpcsPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        NpcStore(projectRoot)
    }

    val scope = rememberCoroutineScope()

    var definitions by remember(projectRoot) {
        mutableStateOf(emptyList<NpcDefinition>())
    }

    var selectedId by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var definition by remember(projectRoot) {
        mutableStateOf<NpcDefinition?>(null)
    }

    var assets by remember(projectRoot) {
        mutableStateOf(emptyNpcAssets())
    }

    var assetIssues by remember(projectRoot) {
        mutableStateOf(emptyList<String>())
    }

    var assetsChecked by remember(projectRoot) {
        mutableStateOf(false)
    }

    var dirty by remember(projectRoot) {
        mutableStateOf(false)
    }

    var busy by remember(projectRoot) {
        mutableStateOf(false)
    }

    var message by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var messageIsError by remember(projectRoot) {
        mutableStateOf(false)
    }

    var showUnsavedDialog by remember {
        mutableStateOf(false)
    }

    var showDeleteDialog by remember {
        mutableStateOf(false)
    }

    var pendingAction by remember {
        mutableStateOf<(() -> Unit)?>(null)
    }

    fun setMessage(
        value: String,
        isError: Boolean = false
    ) {
        message = value
        messageIsError = isError
    }

    fun refresh(
        preferredId: String? = selectedId
    ) {
        if (busy) return

        scope.launch {
            busy = true

            try {
                val snapshot = withContext(Dispatchers.IO) {
                    val list = store.list()

                    val targetId = preferredId
                        ?.takeIf { id ->
                            list.any { it.id == id }
                        }
                        ?: list.firstOrNull()?.id

                    val selected = targetId?.let {
                        store.get(it)
                    }

                    val loadedAssets = selected?.let {
                        store.assetFiles(it.id)
                    } ?: emptyNpcAssets()

                    val issues = selected?.let {
                        store.validateAssets(it)
                    } ?: emptyList()

                    NpcPaneSnapshot(
                        definitions = list,
                        selected = selected,
                        assets = loadedAssets,
                        assetIssues = issues
                    )
                }

                definitions = snapshot.definitions
                definition = snapshot.selected
                selectedId = snapshot.selected?.id
                assets = snapshot.assets
                assetIssues = snapshot.assetIssues
                assetsChecked = snapshot.selected != null
                dirty = false

                if (snapshot.selected == null && snapshot.definitions.isEmpty()) {
                    setMessage("В проекте пока нет NPC.")
                } else {
                    message = null
                }
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось загрузить NPC.",
                    isError = true
                )
            } finally {
                busy = false
            }
        }
    }

    fun updateDefinition(
        transform: (NpcDefinition) -> NpcDefinition
    ) {
        val current = definition ?: return

        definition = transform(current)
        dirty = true
        assetsChecked = false
    }

    fun saveCurrent(
        afterSave: (() -> Unit)? = null
    ) {
        val current = definition ?: return

        if (busy) return

        scope.launch {
            busy = true

            try {
                val snapshot = withContext(Dispatchers.IO) {
                    store.save(current)

                    val list = store.list()
                    val loadedAssets = store.assetFiles(current.id)
                    val issues = store.validateAssets(current)

                    NpcPaneSnapshot(
                        definitions = list,
                        selected = current,
                        assets = loadedAssets,
                        assetIssues = issues
                    )
                }

                definitions = snapshot.definitions
                definition = snapshot.selected
                selectedId = snapshot.selected?.id
                assets = snapshot.assets
                assetIssues = snapshot.assetIssues
                assetsChecked = true
                dirty = false

                setMessage(
                    "NPC «${current.displayName}» сохранён."
                )

                busy = false
                afterSave?.invoke()
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось сохранить NPC.",
                    isError = true
                )
                busy = false
            }
        }
    }

    fun runAfterUnsavedCheck(
        action: () -> Unit
    ) {
        if (busy) return

        if (dirty) {
            pendingAction = action
            showUnsavedDialog = true
        } else {
            action()
        }
    }

    fun createNewNpc() {
        runAfterUnsavedCheck {
            var index = 1
            var id: String

            do {
                id = "npc_$index"
                index++
            } while (definitions.any { it.id == id })

            definition = NpcDefinition.create(id).copy(
                displayName = "Новый NPC"
            )

            selectedId = id
            assets = emptyNpcAssets()
            assetIssues = emptyList()
            assetsChecked = false
            dirty = true

            setMessage(
                "Создан новый NPC. Заполни свойства и нажми «Сохранить»."
            )
        }
    }

    fun selectNpc(id: String) {
        if (id == selectedId) return

        runAfterUnsavedCheck {
            refresh(id)
        }
    }

    fun importAsset(
        type: NpcStore.AssetType
    ) {
        val current = definition ?: return

        val picker = when (type) {
            NpcStore.AssetType.MODEL -> chooseNpcFile(
                projectRoot,
                "Выбери модель GeckoLib",
                "JSON-модели GeckoLib",
                "json"
            )

            NpcStore.AssetType.ANIMATION -> chooseNpcFile(
                projectRoot,
                "Выбери анимацию GeckoLib",
                "JSON-анимации GeckoLib",
                "json"
            )

            NpcStore.AssetType.TEXTURE -> chooseNpcFile(
                projectRoot,
                "Выбери текстуру NPC",
                "PNG-текстуры",
                "png"
            )
        } ?: return

        if (busy) return

        scope.launch {
            busy = true

            try {
                val imported = withContext(Dispatchers.IO) {
                    store.importAsset(
                        npcId = current.id,
                        source = picker,
                        type = type
                    )
                }

                val updated = when (type) {
                    NpcStore.AssetType.MODEL -> current.copy(
                        model = imported.reference
                    )

                    NpcStore.AssetType.ANIMATION -> current.copy(
                        animation = imported.reference
                    )

                    NpcStore.AssetType.TEXTURE -> current.copy(
                        texture = imported.reference
                    )
                }

                val loaded = withContext(Dispatchers.IO) {
                    store.assetFiles(current.id) to
                            store.validateAssets(updated)
                }

                definition = updated
                assets = loaded.first
                assetIssues = loaded.second
                assetsChecked = true
                dirty = true

                val action = when (type) {
                    NpcStore.AssetType.MODEL -> "Модель"
                    NpcStore.AssetType.ANIMATION -> "Анимация"
                    NpcStore.AssetType.TEXTURE -> "Текстура"
                }

                setMessage(
                    "$action импортирована: ${imported.file.name}. " +
                            "Сохрани NPC, чтобы записать новую ссылку."
                )
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось импортировать ресурс.",
                    isError = true
                )
            } finally {
                busy = false
            }
        }
    }

    fun importBlockbenchProject() {
        val current = definition ?: return

        val source = chooseNpcFile(
            projectRoot,
            "Выбери исходный проект Blockbench",
            "Проекты Blockbench",
            "bbmodel"
        ) ?: return

        if (busy) return

        scope.launch {
            busy = true

            try {
                val imported = withContext(Dispatchers.IO) {
                    store.importBlockbenchProject(
                        npcId = current.id,
                        source = source
                    )
                }

                val loadedAssets = withContext(Dispatchers.IO) {
                    store.assetFiles(current.id)
                }

                assets = loadedAssets
                setMessage(
                    "Исходник Blockbench сохранён: ${imported.name}."
                )
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось импортировать Blockbench-проект.",
                    isError = true
                )
            } finally {
                busy = false
            }
        }
    }

    fun openBlockbenchProject() {
        val current = definition ?: return

        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    store.blockbenchProject(current.id)
                } ?: throw IOException(
                    "Сначала импортируй исходный файл .bbmodel."
                )

                withContext(Dispatchers.IO) {
                    openWithDesktop(file)
                }

                setMessage(
                    "Исходный проект открыт в приложении, связанном с .bbmodel."
                )
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось открыть Blockbench-проект.",
                    isError = true
                )
            }
        }
    }

    fun openNpcFolder() {
        val current = definition ?: return

        scope.launch {
            try {
                val folder = withContext(Dispatchers.IO) {
                    store.openFolder(current.id)
                }

                withContext(Dispatchers.IO) {
                    openWithDesktop(folder)
                }
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось открыть папку NPC.",
                    isError = true
                )
            }
        }
    }

    fun deleteCurrentNpc() {
        val current = definition ?: return
        if (busy) return

        scope.launch {
            busy = true

            try {
                val deleted = withContext(Dispatchers.IO) {
                    store.delete(current.id)
                }

                if (!deleted) {
                    setMessage("NPC уже отсутствует в проекте.")
                } else {
                    setMessage(
                        "NPC «${current.displayName}» и его папка удалены."
                    )
                }

                busy = false
                refresh(null)
            } catch (error: Exception) {
                setMessage(
                    error.message ?: "Не удалось удалить NPC.",
                    isError = true
                )
                busy = false
            }
        }
    }

    LaunchedEffect(projectRoot) {
        refresh(null)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    "NPC-редактор",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    "Персонажи проекта и ресурсы GeckoLib",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(Modifier.weight(1f))

            OutlinedButton(
                enabled = definition != null && !busy,
                onClick = { openNpcFolder() }
            ) {
                Text("Папка NPC")
            }

            Spacer(Modifier.width(8.dp))

            OutlinedButton(
                enabled = definition != null && !busy,
                onClick = { showDeleteDialog = true }
            ) {
                Text("Удалить")
            }

            Spacer(Modifier.width(8.dp))

            Button(
                enabled = definition != null && dirty && !busy,
                onClick = { saveCurrent() }
            ) {
                Text(
                    when {
                        busy -> "Обработка…"
                        dirty -> "Сохранить"
                        else -> "Сохранено"
                    }
                )
            }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NpcSidebar(
                definitions = definitions,
                selectedId = selectedId,
                enabled = !busy,
                onSelect = ::selectNpc,
                onCreate = ::createNewNpc,
                modifier = Modifier
                    .width(245.dp)
                    .fillMaxHeight()
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                definition?.let { current ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            current.displayName,
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )

                        Spacer(Modifier.width(8.dp))

                        Text(
                            current.id,
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )

                        Spacer(Modifier.weight(1f))

                        if (dirty) {
                            Text(
                                "Есть несохранённые изменения",
                                color = StudioColors.Warning,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NpcAssetsWorkspace(
                            definition = current,
                            assets = assets,
                            busy = busy,
                            onUpdate = ::updateDefinition,
                            onImportAsset = ::importAsset,
                            onImportBlockbench = ::importBlockbenchProject,
                            onOpenBlockbench = ::openBlockbenchProject,
                            modifier = Modifier
                                .weight(1.15f)
                                .fillMaxHeight()
                        )

                        NpcPropertiesPanel(
                            definition = current,
                            assetIssues = if (assetsChecked) {
                                assetIssues
                            } else {
                                emptyList()
                            },
                            assetsChecked = assetsChecked,
                            onUpdate = ::updateDefinition,
                            modifier = Modifier
                                .weight(0.9f)
                                .fillMaxHeight()
                        )
                    }
                } ?: NpcEmptyState(
                    onCreate = ::createNewNpc,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                )
            }
        }

        message?.let {
            Spacer(Modifier.height(8.dp))

            Text(
                text = it,
                color = if (messageIsError) {
                    StudioColors.Error
                } else {
                    StudioColors.TextMuted
                },
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = {
                showUnsavedDialog = false
                pendingAction = null
            },
            title = {
                Text("Несохранённые изменения")
            },
            text = {
                Text(
                    "У текущего NPC есть несохранённые изменения. " +
                            "Сохранить их перед продолжением?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val action = pendingAction

                        saveCurrent {
                            pendingAction = null
                            showUnsavedDialog = false
                            action?.invoke()
                        }
                    }
                ) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            val action = pendingAction

                            dirty = false
                            pendingAction = null
                            showUnsavedDialog = false

                            action?.invoke()
                        }
                    ) {
                        Text("Отбросить")
                    }

                    TextButton(
                        onClick = {
                            pendingAction = null
                            showUnsavedDialog = false
                        }
                    ) {
                        Text("Отмена")
                    }
                }
            }
        )
    }

    if (showDeleteDialog) {
        val current = definition

        AlertDialog(
            onDismissRequest = {
                showDeleteDialog = false
            },
            title = {
                Text("Удалить NPC?")
            },
            text = {
                Text(
                    "Будет удалено определение «${current?.displayName ?: ""}» " +
                            "и его папка с импортированными ресурсами. " +
                            "Это действие нельзя отменить."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && current != null,
                    onClick = {
                        showDeleteDialog = false
                        deleteCurrentNpc()
                    }
                ) {
                    Text(
                        "Удалить",
                        color = MaterialTheme.colorScheme.error
                    )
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
private fun NpcSidebar(
    definitions: List<NpcDefinition>,
    selectedId: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                StudioColors.Panel,
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "ПЕРСОНАЖИ",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.weight(1f))

            Text(
                definitions.size.toString(),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Spacer(Modifier.height(10.dp))

        Button(
            enabled = enabled,
            onClick = onCreate,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("+ Создать NPC")
        }

        Spacer(Modifier.height(10.dp))

        HorizontalDivider(
            color = StudioColors.Border
        )

        Spacer(Modifier.height(8.dp))

        if (definitions.isEmpty()) {
            Text(
                "Список пуст. Создай первого персонажа.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(8.dp)
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(
                    items = definitions,
                    key = { it.id }
                ) { npc ->
                    val selected = npc.id == selectedId

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selected) {
                                    StudioColors.AccentSoft
                                } else {
                                    Color.Transparent
                                },
                                RoundedCornerShape(7.dp)
                            )
                            .clickable(enabled = enabled) {
                                onSelect(npc.id)
                            }
                            .padding(
                                horizontal = 10.dp,
                                vertical = 9.dp
                            )
                    ) {
                        Text(
                            npc.displayName,
                            color = if (selected) {
                                StudioColors.AccentHover
                            } else {
                                StudioColors.Text
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )

                        Text(
                            "${npc.id} · ${npc.mode().label}",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NpcEmptyState(
    onCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "NPC ещё не создан",
            color = StudioColors.Text,
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(8.dp))

        Text(
            "Создай персонажа, чтобы настроить модель, поведение и ресурсы.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(Modifier.height(16.dp))

        Button(onClick = onCreate) {
            Text("Создать первого NPC")
        }
    }
}

@Composable
private fun NpcAssetsWorkspace(
    definition: NpcDefinition,
    assets: NpcStore.NpcAssetFiles,
    busy: Boolean,
    onUpdate: ((NpcDefinition) -> NpcDefinition) -> Unit,
    onImportAsset: (NpcStore.AssetType) -> Unit,
    onImportBlockbench: () -> Unit,
    onOpenBlockbench: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "СЦЕНА И МОДЕЛЬ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                        .background(
                            StudioColors.Background,
                            RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            "3D",
                            color = StudioColors.Accent,
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "Предпросмотр модели",
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.titleSmall
                        )

                        Text(
                            "Модель: ${definition.model}",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )

                        Text(
                            "3D-viewport будет подключён отдельным этапом.",
                            color = StudioColors.TextDisabled,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = onImportBlockbench,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Импорт .bbmodel")
                    }

                    Button(
                        enabled = !busy && assets.blockbenchProjects.isNotEmpty(),
                        onClick = onOpenBlockbench,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Открыть в Blockbench")
                    }
                }

                Text(
                    text = assets.blockbenchProjects.firstOrNull()?.name
                        ?: "Исходный проект Blockbench не импортирован",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "РЕСУРСЫ GECKOLIB",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                NpcAssetReferenceField(
                    title = "Модель",
                    value = definition.model,
                    enabled = !busy,
                    onValueChange = { value ->
                        onUpdate { it.copy(model = value) }
                    },
                    onImport = {
                        onImportAsset(NpcStore.AssetType.MODEL)
                    }
                )

                HorizontalDivider(color = StudioColors.BorderSoft)

                NpcAssetReferenceField(
                    title = "Текстура",
                    value = definition.texture,
                    enabled = !busy,
                    onValueChange = { value ->
                        onUpdate { it.copy(texture = value) }
                    },
                    onImport = {
                        onImportAsset(NpcStore.AssetType.TEXTURE)
                    }
                )

                HorizontalDivider(color = StudioColors.BorderSoft)

                NpcAssetReferenceField(
                    title = "Анимация",
                    value = definition.animation,
                    enabled = !busy,
                    onValueChange = { value ->
                        onUpdate { it.copy(animation = value) }
                    },
                    onImport = {
                        onImportAsset(NpcStore.AssetType.ANIMATION)
                    }
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "ИМПОРТИРОВАННЫЕ ФАЙЛЫ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                AssetFileSummary(
                    title = "Модели",
                    files = assets.models
                )

                AssetFileSummary(
                    title = "Текстуры",
                    files = assets.textures
                )

                AssetFileSummary(
                    title = "Анимации",
                    files = assets.animations
                )
            }
        }
    }
}

@Composable
private fun NpcAssetReferenceField(
    title: String,
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onImport: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            title,
            color = StudioColors.Text,
            style = MaterialTheme.typography.labelLarge
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = MaterialTheme.typography.bodySmall,
                placeholder = {
                    Text("scriptfx:...")
                }
            )

            OutlinedButton(
                enabled = enabled,
                onClick = onImport
            ) {
                Text("Импорт")
            }
        }
    }
}

@Composable
private fun AssetFileSummary(
    title: String,
    files: List<File>
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                color = StudioColors.Text,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(Modifier.weight(1f))

            Text(
                files.size.toString(),
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        if (files.isEmpty()) {
            Text(
                "Нет импортированных файлов",
                color = StudioColors.TextDisabled,
                style = MaterialTheme.typography.labelSmall
            )
        } else {
            files.forEach { file ->
                Text(
                    file.name,
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NpcPropertiesPanel(
    definition: NpcDefinition,
    assetIssues: List<String>,
    assetsChecked: Boolean,
    onUpdate: ((NpcDefinition) -> NpcDefinition) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "ОСНОВНОЕ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = definition.id,
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text("ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = definition.displayName,
                    onValueChange = { value ->
                        onUpdate { it.copy(displayName = value) }
                    },
                    label = { Text("Имя персонажа") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    "Режим взаимодействия",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium
                )

                NpcModeSelector(
                    selected = definition.mode(),
                    onSelect = { mode ->
                        onUpdate {
                            it.copy(defaultMode = mode.id)
                        }
                    }
                )

                OutlinedTextField(
                    value = definition.defaultAnim,
                    onValueChange = { value ->
                        onUpdate { it.copy(defaultAnim = value) }
                    },
                    label = { Text("Анимация по умолчанию") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = definition.interactKey,
                    onValueChange = { value ->
                        onUpdate { it.copy(interactKey = value) }
                    },
                    label = { Text("Клавиша взаимодействия") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = definition.onInteractScript,
                    onValueChange = { value ->
                        onUpdate { it.copy(onInteractScript = value) }
                    },
                    label = { Text("Сценарий взаимодействия") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "ХАРАКТЕРИСТИКИ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    "Здоровье: ${"%.1f".format(definition.maxHealth)}",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.bodySmall
                )

                Slider(
                    value = definition.maxHealth.coerceIn(0.1f, 2048f),
                    onValueChange = { value ->
                        onUpdate { it.copy(maxHealth = value) }
                    },
                    valueRange = 0.1f..2048f
                )

                Text(
                    "Скорость: ${"%.2f".format(definition.speed)}",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.bodySmall
                )

                Slider(
                    value = definition.speed.coerceIn(0f, 1.5f),
                    onValueChange = { value ->
                        onUpdate { it.copy(speed = value) }
                    },
                    valueRange = 0f..1.5f,
                    steps = 14
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = StudioColors.Surface
            ),
            border = BorderStroke(1.dp, StudioColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    "ПОВЕДЕНИЕ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )

                NpcBooleanSetting(
                    title = "Неуязвимость",
                    checked = definition.invulnerable,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(invulnerable = value) }
                    }
                )

                NpcBooleanSetting(
                    title = "Смотреть на игрока",
                    checked = definition.lookAtPlayer,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(lookAtPlayer = value) }
                    }
                )

                NpcBooleanSetting(
                    title = "Гравитация",
                    checked = definition.gravity,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(gravity = value) }
                    }
                )

                NpcBooleanSetting(
                    title = "Столкновения",
                    checked = definition.collide,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(collide = value) }
                    }
                )

                NpcBooleanSetting(
                    title = "Отображать имя",
                    checked = definition.nametag,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(nametag = value) }
                    }
                )

                NpcBooleanSetting(
                    title = "Без звуков",
                    checked = definition.silent,
                    onCheckedChange = { value ->
                        onUpdate { it.copy(silent = value) }
                    }
                )
            }
        }

        NpcValidationPanel(
            definition = definition,
            assetIssues = assetIssues,
            assetsChecked = assetsChecked
        )
    }
}

@Composable
private fun NpcModeSelector(
    selected: NpcMode,
    onSelect: (NpcMode) -> Unit
) {
    var expanded by remember(selected) {
        mutableStateOf(false)
    }

    Box {
        OutlinedButton(
            onClick = {
                expanded = true
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                selected.label,
                modifier = Modifier.weight(1f)
            )

            Text("⌄")
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            },
            modifier = Modifier.background(StudioColors.Surface)
        ) {
            NpcMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Text(
                            mode.label,
                            color = StudioColors.Text
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(mode)
                    }
                )
            }
        }
    }
}

@Composable
private fun NpcBooleanSetting(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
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

@Composable
private fun NpcValidationPanel(
    definition: NpcDefinition,
    assetIssues: List<String>,
    assetsChecked: Boolean
) {
    val definitionIssues = definition.validationIssues()
    val allIssues = definitionIssues + assetIssues

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = StudioColors.Surface
        ),
        border = BorderStroke(1.dp, StudioColors.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                "ПРОВЕРКА NPC",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )

            if (allIssues.isEmpty()) {
                Text(
                    "Ошибок в свойствах не обнаружено.",
                    color = StudioColors.Success,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                allIssues.forEach { issue ->
                    Text(
                        "• $issue",
                        color = StudioColors.Error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (!assetsChecked) {
                Text(
                    "Ссылки на ресурсы будут повторно проверены после сохранения.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

private fun chooseNpcFile(
    initialDirectory: File,
    title: String,
    description: String,
    vararg extensions: String
): File? {
    runCatching {
        UIManager.setLookAndFeel(
            UIManager.getSystemLookAndFeelClassName()
        )
    }

    val chooser = JFileChooser(initialDirectory)

    chooser.dialogTitle = title
    chooser.fileSelectionMode = JFileChooser.FILES_ONLY
    chooser.isAcceptAllFileFilterUsed = false
    chooser.fileFilter = FileNameExtensionFilter(
        description,
        *extensions
    )

    return if (
        chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION
    ) {
        chooser.selectedFile
    } else {
        null
    }
}

private fun openWithDesktop(
    file: File
) {
    if (!Desktop.isDesktopSupported()) {
        throw IOException(
            "Открытие файлов и папок через рабочий стол не поддерживается."
        )
    }

    if (!file.exists()) {
        throw IOException(
            "Файл или папка не найдены: ${file.absolutePath}"
        )
    }

    Desktop.getDesktop().open(file)
}