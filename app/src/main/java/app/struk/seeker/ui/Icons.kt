package app.struk.seeker.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/** struk's own icons: one 24 grid, one stroke weight, round joins. Drawn here, no icon font or pack. */
object StrukIcons {
    private fun icon(name: String, autoMirror: Boolean = false, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
            addPath(
                pathData = PathBuilder().apply(draw).nodes,
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathFillType = PathFillType.NonZero,
            )
        }.build()

    private fun PathBuilder.roundRect(x: Float, y: Float, w: Float, h: Float, r: Float) {
        moveTo(x + r, y)
        horizontalLineTo(x + w - r)
        arcTo(r, r, 0f, false, true, x + w, y + r)
        verticalLineTo(y + h - r)
        arcTo(r, r, 0f, false, true, x + w - r, y + h)
        horizontalLineTo(x + r)
        arcTo(r, r, 0f, false, true, x, y + h - r)
        verticalLineTo(y + r)
        arcTo(r, r, 0f, false, true, x + r, y)
        close()
    }

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        close()
    }

    val Back = icon("back", autoMirror = true) {
        moveTo(20f, 12f); horizontalLineTo(4.5f)
        moveTo(11f, 5.5f); lineTo(4.5f, 12f); lineTo(11f, 18.5f)
    }

    val Wallet = icon("wallet") {
        roundRect(3f, 6f, 18f, 13.5f, 2.5f)
        moveTo(3f, 9f); lineTo(15.5f, 3.6f); lineTo(17.5f, 6f)
        moveTo(21f, 11f); horizontalLineTo(16.5f); arcTo(2f, 2f, 0f, false, false, 16.5f, 15f); horizontalLineTo(21f)
    }

    val Copy = icon("copy") {
        roundRect(8.5f, 8.5f, 11.5f, 11.5f, 2f)
        moveTo(15.5f, 5.5f); arcTo(1.5f, 1.5f, 0f, false, false, 14f, 4f)
        horizontalLineTo(5.5f); arcTo(1.5f, 1.5f, 0f, false, false, 4f, 5.5f)
        verticalLineTo(14f); arcTo(1.5f, 1.5f, 0f, false, false, 5.5f, 15.5f)
    }

    val External = icon("external", autoMirror = true) {
        moveTo(11f, 5f); horizontalLineTo(7f); arcTo(2f, 2f, 0f, false, false, 5f, 7f)
        verticalLineTo(17f); arcTo(2f, 2f, 0f, false, false, 7f, 19f)
        horizontalLineTo(17f); arcTo(2f, 2f, 0f, false, false, 19f, 17f); verticalLineTo(13f)
        moveTo(14.5f, 4.5f); horizontalLineTo(19.5f); verticalLineTo(9.5f)
        moveTo(19.5f, 4.5f); lineTo(11.5f, 12.5f)
    }

    val Share = icon("share") {
        circle(17.5f, 5.5f, 2.5f)
        circle(6.5f, 12f, 2.5f)
        circle(17.5f, 18.5f, 2.5f)
        moveTo(8.7f, 10.7f); lineTo(15.3f, 6.8f)
        moveTo(8.7f, 13.3f); lineTo(15.3f, 17.2f)
    }

    val Paste = icon("paste") {
        roundRect(5f, 5f, 14f, 16f, 2f)
        roundRect(9f, 3f, 6f, 4f, 1f)
        moveTo(9f, 12f); horizontalLineTo(15f)
        moveTo(9f, 16f); horizontalLineTo(13f)
    }

    val Chevron = icon("chevron") {
        moveTo(6f, 9.5f); lineTo(12f, 15.5f); lineTo(18f, 9.5f)
    }

    val Clear = icon("clear") {
        moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
        moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
    }
}
