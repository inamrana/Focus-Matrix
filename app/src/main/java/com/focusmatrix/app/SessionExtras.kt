package com.focusmatrix.app

import android.content.Intent

/** Intent extra keys shared by the session flow screens (setup → active → distraction → complete). */
object SessionExtras {
    const val SUBJECT = "EXTRA_SUBJECT"
    const val TARGET_MINUTES = "EXTRA_TARGET_MINUTES"
    const val START_TIME = "EXTRA_START_TIME"

    const val DEFAULT_SUBJECT = "CS-4039 Mobile"
    const val DEFAULT_TARGET = 50

    /** Copies the session-flow extras from [from] into this intent. */
    fun Intent.copySessionExtras(from: Intent): Intent = apply {
        putExtra(SUBJECT, from.getStringExtra(SUBJECT) ?: DEFAULT_SUBJECT)
        putExtra(TARGET_MINUTES, from.getIntExtra(TARGET_MINUTES, DEFAULT_TARGET))
        putExtra(START_TIME, from.getLongExtra(START_TIME, System.currentTimeMillis()))
    }
}
