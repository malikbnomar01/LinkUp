package com.example.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(
    tableName = "recent_baseline_entries",
    indices = [
        Index(value = ["stableId"]),
        Index(value = ["itemKind"])
    ]
)
data class RecentBaselineEntity(
    @PrimaryKey val normalizedPath: String,
    val itemKind: String,
    val lastKnownSize: Long,
    val lastKnownModifiedMs: Long,
    val stableId: String,
    val recordedAtMs: Long
) {
    companion object {
        const val KIND_FILE = "FILE"
        const val KIND_FOLDER = "FOLDER"
        const val KIND_APP = "APP"
        const val KIND_SAF = "SAF"
    }
}

@Entity(tableName = "recent_tracker_state")
data class RecentTrackerStateEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val baselineEstablished: Boolean = false,
    val installBaselineTimeMs: Long = 0L,
    val lastMediaStoreDateAddedSec: Long = 0L,
    val lastFsSyncMs: Long = 0L,
    val lastSafSyncMs: Long = 0L,
    val lastPackageSyncMs: Long = 0L,
    val unmonitoredLocationsJson: String = "[]"
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Dao
interface RecentBaselineDao {
    @Query("SELECT * FROM recent_tracker_state WHERE id = 1 LIMIT 1")
    suspend fun getState(): RecentTrackerStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertState(state: RecentTrackerStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBaselineEntries(entries: List<RecentBaselineEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBaselineEntryIgnore(entry: RecentBaselineEntity): Long

    @Query("SELECT * FROM recent_baseline_entries WHERE normalizedPath = :normalizedPath LIMIT 1")
    suspend fun getByNormalizedPath(normalizedPath: String): RecentBaselineEntity?

    @Query("SELECT * FROM recent_baseline_entries WHERE stableId = :stableId LIMIT 1")
    suspend fun getByStableId(stableId: String): RecentBaselineEntity?

    @Query("SELECT normalizedPath FROM recent_baseline_entries WHERE itemKind = :itemKind")
    suspend fun getNormalizedPathsByKind(itemKind: String): List<String>

    @Query("SELECT COUNT(*) FROM recent_baseline_entries")
    suspend fun baselineCount(): Int

    @Query("UPDATE recent_baseline_entries SET lastKnownSize = :sizeBytes, lastKnownModifiedMs = :modifiedMs WHERE normalizedPath = :normalizedPath")
    suspend fun updateBaselineMetadata(normalizedPath: String, sizeBytes: Long, modifiedMs: Long)

    @Query("DELETE FROM recent_baseline_entries WHERE normalizedPath = :normalizedPath")
    suspend fun deleteByNormalizedPath(normalizedPath: String)

    @Query("DELETE FROM recent_baseline_entries")
    suspend fun clearBaselineForTesting()

    @Query("DELETE FROM recent_tracker_state")
    suspend fun clearStateForTesting()
}
