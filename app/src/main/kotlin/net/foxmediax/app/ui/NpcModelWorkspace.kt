package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import net.foxmediax.app.npc.GeckoGeometryLoader
import java.io.File

@Composable
fun NpcModelWorkspace(
    geometry: GeckoGeometryLoader.Geometry?,
    textureFile: File?,
    modifier: Modifier = Modifier
) {
    var selectedBoneName by remember(geometry) {
        mutableStateOf<String?>(null)
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NpcModelViewport(
            geometry = geometry,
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
            geometry = geometry,
            selectedBoneName = selectedBoneName,
            onClearSelection = {
                selectedBoneName = null
            },
            modifier = Modifier
                .width(190.dp)
                .fillMaxHeight()
        )
    }
}

@Composable
fun NpcBoneInspector(
    geometry: GeckoGeometryLoader.Geometry?,
    selectedBoneName: String?,
    onClearSelection: () -> Unit,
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

                BoneParameter(
                    label = "Pivot",
                    value = selectedBone.pivot.formatVector()
                )

                BoneParameter(
                    label = "Rotation",
                    value = selectedBone.rotation?.formatVector()
                        ?: "0, 0, 0"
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

                Text(
                    "Параметры исходной геометрии. Редактирование костей будет добавлено следующим этапом.",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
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

private fun GeckoGeometryLoader.Vec3.formatVector(): String {
    return "$x, $y, $z"
}

private fun booleanText(value: Boolean): String {
    return if (value) "Включено" else "Выключено"
}