package com.blackblast.agent.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

/** Independent per-game profile: power, speed, input mode and control points. */
@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val power: String,          // PowerLevel name
    val speed: Int,             // 0..4
    val inputMode: String,      // LAB | LIVE
    val analysisLevel: Int,     // 0..4
    val lastUsed: Long,
)

/** Calibration point of a profile. Point ids: A (board top-left), B (board bottom-right), C (tray centre). */
@Entity(tableName = "control_points", primaryKeys = ["profileId", "pointId"])
data class ControlPointEntity(
    val profileId: Long,
    val pointId: String,
    val x: Float,
    val y: Float,
    /** Epoch millis of the last successful registration of this point. */
    val updatedAt: Long = 0,
)

/** One recorded engine session. */
@Entity(tableName = "session_reports")
data class SessionReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long,
    val moves: Int,
    val score: Long,
    val lines: Int,
    val avgLatencyMs: Long,
    val nodesPerSec: Double,
    val mode: String,
)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY lastUsed DESC")
    suspend fun all(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun byId(id: Long): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity): Long

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE profiles SET lastUsed = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)
}

@Dao
interface ControlPointDao {
    @Query("SELECT * FROM control_points WHERE profileId = :profileId")
    suspend fun forProfile(profileId: Long): List<ControlPointEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(points: List<ControlPointEntity>)

    @Query("DELETE FROM control_points WHERE profileId = :profileId")
    suspend fun clearFor(profileId: Long)

    @Query("DELETE FROM control_points WHERE profileId = :profileId AND pointId = :pointId")
    suspend fun deletePoint(profileId: Long, pointId: String)
}

@Dao
interface SessionReportDao {
    @Insert
    suspend fun insert(report: SessionReportEntity): Long

    @Query("SELECT * FROM session_reports ORDER BY startedAt DESC LIMIT :limit")
    suspend fun latest(limit: Int): List<SessionReportEntity>

    @Query("SELECT COUNT(*) FROM session_reports")
    suspend fun count(): Int
}

@Database(
    entities = [ProfileEntity::class, ControlPointEntity::class, SessionReportEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun controlPointDao(): ControlPointDao
    abstract fun sessionReportDao(): SessionReportDao
}
