// Adapted from Mangi-11/Eta 0fbbd4b, ChatActionIcons.kt, GPL-3.0, 2026-12-15.
package ai.antigem.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 聊天消息底部操作栏与统计卡片使用的统一等线宽（16x16 视口、1.35px 描边）线性图标集，
 * 避免实心图标与细线图标混排造成视觉重心失衡。
 */
internal object ChatActionIcons {
    private const val STROKE = 1.35f

    val Copy: ImageVector by lazy {
        icon("ChatCopy") {
            // 前景圆角方框
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.6f, 4.4f)
                horizontalLineTo(9.8f)
                quadTo(11.6f, 4.4f, 11.6f, 6.2f)
                verticalLineTo(12.4f)
                quadTo(11.6f, 14.2f, 9.8f, 14.2f)
                horizontalLineTo(3.6f)
                quadTo(1.8f, 14.2f, 1.8f, 12.4f)
                verticalLineTo(6.2f)
                quadTo(1.8f, 4.4f, 3.6f, 4.4f)
                close()
            }
            // 后景折角边线
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5.2f, 4.2f)
                verticalLineTo(3.6f)
                quadTo(5.2f, 1.8f, 7.0f, 1.8f)
                horizontalLineTo(12.4f)
                quadTo(14.2f, 1.8f, 14.2f, 3.6f)
                verticalLineTo(9.4f)
                quadTo(14.2f, 11.2f, 12.4f, 11.2f)
                horizontalLineTo(11.8f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("ChatCheck") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.4f, 8.4f)
                lineTo(6.1f, 12.0f)
                lineTo(13.6f, 4.2f)
            }
        }
    }

    val Volume: ImageVector by lazy {
        icon("ChatVolume") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(2.2f, 6.3f)
                horizontalLineTo(4.6f)
                lineTo(8.1f, 3.3f)
                verticalLineTo(12.7f)
                lineTo(4.6f, 9.7f)
                horizontalLineTo(2.2f)
                quadTo(1.6f, 9.7f, 1.6f, 9.1f)
                verticalLineTo(6.9f)
                quadTo(1.6f, 6.3f, 2.2f, 6.3f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(10.6f, 5.7f)
                quadTo(12.1f, 8.0f, 10.6f, 10.3f)
                moveTo(12.6f, 3.9f)
                quadTo(15.0f, 8.0f, 12.6f, 12.1f)
            }
        }
    }

    val Stop: ImageVector by lazy {
        icon("ChatStop") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.6f, 3.2f)
                horizontalLineTo(11.4f)
                quadTo(12.8f, 3.2f, 12.8f, 4.6f)
                verticalLineTo(11.4f)
                quadTo(12.8f, 12.8f, 11.4f, 12.8f)
                horizontalLineTo(4.6f)
                quadTo(3.2f, 12.8f, 3.2f, 11.4f)
                verticalLineTo(4.6f)
                quadTo(3.2f, 3.2f, 4.6f, 3.2f)
                close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("ChatRefresh") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(13.8f, 8.2f)
                arcTo(
                    horizontalEllipseRadius = 5.9f,
                    verticalEllipseRadius = 5.9f,
                    theta = 0f,
                    isMoreThanHalf = true,
                    isPositiveArc = true,
                    x1 = 12.3f,
                    y1 = 4.0f,
                )
                lineTo(13.8f, 5.4f)
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(13.8f, 2.2f)
                verticalLineTo(5.4f)
                horizontalLineTo(10.6f)
            }
        }
    }

    val Edit: ImageVector by lazy {
        icon("ChatEdit") {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8.5f, 2.5f)
                horizontalLineTo(4.0f)
                quadTo(2.2f, 2.5f, 2.2f, 4.3f)
                verticalLineTo(12.0f)
                quadTo(2.2f, 13.8f, 4.0f, 13.8f)
                horizontalLineTo(11.7f)
                quadTo(13.5f, 13.8f, 13.5f, 12.0f)
                verticalLineTo(7.8f)
                moveTo(7.6f, 8.4f)
                lineTo(13.8f, 2.2f)
            }
        }
    }

    private inline fun icon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 16.dp,
        defaultHeight = 16.dp,
        viewportWidth = 16f,
        viewportHeight = 16f,
    ).apply(block).build()
}
