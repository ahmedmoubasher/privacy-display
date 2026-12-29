package com.privacydisplay
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.roundToInt
import kotlin.math.sqrt
/**
 * Full-screen non-interactive Canvas overlay that draws a dark translucent layer
 * plus a repeating fine privacy pattern tiled via BitmapShader for low CPU usage.
 */
class OverlayView(context: Context) : View(context) {
    private var dimPercent: Int = Prefs.DEFAULT_DIM_PERCENT
    private var pattern: OverlayPattern = OverlayPattern.FINE_LINES
    private var patternDensity: Int = Prefs.DEFAULT_DENSITY
    private var windowAlpha: Float = 1.0f
    private val patternPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private companion object {
        const val FINE_LINES_SPACING_DP = 5f
        const val FINE_LINES_ALPHA = 0.18f
    }
    private var tileBitmap: Bitmap? = null
    private var tileDirty: Boolean = true
    init {
        isClickable = false
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }
    fun updateStyle(
        dimPercent: Int,
        pattern: OverlayPattern,
        density: Int,
        windowAlpha: Float
    ) {
        val clampedDim = dimPercent.coerceIn(Prefs.MIN_DIM_PERCENT, Prefs.MAX_DIM_PERCENT)
        val clampedDensity = density.coerceIn(Prefs.MIN_DENSITY, Prefs.MAX_DENSITY)
        val clampedWindowAlpha = windowAlpha.coerceIn(0.1f, 1.0f)
        val patternChanged = this.pattern != pattern ||
            this.patternDensity != clampedDensity ||
            this.windowAlpha != clampedWindowAlpha
        this.dimPercent = clampedDim
        this.pattern = pattern
        this.patternDensity = clampedDensity
        this.windowAlpha = clampedWindowAlpha
        if (patternChanged) {
            tileDirty = true
        }
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Compensate pixel alpha for WindowManager.LayoutParams.alpha (<= 0.79 on Android 12+)
        // so visual dimming matches 0-70% accurately while touches always pass through.
        val desiredBlackAlpha = dimPercent / 100f
        val compensatedBlackAlpha = (desiredBlackAlpha / windowAlpha).coerceIn(0f, 1f)
        val blackAlphaInt = (compensatedBlackAlpha * 255f).roundToInt().coerceIn(0, 255)
        if (blackAlphaInt > 0) {
            canvas.drawARGB(blackAlphaInt, 0, 0, 0)
        }
        if (pattern != OverlayPattern.NONE) {
            if (tileDirty || tileBitmap == null || tileBitmap?.isRecycled == true) {
                rebuildPatternTile()
            }
            patternPaint.shader?.let {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), patternPaint)
            }
        }
    }
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        releaseTile()
    }
    private fun releaseTile() {
        patternPaint.shader = null
        tileBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        tileBitmap = null
        tileDirty = true
    }
    private fun rebuildPatternTile() {
        releaseTile()
        if (pattern == OverlayPattern.NONE) {
            tileDirty = false
            return
        }
        val dp = resources.displayMetrics.density.coerceAtLeast(1f)
        val normDensity = patternDensity / 100f // 0.0 (coarse) -> 1.0 (very fine)
        // Base spacing shrinks as density increases.
        val spacingDp = 18f - (normDensity * 13f) // 18dp down to 5dp
        val strokePx = (1.1f * dp * (0.7f + normDensity * 0.45f)).coerceAtLeast(1f)
        // Subtle dark micro-pattern that attenuates off-axis brightness without harming straight-on readability.
        val rawPatternAlpha = (0.34f + normDensity * 0.22f).coerceIn(0.20f, 0.58f)
        val compensatedPatternAlpha = (rawPatternAlpha / windowAlpha).coerceIn(0f, 1f)
        val patternAlphaInt = (compensatedPatternAlpha * 255f).roundToInt().coerceIn(0, 255)
        val drawPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(patternAlphaInt, 0, 0, 0)
            strokeWidth = strokePx
            style = Paint.Style.STROKE
        }
        val bitmap = when (pattern) {
            OverlayPattern.NONE -> null
            OverlayPattern.FINE_LINES -> createFineLinesTile(dp)
            OverlayPattern.GRID -> createGridTile(spacingDp, dp, drawPaint)
            OverlayPattern.DOTS -> createDotsTile(spacingDp, dp, patternAlphaInt)
            OverlayPattern.DIAGONAL_LINES -> createDiagonalTile(spacingDp, dp, drawPaint)
            OverlayPattern.HEX -> createHexTile(spacingDp, dp, drawPaint)
        }
        tileBitmap = bitmap
        if (bitmap != null) {
            patternPaint.shader = BitmapShader(
                bitmap,
                Shader.TileMode.REPEAT,
                Shader.TileMode.REPEAT
            )
        }
        tileDirty = false
    }
    /**
     * Fine lines: 1dp strokes about 5dp apart at a light 0.18 alpha, independent of the density
     * slider. Head-on the screen still looks almost normal; from the side the lines compress and
     * cover the content.
     */
    private fun createFineLinesTile(dp: Float): Bitmap {
        val spacingPx = (FINE_LINES_SPACING_DP * dp).roundToInt().coerceAtLeast(4)
        val strokePx = (1f * dp).coerceAtLeast(1f)
        // Same window-alpha compensation as the other patterns, so the drawn alpha is the
        // effective on-screen alpha.
        val compensatedAlpha = (FINE_LINES_ALPHA / windowAlpha).coerceIn(0f, 1f)
        val alphaInt = (compensatedAlpha * 255f).roundToInt().coerceIn(0, 255)
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alphaInt, 0, 0, 0)
            strokeWidth = strokePx
            style = Paint.Style.STROKE
        }
        val bmp = Bitmap.createBitmap(spacingPx, spacingPx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val mid = spacingPx / 2f
        c.drawLine(0f, mid, spacingPx.toFloat(), mid, linePaint)
        c.drawLine(mid, 0f, mid, spacingPx.toFloat(), linePaint)
        return bmp
    }

    private fun createGridTile(spacingDp: Float, dp: Float, paint: Paint): Bitmap {
        val size = (spacingDp * dp).roundToInt().coerceAtLeast(6)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val mid = size / 2f
        c.drawLine(0f, mid, size.toFloat(), mid, paint)
        c.drawLine(mid, 0f, mid, size.toFloat(), paint)
        return bmp
    }
    private fun createDotsTile(spacingDp: Float, dp: Float, alphaInt: Int): Bitmap {
        val size = (spacingDp * dp * 1.15f).roundToInt().coerceAtLeast(8)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alphaInt, 0, 0, 0)
            style = Paint.Style.FILL
        }
        val radius = (size * 0.14f).coerceAtLeast(1.2f)
        c.drawCircle(size * 0.25f, size * 0.25f, radius, dotPaint)
        c.drawCircle(size * 0.75f, size * 0.75f, radius, dotPaint)
        return bmp
    }
    private fun createDiagonalTile(spacingDp: Float, dp: Float, paint: Paint): Bitmap {
        val size = (spacingDp * dp).roundToInt().coerceAtLeast(6)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val s = size.toFloat()
        // Three offset diagonals guarantee seamless wrapping on all four edges.
        c.drawLine(-s, 0f, s, 2f * s, paint)
        c.drawLine(0f, 0f, s, s, paint)
        c.drawLine(0f, -s, 2f * s, s, paint)
        return bmp
    }
    private fun createHexTile(spacingDp: Float, dp: Float, paint: Paint): Bitmap {
        val radius = (spacingDp * dp * 0.62f).coerceAtLeast(5f)
        val tileW = (3f * radius).roundToInt().coerceAtLeast(15)
        val tileH = (sqrt(3f) * radius).roundToInt().coerceAtLeast(9)
        val rx = tileW / 3f
        val ry = tileH / 2f
        val bmp = Bitmap.createBitmap(tileW, tileH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val path = Path()
        fun addHex(cx: Float, cy: Float) {
            path.moveTo(cx + rx, cy)
            path.lineTo(cx + rx * 0.5f, cy + ry)
            path.lineTo(cx - rx * 0.5f, cy + ry)
            path.lineTo(cx - rx, cy)
            path.lineTo(cx - rx * 0.5f, cy - ry)
            path.lineTo(cx + rx * 0.5f, cy - ry)
            path.close()
        }
        // Five flat-top hex centers tile [0, tileW] x [0, tileH] seamlessly.
        addHex(0f, 0f)
        addHex(tileW.toFloat(), 0f)
        addHex(0f, tileH.toFloat())
        addHex(tileW.toFloat(), tileH.toFloat())
        addHex(rx * 1.5f, ry)
        c.drawPath(path, paint)
        return bmp
    }
}
