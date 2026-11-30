package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.foxmediax.app.project.ProjectVersionMaintenanceHistoryStore
import net.foxmediax.app.project.ProjectVersionRetentionService
import net.foxmediax.app.project.ProjectVersionRetentionSettingsStore
import net.foxmediax.app.project.ProjectVersionRestoreService
import net.foxmediax.app.project.ProjectVersionStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProjectVersionsPane(
    projectRoot: File
) {
    val store = remember(projectRoot) {
        ProjectVersionStore()
    }

    val restoreService = remember(store) {
        ProjectVersionRestoreService(store)
    }

    val retentionService = remember(store) {
        ProjectVersionRetentionService(store)
    }

    val retentionSettingsStore = remember {
        ProjectVersionRetentionSettingsStore()
    }

    val maintenanceHistoryStore = remember {
        ProjectVersionMaintenanceHistoryStore()
    }

    val scope = rememberCoroutineScope()

    // =====================================================
    // SETTINGS STATE
    // =====================================================

    var retentionSettings by remember {
        mutableStateOf(
            ProjectVersionRetentionSettingsStore.Settings()
        )
    }

    var retentionSettingsLoaded by remember {
        mutableStateOf(false)
    }

    var retentionSettingsLoadError by remember {
        mutableStateOf<String?>(null)
    }

    var showRetentionSettingsDialog by remember {
        mutableStateOf(false)
    }

    var keepLatestInput by remember {
        mutableStateOf("10")
    }

    var maxArchiveGiBInput by remember {
        mutableStateOf("5")
    }

    var retentionSettingsValidationError by remember {
        mutableStateOf<String?>(null)
    }

    // =====================================================
    // HISTORY STATE
    // =====================================================

    var maintenanceHistory by remember(projectRoot) {
        mutableStateOf(
            emptyList<ProjectVersionMaintenanceHistoryStore.Entry>()
        )
    }

    var maintenanceHistoryError by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var maintenanceHistoryWarning by remember {
        mutableStateOf<String?>(null)
    }

    var showMaintenanceHistoryDialog by remember {
        mutableStateOf(false)
    }

    // =====================================================
    // VERSION STATE
    // =====================================================

    var versions by remember(projectRoot) {
        mutableStateOf(
            emptyList<ProjectVersionStore.VersionInfo>()
        )
    }

    var protectedVersionIds by remember(projectRoot) {
        mutableStateOf<Set<String>>(emptySet())
    }

    var recoveryProtectionError by remember(projectRoot) {
        mutableStateOf<String?>(null)
    }

    var loading by remember {
        mutableStateOf(true)
    }

    var busy by remember {
        mutableStateOf(false)
    }

    var refreshKey by remember {
        mutableIntStateOf(0)
    }

    var errorMessage by remember {
        mutableStateOf<String?>(null)
    }

    var statusMessage by remember {
        mutableStateOf<String?>(null)
    }

    // =====================================================
    // DIALOG STATE
    // =====================================================

    var showCreateDialog by remember {
        mutableStateOf(false)
    }

    var showRetentionDialog by remember {
        mutableStateOf(false)
    }

    var retentionPlan by remember {
        mutableStateOf<ProjectVersionRetentionService.RetentionPlan?>(null)
    }

    var pendingRestore by remember {
        mutableStateOf<ProjectVersionStore.VersionInfo?>(null)
    }

    var pendingDelete by remember {
        mutableStateOf<ProjectVersionStore.VersionInfo?>(null)
    }

    var versionName by remember {
        mutableStateOf("")
    }

    var versionComment by remember {
        mutableStateOf("")
    }

    // =====================================================
    // LOAD RETENTION SETTINGS
    // =====================================================

    LaunchedEffect(retentionSettingsStore) {
        try {
            val loaded = withContext(Dispatchers.IO) {
                retentionSettingsStore.load()
            }

            retentionSettings = loaded

            keepLatestInput =
                loaded.keepLatestCount.toString()

            maxArchiveGiBInput = (
                    loaded.maxTotalArchiveBytes /
                            ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
                    ).toString()

            retentionSettingsLoaded = true
            retentionSettingsLoadError = null

        } catch (error: Exception) {
            retentionSettingsLoaded = false

            retentionSettingsLoadError = error.message
                ?: "Не удалось загрузить настройки хранения."
        }
    }

    // =====================================================
    // LOAD VERSION LIST
    // =====================================================

    LaunchedEffect(projectRoot, refreshKey) {
        loading = true

        try {
            val result = withContext(Dispatchers.IO) {

                val loadedVersions = store.listVersions(
                    projectRoot
                )

                val protectionResult = runCatching {
                    store.getRecoveryProtectedVersionIds(
                        projectRoot
                    )
                }

                val loadedProtectedIds =
                    protectionResult.getOrNull()
                        ?: loadedVersions.map {
                            it.id
                        }.toSet()

                val protectionError =
                    protectionResult.exceptionOrNull()?.let {
                        it.message
                            ?: "Не удалось проверить Recovery Journal."
                    }

                Triple(
                    loadedVersions,
                    loadedProtectedIds,
                    protectionError
                )
            }

            versions = result.first
            protectedVersionIds = result.second
            recoveryProtectionError = result.third

            errorMessage = null

        } catch (error: Exception) {
            errorMessage = error.message
                ?: "Не удалось загрузить версии проекта."
        } finally {
            loading = false
        }
    }

    // =====================================================
    // LOAD MAINTENANCE HISTORY
    // =====================================================

    LaunchedEffect(projectRoot, refreshKey) {
        try {
            maintenanceHistory = withContext(Dispatchers.IO) {
                maintenanceHistoryStore.load(projectRoot)
            }

            maintenanceHistoryError = null

        } catch (error: Exception) {
            maintenanceHistoryError = error.message
                ?: "Не удалось загрузить историю обслуживания."
        }
    }

    // =====================================================
    // AUTOMATIC RETENTION CHECK
    // =====================================================

    suspend fun checkRetentionAfterNewVersion(
        operationMessage: String,
        trigger: ProjectVersionMaintenanceHistoryStore.Trigger
    ) {
        if (!retentionSettingsLoaded) {
            statusMessage =
                "$operationMessage Проверка политики хранения пропущена: " +
                        "настройки недоступны. Ничего не удалено."
            return
        }

        try {
            val result = withContext(Dispatchers.IO) {
                retentionService.checkAfterVersionCreated(
                    projectRoot = projectRoot,
                    policy = retentionSettings.toPolicy()
                )
            }

            val plan = result.plan

            // Сохраняем результат проверки.
            // Ошибка истории не отменяет проверку политики.

            try {
                withContext(Dispatchers.IO) {
                    maintenanceHistoryStore.recordPolicyCheck(
                        projectRoot = projectRoot,
                        check = result,
                        trigger = trigger
                    )
                }

                maintenanceHistoryWarning = null
                refreshKey++

            } catch (historyError: Exception) {
                maintenanceHistoryWarning =
                    "Проверка политики выполнена, но запись истории " +
                            "не сохранена: " +
                            (historyError.message ?: "неизвестная ошибка")
            }

            if (result.requiresUserReview) {
                retentionPlan = plan
                showRetentionDialog = true

                statusMessage = when {
                    plan.versionsToDelete.isNotEmpty() -> {
                        "$operationMessage По политике хранения найдено " +
                                "${plan.versionsToDeleteCount} старых версий. " +
                                "Проверь список и отдельно подтверди очистку."
                    }

                    plan.exceedsBudgetAfterCleanup -> {
                        "$operationMessage Лимит объёма архивов превышен, " +
                                "но доступных для удаления версий нет. " +
                                "Оставшиеся версии защищены политикой хранения " +
                                "или Recovery Journal."
                    }

                    else -> operationMessage
                }

            } else {
                statusMessage =
                    "$operationMessage Политика хранения соблюдена. " +
                            "Очистка не требуется."
            }

        } catch (error: Exception) {
            errorMessage =
                "$operationMessage Не удалось проверить политику хранения: " +
                        "${error.message ?: "неизвестная ошибка"}. " +
                        "Ни одна версия не была удалена."
        }
    }

    // =====================================================
    // CREATE VERSION
    // =====================================================

    fun createVersion() {
        val name = versionName.trim()

        if (name.isBlank()) {
            errorMessage = "Укажи название версии."
            return
        }

        if (busy) return

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                val created = withContext(Dispatchers.IO) {
                    store.createVersion(
                        projectRoot = projectRoot,
                        name = name,
                        comment = versionComment.trim()
                    )
                }

                showCreateDialog = false
                versionName = ""
                versionComment = ""

                refreshKey++

                checkRetentionAfterNewVersion(
                    operationMessage =
                        "Версия «${created.name}» успешно создана.",
                    trigger =
                        ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED
                )

            } catch (error: Exception) {
                errorMessage = error.message
                    ?: "Не удалось создать версию."
            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // VERIFY VERSION
    // =====================================================

    fun verifyVersion(
        version: ProjectVersionStore.VersionInfo
    ) {
        if (busy) return

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                val valid = withContext(Dispatchers.IO) {
                    store.verifyVersion(
                        projectRoot,
                        version.id
                    )
                }

                statusMessage = if (valid) {
                    "Версия «${version.name}»: архив цел, проверка пройдена."
                } else {
                    "Версия «${version.name}»: проверка не пройдена. " +
                            "Архив повреждён или недоступен."
                }

            } catch (error: Exception) {
                errorMessage = error.message
                    ?: "Не удалось проверить версию."
            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // RESTORE VERSION
    // =====================================================

    fun restoreVersion(
        version: ProjectVersionStore.VersionInfo
    ) {
        if (busy) return

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                val result = withContext(Dispatchers.IO) {
                    restoreService.restoreVersion(
                        projectRoot = projectRoot,
                        versionId = version.id
                    )
                }

                pendingRestore = null
                refreshKey++

                checkRetentionAfterNewVersion(
                    operationMessage =
                        "Восстановлено файлов: ${result.restoredFiles}. " +
                                "Создана автоматическая резервная версия: " +
                                "«${result.backupVersion.name}».",
                    trigger =
                        ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED
                )

            } catch (error: Exception) {
                pendingRestore = null

                errorMessage = error.message
                    ?: "Не удалось восстановить проект."

                refreshKey++

            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // DELETE VERSION
    // =====================================================

    fun deleteVersion(
        version: ProjectVersionStore.VersionInfo
    ) {
        if (busy) return

        if (recoveryProtectionError != null) {
            errorMessage =
                "Удаление заблокировано: не удалось проверить " +
                        "журнал восстановления проекта."
            return
        }

        if (version.id in protectedVersionIds) {
            errorMessage =
                "Эта версия используется незавершённой " +
                        "операцией восстановления и защищена от удаления."
            return
        }

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                // Получаем реальные значения непосредственно перед удалением.

                val deletion = withContext(Dispatchers.IO) {
                    val before = store.listVersions(projectRoot)

                    val beforeBytes = sumArchiveSizes(before)

                    val removed = store.deleteVersion(
                        projectRoot,
                        version.id
                    )

                    val after = store.listVersions(projectRoot)

                    val afterBytes = sumArchiveSizes(after)

                    Triple(
                        removed,
                        VersionStorageSnapshot(
                            count = before.size,
                            bytes = beforeBytes
                        ),
                        VersionStorageSnapshot(
                            count = after.size,
                            bytes = afterBytes
                        )
                    )
                }

                pendingDelete = null

                if (deletion.first) {

                    // Ошибка истории не отменяет успешное удаление.

                    try {
                        withContext(Dispatchers.IO) {
                            maintenanceHistoryStore.recordManualDeletion(
                                projectRoot = projectRoot,
                                version = version,
                                versionCountBefore = deletion.second.count,
                                archiveBytesBefore = deletion.second.bytes,
                                versionCountAfter = deletion.third.count,
                                archiveBytesAfter = deletion.third.bytes
                            )
                        }

                        maintenanceHistoryWarning = null

                    } catch (historyError: Exception) {
                        maintenanceHistoryWarning =
                            "Версия удалена, но запись истории не сохранена: " +
                                    (historyError.message ?: "неизвестная ошибка")
                    }

                    statusMessage =
                        "Версия «${version.name}» удалена."

                    refreshKey++

                } else {
                    errorMessage = "Версия больше не существует."
                    refreshKey++
                }

            } catch (error: Exception) {
                pendingDelete = null

                errorMessage = error.message
                    ?: "Не удалось удалить версию."

                refreshKey++

            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // RETENTION SETTINGS
    // =====================================================

    fun openRetentionSettings() {
        keepLatestInput =
            retentionSettings.keepLatestCount.toString()

        maxArchiveGiBInput = (
                retentionSettings.maxTotalArchiveBytes /
                        ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
                ).toString()

        retentionSettingsValidationError = null
        showRetentionSettingsDialog = true
    }

    fun saveRetentionSettings() {
        val keepLatest = keepLatestInput.trim().toIntOrNull()

        if (
            keepLatest == null ||
            keepLatest !in 1..ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT
        ) {
            retentionSettingsValidationError =
                "Количество версий должно быть от 1 до " +
                        "${ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT}."
            return
        }

        val maxGiB = maxArchiveGiBInput.trim().toLongOrNull()

        if (
            maxGiB == null ||
            maxGiB !in ProjectVersionRetentionSettingsStore.MIN_LIMIT_GIB..
            ProjectVersionRetentionSettingsStore.MAX_LIMIT_GIB
        ) {
            retentionSettingsValidationError =
                "Лимит должен быть от " +
                        "${ProjectVersionRetentionSettingsStore.MIN_LIMIT_GIB} до " +
                        "${ProjectVersionRetentionSettingsStore.MAX_LIMIT_GIB} ГиБ."
            return
        }

        val maxBytes = try {
            Math.multiplyExact(
                maxGiB,
                ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
            )
        } catch (_: ArithmeticException) {
            retentionSettingsValidationError =
                "Указанный размер хранилища слишком велик."
            return
        }

        val newSettings = try {
            ProjectVersionRetentionSettingsStore.Settings(
                keepLatestCount = keepLatest,
                maxTotalArchiveBytes = maxBytes
            )
        } catch (error: IllegalArgumentException) {
            retentionSettingsValidationError =
                error.message ?: "Некорректные настройки хранения."
            return
        }

        if (busy) return

        scope.launch {
            busy = true
            retentionSettingsValidationError = null
            errorMessage = null

            try {
                withContext(Dispatchers.IO) {
                    retentionSettingsStore.save(newSettings)
                }

                retentionSettings = newSettings
                retentionSettingsLoaded = true
                retentionSettingsLoadError = null

                retentionPlan = null
                showRetentionSettingsDialog = false

                statusMessage =
                    "Настройки хранения сохранены. " +
                            "Автоматическое удаление не запускалось."

            } catch (error: Exception) {
                retentionSettingsValidationError =
                    error.message
                        ?: "Не удалось сохранить настройки хранения."
            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // PREVIEW RETENTION
    // =====================================================

    fun previewRetention() {
        if (busy) return

        if (!retentionSettingsLoaded) {
            errorMessage =
                "Очистка заблокирована: настройки хранения недоступны."
            return
        }

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                val plan = withContext(Dispatchers.IO) {
                    retentionService.createPlan(
                        projectRoot = projectRoot,
                        policy = retentionSettings.toPolicy()
                    )
                }

                retentionPlan = plan
                showRetentionDialog = true

            } catch (error: Exception) {
                errorMessage = error.message
                    ?: "Не удалось рассчитать план очистки."
            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // APPLY RETENTION
    // =====================================================

    fun applyRetention() {
        val approvedPlan = retentionPlan ?: return

        if (busy) return

        scope.launch {
            busy = true
            errorMessage = null
            statusMessage = null

            try {
                val result = withContext(Dispatchers.IO) {
                    retentionService.cleanup(
                        projectRoot = projectRoot,
                        approvedPlan = approvedPlan
                    )
                }

                // Записываем операцию отдельно от механизма удаления.

                try {
                    withContext(Dispatchers.IO) {
                        maintenanceHistoryStore.recordCleanup(
                            projectRoot = projectRoot,
                            approvedPlan = approvedPlan,
                            result = result
                        )
                    }

                    maintenanceHistoryWarning = null

                } catch (historyError: Exception) {
                    maintenanceHistoryWarning =
                        "Очистка выполнена, но запись истории не сохранена: " +
                                (historyError.message ?: "неизвестная ошибка")
                }

                showRetentionDialog = false
                retentionPlan = null

                statusMessage = buildString {
                    append("Очистка завершена. Удалено версий: ")
                    append(result.deletedCount)

                    append(". Освобождено: ")
                    append(formatArchiveSize(result.releasedBytes))
                    append(".")

                    if (result.skippedVersions.isNotEmpty()) {
                        appendLine()
                        append("Пропущено версий: ")
                        append(result.skippedVersions.size)
                        append(". Некоторые версии могли быть защищены ")
                        append("или измениться после предварительной проверки.")
                    }

                    if (result.remainingPlan.exceedsBudgetAfterCleanup) {
                        appendLine()
                        append("Лимит объёма всё ещё превышен: ")
                        append("оставшиеся версии защищены политикой ")
                        append("или Recovery Journal.")
                    }
                }

                refreshKey++

            } catch (error: Exception) {
                errorMessage = error.message
                    ?: "Не удалось выполнить очистку версий."

                refreshKey++

            } finally {
                busy = false
            }
        }
    }

    // =====================================================
    // UI
    // =====================================================

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        // =================================================
        // HEADER
        // =================================================

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "Версии проекта",
                    style = MaterialTheme.typography.headlineSmall
                )

                Text(
                    "Сохранённые состояния и восстановление проекта",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                enabled = !busy && !loading,
                onClick = {
                    versionName = "Версия ${
                        SimpleDateFormat(
                            "dd.MM.yyyy HH:mm",
                            Locale.getDefault()
                        ).format(Date())
                    }"

                    versionComment = ""
                    errorMessage = null
                    showCreateDialog = true
                }
            ) {
                Text("+ Создать версию")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    showMaintenanceHistoryDialog = true
                }
            ) {
                Text("История")
            }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    openRetentionSettings()
                }
            ) {
                Text("Настройки хранения")
            }

            OutlinedButton(
                enabled = !busy && !loading && retentionSettingsLoaded,
                onClick = {
                    previewRetention()
                }
            ) {
                Text("Очистка старых")
            }
        }

        HorizontalDivider()

        Text(
            "Перед созданием версии сохрани открытые сценарии. " +
                    "В снимок попадают файлы, записанные на диск. " +
                    "Каталоги .git, .idea, .gradle, build и out не включаются.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )

        // =================================================
        // WARNINGS AND ERRORS
        // =================================================

        recoveryProtectionError?.let { message ->
            Text(
                text = "Удаление версий заблокировано: $message",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        retentionSettingsLoadError?.let { message ->
            Text(
                text = "Настройки хранения не загружены: $message. " +
                        "Очистка отключена до сохранения корректных настроек.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        maintenanceHistoryError?.let { message ->
            Text(
                text = "История обслуживания недоступна: $message",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        maintenanceHistoryWarning?.let { message ->
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        errorMessage?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        statusMessage?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // =================================================
        // VERSION LIST
        // =================================================

        when {
            loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            versions.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Сохранённых версий пока нет",
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            "Создай первую версию, чтобы иметь возможность " +
                                    "вернуться к предыдущему состоянию проекта.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = versions,
                        key = { it.id }
                    ) { version ->

                        val deleteBlockedReason = when {
                            recoveryProtectionError != null ->
                                "Удаление заблокировано: не удалось проверить журнал восстановления."

                            version.id in protectedVersionIds ->
                                "Эта версия используется незавершённой операцией восстановления и защищена от удаления."

                            else -> null
                        }

                        ProjectVersionCard(
                            version = version,
                            enabled = !busy,
                            deleteBlockedReason = deleteBlockedReason,
                            onVerify = {
                                verifyVersion(version)
                            },
                            onRestore = {
                                pendingRestore = version
                            },
                            onDelete = {
                                pendingDelete = version
                            }
                        )
                    }
                }
            }
        }

        // =================================================
        // FOOTER
        // =================================================

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "Всего версий: ${versions.size}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    "Общий объём архивов: ${
                        formatArchiveSize(sumArchiveSizes(versions))
                    }",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            TextButton(
                enabled = !busy && !loading,
                onClick = {
                    refreshKey++
                    statusMessage = null
                    errorMessage = null
                }
            ) {
                Text("Обновить список")
            }
        }
    }

    // =====================================================
    // CREATE VERSION DIALOG
    // =====================================================

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    showCreateDialog = false
                }
            },
            title = {
                Text("Создание версии")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = versionName,
                        onValueChange = {
                            versionName = it
                        },
                        label = {
                            Text("Название версии")
                        },
                        singleLine = true,
                        enabled = !busy
                    )

                    OutlinedTextField(
                        value = versionComment,
                        onValueChange = {
                            versionComment = it
                        },
                        label = {
                            Text("Описание (необязательно)")
                        },
                        minLines = 3,
                        maxLines = 5,
                        enabled = !busy
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && versionName.isNotBlank(),
                    onClick = {
                        createVersion()
                    }
                ) {
                    Text(
                        if (busy) "Создание…" else "Создать"
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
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
    // RETENTION SETTINGS DIALOG
    // =====================================================

    if (showRetentionSettingsDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    showRetentionSettingsDialog = false
                    retentionSettingsValidationError = null
                }
            },
            title = {
                Text("Политика хранения версий")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Эти настройки применяются ко всем проектам Studio. " +
                                "Сохранение настроек не удаляет архивы автоматически."
                    )

                    OutlinedTextField(
                        value = keepLatestInput,
                        onValueChange = {
                            keepLatestInput = it.filter(Char::isDigit)
                            retentionSettingsValidationError = null
                        },
                        label = {
                            Text("Сколько последних версий сохранять")
                        },
                        supportingText = {
                            Text(
                                "От 1 до " +
                                        "${ProjectVersionRetentionSettingsStore.MAX_KEEP_LATEST_COUNT}"
                            )
                        },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number
                        )
                    )

                    OutlinedTextField(
                        value = maxArchiveGiBInput,
                        onValueChange = {
                            maxArchiveGiBInput = it.filter(Char::isDigit)
                            retentionSettingsValidationError = null
                        },
                        label = {
                            Text("Максимальный размер архивов (ГиБ)")
                        },
                        supportingText = {
                            Text(
                                "От ${ProjectVersionRetentionSettingsStore.MIN_LIMIT_GIB} до " +
                                        "${ProjectVersionRetentionSettingsStore.MAX_LIMIT_GIB} ГиБ"
                            )
                        },
                        singleLine = true,
                        enabled = !busy,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number
                        )
                    )

                    retentionSettingsLoadError?.let {
                        Text(
                            "Предыдущие настройки не удалось прочитать. " +
                                    "Сохрани новые значения, чтобы заменить повреждённый файл.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    retentionSettingsValidationError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        saveRetentionSettings()
                    }
                ) {
                    Text(
                        if (busy) "Сохранение…" else "Сохранить"
                    )
                }
            },
            dismissButton = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            val defaults =
                                ProjectVersionRetentionSettingsStore.Settings()

                            keepLatestInput =
                                defaults.keepLatestCount.toString()

                            maxArchiveGiBInput = (
                                    defaults.maxTotalArchiveBytes /
                                            ProjectVersionRetentionSettingsStore.BYTES_PER_GIB
                                    ).toString()

                            retentionSettingsValidationError = null
                        }
                    ) {
                        Text("По умолчанию")
                    }

                    TextButton(
                        enabled = !busy,
                        onClick = {
                            showRetentionSettingsDialog = false
                            retentionSettingsValidationError = null
                        }
                    ) {
                        Text("Отмена")
                    }
                }
            }
        )
    }

    // =====================================================
    // MAINTENANCE HISTORY DIALOG
    // =====================================================

    if (showMaintenanceHistoryDialog) {
        AlertDialog(
            onDismissRequest = {
                showMaintenanceHistoryDialog = false
            },
            title = {
                Text("История обслуживания версий")
            },
            text = {
                when {
                    maintenanceHistoryError != null -> {
                        Text(
                            "Не удалось прочитать историю: " +
                                    maintenanceHistoryError
                        )
                    }

                    maintenanceHistory.isEmpty() -> {
                        Text(
                            "Записей пока нет. Здесь будут отображаться " +
                                    "проверки политики хранения, ручные удаления " +
                                    "и подтверждённые операции очистки."
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 480.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(
                                items = maintenanceHistory,
                                key = { it.id }
                            ) { entry ->

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        entry.operation.displayName(),
                                        style = MaterialTheme.typography.titleSmall
                                    )

                                    Text(
                                        "${formatMaintenanceDate(entry.timestampMillis)} " +
                                                "• ${entry.trigger.displayName()}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall
                                    )

                                    Text(
                                        entry.reason,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(
                                        "Версий: ${entry.versionCountBefore} → " +
                                                "${entry.versionCountAfter}",
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(
                                        "Кандидатов: ${entry.candidateVersionCount}; " +
                                                "удалено: ${entry.deletedVersionCount}; " +
                                                "пропущено: ${entry.skippedVersionCount}",
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(
                                        "Архивы: ${formatArchiveSize(entry.archiveBytesBefore)} → " +
                                                "${formatArchiveSize(entry.archiveBytesAfter)}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(
                                        "Освобождено: ${formatArchiveSize(entry.bytesReleased)}; " +
                                                "защищено: ${entry.protectedVersionCount}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMaintenanceHistoryDialog = false
                    }
                ) {
                    Text("Закрыть")
                }
            }
        )
    }

    // =====================================================
    // RETENTION PREVIEW DIALOG
    // =====================================================

    if (showRetentionDialog && retentionPlan != null) {
        val plan = retentionPlan!!

        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    showRetentionDialog = false
                    retentionPlan = null
                }
            },
            title = {
                Text("Очистка старых версий")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Политика хранения",
                        style = MaterialTheme.typography.titleSmall
                    )

                    Text(
                        "Сохранять последние ${plan.policy.keepLatestCount} версий."
                    )

                    Text(
                        "Максимальный объём архивов: ${
                            formatArchiveSize(
                                plan.policy.maxTotalArchiveBytes
                            )
                        }."
                    )

                    HorizontalDivider()

                    Text(
                        "Текущее состояние",
                        style = MaterialTheme.typography.titleSmall
                    )

                    Text(
                        "Количество версий: ${plan.totalVersionCount}"
                    )

                    Text(
                        "Общий объём: ${formatArchiveSize(plan.totalArchiveBytes)}"
                    )

                    Text(
                        "Версий под защитой Recovery Journal: " +
                                "${plan.protectedVersionCount}"
                    )

                    HorizontalDivider()

                    Text(
                        "Предварительная очистка",
                        style = MaterialTheme.typography.titleSmall
                    )

                    Text(
                        "Будет удалено версий: ${plan.versionsToDeleteCount}"
                    )

                    Text(
                        "Освободится: ${formatArchiveSize(plan.bytesToRelease)}"
                    )

                    Text(
                        "Останется версий: ${plan.projectedVersionCount}"
                    )

                    Text(
                        "Останется архивов на: " +
                                formatArchiveSize(plan.projectedArchiveBytes)
                    )

                    if (plan.versionsToDelete.isNotEmpty()) {
                        HorizontalDivider()

                        Text(
                            "Кандидаты на удаление",
                            style = MaterialTheme.typography.titleSmall
                        )

                        plan.versionsToDelete
                            .take(10)
                            .forEach { version ->
                                Text(
                                    "• ${version.name} — " +
                                            formatArchiveSize(version.archiveSize),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                        if (plan.versionsToDelete.size > 10) {
                            Text(
                                "И ещё ${plan.versionsToDelete.size - 10} версий.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (plan.exceedsBudgetAfterCleanup) {
                        HorizontalDivider()

                        Text(
                            "После очистки лимит всё ещё будет превышен. " +
                                    "Оставшиеся версии защищены политикой хранения " +
                                    "или Recovery Journal.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (plan.versionsToDelete.isEmpty()) {
                        Text(
                            "Нет доступных для удаления версий. " +
                                    "Очистка не требуется или все снимки защищены.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Text(
                        "Удаление выполняется только после подтверждения.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && plan.versionsToDelete.isNotEmpty(),
                    onClick = {
                        applyRetention()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(
                        if (busy) "Очистка…" else "Удалить старые версии"
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        showRetentionDialog = false
                        retentionPlan = null
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // RESTORE CONFIRMATION
    // =====================================================

    pendingRestore?.let { version ->
        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    pendingRestore = null
                }
            },
            title = {
                Text("Восстановить версию?")
            },
            text = {
                Text(
                    "Проект будет возвращён к состоянию «${version.name}». " +
                            "Файлы, появившиеся после создания версии, будут удалены. " +
                            "Перед восстановлением автоматически создаётся " +
                            "резервная версия текущего состояния."
                )
            },
            confirmButton = {
                Button(
                    enabled = !busy,
                    onClick = {
                        restoreVersion(version)
                    }
                ) {
                    Text(
                        if (busy) "Восстановление…" else "Восстановить"
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        pendingRestore = null
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    // =====================================================
    // DELETE CONFIRMATION
    // =====================================================

    pendingDelete?.let { version ->

        val deleteBlockedReason = when {
            recoveryProtectionError != null ->
                "Удаление заблокировано, поскольку не удалось проверить " +
                        "журнал восстановления."

            version.id in protectedVersionIds ->
                "Эта версия используется незавершённой операцией " +
                        "восстановления. Сначала необходимо завершить " +
                        "восстановление проекта."

            else -> null
        }

        AlertDialog(
            onDismissRequest = {
                if (!busy) {
                    pendingDelete = null
                }
            },
            title = {
                Text("Удалить версию?")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Версия «${version.name}» будет удалена без возможности " +
                                "восстановления из этого снимка."
                    )

                    deleteBlockedReason?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !busy && deleteBlockedReason == null,
                    onClick = {
                        deleteVersion(version)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Удалить")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        pendingDelete = null
                    }
                ) {
                    Text("Отмена")
                }
            }
        )
    }
}

// =====================================================
// VERSION CARD
// =====================================================

@Composable
private fun ProjectVersionCard(
    version: ProjectVersionStore.VersionInfo,
    enabled: Boolean,
    deleteBlockedReason: String?,
    onVerify: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        version.name,
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text(
                        formatVersionDate(version.createdAtMillis),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                Text(
                    formatArchiveSize(version.archiveSize),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            if (version.comment.isNotBlank()) {
                Text(
                    version.comment,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            deleteBlockedReason?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    enabled = enabled,
                    onClick = onVerify
                ) {
                    Text("Проверить")
                }

                TextButton(
                    enabled = enabled && deleteBlockedReason == null,
                    onClick = onDelete
                ) {
                    Text(
                        "Удалить",
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    enabled = enabled,
                    onClick = onRestore
                ) {
                    Text("Восстановить")
                }
            }
        }
    }
}

// =====================================================
// STORAGE HELPERS
// =====================================================

private data class VersionStorageSnapshot(
    val count: Int,
    val bytes: Long
)

private fun sumArchiveSizes(
    versions: List<ProjectVersionStore.VersionInfo>
): Long {
    return versions.fold(0L) { total, version ->
        val size = version.archiveSize.coerceAtLeast(0L)

        if (Long.MAX_VALUE - total < size) {
            Long.MAX_VALUE
        } else {
            total + size
        }
    }
}

// =====================================================
// DATE HELPERS
// =====================================================

private fun formatVersionDate(timestamp: Long): String {
    return SimpleDateFormat(
        "dd.MM.yyyy HH:mm:ss",
        Locale.getDefault()
    ).format(Date(timestamp))
}

private fun formatMaintenanceDate(timestamp: Long): String {
    return SimpleDateFormat(
        "dd.MM.yyyy HH:mm:ss",
        Locale.getDefault()
    ).format(Date(timestamp))
}

// =====================================================
// HISTORY LABELS
// =====================================================

private fun ProjectVersionMaintenanceHistoryStore.Operation.displayName(): String {
    return when (this) {
        ProjectVersionMaintenanceHistoryStore.Operation.POLICY_CHECK ->
            "Проверка политики хранения"

        ProjectVersionMaintenanceHistoryStore.Operation.CLEANUP ->
            "Очистка старых версий"

        ProjectVersionMaintenanceHistoryStore.Operation.MANUAL_DELETE ->
            "Ручное удаление версии"
    }
}

private fun ProjectVersionMaintenanceHistoryStore.Trigger.displayName(): String {
    return when (this) {
        ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_CREATED ->
            "После создания версии"

        ProjectVersionMaintenanceHistoryStore.Trigger.VERSION_RESTORED ->
            "После восстановления версии"

        ProjectVersionMaintenanceHistoryStore.Trigger.USER_CONFIRMED_CLEANUP ->
            "По подтверждению пользователя"

        ProjectVersionMaintenanceHistoryStore.Trigger.MANUAL_DELETE ->
            "Ручное действие"
    }
}

// =====================================================
// ARCHIVE SIZE
// =====================================================

private fun formatArchiveSize(bytes: Long): String {
    val safeBytes = bytes.coerceAtLeast(0L)

    return when {
        safeBytes < 1024L ->
            "$safeBytes Б"

        safeBytes < 1024L * 1024L ->
            "%.1f КБ".format(
                Locale.getDefault(),
                safeBytes / 1024.0
            )

        safeBytes < 1024L * 1024L * 1024L ->
            "%.1f МБ".format(
                Locale.getDefault(),
                safeBytes / (1024.0 * 1024.0)
            )

        else ->
            "%.2f ГБ".format(
                Locale.getDefault(),
                safeBytes / (1024.0 * 1024.0 * 1024.0)
            )
    }
}