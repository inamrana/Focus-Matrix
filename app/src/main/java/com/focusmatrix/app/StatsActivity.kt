package com.focusmatrix.app

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class StatsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stats)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.STATS)

        val tabWeek = findViewById<TextView>(R.id.tabWeek)
        val tabMonth = findViewById<TextView>(R.id.tabMonth)
        val tabAllTime = findViewById<TextView>(R.id.tabAllTime)

        val tabs = listOf(tabWeek, tabMonth, tabAllTime)

        tabs.forEach { tab ->
            tab.setOnClickListener {
                tabs.forEach { t ->
                    t.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_unselected)
                    t.setTextColor(ContextCompat.getColor(this, R.color.text_white))
                }
                tab.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_selected)
                tab.setTextColor(ContextCompat.getColor(this, R.color.text_on_accent))
            }
        }
    }
}
