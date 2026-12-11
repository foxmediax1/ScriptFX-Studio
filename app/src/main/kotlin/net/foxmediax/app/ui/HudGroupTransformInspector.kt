package net.foxmediax.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.foxmediax.app.hud.HudElement
import net.foxmediax.app.hud.HudElementAlignment
import net.foxmediax.app.hud.HudGroup
import net.foxmediax.app.hud.HudGroupTransformEditor

private data class HudGroupTransformTargetOption(
    val key: String,
    val label: String
)

@Composable
fun HudGroupTransformInspector(
    groups: List<HudGroup>,
    elements: List<HudElement>,
    selectedGroupId: String?,
    canEdit: Boolean,
    moveX: Float,
    moveY: Float,
    alignmentTargetKey: String?,
    onMoveXChange: (Float) -> Unit,
    onMoveYChange: (Float) -> Unit,
    onMove: (Float, Float) -> Unit,
    onAlignmentTargetChange: (String) -> Unit,
    onAlign: (String, HudElementAlignment) -> Unit,
    onScale: (Float) -> Unit
) {
    val selectedGroup = groups.firstOrNull {
        it.id == selectedGroupId
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Трансформация группы",
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            "Перемещение, выравнивание и масштабирование всех элементов группы.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )

        if (selectedGroup == null) {
            Text(
                "Выбери группу выше, чтобы использовать трансформации.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )

            return@Column
        }

        val memberIds = selectedGroup.elementIds.toSet()

        val memberCount = elements.count {
            it.id in memberIds
        }

        Text(
            "Группа «${selectedGroup.name}» · $memberCount элементов",
            color = StudioColors.AccentHover,
            style = MaterialTheme.typography.labelMedium
        )

        if (!canEdit) {
            Text(
                "Сначала сохрани HUD.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (memberCount == 0) {
            Text(
                "Группа пустая. Добавь элементы в список участников выше.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        } else {

            // =================================================
            // MOVE
            // =================================================

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Совместное перемещение",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                HudGroupTransformFloatField(
                    label = "Смещение X",
                    value = moveX,
                    modifier = Modifier.weight(1f),
                    onValueChange = onMoveXChange
                )

                HudGroupTransformFloatField(
                    label = "Смещение Y",
                    value = moveY,
                    modifier = Modifier.weight(1f),
                    onValueChange = onMoveYChange
                )
            }

            Button(
                onClick = {
                    onMove(moveX, moveY)
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = canEdit &&
                        (moveX != 0f || moveY != 0f) &&
                        moveX.isFinite() &&
                        moveY.isFinite()
            ) {
                Text("Переместить всю группу")
            }

            Text(
                "Все участники получат одинаковое смещение. " +
                        "Их размеры и взаимное расположение сохранятся.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            // =================================================
            // ALIGNMENT TARGETS
            // =================================================

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Выравнивание относительно",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            val targetOptions =
                buildList {
                    elements
                        .filter { it.id !in memberIds }
                        .forEach { element ->
                            add(
                                HudGroupTransformTargetOption(
                                    key = "element:${element.id}",
                                    label = "Элемент: ${element.id}"
                                )
                            )
                        }

                    groups
                        .filter { group ->
                            group.id != selectedGroup.id &&
                                    group.elementIds.isNotEmpty() &&
                                    group.elementIds.all { id ->
                                        elements.any { it.id == id }
                                    }
                        }
                        .forEach { group ->
                            add(
                                HudGroupTransformTargetOption(
                                    key = "group:${group.id}",
                                    label = "Группа: ${group.name}"
                                )
                            )
                        }
                }

            val selectedTarget = targetOptions.firstOrNull {
                it.key == alignmentTargetKey
            } ?: targetOptions.firstOrNull()

            if (selectedTarget == null) {
                Text(
                    "Добавь другой элемент или создай ещё одну группу.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                HudGroupTransformTargetDropdown(
                    options = targetOptions,
                    selectedKey = selectedTarget.key,
                    enabled = canEdit,
                    onSelected = onAlignmentTargetChange
                )

                Text(
                    "Горизонтальное выравнивание",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HudGroupAlignmentButton(
                        label = "Лево",
                        alignment = HudElementAlignment.LEFT,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.LEFT
                            )
                        }
                    )

                    HudGroupAlignmentButton(
                        label = "Центр",
                        alignment = HudElementAlignment.CENTER_X,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.CENTER_X
                            )
                        }
                    )

                    HudGroupAlignmentButton(
                        label = "Право",
                        alignment = HudElementAlignment.RIGHT,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.RIGHT
                            )
                        }
                    )
                }

                Text(
                    "Вертикальное выравнивание",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    HudGroupAlignmentButton(
                        label = "Верх",
                        alignment = HudElementAlignment.TOP,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.TOP
                            )
                        }
                    )

                    HudGroupAlignmentButton(
                        label = "Центр",
                        alignment = HudElementAlignment.CENTER_Y,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.CENTER_Y
                            )
                        }
                    )

                    HudGroupAlignmentButton(
                        label = "Низ",
                        alignment = HudElementAlignment.BOTTOM,
                        enabled = canEdit,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onAlign(
                                selectedTarget.key,
                                HudElementAlignment.BOTTOM
                            )
                        }
                    )
                }

                Text(
                    "Выравниваются внешние границы всей группы. " +
                            "Размеры и расстояния между её участниками не меняются.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            // =================================================
            // SCALE
            // =================================================

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Масштабирование",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HudGroupScaleButton(
                    label = "×0,5",
                    factor = 0.5f,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                    onScale = onScale
                )

                HudGroupScaleButton(
                    label = "×0,9",
                    factor = 0.9f,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                    onScale = onScale
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HudGroupScaleButton(
                    label = "×1,1",
                    factor = 1.1f,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                    onScale = onScale
                )

                HudGroupScaleButton(
                    label = "×2",
                    factor = 2f,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f),
                    onScale = onScale
                )
            }

            Text(
                "Масштабирование выполняется относительно центра группы. " +
                        "Размер шрифта текста также изменяется.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        if (!canEdit) {
            Text(
                "Трансформации доступны после сохранения HUD.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

// =========================================================
// FLOAT FIELD
// =========================================================

@Composable
private fun HudGroupTransformFloatField(
    label: String,
    value: Float,
    modifier: Modifier = Modifier,
    onValueChange: (Float) -> Unit
) {
    var draft by remember(value) {
        mutableStateOf(formatGroupFloat(value))
    }

    OutlinedTextField(
        value = draft,
        onValueChange = { raw ->
            draft = raw

            raw.toFloatOrNull()
                ?.takeIf { it.isFinite() }
                ?.let(onValueChange)
        },
        modifier = modifier,
        label = {
            Text(label)
        },
        singleLine = true
    )
}

// =========================================================
// TARGET DROPDOWN
// =========================================================

@Composable
private fun HudGroupTransformTargetDropdown(
    options: List<HudGroupTransformTargetOption>,
    selectedKey: String,
    enabled: Boolean,
    onSelected: (String) -> Unit
) {
    var expanded by remember {
        mutableStateOf(false)
    }

    val selected = options.firstOrNull {
        it.key == selectedKey
    } ?: options.first()

    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedButton(
            onClick = {
                expanded = true
            },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                selected.label,
                modifier = Modifier.weight(1f)
            )

            Text("▼")
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = {
                expanded = false
            }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(option.label)
                    },
                    onClick = {
                        expanded = false
                        onSelected(option.key)
                    }
                )
            }
        }
    }
}

// =========================================================
// ALIGNMENT BUTTON
// =========================================================

@Composable
private fun HudGroupAlignmentButton(
    label: String,
    alignment: HudElementAlignment,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
    ) {
        Text(label)
    }
}

// =========================================================
// SCALE BUTTON
// =========================================================

@Composable
private fun HudGroupScaleButton(
    label: String,
    factor: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onScale: (Float) -> Unit
) {
    OutlinedButton(
        onClick = {
            onScale(factor)
        },
        enabled = enabled,
        modifier = modifier
    ) {
        Text(label)
    }
}

// =========================================================
// HELPERS
// =========================================================

private fun formatGroupFloat(
    value: Float
): String {
    if (
        value.isFinite() &&
        value == value.toInt().toFloat()
    ) {
        return value.toInt().toString()
    }

    return value.toString()
}