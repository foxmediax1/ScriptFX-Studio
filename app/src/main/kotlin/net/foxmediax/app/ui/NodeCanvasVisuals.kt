package net.foxmediax.app.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import net.foxmediax.utils.nodes.GraphNode
import net.foxmediax.utils.nodes.NodeKind
import kotlin.math.min
import kotlin.math.roundToInt

private const val VISUAL_NODE_WIDTH = 180f
private const val VISUAL_NODE_HEIGHT = 60f
private const val VISUAL_PORT_RADIUS = 7f

internal fun nodeCanvasFillColor(kind: NodeKind): Color =
    when (kind) {
        NodeKind.START -> StudioColors.NodeGreen
        NodeKind.END -> StudioColors.NodeRed
        NodeKind.WAIT, NodeKind.DELAY -> StudioColors.NodeYellow
        NodeKind.IF -> StudioColors.AccentSoft
        else -> StudioColors.PanelRaised
    }

internal fun nodeCanvasAccentColor(kind: NodeKind): Color =
    when (kind) {
        NodeKind.START -> StudioColors.Success
        NodeKind.END -> StudioColors.Error
        NodeKind.WAIT, NodeKind.DELAY -> StudioColors.Warning
        NodeKind.IF -> StudioColors.AccentHover
        else -> StudioColors.Accent
    }

internal fun DrawScope.drawScriptFxNodeGrid(
    panX: Float,
    panY: Float,
    scale: Float
) {
    val step = 40f * scale

    if (!step.isFinite() || step <= 0f) return

    val offsetX = ((panX % step) + step) % step
    val offsetY = ((panY % step) + step) % step

    val minorColor = StudioColors.BorderSoft.copy(alpha = 0.48f)
    val majorColor = StudioColors.Border.copy(alpha = 0.36f)

    var x = offsetX

    while (x < size.width) {
        val worldColumn = ((x - panX) / step).roundToInt()
        val major = worldColumn % 5 == 0

        drawLine(
            color = if (major) majorColor else minorColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = if (major) 1.15f else 0.7f
        )

        x += step
    }

    var y = offsetY

    while (y < size.height) {
        val worldRow = ((y - panY) / step).roundToInt()
        val major = worldRow % 5 == 0

        drawLine(
            color = if (major) majorColor else minorColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = if (major) 1.15f else 0.7f
        )

        y += step
    }
}

