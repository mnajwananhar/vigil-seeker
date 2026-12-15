package com.vigilseeker.app.assist

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

/**
 * Full-screen Google-Assistant / Circle-to-Search style frozen screen scanner rendered directly
 * inside VigilVoiceInteractionSession when the user holds Power for 2 seconds over ANY app.
 *
 * Draws:
 * 1. The exact frozen screenshot Bitmap of the screen (so chats/feeds/videos visibly freeze while scanning)
 * 2. Subtle obsidian focus scrim so the scan beam and border pop clearly
 * 3. Vivid multi-layer Vermilion-Amber glowing perimeter aura hugging all 4 edges
 * 4. Smooth translucent light-wave scanner beam sweeping top-to-bottom across the frozen display
 * 5. Floating Obsidian status pill with 4-corner reticle ("Scanning screen...")
 */
class VigilFullScreenScanView(context: Context) : View(context) {

    private var sweepFraction = 0f
    private var pulsePhase = 0f
    private var statusText = "Scanning screen..."
    @Volatile
    private var frozenBitmap: Bitmap? = null

    private val density = resources.displayMetrics.density
    private val rect = RectF()
    private val pillRect = RectF()
    private val dstRect = Rect()

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val beamCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(230, 255, 204, 136)
        strokeWidth = 2.8f * density
    }
    private val outerAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 28f * density
    }
    private val midAuraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 12f * density
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * density
    }
    private val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(238, 16, 14, 13)
        style = Paint.Style.FILL
    }
    private val pillBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(200, 255, 106, 43)
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5F2EB")
        textSize = 14.5f * density
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val reticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6A2B")
        style = Paint.Style.STROKE
        strokeWidth = 1.9f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private var animator: ValueAnimator? = null

    fun setFrozenScreenshot(bitmap: Bitmap?) {
        val prev = frozenBitmap
        frozenBitmap = bitmap
        if (prev != null && prev !== bitmap && !prev.isRecycled) {
            runCatching { prev.recycle() }
        }
        invalidate()
    }

    fun clearFrozenScreenshot() {
        val prev = frozenBitmap
        frozenBitmap = null
        if (prev != null && !prev.isRecycled) {
            runCatching { prev.recycle() }
        }
    }

    fun setStatusLabel(label: String) {
        statusText = label
        invalidate()
    }

    fun startScanAnimation() {
        stopScanAnimation()
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1150L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val v = anim.animatedValue as Float
                sweepFraction = v
                pulsePhase = (v * 2f * PI.toFloat())
                invalidate()
            }
            start()
        }
    }

    fun stopScanAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startScanAnimation()
    }

    override fun onDetachedFromWindow() {
        stopScanAnimation()
        clearFrozenScreenshot()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val pulse = 0.72f + 0.28f * ((sin(pulsePhase.toDouble()).toFloat() + 1f) * 0.5f)
        val corner = 30f * density

        // 0. Draw frozen screenshot full-bleed so the screen visually freezes like Google Assistant
        val frozen = frozenBitmap
        if (frozen != null && !frozen.isRecycled) {
            dstRect.set(0, 0, width, height)
            canvas.drawBitmap(frozen, null, dstRect, bitmapPaint)
        }

        // Subtle warm obsidian focus tint so foreground app remains legible while frozen
        washPaint.color = Color.argb((48 * pulse).toInt(), 18, 11, 8)
        canvas.drawRect(0f, 0f, w, h, washPaint)

        // 1. Full-screen top-to-bottom glowing scanner wave
        val beamY = h * (0.06f + sweepFraction * 0.88f)
        val trailH = h * 0.22f
        val topTrail = (beamY - trailH).coerceAtLeast(0f)
        beamPaint.shader = LinearGradient(
            0f,
            topTrail,
            0f,
            beamY + 18f * density,
            intArrayOf(
                Color.argb(0, 255, 106, 43),
                Color.argb((52 * pulse).toInt(), 255, 106, 43),
                Color.argb((132 * pulse).toInt(), 255, 152, 56),
                Color.argb((30 * pulse).toInt(), 255, 106, 43),
                Color.argb(0, 255, 106, 43),
            ),
            floatArrayOf(0f, 0.55f, 0.88f, 0.96f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, topTrail, w, beamY + 18f * density, beamPaint)
        canvas.drawLine(0f, beamY, w, beamY, beamCorePaint)

        // 2. Multi-layer Vermilion-Amber perimeter aura wrapping the entire display
        val edgeGradient = LinearGradient(
            0f,
            0f,
            w,
            h,
            intArrayOf(
                Color.argb((235 * pulse).toInt(), 255, 106, 43),
                Color.argb((215 * pulse).toInt(), 255, 176, 46),
                Color.argb((235 * pulse).toInt(), 255, 68, 28),
                Color.argb((220 * pulse).toInt(), 255, 126, 46),
            ),
            null,
            Shader.TileMode.CLAMP,
        )

        outerAuraPaint.shader = edgeGradient
        outerAuraPaint.alpha = (84 * pulse).toInt()
        rect.set(6f * density, 6f * density, w - 6f * density, h - 6f * density)
        canvas.drawRoundRect(rect, corner, corner, outerAuraPaint)

        midAuraPaint.shader = edgeGradient
        midAuraPaint.alpha = (155 * pulse).toInt()
        rect.set(3f * density, 3f * density, w - 3f * density, h - 3f * density)
        canvas.drawRoundRect(rect, corner, corner, midAuraPaint)

        innerRimPaint.shader = edgeGradient
        innerRimPaint.alpha = 245
        rect.set(1.5f * density, 1.5f * density, w - 1.5f * density, h - 1.5f * density)
        canvas.drawRoundRect(rect, corner, corner, innerRimPaint)

        // 3. Bottom floating scanning status pill
        val pillW = (textPaint.measureText(statusText) + 56f * density).coerceAtMost(w - 48f * density)
        val pillH = 44f * density
        val pillLeft = (w - pillW) * 0.5f
        val pillBottom = h - 76f * density
        val pillTop = pillBottom - pillH
        pillRect.set(pillLeft, pillTop, pillLeft + pillW, pillBottom)

        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillBgPaint)
        canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillBorderPaint)

        // Crisp 4-corner scanner reticle inside left of pill
        val cx = pillLeft + 21f * density
        val cy = pillTop + pillH * 0.5f
        val r = 6.2f * density
        val leg = 3.2f * density
        reticlePaint.alpha = (185 + 70 * pulse).toInt()
        canvas.drawLine(cx - r, cy - r + leg, cx - r, cy - r, reticlePaint)
        canvas.drawLine(cx - r, cy - r, cx - r + leg, cy - r, reticlePaint)
        canvas.drawLine(cx + r - leg, cy - r, cx + r, cy - r, reticlePaint)
        canvas.drawLine(cx + r, cy - r, cx + r, cy - r + leg, reticlePaint)
        canvas.drawLine(cx - r, cy + r - leg, cx - r, cy + r, reticlePaint)
        canvas.drawLine(cx - r, cy + r, cx - r + leg, cy + r, reticlePaint)
        canvas.drawLine(cx + r - leg, cy + r, cx + r, cy + r, reticlePaint)
        canvas.drawLine(cx + r, cy + r, cx + r, cy + r - leg, reticlePaint)

        val fm = textPaint.fontMetrics
        val baselineY = pillTop + pillH * 0.5f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(statusText, pillLeft + pillW * 0.5f + 9f * density, baselineY, textPaint)
    }
}
