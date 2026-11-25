package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class NewSessionActivity : AppCompatActivity() {

    private var selectedSubject = "CS-4039 Mobile"
    private var selectedDuration = 50

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_new_session)

        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        btnBack.setOnClickListener { finish() }

        val chipCS = findViewById<TextView>(R.id.chipSubjectCS)
        val chipDSA = findViewById<TextView>(R.id.chipSubjectDSA)
        val chipCalc = findViewById<TextView>(R.id.chipSubjectCalc)

        val subjectChips = listOf(chipCS, chipDSA, chipCalc)

        subjectChips.forEach { chip ->
            chip.setOnClickListener {
                subjectChips.forEach { c ->
                    c.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_unselected)
                    c.setTextColor(ContextCompat.getColor(this, R.color.text_white))
                }
                chip.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_selected)
                chip.setTextColor(ContextCompat.getColor(this, R.color.accent_lavender))
                selectedSubject = chip.text.toString()
            }
        }

        val dur25 = findViewById<TextView>(R.id.chipDuration25)
        val dur50 = findViewById<TextView>(R.id.chipDuration50)
        val dur90 = findViewById<TextView>(R.id.chipDuration90)

        val durationChips = listOf(dur25, dur50, dur90)

        durationChips.forEach { chip ->
            chip.setOnClickListener {
                durationChips.forEach { d ->
                    d.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_unselected)
                    d.setTextColor(ContextCompat.getColor(this, R.color.text_white))
                }
                chip.background = ContextCompat.getDrawable(this, R.drawable.bg_chip_selected)
                chip.setTextColor(ContextCompat.getColor(this, R.color.accent_lavender))
                selectedDuration = chip.text.toString().filter { it.isDigit() }.toIntOrNull() ?: 50
            }
        }

        val btnStartManually = findViewById<Button>(R.id.btnStartManually)
        btnStartManually.setOnClickListener {
            val intent = Intent(this, ActiveSessionActivity::class.java).apply {
                putExtra(SessionExtras.SUBJECT, selectedSubject)
                putExtra(SessionExtras.TARGET_MINUTES, selectedDuration)
                putExtra(SessionExtras.START_TIME, System.currentTimeMillis())
            }
            startActivity(intent)
            finish()
        }
    }
}
