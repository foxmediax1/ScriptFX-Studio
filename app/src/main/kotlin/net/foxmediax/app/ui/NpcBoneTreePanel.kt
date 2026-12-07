
package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoBoneTreeBuilder
import net.foxmediax.app.npc.GeckoGeometryLoader
import net.foxmediax.app.npc.GeckoGeometryEmptyBranchEditor

private enum class BoneDialogMode {
    ADD_ROOT,
    ADD_CHILD,
    RENAME,
    REPARENT,
    REMOVE
}

@Composable
fun NpcBoneTreePanel(
    bones: List<GeckoGeometryLoader.Bone>,
    selectedBoneName: String?,
    enabled: Boolean,
    onSelectBone: (String) -> Unit,
    onAddRoot: (String) -> Unit,
    onAddChild: (String, String) -> Unit,
    onRenameBone: (String, String) -> Unit,
    onReparentBone: (String, String?) -> Unit,
    onRemoveBone: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val hierarchyKey = bones.map {
        it.name to it.parent
    }

    var collapsedBoneNames by remember(hierarchyKey) {
        mutableStateOf(emptySet<String>())
    }

    var dialogMode by remember {
        mutableStateOf<BoneDialogMode?>(null)
    }

    var dialogTargetName by remember {
        mutableStateOf<String?>(null)
    }

    var nameInput by remember {
        mutableStateOf("")
    }

    val bonesByName = bones.associateBy {
        it.name
    }

    val selectedBone = bonesByName[selectedBoneName]

    val treeRows = remember(
        bones,
        collapsedBoneNames
    ) {
        GeckoBoneTreeBuilder.flatten(
            bones = bones,
            collapsedBoneNames = collapsedBoneNames
        )
    }

    /*
     * Если выделенная кость находится внутри свёрнутой ветви,
     * автоматически раскрываем всех её предков.
     */
    LaunchedEffect(
        selectedBoneName,
        hierarchyKey
    ) {
        val expandedAncestors = mutableSetOf<String>()
        val visited = mutableSetOf<String>()

        var parentName = bonesByName[selectedBoneName]?.parent

        while (
            parentName != null &&
            visited.add(parentName)
        ) {
            expandedAncestors += parentName
            parentName = bonesByName[parentName]?.parent
        }

        collapsedBoneNames =
            collapsedBoneNames - expandedAncestors
    }

    val canAddBone = enabled &&
            bones.size < GeckoGeometryLoader.MAX_BONES

    val canAddChild = canAddBone &&
            selectedBone != null

    val canRename = enabled &&
            selectedBone != null

    val canReparent = enabled &&
            selectedBone != null &&
            bones.size > 1

    val canRemove = enabled &&
            selectedBone != null &&
            GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                bones = bones,
                rootBoneName = selectedBone.name
            )

    val panelShape = RoundedCornerShape(8.dp)

    fun closeDialog() {
        dialogMode = null
        dialogTargetName = null
        nameInput = ""
    }

    fun openNameDialog(
        mode: BoneDialogMode,
        targetName: String? = null,
        initialName: String = ""
    ) {
        dialogTargetName = targetName
        nameInput = initialName
        dialogMode = mode
    }

    Column(
        modifier = modifier
            .clip(panelShape)
            .background(StudioColors.Surface)
            .border(
                width = 1.dp,
                color = StudioColors.Border,
                shape = panelShape
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "ИЕРАРХИЯ",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelLarge
            )

            Text(
                text = "Костей: ${bones.size}",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Button(
                onClick = {
                    openNameDialog(
                        mode = BoneDialogMode.ADD_ROOT
                    )
                },
                enabled = canAddBone,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 2.dp
                )
            ) {
                Text(
                    text = "Корень",
                    style = MaterialTheme.typography.labelMedium
                )
            }

            OutlinedButton(
                onClick = {
                    openNameDialog(
                        mode = BoneDialogMode.ADD_CHILD,
                        targetName = selectedBoneName
                    )
                },
                enabled = canAddChild,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
                contentPadding = PaddingValues(
                    horizontal = 5.dp,
                    vertical = 2.dp
                )
            ) {
                Text(
                    text = "Дочерняя",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            OutlinedButton(
                onClick = {
                    selectedBone?.let { bone ->
                        openNameDialog(
                            mode = BoneDialogMode.RENAME,
                            targetName = bone.name,
                            initialName = bone.name
                        )
                    }
                },
                enabled = canRename,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 2.dp
                )
            ) {
                Text(
                    text = "Имя",
                    style = MaterialTheme.typography.labelMedium
                )
            }

            OutlinedButton(
                onClick = {
                    selectedBone?.let { bone ->
                        dialogTargetName = bone.name
                        dialogMode = BoneDialogMode.REPARENT
                    }
                },
                enabled = canReparent,
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp),
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 2.dp
                )
            ) {
                Text(
                    text = "Родитель",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        OutlinedButton(
            onClick = {
                selectedBone?.let { bone ->
                    dialogTargetName = bone.name
                    dialogMode = BoneDialogMode.REMOVE
                }
            },
            enabled = canRemove,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp),
            contentPadding = PaddingValues(
                horizontal = 6.dp,
                vertical = 1.dp
            )
        ) {
            Text(
                text = "Удалить пустую ветку",
                style = MaterialTheme.typography.labelMedium
            )
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (treeRows.isEmpty()) {
                Text(
                    text = "В модели пока нет костей.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(
                        horizontal = 5.dp,
                        vertical = 8.dp
                    )
                )
            }

            treeRows.forEach { entry ->
                val bone = entry.bone
                val isSelected = bone.name == selectedBoneName
                val isCollapsed = bone.name in collapsedBoneNames

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = (entry.depth * 12).dp
                        )
                        .clip(RoundedCornerShape(5.dp))
                        .background(
                            if (isSelected) {
                                StudioColors.AccentSoft
                            } else {
                                Color.Transparent
                            }
                        )
                        .clickable(enabled = enabled) {
                            onSelectBone(bone.name)
                        }
                        .padding(
                            horizontal = 5.dp,
                            vertical = 5.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            !entry.hasChildren -> "·"
                            isCollapsed -> "▸"
                            else -> "▾"
                        },
                        color = if (entry.hasChildren) {
                            StudioColors.Text
                        } else {
                            StudioColors.TextMuted
                        },
                        modifier = Modifier
                            .size(20.dp)
                            .clickable(
                                enabled = enabled && entry.hasChildren
                            ) {
                                collapsedBoneNames =
                                    if (isCollapsed) {
                                        collapsedBoneNames - bone.name
                                    } else {
                                        collapsedBoneNames + bone.name
                                    }
                            },
                        style = MaterialTheme.typography.labelMedium
                    )

                    Spacer(
                        modifier = Modifier.width(3.dp)
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = bone.name,
                            color = if (isSelected) {
                                StudioColors.Text
                            } else {
                                StudioColors.TextMuted
                            },
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = "${bone.cubes.size} куб. · ${
                                bone.parent ?: "Корень"
                            }",
                            color = StudioColors.TextDisabled,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (selectedBone != null) {
            HorizontalDivider(
                color = StudioColors.Border
            )

            Text(
                text = "Выбрана: ${selectedBone.name}",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    /*
     * Создание и переименование костей.
     */
    if (
        dialogMode == BoneDialogMode.ADD_ROOT ||
        dialogMode == BoneDialogMode.ADD_CHILD ||
        dialogMode == BoneDialogMode.RENAME
    ) {
        val mode = dialogMode

        val title = when (mode) {
            BoneDialogMode.ADD_ROOT -> "Новая корневая кость"
            BoneDialogMode.ADD_CHILD -> "Новая дочерняя кость"
            BoneDialogMode.RENAME -> "Переименовать кость"
            else -> ""
        }

        val confirmLabel = when (mode) {
            BoneDialogMode.ADD_ROOT,
            BoneDialogMode.ADD_CHILD -> "Создать"

            BoneDialogMode.RENAME -> "Переименовать"

            else -> "Применить"
        }

        AlertDialog(
            onDismissRequest = ::closeDialog,
            title = {
                Text(title)
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (mode == BoneDialogMode.ADD_CHILD) {
                        Text(
                            text = "Родитель: ${
                                dialogTargetName ?: "не выбрана"
                            }",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = {
                            nameInput = it
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = {
                            Text("Имя кости")
                        }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = enabled && nameInput.isNotBlank(),
                    onClick = {
                        val name = nameInput.trim()

                        when (mode) {
                            BoneDialogMode.ADD_ROOT -> {
                                onAddRoot(name)
                            }

                            BoneDialogMode.ADD_CHILD -> {
                                dialogTargetName?.let { parentName ->
                                    onAddChild(parentName, name)
                                }
                            }

                            BoneDialogMode.RENAME -> {
                                dialogTargetName?.let { oldName ->
                                    onRenameBone(oldName, name)
                                }
                            }

                            else -> Unit
                        }

                        closeDialog()
                    }
                ) {
                    Text(confirmLabel)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = ::closeDialog
                ) {
                    Text("Отмена")
                }
            }
        )
    }

    /*
     * Выбор нового родителя.
     *
     * Потомки текущей кости исключены из списка кандидатов.
     */
    if (dialogMode == BoneDialogMode.REPARENT) {
        val target = bonesByName[dialogTargetName]

        if (target != null) {
            val parentCandidates = bones.filter { candidate ->
                candidate.name != target.name &&
                        !GeckoBoneTreeBuilder.isDescendant(
                            candidateName = candidate.name,
                            ancestorName = target.name,
                            bones = bones
                        )
            }

            AlertDialog(
                onDismissRequest = ::closeDialog,
                title = {
                    Text("Родитель кости ${target.name}")
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(
                            onClick = {
                                onReparentBone(
                                    target.name,
                                    null
                                )
                                closeDialog()
                            },
                            enabled = enabled && target.parent != null,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Сделать корневой",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        parentCandidates.forEach { candidate ->
                            TextButton(
                                onClick = {
                                    onReparentBone(
                                        target.name,
                                        candidate.name
                                    )
                                    closeDialog()
                                },
                                enabled = enabled &&
                                        target.parent != candidate.name,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (
                                        target.parent == candidate.name
                                    ) {
                                        "${candidate.name} · текущий"
                                    } else {
                                        candidate.name
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = ::closeDialog
                    ) {
                        Text("Закрыть")
                    }
                }
            )
        }
    }

    /*
     * Удаление доступно только для пустой конечной кости.
     */
    /*
 * Удаление пустой ветки вместе со всеми потомками.
 */
    if (dialogMode == BoneDialogMode.REMOVE) {
        val target = bonesByName[dialogTargetName]

        if (target != null) {
            val branchNames = GeckoGeometryEmptyBranchEditor.branchBoneNames(
                bones = bones,
                rootBoneName = target.name
            )

            val branchCount = if (branchNames.size == 1) {
                "1 кость"
            } else {
                "${branchNames.size} костей"
            }

            AlertDialog(
                onDismissRequest = ::closeDialog,
                title = {
                    Text("Удалить ветку?")
                },
                text = {
                    Text(
                        "Будет удалена ветка «${target.name}» " +
                                "($branchCount), включая всех потомков.\n\n" +
                                "У костей этой ветки нет кубов. " +
                                "Остальные ветки и их содержимое останутся без изменений."
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = enabled && canRemove,
                        onClick = {
                            onRemoveBone(target.name)
                            closeDialog()
                        }
                    ) {
                        Text(
                            text = "Удалить ветку",
                            color = StudioColors.Error
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = ::closeDialog
                    ) {
                        Text("Отмена")
                    }
                }
            )
        }
    }
}
