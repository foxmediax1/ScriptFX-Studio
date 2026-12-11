package net.foxmediax.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.utils.nodes.GraphIssue
import net.foxmediax.utils.nodes.GraphIssueSeverity
import net.foxmediax.utils.nodes.GraphValidator
import net.foxmediax.utils.nodes.NodeGraph
import net.foxmediax.utils.nodes.NodeKind

// =========================================================
// NODE INSPECTOR
// =========================================================

@Composable
fun NodeInspector(
    graph: NodeGraph,
    selectedNodeId: String?,
    revision: Int,
    onGraphChanged: (NodeGraph) -> Unit,
    controller: NodeCanvasController,
    modifier: Modifier = Modifier
) {
    val node = graph.node(selectedNodeId ?: "")

    val issues = remember(revision) {
        GraphValidator.validate(graph)
    }

    val errors = issues.count {
        it.severity == GraphIssueSeverity.ERROR
    }

    val warnings = issues.count {
        it.severity == GraphIssueSeverity.WARNING
    }

    Column(
        modifier = modifier
            .background(StudioColors.Panel)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "Инспектор",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleLarge
                )

                Text(
                    "Свойства выбранного элемента",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Surface(
                shape = CircleShape,
                color = StudioColors.AccentSoft
            ) {
                Text(
                    "PROPERTIES",
                    modifier = Modifier.padding(
                        horizontal = 8.dp,
                        vertical = 5.dp
                    ),
                    color = StudioColors.AccentHover,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp
                )
            }
        }

        HorizontalDivider(
            color = StudioColors.BorderSoft
        )

        // =================================================
        // SELECTED NODE
        // =================================================

        if (node == null) {
            EmptyInspectorState()
        } else {

            // NODE INFORMATION

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(11.dp),
                color = StudioColors.SurfaceAlt,
                border = BorderStroke(
                    1.dp,
                    StudioColors.Border
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(
                                    nodeAccentColor(node.kind),
                                    CircleShape
                                )
                        )

                        Text(
                            text = node.kind.name,
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.labelLarge,
                            letterSpacing = 0.6.sp
                        )
                    }

                    Text(
                        text = node.title,
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )

                    HorizontalDivider(
                        color = StudioColors.Border
                    )

                    Text(
                        text = "ID",
                        color = StudioColors.TextDisabled,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Text(
                        text = node.id,
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            // =================================================
            // NODE TITLE
            // =================================================

            InspectorSectionTitle(
                title = "Основные свойства",
                subtitle = "Название элемента"
            )

            var titleEditRecorded by remember(node.id) {
                mutableStateOf(false)
            }

            OutlinedTextField(
                value = node.title,
                onValueChange = { newTitle ->
                    if (newTitle != node.title) {
                        if (!titleEditRecorded) {
                            controller.checkpoint(graph)
                            titleEditRecorded = true
                        }

                        node.title = newTitle
                        onGraphChanged(graph)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { state ->
                        if (!state.isFocused) {
                            titleEditRecorded = false
                        }
                    },
                label = {
                    Text("Название")
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = inspectorFieldColors()
            )

            // =================================================
            // PARAMETERS
            // =================================================

            HorizontalDivider(
                color = StudioColors.BorderSoft
            )

            InspectorSectionTitle(
                title = "Параметры",
                subtitle = "Настройки выбранного узла"
            )

            if (node.kind == NodeKind.IF) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    color = StudioColors.AccentSoft
                ) {
                    Text(
                        text = "Условие проверяет равенство переменной " +
                                "и значения (==).",
                        modifier = Modifier.padding(10.dp),
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (node.params.isEmpty()) {
                Text(
                    text = "У этого узла пока нет параметров.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                node.params.toSortedMap().forEach { (key, value) ->

                    var editRecorded by remember(node.id, key) {
                        mutableStateOf(false)
                    }

                    ParameterEditor(
                        key = key,
                        value = value,
                        onValueChanged = { newValue ->
                            if (newValue != value) {
                                if (!editRecorded) {
                                    controller.checkpoint(graph)
                                    editRecorded = true
                                }

                                node.params = node.params + (
                                        key to newValue
                                        )

                                onGraphChanged(graph)
                            }
                        },
                        onRemove = {
                            controller.checkpoint(graph)

                            node.params = node.params - key

                            onGraphChanged(graph)
                        },
                        onFocusLost = {
                            editRecorded = false
                        }
                    )
                }
            }

            // =================================================
            // ADD PARAMETER
            // =================================================

            var newKey by remember(selectedNodeId) {
                mutableStateOf("")
            }

            var newValue by remember(selectedNodeId) {
                mutableStateOf("")
            }

            HorizontalDivider(
                color = StudioColors.BorderSoft
            )

            InspectorSectionTitle(
                title = "Новый параметр",
                subtitle = "Добавить собственное свойство"
            )

            OutlinedTextField(
                value = newKey,
                onValueChange = {
                    newKey = it
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Ключ")
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = inspectorFieldColors()
            )

            OutlinedTextField(
                value = newValue,
                onValueChange = {
                    newValue = it
                },
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text("Значение")
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = inspectorFieldColors()
            )

            Button(
                onClick = {
                    val key = newKey.trim()

                    if (
                        key.isNotEmpty() &&
                        key !in node.params
                    ) {
                        controller.checkpoint(graph)

                        node.params = node.params + (
                                key to newValue
                                )

                        newKey = ""
                        newValue = ""

                        onGraphChanged(graph)
                    }
                },
                enabled = newKey.isNotBlank() &&
                        newKey.trim() !in node.params,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium
            ) {
                Text("Добавить параметр")
            }
        }

        // =================================================
        // VALIDATION
        // =================================================

        HorizontalDivider(
            color = StudioColors.BorderSoft
        )

        InspectorSectionTitle(
            title = "Проверка сценария",
            subtitle = "Диагностика графа"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            InspectorMetric(
                modifier = Modifier.weight(1f),
                title = "Ошибки",
                value = errors,
                color = StudioColors.Error
            )

            InspectorMetric(
                modifier = Modifier.weight(1f),
                title = "Предупреждения",
                value = warnings,
                color = StudioColors.Warning
            )
        }

        if (issues.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(9.dp),
                color = StudioColors.Success.copy(alpha = 0.09f),
                border = BorderStroke(
                    1.dp,
                    StudioColors.Success.copy(alpha = 0.25f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "✓",
                        color = StudioColors.Success,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        "Критических проблем не найдено.",
                        color = StudioColors.Success,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            issues.forEach { issue ->
                DiagnosticItem(issue)
            }
        }

        Spacer(Modifier.height(6.dp))
    }
}

// =========================================================
// EMPTY INSPECTOR
// =========================================================

@Composable
private fun EmptyInspectorState() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.Surface,
                RoundedCornerShape(12.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .background(
                    StudioColors.AccentSoft,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "◇",
                color = StudioColors.AccentHover,
                fontSize = 24.sp
            )
        }

        Text(
            "Ничего не выбрано",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            "Выбери узел на холсте, чтобы " +
                    "просмотреть и изменить его свойства.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

// =========================================================
// SECTION TITLE
// =========================================================

@Composable
private fun InspectorSectionTitle(
    title: String,
    subtitle: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            title,
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            subtitle,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

// =========================================================
// PARAMETER EDITOR
// =========================================================

@Composable
private fun ParameterEditor(
    key: String,
    value: String,
    onValueChanged: (String) -> Unit,
    onRemove: () -> Unit,
    onFocusLost: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.Surface,
                RoundedCornerShape(10.dp)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                key,
                modifier = Modifier.weight(1f),
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            TextButton(
                onClick = onRemove,
                contentPadding = PaddingValues(
                    horizontal = 7.dp,
                    vertical = 0.dp
                ),
                modifier = Modifier.height(30.dp)
            ) {
                Text(
                    "Удалить",
                    color = StudioColors.Error,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        OutlinedTextField(
            value = value,
            onValueChange = onValueChanged,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { state ->
                    if (!state.isFocused) {
                        onFocusLost()
                    }
                },
            singleLine = true,
            shape = MaterialTheme.shapes.small,
            colors = inspectorFieldColors()
        )
    }
}

// =========================================================
// METRIC
// =========================================================

@Composable
private fun InspectorMetric(
    modifier: Modifier = Modifier,
    title: String,
    value: Int,
    color: Color
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.09f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            color.copy(alpha = 0.23f)
        )
    ) {
        Column(
            modifier = Modifier.padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                title,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Text(
                value.toString(),
                color = color,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

// =========================================================
// DIAGNOSTIC ITEM
// =========================================================

@Composable
private fun DiagnosticItem(
    issue: GraphIssue
) {
    val color = when (issue.severity) {
        GraphIssueSeverity.ERROR ->
            StudioColors.Error

        GraphIssueSeverity.WARNING ->
            StudioColors.Warning

        GraphIssueSeverity.INFO ->
            StudioColors.Accent
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(9.dp),
        color = color.copy(alpha = 0.07f),
        border = BorderStroke(
            1.dp,
            color.copy(alpha = 0.22f)
        )
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = when (issue.severity) {
                    GraphIssueSeverity.ERROR -> "ОШИБКА"
                    GraphIssueSeverity.WARNING -> "ПРЕДУПРЕЖДЕНИЕ"
                    GraphIssueSeverity.INFO -> "ИНФОРМАЦИЯ"
                },
                color = color,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )

            Text(
                issue.message,
                color = StudioColors.Text,
                style = MaterialTheme.typography.bodySmall
            )

            issue.nodeId?.let { id ->
                Text(
                    "Node: $id",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

// =========================================================
// FIELD COLORS
// =========================================================

@Composable
private fun inspectorFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = StudioColors.Accent,
        unfocusedBorderColor = StudioColors.Border,
        focusedLabelColor = StudioColors.AccentHover,
        unfocusedLabelColor = StudioColors.TextMuted,
        focusedTextColor = StudioColors.Text,
        unfocusedTextColor = StudioColors.Text,
        focusedContainerColor = StudioColors.PanelRaised,
        unfocusedContainerColor = StudioColors.Surface,
        cursorColor = StudioColors.Accent
    )

// =========================================================
// NODE COLORS
// =========================================================

private fun nodeAccentColor(kind: NodeKind): Color {
    return when (kind) {
        NodeKind.START ->
            StudioColors.Success

        NodeKind.END ->
            StudioColors.Error

        NodeKind.IF ->
            StudioColors.AccentHover

        NodeKind.WAIT,
        NodeKind.DELAY ->
            StudioColors.Warning

        else ->
            StudioColors.Accent
    }
}