package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import net.foxmediax.app.hud.HudElement
import net.foxmediax.app.hud.HudElementType
import net.foxmediax.app.hud.HudGroup

@Composable
fun HudGroupInspector(
    groups: List<HudGroup>,
    elements: List<HudElement>,
    selectedGroupId: String?,
    selectedElementId: String?,
    canEdit: Boolean,
    onSelectGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    onRenameGroup: () -> Unit,
    onDeleteGroup: () -> Unit,
    onToggleMember: (String, Boolean) -> Unit
) {
    val selectedGroup = groups.firstOrNull {
        it.id == selectedGroupId
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Группы элементов",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = onCreateGroup,
                enabled = canEdit && selectedElementId != null
            ) {
                Text("+ Создать")
            }
        }

        Text(
            "Группы хранятся в служебных данных Studio и не экспортируются в Minecraft.",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )

        if (!canEdit) {
            Text(
                "Сначала сохрани HUD, чтобы создавать группы.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (groups.isEmpty()) {
            Text(
                "Групп пока нет. Выбери элемент и создай группу.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                groups.forEach { group ->
                    val active = group.id == selectedGroupId

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (active) {
                                    StudioColors.AccentSoft
                                } else {
                                    StudioColors.SurfaceAlt
                                }
                            )
                            .border(
                                1.dp,
                                if (active) {
                                    StudioColors.Accent
                                } else {
                                    StudioColors.Border
                                },
                                RoundedCornerShape(6.dp)
                            )
                            .clickable {
                                onSelectGroup(group.id)
                            }
                            .padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            group.name,
                            color = if (active) {
                                StudioColors.AccentHover
                            } else {
                                StudioColors.Text
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Text(
                            "${group.elementIds.size} элементов · ${group.id}",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        if (selectedGroup != null) {
            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Выбрана группа: ${selectedGroup.name}",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(
                    onClick = onRenameGroup,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Переименовать")
                }

                OutlinedButton(
                    onClick = onDeleteGroup,
                    enabled = canEdit,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Удалить группу",
                        color = StudioColors.Error
                    )
                }
            }

            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                "Участники группы",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            if (elements.isEmpty()) {
                Text(
                    "В HUD нет элементов.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            elements.forEach { element ->
                val checked =
                    element.id in selectedGroup.elementIds

                val otherOwner = groups.firstOrNull {
                    it.id != selectedGroup.id &&
                            element.id in it.elementIds
                }

                val enabled =
                    canEdit && (checked || otherOwner == null)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            if (element.id == selectedElementId) {
                                StudioColors.SurfaceAlt
                            } else {
                                StudioColors.Surface
                            }
                        )
                        .padding(
                            horizontal = 5.dp,
                            vertical = 2.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { value ->
                            onToggleMember(
                                element.id,
                                value
                            )
                        },
                        enabled = enabled
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            element.id,
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.bodySmall
                        )

                        Text(
                            element.type.displayName(),
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    if (otherOwner != null) {
                        Text(
                            "В другой группе",
                            color = StudioColors.Warning,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }

            if (selectedGroup.elementIds.isEmpty()) {
                Text(
                    "Группа пустая. Отметь элементы выше, чтобы добавить их.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun HudElementType.displayName(): String =
    when (this) {
        HudElementType.RECT -> "Прямоугольник"
        HudElementType.TEXT -> "Текст"
        HudElementType.IMAGE -> "Изображение"
    }