package com.focusmatrix.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.focusmatrix.app.R

/** Circular progress ring drawn around the session timer. */
class TimerRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val stroke = 8f * resources.displayMetrics.density

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        color = ContextCompat.getColor(context, R.color.surface_elevated)
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.accent_lavender)
    }
    private val oval = RectF()

    /** 0f..1f */
    var progress: Float = 0f
        set(value) {
            val v = value.coerceIn(0f, 1f)
            if (v != field) {
                field = v
                invalidate()
            }
        }

    var warning: Boolean = false
        set(value) {
            if (value != field) {
                field = value
                progressPaint.color = ContextCompat.getColor(
                    context, if (value) R.color.accent_amber else R.color.accent_lavender
                )
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        val inset = stroke / 2 + paddingLeft
        oval.set(inset, inset, width - inset, height - inset)
        canvas.drawArc(oval, 0f, 360f, false, trackPaint)
        if (progress > 0f) canvas.drawArc(oval, -90f, 360f * progress, false, progressPaint)
    }
}
