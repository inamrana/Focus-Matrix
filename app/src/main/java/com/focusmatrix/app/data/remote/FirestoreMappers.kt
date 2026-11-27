package com.focusmatrix.app.data.remote

import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UploadStatus
import com.focusmatrix.app.data.local.entity.UserProfileEntity

/**
 * Converts Room rows to/from the plain maps stored in Firestore.
 *
 * Cloud layout:
 *   users/{uid}                     – profile + preferences
 *   users/{uid}/sessions/{remoteId} – one session, with its distractions and note photo URLs embedded
 *   users/{uid}/blocks/{remoteId}   – planned study blocks
 *
 * Pure Kotlin (no Firebase types) so it is covered by JVM unit tests.
 */
object FirestoreMappers {

    // ---------------------------------------------------------------- sessions

    fun sessionToMap(
        session: SessionEntity,
        distractions: List<DistractionEntity>,
        photos: List<NotePhotoEntity> = emptyList()
    ): Map<String, Any?> = mapOf(
        "subject" to session.subject,
        "startTime" to session.startTime,
        "endTime" to session.endTime,
        "targetMinutes" to session.targetMinutes,
        "focusedSeconds" to session.focusedSeconds,
        "focusScore" to session.focusScore,
        "quickNote" to session.quickNote,
        "updatedAt" to session.updatedAt,
        "distractions" to distractions.sortedBy { it.offsetSeconds }.map { distractionToMap(it) },
        // Only photos already on Cloudinary; the image itself is never stored in Firestore.
        "photos" to photos.filter { it.remoteUrl != null }.sortedBy { it.createdAt }
            .map { mapOf("url" to it.remoteUrl, "createdAt" to it.createdAt) }
    )

    /** Note photos listed in a session document, as UPLOADED rows with no local file yet. */
    @Suppress("UNCHECKED_CAST")
    fun photosFromMap(sessionId: Long, map: Map<String, Any?>): List<NotePhotoEntity> =
        (map["photos"] as? List<*>)
            ?.mapNotNull { it as? Map<String, Any?> }
            ?.mapNotNull { m ->
                val url = m.str("url") ?: return@mapNotNull null
                NotePhotoEntity(
                    sessionId = sessionId,
                    remoteUrl = url,
                    uploadStatus = UploadStatus.UPLOADED,
                    createdAt = m.long("createdAt")
                )
            }
            ?: emptyList()

    fun sessionFromMap(remoteId: String, map: Map<String, Any?>): SessionEntity = SessionEntity(
        remoteId = remoteId,
        subject = map.str("subject") ?: "Untitled",
        startTime = map.long("startTime"),
        endTime = map.long("endTime"),
        targetMinutes = map.long("targetMinutes").toInt(),
        focusedSeconds = map.long("focusedSeconds"),
        focusScore = map.long("focusScore").toInt(),
        quickNote = map.str("quickNote") ?: "",
        syncStatus = SyncStatus.SYNCED,
        updatedAt = map.long("updatedAt")
    )

    /** Distractions embedded in a session document; [sessionId] is the local Room id to attach them to. */
    @Suppress("UNCHECKED_CAST")
    fun distractionsFromMap(sessionId: Long, map: Map<String, Any?>): List<DistractionEntity> =
        (map["distractions"] as? List<*>)
            ?.mapNotNull { it as? Map<String, Any?> }
            ?.map { distractionFromMap(sessionId, it) }
            ?: emptyList()

    private fun distractionToMap(d: DistractionEntity): Map<String, Any?> = mapOf(
        "offsetSeconds" to d.offsetSeconds,
        "occurredAt" to d.occurredAt,
        "type" to d.type.name,
        "zBefore" to d.zBefore.toDouble(),
        "zAfter" to d.zAfter.toDouble(),
        "motionPeak" to d.motionPeak.toDouble(),
        "proximityNearBefore" to d.proximityNearBefore,
        "proximityNearAfter" to d.proximityNearAfter,
        "reason" to d.reason,
        "secondsAway" to d.secondsAway
    )

