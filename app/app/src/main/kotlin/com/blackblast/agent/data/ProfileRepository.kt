package com.blackblast.agent.data

import android.content.Context
import androidx.room.Room

/** Single access point for the local database. */
object DatabaseProvider {
    @Volatile private var instance: AppDatabase? = null

    fun get(context: Context): AppDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "blackblast.db",
            ).fallbackToDestructiveMigration().build().also { instance = it }
        }
}

/** Profile operations used by the UI and the engine session. */
class ProfileRepository(private val db: AppDatabase) {
    private val dao = db.profileDao()
    private val points = db.controlPointDao()

    suspend fun profiles(): List<ProfileEntity> = dao.all()

    suspend fun byId(id: Long): ProfileEntity? = dao.byId(id)

    suspend fun save(profile: ProfileEntity): Long = dao.upsert(profile)

    suspend fun delete(id: Long) {
        dao.delete(id)
        points.clearFor(id)
    }

    suspend fun touch(id: Long) = dao.touch(id, System.currentTimeMillis())

    suspend fun pointsFor(profileId: Long): List<ControlPointEntity> = points.forProfile(profileId)

    suspend fun savePoints(profileId: Long, pts: List<ControlPointEntity>) =
        points.upsertAll(pts)

    /** Creates the default profile on first launch and returns its id. */
    suspend fun ensureDefault(): Long {
        val existing = dao.all()
        if (existing.isNotEmpty()) return existing.first().id
        return dao.upsert(
            ProfileEntity(
                name = "پروفایل اصلی",
                power = "MEDIUM",
                speed = 2,
                inputMode = "LIVE",
                analysisLevel = 1,
                lastUsed = System.currentTimeMillis(),
            ),
        )
    }
}
