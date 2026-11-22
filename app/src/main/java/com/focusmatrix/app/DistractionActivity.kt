package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class DistractionActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_distraction)

        val subject = intent.getStringExtra("EXTRA_SUBJECT") ?: "CS-4039 Mobile"

        val chipNotification = findViewById<TextView>(R.id.chipReasonNotification)
        val chipCall = findViewById<TextView>(R.id.chipReasonCall)
        val chipLookup = findViewById<TextView>(R.id.chipReasonLookup)
        val chipOther = findViewById<TextView>(R.id.chipReasonOther)

        val chips = listOf(chipNotification, chipCall, chipLookup, chipOther)

        chips.forEach { chip ->
            chip.setOnClickListener {
                chips.forEach { c ->
                    c.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_unselected)
                    c.setTextColor(ContextCompat.getColor(this, R.color.text_white))
                }
                chip.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_selected)
                chip.setTextColor(ContextCompat.getColor(this, R.color.accent_lavender))
            }
        }

        val btnResume = findViewById<Button>(R.id.btnResumeSession)
        val btnEnd = findViewById<Button>(R.id.btnEndDistractionSession)

        btnResume.setOnClickListener {
            // Flip back phone -> resumes session
            finish()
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
