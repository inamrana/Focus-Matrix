package com.focusmatrix.app.data.local

import androidx.room.TypeConverter
import com.focusmatrix.app.data.local.entity.DistractionType
import com.focusmatrix.app.data.local.entity.SyncStatus
import com.focusmatrix.app.data.local.entity.UploadStatus

class Converters {
    @TypeConverter fun fromSyncStatus(v: SyncStatus): String = v.name
    @TypeConverter fun toSyncStatus(v: String): SyncStatus = SyncStatus.valueOf(v)

    @TypeConverter fun fromDistractionType(v: DistractionType): String = v.name
    @TypeConverter fun toDistractionType(v: String): DistractionType = DistractionType.valueOf(v)

    @TypeConverter fun fromUploadStatus(v: UploadStatus): String = v.name
    @TypeConverter fun toUploadStatus(v: String): UploadStatus = UploadStatus.valueOf(v)
}
