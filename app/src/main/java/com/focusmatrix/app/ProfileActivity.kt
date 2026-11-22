package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ProfileActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_profile)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.PROFILE)

        val btnSync = findViewById<TextView>(R.id.btnSyncNow)
        val btnSignOut = findViewById<TextView>(R.id.btnSignOut)

        btnSync.setOnClickListener {
            Toast.makeText(this, "Syncing sessions with cloud...", Toast.LENGTH_SHORT).show()
        }

        btnSignOut.setOnClickListener {
            val intent = Intent(this, SignInActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }
}
