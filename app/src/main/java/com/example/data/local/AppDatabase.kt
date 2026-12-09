package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.Note
import com.example.data.model.Notebook
import com.example.data.model.NoteTag
import com.example.data.model.SecureVaultItem

@Database(
    entities = [
        Note::class,
        Notebook::class,
        NoteTag::class,
        SecureVaultItem::class,
        TransferRecordEntity::class,
        IndexedFileEntity::class,
        TrashItemEntity::class,
        FavoriteEntity::class,
        VideoMetadataEntity::class,
        TaskEntity::class
    ],
    version = 12,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun noteDao(): NoteDao
    abstract fun secureVaultDao(): SecureVaultDao
    abstract fun transferRecordDao(): TransferRecordDao
    abstract fun indexedFileDao(): IndexedFileDao
    abstract fun trashDao(): TrashDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun videoMetadataDao(): VideoMetadataDao
    abstract fun taskDao(): TaskDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null
        @Volatile
        private var instanceAppContext: Context? = null

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE video_metadata ADD COLUMN isManualCategoryOverride INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE video_metadata ADD COLUMN fileModifiedTime INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE video_metadata ADD COLUMN fileSizeBytes INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tasks (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        dueAtMillis INTEGER NOT NULL,
                        hasDueTime INTEGER NOT NULL DEFAULT 1,
                        priority TEXT NOT NULL DEFAULT 'MEDIUM',
                        isCompleted INTEGER NOT NULL DEFAULT 0,
                        completedAtMillis INTEGER,
                        reminderEnabled INTEGER NOT NULL DEFAULT 0,
                        reminderAtMillis INTEGER,
                        lastNotifiedTriggerMillis INTEGER,
                        repeatRule TEXT NOT NULL DEFAULT 'NONE',
                        createdAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            val appCtx = context.applicationContext
            val existing = INSTANCE
            if (existing != null && instanceAppContext === appCtx) {
                return existing
            }
            return synchronized(this) {
                val cur = INSTANCE
                if (cur != null && instanceAppContext === appCtx) {
                    return@synchronized cur
                }
                if (cur != null) {
                    runCatching { cur.close() }
                }
                val instance = Room.databaseBuilder(
                    appCtx,
                    AppDatabase::class.java,
                    "linkup_database"
                )
                    .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_10_11, MIGRATION_11_12)
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instanceAppContext = appCtx
                instance
            }
        }
    }
}
