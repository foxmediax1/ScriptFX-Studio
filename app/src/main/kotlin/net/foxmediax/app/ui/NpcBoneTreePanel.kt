package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.Surface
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
    val hierarchyKey = remember(bones) {
        bones.map { it.name to it.parent }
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

    var searchQuery by remember {
        mutableStateOf("")
    }

    val bonesByName = remember(bones) {
        bones.associateBy { it.name }
    }

    val selectedBone = bonesByName[selectedBoneName]

    val totalCubeCount = remember(bones) {
        bones.sumOf { it.cubes.size }
    }

    val rootCount = remember(bones, bonesByName) {
        bones.count { bone ->
            bone.parent == null || bone.parent !in bonesByName
        }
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

    /*
     * При активном поиске отображаем найденные кости
     * вместе со всеми их родителями.
     *
     * Поэтому вложенный результат не теряется в дереве.
     */
    val treeRows = remember(
        bones,
        collapsedBoneNames,
        searchQuery
    ) {
        val query = searchQuery.trim()

        if (query.isBlank()) {
            GeckoBoneTreeBuilder.flatten(
                bones = bones,
                collapsedBoneNames = collapsedBoneNames
            )
        } else {
            val allRows = GeckoBoneTreeBuilder.flatten(
                bones = bones,
                collapsedBoneNames = emptySet()
            )

            val includedNames = mutableSetOf<String>()

            val matchingBones = bones.filter { bone ->
                bone.name.contains(query, ignoreCase = true) ||
                        bone.parent.orEmpty().contains(
                            query,
                            ignoreCase = true
                        ) ||
                        bone.cubes.size.toString().contains(query)
            }

            matchingBones.forEach { bone ->
                includedNames += bone.name

                val visited = mutableSetOf<String>()
                var parentName = bone.parent

                while (
                    parentName != null &&
                    visited.add(parentName)
                ) {
                    includedNames += parentName
                    parentName = bonesByName[parentName]?.parent
                }
            }

            allRows.filter {
                it.bone.name in includedNames
            }
        }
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

    val panelShape = RoundedCornerShape(10.dp)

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

    fun expandAll() {
        collapsedBoneNames = emptySet()
    }

    fun collapseAll() {
        collapsedBoneNames = bones
            .filter { bone ->
                bones.any { it.parent == bone.name }
            }
            .map { it.name }
            .toSet()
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
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // -----------------------------------------------------
        // HEADER
        // -----------------------------------------------------

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Скелет модели",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleSmall
                )

                Text(
                    text = "Иерархия костей GeckoLib",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Surface(
                color = StudioColors.AccentSoft,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = bones.size.toString(),
                    modifier = Modifier.padding(
                        horizontal = 9.dp,
                        vertical = 5.dp
                    ),
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // -----------------------------------------------------
        // STATISTICS
        // -----------------------------------------------------

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BoneStatistic(
                title = "КОСТИ",
                value = bones.size.toString(),
                modifier = Modifier.weight(1f)
            )

            BoneStatistic(
                title = "КУБЫ",
                value = totalCubeCount.toString(),
                modifier = Modifier.weight(1f)
            )

            BoneStatistic(
                title = "КОРНИ",
                value = rootCount.toString(),
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        // -----------------------------------------------------
        // STRUCTURE ACTIONS
        // -----------------------------------------------------

        Text(
            text = "СТРУКТУРА",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    "Корень",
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
                    "+ Дочерняя",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    .height(34.dp),
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 1.dp
                )
            ) {
                Text(
                    "Переименовать",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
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
                    .height(34.dp),
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 1.dp
                )
            ) {
                Text(
                    "Родитель",
                    style = MaterialTheme.typography.labelSmall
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
                color = if (canRemove) {
                    StudioColors.Error
                } else {
                    StudioColors.TextDisabled
                },
                style = MaterialTheme.typography.labelMedium
            )
        }

        // -----------------------------------------------------
        // SEARCH
        // -----------------------------------------------------

        HorizontalDivider(
            color = StudioColors.Border
        )

        Text(
            text = "ПОИСК КОСТЕЙ",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = {
                searchQuery = it
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    "Название кости...",
                    color = StudioColors.TextDisabled
                )
            },
            trailingIcon = {
                if (searchQuery.isNotBlank()) {
                    TextButton(
                        onClick = {
                            searchQuery = ""
                        },
                        contentPadding = PaddingValues(4.dp)
                    ) {
                        Text(
                            "Сброс",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        )

        // -----------------------------------------------------
        // TREE TOOLBAR
        // -----------------------------------------------------

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (searchQuery.isBlank()) {
                    "ИЕРАРХИЯ"
                } else {
                    "РЕЗУЛЬТАТЫ"
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.weight(1f))

            Text(
                "${treeRows.size}",
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelSmall
            )

            Spacer(Modifier.width(5.dp))

            TextButton(
                onClick = ::expandAll,
                enabled = collapsedBoneNames.isNotEmpty() &&
                        searchQuery.isBlank()
            ) {
                Text(
                    "Развернуть",
                    style = MaterialTheme.typography.labelSmall
                )
            }

            TextButton(
                onClick = ::collapseAll,
                enabled = bones.isNotEmpty() &&
                        collapsedBoneNames.size < bones.size &&
                        searchQuery.isBlank()
            ) {
                Text(
                    "Свернуть",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        // -----------------------------------------------------
        // TREE CONTENT
        // -----------------------------------------------------

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(7.dp))
                .background(StudioColors.Canvas)
                .border(
                    1.dp,
                    StudioColors.BorderSoft,
                    RoundedCornerShape(7.dp)
                )
                .padding(5.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (treeRows.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (bones.isEmpty()) {
                            "Нет костей"
                        } else {
                            "Ничего не найдено"
                        },
                        color = StudioColors.Text,
                        style = MaterialTheme.typography.labelLarge
                    )

                    Text(
                        text = if (bones.isEmpty()) {
                            "Добавь корневую кость, чтобы начать."
                        } else {
                            "Измени поисковый запрос."
                        },
                        color = StudioColors.TextMuted,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            treeRows.forEach { entry ->
                val bone = entry.bone

                val isSelected = bone.name == selectedBoneName
                val isCollapsed = bone.name in collapsedBoneNames

                val directChildrenCount = bones.count {
                    it.parent == bone.name
                }

                BoneTreeRow(
                    bone = bone,
                    depth = entry.depth,
                    hasChildren = entry.hasChildren,
                    directChildrenCount = directChildrenCount,
                    selected = isSelected,
                    collapsed = isCollapsed,
                    enabled = enabled,
                    onSelect = {
                        onSelectBone(bone.name)
                    },
                    onToggleExpanded = {
                        if (entry.hasChildren) {
                            collapsedBoneNames =
                                if (isCollapsed) {
                                    collapsedBoneNames - bone.name
                                } else {
                                    collapsedBoneNames + bone.name
                                }
                        }
                    }
                )
            }
        }

        // -----------------------------------------------------
        // SELECTED BONE FOOTER
        // -----------------------------------------------------

        HorizontalDivider(
            color = StudioColors.Border
        )

        if (selectedBone != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        StudioColors.AccentSoft.copy(alpha = 0.5f),
                        RoundedCornerShape(7.dp)
                    )
                    .padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    "ВЫБРАННАЯ КОСТЬ",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Text(
                    selectedBone.name,
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    buildString {
                        append("${selectedBone.cubes.size} куб.")

                        selectedBone.parent?.let {
                            append("  ·  Родитель: ")
                            append(it)
                        } ?: append("  ·  Корневая кость")
                    },
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Text(
                text = "Выбери кость в дереве.",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }

    // ---------------------------------------------------------
    // ADD / RENAME DIALOG
    // ---------------------------------------------------------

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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (mode == BoneDialogMode.ADD_CHILD) {
                        Surface(
                            color = StudioColors.AccentSoft,
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = "Родитель: ${dialogTargetName ?: "не выбрана"}",
                                modifier = Modifier.padding(8.dp),
                                color = StudioColors.AccentHover,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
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

    // ---------------------------------------------------------
    // REPARENT DIALOG
    // ---------------------------------------------------------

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
                    Text("Родитель кости")
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = target.name,
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.titleSmall
                        )

                        Text(
                            text = "Выбери новую родительскую кость или сделай эту кость корневой.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )

                        HorizontalDivider(
                            color = StudioColors.Border
                        )

                        BoneParentCandidate(
                            title = "Сделать корневой",
                            subtitle = "Без родительской кости",
                            selected = target.parent == null,
                            enabled = enabled && target.parent != null,
                            onClick = {
                                onReparentBone(
                                    target.name,
                                    null
                                )
                                closeDialog()
                            }
                        )

                        parentCandidates.forEach { candidate ->
                            BoneParentCandidate(
                                title = candidate.name,
                                subtitle = if (candidate.parent == null) {
                                    "Корневая кость"
                                } else {
                                    "Родитель: ${candidate.parent}"
                                },
                                selected = target.parent == candidate.name,
                                enabled = enabled &&
                                        target.parent != candidate.name,
                                onClick = {
                                    onReparentBone(
                                        target.name,
                                        candidate.name
                                    )
                                    closeDialog()
                                }
                            )
                        }

                        if (parentCandidates.isEmpty() && target.parent == null) {
                            Text(
                                "Нет доступных родителей.",
                                color = StudioColors.TextMuted,
                                style = MaterialTheme.typography.labelSmall
                            )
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

    // ---------------------------------------------------------
    // REMOVE BRANCH DIALOG
    // ---------------------------------------------------------

    if (dialogMode == BoneDialogMode.REMOVE) {
        val target = bonesByName[dialogTargetName]

        if (target != null) {
            val canRemoveTarget =
                enabled &&
                        GeckoGeometryEmptyBranchEditor.canRemoveEmptyBranch(
                            bones = bones,
                            rootBoneName = target.name
                        )

            val branchNames = GeckoGeometryEmptyBranchEditor.branchBoneNames(
                bones = bones,
                rootBoneName = target.name
            )

            val branchCountLabel = when (branchNames.size) {
                1 -> "1 кость"
                else -> "${branchNames.size} костей"
            }

            AlertDialog(
                onDismissRequest = ::closeDialog,
                title = {
                    Text("Удалить ветку?")
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Будет удалена ветка «${target.name}».",
                            color = StudioColors.Text,
                            style = MaterialTheme.typography.bodyMedium
                        )

                        Surface(
                            color = StudioColors.Error.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(7.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    branchCountLabel,
                                    color = StudioColors.Error,
                                    style = MaterialTheme.typography.labelLarge
                                )

                                Text(
                                    "В ветку входят все дочерние кости. Удаление возможно только для ветки без кубов.",
                                    color = StudioColors.TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        if (!canRemoveTarget) {
                            Text(
                                "Эту ветку нельзя удалить: в ней есть кубы или нарушена структура.",
                                color = StudioColors.Warning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = canRemoveTarget,
                        onClick = {
                            onRemoveBone(target.name)
                            closeDialog()
                        }
                    ) {
                        Text(
                            text = "Удалить ветку",
                            color = if (canRemoveTarget) {
                                StudioColors.Error
                            } else {
                                StudioColors.TextDisabled
                            }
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

@Composable
private fun BoneTreeRow(
    bone: GeckoGeometryLoader.Bone,
    depth: Int,
    hasChildren: Boolean,
    directChildrenCount: Int,
    selected: Boolean,
    collapsed: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onToggleExpanded: () -> Unit
) {
    val shape = RoundedCornerShape(6.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = (depth * 12).dp
            )
            .clip(shape)
            .background(
                if (selected) {
                    StudioColors.AccentSoft
                } else {
                    Color.Transparent
                }
            )
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) {
                    StudioColors.Accent.copy(alpha = 0.55f)
                } else {
                    Color.Transparent
                },
                shape = shape
            )
            .clickable(
                enabled = enabled,
                onClick = onSelect
            )
            .padding(
                horizontal = 5.dp,
                vertical = 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Expand / collapse.
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    if (hasChildren) {
                        StudioColors.SurfaceAlt
                    } else {
                        Color.Transparent
                    }
                )
                .clickable(
                    enabled = enabled && hasChildren,
                    onClick = onToggleExpanded
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    !hasChildren -> "·"
                    collapsed -> "›"
                    else -> "⌄"
                },
                color = if (hasChildren) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.TextDisabled
                },
                style = MaterialTheme.typography.titleSmall
            )
        }

        Spacer(
            modifier = Modifier.width(4.dp)
        )

        // Bone type marker.
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    if (selected) {
                        StudioColors.AccentHover
                    } else if (hasChildren) {
                        StudioColors.Accent.copy(alpha = 0.75f)
                    } else {
                        StudioColors.TextDisabled
                    },
                    RoundedCornerShape(50)
                )
        )

        Spacer(
            modifier = Modifier.width(7.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = bone.name,
                color = if (selected) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.Text
                },
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = buildString {
                    append("${bone.cubes.size} куб.")

                    if (directChildrenCount > 0) {
                        append("  ·  ")
                        append("$directChildrenCount доч.")
                    }
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }

        if (selected) {
            Spacer(Modifier.width(4.dp))

            Surface(
                color = StudioColors.Accent.copy(alpha = 0.16f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    "АКТИВНА",
                    modifier = Modifier.padding(
                        horizontal = 5.dp,
                        vertical = 3.dp
                    ),
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun BoneStatistic(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = StudioColors.SurfaceAlt,
        shape = RoundedCornerShape(7.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            StudioColors.BorderSoft
        )
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = 7.dp,
                vertical = 7.dp
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )

            Text(
                value,
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )
        }
    }
}

@Composable
private fun BoneParentCandidate(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(7.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) {
                    StudioColors.AccentSoft
                } else {
                    StudioColors.SurfaceAlt
                }
            )
            .border(
                width = 1.dp,
                color = if (selected) {
                    StudioColors.Accent.copy(alpha = 0.6f)
                } else {
                    StudioColors.BorderSoft
                },
                shape = shape
            )
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                color = if (selected) {
                    StudioColors.AccentHover
                } else {
                    StudioColors.Text
                },
                style = MaterialTheme.typography.labelMedium
            )

            Text(
                subtitle,
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        if (selected) {
            Text(
                "ТЕКУЩИЙ",
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}