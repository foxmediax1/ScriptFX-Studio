package net.foxmediax.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.foxmediax.app.integration.StudioLaunchContext
import net.foxmediax.app.integration.StudioLaunchContextStore
import net.foxmediax.app.integration.StudioLaunchProjectResolver
import net.foxmediax.app.project.ProjectOpenRecoveryService
import net.foxmediax.app.project.ProjectRecoveryInspector
import net.foxmediax.app.project.ProjectRestoreJournalStore
import net.foxmediax.app.project.ProjectService
import net.foxmediax.app.ui.ProjectWorkspace
import net.foxmediax.app.ui.ScriptFXStudioTheme
import net.foxmediax.app.ui.StudioHome
import net.foxmediax.app.ui.WorkspaceTab
import java.io.File

sealed interface Screen {

    data object Home : Screen

    data class Workspace(
        val openedProject: ProjectService.OpenedProject,
        val initialWorkspace: WorkspaceTab = WorkspaceTab.SCENARIOS
    ) : Screen
}

fun main(args: Array<String>) = application {

    val service = remember {
        ProjectService()
    }

    val openRecoveryService = remember {
        ProjectOpenRecoveryService(
            projectService = service
        )
    }

    val launchResolver = remember {
        StudioLaunchProjectResolver(
            projectService = service
        )
    }

    val launchContextResult = remember {
        runCatching {
            StudioLaunchContextStore.consumeFromArguments(args)
        }
    }

    val scope = rememberCoroutineScope()

    var screen by remember {
        mutableStateOf<Screen>(Screen.Home)
    }

    var openingProject by remember {
        mutableStateOf<File?>(null)
    }

    var recoveryNotice by remember {
        mutableStateOf<String?>(null)
    }

    var openingError by remember {
        mutableStateOf<String?>(null)
    }

    var launchContextError by remember {
        mutableStateOf<String?>(null)
    }

    var failedProject by remember {
        mutableStateOf<File?>(null)
    }

    var failedWorkspace by remember {
        mutableStateOf(WorkspaceTab.SCENARIOS)
    }

    var failedLaunchContext by remember {
        mutableStateOf<StudioLaunchContext?>(null)
    }

    var recoveryInspection by remember {
        mutableStateOf<ProjectRecoveryInspector.Inspection?>(null)
    }

    var recoveryInspectionError by remember {
        mutableStateOf<String?>(null)
    }

    var retryingRecovery by remember {
        mutableStateOf(false)
    }

    // =====================================================
    // OPEN PROJECT
    // =====================================================

    fun openProject(
        root: File,
        initialWorkspace: WorkspaceTab = WorkspaceTab.SCENARIOS,
        launchContext: StudioLaunchContext? = null
    ) {

        if (openingProject != null || retryingRecovery) {
            return
        }

        openingProject = root
        openingError = null
        launchContextError = null
        recoveryNotice = null
        recoveryInspection = null
        recoveryInspectionError = null

        scope.launch {

            try {

                val result = withContext(Dispatchers.IO) {

                    val recoveryResult =
                        openRecoveryService.openProject(root)

                    val openedProject = if (launchContext != null) {
                        launchResolver.bindExportTarget(
                            openedProject = recoveryResult.project,
                            context = launchContext
                        )
                    } else {
                        recoveryResult.project
                    }

                    recoveryResult.copy(
                        project = openedProject
                    )
                }

                screen = Screen.Workspace(
                    openedProject = result.project,
                    initialWorkspace = initialWorkspace
                )

                recoveryNotice = result.recovery?.message

                failedProject = null
                failedWorkspace = WorkspaceTab.SCENARIOS
                failedLaunchContext = null

                recoveryInspection = null
                recoveryInspectionError = null

            } catch (error: Exception) {

                val inspectionResult = withContext(Dispatchers.IO) {
                    runCatching {
                        openRecoveryService.inspectRecovery(root)
                    }
                }

                recoveryInspection = inspectionResult.getOrNull()
                recoveryInspectionError =
                    inspectionResult.exceptionOrNull()?.message

                screen = Screen.Home
                failedProject = root
                failedWorkspace = initialWorkspace
                failedLaunchContext = launchContext

                openingError = error.message
                    ?: "Не удалось безопасно открыть проект."

            } finally {
                openingProject = null
            }
        }
    }

    // =====================================================
    // RETRY EMERGENCY RECOVERY
    // =====================================================

    fun retryEmergencyRecovery(root: File) {

        if (retryingRecovery || openingProject != null) {
            return
        }

        val launchContext = failedLaunchContext
        val initialWorkspace = failedWorkspace

        retryingRecovery = true

        scope.launch {

            try {

                val result = withContext(Dispatchers.IO) {

                    val recoveryResult =
                        openRecoveryService.retryEmergencyRecovery(root)

                    val openedProject = if (launchContext != null) {
                        launchResolver.bindExportTarget(
                            openedProject = recoveryResult.project,
                            context = launchContext
                        )
                    } else {
                        recoveryResult.project
                    }

                    recoveryResult.copy(
                        project = openedProject
                    )
                }

                screen = Screen.Workspace(
                    openedProject = result.project,
                    initialWorkspace = initialWorkspace
                )

                recoveryNotice = result.recovery?.message
                    ?: "Аварийное восстановление завершено."

                openingError = null
                failedProject = null
                failedWorkspace = WorkspaceTab.SCENARIOS
                failedLaunchContext = null

                recoveryInspection = null
                recoveryInspectionError = null

            } catch (error: Exception) {

                openingError = error.message
                    ?: "Не удалось повторить аварийное восстановление."

                val inspectionResult = withContext(Dispatchers.IO) {
                    runCatching {
                        openRecoveryService.inspectRecovery(root)
                    }
                }

                recoveryInspection = inspectionResult.getOrNull()
                recoveryInspectionError =
                    inspectionResult.exceptionOrNull()?.message

                failedProject = root

            } finally {
                retryingRecovery = false
            }
        }
    }

    // =====================================================
    // INITIALIZE FROM MINECRAFT
    // =====================================================

    LaunchedEffect(Unit) {

        if (launchContextResult.isFailure) {

            launchContextError =
                launchContextResult.exceptionOrNull()?.message
                    ?: "Не удалось прочитать контекст запуска Minecraft."

            return@LaunchedEffect
        }

        val context = launchContextResult.getOrNull()
            ?: return@LaunchedEffect

        if (context.projectId.isNullOrBlank()) {

            launchContextError =
                "Minecraft не передал идентификатор проекта. " +
                        "Открой проект в панели ScriptFX и повтори запуск Studio."

            return@LaunchedEffect
        }

        try {

            val prepared = withContext(Dispatchers.IO) {
                launchResolver.prepare(context)
            }

            openProject(
                root = prepared.projectRoot,
                initialWorkspace = prepared.initialWorkspace,
                launchContext = context
            )

        } catch (error: Exception) {

            launchContextError = error.message
                ?: "Не удалось подготовить проект для запуска из Minecraft."
        }
    }

    // =====================================================
    // WINDOW
    // =====================================================

    Window(
        onCloseRequest = ::exitApplication,
        title = "ScriptFX Studio"
    ) {

        ScriptFXStudioTheme {

            when (val currentScreen = screen) {

                Screen.Home -> {

                    StudioHome(
                        service = service,
                        onOpenProject = ::openProject
                    )
                }

                is Screen.Workspace -> {

                    val opened = currentScreen.openedProject

                    ProjectWorkspace(
                        project = opened.manifest,
                        projectRoot = opened.root,
                        initialTab = currentScreen.initialWorkspace,
                        onBackToHome = {
                            screen = Screen.Home
                        }
                    )
                }
            }

            // ================================================
            // PROJECT OPENING
            // ================================================

            openingProject?.let { project ->

                AlertDialog(
                    onDismissRequest = {},
                    title = {
                        Text("Открытие проекта")
                    },
                    text = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator()

                            Text(
                                "Проверяем состояние проекта:\n${project.name}"
                            )
                        }
                    },
                    confirmButton = {}
                )
            }

            // ================================================
            // LAUNCH CONTEXT ERROR
            // ================================================

            launchContextError?.let { message ->

                AlertDialog(
                    onDismissRequest = {
                        launchContextError = null
                    },
                    title = {
                        Text("Интеграция с Minecraft")
                    },
                    text = {
                        Text(message)
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                launchContextError = null
                            }
                        ) {
                            Text("Понятно")
                        }
                    }
                )
            }

            // ================================================
            // RECOVERY ERROR
            // ================================================

            openingError?.let { message ->

                val inspection = recoveryInspection

                val canRetryEmergencyRecovery = inspection?.let {

                    val validState = it.state in setOf(
                        ProjectRestoreJournalStore.State.REPLACING,
                        ProjectRestoreJournalStore.State.ROLLBACK_REQUIRED,
                        ProjectRestoreJournalStore.State.ROLLBACK_FAILED
                    )

                    validState &&
                            it.backupVersionId != null &&
                            it.backupAvailable == true &&
                            (!it.workspaceExists || it.workspaceIsDirectory)

                } == true

                AlertDialog(
                    onDismissRequest = {
                        if (!retryingRecovery) {
                            openingError = null
                            failedProject = null
                            failedWorkspace = WorkspaceTab.SCENARIOS
                            failedLaunchContext = null
                            recoveryInspection = null
                            recoveryInspectionError = null
                        }
                    },
                    title = {
                        Text("Не удалось открыть проект")
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {

                            Text(message)

                            if (retryingRecovery) {

                                HorizontalDivider()

                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator()

                                    Text(
                                        "Повторно восстанавливаем проект " +
                                                "из резервной копии..."
                                    )
                                }
                            }

                            inspection?.let {

                                HorizontalDivider()

                                Text("Диагностика Recovery Journal")

                                Text(
                                    "Состояние операции: ${it.state}"
                                )

                                Text(
                                    "ID операции: ${it.operationId}"
                                )

                                Text(
                                    "Целевая версия: ${it.targetVersionId}"
                                )

                                Text(
                                    "Резервная версия: " +
                                            (it.backupVersionId ?: "отсутствует")
                                )

                                val backupStatus = when (it.backupAvailable) {
                                    true -> "доступна, проверка пройдена"
                                    false -> "не найдена или повреждена"
                                    null -> "ещё не создана"
                                }

                                Text(
                                    "Проверка резервной версии: $backupStatus"
                                )

                                Text(
                                    "Временная папка существует: " +
                                            if (it.workspaceExists) {
                                                "да"
                                            } else {
                                                "нет"
                                            }
                                )

                                if (it.workspaceExists) {

                                    Text(
                                        "Временная папка является директорией: " +
                                                if (it.workspaceIsDirectory) {
                                                    "да"
                                                } else {
                                                    "нет"
                                                }
                                    )
                                }

                                Text(
                                    "Путь временной папки:\n${it.workspacePath}"
                                )
                            }

                            recoveryInspectionError?.let { diagnosticError ->

                                HorizontalDivider()

                                Text(
                                    "Не удалось получить дополнительную " +
                                            "диагностику: $diagnosticError"
                                )
                            }
                        }
                    },
                    confirmButton = {

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {

                            if (canRetryEmergencyRecovery) {

                                TextButton(
                                    enabled = !retryingRecovery,
                                    onClick = {
                                        failedProject?.let {
                                            retryEmergencyRecovery(it)
                                        }
                                    }
                                ) {
                                    Text(
                                        if (retryingRecovery) {
                                            "Восстановление…"
                                        } else {
                                            "Повторить аварийное восстановление"
                                        }
                                    )
                                }
                            }

                            TextButton(
                                enabled = !retryingRecovery,
                                onClick = {

                                    val root = failedProject
                                    val workspace = failedWorkspace
                                    val context = failedLaunchContext

                                    openingError = null
                                    failedProject = null
                                    recoveryInspection = null
                                    recoveryInspectionError = null

                                    if (root != null) {
                                        openProject(
                                            root = root,
                                            initialWorkspace = workspace,
                                            launchContext = context
                                        )
                                    }
                                }
                            ) {
                                Text("Повторить открытие")
                            }
                        }
                    },
                    dismissButton = {

                        TextButton(
                            enabled = !retryingRecovery,
                            onClick = {
                                openingError = null
                                failedProject = null
                                failedWorkspace = WorkspaceTab.SCENARIOS
                                failedLaunchContext = null
                                recoveryInspection = null
                                recoveryInspectionError = null
                            }
                        ) {
                            Text("Назад")
                        }
                    }
                )
            }

            // ================================================
            // SUCCESSFUL RECOVERY NOTICE
            // ================================================

            recoveryNotice?.let { message ->

                AlertDialog(
                    onDismissRequest = {
                        recoveryNotice = null
                    },
                    title = {
                        Text("Проверка восстановления")
                    },
                    text = {
                        Text(message)
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                recoveryNotice = null
                            }
                        ) {
                            Text("Понятно")
                        }
                    }
                )
            }
        }
    }
}