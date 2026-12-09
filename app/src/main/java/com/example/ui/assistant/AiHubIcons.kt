package com.example.ui.assistant

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Crisp 24dp vector icons matching the SVG symbol paths in mscan-ai-chat-v2.html.
 */
object AiHubIcons {
    private val stroke = SolidColor(Color.Black)

    private inline fun strokeIcon(
        name: String,
        strokeWidth: Float = 2f,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    val Back: ImageVector by lazy {
        strokeIcon("ai_back") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(19f, 12f); lineTo(5f, 12f)
                moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
            }
        }
    }

    val Doc: ImageVector by lazy {
        strokeIcon("ai_doc") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 3f); lineTo(7f, 3f)
                curveTo(5.9f, 3f, 5f, 3.9f, 5f, 5f)
                lineTo(5f, 19f)
                curveTo(5f, 20.1f, 5.9f, 21f, 7f, 21f)
                lineTo(17f, 21f)
                curveTo(18.1f, 21f, 19f, 20.1f, 19f, 19f)
                lineTo(19f, 8f); close()
                moveTo(14f, 3f); lineTo(14f, 8f); lineTo(19f, 8f)
                moveTo(9f, 13f); lineTo(15f, 13f)
                moveTo(9f, 17f); lineTo(13f, 17f)
            }
        }
    }

    val Translate: ImageVector by lazy {
        strokeIcon("ai_translate") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 5f); lineTo(13f, 5f)
                moveTo(8f, 3f); lineTo(8f, 5f)
                moveTo(6f, 5f); curveTo(6f, 9f, 9f, 12f, 12f, 13f)
                moveTo(12f, 5f); curveTo(12f, 8f, 10f, 11f, 6f, 13f)
                moveTo(13f, 20f); lineTo(17f, 11f); lineTo(21f, 20f)
                moveTo(14.5f, 17f); lineTo(19.5f, 17f)
            }
        }
    }

    val Wave: ImageVector by lazy {
        strokeIcon("ai_wave") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 10f); lineTo(4f, 14f)
                moveTo(8f, 7f); lineTo(8f, 17f)
                moveTo(12f, 4f); lineTo(12f, 20f)
                moveTo(16f, 7f); lineTo(16f, 17f)
                moveTo(20f, 10f); lineTo(20f, 14f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ai_chevron_down") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ai_chevron_right") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeIcon("ai_arrow_up") {
            path(stroke = stroke, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 19f); lineTo(12f, 5f)
                moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f)
            }
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("ai_mic") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f)
                curveTo(10.34f, 3f, 9f, 4.34f, 9f, 6f)
                lineTo(9f, 12f)
                curveTo(9f, 13.66f, 10.34f, 15f, 12f, 15f)
                curveTo(13.66f, 15f, 15f, 13.66f, 15f, 12f)
                lineTo(15f, 6f)
                curveTo(15f, 4.34f, 13.66f, 3f, 12f, 3f)
                close()
                moveTo(5f, 11f)
                curveTo(5f, 14.87f, 8.13f, 18f, 12f, 18f)
                curveTo(15.87f, 18f, 19f, 14.87f, 19f, 11f)
                moveTo(12f, 18f); lineTo(12f, 21f)
            }
        }
    }

    val Sparkle: ImageVector by lazy {
        strokeIcon("ai_sparkle") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f)
                lineTo(13.8f, 8.2f)
                lineTo(19f, 10f)
                lineTo(13.8f, 11.8f)
                lineTo(12f, 17f)
                lineTo(10.2f, 11.8f)
                lineTo(5f, 10f)
                lineTo(10.2f, 8.2f)
                close()
                moveTo(19f, 16f); lineTo(19f, 20f)
                moveTo(17f, 18f); lineTo(21f, 18f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("ai_check") {
            path(stroke = stroke, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("ai_copy") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 9f); lineTo(19f, 9f); lineTo(19f, 19f); lineTo(9f, 19f); close()
                moveTo(5f, 15f); lineTo(5f, 5f); lineTo(15f, 5f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        strokeIcon("ai_bookmark") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 4f); lineTo(18f, 4f); lineTo(18f, 21f); lineTo(12f, 17f); lineTo(6f, 21f); close()
            }
        }
    }

    val Swap: ImageVector by lazy {
        strokeIcon("ai_swap") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 4f); lineTo(3f, 8f); lineTo(7f, 12f)
                moveTo(3f, 8f); lineTo(17f, 8f)
                moveTo(17f, 20f); lineTo(21f, 16f); lineTo(17f, 12f)
                moveTo(21f, 16f); lineTo(7f, 16f)
            }
        }
    }

    val ChatBubbleFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "ai_chat_bubble",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 3f)
                curveTo(6.5f, 3f, 2.5f, 6.6f, 2.5f, 11f)
                curveTo(2.5f, 13.3f, 3.6f, 15.3f, 5.4f, 16.7f)
                lineTo(4.6f, 21f)
                lineTo(9.0f, 18.9f)
                curveTo(10.0f, 19.2f, 11.0f, 19.3f, 12f, 19.3f)
                curveTo(17.5f, 19.3f, 21.5f, 15.7f, 21.5f, 11.3f)
                curveTo(21.5f, 6.6f, 17.5f, 3f, 12f, 3f)
                close()
            }
            path(fill = SolidColor(Color(0xFF475569))) {
                moveTo(7.5f, 12.2f)
                arcTo(1.2f, 1.2f, 0f, true, true, 7.5f, 9.8f)
                arcTo(1.2f, 1.2f, 0f, true, true, 7.5f, 12.2f)
                close()
                moveTo(12f, 12.2f)
                arcTo(1.2f, 1.2f, 0f, true, true, 12f, 9.8f)
                arcTo(1.2f, 1.2f, 0f, true, true, 12f, 12.2f)
                close()
                moveTo(16.5f, 12.2f)
                arcTo(1.2f, 1.2f, 0f, true, true, 16.5f, 9.8f)
                arcTo(1.2f, 1.2f, 0f, true, true, 16.5f, 12.2f)
                close()
            }
        }.build()
    }

    val MoreVert: ImageVector by lazy {
        ImageVector.Builder(
            name = "ai_more_vert",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 7.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 4.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 7.5f)
                close()
                moveTo(12f, 13.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 10.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 13.5f)
                close()
                moveTo(12f, 19.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 16.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 12f, 19.5f)
                close()
            }
        }.build()
    }

    val Trash: ImageVector by lazy {
        strokeIcon("ai_trash") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3f, 6f); lineTo(21f, 6f)
                moveTo(8f, 6f); lineTo(8f, 4f); lineTo(16f, 4f); lineTo(16f, 6f)
                moveTo(19f, 6f); lineTo(18f, 20f)
                curveTo(17.95f, 20.6f, 17.45f, 21f, 16.85f, 21f)
                lineTo(7.15f, 21f)
                curveTo(6.55f, 21f, 6.05f, 20.6f, 6f, 20f)
                lineTo(5f, 6f)
                moveTo(10f, 11f); lineTo(10f, 17f)
                moveTo(14f, 11f); lineTo(14f, 17f)
            }
        }
    }
}