internal fun DrawScope.drawScriptFxNodeCard(
    node: GraphNode,
    selected: Boolean,
    textMeasurer: TextMeasurer,
    panX: Float,
    panY: Float,
    scale: Float
) {
    val safeScale = scale.coerceIn(0.3f, 2.5f)

    val topLeft = Offset(
        panX + node.x * safeScale,
        panY + node.y * safeScale
    )

    val width = VISUAL_NODE_WIDTH * safeScale
    val height = VISUAL_NODE_HEIGHT * safeScale
    val radius = 9f * safeScale

    val accent = nodeCanvasAccentColor(node.kind)
    val fill = nodeCanvasFillColor(node.kind)

    val nodeSize = Size(width, height)
    val cornerRadius = CornerRadius(radius, radius)

    // Мягкая тень под карточкой.
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(
            topLeft.x,
            topLeft.y + 2.5f * safeScale
        ),
        size = nodeSize,
        cornerRadius = cornerRadius
    )

    // Мягкое внешнее свечение выбранного узла.
    if (selected) {
        drawRoundRect(
            color = accent.copy(alpha = 0.19f),
            topLeft = topLeft,
            size = nodeSize,
            cornerRadius = cornerRadius,
            style = Stroke(width = 6f * safeScale)
        )
    }

    // Основная поверхность карточки.
    drawRoundRect(
        color = fill,
        topLeft = topLeft,
        size = nodeSize,
        cornerRadius = cornerRadius
    )

    // Акцентная полоса слева.
    drawRoundRect(
        color = accent.copy(alpha = 0.92f),
        topLeft = Offset(
            topLeft.x + 1.5f * safeScale,
            topLeft.y + 5f * safeScale
        ),
        size = Size(
            3.5f * safeScale,
            (height - 10f * safeScale).coerceAtLeast(1f)
        ),
        cornerRadius = CornerRadius(
            2f * safeScale,
            2f * safeScale
        )
    )

    // Рамка карточки.
    drawRoundRect(
        color = if (selected) {
            StudioColors.AccentHover
        } else {
            StudioColors.Border
        },
        topLeft = topLeft,
        size = nodeSize,
        cornerRadius = cornerRadius,
        style = Stroke(
            width = (if (selected) 2f else 1f) * safeScale
        )
    )

    val textX = topLeft.x + 12f * safeScale
    val titleY = topLeft.y + 7f * safeScale

    val titleWidth = (
            (
                    if (node.kind == NodeKind.IF) {
                        VISUAL_NODE_WIDTH - 43f
                    } else {
                        VISUAL_NODE_WIDTH - 24f
                    }
                    ) * safeScale
            ).coerceAtLeast(1f)

    drawScriptFxNodeText(
        textMeasurer = textMeasurer,
        text = node.title,
        topLeft = Offset(textX, titleY),
        requestedSize = Size(
            titleWidth,
            21f * safeScale
        ),
        style = TextStyle(
            color = StudioColors.Text,
            fontSize = (13f * safeScale.coerceAtMost(1.4f)).sp,
            fontWeight = FontWeight.SemiBold
        )
    )

    val subtitle = node.params.entries.firstOrNull()?.let {
        "${it.key}: ${it.value}"
    }.orEmpty()

    if (subtitle.isNotBlank()) {
        drawScriptFxNodeText(
            textMeasurer = textMeasurer,
            text = subtitle,
            topLeft = Offset(
                textX,
                topLeft.y + 32f * safeScale
            ),
            requestedSize = Size(
                (VISUAL_NODE_WIDTH - 24f) * safeScale,
                17f * safeScale
            ),
            style = TextStyle(
                color = StudioColors.TextMuted,
                fontSize = (10.5f * safeScale.coerceAtMost(1.4f)).sp
            )
        )
    }

    // Входной порт.
    val inputPort = Offset(
        topLeft.x,
        topLeft.y + height / 2f
    )

    drawScriptFxNodePort(
        center = inputPort,
        color = StudioColors.Accent,
        scale = safeScale
    )

    if (node.kind == NodeKind.IF) {
        val truePort = Offset(
            topLeft.x + width,
            topLeft.y + height * 0.30f
        )

        val nextPort = Offset(
            topLeft.x + width,
            topLeft.y + height * 0.70f
        )

        drawScriptFxNodePort(
            center = truePort,
            color = StudioColors.Success,
            scale = safeScale
        )

        drawScriptFxNodePort(
            center = nextPort,
            color = StudioColors.AccentHover,
            scale = safeScale
        )

        drawScriptFxNodeText(
            textMeasurer = textMeasurer,
            text = "T",
            topLeft = Offset(
                topLeft.x + width - 18f * safeScale,
                topLeft.y + height * 0.30f - 5f * safeScale
            ),
            requestedSize = Size(
                15f * safeScale,
                14f * safeScale
            ),
            style = TextStyle(
                color = StudioColors.Success,
                fontSize = (8f * safeScale.coerceAtMost(1.4f)).sp,
                fontWeight = FontWeight.Bold
            ),
            overflow = TextOverflow.Clip
        )

        drawScriptFxNodeText(
            textMeasurer = textMeasurer,
            text = "N",
            topLeft = Offset(
                topLeft.x + width - 18f * safeScale,
                topLeft.y + height * 0.70f - 5f * safeScale
            ),
            requestedSize = Size(
                15f * safeScale,
                14f * safeScale
            ),
            style = TextStyle(
                color = StudioColors.AccentHover,
                fontSize = (8f * safeScale.coerceAtMost(1.4f)).sp,
                fontWeight = FontWeight.Bold
            ),
            overflow = TextOverflow.Clip
        )
    } else {
        val outputPort = Offset(
            topLeft.x + width,
            topLeft.y + height / 2f
        )

        drawScriptFxNodePort(
            center = outputPort,
            color = accent,
            scale = safeScale
        )
    }
}

private fun DrawScope.drawScriptFxNodePort(
    center: Offset,
    color: Color,
    scale: Float
) {
    val radius = VISUAL_PORT_RADIUS * scale

    // Внешний цветовой ореол.
    drawCircle(
        color = color.copy(alpha = 0.17f),
        radius = radius * 1.65f,
        center = center
    )

    // Тёмная подложка.
    drawCircle(
        color = StudioColors.Canvas,
        radius = radius * 1.05f,
        center = center
    )

    // Тонкое внешнее кольцо.
    drawCircle(
        color = StudioColors.Border,
        radius = radius * 0.88f,
        center = center,
        style = Stroke(width = 1f * scale)
    )

    // Центральная точка порта.
    drawCircle(
        color = color,
        radius = radius * 0.52f,
        center = center
    )
}

private fun DrawScope.drawScriptFxNodeText(
    textMeasurer: TextMeasurer,
    text: String,
    topLeft: Offset,
    requestedSize: Size,
    style: TextStyle,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    if (text.isEmpty()) return

    if (
        !topLeft.x.isFinite() ||
        !topLeft.y.isFinite() ||
        !requestedSize.width.isFinite() ||
        !requestedSize.height.isFinite()
    ) {
        return
    }

    if (
        topLeft.x < 0f ||
        topLeft.y < 0f ||
        topLeft.x >= size.width ||
        topLeft.y >= size.height
    ) {
        return
    }

    val availableWidth = size.width - topLeft.x
    val availableHeight = size.height - topLeft.y

    if (
        availableWidth <= 1f ||
        availableHeight <= 1f
    ) {
        return
    }

    val safeWidth = min(
        requestedSize.width.coerceAtLeast(1f),
        availableWidth
    )

    val safeHeight = min(
        requestedSize.height.coerceAtLeast(1f),
        availableHeight
    )

    if (
        safeWidth <= 1f ||
        safeHeight <= 1f
    ) {
        return
    }

    drawText(
        textMeasurer = textMeasurer,
        text = text,
        topLeft = topLeft,
        style = style,
        size = Size(
            safeWidth,
            safeHeight
        ),
        softWrap = false,
        maxLines = 1,
        overflow = overflow
    )
}