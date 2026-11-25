package com.focusmatrix.app.data.local.entity

/** Cloud sync state of a locally stored row. */
enum class SyncStatus { PENDING, SYNCED }

/** What the sensors saw when a distraction was logged. */
enum class DistractionType { PICKUP, FLIP_FACE_UP }

/** Upload state of an image that lives on the phone first. */
enum class UploadStatus { LOCAL_ONLY, UPLOADING, UPLOADED, FAILED }
