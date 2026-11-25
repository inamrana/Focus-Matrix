package com.focusmatrix.app.util

import kotlin.math.roundToInt

/** Focus rating (0–100) for a finished session. */
object FocusScore {

    private const val PICKUP_PENALTY = 6
    private const val AWAY_PENALTY_PER_30S = 1
    private const val SHORTFALL_WEIGHT = 40

    fun compute(targetMinutes: Int, focusedSeconds: Long, pickups: Int, secondsAway: Int): Int {
        val target = (targetMinutes * 60L).coerceAtLeast(1L)
        val completion = (focusedSeconds.toDouble() / target).coerceIn(0.0, 1.0)
        val score = 100.0 -
            pickups * PICKUP_PENALTY -
            (secondsAway / 30) * AWAY_PENALTY_PER_30S -
            (1.0 - completion) * SHORTFALL_WEIGHT
        return score.roundToInt().coerceIn(0, 100)
    }

    fun label(score: Int): String = when {
        score >= 90 -> "Excellent session"
        score >= 75 -> "Strong session"
        score >= 55 -> "Decent session"
        else -> "Distracted session"
    }
}
