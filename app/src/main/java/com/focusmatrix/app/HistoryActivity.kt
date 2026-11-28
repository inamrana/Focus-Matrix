package com.focusmatrix.app

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.HistoryAdapter
import com.focusmatrix.app.ui.HistoryViewModel
import com.focusmatrix.app.util.HistoryFilter
import kotlinx.coroutines.launch

/** Screen 07: searchable session history (Room LIKE query) with subject / date / rating filters. */
class HistoryActivity : AppCompatActivity() {

    private val viewModel: HistoryViewModel by viewModels { AppViewModelFactory.history() }

    private lateinit var chipSubject: TextView
    private lateinit var chipDate: TextView
    private lateinit var chipRating: TextView
    private lateinit var chipClear: TextView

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

        chipSubject = findViewById(R.id.chipFilterSubject)
        chipDate = findViewById(R.id.chipFilterDate)
        chipRating = findViewById(R.id.chipFilterRating)
        chipClear = findViewById(R.id.chipFilterClear)
        chipSubject.setOnClickListener { pickSubject() }
        chipDate.setOnClickListener { pickDate() }
        chipRating.setOnClickListener { pickRating() }
        chipClear.setOnClickListener { viewModel.setFilter(HistoryFilter()) }

        val empty = findViewById<TextView>(R.id.tvHistoryEmpty)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.filter.collect { renderChips(it) } }
                viewModel.rows.collect { rows ->
                    if (rows == null) return@collect
                    adapter.submitList(rows)
                    empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                    empty.text = when {
                        search.text.isNotBlank() -> getString(R.string.history_no_results, search.text.toString())
                        viewModel.filter.value.isActive -> getString(R.string.history_no_filter_results)
                        else -> getString(R.string.history_empty)
                    }
                }
            }
        }
    }

    private fun renderChips(f: HistoryFilter) {
        styleChip(chipSubject, f.subject != null, "Subject: ${f.subject ?: "All"} ▾")
        styleChip(chipDate, f.date != HistoryFilter.DateRange.ANY, "${f.date.label} ▾")
        styleChip(
            chipRating, f.rating != HistoryFilter.Rating.ANY,
            if (f.rating == HistoryFilter.Rating.ANY) "Rating ▾" else "Rating: ${f.rating.label} ▾"
        )
        chipClear.visibility = if (f.isActive) View.VISIBLE else View.GONE
    }

    private fun styleChip(chip: TextView, on: Boolean, label: String) {
        chip.text = label
        chip.background = ContextCompat.getDrawable(this, if (on) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
        chip.setTextColor(ContextCompat.getColor(this, if (on) R.color.text_on_accent else R.color.text_white))
    }

    private fun pickSubject() {
        val current = viewModel.filter.value
        val options = listOf<String?>(null) + viewModel.subjects.value
        choose("Subject", options.map { it ?: "All subjects" }, options.indexOf(current.subject).coerceAtLeast(0)) {
            viewModel.setFilter(current.copy(subject = options[it]))
        }
    }

    private fun pickDate() {
        val current = viewModel.filter.value
        val options = HistoryFilter.DateRange.entries
        choose("Date", options.map { it.label }, options.indexOf(current.date)) {
            viewModel.setFilter(current.copy(date = options[it]))
        }
    }

    private fun pickRating() {
        val current = viewModel.filter.value
        val options = HistoryFilter.Rating.entries
        choose("Focus rating", options.map { it.label }, options.indexOf(current.rating)) {
            viewModel.setFilter(current.copy(rating = options[it]))
        }
    }

    private fun choose(title: String, labels: List<String>, checked: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                onPick(which)
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
