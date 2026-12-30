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
        TaskEntity::class,
        RecentFileEntity::class,
        RecentBaselineEntity::class,
        RecentTrackerStateEntity::class,
        AppNotificationEntity::class,
        RemoteShareSessionEntity::class
    ],
    version = 16,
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
    abstract fun recentFileDao(): RecentFileDao
    abstract fun recentBaselineDao(): RecentBaselineDao
    abstract fun appNotificationDao(): AppNotificationDao
    abstract fun remoteShareSessionDao(): RemoteShareSessionDao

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

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN repeatIntervalDays INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE tasks ADD COLUMN customSoundId TEXT")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS recent_files (
                        normalizedPath TEXT PRIMARY KEY NOT NULL,
                        id TEXT NOT NULL,
                        name TEXT NOT NULL,
                        path TEXT NOT NULL,
                        parentDirectory TEXT NOT NULL,
                        sizeBytes INTEGER NOT NULL,
                        modifiedTime INTEGER NOT NULL,
                        accessedTime INTEGER NOT NULL,
                        extension TEXT NOT NULL,
                        categoryName TEXT NOT NULL,
                        sourceName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        contentUriString TEXT,
                        isHidden INTEGER NOT NULL,
                        actionType TEXT NOT NULL DEFAULT 'OPENED'
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS app_notifications (
                        id TEXT PRIMARY KEY NOT NULL,
                        category TEXT NOT NULL,
                        title TEXT NOT NULL,
                        message TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        isRead INTEGER NOT NULL DEFAULT 0,
                        targetRoute TEXT,
                        targetArg TEXT,
                        isImportant INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS remote_share_sessions (
                        invitationId TEXT PRIMARY KEY NOT NULL,
                        transferId TEXT NOT NULL,
                        shareUrl TEXT NOT NULL,
                        accessCode TEXT NOT NULL,
                        senderLabel TEXT NOT NULL,
                        recipientLabel TEXT NOT NULL,
                        fileNamesSummary TEXT NOT NULL,
                        fileManifestJson TEXT NOT NULL,
                        totalBytes INTEGER NOT NULL,
                        fileCount INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        expiresAtMillis INTEGER NOT NULL,
                        maxDownloads INTEGER NOT NULL,
                        downloadCount INTEGER NOT NULL DEFAULT 0,
                        status TEXT NOT NULL DEFAULT 'ACTIVE',
                        passcodeHash TEXT,
                        direction TEXT NOT NULL DEFAULT 'SEND'
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE remote_share_sessions ADD COLUMN remoteSessionId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE remote_share_sessions ADD COLUMN shareToken TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE remote_share_sessions ADD COLUMN uploadToken TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE remote_share_sessions ADD COLUMN serverBaseUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE remote_share_sessions ADD COLUMN uploadStatus TEXT NOT NULL DEFAULT 'COMPLETED'")
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild recent_files with full creation/addition tracking columns and drop legacy OPENED rows
                db.execSQL("ALTER TABLE recent_files ADD COLUMN addedTime INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN detectedAtMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN hasReliableTimestamp INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN isDirectory INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN isApplication INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN packageName TEXT")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN sourceMethod TEXT NOT NULL DEFAULT 'LINKUP_ACTION'")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN fileExists INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN isExternalStorage INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE recent_files ADD COLUMN stableKey TEXT NOT NULL DEFAULT ''")
                db.execSQL("DELETE FROM recent_files WHERE actionType = 'OPENED'")
                db.execSQL("UPDATE recent_files SET addedTime = modifiedTime, detectedAtMs = accessedTime, hasReliableTimestamp = CASE WHEN modifiedTime > 0 THEN 1 ELSE 0 END WHERE addedTime = 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_files_addedTime ON recent_files(addedTime)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_files_detectedAtMs ON recent_files(detectedAtMs)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_files_stableKey ON recent_files(stableKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_files_parentDirectory ON recent_files(parentDirectory)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS recent_baseline_entries (
                        normalizedPath TEXT PRIMARY KEY NOT NULL,
                        itemKind TEXT NOT NULL,
                        lastKnownSize INTEGER NOT NULL,
                        lastKnownModifiedMs INTEGER NOT NULL,
                        stableId TEXT NOT NULL,
                        recordedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_baseline_entries_stableId ON recent_baseline_entries(stableId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_recent_baseline_entries_itemKind ON recent_baseline_entries(itemKind)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS recent_tracker_state (
                        id INTEGER PRIMARY KEY NOT NULL,
                        baselineEstablished INTEGER NOT NULL DEFAULT 0,
                        installBaselineTimeMs INTEGER NOT NULL DEFAULT 0,
                        lastMediaStoreDateAddedSec INTEGER NOT NULL DEFAULT 0,
                        lastFsSyncMs INTEGER NOT NULL DEFAULT 0,
                        lastSafSyncMs INTEGER NOT NULL DEFAULT 0,
                        lastPackageSyncMs INTEGER NOT NULL DEFAULT 0,
                        unmonitoredLocationsJson TEXT NOT NULL DEFAULT '[]'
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
                    .addMigrations(
                        MIGRATION_10_11,
                        MIGRATION_11_12,
                        MIGRATION_12_13,
                        MIGRATION_13_14,
                        MIGRATION_14_15,
                        MIGRATION_15_16
                    )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instanceAppContext = appCtx
                instance
            }
        }
    }
}
