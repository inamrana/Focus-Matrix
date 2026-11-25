package com.focusmatrix.app

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.util.FocusScore
import kotlinx.coroutines.launch

class SessionCompleteActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_complete)

        val subject = intent.getStringExtra(SessionExtras.SUBJECT) ?: SessionExtras.DEFAULT_SUBJECT
        val target = intent.getIntExtra(SessionExtras.TARGET_MINUTES, SessionExtras.DEFAULT_TARGET)
        val start = intent.getLongExtra(SessionExtras.START_TIME, System.currentTimeMillis())
        val end = System.currentTimeMillis()
        val focusedSeconds = ((end - start) / 1000).coerceIn(0, target * 60L)
        val pickups = 0
        val score = FocusScore.compute(target, focusedSeconds, pickups, secondsAway = 0)

        findViewById<TextView>(R.id.tvCompleteScore).text = score.toString()
        findViewById<TextView>(R.id.tvCompleteLabel).text = FocusScore.label(score)
        findViewById<TextView>(R.id.tvCompleteMeta).text =
            "${focusedSeconds / 60} min · $pickups pickups · $subject"

        findViewById<View>(R.id.btnAddPhotoNote).setOnClickListener {
            Toast.makeText(this, "Snap photo of handwritten notes", Toast.LENGTH_SHORT).show()
        }

        val btnSave = findViewById<Button>(R.id.btnSaveSession)
        btnSave.setOnClickListener {
            btnSave.isEnabled = false
            val note = findViewById<EditText>(R.id.etSessionNotes).text.toString().trim()
            val repo = (application as FocusMatrixApp).repository
            lifecycleScope.launch {
                val id = repo.saveSession(
                    SessionEntity(
                        subject = subject,
                        startTime = start,
                        endTime = end,
                        targetMinutes = target,
                        focusedSeconds = focusedSeconds,
                        focusScore = score,
                        quickNote = note
                    )
                )
                Toast.makeText(this@SessionCompleteActivity, "Session saved on this phone", Toast.LENGTH_SHORT).show()
                startActivity(SessionDetailActivity.intent(this@SessionCompleteActivity, id))
                finish()
            }
        }
    }
}
