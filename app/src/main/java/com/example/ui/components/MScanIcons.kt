package com.example.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Consistent 1.8px rounded-stroke SVG vector icon library for M-Scan.
 * Every icon uses a 24x24 viewport, 1.8 stroke width, and round caps/joins.
 */
object MScanIcons {
    private val StrokeBrush = SolidColor(Color.Black)

    private fun strokeIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(builder: PathBuilder.() -> Unit) {
        path(
            fill = null,
            stroke = StrokeBrush,
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathFillType = PathFillType.NonZero,
            pathBuilder = builder
        )
    }

    private fun ImageVector.Builder.filledDot(cx: Float, cy: Float, r: Float = 1.2f) {
        path(
            fill = StrokeBrush,
            stroke = null
        ) {
            moveTo(cx - r, cy)
            arcTo(r, r, 0f, true, true, cx + r, cy)
            arcTo(r, r, 0f, true, true, cx - r, cy)
            close()
        }
    }

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            strokePath {
                moveTo(3.5f, 10.5f)
                lineTo(12f, 3.8f)
                lineTo(20.5f, 10.5f)
                moveTo(5.5f, 9.2f)
                verticalLineTo(19f)
                curveTo(5.5f, 19.8f, 6.2f, 20.5f, 7f, 20.5f)
                horizontalLineTo(17f)
                curveTo(17.8f, 20.5f, 18.5f, 19.8f, 18.5f, 19f)
                verticalLineTo(9.2f)
                moveTo(9.5f, 20.5f)
                verticalLineTo(14.5f)
                curveTo(9.5f, 13.7f, 10.2f, 13f, 11f, 13f)
                horizontalLineTo(13f)
                curveTo(13.8f, 13f, 14.5f, 13.7f, 14.5f, 14.5f)
                verticalLineTo(20.5f)
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            strokePath {
                moveTo(11f, 4f)
                arcTo(7f, 7f, 0f, true, true, 10.99f, 4f)
                moveTo(20f, 20f)
                lineTo(16.1f, 16.1f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            strokePath {
                moveTo(12f, 5f)
                verticalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(19f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            strokePath {
                moveTo(6f, 6f)
                lineTo(18f, 18f)
                moveTo(18f, 6f)
                lineTo(6f, 18f)
            }
        }
    }

    val Library: ImageVector by lazy {
        strokeIcon("Library") {
            strokePath {
                moveTo(3.5f, 7f)
                curveTo(3.5f, 5.9f, 4.4f, 5f, 5.5f, 5f)
                horizontalLineTo(9.3f)
                lineTo(11.1f, 7.2f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 7.2f, 20.5f, 8.1f, 20.5f, 9.2f)
                verticalLineTo(17.5f)
                curveTo(20.5f, 18.6f, 19.6f, 19.5f, 18.5f, 19.5f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 19.5f, 3.5f, 18.6f, 3.5f, 17.5f)
                close()
            }
        }
    }

    val FolderPlus: ImageVector by lazy {
        strokeIcon("FolderPlus") {
            strokePath {
                moveTo(3.5f, 7f)
                curveTo(3.5f, 5.9f, 4.4f, 5f, 5.5f, 5f)
                horizontalLineTo(9.2f)
                lineTo(11f, 7.2f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 7.2f, 20.5f, 8.1f, 20.5f, 9.2f)
                verticalLineTo(17.5f)
                curveTo(20.5f, 18.6f, 19.6f, 19.5f, 18.5f, 19.5f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 19.5f, 3.5f, 18.6f, 3.5f, 17.5f)
                close()
                moveTo(12f, 10.5f)
                verticalLineTo(16f)
                moveTo(9.25f, 13.25f)
                horizontalLineTo(14.75f)
            }
        }
    }

    val Profile: ImageVector by lazy {
        strokeIcon("Profile") {
            strokePath {
                moveTo(12f, 4.5f)
                arcTo(3.7f, 3.7f, 0f, true, true, 11.99f, 4.5f)
                moveTo(5f, 19.5f)
                curveTo(5f, 16.2f, 8.1f, 14f, 12f, 14f)
                curveTo(15.9f, 14f, 19f, 16.2f, 19f, 19.5f)
            }
        }
    }

    val Scan: ImageVector by lazy {
        strokeIcon("Scan") {
            strokePath {
                moveTo(4f, 8.5f)
                verticalLineTo(6f)
                curveTo(4f, 4.9f, 4.9f, 4f, 6f, 4f)
                horizontalLineTo(8.5f)
                moveTo(15.5f, 4f)
                horizontalLineTo(18f)
                curveTo(19.1f, 4f, 20f, 4.9f, 20f, 6f)
                verticalLineTo(8.5f)
                moveTo(20f, 15.5f)
                verticalLineTo(18f)
                curveTo(20f, 19.1f, 19.1f, 20f, 18f, 20f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 20f)
                horizontalLineTo(6f)
                curveTo(4.9f, 20f, 4f, 19.1f, 4f, 18f)
                verticalLineTo(15.5f)
                moveTo(5.5f, 12f)
                horizontalLineTo(18.5f)
            }
        }
    }

    val Document: ImageVector by lazy {
        strokeIcon("Document") {
            strokePath {
                moveTo(6.5f, 3.5f)
                horizontalLineTo(14f)
                lineTo(18.5f, 8f)
                verticalLineTo(19f)
                curveTo(18.5f, 19.8f, 17.8f, 20.5f, 17f, 20.5f)
                horizontalLineTo(6.5f)
                curveTo(5.7f, 20.5f, 5f, 19.8f, 5f, 19f)
                verticalLineTo(5f)
                curveTo(5f, 4.2f, 5.7f, 3.5f, 6.5f, 3.5f)
                close()
                moveTo(14f, 3.5f)
                verticalLineTo(8f)
                horizontalLineTo(18.5f)
                moveTo(8.5f, 12.5f)
                horizontalLineTo(15f)
                moveTo(8.5f, 16f)
                horizontalLineTo(13f)
            }
        }
    }

    val Pdf: ImageVector by lazy {
        strokeIcon("Pdf") {
            strokePath {
                moveTo(6.5f, 3.5f)
                horizontalLineTo(14f)
                lineTo(18.5f, 8f)
                verticalLineTo(19f)
                curveTo(18.5f, 19.8f, 17.8f, 20.5f, 17f, 20.5f)
                horizontalLineTo(6.5f)
                curveTo(5.7f, 20.5f, 5f, 19.8f, 5f, 19f)
                verticalLineTo(5f)
                curveTo(5f, 4.2f, 5.7f, 3.5f, 6.5f, 3.5f)
                close()
                moveTo(14f, 3.5f)
                verticalLineTo(8f)
                horizontalLineTo(18.5f)
                moveTo(8.5f, 13.2f)
                horizontalLineTo(15.5f)
                moveTo(8.5f, 16.5f)
                horizontalLineTo(12.2f)
            }
        }
    }

    val Image: ImageVector by lazy {
        strokeIcon("Image") {
            strokePath {
                moveTo(5.5f, 4.5f)
                horizontalLineTo(18.5f)
                curveTo(19.6f, 4.5f, 20.5f, 5.4f, 20.5f, 6.5f)
                verticalLineTo(17.5f)
                curveTo(20.5f, 18.6f, 19.6f, 19.5f, 18.5f, 19.5f)
                horizontalLineTo(5.5f)
                curveTo(4.4f, 19.5f, 3.5f, 18.6f, 3.5f, 17.5f)
                verticalLineTo(6.5f)
                curveTo(3.5f, 5.4f, 4.4f, 4.5f, 5.5f, 4.5f)
                close()
                moveTo(4f, 16.5f)
                lineTo(9f, 11.5f)
                lineTo(13.2f, 15.6f)
                lineTo(16f, 13f)
                lineTo(20f, 16.8f)
            }
            filledDot(8.8f, 8.8f, 1.3f)
        }
    }

    val Sparkle: ImageVector by lazy {
        strokeIcon("Sparkle") {
            strokePath {
                moveTo(12f, 3.5f)
                lineTo(13.9f, 9.1f)
                lineTo(19.5f, 11f)
                lineTo(13.9f, 12.9f)
                lineTo(12f, 18.5f)
                lineTo(10.1f, 12.9f)
                lineTo(4.5f, 11f)
                lineTo(10.1f, 9.1f)
                close()
                moveTo(18.5f, 16.5f)
                verticalLineTo(20.5f)
                moveTo(16.5f, 18.5f)
                horizontalLineTo(20.5f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        strokeIcon("Edit") {
            strokePath {
                moveTo(15.2f, 4.8f)
                lineTo(19.2f, 8.8f)
                lineTo(8.8f, 19.2f)
                lineTo(4.2f, 19.8f)
                lineTo(4.8f, 15.2f)
                close()
                moveTo(13f, 7f)
                lineTo(17f, 11f)
            }
        }
    }

    val Convert: ImageVector by lazy {
        strokeIcon("Convert") {
            strokePath {
                moveTo(4.5f, 8.5f)
                horizontalLineTo(18.5f)
                moveTo(15f, 5f)
                lineTo(18.5f, 8.5f)
                lineTo(15f, 12f)
                moveTo(19.5f, 15.5f)
                horizontalLineTo(5.5f)
                moveTo(9f, 12f)
                lineTo(5.5f, 15.5f)
                lineTo(9f, 19f)
            }
        }
    }

    val OcrText: ImageVector by lazy {
        strokeIcon("OcrText") {
            strokePath {
                moveTo(5f, 6f)
                horizontalLineTo(19f)
                moveTo(12f, 6f)
                verticalLineTo(18.5f)
                moveTo(8.5f, 18.5f)
                horizontalLineTo(15.5f)
            }
        }
    }

    val Merge: ImageVector by lazy {
        strokeIcon("Merge") {
            strokePath {
                moveTo(6.5f, 5f)
                verticalLineTo(10f)
                curveTo(6.5f, 12f, 8f, 13.5f, 10f, 13.5f)
                horizontalLineTo(12f)
                moveTo(17.5f, 5f)
                verticalLineTo(10f)
                curveTo(17.5f, 12f, 16f, 13.5f, 14f, 13.5f)
                horizontalLineTo(12f)
                verticalLineTo(19.5f)
                moveTo(9.5f, 17f)
                lineTo(12f, 19.5f)
                lineTo(14.5f, 17f)
            }
        }
    }

    val Split: ImageVector by lazy {
        strokeIcon("Split") {
            strokePath {
                moveTo(12f, 4.5f)
                verticalLineTo(10.5f)
                moveTo(12f, 10.5f)
                lineTo(6.5f, 16f)
                verticalLineTo(19.5f)
                moveTo(12f, 10.5f)
                lineTo(17.5f, 16f)
                verticalLineTo(19.5f)
                moveTo(4.5f, 17.5f)
                lineTo(6.5f, 19.5f)
                lineTo(8.5f, 17.5f)
                moveTo(15.5f, 17.5f)
                lineTo(17.5f, 19.5f)
                lineTo(19.5f, 17.5f)
            }
        }
    }

    val Compress: ImageVector by lazy {
        strokeIcon("Compress") {
            strokePath {
                moveTo(4.5f, 12f)
                horizontalLineTo(19.5f)
                moveTo(12f, 4f)
                verticalLineTo(9f)
                moveTo(9.5f, 6.8f)
                lineTo(12f, 9.2f)
                lineTo(14.5f, 6.8f)
                moveTo(12f, 20f)
                verticalLineTo(15f)
                moveTo(9.5f, 17.2f)
                lineTo(12f, 14.8f)
                lineTo(14.5f, 17.2f)
            }
        }
    }

    val ImportFile: ImageVector by lazy {
        strokeIcon("ImportFile") {
            strokePath {
                moveTo(12f, 4f)
                verticalLineTo(14.5f)
                moveTo(8.2f, 10.8f)
                lineTo(12f, 14.6f)
                lineTo(15.8f, 10.8f)
                moveTo(4.5f, 16.5f)
                verticalLineTo(18.5f)
                curveTo(4.5f, 19.3f, 5.2f, 20f, 6f, 20f)
                horizontalLineTo(18f)
                curveTo(18.8f, 20f, 19.5f, 19.3f, 19.5f, 18.5f)
                verticalLineTo(16.5f)
            }
        }
    }

    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            strokePath {
                moveTo(12f, 15f)
                verticalLineTo(4.5f)
                moveTo(8.5f, 8f)
                lineTo(12f, 4.5f)
                lineTo(15.5f, 8f)
                moveTo(5f, 13.5f)
                verticalLineTo(18.5f)
                curveTo(5f, 19.3f, 5.7f, 20f, 6.5f, 20f)
                horizontalLineTo(17.5f)
                curveTo(18.3f, 20f, 19f, 19.3f, 19f, 18.5f)
                verticalLineTo(13.5f)
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            strokePath {
                moveTo(19f, 12f)
                horizontalLineTo(5.5f)
                moveTo(11f, 6.5f)
                lineTo(5.5f, 12f)
                lineTo(11f, 17.5f)
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        strokeIcon("ArrowUp") {
            strokePath {
                moveTo(12f, 19f)
                verticalLineTo(5.5f)
                moveTo(6.5f, 11f)
                lineTo(12f, 5.5f)
                lineTo(17.5f, 11f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        strokeIcon("ArrowDown") {
            strokePath {
                moveTo(12f, 5f)
                verticalLineTo(18.5f)
                moveTo(6.5f, 13f)
                lineTo(12f, 18.5f)
                lineTo(17.5f, 13f)
            }
        }
    }

    val ArrowUpRight: ImageVector by lazy {
        strokeIcon("ArrowUpRight") {
            strokePath {
                moveTo(7f, 17f)
                lineTo(17f, 7f)
                moveTo(9.5f, 7f)
                horizontalLineTo(17f)
                verticalLineTo(14.5f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        strokeIcon("StarOutline") {
            strokePath {
                moveTo(12f, 4f)
                lineTo(14.5f, 9f)
                lineTo(20f, 9.8f)
                lineTo(16f, 13.7f)
                lineTo(16.9f, 19.2f)
                lineTo(12f, 16.6f)
                lineTo(7.1f, 19.2f)
                lineTo(8f, 13.7f)
                lineTo(4f, 9.8f)
                lineTo(9.5f, 9f)
                close()
            }
        }
    }

    val StarFilled: ImageVector by lazy {
        ImageVector.Builder("StarFilled", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = StrokeBrush,
                stroke = StrokeBrush,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                lineTo(14.5f, 9f)
                lineTo(20f, 9.8f)
                lineTo(16f, 13.7f)
                lineTo(16.9f, 19.2f)
                lineTo(12f, 16.6f)
                lineTo(7.1f, 19.2f)
                lineTo(8f, 13.7f)
                lineTo(4f, 9.8f)
                lineTo(9.5f, 9f)
                close()
            }
        }.build()
    }

    val MoreVertical: ImageVector by lazy {
        strokeIcon("MoreVertical") {
            filledDot(12f, 6f, 1.35f)
            filledDot(12f, 12f, 1.35f)
            filledDot(12f, 18f, 1.35f)
        }
    }

    val Grid: ImageVector by lazy {
        strokeIcon("Grid") {
            strokePath {
                moveTo(4.5f, 4.5f)
                horizontalLineTo(10.2f)
                verticalLineTo(10.2f)
                horizontalLineTo(4.5f)
                close()
                moveTo(13.8f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(10.2f)
                horizontalLineTo(13.8f)
                close()
                moveTo(4.5f, 13.8f)
                horizontalLineTo(10.2f)
                verticalLineTo(19.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(13.8f, 13.8f)
                horizontalLineTo(19.5f)
                verticalLineTo(19.5f)
                horizontalLineTo(13.8f)
                close()
            }
        }
    }

    val ListView: ImageVector by lazy {
        strokeIcon("ListView") {
            strokePath {
                moveTo(8.5f, 6.5f)
                horizontalLineTo(19.5f)
                moveTo(8.5f, 12f)
                horizontalLineTo(19.5f)
                moveTo(8.5f, 17.5f)
                horizontalLineTo(19.5f)
            }
            filledDot(4.8f, 6.5f, 1.15f)
            filledDot(4.8f, 12f, 1.15f)
            filledDot(4.8f, 17.5f, 1.15f)
        }
    }

    val Sort: ImageVector by lazy {
        strokeIcon("Sort") {
            strokePath {
                moveTo(4.5f, 7f)
                horizontalLineTo(19.5f)
                moveTo(7.5f, 12f)
                horizontalLineTo(16.5f)
                moveTo(10.5f, 17f)
                horizontalLineTo(13.5f)
            }
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            strokePath {
                moveTo(4.5f, 7f)
                horizontalLineTo(19.5f)
                moveTo(9.5f, 4.5f)
                horizontalLineTo(14.5f)
                moveTo(6.5f, 7f)
                lineTo(7.5f, 18.8f)
                curveTo(7.6f, 19.5f, 8.2f, 20f, 8.9f, 20f)
                horizontalLineTo(15.1f)
                curveTo(15.8f, 20f, 16.4f, 19.5f, 16.5f, 18.8f)
                lineTo(17.5f, 7f)
                moveTo(10.2f, 10.5f)
                verticalLineTo(16.5f)
                moveTo(13.8f, 10.5f)
                verticalLineTo(16.5f)
            }
        }
    }

    val Duplicate: ImageVector by lazy {
        strokeIcon("Duplicate") {
            strokePath {
                moveTo(9f, 8.5f)
                horizontalLineTo(18f)
                curveTo(19f, 8.5f, 19.5f, 9f, 19.5f, 10f)
                verticalLineTo(18.5f)
                curveTo(19.5f, 19.5f, 19f, 20f, 18f, 20f)
                horizontalLineTo(9.5f)
                curveTo(8.5f, 20f, 8f, 19.5f, 8f, 18.5f)
                verticalLineTo(10f)
                curveTo(8f, 9f, 8.5f, 8.5f, 9f, 8.5f)
                close()
                moveTo(15.5f, 8.5f)
                verticalLineTo(5.8f)
                curveTo(15.5f, 4.8f, 15f, 4.3f, 14f, 4.3f)
                horizontalLineTo(6f)
                curveTo(5f, 4.3f, 4.5f, 4.8f, 4.5f, 5.8f)
                verticalLineTo(14.2f)
                curveTo(4.5f, 15.2f, 5f, 15.7f, 6f, 15.7f)
                horizontalLineTo(8f)
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            strokePath {
                moveTo(5.2f, 12.5f)
                lineTo(9.8f, 17f)
                lineTo(19f, 7.5f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        strokeIcon("CheckCircle") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                moveTo(8.5f, 12.2f)
                lineTo(10.9f, 14.6f)
                lineTo(15.8f, 9.6f)
            }
        }
    }

    val AlertCircle: ImageVector by lazy {
        strokeIcon("AlertCircle") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                moveTo(12f, 8.2f)
                verticalLineTo(12.8f)
            }
            filledDot(12f, 15.8f, 1.15f)
        }
    }

    val Fullscreen: ImageVector by lazy {
        strokeIcon("Fullscreen") {
            strokePath {
                moveTo(4.5f, 9f)
                verticalLineTo(4.5f)
                horizontalLineTo(9f)
                moveTo(15f, 4.5f)
                horizontalLineTo(19.5f)
                verticalLineTo(9f)
                moveTo(19.5f, 15f)
                verticalLineTo(19.5f)
                horizontalLineTo(15f)
                moveTo(9f, 19.5f)
                horizontalLineTo(4.5f)
                verticalLineTo(15f)
            }
        }
    }

    val FullscreenExit: ImageVector by lazy {
        strokeIcon("FullscreenExit") {
            strokePath {
                moveTo(9f, 4.5f)
                verticalLineTo(9f)
                horizontalLineTo(4.5f)
                moveTo(15f, 4.5f)
                verticalLineTo(9f)
                horizontalLineTo(19.5f)
                moveTo(19.5f, 15f)
                horizontalLineTo(15f)
                verticalLineTo(19.5f)
                moveTo(4.5f, 15f)
                horizontalLineTo(9f)
                verticalLineTo(19.5f)
            }
        }
    }

    val FlashOn: ImageVector by lazy {
        strokeIcon("FlashOn") {
            strokePath {
                moveTo(13.2f, 3.5f)
                lineTo(6f, 13f)
                horizontalLineTo(12f)
                lineTo(10.8f, 20.5f)
                lineTo(18f, 11f)
                horizontalLineTo(12f)
                close()
            }
        }
    }

    val FlashOff: ImageVector by lazy {
        strokeIcon("FlashOff") {
            strokePath {
                moveTo(13.2f, 3.5f)
                lineTo(11f, 6.4f)
                moveTo(8.3f, 10f)
                lineTo(6f, 13f)
                horizontalLineTo(12f)
                lineTo(10.8f, 20.5f)
                lineTo(15.5f, 14.3f)
                moveTo(4.5f, 4.5f)
                lineTo(19.5f, 19.5f)
            }
        }
    }

    val CameraFlip: ImageVector by lazy {
        strokeIcon("CameraFlip") {
            strokePath {
                moveTo(7.5f, 7.5f)
                arcTo(6.5f, 6.5f, 0f, false, true, 18.2f, 9.8f)
                moveTo(18.5f, 6.5f)
                verticalLineTo(10f)
                horizontalLineTo(15f)
                moveTo(16.5f, 16.5f)
                arcTo(6.5f, 6.5f, 0f, false, true, 5.8f, 14.2f)
                moveTo(5.5f, 17.5f)
                verticalLineTo(14f)
                horizontalLineTo(9f)
            }
        }
    }

    val RotateRight: ImageVector by lazy {
        strokeIcon("RotateRight") {
            strokePath {
                moveTo(18.5f, 12f)
                arcTo(6.5f, 6.5f, 0f, true, true, 16.6f, 7.4f)
                moveTo(18.5f, 4.5f)
                verticalLineTo(8.5f)
                horizontalLineTo(14.5f)
            }
        }
    }

    val Crop: ImageVector by lazy {
        strokeIcon("Crop") {
            strokePath {
                moveTo(7f, 4f)
                verticalLineTo(15.5f)
                curveTo(7f, 16.3f, 7.7f, 17f, 8.5f, 17f)
                horizontalLineTo(20f)
                moveTo(4f, 7f)
                horizontalLineTo(15.5f)
                curveTo(16.3f, 7f, 17f, 7.7f, 17f, 8.5f)
                verticalLineTo(20f)
            }
        }
    }

    val Send: ImageVector by lazy {
        strokeIcon("Send") {
            strokePath {
                moveTo(20f, 4.5f)
                lineTo(11f, 13.5f)
                moveTo(20f, 4.5f)
                lineTo(14.2f, 20f)
                lineTo(11f, 13.5f)
                lineTo(4.5f, 10.3f)
                close()
            }
        }
    }

    val Key: ImageVector by lazy {
        strokeIcon("Key") {
            strokePath {
                moveTo(9f, 8f)
                arcTo(4f, 4f, 0f, true, true, 8.99f, 8f)
                moveTo(12.2f, 14.2f)
                lineTo(19.5f, 14.2f)
                moveTo(16.8f, 14.2f)
                verticalLineTo(17f)
                moveTo(19.5f, 14.2f)
                verticalLineTo(16.5f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            strokePath {
                moveTo(12f, 3.8f)
                lineTo(18.8f, 6.5f)
                verticalLineTo(11.8f)
                curveTo(18.8f, 16f, 15.8f, 19.1f, 12f, 20.5f)
                curveTo(8.2f, 19.1f, 5.2f, 16f, 5.2f, 11.8f)
                verticalLineTo(6.5f)
                close()
                moveTo(9.3f, 12.2f)
                lineTo(11.2f, 14.1f)
                lineTo(15f, 10.3f)
            }
        }
    }

    val Update: ImageVector by lazy {
        strokeIcon("Update") {
            strokePath {
                moveTo(12f, 4.5f)
                verticalLineTo(14.5f)
                moveTo(8.5f, 11f)
                lineTo(12f, 14.5f)
                lineTo(15.5f, 11f)
                moveTo(5f, 18.5f)
                horizontalLineTo(19f)
            }
        }
    }

    val WifiOff: ImageVector by lazy {
        strokeIcon("WifiOff") {
            strokePath {
                moveTo(4f, 4f)
                lineTo(20f, 20f)
                moveTo(16.7f, 11.1f)
                curveTo(17.9f, 11.7f, 19f, 12.5f, 20f, 13.5f)
                moveTo(4f, 13.5f)
                curveTo(6.2f, 11.4f, 9f, 10.2f, 12f, 10.2f)
                moveTo(7.5f, 16.5f)
                curveTo(9.8f, 14.5f, 13.2f, 14.5f, 15.5f, 16.5f)
            }
            filledDot(12f, 19.2f, 1.15f)
        }
    }

    val Palette: ImageVector by lazy {
        strokeIcon("Palette") {
            strokePath {
                moveTo(12f, 3.8f)
                arcTo(8.2f, 8.2f, 0f, true, false, 12f, 20.2f)
                curveTo(13.4f, 20.2f, 14.2f, 19.2f, 14.2f, 18.1f)
                curveTo(14.2f, 17.4f, 13.9f, 16.8f, 13.9f, 16.2f)
                curveTo(13.9f, 15.2f, 14.7f, 14.5f, 15.7f, 14.5f)
                horizontalLineTo(17.6f)
                curveTo(19.2f, 14.5f, 20.2f, 13.3f, 20.2f, 11.7f)
                curveTo(20.2f, 7.2f, 16.5f, 3.8f, 12f, 3.8f)
                close()
            }
            filledDot(8.2f, 10.2f, 1.1f)
            filledDot(11.2f, 7.8f, 1.1f)
            filledDot(15f, 8.8f, 1.1f)
        }
    }

    val Eye: ImageVector by lazy {
        strokeIcon("Eye") {
            strokePath {
                moveTo(3.5f, 12f)
                curveTo(5.8f, 8f, 8.7f, 6.2f, 12f, 6.2f)
                curveTo(15.3f, 6.2f, 18.2f, 8f, 20.5f, 12f)
                curveTo(18.2f, 16f, 15.3f, 17.8f, 12f, 17.8f)
                curveTo(8.7f, 17.8f, 5.8f, 16f, 3.5f, 12f)
                close()
                moveTo(12f, 9.5f)
                arcTo(2.5f, 2.5f, 0f, true, true, 11.99f, 9.5f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("EyeOff") {
            strokePath {
                moveTo(4f, 4f)
                lineTo(20f, 20f)
                moveTo(10.6f, 6.4f)
                curveTo(11.1f, 6.3f, 11.5f, 6.2f, 12f, 6.2f)
                curveTo(15.3f, 6.2f, 18.2f, 8f, 20.5f, 12f)
                curveTo(19.7f, 13.4f, 18.7f, 14.6f, 17.6f, 15.5f)
                moveTo(6.6f, 8.3f)
                curveTo(5.4f, 9.2f, 4.4f, 10.5f, 3.5f, 12f)
                curveTo(5.8f, 16f, 8.7f, 17.8f, 12f, 17.8f)
                curveTo(13.2f, 17.8f, 14.3f, 17.5f, 15.3f, 17.1f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            strokePath {
                moveTo(6.5f, 11f)
                horizontalLineTo(17.5f)
                curveTo(18.3f, 11f, 19f, 11.7f, 19f, 12.5f)
                verticalLineTo(18.5f)
                curveTo(19f, 19.3f, 18.3f, 20f, 17.5f, 20f)
                horizontalLineTo(6.5f)
                curveTo(5.7f, 20f, 5f, 19.3f, 5f, 18.5f)
                verticalLineTo(12.5f)
                curveTo(5f, 11.7f, 5.7f, 11f, 6.5f, 11f)
                close()
                moveTo(8.5f, 11f)
                verticalLineTo(8.2f)
                arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 8.2f)
                verticalLineTo(11f)
            }
        }
    }

    val Restore: ImageVector by lazy {
        strokeIcon("Restore") {
            strokePath {
                moveTo(5.5f, 12f)
                arcTo(6.5f, 6.5f, 0f, true, false, 7.4f, 7.4f)
                moveTo(5.5f, 4.5f)
                verticalLineTo(8.5f)
                horizontalLineTo(9.5f)
            }
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            strokePath {
                moveTo(12f, 4f)
                arcTo(8f, 8f, 0f, true, true, 4.5f, 14.8f)
                moveTo(12f, 8f)
                verticalLineTo(12.2f)
                lineTo(15f, 14f)
            }
        }
    }

    val Notes: ImageVector by lazy {
        strokeIcon("Notes") {
            strokePath {
                moveTo(5f, 6.5f)
                horizontalLineTo(19f)
                moveTo(5f, 12f)
                horizontalLineTo(16f)
                moveTo(5f, 17.5f)
                horizontalLineTo(12.5f)
            }
        }
    }

    val Save: ImageVector by lazy {
        strokeIcon("Save") {
            strokePath {
                moveTo(5.5f, 4.5f)
                horizontalLineTo(15.8f)
                lineTo(19.5f, 8.2f)
                verticalLineTo(18.5f)
                curveTo(19.5f, 19.3f, 18.8f, 20f, 18f, 20f)
                horizontalLineTo(6f)
                curveTo(5.2f, 20f, 4.5f, 19.3f, 4.5f, 18.5f)
                verticalLineTo(5.5f)
                curveTo(4.5f, 4.9f, 5f, 4.5f, 5.5f, 4.5f)
                close()
                moveTo(8f, 20f)
                verticalLineTo(13.5f)
                horizontalLineTo(16f)
                verticalLineTo(20f)
                moveTo(8.5f, 4.5f)
                verticalLineTo(8.8f)
                horizontalLineTo(14.5f)
            }
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            strokePath {
                moveTo(6f, 17f)
                verticalLineTo(11f)
                arcTo(6f, 6f, 0f, false, true, 18f, 11f)
                verticalLineTo(17f)
                lineTo(20f, 19f)
                horizontalLineTo(4f)
                close()
                moveTo(10f, 21f)
                horizontalLineTo(14f)
            }
        }
    }

    val Info: ImageVector by lazy {
        strokeIcon("Info") {
            strokePath {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(12f, 11f)
                verticalLineTo(16.8f)
            }
            filledDot(12f, 7.6f, 1.1f)
        }
    }

    val ChevronLeft: ImageVector by lazy {
        strokeIcon("ChevronLeft") {
            strokePath {
                moveTo(15f, 6f)
                lineTo(9f, 12f)
                lineTo(15f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            strokePath {
                moveTo(9f, 6f)
                lineTo(15f, 12f)
                lineTo(9f, 18f)
            }
        }
    }

    val Mic: ImageVector by lazy {
        strokeIcon("Mic") {
            strokePath {
                moveTo(12f, 3.8f)
                curveTo(10.2f, 3.8f, 8.8f, 5.2f, 8.8f, 7f)
                verticalLineTo(12f)
                curveTo(8.8f, 13.8f, 10.2f, 15.2f, 12f, 15.2f)
                curveTo(13.8f, 15.2f, 15.2f, 13.8f, 15.2f, 12f)
                verticalLineTo(7f)
                curveTo(15.2f, 5.2f, 13.8f, 3.8f, 12f, 3.8f)
                close()
                moveTo(5.8f, 11.5f)
                curveTo(5.8f, 15f, 8.6f, 17.8f, 12f, 17.8f)
                curveTo(15.4f, 17.8f, 18.2f, 15f, 18.2f, 11.5f)
                moveTo(12f, 17.8f)
                verticalLineTo(20.5f)
                moveTo(9f, 20.5f)
                horizontalLineTo(15f)
            }
        }
    }

    val Translate: ImageVector by lazy {
        strokeIcon("Translate") {
            strokePath {
                moveTo(4.5f, 6.5f)
                horizontalLineTo(13.5f)
                moveTo(9f, 4f)
                verticalLineTo(6.5f)
                moveTo(11.8f, 6.5f)
                curveTo(11f, 10.5f, 8.5f, 13.5f, 4.8f, 15.2f)
                moveTo(6.8f, 9.5f)
                curveTo(7.8f, 11.5f, 9.6f, 13.3f, 11.8f, 14.5f)
                moveTo(13.2f, 19.5f)
                lineTo(16.5f, 10.8f)
                lineTo(19.8f, 19.5f)
                moveTo(14.3f, 16.8f)
                horizontalLineTo(18.7f)
            }
        }
    }

    val AudioWave: ImageVector by lazy {
        strokeIcon("AudioWave") {
            strokePath {
                moveTo(4.5f, 10f)
                verticalLineTo(14f)
                moveTo(8.2f, 6.8f)
                verticalLineTo(17.2f)
                moveTo(12f, 4.2f)
                verticalLineTo(19.8f)
                moveTo(15.8f, 7.5f)
                verticalLineTo(16.5f)
                moveTo(19.5f, 10f)
                verticalLineTo(14f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                moveTo(3.8f, 12f)
                horizontalLineTo(20.2f)
                moveTo(12f, 3.5f)
                curveTo(14.6f, 6f, 15.8f, 9f, 15.8f, 12f)
                curveTo(15.8f, 15f, 14.6f, 18f, 12f, 20.5f)
                curveTo(9.4f, 18f, 8.2f, 15f, 8.2f, 12f)
                curveTo(8.2f, 9f, 9.4f, 6f, 12f, 3.5f)
            }
        }
    }

    val VolumeOn: ImageVector by lazy {
        strokeIcon("VolumeOn") {
            strokePath {
                moveTo(4.5f, 9.5f)
                horizontalLineTo(8f)
                lineTo(12.5f, 5.8f)
                verticalLineTo(18.2f)
                lineTo(8f, 14.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(16f, 9.2f)
                curveTo(17.2f, 10.3f, 17.2f, 13.7f, 16f, 14.8f)
                moveTo(18.6f, 6.8f)
                curveTo(20.8f, 9.2f, 20.8f, 14.8f, 18.6f, 17.2f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        strokeIcon("VolumeOff") {
            strokePath {
                moveTo(4.5f, 9.5f)
                horizontalLineTo(8f)
                lineTo(12.5f, 5.8f)
                verticalLineTo(18.2f)
                lineTo(8f, 14.5f)
                horizontalLineTo(4.5f)
                close()
                moveTo(15.8f, 9.2f)
                lineTo(20f, 14.8f)
                moveTo(20f, 9.2f)
                lineTo(15.8f, 14.8f)
            }
        }
    }

    val StopSquare: ImageVector by lazy {
        strokeIcon("StopSquare") {
            strokePath {
                moveTo(7.5f, 6.5f)
                horizontalLineTo(16.5f)
                curveTo(17.1f, 6.5f, 17.5f, 6.9f, 17.5f, 7.5f)
                verticalLineTo(16.5f)
                curveTo(17.5f, 17.1f, 17.1f, 17.5f, 16.5f, 17.5f)
                horizontalLineTo(7.5f)
                curveTo(6.9f, 17.5f, 6.5f, 17.1f, 6.5f, 16.5f)
                verticalLineTo(7.5f)
                curveTo(6.5f, 6.9f, 6.9f, 6.5f, 7.5f, 6.5f)
                close()
            }
        }
    }

    val UploadFile: ImageVector by lazy {
        strokeIcon("UploadFile") {
            strokePath {
                moveTo(12f, 15.5f)
                verticalLineTo(5f)
                moveTo(8.2f, 8.8f)
                lineTo(12f, 5f)
                lineTo(15.8f, 8.8f)
                moveTo(4.5f, 16.5f)
                verticalLineTo(18.5f)
                curveTo(4.5f, 19.3f, 5.2f, 20f, 6f, 20f)
                horizontalLineTo(18f)
                curveTo(18.8f, 20f, 19.5f, 19.3f, 19.5f, 18.5f)
                verticalLineTo(16.5f)
            }
        }
    }

    val Tag: ImageVector by lazy {
        strokeIcon("Tag") {
            strokePath {
                moveTo(12.2f, 4.2f)
                horizontalLineTo(5.8f)
                curveTo(4.9f, 4.2f, 4.2f, 4.9f, 4.2f, 5.8f)
                verticalLineTo(12.2f)
                curveTo(4.2f, 12.7f, 4.4f, 13.2f, 4.8f, 13.5f)
                lineTo(11.3f, 20f)
                curveTo(12.1f, 20.8f, 13.3f, 20.8f, 14.1f, 20f)
                lineTo(20f, 14.1f)
                curveTo(20.8f, 13.3f, 20.8f, 12.1f, 20f, 11.3f)
                lineTo(13.5f, 4.8f)
                curveTo(13.2f, 4.4f, 12.7f, 4.2f, 12.2f, 4.2f)
                close()
            }
            filledDot(8.2f, 8.2f, 1.25f)
        }
    }

    val BatchScan: ImageVector by lazy {
        strokeIcon("BatchScan") {
            strokePath {
                moveTo(7.5f, 4.2f)
                horizontalLineTo(16.5f)
                curveTo(17.5f, 4.2f, 18.2f, 4.9f, 18.2f, 5.9f)
                verticalLineTo(15.2f)
                moveTo(4.8f, 7.5f)
                horizontalLineTo(14.2f)
                curveTo(15.1f, 7.5f, 15.8f, 8.2f, 15.8f, 9.1f)
                verticalLineTo(19.2f)
                curveTo(15.8f, 20.1f, 15.1f, 20.8f, 14.2f, 20.8f)
                horizontalLineTo(4.8f)
                curveTo(3.9f, 20.8f, 3.2f, 20.1f, 3.2f, 19.2f)
                verticalLineTo(9.1f)
                curveTo(3.2f, 8.2f, 3.9f, 7.5f, 4.8f, 7.5f)
                close()
                moveTo(6.5f, 12f)
                horizontalLineTo(12.5f)
                moveTo(6.5f, 15.5f)
                horizontalLineTo(10.5f)
            }
        }
    }

    val IdCard: ImageVector by lazy {
        strokeIcon("IdCard") {
            strokePath {
                moveTo(4.5f, 5.5f)
                horizontalLineTo(19.5f)
                curveTo(20.6f, 5.5f, 21.5f, 6.4f, 21.5f, 7.5f)
                verticalLineTo(16.5f)
                curveTo(21.5f, 17.6f, 20.6f, 18.5f, 19.5f, 18.5f)
                horizontalLineTo(4.5f)
                curveTo(3.4f, 18.5f, 2.5f, 17.6f, 2.5f, 16.5f)
                verticalLineTo(7.5f)
                curveTo(2.5f, 6.4f, 3.4f, 5.5f, 4.5f, 5.5f)
                close()
                moveTo(8.2f, 9.2f)
                arcTo(1.7f, 1.7f, 0f, true, true, 8.19f, 9.2f)
                moveTo(5.6f, 15.2f)
                curveTo(5.8f, 13.7f, 6.9f, 13f, 8.2f, 13f)
                curveTo(9.5f, 13f, 10.6f, 13.7f, 10.8f, 15.2f)
                moveTo(13.5f, 10f)
                horizontalLineTo(18.5f)
                moveTo(13.5f, 13.8f)
                horizontalLineTo(17.2f)
            }
        }
    }
}
