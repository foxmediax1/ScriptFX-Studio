package net.foxmediax.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.foxmediax.utils.nodes.NodeKind

// =========================================================
// PALETTE ENTRY
// =========================================================

data class PaletteEntry(
    val kind: NodeKind,
    val title: String,
    val description: String,
    val defaultParams: Map<String, String> = emptyMap()
)

// =========================================================
// DEFAULT NODES
// =========================================================

val DefaultPalette = listOf(

    PaletteEntry(
        kind = NodeKind.PRINT,
        title = "Сообщение в чат",
        description = "Вывести текст в чат игрока",
        defaultParams = mapOf(
            "text" to "Привет, мир!"
        )
    ),

    PaletteEntry(
        kind = NodeKind.WAIT,
        title = "Ожидание",
        description = "Приостановить сценарий на время",
        defaultParams = mapOf(
            "ms" to "1000"
        )
    ),

    PaletteEntry(
        kind = NodeKind.DELAY,
        title = "Задержка",
        description = "Приостановить сценарий на время",
        defaultParams = mapOf(
            "ms" to "1000"
        )
    ),

    PaletteEntry(
        kind = NodeKind.CALL,
        title = "Запустить сценарий",
        description = "Запустить другой сценарий параллельно",
        defaultParams = mapOf(
            "target" to "other.sfxs"
        )
    ),

    PaletteEntry(
        kind = NodeKind.IF,
        title = "Условие IF",
        description = "Выполнить блок при совпадении значения",
        defaultParams = mapOf(
            "variable" to "dialog_button",
            "value" to "1"
        )
    )
)

// =========================================================
// PALETTE COLORS
// =========================================================

private fun paletteColor(kind: NodeKind): Color {
    return when (kind) {

        NodeKind.IF ->
            Color(0xFFB99ADF)

        NodeKind.WAIT,
        NodeKind.DELAY ->
            Color(0xFFE0BD86)

        NodeKind.PRINT ->
            Color(0xFF91C4B0)

        NodeKind.CALL ->
            Color(0xFF9BB5DC)

        NodeKind.START ->
            StudioColors.Success

        NodeKind.END ->
            StudioColors.Error

        else ->
            StudioColors.Accent
    }
}

private fun paletteCategory(kind: NodeKind): String {
    return when (kind) {

        NodeKind.IF ->
            "ЛОГИКА"

        NodeKind.WAIT,
        NodeKind.DELAY ->
            "ВРЕМЯ"

        NodeKind.START,
        NodeKind.END ->
            "СОБЫТИЯ"

        else ->
            "ДЕЙСТВИЯ"
    }
}

private fun paletteGlyph(kind: NodeKind): String {
    return when (kind) {

        NodeKind.PRINT -> "MSG"
        NodeKind.WAIT -> "WAIT"
        NodeKind.DELAY -> "TIME"
        NodeKind.CALL -> "CALL"
        NodeKind.IF -> "IF"

        NodeKind.START -> "START"
        NodeKind.END -> "END"

        else -> kind.name.take(4)
    }
}

// =========================================================
// NODE PALETTE
// =========================================================

@Composable
fun NodePalette(
    onAdd: (PaletteEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember {
        mutableStateOf("")
    }

    val filtered = remember(query) {

        if (query.isBlank()) {
            DefaultPalette
        } else {
            DefaultPalette.filter { entry ->

                entry.title.contains(
                    query.trim(),
                    ignoreCase = true
                ) || entry.description.contains(
                    query.trim(),
                    ignoreCase = true
                ) || entry.kind.name.contains(
                    query.trim(),
                    ignoreCase = true
                )
            }
        }
    }

    Column(
        modifier = modifier
            .background(StudioColors.Panel)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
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
                    text = "Библиотека узлов",
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    text = "Элементы сценария",
                    color = StudioColors.TextMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Surface(
                color = StudioColors.AccentSoft,
                shape = CircleShape
            ) {

                Text(
                    text = filtered.size.toString(),
                    modifier = Modifier.padding(
                        horizontal = 10.dp,
                        vertical = 5.dp
                    ),
                    color = StudioColors.AccentHover,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        // =================================================
        // SEARCH
        // =================================================

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = {
                Text(
                    "Поиск узлов...",
                    color = StudioColors.TextDisabled
                )
            },
            leadingIcon = {
                Text(
                    "⌕",
                    color = StudioColors.Accent,
                    fontSize = 23.sp
                )
            },
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = StudioColors.Accent,
                unfocusedBorderColor = StudioColors.Border,
                focusedContainerColor = StudioColors.Surface,
                unfocusedContainerColor = StudioColors.Surface,
                focusedTextColor = StudioColors.Text,
                unfocusedTextColor = StudioColors.Text,
                cursorColor = StudioColors.Accent
            )
        )

        HorizontalDivider(
            color = StudioColors.BorderSoft
        )

        // =================================================
        // NODES
        // =================================================

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(
                bottom = 8.dp
            )
        ) {

            items(
                items = filtered,
                key = { it.kind.name }
            ) { entry ->

                PaletteNodeCard(
                    entry = entry,
                    onClick = {
                        onAdd(entry)
                    }
                )
            }

            if (filtered.isEmpty()) {

                item {

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {

                        Text(
                            "⌕",
                            color = StudioColors.TextDisabled,
                            fontSize = 30.sp
                        )

                        Text(
                            "Ничего не найдено",
                            color = StudioColors.TextMuted,
                            style = MaterialTheme.typography.titleSmall
                        )

                        Text(
                            "Измени поисковый запрос.",
                            color = StudioColors.TextDisabled,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

// =========================================================
// PALETTE NODE CARD
// =========================================================

@Composable
private fun PaletteNodeCard(
    entry: PaletteEntry,
    onClick: () -> Unit
) {

    val accent = paletteColor(entry.kind)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = StudioColors.Surface,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            // NODE TYPE ICON

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(
                        color = accent.copy(alpha = 0.13f),
                        shape = RoundedCornerShape(9.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {

                Text(
                    text = paletteGlyph(entry.kind),
                    color = accent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {

                Text(
                    text = entry.title,
                    color = StudioColors.Text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )

                Text(
                    text = paletteCategory(entry.kind),
                    color = accent,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 0.7.sp
                )
            }

            Text(
                text = "+",
                color = StudioColors.AccentHover,
                fontSize = 21.sp,
                fontWeight = FontWeight.Light
            )
        }

        Text(
            text = entry.description,
            color = StudioColors.TextMuted,
            style = MaterialTheme.typography.bodySmall
        )

        // NODE ACCENT

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(
                    accent.copy(alpha = 0.35f),
                    CircleShape
                )
        )
    }
}