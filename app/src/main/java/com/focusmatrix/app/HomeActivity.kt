package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class HomeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.HOME)

        val cardFlipToFocus = findViewById<View>(R.id.cardFlipToFocus)
        val cardUpcomingSchedule = findViewById<View>(R.id.cardUpcomingSchedule)
        val btnProfileAvatar = findViewById<TextView>(R.id.btnHomeProfileAvatar)

        val openNewSession = {
            startActivity(Intent(this, NewSessionActivity::class.java))
        }

        cardFlipToFocus.setOnClickListener { openNewSession() }

        cardUpcomingSchedule.setOnClickListener {
            startActivity(Intent(this, PlannerActivity::class.java))
        }

        btnProfileAvatar.setOnClickListener {
            startActivity(Intent(this, ProfileActivity::class.java))
        }
    }
}
