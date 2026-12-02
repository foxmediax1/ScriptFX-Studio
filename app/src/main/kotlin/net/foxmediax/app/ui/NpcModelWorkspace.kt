package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoGeometryEditor
import net.foxmediax.app.npc.GeckoGeometryLoader
import java.io.File
import kotlin.math.abs

@Composable
fun NpcModelWorkspace(
    geometry: GeckoGeometryLoader.Geometry?,
    textureFile: File?,
    modifier: Modifier = Modifier
) {
    // Оригинальная geometry остаётся неизменной.
    // Редактор работает с отдельной копией состояния.
    var editableGeometry by remember(geometry) {
        mutableStateOf(geometry)
    }

    var selectedBoneName by remember(geometry) {
        mutableStateOf<String?>(null)
    }

    val displayedGeometry = editableGeometry

    fun updateBoneTransform(
        boneName: String,
        pivot: GeckoGeometryLoader.Vec3,
        rotation: GeckoGeometryLoader.Vec3?
    ) {
        val current = editableGeometry ?: return

        editableGeometry = GeckoGeometryEditor.updateBoneTransform(
            geometry = current,
            boneName = boneName,
            pivot = pivot,
            rotation = rotation
        )
    }

    fun restoreBoneTransform(boneName: String) {
        val current = editableGeometry ?: return
        val original = geometry ?: return

        editableGeometry = GeckoGeometryEditor.restoreBoneTransform(
            geometry = current,
            originalGeometry = original,
            boneName = boneName
        )
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NpcModelViewport(
            geometry = displayedGeometry,
            textureFile = textureFile,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            selectedBoneName = selectedBoneName,
            onBoneSelected = {
                selectedBoneName = it
            }
        )

        NpcBoneInspector(
            geometry = displayedGeometry,
            originalGeometry = geometry,
            selectedBoneName = selectedBoneName,
            onClearSelection = {
                selectedBoneName = null
            },
            onUpdateTransform = ::updateBoneTransform,
            onRestoreTransform = ::restoreBoneTransform,
            modifier = Modifier
                .width(270.dp)
                .fillMaxHeight()
        )
    }
}

@Composable
fun NpcBoneInspector(
    geometry: GeckoGeometryLoader.Geometry?,
    originalGeometry: GeckoGeometryLoader.Geometry?,
    selectedBoneName: String?,
    onClearSelection: () -> Unit,
    onUpdateTransform: (
        String,
        GeckoGeometryLoader.Vec3,
        GeckoGeometryLoader.Vec3?
    ) -> Unit,
    onRestoreTransform: (String) -> Unit,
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
        selectedBoneName
    ) {
        originalGeometry?.bones?.firstOrNull {
            it.name == selectedBoneName
        }
    }

    val hasTransformChanges = selectedBone != null &&
            originalBone != null &&
            (
                    selectedBone.pivot != originalBone.pivot ||
                            selectedBone.rotation != originalBone.rotation
                    )

    Column(
        modifier = modifier
            .background(
                StudioColors.Surface,
                RoundedCornerShape(8.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(8.dp)
            )
            .padding(10.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Инспектор кости",
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = onClearSelection,
                enabled = selectedBone != null,
                contentPadding = PaddingValues(
                    horizontal = 4.dp,
                    vertical = 2.dp
                )
            ) {
                Text("Снять")
            }
        }

        when {
            geometry == null -> {
                InspectorHint(
                    "Геометрия модели не загружена."
                )
            }

            selectedBone == null -> {
                InspectorHint(
                    "Щёлкни по части модели, чтобы выбрать соответствующую кость."
                )
            }

            else -> {
                Text(
                    selectedBone.name,
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.titleMedium
                )

                if (hasTransformChanges) {
                    Text(
                        "Есть несохранённые изменения",
                        color = StudioColors.AccentHover,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                HorizontalDivider(
                    color = StudioColors.Border
                )

                BoneParameter(
                    label = "Родитель",
                    value = selectedBone.parent ?: "Нет"
                )

                BoneParameter(
                    label = "Количество кубов",
                    value = selectedBone.cubes.size.toString()
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Положение Pivot",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge
                )

                Vector3Editor(
                    key = "${selectedBone.name}:pivot",
                    label = "Pivot",
                    value = selectedBone.pivot,
                    onApply = { newPivot ->
                        onUpdateTransform(
                            selectedBone.name,
                            newPivot,
                            selectedBone.rotation
                        )
                    }
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                Text(
                    "Вращение Rotation",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge
                )

                Vector3Editor(
                    key = "${selectedBone.name}:rotation",
                    label = "Rotation",
                    value = selectedBone.rotation
                        ?: GeckoGeometryLoader.Vec3.ZERO,
                    onApply = { newRotation ->
                        onUpdateTransform(
                            selectedBone.name,
                            selectedBone.pivot,
                            newRotation
                        )
                    }
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                BoneParameter(
                    label = "Inflate",
                    value = selectedBone.inflate.toString()
                )

                BoneParameter(
                    label = "Mirror UV",
                    value = booleanText(selectedBone.mirror)
                )

                BoneParameter(
                    label = "Reset",
                    value = booleanText(selectedBone.reset)
                )

                HorizontalDivider(
                    color = StudioColors.Border
                )

                OutlinedButton(
                    onClick = {
                        onRestoreTransform(selectedBone.name)
                    },
                    enabled = hasTransformChanges,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Сбросить трансформации")
                }

                Text(
                    "Изменения влияют на текущий предпросмотр. Исходный файл модели не перезаписывается.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
private fun Vector3Editor(
    key: String,
    label: String,
    value: GeckoGeometryLoader.Vec3,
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

    val parsedVector = remember(x, y, z) {
        val parsedX = parseCoordinate(x)
        val parsedY = parseCoordinate(y)
        val parsedZ = parseCoordinate(z)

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

    val canApply = parsedVector != null &&
            parsedVector != value

    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        AxisInput(
            axis = "X",
            value = x,
            onValueChange = {
                x = it
            }
        )

        AxisInput(
            axis = "Y",
            value = y,
            onValueChange = {
                y = it
            }
        )

        AxisInput(
            axis = "Z",
            value = z,
            onValueChange = {
                z = it
            }
        )

        Button(
            onClick = {
                parsedVector?.let(onApply)
            },
            enabled = canApply,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Применить")
        }

        if (parsedVector == null) {
            Text(
                "Введи корректные числа в допустимом диапазоне.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun AxisInput(
    axis: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(
            axis,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(12.dp)
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(
                color = StudioColors.Text
            ),
            modifier = Modifier
                .weight(1f)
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
    }
}

@Composable
private fun InspectorHint(
    message: String
) {
    Text(
        message,
        color = StudioColors.TextMuted,
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun BoneParameter(
    label: String,
    value: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp)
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

private fun parseCoordinate(value: String): Float? {
    val parsed = value
        .trim()
        .replace(',', '.')
        .toFloatOrNull()
        ?: return null

    if (!parsed.isFinite()) {
        return null
    }

    if (abs(parsed) > 1_000_000f) {
        return null
    }

    return parsed
}

private fun booleanText(value: Boolean): String {
    return if (value) "Включено" else "Выключено"
}