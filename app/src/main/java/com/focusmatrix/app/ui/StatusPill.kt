package com.focusmatrix.app.ui

import android.widget.TextView
import androidx.core.content.ContextCompat
import com.focusmatrix.app.R

/** Colours a small status pill (used by the sensor check and distraction breakdown rows). */
enum class PillKind(val background: Int, val textColor: Int) {
    GOOD(R.drawable.bg_status_green_pill, R.color.accent_green),
    WARN(R.drawable.bg_status_amber_pill, R.color.accent_amber),
    NEUTRAL(R.drawable.bg_chip_unselected, R.color.text_muted)
}

fun TextView.setPill(label: String, kind: PillKind) {
    text = label
    background = ContextCompat.getDrawable(context, kind.background)
    setTextColor(ContextCompat.getColor(context, kind.textColor))
}
