package com.focusmatrix.app

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.notify.Notifications
import com.focusmatrix.app.notify.ReminderScheduler
import com.focusmatrix.app.ui.AppViewModelFactory
import com.focusmatrix.app.ui.PlannerUiState
import com.focusmatrix.app.ui.PlannerViewModel
import com.focusmatrix.app.util.BlockInput
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Screen 10: plan study blocks (create / edit / delete in Room, synced to Firestore).
 * Each block with its bell on gets an AlarmManager reminder 10 minutes before it starts;
 * the play button opens New Session with the block's subject and length.
 */
class PlannerActivity : AppCompatActivity() {

    private val viewModel: PlannerViewModel by viewModels { AppViewModelFactory.planner() }
    private val app get() = application as FocusMatrixApp
    private val repo get() = app.repository

    /** True when the user tapped "allow" on the warning, so a refusal sends them to settings. */
    private var openSettingsIfDenied = false
    private var lastState: PlannerUiState? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && openSettingsIfDenied) openNotificationSettings()
        else if (!granted) toast("Reminders are saved, but won't show until notifications are allowed.")
        openSettingsIfDenied = false
        lastState?.let { renderWarning(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_planner)

        findViewById<ImageButton>(R.id.btnBackPlanner).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnAddPlannedBlock).setOnClickListener { openEditor(null) }
        findViewById<View>(R.id.btnPlannerEmptyAdd).setOnClickListener { openEditor(null) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { render(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings while we were away.
        lastState?.let { renderWarning(it) }
        lifecycleScope.launch { ReminderScheduler.refresh(app) }
    }

    // ------------------------------------------------------------------ rendering

    private fun render(state: PlannerUiState) {
        val firstRender = lastState == null
        lastState = state
        renderDays(state)
        if (firstRender) scrollToDay(state.selectedDay)

        findViewById<TextView>(R.id.tvPlannerDate).text = when (TimeFormat.dayIndex(state.selectedDay) - TimeFormat.dayIndex(System.currentTimeMillis())) {
            0L -> "Today · ${TimeFormat.fullDay(state.selectedDay)}"
            1L -> "Tomorrow · ${TimeFormat.fullDay(state.selectedDay)}"
            else -> TimeFormat.fullDay(state.selectedDay)
        }

        val list = findViewById<LinearLayout>(R.id.llPlannerBlocks)
        list.removeAllViews()
        val blocks = state.blocks ?: return
        blocks.forEach { list.addView(blockRow(it)) }
        findViewById<View>(R.id.llPlannerEmpty).visibility = if (blocks.isEmpty()) View.VISIBLE else View.GONE

        renderPreview(state)
        renderWarning(state)
    }

    private fun renderDays(state: PlannerUiState) {
        val strip = findViewById<LinearLayout>(R.id.llPlannerDays)
        strip.removeAllViews()
        val letter = SimpleDateFormat("EEEEE", Locale.getDefault())
        state.days.forEachIndexed { i, day ->
            val selected = TimeFormat.dayIndex(day) == TimeFormat.dayIndex(state.selectedDay)
            val busy = TimeFormat.dayIndex(day) in state.busyDays
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(context, if (selected) R.drawable.bg_chip_selected else R.drawable.bg_card_dark)
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(70)).apply { if (i > 0) marginStart = dp(6) }
                contentDescription = TimeFormat.fullDay(day) + if (busy) ", has blocks" else ""
                setOnClickListener { viewModel.selectDay(day) }
            }
            val textColor = color(if (selected) R.color.text_on_accent else R.color.text_white)
            cell.addView(TextView(this).apply {
                text = letter.format(Date(day))
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(if (selected) textColor else color(R.color.text_muted))
            })
            cell.addView(TextView(this).apply {
                text = Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.DAY_OF_MONTH).toString()
                gravity = Gravity.CENTER
                textSize = 17f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(textColor)
            })
            // Dot under days that already have blocks.
            cell.addView(View(this).apply {
                background = ContextCompat.getDrawable(context, if (selected) R.drawable.bg_button_secondary else R.drawable.bg_chip_selected)
                visibility = if (busy) View.VISIBLE else View.INVISIBLE
                layoutParams = LinearLayout.LayoutParams(dp(5), dp(5)).apply { topMargin = dp(4) }
            })
            strip.addView(cell)
        }
    }

    private fun scrollToDay(day: Long) {
        val index = lastState?.days?.indexOfFirst { TimeFormat.dayIndex(it) == TimeFormat.dayIndex(day) } ?: -1
        if (index < 0) return
        val scroller = findViewById<HorizontalScrollView>(R.id.hsvPlannerDays)
        scroller.post { scroller.smoothScrollTo((index * dp(52) - dp(52)).coerceAtLeast(0), 0) }
    }

    private fun blockRow(block: PlannedBlockEntity): View {
        val row = layoutInflater.inflate(R.layout.item_planned_block, findViewById(R.id.llPlannerBlocks), false)
        val now = System.currentTimeMillis()
        val ended = block.endTime <= now
        val running = block.startTime <= now && !ended

        row.findViewById<TextView>(R.id.tvBlockTime).text = TimeFormat.time(block.startTime)
        row.findViewById<TextView>(R.id.tvBlockDuration).text = when {
            running -> "now · ${block.durationMinutes} min"
            else -> "${block.durationMinutes} min"
        }
        row.findViewById<TextView>(R.id.tvBlockTitle).text = block.title
        row.findViewById<TextView>(R.id.tvBlockSubject).apply {
            text = if (block.title.equals(block.subject, ignoreCase = true)) "" else block.subject
            visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        }
        if (ended) row.alpha = 0.55f

        val bell = row.findViewById<View>(R.id.btnBlockReminder)
        val bellIcon = row.findViewById<ImageView>(R.id.ivBlockBell)
        bellIcon.setColorFilter(color(if (block.reminderEnabled) R.color.accent_lavender else R.color.text_muted))
        bellIcon.alpha = if (block.reminderEnabled) 1f else 0.5f
        bell.contentDescription = if (block.reminderEnabled) "Reminder on, tap to turn off" else "Reminder off, tap to turn on"
        bell.visibility = if (ended) View.GONE else View.VISIBLE
        bell.setOnClickListener { toggleReminder(block) }

        // Start is offered from 30 minutes before the block until it ends.
        val start = row.findViewById<View>(R.id.btnBlockStart)
        start.visibility = if (!ended && block.startTime - now <= 30 * 60_000L) View.VISIBLE else View.GONE
        start.setOnClickListener { startBlock(block) }

        row.setOnClickListener { openEditor(block) }
        row.setOnLongClickListener { confirmDelete(block, null); true }
        return row
    }

    private fun renderPreview(state: PlannerUiState) {
        val preview = findViewById<TextView>(R.id.tvReminderPreview)
        val next = state.nextReminder
        if (next == null || !state.remindersOn) {
            findViewById<TextView>(R.id.tvReminderTitle).text = "Reminders"
            preview.text = if (!state.remindersOn) "Block reminders are off." else
                "No upcoming reminders. Add a block and keep its bell on to get a heads-up 10 minutes before."
            return
        }
        val now = System.currentTimeMillis()
        val at = ReminderScheduler.triggerAt(next.startTime, now) ?: next.startTime
        findViewById<TextView>(R.id.tvReminderTitle).text =
            "Next reminder · ${TimeFormat.relativeDay(at)}, ${TimeFormat.time(at)}"
        preview.text = "“${next.title} starts in ${ReminderScheduler.LEAD_MINUTES} min. Flip your phone face-down when you’re ready.”"
    }

    /** Explains (and offers to fix) whatever would stop reminders from showing on time. */
    private fun renderWarning(state: PlannerUiState) {
        val warning = findViewById<TextView>(R.id.tvReminderWarning)
        val problem: Pair<String?, (() -> Unit)?> = when {
            !Notifications.canPost(this) ->
                "Notifications are off, so reminders won't show. Tap to allow." to { requestNotifications(fromWarning = true) }
            !state.remindersOn ->
                "Block reminders are turned off in Profile. Tap to change." to {
                    startActivity(Intent(this, ProfileActivity::class.java))
                }
            !ReminderScheduler.canUseExactAlarms(this) ->
                "Reminders may arrive a few minutes late. Tap to allow exact alarms." to { openExactAlarmSettings() }
            else -> null to null
        }
        val (text, action) = problem
        warning.visibility = if (text == null) View.GONE else View.VISIBLE
        warning.text = text
        warning.setOnClickListener { action?.invoke() }
    }

    // ------------------------------------------------------------------ actions

    private fun startBlock(block: PlannedBlockEntity) {
        startActivity(
            Intent(this, NewSessionActivity::class.java)
                .putExtra(SessionExtras.SUBJECT, block.subject)
                .putExtra(SessionExtras.TARGET_MINUTES, block.durationMinutes)
        )
    }

    private fun toggleReminder(block: PlannedBlockEntity) {
        val on = !block.reminderEnabled
        lifecycleScope.launch {
            repo.updateBlock(block.copy(reminderEnabled = on))
            if (on) {
                requestNotifications(fromWarning = false)
                toast("Reminder on · ${reminderTimeText(block.startTime)}")
            } else {
                toast("Reminder off")
            }
        }
    }

    private fun confirmDelete(block: PlannedBlockEntity, then: (() -> Unit)?) {
        AlertDialog.Builder(this)
            .setTitle("Delete this block?")
            .setMessage("“${block.title}” at ${TimeFormat.time(block.startTime)}, ${TimeFormat.dayHeader(block.startTime)}. Its reminder is cancelled too.")
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    repo.deleteBlock(block)
                    toast("Block deleted")
                }
                then?.invoke()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    /** Add (existing == null) or edit a block. */
    private fun openEditor(existing: PlannedBlockEntity?) {
        val view = layoutInflater.inflate(R.layout.dialog_planned_block, null)
        val subjectField = view.findViewById<AutoCompleteTextView>(R.id.etBlockSubject)
        val titleField = view.findViewById<EditText>(R.id.etBlockTitle)
        val dateButton = view.findViewById<TextView>(R.id.btnBlockDate)
        val timeButton = view.findViewById<TextView>(R.id.btnBlockTime)
        val durations = view.findViewById<LinearLayout>(R.id.llBlockDurations)
        val reminder = view.findViewById<SwitchCompat>(R.id.switchBlockReminder)
        val error = view.findViewById<TextView>(R.id.tvBlockError)

        val now = System.currentTimeMillis()
        val selectedDay = lastState?.selectedDay ?: TimeFormat.startOfDay(now)
        var start = existing?.startTime ?: BlockInput.defaultStart(maxOf(selectedDay, TimeFormat.startOfDay(now)), now)
        var duration = existing?.durationMinutes ?: SessionExtras.DEFAULT_TARGET

        val suggestions = (viewModel.subjects.value + DEFAULT_SUBJECTS).distinct()
        subjectField.setAdapter(ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, suggestions))
        subjectField.setText(existing?.subject ?: "")
        titleField.setText(existing?.title?.takeIf { it != existing.subject } ?: "")
        reminder.isChecked = existing?.reminderEnabled ?: true

        fun showWhen() {
            dateButton.text = TimeFormat.dayHeader(start)
            timeButton.text = TimeFormat.time(start)
        }
        showWhen()

        dateButton.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            DatePickerDialog(this, { _, y, m, d ->
                val c = Calendar.getInstance().apply { timeInMillis = start; set(y, m, d) }
                start = c.timeInMillis
                showWhen()
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).apply {
                datePicker.minDate = TimeFormat.startOfDay(System.currentTimeMillis())
            }.show()
        }
        timeButton.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = start }
            TimePickerDialog(this, { _, h, min ->
                start = BlockInput.combine(start, h, min)
                showWhen()
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), DateFormat.is24HourFormat(this)).show()
        }

        val options = (BlockInput.DURATIONS + duration).distinct().sorted()
        val chips = options.map { minutes ->
            TextView(this).apply {
                text = "$minutes min"
                gravity = Gravity.CENTER
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
            }
        }
        fun styleChips() = chips.forEachIndexed { i, chip ->
            val on = options[i] == duration
            chip.background = ContextCompat.getDrawable(this, if (on) R.drawable.bg_chip_selected else R.drawable.bg_chip_unselected)
            chip.setTextColor(color(if (on) R.color.text_on_accent else R.color.text_white))
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener { duration = options[i]; styleChips() }
            durations.addView(chip)
        }
        styleChips()

        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Plan a block" else "Edit block")
            .setView(view)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .apply { if (existing != null) setNeutralButton("Delete", null) }
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val subject = subjectField.text.toString().trim()
                val timeChanged = existing == null || existing.startTime != start
                val problem = BlockInput.validate(subject, start, duration, System.currentTimeMillis(), timeChanged)
                if (problem != null) {
                    error.text = problem
                    error.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                val block = (existing ?: PlannedBlockEntity(subject = subject, title = subject, startTime = start, durationMinutes = duration))
                    .copy(
                        subject = subject,
                        title = BlockInput.title(titleField.text.toString(), subject),
                        startTime = start,
                        durationMinutes = duration,
                        reminderEnabled = reminder.isChecked
                    )
                save(block, isNew = existing == null)
                dialog.dismiss()
            }
            if (existing != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(color(R.color.accent_amber))
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    confirmDelete(existing) { dialog.dismiss() }
                }
            }
        }
        dialog.show()
    }

    private fun save(block: PlannedBlockEntity, isNew: Boolean) {
        lifecycleScope.launch {
            if (isNew) repo.addBlock(block) else repo.updateBlock(block)
            viewModel.selectDay(block.startTime)
            scrollToDay(block.startTime)
            if (block.reminderEnabled) {
                requestNotifications(fromWarning = false)
                toast("${if (isNew) "Block planned" else "Block updated"} · reminder ${reminderTimeText(block.startTime)}")
            } else {
                toast(if (isNew) "Block planned" else "Block updated")
            }
        }
    }

    private fun reminderTimeText(startTime: Long): String {
        val at = ReminderScheduler.triggerAt(startTime, System.currentTimeMillis()) ?: return "not needed, it has started"
        return "at ${TimeFormat.time(at)}" + if (TimeFormat.dayIndex(at) != TimeFormat.dayIndex(System.currentTimeMillis())) ", ${TimeFormat.dayHeader(at)}" else ""
    }

    // ------------------------------------------------------------------ permissions

    /** Android 13+ needs POST_NOTIFICATIONS at runtime; older versions only need notifications not blocked. */
    private fun requestNotifications(fromWarning: Boolean) {
        if (Notifications.canPost(this)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            openSettingsIfDenied = fromWarning
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (fromWarning) {
            openNotificationSettings() // permission granted but notifications blocked in settings
        }
    }

    private fun openNotificationSettings() {
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        )
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun color(res: Int) = ContextCompat.getColor(this, res)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private companion object {
        val DEFAULT_SUBJECTS = listOf("CS-4039 Mobile", "DSA", "Calculus")
    }
}
