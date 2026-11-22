package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PlannerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_planner)

        val btnBack = findViewById<ImageButton>(R.id.btnBackPlanner)
        val btnAdd = findViewById<ImageButton>(R.id.btnAddPlannedBlock)
        val btnStartPlanned = findViewById<View>(R.id.btnStartPlannedBlock)
        val cardUpcoming = findViewById<View>(R.id.cardPlannedBlockUpcoming)

        btnBack.setOnClickListener { finish() }

        btnAdd.setOnClickListener {
            Toast.makeText(this, "Plan a new deep focus block", Toast.LENGTH_SHORT).show()
        }

        val openNewSession = {
            val intent = Intent(this, NewSessionActivity::class.java).apply {
                putExtra("EXTRA_SUBJECT", "DSA")
            }
            startActivity(intent)
        }

        btnStartPlanned.setOnClickListener { openNewSession() }
        cardUpcoming.setOnClickListener { openNewSession() }
    }
}
