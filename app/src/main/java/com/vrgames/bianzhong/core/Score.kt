package com.vrgames.bianzhong.core

/**
 * v0.4.0 (PICO 1119: 「参考劲乐团等音游类游戏，加入连击，总分等元素，激励玩家反复玩」): points for every note played in
 * time, more the longer the combo; a grade for the run; the best score of each song is kept.
 */
object Score {
    /** Points for a note judged [j] that makes the combo [combo] (the count after this note). */
    fun points(j: Judge, combo: Int): Int = when (j) {
        Judge.PERFECT -> (100 * multiplier(combo)).toInt()
        Judge.GOOD, Judge.LATE -> (60 * multiplier(combo)).toInt()
        Judge.MISS -> 0
    }

    /** ×1 to ×2: a quarter more every 10 in a row, up to 40. */
    fun multiplier(combo: Int): Double = 1.0 + (combo / 10).coerceAtMost(4) * 0.25

    /** S A B C D from the run's accuracy (0..1). */
    fun grade(accuracy: Double): String = when {
        accuracy >= 0.97 -> "S"
        accuracy >= 0.90 -> "A"
        accuracy >= 0.80 -> "B"
        accuracy >= 0.70 -> "C"
        else -> "D"
    }

    /** A combo worth celebrating in the hall. */
    fun milestone(combo: Int): Boolean = combo == 10 || combo == 20 || combo == 30 || (combo >= 50 && combo % 25 == 0)
}
