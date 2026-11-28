package com.focusmatrix.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.focusmatrix.app.FocusMatrixApp
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionSummary
import com.focusmatrix.app.data.local.entity.SessionWithDetails
import com.focusmatrix.app.data.local.entity.UserProfileEntity
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.notify.ReminderScheduler
import com.focusmatrix.app.util.HistoryFilter
import com.focusmatrix.app.util.StatsCalculator
import com.focusmatrix.app.util.TimeFormat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Builds ViewModels that need the app's repository (simple manual DI). */
object AppViewModelFactory {
    fun home(): ViewModelProvider.Factory = viewModelFactory {
        initializer { HomeViewModel(app().repository) }
    }

    fun history(): ViewModelProvider.Factory = viewModelFactory {
        initializer { HistoryViewModel(app().repository) }
    }

    fun stats(): ViewModelProvider.Factory = viewModelFactory {
        initializer { StatsViewModel(app().repository) }
    }

    fun planner(): ViewModelProvider.Factory = viewModelFactory {
        initializer { PlannerViewModel(app().repository) }
    }

    fun sessionDetail(sessionId: Long): ViewModelProvider.Factory = viewModelFactory {
        initializer { SessionDetailViewModel(app().repository, sessionId) }
    }

    private fun CreationExtras.app(): FocusMatrixApp =
        this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as FocusMatrixApp
}

// ---------------------------------------------------------------- Home

data class HomeUiState(
    val profile: UserProfileEntity = UserProfileEntity(),
    val todayFocusedSeconds: Long = 0,
    val todaySessions: Int = 0,
    val todayPickups: Int = 0,
    val streakDays: Int = 0,
    val avgRating: Int = 0,
    val nextBlock: PlannedBlockEntity? = null,
    val pendingSync: Int = 0
) {
    val targetPercent: Int
        get() {
            val target = profile.dailyTargetMinutes * 60L
            return if (target <= 0) 0 else ((todayFocusedSeconds * 100) / target).toInt().coerceIn(0, 100)
        }
}

class HomeViewModel(repo: FocusRepository) : ViewModel() {

    private val todayStart = TimeFormat.startOfDay()

    private val todayTotals = repo.observeSessionSummaries(todayStart, TimeFormat.addDays(todayStart, 1))
        .map { StatsCalculator.totals(it) }

    private val history = repo.observeSessionSummaries().map { all ->
        val weekAgo = TimeFormat.addDays(todayStart, -6)
        val lastWeek = all.filter { it.session.startTime >= weekAgo }
        StatsCalculator.streakDays(all.map { it.session.startTime }) to StatsCalculator.totals(lastWeek).avgScore
    }

    val state: StateFlow<HomeUiState> = combine(
        repo.observeProfile(),
        todayTotals,
        history,
        repo.observeNextBlock(),
        repo.observePendingSyncCount()
    ) { profile, today, (streak, avg), next, pending ->
        HomeUiState(
            profile = profile,
            todayFocusedSeconds = today.focusedSeconds,
            todaySessions = today.sessions,
            todayPickups = today.pickups,
            streakDays = streak,
            avgRating = avg,
            nextBlock = next,
            pendingSync = pending
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())
}

// ---------------------------------------------------------------- History

sealed interface HistoryRow {
    data class Header(val label: String) : HistoryRow
    data class Item(val summary: SessionSummary) : HistoryRow
}

class HistoryViewModel(repo: FocusRepository) : ViewModel() {

    private val query = MutableStateFlow("")
    private val _filter = MutableStateFlow(HistoryFilter())
    val filter: StateFlow<HistoryFilter> = _filter

