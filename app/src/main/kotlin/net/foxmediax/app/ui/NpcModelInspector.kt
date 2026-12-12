
package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoGeometryLoader

@Composable
fun NpcBoneInspector(
    geometry: GeckoGeometryLoader.Geometry?,
    originalGeometry: GeckoGeometryLoader.Geometry?,
    selectedBoneName: String?,
    selectedCubeIndex: Int?,
    selectedCubeIndices: Set<Int>,
    onClearSelection: () -> Unit,
    onToggleCubeSelection: (Int) -> Unit,
    onSelectAllCubes: () -> Unit,
    onClearCubeSelection: () -> Unit,
    onUpdateBoneState: (
        String,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?,
        Float,
        Boolean,
        Boolean
    ) -> Unit,
    onRestoreTransform: (String) -> Unit,
    onUpdateCube: (
        String,
        Int,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?,
        GeckoGeometryLoader.Vec3?,
        Float?
    ) -> Unit,
    onRestoreCube: (String, Int) -> Unit,
    onUpdateCubeUv: (
        String,
        Int,
        GeckoGeometryLoader.CubeUv
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedBone = remember(
        geometry,
        selectedBoneName
    ) {
        geometry?.bones?.firstOrNull {
            it.name == selectedBoneName
        }
    }

    val originalBone = remember(
        originalGeometry,
        selectedBoneName,
        selectedBone?.sourceName
    ) {
        originalGeometry?.bones?.firstOrNull {
            it.name == selectedBoneName ||
                    (
                            selectedBone?.sourceName != null &&
                                    it.name == selectedBone.sourceName
                            )
        }
    }

    val selectedCube = selectedBone
        ?.cubes
        ?.getOrNull(selectedCubeIndex ?: -1)

    val originalCube = selectedCube
        ?.sourceIndex
        ?.let { sourceIndex ->
            originalBone?.cubes?.firstOrNull {
                it.sourceIndex == sourceIndex
            }
        }

    val hasTransformChanges = selectedBone != null &&
            originalBone != null &&
            (
                    selectedBone.pivot != originalBone.pivot ||
                            selectedBone.rotation != originalBone.rotation
                    )

    val hasCubeChanges = selectedCube != null &&
            originalCube != null &&
            selectedCube != originalCube

    val hasBonePropertiesChanges = selectedBone != null &&
            originalBone != null &&
            (
                    selectedBone.inflate != originalBone.inflate ||
                            selectedBone.mirror != originalBone.mirror ||
                            selectedBone.reset != originalBone.reset
                    )

    val selectedCount = selectedCubeIndices.size
    val totalCubeCount = selectedBone?.cubes?.size ?: 0

    val textureWidth = geometry?.description?.textureWidth ?: 64
    val textureHeight = geometry?.description?.textureHeight ?: 64

    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(10.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(10.dp)
            )
            .verticalScroll(rememberScrollState())
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "ИНСПЕКТОР",
                    color = StudioColors.Accent,
                    style = MaterialTheme.typography.labelSmall
                )

                Text(
                    "Свойства модели",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            TextButton(
                onClick = onClearSelection,
                enabled = selectedBone != null,
                contentPadding = PaddingValues(
                    horizontal = 7.dp,
                    vertical = 4.dp
                )
            ) {
                Text("Снять")
            }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        when {
            geometry == null -> {
                ModelInspectorEmptyState(
                    title = "Модель не загружена",
                    description = "Загрузи геометрию GeckoLib, чтобы редактировать кости и кубы."
                )
            }

            selectedBone == null -> {
                ModelInspectorEmptyState(
                    title = "Ничего не выбрано",
                    description = "Выбери кость в дереве слева или непосредственно в окне 3D-просмотра."
                )
            }

            else -> {
                ModelInspectorSection(
                    title = "Выбранная кость",
                    subtitle = "BONE"
                ) {
                    Text(
                        selectedBone.name,
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.titleLarge
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ModelInspectorMetric(
                            label = "РОДИТЕЛЬ",
                            value = selectedBone.parent ?: "Корневая",
                            modifier = Modifier.weight(1f)
                        )

                        ModelInspectorMetric(
                            label = "КУБЫ",
                            value = selectedBone.cubes.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (
                        hasTransformChanges ||
                        hasCubeChanges ||
                        hasBonePropertiesChanges
                    ) {
                        ModelInspectorStatus(
                            text = "Есть несохранённые изменения",
                            color = StudioColors.Warning
                        )
                    }
                }

                ModelInspectorSection(
                    title = "Трансформация",
                    subtitle = "Локальные координаты кости"
                ) {
                    ModelInspectorVectorEditor(
                        key = "${selectedBone.name}:bone:pivot",
                        label = "Pivot",
                        value = selectedBone.pivot,
                        onApply = { newValue ->
                            onUpdateBoneState(
                                selectedBone.name,
                                newValue,
                                selectedBone.rotation,
                                selectedBone.inflate,
                                selectedBone.mirror,
                                selectedBone.reset
                            )
                        }
                    )

                    ModelInspectorVectorEditor(
                        key = "${selectedBone.name}:bone:rotation",
                        label = "Rotation",
                        value = selectedBone.rotation
                            ?: GeckoGeometryLoader.Vec3.ZERO,
                        onApply = { newValue ->
                            onUpdateBoneState(
                                selectedBone.name,
                                selectedBone.pivot,
                                newValue,
                                selectedBone.inflate,
                                selectedBone.mirror,
                                selectedBone.reset
                            )
                        }
                    )

                    OutlinedButton(
                        onClick = {
                            onRestoreTransform(selectedBone.name)
                        },
                        enabled = hasTransformChanges,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(
                            horizontal = 8.dp,
                            vertical = 7.dp
                        )
                    ) {
                        Text("Сбросить трансформацию")
                    }
                }

                ModelInspectorSection(
                    title = "Кубы",
                    subtitle = "Выделение и выбор активного элемента"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Выделено",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            "$selectedCount / $totalCubeCount",
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    if (selectedBone.cubes.isEmpty()) {
                        ModelInspectorEmptyState(
                            title = "Нет кубов",
                            description = "Добавь куб через панель структуры модели."
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextButton(
                                onClick = onSelectAllCubes,
                                enabled = selectedCubeIndices.size != totalCubeCount,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(
                                    horizontal = 3.dp,
                                    vertical = 4.dp
                                )
                            ) {
                                Text(
                                    "Выделить все",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }

                            TextButton(
                                onClick = onClearCubeSelection,
                                enabled = selectedCubeIndices.isNotEmpty(),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(
                                    horizontal = 3.dp,
                                    vertical = 4.dp
                                )
                            ) {
                                Text(
                                    "Снять выделение",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            selectedBone.cubes.forEachIndexed { index, cube ->
                                val isSelected = index in selectedCubeIndices
                                val isActive = index == selectedCubeIndex

                                ModelInspectorCubeItem(
                                    index = index,
                                    size = cube.size,
                                    selected = isSelected,
                                    active = isActive,
                                    onClick = {
                                        onToggleCubeSelection(index)
                                    }
                                )
                            }
                        }

                        Text(
                            "Нажми на куб, чтобы добавить его в выделение или убрать из группы. Активный куб редактируется ниже.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (selectedCubeIndices.size > 1) {
                    ModelInspectorSection(
                        title = "Групповое выделение",
                        subtitle = "Несколько элементов"
                    ) {
                        Text(
                            "Выбрано ${selectedCubeIndices.size} кубов",
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(
                            "Перемещение и вращение через манипулятор в 3D-окне применяется ко всей выделенной группе.",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (selectedCube != null && selectedCubeIndex != null) {
                    ModelInspectorCubeEditor(
                        boneName = selectedBone.name,
                        cubeIndex = selectedCubeIndex,
                        cube = selectedCube,
                        originalCube = originalCube,
                        inheritedInflate = selectedBone.inflate,
                        hasChanges = hasCubeChanges,
                        textureWidth = textureWidth,
                        textureHeight = textureHeight,
                        onUpdate = onUpdateCube,
                        onUpdateUv = onUpdateCubeUv,
                        onRestore = onRestoreCube
                    )
                }

                ModelInspectorSection(
                    title = "Дополнительные свойства",
                    subtitle = "Параметры GeckoLib"
                ) {
                    ModelInspectorScalarEditor(
                        key = "${selectedBone.name}:bone:inflate",
                        label = "Bone Inflate",
                        value = selectedBone.inflate,
                        onApply = { newValue ->
                            onUpdateBoneState(
                                selectedBone.name,
                                selectedBone.pivot,
                                selectedBone.rotation,
                                newValue,
                                selectedBone.mirror,
                                selectedBone.reset
                            )
                        }
                    )

                    ModelInspectorBooleanEditor(
                        label = "Mirror UV",
                        checked = selectedBone.mirror,
                        onCheckedChange = { checked ->
                            onUpdateBoneState(
                                selectedBone.name,
                                selectedBone.pivot,
                                selectedBone.rotation,
                                selectedBone.inflate,
                                checked,
                                selectedBone.reset
                            )
                        }
                    )

                    ModelInspectorBooleanEditor(
                        label = "Reset",
                        checked = selectedBone.reset,
                        onCheckedChange = { checked ->
                            onUpdateBoneState(
                                selectedBone.name,
                                selectedBone.pivot,
                                selectedBone.rotation,
                                selectedBone.inflate,
                                selectedBone.mirror,
                                checked
                            )
                        }
                    )

                    OutlinedButton(
                        onClick = {
                            originalBone?.let { source ->
                                onUpdateBoneState(
                                    selectedBone.name,
                                    selectedBone.pivot,
                                    selectedBone.rotation,
                                    source.inflate,
                                    source.mirror,
                                    source.reset
                                )
                            }
                        },
                        enabled = hasBonePropertiesChanges && originalBone != null,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(
                            horizontal = 8.dp,
                            vertical = 7.dp
                        )
                    ) {
                        Text("Сбросить дополнительные свойства")
                    }
                }

                Text(
                    "Изменения геометрии сохраняются кнопкой «Сохранить модель» в верхней панели редактора.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun ModelInspectorCubeEditor(
    boneName: String,
    cubeIndex: Int,
    cube: GeckoGeometryLoader.Cube,
    originalCube: GeckoGeometryLoader.Cube?,
    inheritedInflate: Float,
    hasChanges: Boolean,
    textureWidth: Int,
    textureHeight: Int,
    onUpdate: (
        String,
        Int,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?,
        GeckoGeometryLoader.Vec3?,
        Float?
    ) -> Unit,
    onUpdateUv: (
        String,
        Int,
        GeckoGeometryLoader.CubeUv
    ) -> Unit,
    onRestore: (String, Int) -> Unit
) {
    val effectivePivot = cube.pivot ?: GeckoGeometryLoader.Vec3(
        x = cube.origin.x + cube.size.x * 0.5f,
        y = cube.origin.y + cube.size.y * 0.5f,
        z = cube.origin.z + cube.size.z * 0.5f
    )

    val effectiveRotation = cube.rotation
        ?: GeckoGeometryLoader.Vec3.ZERO

    ModelInspectorSection(
        title = "Активный куб",
        subtitle = "CUBE №${cubeIndex + 1}"
    ) {
        Text(
            "Размер геометрии",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        ModelInspectorVectorEditor(
            key = "$boneName:$cubeIndex:origin",
            label = "Origin",
            value = cube.origin,
            onApply = { newValue ->
                onUpdate(
                    boneName,
                    cubeIndex,
                    newValue,
                    cube.size,
                    cube.pivot,
                    cube.rotation,
                    cube.inflate
                )
            }
        )

        ModelInspectorVectorEditor(
            key = "$boneName:$cubeIndex:size",
            label = "Size",
            value = cube.size,
            minimum = 0f,
            onApply = { newValue ->
                onUpdate(
                    boneName,
                    cubeIndex,
                    cube.origin,
                    newValue,
                    cube.pivot,
                    cube.rotation,
                    cube.inflate
                )
            }
        )

        HorizontalDivider(
            color = StudioColors.Border
        )

        Text(
            "Трансформация",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        ModelInspectorVectorEditor(
            key = "$boneName:$cubeIndex:pivot",
            label = "Pivot",
            value = effectivePivot,
            onApply = { newValue ->
                onUpdate(
                    boneName,
                    cubeIndex,
                    cube.origin,
                    cube.size,
                    newValue,
                    cube.rotation,
                    cube.inflate
                )
            }
        )

        ModelInspectorVectorEditor(
            key = "$boneName:$cubeIndex:rotation",
            label = "Rotation",
            value = effectiveRotation,
            onApply = { newValue ->
                onUpdate(
                    boneName,
                    cubeIndex,
                    cube.origin,
                    cube.size,
                    cube.pivot,
                    newValue,
                    cube.inflate
                )
            }
        )

        ModelInspectorScalarEditor(
            key = "$boneName:$cubeIndex:inflate",
            label = "Inflate",
            value = cube.inflate ?: inheritedInflate,
            onApply = { newValue ->
                onUpdate(
                    boneName,
                    cubeIndex,
                    cube.origin,
                    cube.size,
                    cube.pivot,
                    cube.rotation,
                    newValue
                )
            }
        )

        if (cube.inflate == null) {
            Text(
                "Сейчас используется наследуемое значение кости: $inheritedInflate",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        } else {
            OutlinedButton(
                onClick = {
                    onUpdate(
                        boneName,
                        cubeIndex,
                        cube.origin,
                        cube.size,
                        cube.pivot,
                        cube.rotation,
                        null
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(
                    horizontal = 8.dp,
                    vertical = 6.dp
                )
            ) {
                Text("Использовать Inflate кости")
            }
        }

        HorizontalDivider(
            color = StudioColors.Border
        )

        CubeUvInspector(
            uv = cube.uv,
            textureWidth = textureWidth,
            textureHeight = textureHeight,
            onApply = { updatedUv ->
                onUpdateUv(
                    boneName,
                    cubeIndex,
                    updatedUv
                )
            }
        )

        OutlinedButton(
            onClick = {
                onRestore(boneName, cubeIndex)
            },
            enabled = hasChanges && originalCube != null,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(
                horizontal = 8.dp,
                vertical = 7.dp
            )
        ) {
            Text("Сбросить параметры куба")
        }
    }
}

@Composable
private fun ModelInspectorSection(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.PanelRaised,
                RoundedCornerShape(8.dp)
            )
            .border(
                1.dp,
                StudioColors.BorderSoft,
                RoundedCornerShape(8.dp)
            )
            .padding(9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                title,
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall
            )

            if (subtitle != null) {
                Text(
                    subtitle,
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }

        content()
    }
}

@Composable
private fun ModelInspectorCubeItem(
    index: Int,
    size: GeckoGeometryLoader.Vec3,
    selected: Boolean,
    active: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = when {
        active -> StudioColors.Selection
        selected -> StudioColors.AccentSoft
        else -> StudioColors.Surface
    }

    val borderColor = when {
        active -> StudioColors.Accent
        selected -> StudioColors.Border
        else -> StudioColors.BorderSoft
    }

    val textColor = when {
        active -> StudioColors.AccentHover
        selected -> StudioColors.Text
        else -> StudioColors.TextMuted
    }

    TextButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                backgroundColor,
                RoundedCornerShape(6.dp)
            )
            .border(
                1.dp,
                borderColor,
                RoundedCornerShape(6.dp)
            ),
        contentPadding = PaddingValues(
            horizontal = 8.dp,
            vertical = 7.dp
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                when {
                    active -> "●"
                    selected -> "◆"
                    else -> "○"
                },
                color = textColor,
                style = MaterialTheme.typography.labelMedium
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    "Куб №${index + 1}",
                    color = textColor,
                    style = MaterialTheme.typography.labelMedium
                )

                Text(
                    "${size.x} × ${size.y} × ${size.z}",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (active) {
                Text(
                    "АКТИВНЫЙ",
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun ModelInspectorVectorEditor(
    key: String,
    label: String,
    value: GeckoGeometryLoader.Vec3,
    minimum: Float = -1_000_000f,
    onApply: (GeckoGeometryLoader.Vec3) -> Unit
) {
    var x by remember(key, value) {
        mutableStateOf(value.x.toString())
    }

    var y by remember(key, value) {
        mutableStateOf(value.y.toString())
    }

    var z by remember(key, value) {
        mutableStateOf(value.z.toString())
    }

    val parsed = remember(x, y, z, minimum) {
        val parsedX = modelInspectorParseCoordinate(x, minimum)
        val parsedY = modelInspectorParseCoordinate(y, minimum)
        val parsedZ = modelInspectorParseCoordinate(z, minimum)

        if (
            parsedX != null &&
            parsedY != null &&
            parsedZ != null
        ) {
            GeckoGeometryLoader.Vec3(
                parsedX,
                parsedY,
                parsedZ
            )
        } else {
            null
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ModelInspectorAxisField(
                axis = "X",
                value = x,
                onValueChange = { x = it },
                modifier = Modifier.weight(1f)
            )

            ModelInspectorAxisField(
                axis = "Y",
                value = y,
                onValueChange = { y = it },
                modifier = Modifier.weight(1f)
            )

            ModelInspectorAxisField(
                axis = "Z",
                value = z,
                onValueChange = { z = it },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (parsed == null) {
                Text(
                    if (minimum == 0f) {
                        "Допустимый диапазон: 0–1 000 000"
                    } else {
                        "Некорректное значение"
                    },
                    color = StudioColors.Warning,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    "X / Y / Z",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
            }

            TextButton(
                onClick = {
                    parsed?.let(onApply)
                },
                enabled = parsed != null && parsed != value,
                contentPadding = PaddingValues(
                    horizontal = 8.dp,
                    vertical = 3.dp
                )
            ) {
                Text("Применить")
            }
        }
    }
}

@Composable
private fun ModelInspectorAxisField(
    axis: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .background(
                StudioColors.Background,
                RoundedCornerShape(5.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(5.dp)
            )
            .padding(
                horizontal = 6.dp,
                vertical = 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            axis,
            color = StudioColors.Accent,
            style = MaterialTheme.typography.labelSmall
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = StudioColors.Text
            ),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ModelInspectorScalarEditor(
    key: String,
    label: String,
    value: Float,
    onApply: (Float) -> Unit
) {
    var text by remember(key, value) {
        mutableStateOf(value.toString())
    }

    val parsed = remember(text) {
        text.trim()
            .replace(',', '.')
            .toFloatOrNull()
            ?.takeIf {
                it.isFinite() && it in -64f..64f
            }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        BasicTextField(
            value = text,
            onValueChange = { text = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = StudioColors.Text
            ),
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    StudioColors.Background,
                    RoundedCornerShape(5.dp)
                )
                .border(
                    1.dp,
                    StudioColors.Border,
                    RoundedCornerShape(5.dp)
                )
                .padding(
                    horizontal = 9.dp,
                    vertical = 8.dp
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (parsed == null) {
                Text(
                    "Значение должно быть от -64 до 64.",
                    color = StudioColors.Warning,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    "Float",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
            }

            TextButton(
                onClick = {
                    parsed?.let(onApply)
                },
                enabled = parsed != null && parsed != value,
                contentPadding = PaddingValues(
                    horizontal = 8.dp,
                    vertical = 3.dp
                )
            ) {
                Text("Применить")
            }
        }
    }
}

@Composable
private fun ModelInspectorMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(6.dp)
            )
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Text(
            value,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun ModelInspectorBooleanEditor(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.Surface,
                RoundedCornerShape(6.dp)
            )
            .border(
                1.dp,
                StudioColors.BorderSoft,
                RoundedCornerShape(6.dp)
            )
            .padding(
                horizontal = 9.dp,
                vertical = 5.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ModelInspectorProperty(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )

        Text(
            value,
            color = StudioColors.Text,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun ModelInspectorStatus(
    text: String,
    color: androidx.compose.ui.graphics.Color
) {
    Text(
        text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.Surface,
                RoundedCornerShape(5.dp)
            )
            .padding(
                horizontal = 8.dp,
                vertical = 6.dp
            )
    )
}

@Composable
private fun ModelInspectorEmptyState(
    title: String,
    description: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.PanelRaised,
                RoundedCornerShape(8.dp)
            )
            .border(
                1.dp,
                StudioColors.BorderSoft,
                RoundedCornerShape(8.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            title,
            color = StudioColors.Text,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            description,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun modelInspectorParseCoordinate(
    value: String,
    minimum: Float
): Float? {
    val parsed = value
        .trim()
        .replace(',', '.')
        .toFloatOrNull()
        ?: return null

    if (!parsed.isFinite()) {
        return null
    }

    if (parsed < minimum || parsed > 1_000_000f) {
        return null
    }

    return parsed
}

private fun modelInspectorBoolean(value: Boolean): String {
    return if (value) "Включено" else "Выключено"
}
