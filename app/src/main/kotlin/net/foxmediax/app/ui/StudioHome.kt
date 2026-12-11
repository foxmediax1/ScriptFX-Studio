package net.foxmediax.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.app.project.ProjectService
import java.io.File

// =========================================================
// STUDIO HOME
// =========================================================

@Composable
fun StudioHome(
    service: ProjectService,
    onOpenProject: (File) -> Unit
) {
    var projects by remember {
        mutableStateOf(service.listProjects())
    }

    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var createError by remember { mutableStateOf<String?>(null) }
    var homeError by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        runCatching {
            service.listProjects()
        }.onSuccess { updated ->
            projects = updated
            homeError = null
        }.onFailure { error ->
            homeError = error.message
                ?: "Не удалось обновить список проектов."
        }
    }

    val filteredProjects = remember(projects, searchQuery) {
        if (searchQuery.isBlank()) {
            projects
        } else {
            projects.filter { project ->
                project.name.contains(
                    searchQuery.trim(),
                    ignoreCase = true
                ) || project.absolutePath.contains(
                    searchQuery.trim(),
                    ignoreCase = true
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0B1118),
                        Color(0xFF0D1721),
                        Color(0xFF101923)
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = 32.dp,
                    vertical = 24.dp
                ),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            HomeBrandHeader(
                onRefresh = ::refresh
            )

            // PAGE HEADER

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Рабочее пространство",
                        style = MaterialTheme.typography.headlineLarge,
                        color = StudioColors.Text
                    )

                    Text(
                        text = "Создавай игровые миры, сценарии и персонажей.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = StudioColors.TextMuted
                    )
                }

                Button(
                    onClick = {
                        createError = null
                        newName = ""
                        showCreate = true
                    },
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(
                        horizontal = 20.dp,
                        vertical = 13.dp
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )

                    Spacer(Modifier.width(9.dp))
                    Text("Создать проект")
                }
            }

            // WELCOME CARD

            HomeWelcomeCard()

            // PROJECTS HEADER

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Мои проекты",
                            style = MaterialTheme.typography.titleLarge,
                            color = StudioColors.Text
                        )

                        Surface(
                            shape = CircleShape,
                            color = StudioColors.SurfaceAlt
                        ) {
                            Text(
                                text = projects.size.toString(),
                                modifier = Modifier.padding(
                                    horizontal = 9.dp,
                                    vertical = 4.dp
                                ),
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Text(
                        text = "Выбери проект, чтобы продолжить работу.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioColors.TextMuted
                    )
                }

                Spacer(Modifier.weight(1f))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.width(280.dp),
                    singleLine = true,
                    placeholder = {
                        Text("Поиск проектов…")
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = StudioColors.TextMuted
                        )
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = StudioColors.Accent,
                        unfocusedBorderColor = StudioColors.Border,
                        focusedContainerColor = StudioColors.Surface,
                        unfocusedContainerColor = StudioColors.Surface
                    )
                )
            }

            // ERRORS

            homeError?.let { message ->
                HomeMessage(
                    message = message,
                    color = StudioColors.Error
                )
            }

            // PROJECT LIST

            when {
                projects.isEmpty() -> {
                    HomeEmptyState(
                        modifier = Modifier.weight(1f),
                        title = "Здесь пока пусто",
                        description = "Создай свой первый проект ScriptFX, " +
                                "чтобы начать работу.",
                        actionLabel = "Создать первый проект",
                        onAction = {
                            createError = null
                            newName = ""
                            showCreate = true
                        }
                    )
                }

                filteredProjects.isEmpty() -> {
                    HomeEmptyState(
                        modifier = Modifier.weight(1f),
                        title = "Ничего не найдено",
                        description = "Попробуй изменить поисковый запрос.",
                        actionLabel = "Очистить поиск",
                        onAction = {
                            searchQuery = ""
                        }
                    )
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(
                            items = filteredProjects,
                            key = { it.absolutePath }
                        ) { project ->
                            ProjectCard(
                                project = project,
                                onClick = {
                                    onOpenProject(project)
                                }
                            )
                        }
                    }
                }
            }

            HomeFooter(
                projectCount = projects.size
            )
        }
    }

    // CREATE PROJECT DIALOG

    if (showCreate) {
        AlertDialog(
            onDismissRequest = {
                showCreate = false
                createError = null
            },
            shape = MaterialTheme.shapes.large,
            containerColor = StudioColors.PanelRaised,
            title = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "Новый проект",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleLarge
                    )

                    Text(
                        text = "Создай рабочее пространство ScriptFX.",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = {
                            newName = it
                            createError = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text("Название проекта")
                        },
                        placeholder = {
                            Text("Например, My Adventure")
                        },
                        singleLine = true,
                        isError = createError != null,
                        shape = MaterialTheme.shapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = StudioColors.Accent,
                            unfocusedBorderColor = StudioColors.Border
                        )
                    )

                    createError?.let { error ->
                        Text(
                            text = error,
                            color = StudioColors.Error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newName.trim()

                        if (name.isBlank()) {
                            createError = "Введи название проекта."
                            return@Button
                        }

                        runCatching {
                            service.createProject(name)
                        }.onSuccess { opened ->
                            showCreate = false
                            newName = ""
                            createError = null
                            homeError = null

                            refresh()
                            onOpenProject(opened.root)
                        }.onFailure { error ->
                            createError = error.message
                                ?: "Не удалось создать проект."
                        }
                    }
                ) {
                    Text("Создать")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showCreate = false
                        createError = null
                    }
                ) {
                    Text(
                        text = "Отмена",
                        color = StudioColors.TextMuted
                    )
                }
            }
        )
    }
}

