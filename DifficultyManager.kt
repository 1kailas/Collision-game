package com.abc.game_elective

@Suppress("unused")
enum class DifficultyLevel(
    val displayName: String,
    val baseObstacles: Int,
    val friction: Float,
    val bounceRestitution: Float,
    val pointMult: Float,
    val obstacleSpeed: Float
) {
    EASY    ("Easy",    2, 0.97f,  0.75f, 1.0f, 0f),
    NORMAL  ("Normal",  3, 0.98f,  0.80f, 1.5f, 0f),
    HARD    ("Hard",    4, 0.985f, 0.85f, 2.5f, 0f),
    EXTREME ("Extreme", 5, 0.99f,  0.90f, 4.0f, 0f)
}

@Suppress("unused")
class DifficultyManager(var current: DifficultyLevel = DifficultyLevel.NORMAL) {
    private var levelMult = 1f

    fun setDifficulty(d: DifficultyLevel) { current = d; levelMult = 1f }

    fun onLevelUp(level: Int) {
        levelMult = (1f + (level - 1) * 0.05f).coerceAtMost(2.5f)
    }

    fun obstacleCount(level: Int): Int =
        (current.baseObstacles + (level - 1) / 2).coerceIn(2, 10)

    fun pointValue(base: Int, @Suppress("UNUSED_PARAMETER") level: Int): Int =
        (base * current.pointMult * levelMult).toInt().coerceAtLeast(1)

    fun friction()    : Float  = current.friction
    fun restitution() : Float  = current.bounceRestitution
    fun displayName() : String = current.displayName
}
