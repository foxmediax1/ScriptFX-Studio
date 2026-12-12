
package net.foxmediax.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.foxmediax.app.npc.NpcViewportGizmo
import kotlin.math.roundToInt

enum class NpcViewportCameraPreset(
    val title: String,
    val symbol: String,
    val yaw: Float,
    val pitch: Float
) {
    FRONT("Спереди", "▣", 0f, 0f),
    BACK("Сзади", "▣", 180f, 0f),
    LEFT("Слева", "◧", -90f, 0f),
    RIGHT("Справа", "◨", 90f, 0f),
    TOP("Сверху", "⌃", 0f, -82f),
    BOTTOM("Снизу", "⌄", 0f, 82f),
    ISOMETRIC("Изометрия", "◇", -35f, -15f)
}

@Composable
fun NpcModelViewportHeader(
    identifier: String,
    boneCount: Int,
    cubeCount: Int,
    selectedCubeCount: Int,
    textureLoaded: Boolean,
    textureLoading: Boolean,
    textureError: Boolean,
    modifier: Modifier = Modifier
) {
    val textureLabel = when {
        textureLoading -> "PNG загружается"
        textureError -> "Ошибка PNG"
        textureLoaded -> "PNG подключена"
        else -> "Без текстуры"
    }

    val textureColor = when {
        textureError -> StudioColors.Error
        textureLoaded -> StudioColors.Success
        textureLoading -> StudioColors.Warning
        else -> StudioColors.TextMuted
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioColors.PanelRaised, RoundedCornerShape(8.dp))
            .border(1.dp, StudioColors.BorderSoft, RoundedCornerShape(8.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "3D VIEWPORT",
                color = StudioColors.Accent,
                style = MaterialTheme.typography.labelSmall
            )
            Text(
                identifier,
                color = StudioColors.Text,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1
            )
            Text(
                "$boneCount костей  ·  $cubeCount кубов",
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ViewportStatusPill(textureLabel, textureColor)

            if (selectedCubeCount > 0) {
                ViewportStatusPill(
                    "Выделено: $selectedCubeCount",
                    StudioColors.AccentHover
                )
            }
        }
    }
}

@Composable
private fun ViewportStatusPill(
    text: String,
    color: androidx.compose.ui.graphics.Color
) {
    Text(
        text = text,
        color = color,
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .background(StudioColors.Surface, RoundedCornerShape(5.dp))
            .border(1.dp, StudioColors.BorderSoft, RoundedCornerShape(5.dp))
            .padding(horizontal = 7.dp, vertical = 4.dp)
    )
}

@Composable
fun NpcModelTransformToolbar(
    mode: NpcViewportGizmo.Mode,
    hasSelection: Boolean,
    onModeSelected: (NpcViewportGizmo.Mode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioColors.Surface, RoundedCornerShape(8.dp))
            .border(1.dp, StudioColors.BorderSoft, RoundedCornerShape(8.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ViewportToolButton(
            symbol = "↔",
            title = "Перемещение",
            description = "Перемещать выбранные кубы",
            selected = mode == NpcViewportGizmo.Mode.MOVE,
            enabled = hasSelection,
            modifier = Modifier.weight(1f),
            onClick = { onModeSelected(NpcViewportGizmo.Mode.MOVE) }
        )

        ViewportToolButton(
            symbol = "⟳",
            title = "Вращение",
            description = "Вращать выбранные кубы",
            selected = mode == NpcViewportGizmo.Mode.ROTATE,
            enabled = hasSelection,
            modifier = Modifier.weight(1f),
            onClick = { onModeSelected(NpcViewportGizmo.Mode.ROTATE) }
        )
    }
}

@Composable
private fun ViewportToolButton(
    symbol: String,
    title: String,
    description: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val backgroundColor = when {
        !enabled -> StudioColors.Surface
        selected -> StudioColors.AccentSoft
        else -> StudioColors.Surface
    }

    val foregroundColor = when {
        !enabled -> StudioColors.TextDisabled
        selected -> StudioColors.AccentHover
        else -> StudioColors.TextMuted
    }

    val borderColor = if (selected && enabled) {
        StudioColors.Accent.copy(alpha = 0.65f)
    } else {
        StudioColors.BorderSoft
    }

    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .background(backgroundColor, RoundedCornerShape(6.dp))
            .border(1.dp, borderColor, RoundedCornerShape(6.dp)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 5.dp,
            vertical = 7.dp
        )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                symbol,
                color = foregroundColor,
                style = MaterialTheme.typography.titleMedium
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    title,
                    color = foregroundColor,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    description,
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

@Composable
fun NpcModelViewportFooter(
    zoom: Float,
    mode: NpcViewportGizmo.Mode,
    hasSelection: Boolean,
    onZoomChange: (Float) -> Unit,
    onResetCamera: () -> Unit,
    onCameraPreset: (NpcViewportCameraPreset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "РАКУРС КАМЕРЫ",
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.labelSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NpcViewportCameraPreset.entries.forEach { preset ->
                TextButton(
                    onClick = { onCameraPreset(preset) },
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (preset == NpcViewportCameraPreset.ISOMETRIC) {
                                StudioColors.AccentSoft
                            } else {
                                StudioColors.Surface
                            },
                            RoundedCornerShape(5.dp)
                        )
                        .border(
                            1.dp,
                            StudioColors.BorderSoft,
                            RoundedCornerShape(5.dp)
                        ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 2.dp,
                        vertical = 4.dp
                    )
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            preset.symbol,
                            color = StudioColors.AccentHover,
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            preset.title,
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            TextButton(
                onClick = {
                    onZoomChange((zoom - 0.1f).coerceIn(0.35f, 3.5f))
                },
                enabled = zoom > 0.35f,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 7.dp,
                    vertical = 3.dp
                )
            ) {
                Text(
                    "−",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Slider(
                value = zoom,
                onValueChange = onZoomChange,
                valueRange = 0.35f..3.5f,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = {
                    onZoomChange((zoom + 0.1f).coerceIn(0.35f, 3.5f))
                },
                enabled = zoom < 3.5f,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 7.dp,
                    vertical = 3.dp
                )
            ) {
                Text(
                    "+",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )
            }

            Text(
                "${(zoom * 100f).roundToInt()}%",
                color = StudioColors.AccentHover,
                style = MaterialTheme.typography.labelMedium
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    !hasSelection ->
                        "Выбери куб для работы с манипулятором"
                    mode == NpcViewportGizmo.Mode.MOVE ->
                        "Перетаскивай оси X, Y, Z для перемещения"
                    else ->
                        "Перетаскивай кольца X, Y, Z для вращения"
                },
                color = StudioColors.TextMuted,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f)
            )

            TextButton(
                onClick = onResetCamera,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 8.dp,
                    vertical = 3.dp
                )
            ) {
                Text(
                    "Сброс камеры",
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
