package com.focusmatrix.app

/** Intent extras and defaults for starting a session (e.g. Planner → New Session). */
object SessionExtras {
    const val SUBJECT = "EXTRA_SUBJECT"
    const val TARGET_MINUTES = "EXTRA_TARGET_MINUTES"

    const val DEFAULT_SUBJECT = "CS-4039 Mobile"
    const val DEFAULT_TARGET = 50
    const val MAX_TARGET = 240
}
