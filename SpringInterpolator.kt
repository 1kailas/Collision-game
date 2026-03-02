package com.abc.game_elective

import android.animation.TimeInterpolator
import kotlin.math.*

/**
 * Physically accurate spring interpolator.
 * Models a damped harmonic oscillator so the animation overshoots and
 * settles — giving a realistic "spring" feel without any library dependency.
 */
@Suppress("unused")
class SpringInterpolator(
    private val stiffness: Float = 200f,
    private val damping:   Float = 20f
) : TimeInterpolator {

    override fun getInterpolation(input: Float): Float {
        if (input >= 1f) return 1f
        val mass    = 1f
        val omega   = sqrt(stiffness / mass)
        val zeta    = damping / (2f * sqrt(stiffness * mass))
        return when {
            zeta < 1f -> {
                // Under-damped: genuine bouncy spring
                val omegaD = omega * sqrt(1f - zeta * zeta)
                val t      = input * 2f          // scale time so full animation fits
                val decay  = exp(-zeta * omega * t)
                1f - decay * (cos(omegaD * t) + (zeta * omega / omegaD) * sin(omegaD * t))
            }
            zeta == 1f -> {
                // Critically damped
                val t = input * 2f
                1f - exp(-omega * t) * (1f + omega * t)
            }
            else -> {
                // Over-damped
                val r1 = -omega * (zeta - sqrt(zeta * zeta - 1f))
                val r2 = -omega * (zeta + sqrt(zeta * zeta - 1f))
                val t  = input * 2f
                1f - (r1 * exp(r2 * t) - r2 * exp(r1 * t)) / (r1 - r2)
            }
        }.coerceIn(0f, 1.5f) // allow slight overshoot
    }
}
