
package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeFaceUv
import net.foxmediax.app.npc.GeckoGeometryLoader.CubeUv
import net.foxmediax.app.npc.GeckoGeometryLoader.Vec2

@Composable
fun CubeUvInspector(
    uv: CubeUv,
    textureWidth: Int,
    textureHeight: Int,
    onApply: (CubeUv) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            color = StudioColors.Border
        )

        Text(
            "UV-развёртка",
            color = StudioColors.AccentHover,
            style = MaterialTheme.typography.titleSmall
        )

        Text(
            "Размер текстуры: ${textureWidth} × ${textureHeight}",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        if (uv.boxUv != null) {
            Text(
                "Режим Box UV",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            UvVectorEditor(
                key = "box",
                label = "Начальная координата",
                value = uv.boxUv,
                onApply = { newValue ->
                    onApply(
                        CubeUv(
                            boxUv = newValue
                        )
                    )
                }
            )
        } else {
            Text(
                "Режим UV отдельных граней",
                color = StudioColors.Text,
                style = MaterialTheme.typography.labelMedium
            )

            uv.faces.forEach { (faceName, face) ->
                FaceUvEditor(
                    key = faceName,
                    faceName = faceName,
                    face = face,
                    onApply = { updatedFace ->
                        val updatedFaces = uv.faces.toMutableMap()

                        updatedFaces[faceName] = updatedFace

                        onApply(
                            uv.copy(
                                faces = updatedFaces
                            )
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun FaceUvEditor(
    key: String,
    faceName: String,
    face: CubeFaceUv,
    onApply: (CubeFaceUv) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .background(
                StudioColors.Background,
                RoundedCornerShape(6.dp)
            )
            .border(
                1.dp,
                StudioColors.Border,
                RoundedCornerShape(6.dp)
            )
            .padding(8.dp)
    ) {
        Text(
            text = faceLabel(faceName),
            color = StudioColors.AccentHover,
            style = MaterialTheme.typography.labelLarge
        )

        UvVectorEditor(
            key = "$key:offset",
            label = "UV",
            value = face.uv,
            onApply = { newValue ->
                onApply(
                    face.copy(
                        uv = newValue
                    )
                )
            }
        )

        UvVectorEditor(
            key = "$key:size",
            label = "Размер UV",
            value = face.uvSize,
            onApply = { newValue ->
                onApply(
                    face.copy(
                        uvSize = newValue
                    )
                )
            }
        )

        Text(
            "Поворот",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(0, 90, 180, 270).forEach { rotation ->
                OutlinedButton(
                    onClick = {
                        onApply(
                            face.copy(
                                uvRotation = rotation
                            )
                        )
                    },
                    enabled = face.uvRotation != rotation,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(
                        horizontal = 2.dp,
                        vertical = 4.dp
                    )
                ) {
                    Text(
                        "${rotation}°",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun UvVectorEditor(
    key: String,
    label: String,
    value: Vec2,
    onApply: (Vec2) -> Unit
) {
    var uText by remember(key, value) {
        mutableStateOf(value.x.toString())
    }

    var vText by remember(key, value) {
        mutableStateOf(value.y.toString())
    }

    val parsed = remember(uText, vText) {
        val u = parseUvCoordinate(uText)
        val v = parseUvCoordinate(vText)

        if (u != null && v != null) {
            Vec2(u, v)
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
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UvAxisInput(
                axis = "U",
                value = uText,
                onValueChange = { uText = it },
                modifier = Modifier.weight(1f)
            )

            UvAxisInput(
                axis = "V",
                value = vText,
                onValueChange = { vText = it },
                modifier = Modifier.weight(1f)
            )
        }

        Button(
            onClick = {
                parsed?.let(onApply)
            },
            enabled = parsed != null && parsed != value,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Применить UV")
        }

        if (parsed == null) {
            Text(
                "Введи корректные конечные числовые координаты.",
                color = StudioColors.Warning,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun UvAxisInput(
    axis: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            axis,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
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
                    StudioColors.Surface,
                    RoundedCornerShape(4.dp)
                )
                .border(
                    1.dp,
                    StudioColors.Border,
                    RoundedCornerShape(4.dp)
                )
                .padding(
                    horizontal = 7.dp,
                    vertical = 7.dp
                )
        )
    }
}

private fun parseUvCoordinate(
    value: String
): Float? {
    val parsed = value
        .trim()
        .replace(',', '.')
        .toFloatOrNull()
        ?: return null

    if (!parsed.isFinite()) {
        return null
    }

    if (kotlin.math.abs(parsed) > 1_000_000f) {
        return null
    }

    return parsed
}

private fun faceLabel(
    faceName: String
): String {
    return when (faceName) {
        "north" -> "Северная грань"
        "south" -> "Южная грань"
        "east" -> "Восточная грань"
        "west" -> "Западная грань"
        "up" -> "Верхняя грань"
        "down" -> "Нижняя грань"
        else -> faceName
    }
}
