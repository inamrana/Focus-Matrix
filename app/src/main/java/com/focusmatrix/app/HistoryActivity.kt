package com.focusmatrix.app

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.HistoryAdapter
import com.focusmatrix.app.ui.HistoryViewModel
import kotlinx.coroutines.launch

class HistoryActivity : AppCompatActivity() {

    private val viewModel: HistoryViewModel by viewModels { AppViewModelFactory.history() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)

        NavigationHelper.setupBottomNav(this, NavigationHelper.Tab.HISTORY)

        val adapter = HistoryAdapter { summary ->
            startActivity(SessionDetailActivity.intent(this, summary.session.id))
        }
        val list = findViewById<RecyclerView>(R.id.rvHistory)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        val search = findViewById<EditText>(R.id.etSearchHistory)
        search.doAfterTextChanged { viewModel.setQuery(it?.toString().orEmpty()) }

        val empty = findViewById<TextView>(R.id.tvHistoryEmpty)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.rows.collect { rows ->
                    if (rows == null) return@collect
                    adapter.submitList(rows)
                    val isEmpty = rows.isEmpty()
                    empty.visibility = if (isEmpty) View.VISIBLE else View.GONE
                    empty.text = if (search.text.isNullOrBlank()) {
                        getString(R.string.history_empty)
                    } else {
                        getString(R.string.history_no_results, search.text.toString())
                    }
                }
            }
        }
    }
}
