package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class SessionCompleteActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_complete)

        val btnAddPhoto = findViewById<View>(R.id.btnAddPhotoNote)
        val btnSave = findViewById<Button>(R.id.btnSaveSession)

        btnAddPhoto.setOnClickListener {
            Toast.makeText(this, "Snap photo of handwritten notes", Toast.LENGTH_SHORT).show()
        }

        btnSave.setOnClickListener {
            Toast.makeText(this, "Session saved to local DB & synced!", Toast.LENGTH_SHORT).show()
            val intent = Intent(this, SessionDetailActivity::class.java)
            startActivity(intent)
            finish()
        }
    }
}
