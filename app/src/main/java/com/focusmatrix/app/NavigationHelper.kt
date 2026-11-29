package com.focusmatrix.app

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat

object NavigationHelper {

    enum class Tab {
        HOME, HISTORY, STATS, PROFILE
    }

    fun setupBottomNav(activity: Activity, currentTab: Tab) {
        val navHome = activity.findViewById<View>(R.id.navItemHome) ?: return
        val navHistory = activity.findViewById<View>(R.id.navItemHistory) ?: return
        val navStats = activity.findViewById<View>(R.id.navItemStats) ?: return
        val navProfile = activity.findViewById<View>(R.id.navItemProfile) ?: return

        val iconHome = activity.findViewById<ImageView>(R.id.iconHome)
        val iconHistory = activity.findViewById<ImageView>(R.id.iconHistory)
        val iconStats = activity.findViewById<ImageView>(R.id.iconStats)
        val iconProfile = activity.findViewById<ImageView>(R.id.iconProfile)

        val labelHome = activity.findViewById<TextView>(R.id.labelHome)
        val labelHistory = activity.findViewById<TextView>(R.id.labelHistory)
        val labelStats = activity.findViewById<TextView>(R.id.labelStats)
        val labelProfile = activity.findViewById<TextView>(R.id.labelProfile)

        val activeColor = ContextCompat.getColor(activity, R.color.accent_lavender)
        val mutedColor = ContextCompat.getColor(activity, R.color.text_muted)

        // Reset all
        iconHome?.setColorFilter(mutedColor)
        iconHistory?.setColorFilter(mutedColor)
        iconStats?.setColorFilter(mutedColor)
        iconProfile?.setColorFilter(mutedColor)

        labelHome?.setTextColor(mutedColor)
        labelHistory?.setTextColor(mutedColor)
        labelStats?.setTextColor(mutedColor)
        labelProfile?.setTextColor(mutedColor)

        // Set active
        when (currentTab) {
            Tab.HOME -> {
                iconHome?.setColorFilter(activeColor)
                labelHome?.setTextColor(activeColor)
            }
            Tab.HISTORY -> {
                iconHistory?.setColorFilter(activeColor)
                labelHistory?.setTextColor(activeColor)
            }
            Tab.STATS -> {
                iconStats?.setColorFilter(activeColor)
                labelStats?.setTextColor(activeColor)
            }
            Tab.PROFILE -> {
                iconProfile?.setColorFilter(activeColor)
                labelProfile?.setTextColor(activeColor)
            }
        }

        // Navigation click handlers
        navHome.setOnClickListener {
            if (currentTab != Tab.HOME) {
                // Home is always at the bottom of the stack: go back to it instead of stacking a second copy.
                activity.startActivity(
                    Intent(activity, HomeActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
                activity.overridePendingTransition(0, 0)
                if (activity !is HomeActivity) activity.finish()
            }
        }

        navHistory.setOnClickListener {
            if (currentTab != Tab.HISTORY) {
                activity.startActivity(Intent(activity, HistoryActivity::class.java))
                activity.overridePendingTransition(0, 0)
                if (activity !is HomeActivity) activity.finish()
            }
        }

        navStats.setOnClickListener {
            if (currentTab != Tab.STATS) {
                activity.startActivity(Intent(activity, StatsActivity::class.java))
                activity.overridePendingTransition(0, 0)
                if (activity !is HomeActivity) activity.finish()
            }
        }

        navProfile.setOnClickListener {
            if (currentTab != Tab.PROFILE) {
                activity.startActivity(Intent(activity, ProfileActivity::class.java))
                activity.overridePendingTransition(0, 0)
                if (activity !is HomeActivity) activity.finish()
            }
        }
    }
}
