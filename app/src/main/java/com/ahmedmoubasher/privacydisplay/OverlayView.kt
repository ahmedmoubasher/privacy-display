package com.ahmedmoubasher.privacydisplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * The overlay itself: a black layer with the chosen opacity plus a drawn pattern.
 * It never consumes touches (the window flags make it non-touchable).
 */
class OverlayView(context: Context, private val prefs: Prefs) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val dim = prefs.dimPercent
        val baseAlpha = 255 * dim / 100
        canvas.drawColor(Color.argb(baseAlpha, 0, 0, 0))

        val pattern = prefs.pattern
        if (pattern == Prefs.PATTERN_NONE || dim == 0) return

        val scale = resources.displayMetrics.density
        val step = (120 - prefs.density * 9).coerceAtLeast(16) * scale
        val patternAlpha = (baseAlpha + 80).coerceAtMost(235)

        paint.color = Color.argb(patternAlpha, 0, 0, 0)
        paint.strokeWidth = 1.2f * scale
        paint.style = Paint.Style.STROKE

        when (pattern) {
            Prefs.PATTERN_GRID -> drawGrid(canvas, step)
            Prefs.PATTERN_DOTS -> drawDots(canvas, step, scale)
            Prefs.PATTERN_DIAGONAL -> drawDiagonal(canvas, step)
            Prefs.PATTERN_HEXAGON -> drawHexagons(canvas, step)
        }
    }

    private fun drawGrid(canvas: Canvas, step: Float) {
        var x = 0f
        while (x <= width) {
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
            x += step
        }
        var y = 0f
        while (y <= height) {
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
            y += step
        }
    }

    private fun drawDots(canvas: Canvas, step: Float, scale: Float) {
        paint.style = Paint.Style.FILL
        val radius = 1.6f * scale + prefs.density * 0.25f * scale
        var x = step / 2f
        while (x <= width) {
            var y = step / 2f
            while (y <= height) {
                canvas.drawCircle(x, y, radius, paint)
                y += step
            }
            x += step
        }
        paint.style = Paint.Style.STROKE
    }

    private fun drawDiagonal(canvas: Canvas, step: Float) {
        val h = height.toFloat()
        var offset = -h
        while (offset <= width) {
            canvas.drawLine(offset, 0f, offset + h, h, paint)
            offset += step
        }
    }

    private fun drawHexagons(canvas: Canvas, step: Float) {
        val radius = step / 1.6f
        val dx = radius * 1.5f
        val dy = radius * 1.7320508f
        var column = 0
        var x = -radius
        while (x <= width + dx) {
            val rowOffset = if (column % 2 == 0) 0f else dy / 2f
            var y = -dy + rowOffset
            while (y <= height + dy) {
                path.reset()
                for (k in 0 until 6) {
                    val angle = Math.toRadians(60.0 * k)
                    val px = x + (radius * cos(angle)).toFloat()
                    val py = y + (radius * sin(angle)).toFloat()
                    if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, paint)
                y += dy
            }
            x += dx
            column++
        }
    }
}
