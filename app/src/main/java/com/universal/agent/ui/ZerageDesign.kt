package com.universal.agent.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Warm Stone + Signal Terracotta palette (Braun / precision-stationery aesthetic). */
internal object ZeragePalette {
    val BgDeep = Color(0xFFECE8DF)
    val BgPage = Color(0xFFF5F2EB)
    val BgSurface = Color(0xFFFBF9F5)
    val BgRaised = Color(0xFFEAE5DA)
    val BorderHairline = Color(0x171C1B18)
    val BorderSubtle = Color(0x261C1B18)

    val TextPrimary = Color(0xFF1C1B18)
    val TextSecondary = Color(0xFF5A564E)
    val TextMuted = Color(0xFF837E74)

    val AccentAmber = Color(0xFFC85A32)
    val PrimaryActionBg = Color(0xFFC85A32)
    val PrimaryActionFg = Color(0xFFFBF9F5)

    val SemanticOk = Color(0xFF2D8A5E)
    val SemanticErr = Color(0xFFC93B3B)
}

/** Flat geometric Z monogram on warm alabaster with a single Signal Terracotta focal dot. */
@Composable
internal fun ZerageMark(size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sx = w / 48f
        val sy = h / 48f
        drawRoundRect(
            color = ZeragePalette.BgSurface,
            topLeft = Offset.Zero,
            size = this.size,
            cornerRadius = CornerRadius(11f * sx, 11f * sy)
        )
        drawRoundRect(
            color = ZeragePalette.BorderSubtle,
            topLeft = Offset(0.75f * sx, 0.75f * sy),
            size = Size(w - 1.5f * sx, h - 1.5f * sy),
            cornerRadius = CornerRadius(10.5f * sx, 10.5f * sy),
            style = Stroke(width = 1.5f * sx)
        )
        val zPath = Path().apply {
            moveTo(14f * sx, 15f * sy)
            lineTo(34f * sx, 15f * sy)
            lineTo(34f * sx, 19f * sy)
            lineTo(20.8f * sx, 30f * sy)
            lineTo(34f * sx, 30f * sy)
            lineTo(34f * sx, 34f * sy)
            lineTo(14f * sx, 34f * sy)
            lineTo(14f * sx, 30f * sy)
            lineTo(27.2f * sx, 19f * sy)
            lineTo(14f * sx, 19f * sy)
            close()
        }
        drawPath(path = zPath, color = ZeragePalette.TextPrimary)
        drawCircle(
            color = ZeragePalette.AccentAmber,
            radius = 2.6f * sx,
            center = Offset(31.5f * sx, 24f * sy)
        )
    }
}

@Composable
internal fun StatusDot(color: Color, size: Dp = 6.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        drawCircle(color = color)
    }
}

@Composable
internal fun IconMenu(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val x0 = this.size.width * 0.14f
        val x1 = this.size.width * 0.86f
        listOf(0.26f, 0.50f, 0.74f).forEach { y ->
            drawLine(tint, Offset(x0, this.size.height * y), Offset(x1, this.size.height * y), sw, StrokeCap.Round)
        }
    }
}

@Composable
internal fun IconPlus(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.34f
        drawLine(tint, Offset(cx - r, cy), Offset(cx + r, cy), sw, StrokeCap.Round)
        drawLine(tint, Offset(cx, cy - r), Offset(cx, cy + r), sw, StrokeCap.Round)
    }
}

@Composable
internal fun IconArrowUp(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.8.dp.toPx()
        val cx = this.size.width / 2f
        val top = this.size.height * 0.22f
        val bottom = this.size.height * 0.80f
        drawLine(tint, Offset(cx, bottom), Offset(cx, top), sw, StrokeCap.Round)
        val path = Path().apply {
            moveTo(cx - this@Canvas.size.width * 0.24f, top + this@Canvas.size.height * 0.24f)
            lineTo(cx, top)
            lineTo(cx + this@Canvas.size.width * 0.24f, top + this@Canvas.size.height * 0.24f)
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconStop(tint: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val inset = this.size.minDimension * 0.22f
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(this.size.width - inset * 2f, this.size.height - inset * 2f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
        )
    }
}

@Composable
internal fun IconChevronDown(tint: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.36f)
            lineTo(w * 0.50f, h * 0.66f)
            lineTo(w * 0.78f, h * 0.36f)
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconChevronUp(tint: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.64f)
            lineTo(w * 0.50f, h * 0.34f)
            lineTo(w * 0.78f, h * 0.64f)
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconArrowUpRight(tint: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(tint, Offset(w * 0.28f, h * 0.72f), Offset(w * 0.74f, h * 0.26f), sw, StrokeCap.Round)
        val path = Path().apply {
            moveTo(w * 0.38f, h * 0.26f)
            lineTo(w * 0.74f, h * 0.26f)
            lineTo(w * 0.74f, h * 0.62f)
        }
        drawPath(path, tint, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun IconSettings(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension * 0.33f
        val hex = Path().apply {
            for (i in 0 until 6) {
                val angle = Math.toRadians((60 * i - 30).toDouble())
                val x = cx + (r * kotlin.math.cos(angle)).toFloat()
                val y = cy + (r * kotlin.math.sin(angle)).toFloat()
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            close()
        }
        drawPath(hex, tint, style = Stroke(sw, join = StrokeJoin.Round))
        drawCircle(tint, radius = r * 0.36f, center = Offset(cx, cy), style = Stroke(sw))
    }
}

@Composable
internal fun IconWorkflows(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(tint, Offset(w * 0.14f, h * 0.16f), Size(w * 0.30f, h * 0.28f), CornerRadius(2.dp.toPx()), Stroke(sw))
        drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), Size(w * 0.30f, h * 0.28f), CornerRadius(2.dp.toPx()), Stroke(sw))
        drawLine(tint, Offset(w * 0.44f, h * 0.30f), Offset(w * 0.71f, h * 0.30f), sw, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.71f, h * 0.30f), Offset(w * 0.71f, h * 0.56f), sw, StrokeCap.Round)
    }
}

@Composable
internal fun IconTools(tint: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        listOf(0.28f to 0.38f, 0.52f to 0.66f, 0.76f to 0.44f).forEach { (y, xDot) ->
            drawLine(tint, Offset(w * 0.16f, h * y), Offset(w * 0.84f, h * y), sw, StrokeCap.Round)
            drawCircle(ZeragePalette.BgRaised, radius = 2.6.dp.toPx(), center = Offset(w * xDot, h * y))
            drawCircle(tint, radius = 2.2.dp.toPx(), center = Offset(w * xDot, h * y), style = Stroke(sw))
        }
    }
}

@Composable
internal fun IconClose(tint: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val sw = 1.5.dp.toPx()
        val a = this.size.minDimension * 0.24f
        val b = this.size.minDimension * 0.76f
        drawLine(tint, Offset(a, a), Offset(b, b), sw, StrokeCap.Round)
        drawLine(tint, Offset(b, a), Offset(a, b), sw, StrokeCap.Round)
    }
}
