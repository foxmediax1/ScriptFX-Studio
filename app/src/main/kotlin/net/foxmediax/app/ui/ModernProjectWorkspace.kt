package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.app.project.ProjectAutoExportWatcher
import java.io.File

// =========================================================
// MODERN PROJECT WORKSPACE
// =========================================================

@Composable
fun ModernProjectWorkspace(
    projectRoot: File,
    onBackToHome: () -> Unit,
    initialTab: WorkspaceTab = WorkspaceTab.SCENARIOS
) {

    val autoExportWatcher = remember(projectRoot) {
        ProjectAutoExportWatcher(projectRoot)
    }

    DisposableEffect(autoExportWatcher) {
        autoExportWatcher.start()

        onDispose {
            autoExportWatcher.close()
        }
    }

    var tab by remember(projectRoot, initialTab) {
        mutableStateOf(initialTab)
    }

    var navigationFileName by remember {
        mutableStateOf<String?>(null)
    }

    var navigationNodeId by remember {
        mutableStateOf<String?>(null)
    }

    val editorTabs = listOf(
        WorkspaceTab.SCENARIOS,
        WorkspaceTab.NPC,
        WorkspaceTab.NPC_SCENES,
        WorkspaceTab.QUESTS,
        WorkspaceTab.TRIGGERS,
        WorkspaceTab.CUTSCENES,
        WorkspaceTab.HUD,
        WorkspaceTab.PARTICLES
    )

    val projectTabs = listOf(
        WorkspaceTab.SETTINGS,
        WorkspaceTab.VERSIONS
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioColors.Background)
    ) {

        // TOP PROJECT HEADER

        WorkspaceHeader(
            projectRoot = projectRoot,
            onBackToHome = onBackToHome
        )

        // MAIN WORKSPACE

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {

            WorkspaceSidebar(
                selected = tab,
                editorTabs = editorTabs,
                projectTabs = projectTabs,
                onSelected = { selected ->
                    tab = selected
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f)
                    .background(StudioColors.Canvas)
            ) {

                WorkspaceEditorHeader(
                    tab = tab
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(StudioColors.Canvas)
                ) {

                    when (tab) {

                        WorkspaceTab.SCENARIOS -> {
                            ScenariosPane(
                                projectRoot = projectRoot,
                                navigationFileName = navigationFileName,
                                navigationNodeId = navigationNodeId,
                                onNavigationHandled = {
                                    navigationFileName = null
                                    navigationNodeId = null
                                }
                            )
                        }

                        WorkspaceTab.NPC -> {
                            NpcsPane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.NPC_SCENES -> {
                            NpcScenesPane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.QUESTS -> {
                            QuestPane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.TRIGGERS -> {
                            TriggerPane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.CUTSCENES -> {
                            CutscenePane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.HUD -> {
                            HudPane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.PARTICLES -> {
                            ParticlePane(
                                projectRoot = projectRoot
                            )
                        }

                        WorkspaceTab.SETTINGS -> {
                            SettingsPane(
                                projectRoot = projectRoot,
                                onOpenScenarioIssue = { fileName, nodeId ->

                                    navigationFileName = fileName
                                    navigationNodeId = nodeId
                                    tab = WorkspaceTab.SCENARIOS
                                }
                            )
                        }

                        WorkspaceTab.VERSIONS -> {
                            ProjectVersionsPane(
                                projectRoot = projectRoot
                            )
                        }
                    }
                }
            }
        }

        // STATUS BAR

        WorkspaceStatusBar(
            projectName = projectRoot.name,
            activeModule = tab.label
        )
    }
}

// =========================================================
// TOP PROJECT HEADER
// =========================================================

@Composable
private fun WorkspaceHeader(
    projectRoot: File,
    onBackToHome: () -> Unit
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(70.dp)
            .background(StudioColors.Surface)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        // BRAND

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {

            Box(
                modifier = Modifier
                    .size(39.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFC7B2EA),
                                Color(0xFF795CA7)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {

                Text(
                    text = "FX",
                    color = Color(0xFF21182E),
                    fontSize = 16.sp,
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
                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "STUDIO",
                    color = StudioColors.Accent,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.8.sp
                )
            }
        }

        Spacer(Modifier.width(24.dp))

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(34.dp)
                .background(StudioColors.Border)
        )

        Spacer(Modifier.width(20.dp))

        // PROJECT INFORMATION

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {

            Text(
                text = projectRoot.name,
                color = StudioColors.Text,
                style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = projectRoot.absolutePath,
                color = StudioColors.TextMuted,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // AUTO EXPORT STATUS

        Surface(
            color = StudioColors.PanelRaised,
            shape = CircleShape,
            border = androidx.compose.foundation.BorderStroke(
                1.dp,
                StudioColors.Border
            )
        ) {

            Row(
                modifier = Modifier.padding(
                    horizontal = 12.dp,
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
                    text = "АВТОЭКСПОРТ",
                    color = StudioColors.TextMuted,
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    letterSpacing = 0.5.sp
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        TextButton(
            onClick = onBackToHome
        ) {

            Text(
                text = "На главную",
                color = StudioColors.TextMuted
            )
        }
    }

    HorizontalDivider(
        color = StudioColors.BorderSoft
    )
}

// =========================================================
// LEFT SIDEBAR
// =========================================================

@Composable
private fun WorkspaceSidebar(
    selected: WorkspaceTab,
    editorTabs: List<WorkspaceTab>,
    projectTabs: List<WorkspaceTab>,
    onSelected: (WorkspaceTab) -> Unit
) {

    Column(
        modifier = Modifier
            .width(218.dp)
            .fillMaxHeight()
            .background(StudioColors.Panel)
    ) {

        Spacer(Modifier.height(20.dp))

        SidebarSectionLabel(
            text = "РАБОЧЕЕ ПРОСТРАНСТВО"
        )

        Spacer(Modifier.height(9.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = 10.dp,
                vertical = 4.dp
            ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {

            items(
                items = editorTabs,
                key = { it.name }
            ) { item ->

                WorkspaceNavItem(
                    tab = item,
                    selected = selected == item,
                    onClick = {
                        onSelected(item)
                    }
                )
            }

            item {
                Spacer(Modifier.height(15.dp))

                SidebarSectionLabel(
                    text = "ПРОЕКТ"
                )

                Spacer(Modifier.height(9.dp))
            }

            items(
                items = projectTabs,
                key = { it.name }
            ) { item ->

                WorkspaceNavItem(
                    tab = item,
                    selected = selected == item,
                    onClick = {
                        onSelected(item)
                    }
                )
            }
        }

        // SIDEBAR FOOTER

        HorizontalDivider(
            color = StudioColors.BorderSoft
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 16.dp,
                    vertical = 14.dp
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {

            Text(
                text = "SCRIPTFX STUDIO",
                color = StudioColors.Accent,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                letterSpacing = 1.sp
            )

            Text(
                text = "Рабочая среда",
                color = StudioColors.TextDisabled,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall
            )
        }
    }
}

// =========================================================
// SIDEBAR SECTION LABEL
// =========================================================

@Composable
private fun SidebarSectionLabel(
    text: String
) {

    Text(
        text = text,
        modifier = Modifier.padding(
            horizontal = 14.dp
        ),
        color = StudioColors.TextDisabled,
        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
        letterSpacing = 0.8.sp
    )
}

// =========================================================
// NAVIGATION ITEM
// =========================================================

@Composable
private fun WorkspaceNavItem(
    tab: WorkspaceTab,
    selected: Boolean,
    onClick: () -> Unit
) {

    val glyph = when (tab) {

        WorkspaceTab.SCENARIOS -> "SC"
        WorkspaceTab.NPC -> "NP"
        WorkspaceTab.NPC_SCENES -> "NS"
        WorkspaceTab.QUESTS -> "Q"
        WorkspaceTab.TRIGGERS -> "TR"
        WorkspaceTab.CUTSCENES -> "CS"
        WorkspaceTab.HUD -> "HD"
        WorkspaceTab.PARTICLES -> "FX"
        WorkspaceTab.SETTINGS -> "ST"
        WorkspaceTab.VERSIONS -> "VR"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(
                if (selected) {
                    StudioColors.AccentSoft
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = 10.dp,
                vertical = 9.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        // ACTIVE INDICATOR

        Box(
            modifier = Modifier
                .width(3.dp)
                .height(25.dp)
                .clip(CircleShape)
                .background(
                    if (selected) {
                        StudioColors.AccentHover
                    } else {
                        Color.Transparent
                    }
                )
        )

        Spacer(Modifier.width(9.dp))

        // MODULE GLYPH

        Box(
            modifier = Modifier
                .size(29.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (selected) {
                        Color(0xFF4A3C5D)
                    } else {
                        StudioColors.SurfaceAlt
                    }
                ),
            contentAlignment = Alignment.Center
        ) {

            Text(
                text = glyph,
                color = if (selected) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.TextMuted
                },
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.1.sp
            )
        }

        Spacer(Modifier.width(11.dp))

        Text(
            text = tab.label,
            modifier = Modifier.weight(1f),
            color = if (selected) {
                StudioColors.Text
            } else {
                StudioColors.TextMuted
            },
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// =========================================================
// EDITOR HEADER
// =========================================================

@Composable
private fun WorkspaceEditorHeader(
    tab: WorkspaceTab
) {

    val description = when (tab) {

        WorkspaceTab.SCENARIOS ->
            "Визуальная логика и игровые сценарии"

        WorkspaceTab.NPC ->
            "Персонажи, модели и поведение"

        WorkspaceTab.NPC_SCENES ->
            "Размещение и настройка сцен NPC"

        WorkspaceTab.QUESTS ->
            "Задания, цели и зависимости"

        WorkspaceTab.TRIGGERS ->
            "События и условия запуска"

        WorkspaceTab.CUTSCENES ->
            "Камера, последовательности и постановка"

        WorkspaceTab.HUD ->
            "Интерфейс и элементы игрового HUD"

        WorkspaceTab.PARTICLES ->
            "Эффекты, эмиттеры и параметры частиц"

        WorkspaceTab.SETTINGS ->
            "Параметры и экспорт проекта"

        WorkspaceTab.VERSIONS ->
            "История и резервные версии проекта"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(StudioColors.Surface)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {

            Text(
                text = tab.label,
                color = StudioColors.Text,
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge
            )

            Text(
                text = description,
                color = StudioColors.TextMuted,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall
            )
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = "WORKSPACE",
            color = StudioColors.TextDisabled,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            letterSpacing = 1.2.sp
        )
    }

    HorizontalDivider(
        color = StudioColors.BorderSoft
    )
}

// =========================================================
// STATUS BAR
// =========================================================

@Composable
private fun WorkspaceStatusBar(
    projectName: String,
    activeModule: String
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(29.dp)
            .background(StudioColors.Surface)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Box(
            modifier = Modifier
                .size(6.dp)
                .background(
                    StudioColors.Success,
                    CircleShape
                )
        )

        Spacer(Modifier.width(8.dp))

        Text(
            text = "Проект открыт",
            color = StudioColors.TextMuted,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall
        )

        Spacer(Modifier.width(14.dp))

        Text(
            text = projectName,
            color = StudioColors.TextDisabled,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.weight(1f))

        Text(
            text = activeModule,
            color = StudioColors.AccentHover,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall
        )

        Spacer(Modifier.width(15.dp))

        Text(
            text = "UTF-8",
            color = StudioColors.TextDisabled,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall
        )
    }
}