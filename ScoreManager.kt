package com.abc.game_elective

import android.content.Context
import android.content.SharedPreferences

data class ScoreEntry(
    val score: Int,
    val level: Int,
    val difficulty: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Suppress("unused")
class ScoreManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("game_scores_v2", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_BEST_SCORE = "best_score"
        private const val KEY_BEST_LEVEL = "best_level"
        private const val KEY_COUNT      = "score_count"
        private const val MAX_SCORES     = 50
    }

    fun saveScore(score: Int, level: Int, difficulty: String) {
        if (score <= 0) return
        val all = getAllScores().toMutableList()
        all.add(ScoreEntry(score, level, difficulty))
        all.sortByDescending { it.score }
        val trimmed = all.take(MAX_SCORES)
        val editor = prefs.edit()
        editor.putInt(KEY_COUNT, trimmed.size)
        trimmed.forEachIndexed { i, e ->
            editor.putInt("score_$i",  e.score)
            editor.putInt("level_$i",  e.level)
            editor.putString("diff_$i", e.difficulty)
            editor.putLong("time_$i",  e.timestamp)
        }
        if (score > getBestScore()) {
            editor.putInt(KEY_BEST_SCORE, score)
            editor.putInt(KEY_BEST_LEVEL, level)
        }
        editor.apply()
    }

    fun getAllScores(): List<ScoreEntry> {
        val count = prefs.getInt(KEY_COUNT, 0)
        return (0 until count).mapNotNull { i ->
            val s = prefs.getInt("score_$i", -1)
            if (s < 0) null else ScoreEntry(
                score      = s,
                level      = prefs.getInt("level_$i", 1),
                difficulty = prefs.getString("diff_$i", "Normal") ?: "Normal",
                timestamp  = prefs.getLong("time_$i", 0L)
            )
        }
    }

    fun getTopScores(limit: Int = 10): List<ScoreEntry> = getAllScores().take(limit)
    fun getBestScore(): Int = prefs.getInt(KEY_BEST_SCORE, 0)
    fun getBestLevel(): Int  = prefs.getInt(KEY_BEST_LEVEL, 1)

    fun getScoreRank(targetScore: Int): Int {
        val idx = getAllScores().indexOfFirst { it.score == targetScore }
        return if (idx >= 0) idx + 1 else getAllScores().size + 1
    }
}
