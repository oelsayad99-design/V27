package com.elsayad.textlogger

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View

class BatteryVisualView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var batteryLevel: Int = 85

    private val density = resources.displayMetrics.density

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val bodyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#111827")
    }

    private val bodyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
        color = Color.parseColor("#64748B")
    }

    private val capPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val chargePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = 20f * density
        setShadowLayer(2.5f * density, 0f, 1f * density, Color.argb(140, 0, 0, 0))
    }

    private val glowRect = RectF()
    private val bodyRect = RectF()
    private val capRect = RectF()
    private val innerRect = RectF()
    private val chargeRect = RectF()
    private val highlightRect = RectF()
    private val capPath = Path()
    private val innerClipPath = Path()

    fun setBatteryLevel(level: Int) {
        val clamped = level.coerceIn(0, 100)
        if (batteryLevel != clamped) {
            batteryLevel = clamped
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val horizontalPad = 14f * density
        val topPad = 10f * density
        val bottomPad = 12f * density

        val bodyWidth = (w - horizontalPad * 2f).coerceAtLeast(24f * density)
        val capHeight = 8f * density
        val capGap = 2f * density
        val bodyTop = topPad + capHeight + capGap
        val bodyBottom = h - bottomPad
        val bodyHeight = (bodyBottom - bodyTop).coerceAtLeast(36f * density)
        val bodyLeft = (w - bodyWidth) / 2f
        val bodyRight = bodyLeft + bodyWidth
        val cornerRadius = 15f * density

        bodyRect.set(bodyLeft, bodyTop, bodyRight, bodyBottom)

        // Soft emerald glow behind the battery
        if (batteryLevel > 0) {
            val glowAlphas = intArrayOf(14, 24, 38)
            val glowSpreads = floatArrayOf(12f * density, 7f * density, 3f * density)
            for (i in glowAlphas.indices) {
                val spread = glowSpreads[i]
                glowRect.set(
                    bodyRect.left - spread,
                    bodyRect.top - spread,
                    bodyRect.right + spread,
                    bodyRect.bottom + spread
                )
                glowPaint.color = Color.argb(glowAlphas[i], 16, 185, 129)
                canvas.drawRoundRect(
                    glowRect,
                    cornerRadius + spread * 0.6f,
                    cornerRadius + spread * 0.6f,
                    glowPaint
                )
            }
        }

        // Top terminal cap
        val capWidth = bodyWidth * 0.36f
        val capLeft = (w - capWidth) / 2f
        val capRight = capLeft + capWidth
        val capTop = topPad
        val capBottom = bodyTop - capGap
        capRect.set(capLeft, capTop, capRight, capBottom)
        capPaint.shader = LinearGradient(
            capRect.left, capRect.top, capRect.left, capRect.bottom,
            Color.parseColor("#CBD5E1"),
            Color.parseColor("#64748B"),
            Shader.TileMode.CLAMP
        )
        val capRadius = 4f * density
        capPath.reset()
        capPath.addRoundRect(
            capRect,
            floatArrayOf(
                capRadius, capRadius,
                capRadius, capRadius,
                1.5f * density, 1.5f * density,
                1.5f * density, 1.5f * density
            ),
            Path.Direction.CW
        )
        canvas.drawPath(capPath, capPaint)

        // Dark glass battery body background
        canvas.drawRoundRect(bodyRect, cornerRadius, cornerRadius, bodyFillPaint)

        // Inner charge area
        val innerInset = 6.5f * density
        innerRect.set(
            bodyRect.left + innerInset,
            bodyRect.top + innerInset,
            bodyRect.right - innerInset,
            bodyRect.bottom - innerInset
        )
        val innerRadius = (cornerRadius - innerInset * 0.65f).coerceAtLeast(4f * density)

        if (batteryLevel > 0) {
            val fraction = batteryLevel / 100f
            val fillHeight = innerRect.height() * fraction
            val fillTop = innerRect.bottom - fillHeight
            chargeRect.set(innerRect.left, fillTop, innerRect.right, innerRect.bottom)

            chargePaint.shader = LinearGradient(
                chargeRect.left, chargeRect.top, chargeRect.left, chargeRect.bottom,
                Color.parseColor("#34D399"),
                Color.parseColor("#10B981"),
                Shader.TileMode.CLAMP
            )

            innerClipPath.reset()
            innerClipPath.addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(innerClipPath)
            canvas.drawRoundRect(chargeRect, 4f * density, 4f * density, chargePaint)
            canvas.restore()
        }

        // Subtle glass reflection at top of battery body
        highlightRect.set(
            innerRect.left + 2f * density,
            innerRect.top + 1f * density,
            innerRect.right - 2f * density,
            innerRect.top + bodyHeight * 0.16f
        )
        highlightPaint.shader = LinearGradient(
            highlightRect.left, highlightRect.top, highlightRect.left, highlightRect.bottom,
            Color.argb(38, 255, 255, 255),
            Color.argb(0, 255, 255, 255),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(highlightRect, innerRadius, innerRadius, highlightPaint)

        // Outer metallic border
        canvas.drawRoundRect(bodyRect, cornerRadius, cornerRadius, bodyStrokePaint)

        // Battery percentage text centered inside the battery
        val label = "$batteryLevel%"
        val textY = innerRect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(label, innerRect.centerX(), textY, textPaint)
    }
}
