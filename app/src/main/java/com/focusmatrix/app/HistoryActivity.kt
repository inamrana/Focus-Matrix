package com.focusmatrix.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity

class HistoryActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.HISTORY)

        val cardItem1 = findViewById<View>(R.id.cardHistoryItem1)
        cardItem1.setOnClickListener {
            val intent = Intent(this, SessionDetailActivity::class.java)
            startActivity(intent)
        }
    }
}
