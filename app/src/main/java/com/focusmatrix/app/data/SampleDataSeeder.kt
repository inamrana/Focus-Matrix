package com.focusmatrix.app.data

import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.repository.FocusRepository
import com.focusmatrix.app.util.FocusScore
import com.focusmatrix.app.util.TimeFormat
import kotlin.random.Random

/**
 * Debug-only demo data so every screen has something to show on a fresh emulator.
 * Only runs when the database has no sessions; never runs in release builds.
 */
object SampleDataSeeder {

    private val subjects = listOf("CS-4039 Mobile", "DSA", "Calculus")
    private val reasons = listOf("Notification", "Call", "Looked something up", "Other", null)
    private val notes = listOf(
        "Sensor lifecycle — register in onResume, unregister in onPause.",
        "Dijkstra with a min-heap: O((V + E) log V).",
        "Integration by parts: ∫u dv = uv − ∫v du.",
        "Room: entities, DAOs, Flow queries.",
        ""
    )

    suspend fun seedIfEmpty(repo: FocusRepository) {
        if (repo.sessionCount() > 0) return
        val rnd = Random(4039)
        val today = TimeFormat.startOfDay()
        val now = System.currentTimeMillis()

        // ~2 sessions per day over the last 12 days (skip a day to make the streak realistic).
        for (back in 11 downTo 0) {
            if (back == 7) continue
            val day = TimeFormat.addDays(today, -back)
            val count = if (back == 0) 2 else 1 + rnd.nextInt(2)
            repeat(count) { i ->
                val startHour = listOf(10, 14, 16, 19, 21)[(i * 2 + back) % 5]
                val start = day + startHour * 3_600_000L + rnd.nextInt(0, 50) * 60_000L
                if (start > now) return@repeat
                val target = listOf(25, 45, 50, 90)[rnd.nextInt(4)]
                val pickups = rnd.nextInt(0, 4)
                val away = (0 until pickups).map { rnd.nextInt(10, 70) }
                val focused = (target * 60L - rnd.nextInt(0, 5) * 60L).coerceAtLeast(60L)
                val end = start + focused * 1000L + away.sum() * 1000L
                val subject = subjects[(back + i) % subjects.size]

                val distractions = away.mapIndexed { idx, secs ->
                    val offset = (focused / (pickups + 1)) * (idx + 1)
                    val flipped = rnd.nextBoolean()
                    DistractionEntity(
                        sessionId = 0,
                        offsetSeconds = offset,
                        occurredAt = start + offset * 1000L,
                        type = if (flipped) DistractionType.FLIP_FACE_UP else DistractionType.PICKUP,
                        zBefore = -9.79f,
                        zAfter = if (flipped) 4.12f else -6.3f,
                        motionPeak = 1.6f + rnd.nextFloat() * 1.5f,
                        proximityNearBefore = true,
                        proximityNearAfter = false,
                        reason = reasons[rnd.nextInt(reasons.size)],
                        secondsAway = secs,
                        syncStatus = SyncStatus.SYNCED
                    )
                }

                repo.saveSession(
                    SessionEntity(
                        subject = subject,
                        startTime = start,
                        endTime = end,
                        targetMinutes = target,
                        focusedSeconds = focused,
                        focusScore = FocusScore.compute(target, focused, pickups, away.sum()),
                        quickNote = notes[rnd.nextInt(notes.size)],
                        syncStatus = if (back == 0 && i == count - 1) SyncStatus.PENDING else SyncStatus.SYNCED
                    ),
                    distractions
                )
            }
        }

        repo.insertBlocks(
            listOf(
                PlannedBlockEntity(subject = "DSA", title = "DSA – graphs", startTime = today + 16 * 3_600_000L, durationMinutes = 45),
                PlannedBlockEntity(subject = "DSA", title = "DSA revision", startTime = today + (20 * 60 + 30) * 60_000L, durationMinutes = 50),
                PlannedBlockEntity(subject = "CS-4039 Mobile", title = "CS-4039 – Room DB", startTime = today + 22 * 3_600_000L, durationMinutes = 25),
                PlannedBlockEntity(subject = "Calculus", title = "Calculus problem set", startTime = TimeFormat.addDays(today, 1) + 11 * 3_600_000L, durationMinutes = 50)
            )
        )

        repo.saveProfile(
            repo.getProfile().copy(name = "Inam ul Haq", email = "student@nu.edu.pk")
        )
    }
}
