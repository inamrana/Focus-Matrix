package com.focusmatrix.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 2,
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

        /** v2: planner blocks get a "deleted" flag so deletes can be synced to the cloud. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE planned_blocks ADD COLUMN deleted INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var instance: FocusDatabase? = null

        fun get(context: Context): FocusDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusDatabase::class.java,
                    DB_NAME
                ).addMigrations(MIGRATION_1_2).build().also { instance = it }
            }
    }
}
