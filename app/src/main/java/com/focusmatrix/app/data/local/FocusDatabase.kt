package com.focusmatrix.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.focusmatrix.app.data.local.dao.DistractionDao
import com.focusmatrix.app.data.local.dao.NotePhotoDao
import com.focusmatrix.app.data.local.dao.PlannedBlockDao
import com.focusmatrix.app.data.local.dao.SessionDao
import com.focusmatrix.app.data.local.dao.UserProfileDao
import com.focusmatrix.app.data.local.entity.DistractionEntity
import com.focusmatrix.app.data.local.entity.NotePhotoEntity
import com.focusmatrix.app.data.local.entity.PlannedBlockEntity
import com.focusmatrix.app.data.local.entity.SessionEntity
import com.focusmatrix.app.data.local.entity.UserProfileEntity

@Database(
    entities = [
        SessionEntity::class,
        DistractionEntity::class,
        NotePhotoEntity::class,
        PlannedBlockEntity::class,
        UserProfileEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FocusDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao
    abstract fun distractionDao(): DistractionDao
    abstract fun notePhotoDao(): NotePhotoDao
    abstract fun plannedBlockDao(): PlannedBlockDao
    abstract fun userProfileDao(): UserProfileDao

    companion object {
        private const val DB_NAME = "focusmatrix.db"

        @Volatile
        private var instance: FocusDatabase? = null

        fun get(context: Context): FocusDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusDatabase::class.java,
                    DB_NAME
                ).build().also { instance = it }
            }
    }
}
