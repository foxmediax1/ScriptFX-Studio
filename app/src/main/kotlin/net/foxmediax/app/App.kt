package net.foxmediax.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import net.foxmediax.app.project.ProjectOpenRecoveryService
import net.foxmediax.app.project.ProjectRecoveryInspector
import net.foxmediax.app.project.ProjectService
import net.foxmediax.app.ui.ProjectWorkspace
import net.foxmediax.app.ui.ScriptFXStudioTheme
import net.foxmediax.app.ui.StudioHome
import java.io.File

sealed interface Screen {

    data object Home : Screen

    data class Workspace(
        val openedProject: ProjectService.OpenedProject
    ) : Screen
}

fun main() = application {

    val service = remember {
        ProjectService()
    }

    val openRecoveryService = remember {
        ProjectOpenRecoveryService(
            projectService = service
        )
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

    var failedProject by remember {
        mutableStateOf<File?>(null)
    }

    var recoveryInspection by remember {
        mutableStateOf<ProjectRecoveryInspector.Inspection?>(null)
    }

    var recoveryInspectionError by remember {
        mutableStateOf<String?>(null)
    }

    fun openProject(root: File) {

        if (openingProject != null) {
            return
        }

        openingProject = root
        openingError = null
        recoveryNotice = null
        recoveryInspection = null
        recoveryInspectionError = null

        scope.launch {

            try {

                val result = withContext(Dispatchers.IO) {
                    openRecoveryService.openProject(root)
                }

                screen = Screen.Workspace(
                    result.project
                )

                recoveryNotice = result.recovery?.message
                failedProject = null

                recoveryInspection = null
                recoveryInspectionError = null

            } catch (error: Exception) {

                // Если открытие не удалось, отдельно пытаемся
                // получить безопасную read-only диагностику.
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

                openingError = error.message
                    ?: "Не удалось безопасно открыть проект."

            } finally {
                openingProject = null
            }
        }
    }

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
            // RECOVERY ERROR
            // ================================================

            openingError?.let { message ->

                AlertDialog(
                    onDismissRequest = {
                        openingError = null
                        failedProject = null
                        recoveryInspection = null
                        recoveryInspectionError = null
                    },
                    title = {
                        Text("Не удалось открыть проект")
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {

                            Text(message)

                            recoveryInspection?.let { inspection ->

                                HorizontalDivider()

                                Text("Диагностика Recovery Journal")

                                Text(
                                    "Состояние операции: ${inspection.state}"
                                )

                                Text(
                                    "ID операции: ${inspection.operationId}"
                                )

                                Text(
                                    "Целевая версия: ${inspection.targetVersionId}"
                                )

                                val backupStatus = when (
                                    inspection.backupAvailable
                                ) {
                                    true -> "доступна, проверка пройдена"
                                    false -> "не найдена или повреждена"
                                    null -> "ещё не создана"
                                }

                                Text(
                                    "Резервная версия: " +
                                            (inspection.backupVersionId
                                                ?: "отсутствует")
                                )

                                Text(
                                    "Проверка резервной версии: $backupStatus"
                                )

                                Text(
                                    "Временная папка существует: " +
                                            if (inspection.workspaceExists) {
                                                "да"
                                            } else {
                                                "нет"
                                            }
                                )

                                if (inspection.workspaceExists) {
                                    Text(
                                        "Временная папка является директорией: " +
                                                if (inspection.workspaceIsDirectory) {
                                                    "да"
                                                } else {
                                                    "нет"
                                                }
                                    )
                                }

                                Text(
                                    "Путь временной папки:\n${inspection.workspacePath}"
                                )
                            }

                            recoveryInspectionError?.let { diagnosticError ->
                                HorizontalDivider()

                                Text(
                                    "Не удалось получить дополнительную диагностику: " +
                                            diagnosticError
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {

                                val root = failedProject

                                openingError = null
                                failedProject = null
                                recoveryInspection = null
                                recoveryInspectionError = null

                                if (root != null) {
                                    openProject(root)
                                }
                            }
                        ) {
                            Text("Повторить")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                openingError = null
                                failedProject = null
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