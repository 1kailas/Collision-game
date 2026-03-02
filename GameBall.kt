package com.abc.game_elective

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.sqrt

@Suppress("unused")
class GameBall(
    var x: Float = 0f,
    var y: Float = 0f,
    var radius: Float = 0f          // set by GameView based on dp
) {
    var vx: Float = 0f
    var vy: Float = 0f

    var dragging:    Boolean = false
    private var dragPrevX = 0f
    private var dragPrevY = 0f
    var flingVx: Float = 0f         // velocity accumulated during drag
    var flingVy: Float = 0f

    // animation props (driven by ObjectAnimator)
    var animScale:    Float = 1f
    var animRotation: Float = 0f
    var animAlpha:    Int   = 255

    @Suppress("MemberVisibilityCanBePrivate")
    val baseColor = 0xFFFF5722.toInt()   // deep-orange

    private val fillPaint  = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint  = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint   = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0xCCFFFFFF.toInt()
    }

    /** Update physics for one frame */
    fun update(screenW: Int, screenH: Int, friction: Float, restitution: Float) {
        if (screenW <= 0 || screenH <= 0 || dragging) return

        x += vx
        y += vy

        vx *= friction
        vy *= friction

        if (kotlin.math.abs(vx) < 0.05f) vx = 0f
        if (kotlin.math.abs(vy) < 0.05f) vy = 0f

        // Wall collision with proper restitution
        if (x - radius < 0f) {
            x  = radius; vx =  kotlin.math.abs(vx) * restitution
        }
        if (x + radius > screenW) {
            x  = screenW - radius; vx = -kotlin.math.abs(vx) * restitution
        }
        if (y - radius < 0f) {
            y  = radius; vy =  kotlin.math.abs(vy) * restitution
        }
        if (y + radius > screenH) {
            y  = screenH - radius; vy = -kotlin.math.abs(vy) * restitution
        }
    }

    fun startDrag(tx: Float, ty: Float) {
        dragging  = true
        dragPrevX = tx; dragPrevY = ty
        flingVx   = 0f; flingVy  = 0f
        vx = 0f; vy = 0f
    }

    fun moveDrag(tx: Float, ty: Float) {
        flingVx = (tx - x) * 0.4f
        flingVy = (ty - y) * 0.4f
        x = tx; y = ty
    }

    fun endDrag() { dragging = false; vx = flingVx; vy = flingVy }

    fun applyFling(velX: Float, velY: Float) {
        if (dragging) { dragging = false; vx = velX * 0.018f; vy = velY * 0.018f }
    }

    fun contains(px: Float, py: Float): Boolean {
        val dx = px - x; val dy = py - y
        val touch = radius * 1.4f
        return dx * dx + dy * dy <= touch * touch
    }

    fun speed() = sqrt(vx * vx + vy * vy)

    fun draw(canvas: Canvas, paint: Paint) {
        canvas.save()
        canvas.rotate(animRotation, x, y)
        canvas.scale(animScale, animScale, x, y)

        // Outer glow
        val gr = radius * 1.6f
        glowPaint.shader = RadialGradient(x, y, gr,
            intArrayOf(0x66FF5722.toInt(), 0x00FF5722.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        glowPaint.alpha = ((animAlpha / 255f) * 100).toInt()
        canvas.drawCircle(x, y, gr, glowPaint)

        // Body
        fillPaint.shader = RadialGradient(
            x - radius * 0.3f, y - radius * 0.3f, radius * 1.1f,
            intArrayOf(0xFFFF8A65.toInt(), 0xFFFF5722.toInt(), 0xFFBF360C.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        fillPaint.alpha = animAlpha
        canvas.drawCircle(x, y, radius, fillPaint)

        // Rim
        rimPaint.alpha = (animAlpha * 0.8f).toInt()
        canvas.drawCircle(x, y, radius - 1.5f, rimPaint)

        // Specular highlight
        paint.color = 0xAAFFFFFF.toInt(); paint.alpha = (animAlpha * 0.7f).toInt()
        paint.shader = null
        canvas.drawCircle(x - radius * 0.3f, y - radius * 0.35f, radius * 0.22f, paint)

        canvas.restore()
        paint.alpha = 255; paint.shader = null
    }
}
