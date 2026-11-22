package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class ActiveSessionActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_session)

        val subject = intent.getStringExtra("EXTRA_SUBJECT") ?: "CS-4039 Mobile"
        findViewById<TextView>(R.id.tvActiveSubject).text = subject

        val btnPause = findViewById<Button>(R.id.btnPauseSession)
        val btnEnd = findViewById<Button>(R.id.btnEndSession)

        // Simulates picking up phone -> logs distraction screen
        btnPause.setOnClickListener {
            val intent = Intent(this, DistractionActivity::class.java).apply {
                putExtra("EXTRA_SUBJECT", subject)
            }
            startActivity(intent)
        }

        btnEnd.setOnClickListener {
            val intent = Intent(this, SessionCompleteActivity::class.java).apply {
                putExtra("EXTRA_SUBJECT", subject)
            }
            startActivity(intent)
            finish()
        }
    }
}
