package com.focusmatrix.app

import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.StatsUiState
import com.focusmatrix.app.ui.StatsViewModel
import com.focusmatrix.app.util.StatsCalculator
import com.focusmatrix.app.util.StatsCalculator.Range
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class StatsActivity : AppCompatActivity() {

    private val viewModel: StatsViewModel by viewModels { AppViewModelFactory.stats() }

    /** Segment drawables for the "By subject" bar, cycled if there are more subjects. */
    private val subjectDrawables = listOf(
        R.drawable.bg_chip_selected,
        R.drawable.bg_status_lavender_pill,
        R.drawable.bg_button_amber,
        R.drawable.bg_status_green_pill
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.STATS)

        val tabs = mapOf(
            Range.WEEK to findViewById<TextView>(R.id.tabWeek),
            Range.MONTH to findViewById<TextView>(R.id.tabMonth),
            Range.ALL_TIME to findViewById<TextView>(R.id.tabAllTime)
        )
        tabs.forEach { (range, tab) -> tab.setOnClickListener { viewModel.setRange(range) } }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    tabs.forEach { (range, tab) -> styleTab(tab, range == state.range) }
                    render(state)
                }
            }
        }
    }

    private fun styleTab(tab: TextView, selected: Boolean) {
        tab.background = ContextCompat.getDrawable(
            this, if (selected) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected
        )
        tab.setTextColor(ContextCompat.getColor(this, if (selected) R.color.text_on_accent else R.color.text_white))
    }

    private fun render(state: StatsUiState) {
        findViewById<TextView>(R.id.tvStatsPeriodLabel).setText(
            when (state.range) {
                Range.WEEK -> R.string.stats_label_week
                Range.MONTH -> R.string.stats_label_month
                Range.ALL_TIME -> R.string.stats_label_all
            }
        )
        findViewById<TextView>(R.id.tvStatsTotal).text = TimeFormat.duration(state.current.focusedSeconds)

        val change = findViewById<TextView>(R.id.tvStatsChange)
        val period = if (state.range == Range.WEEK) "last week" else "previous 4 weeks"
        val pct = state.changePercent
        if (pct == null) {
            change.text = ""
        } else {
            change.text = "${if (pct >= 0) "+" else "−"}${abs(pct)}% vs $period"
            change.setTextColor(color(if (pct >= 0) R.color.accent_green else R.color.accent_amber))
        }

        renderBars(state.bars)

        // Pickups per session
        val pps = state.current.pickupsPerSession
        findViewById<TextView>(R.id.tvStatsPickups).text = String.format(Locale.US, "%.1f", pps)
        val ppsChange = findViewById<TextView>(R.id.tvStatsPickupsChange)
        val prev = state.previous
        if (prev == null || prev.sessions == 0 || state.current.sessions == 0) {
            ppsChange.text = "across ${state.current.sessions} sessions"
            ppsChange.setTextColor(color(R.color.text_muted))
        } else {
            val prevPps = prev.pickupsPerSession
            val better = pps <= prevPps
            ppsChange.text = String.format(Locale.US, "%s from %.1f", if (better) "down" else "up", prevPps)
            ppsChange.setTextColor(color(if (better) R.color.accent_green else R.color.accent_amber))
        }

        // Best time window
        val best = state.bestWindow
        findViewById<TextView>(R.id.tvStatsBestTime).text = best?.label ?: "—"
        findViewById<TextView>(R.id.tvStatsBestRating).text = best?.let { "avg rating ${it.avgScore}" } ?: "not enough data"

        renderSubjects(state.subjects)
        renderReasons(state.reasons)
    }

    /** One row per reason: label, a bar scaled to the most common reason, and the count. */
    private fun renderReasons(reasons: List<StatsCalculator.ReasonCount>) {
        val list = findViewById<LinearLayout>(R.id.llReasons)
        list.removeAllViews()
        findViewById<TextView>(R.id.tvReasonsEmpty).visibility = if (reasons.isEmpty()) View.VISIBLE else View.GONE
        val max = reasons.maxOfOrNull { it.count } ?: return
        reasons.take(5).forEach { r ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }
            row.addView(TextView(this).apply {
                text = r.reason
                setTextColor(color(R.color.text_white))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(dp(140), LinearLayout.LayoutParams.WRAP_CONTENT)
            })
            val track = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, dp(8), 1f).apply { marginEnd = dp(10) }
            }
            track.addView(View(this).apply {
                background = ContextCompat.getDrawable(
                    this@StatsActivity,
                    if (r.reason == StatsCalculator.NO_REASON) R.drawable.bg_chip_unselected else R.drawable.bg_button_amber
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, r.count.toFloat())
            })
            if (r.count < max) track.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, (max - r.count).toFloat())
            })
            row.addView(track)
            row.addView(TextView(this).apply {
                text = r.count.toString()
                setTextColor(color(R.color.text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            })
            list.addView(row)
        }
    }

    private fun renderBars(bars: List<StatsCalculator.Bar>) {
        val chart = findViewById<LinearLayout>(R.id.llBarChart)
        chart.removeAllViews()
        val maxHours = bars.maxOfOrNull { it.hours }?.takeIf { it > 0 } ?: 1.0
        val maxBarPx = dp(100)

        bars.forEach { bar ->
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
            if (bar.hours > 0) {
                column.addView(TextView(this).apply {
                    text = formatHours(bar.hours)
                    setTextColor(color(R.color.text_muted))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                })
            }
            val height = if (bar.hours > 0) ((bar.hours / maxHours) * maxBarPx).roundToInt().coerceAtLeast(dp(4)) else dp(4)
            column.addView(View(this).apply {
                background = ContextCompat.getDrawable(
                    this@StatsActivity,
                    when {
                        bar.hours <= 0 -> R.drawable.bg_chip_unselected
                        bar.isCurrent -> R.drawable.bg_button_secondary
                        else -> R.drawable.bg_chip_selected
                    }
                )
                layoutParams = LinearLayout.LayoutParams(dp(26), height).apply { topMargin = dp(6) }
            })
            column.addView(TextView(this).apply {
                text = bar.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(color(if (bar.isCurrent) R.color.accent_lavender else R.color.text_muted))
                if (bar.isCurrent) setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            })
            chart.addView(column)
        }
    }

    private fun renderSubjects(shares: List<StatsCalculator.SubjectShare>) {
        val bar = findViewById<LinearLayout>(R.id.llSubjectBar)
        val legend = findViewById<LinearLayout>(R.id.llSubjectLegend)
        val empty = findViewById<TextView>(R.id.tvSubjectEmpty)
        bar.removeAllViews()
        legend.removeAllViews()
        empty.visibility = if (shares.isEmpty()) View.VISIBLE else View.GONE
        bar.visibility = if (shares.isEmpty()) View.GONE else View.VISIBLE

        shares.forEachIndexed { i, share ->
            val drawable = subjectDrawables[i % subjectDrawables.size]
            if (i > 0) bar.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(2), LinearLayout.LayoutParams.MATCH_PARENT)
            })
            bar.addView(View(this).apply {
                background = ContextCompat.getDrawable(this@StatsActivity, drawable)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, share.fraction.toFloat())
            })

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            row.addView(View(this).apply {
                background = ContextCompat.getDrawable(this@StatsActivity, drawable)
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10))
            })
            row.addView(TextView(this).apply {
                text = share.subject
                setTextColor(color(R.color.text_white))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginStart = dp(8) }
            })
            row.addView(TextView(this).apply {
                text = "${(share.fraction * 100).roundToInt()}%"
                setTextColor(color(R.color.text_muted))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            })
            legend.addView(row)
        }
    }

    private fun formatHours(h: Double): String =
        if (h >= 10) h.roundToInt().toString() else String.format(Locale.US, "%.1f", h)

    private fun color(res: Int) = ContextCompat.getColor(this, res)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()
}
