package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.focusmatrix.app.SessionExtras.copySessionExtras

class ActiveSessionActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_session)

        val subject = intent.getStringExtra(SessionExtras.SUBJECT) ?: SessionExtras.DEFAULT_SUBJECT
        findViewById<TextView>(R.id.tvActiveSubject).text = subject

        // Manual pickup (sensor-driven detection is added in the sensors phase)
        findViewById<Button>(R.id.btnPauseSession).setOnClickListener {
            startActivity(Intent(this, DistractionActivity::class.java).copySessionExtras(intent))
        }

        findViewById<Button>(R.id.btnEndSession).setOnClickListener {
            startActivity(Intent(this, SessionCompleteActivity::class.java).copySessionExtras(intent))
            finish()
        }
    }
}
