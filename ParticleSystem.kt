package com.abc.game_elective

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.*

// ── Single particle ──────────────────────────────────────────────────────────
class Particle(
    var x: Float, var y: Float,
    var vx: Float, var vy: Float,
    var life: Float = 1f,
    val maxLife: Float = 1f,
    var color: Int = 0xFFFFFFFF.toInt(),
    var size: Float = 6f,
    val gravity: Float = 0.15f,
    val isRing: Boolean = false        // ring-shaped burst particle
) {
    fun update() {
        x += vx; y += vy; vy += gravity
        vx *= 0.97f; life -= 0.025f
    }

    fun draw(canvas: Canvas, paint: Paint) {
        if (life <= 0f) return
        val ratio = (life / maxLife).coerceIn(0f, 1f)
        paint.alpha = (ratio * 255).toInt()
        paint.color = color
        if (isRing) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 3f
            canvas.drawCircle(x, y, size * (1f - ratio) * 3f + 4f, paint)
            paint.style = Paint.Style.FILL
        } else {
            canvas.drawCircle(x, y, size * ratio, paint)
        }
    }

    val alive get() = life > 0f
}

// ── Particle manager ─────────────────────────────────────────────────────────
@Suppress("unused")
class ParticleSystem {
    private val particles = ArrayList<Particle>(200)

    /** Colourful burst when an obstacle is destroyed */
    fun createExplosion(x: Float, y: Float, color: Int, count: Int = 12) {
        val step = (2.0 * PI / count).toFloat()
        repeat(count) { i ->
            val angle = i * step
            val speed = 4f + (Math.random() * 4).toFloat()
            particles += Particle(x = x, y = y,
                vx = cos(angle) * speed, vy = sin(angle) * speed,
                life = 0.8f + (Math.random() * 0.4f).toFloat(), maxLife = 1.2f,
                color = color, size = 5f + (Math.random() * 4).toFloat())
        }
        // Shockwave ring
        particles += Particle(x = x, y = y, vx = 0f, vy = 0f,
            life = 0.6f, maxLife = 0.6f,
            color = 0xFFFFFFFF.toInt(), size = 10f, isRing = true, gravity = 0f)
        // Sparks
        repeat(8) {
            val angle = (Math.random() * 2 * PI).toFloat()
            val speed = 8f + (Math.random() * 6).toFloat()
            particles += Particle(x = x, y = y,
                vx = cos(angle) * speed, vy = sin(angle) * speed,
                life = 0.4f + (Math.random() * 0.3f).toFloat(), maxLife = 0.7f,
                color = 0xFFFFFF00.toInt(), size = 2f, gravity = 0.3f)
        }
    }

    /** Subtle trail when the ball moves fast */
    fun createTrail(x: Float, y: Float, color: Int) {
        particles += Particle(x = x, y = y,
            vx = (Math.random() * 1.0 - 0.5).toFloat(),
            vy = (Math.random() * 1.0 - 0.5).toFloat(),
            life = 0.3f, maxLife = 0.3f, color = color, size = 8f, gravity = 0f)
    }

    fun update() {
        val iter = particles.iterator()
        while (iter.hasNext()) { val p = iter.next(); p.update(); if (!p.alive) iter.remove() }
    }

    fun draw(canvas: Canvas, paint: Paint) {
        val saved = paint.alpha
        particles.forEach { it.draw(canvas, paint) }
        paint.alpha = saved; paint.style = Paint.Style.FILL
    }

    fun clear() = particles.clear()

    @Suppress("MemberVisibilityCanBePrivate")
    val count get() = particles.size
}
