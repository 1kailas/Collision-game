package com.abc.game_elective

import android.graphics.*
import kotlin.math.sqrt

@Suppress("unused")
class Obstacle(
    var x: Float, var y: Float,
    var radius: Float,
    val color: Int,
    var points: Int = 10,
    var isActive: Boolean = true
) {
    // pulse animation (0-1 phase)
    private var pulsePhase = Math.random().toFloat()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint  = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style       = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    fun update() {
        pulsePhase = (pulsePhase + 0.02f) % 1f
    }

    fun draw(canvas: Canvas, dp: Float) {
        if (!isActive) return

        val pulse = 0.5f + 0.5f * kotlin.math.sin(pulsePhase * 2 * Math.PI.toFloat())

        // Shadow
        shadowPaint.shader = RadialGradient(
            x, y + radius * 0.9f, radius * 1.2f,
            intArrayOf(0x44000000, 0x00000000),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y + radius * 0.3f, radius * 1.2f, shadowPaint)

        // Outer glow pulse
        val glowAlpha = (pulse * 80).toInt()
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        glowPaint.shader = RadialGradient(
            x, y, radius * 1.5f,
            intArrayOf(color and 0x00FFFFFF or (glowAlpha shl 24), color and 0x00FFFFFF),
            floatArrayOf(0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, radius * 1.5f, glowPaint)

        // Body gradient
        fillPaint.shader = RadialGradient(
            x - radius * 0.25f, y - radius * 0.25f, radius * 1.2f,
            intArrayOf(lightenColor(color, 0.4f), color, darkenColor(color, 0.3f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, radius, fillPaint)

        // Rim
        rimPaint.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(x, y, radius - 1.5f, rimPaint)

        // Highlight
        val hlPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        hlPaint.color = 0x55FFFFFF
        canvas.drawCircle(x - radius * 0.28f, y - radius * 0.3f, radius * 0.2f, hlPaint)

        // Points label
        val textSize = (radius * 0.55f).coerceIn(12f * dp, 22f * dp)
        textPaint.textSize  = textSize
        textPaint.color     = 0xFFFFFFFF.toInt()
        textPaint.alpha     = 220
        canvas.drawText("+$points", x, y + textSize * 0.38f, textPaint)
    }

    @Suppress("MemberVisibilityCanBePrivate")
    fun overlaps(other: Obstacle): Boolean {
        val dx = x - other.x; val dy = y - other.y
        return sqrt(dx * dx + dy * dy) < radius + other.radius + 10f
    }
}

// ── Colour helpers ────────────────────────────────────────────────────────────
fun lightenColor(color: Int, amount: Float): Int {
    val r = ((Color.red(color)   + (255 - Color.red(color))   * amount).toInt()).coerceIn(0,255)
    val g = ((Color.green(color) + (255 - Color.green(color)) * amount).toInt()).coerceIn(0,255)
    val b = ((Color.blue(color)  + (255 - Color.blue(color))  * amount).toInt()).coerceIn(0,255)
    return Color.argb(255, r, g, b)
}

fun darkenColor(color: Int, amount: Float): Int {
    val r = (Color.red(color)   * (1f - amount)).toInt().coerceIn(0,255)
    val g = (Color.green(color) * (1f - amount)).toInt().coerceIn(0,255)
    val b = (Color.blue(color)  * (1f - amount)).toInt().coerceIn(0,255)
    return Color.argb(255, r, g, b)
}