    /** Subjects that appear in the history, for the subject filter. */
    // Eagerly: read on demand when a dialog opens, so it must be filled without a collector.
    val subjects: StateFlow<List<String>> = repo.observeSubjects()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val rows: StateFlow<List<HistoryRow>?> = combine(
        query.debounce(150).flatMapLatest { repo.searchSessions(it) },
        _filter
    ) { results, f -> group(f.apply(results)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setQuery(text: String) {
        query.value = text
    }

    fun setFilter(f: HistoryFilter) {
        _filter.value = f
    }

    private fun group(items: List<SessionSummary>): List<HistoryRow> {
        val out = mutableListOf<HistoryRow>()
        var lastDay = Long.MIN_VALUE
        for (s in items) {
            val day = TimeFormat.dayIndex(s.session.startTime)
            if (day != lastDay) {
                out += HistoryRow.Header(TimeFormat.relativeDay(s.session.startTime))
                lastDay = day
            }
            out += HistoryRow.Item(s)
        }
        return out
    }
}

// ---------------------------------------------------------------- Session detail

sealed interface DetailState {
    data object Loading : DetailState
    data object Missing : DetailState
    data class Found(val details: SessionWithDetails) : DetailState
}

class SessionDetailViewModel(repo: FocusRepository, sessionId: Long) : ViewModel() {
    val state: StateFlow<DetailState> = repo.observeSession(sessionId)
        .map { if (it == null) DetailState.Missing else DetailState.Found(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailState.Loading)
}

// ---------------------------------------------------------------- Stats

data class StatsUiState(
    val range: StatsCalculator.Range = StatsCalculator.Range.WEEK,
    val current: StatsCalculator.PeriodTotals = StatsCalculator.PeriodTotals(0, 0, 0, 0),
    val previous: StatsCalculator.PeriodTotals? = null,
    val changePercent: Int? = null,
    val bars: List<StatsCalculator.Bar> = emptyList(),
    val bestWindow: StatsCalculator.BestWindow? = null,
    val subjects: List<StatsCalculator.SubjectShare> = emptyList(),
    val reasons: List<StatsCalculator.ReasonCount> = emptyList()
)

class StatsViewModel(repo: FocusRepository) : ViewModel() {

    private val range = MutableStateFlow(StatsCalculator.Range.WEEK)

    val state: StateFlow<StatsUiState> = combine(
        range,
        repo.observeSessionSummaries(),
        repo.observeDistractions(0, Long.MAX_VALUE)
    ) { r, all, distractions ->
        val now = System.currentTimeMillis()
        val bounds = StatsCalculator.currentBounds(r, now)
        val current = StatsCalculator.inRange(all, bounds)
        val prevBounds = StatsCalculator.previousBounds(r, now)
        val previous = prevBounds?.let { StatsCalculator.totals(StatsCalculator.inRange(all, it)) }
        val totals = StatsCalculator.totals(current)
        StatsUiState(
            range = r,
            current = totals,
            previous = previous,
            changePercent = previous?.let { StatsCalculator.percentChange(totals.focusedSeconds, it.focusedSeconds) },
            bars = StatsCalculator.bars(r, all, now),
            bestWindow = StatsCalculator.bestWindow(current),
            subjects = StatsCalculator.subjectShares(current),
            reasons = StatsCalculator.reasonCounts(distractions, bounds)
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun setRange(r: StatsCalculator.Range) {
        range.value = r
    }
}

// ---------------------------------------------------------------- Planner

data class PlannerUiState(
    val selectedDay: Long,
    /** Days shown in the date strip (start of each day), today first. */
    val days: List<Long>,
    /** [TimeFormat.dayIndex] of every strip day that has at least one block. */
    val busyDays: Set<Long> = emptySet(),
    /** Blocks on [selectedDay]; null until Room has answered. */
    val blocks: List<PlannedBlockEntity>? = null,
    /** The next block whose reminder will fire, for the preview card. */
    val nextReminder: PlannedBlockEntity? = null,
    val remindersOn: Boolean = true
)

class PlannerViewModel(repo: FocusRepository) : ViewModel() {

    private val today = TimeFormat.startOfDay()
    private val days = (0 until STRIP_DAYS).map { TimeFormat.addDays(today, it) }
    private val selectedDay = MutableStateFlow(today)

    /** Subjects already used in sessions, offered as suggestions in the add / edit form. */
    // Eagerly: read on demand when the form opens, so it must be filled without a collector.
    val subjects: StateFlow<List<String>> = repo.observeSubjects()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val dayBlocks = selectedDay.flatMapLatest { day -> repo.observeBlocks(day, TimeFormat.addDays(day, 1)) }

    private val busyDays = repo.observeBlocks(today, TimeFormat.addDays(today, STRIP_DAYS))
        .map { blocks -> blocks.map { TimeFormat.dayIndex(it.startTime) }.toSet() }

    /** First block whose reminder is still to come (one already shown isn't "next"). */
    private val nextReminder = repo.observeBlocksWithReminders().map { blocks ->
        val now = System.currentTimeMillis()
        blocks.firstOrNull { it.startTime - ReminderScheduler.LEAD_MINUTES * 60_000L > now }
    }

    val state: StateFlow<PlannerUiState> = combine(
        selectedDay, dayBlocks, busyDays, nextReminder, repo.observeProfile()
    ) { day, blocks, busy, next, profile ->
        PlannerUiState(day, days, busy, blocks, next, profile.notifyBlockReminders)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlannerUiState(today, days))

    fun selectDay(day: Long) {
        selectedDay.value = TimeFormat.startOfDay(day)
    }

    companion object {
        const val STRIP_DAYS = 21
    }
}