// =========================================================
// BRAND HEADER
// =========================================================

@Composable
private fun HomeBrandHeader(
    onRefresh: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF62C6E5),
                                    Color(0xFF287A9B)
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "FX",
                        color = Color(0xFF071923),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.8).sp
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "ScriptFX",
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleLarge
                    )

                    Text(
                        text = "STUDIO",
                        color = StudioColors.Accent,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 2.sp
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Surface(
                shape = CircleShape,
                color = StudioColors.Surface,
                border = BorderStroke(
                    1.dp,
                    StudioColors.Border
                )
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 13.dp,
                        vertical = 8.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(
                                StudioColors.Success,
                                CircleShape
                            )
                    )

                    Text(
                        text = "Локальная среда",
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            IconButton(
                onClick = onRefresh
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Обновить список проектов",
                    tint = StudioColors.TextMuted
                )
            }
        }

        HorizontalDivider(
            color = StudioColors.BorderSoft
        )
    }
}

// =========================================================
// WELCOME CARD
// =========================================================

@Composable
private fun HomeWelcomeCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF142433)
        ),
        border = BorderStroke(
            1.dp,
            Color(0xFF25485C)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 26.dp,
                    vertical = 22.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Text(
                    text = "Твоя мастерская игровых историй",
                    color = Color(0xFFE8F5FA),
                    style = MaterialTheme.typography.headlineMedium
                )

                Text(
                    text = "Создавай сценарии, проектируй NPC, собирай квесты " +
                            "и управляй игровыми событиями в одном месте.",
                    color = Color(0xFFA8C1D0),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.width(24.dp))

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "SCRIPT  /  BUILD  /  PLAY",
                    color = StudioColors.Accent,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.3.sp
                )

                Text(
                    text = "SCRIPTFX WORKSPACE",
                    color = Color(0xFF7796A8),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

// =========================================================
// PROJECT CARD
// =========================================================

@Composable
private fun ProjectCard(
    project: File,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(13.dp),
        colors = CardDefaults.cardColors(
            containerColor = StudioColors.Surface
        ),
        border = BorderStroke(
            1.dp,
            StudioColors.BorderSoft
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 16.dp,
                    vertical = 15.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(11.dp),
                color = StudioColors.AccentSoft
            ) {
                Box(
                    contentAlignment = Alignment.Center
                ) {
                    FolderGlyph(
                        modifier = Modifier.size(22.dp),
                        tint = StudioColors.AccentHover
                    )
                }
            }

            Spacer(Modifier.width(15.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = project.name,
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = project.absolutePath,
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(14.dp))

            Text(
                text = "Открыть",
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelLarge
            )

            Spacer(Modifier.width(8.dp))

            Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = null,
                tint = StudioColors.Accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// =========================================================
// CUSTOM FOLDER GLYPH
// =========================================================

@Composable
private fun FolderGlyph(
    modifier: Modifier = Modifier,
    tint: Color
) {
    Canvas(modifier = modifier) {
        val folderWidth = size.width
        val folderHeight = size.height

        // Folder tab.
        drawRoundRect(
            color = tint.copy(alpha = 0.78f),
            topLeft = Offset(
                x = folderWidth * 0.09f,
                y = folderHeight * 0.12f
            ),
            size = Size(
                width = folderWidth * 0.48f,
                height = folderHeight * 0.30f
            ),
            cornerRadius = CornerRadius(
                x = folderWidth * 0.09f,
                y = folderWidth * 0.09f
            )
        )

        // Main folder body.
        drawRoundRect(
            color = tint,
            topLeft = Offset(
                x = folderWidth * 0.05f,
                y = folderHeight * 0.31f
            ),
            size = Size(
                width = folderWidth * 0.90f,
                height = folderHeight * 0.57f
            ),
            cornerRadius = CornerRadius(
                x = folderWidth * 0.12f,
                y = folderWidth * 0.12f
            )
        )
    }
}

// =========================================================
// EMPTY STATE
// =========================================================

@Composable
private fun HomeEmptyState(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = StudioColors.Surface.copy(alpha = 0.65f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FolderGlyph(
                modifier = Modifier.size(38.dp),
                tint = StudioColors.TextMuted
            )

            Text(
                text = title,
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleLarge
            )

            Text(
                text = description,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(Modifier.height(4.dp))

            OutlinedButton(
                onClick = onAction
            ) {
                Text(actionLabel)
            }
        }
    }
}

// =========================================================
// MESSAGE
// =========================================================

@Composable
private fun HomeMessage(
    message: String,
    color: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = color.copy(alpha = 0.10f),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(
            1.dp,
            color.copy(alpha = 0.35f)
        )
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(12.dp),
            color = color,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// =========================================================
// FOOTER
// =========================================================

@Composable
private fun HomeFooter(
    projectCount: Int
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            color = StudioColors.BorderSoft
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = 3.dp,
                    bottom = 1.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SCRIPTFX STUDIO",
                color = StudioColors.Accent,
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp
            )

            Spacer(Modifier.width(12.dp))

            Text(
                text = "Рабочая среда",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.weight(1f))

            Text(
                text = "Проектов: $projectCount",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.width(14.dp))

            Text(
                text = "ScriptFX",
                color = StudioColors.TextDisabled,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}