    private fun distractionFromMap(sessionId: Long, m: Map<String, Any?>) = DistractionEntity(
        sessionId = sessionId,
        offsetSeconds = m.long("offsetSeconds"),
        occurredAt = m.long("occurredAt"),
        type = runCatching { DistractionType.valueOf(m.str("type") ?: "") }.getOrDefault(DistractionType.PICKUP),
        zBefore = m.double("zBefore").toFloat(),
        zAfter = m.double("zAfter").toFloat(),
        motionPeak = m.double("motionPeak").toFloat(),
        proximityNearBefore = m["proximityNearBefore"] as? Boolean ?: false,
        proximityNearAfter = m["proximityNearAfter"] as? Boolean ?: false,
        reason = m.str("reason"),
        secondsAway = m.long("secondsAway").toInt(),
        syncStatus = SyncStatus.SYNCED
    )

    // ---------------------------------------------------------------- planned blocks

    fun blockToMap(b: PlannedBlockEntity): Map<String, Any?> = mapOf(
        "subject" to b.subject,
        "title" to b.title,
        "startTime" to b.startTime,
        "durationMinutes" to b.durationMinutes,
        "reminderEnabled" to b.reminderEnabled
    )

    fun blockFromMap(remoteId: String, m: Map<String, Any?>) = PlannedBlockEntity(
        remoteId = remoteId,
        subject = m.str("subject") ?: "",
        title = m.str("title") ?: "",
        startTime = m.long("startTime"),
        durationMinutes = m.long("durationMinutes").toInt(),
        reminderEnabled = m["reminderEnabled"] as? Boolean ?: true,
        syncStatus = SyncStatus.SYNCED
    )

    // ---------------------------------------------------------------- profile

    fun profileToMap(p: UserProfileEntity): Map<String, Any?> = mapOf(
        "name" to p.name,
        "email" to p.email,
        "avatarUrl" to p.avatarUrl,
        "pickupSensitivity" to p.pickupSensitivity.toDouble(),
        "dailyTargetMinutes" to p.dailyTargetMinutes,
        "notifyBlockReminders" to p.notifyBlockReminders,
        "notifyStreaks" to p.notifyStreaks,
        "notifySyncAlerts" to p.notifySyncAlerts,
        "autoSync" to p.autoSync
    )

    /** Applies the cloud copy of the profile on top of the local row (keeps local-only fields). */
    fun mergeProfile(local: UserProfileEntity, m: Map<String, Any?>): UserProfileEntity {
        val cloudAvatar = m.str("avatarUrl")
        // A different avatar was uploaded from another phone: drop the stale local file reference.
        val avatarChanged = cloudAvatar != null && cloudAvatar != local.avatarUrl
        return local.copy(
            name = m.str("name") ?: local.name,
            email = m.str("email") ?: local.email,
            avatarUrl = cloudAvatar ?: local.avatarUrl,
            avatarLocalPath = if (avatarChanged) null else local.avatarLocalPath,
            pickupSensitivity = (m["pickupSensitivity"] as? Number)?.toFloat() ?: local.pickupSensitivity,
            dailyTargetMinutes = (m["dailyTargetMinutes"] as? Number)?.toInt() ?: local.dailyTargetMinutes,
            notifyBlockReminders = m["notifyBlockReminders"] as? Boolean ?: local.notifyBlockReminders,
            notifyStreaks = m["notifyStreaks"] as? Boolean ?: local.notifyStreaks,
            notifySyncAlerts = m["notifySyncAlerts"] as? Boolean ?: local.notifySyncAlerts,
            autoSync = m["autoSync"] as? Boolean ?: local.autoSync,
            syncStatus = SyncStatus.SYNCED
        )
    }

    // Firestore returns whole numbers as Long and decimals as Double.
    private fun Map<String, Any?>.long(key: String): Long = (this[key] as? Number)?.toLong() ?: 0L
    private fun Map<String, Any?>.double(key: String): Double = (this[key] as? Number)?.toDouble() ?: 0.0
    private fun Map<String, Any?>.str(key: String): String? = this[key] as? String
}
