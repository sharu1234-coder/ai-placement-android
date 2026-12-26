package com.aiplacementos.app.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.aiplacementos.app.database.entity.JobHuntAlarmEntity

@Dao
interface JobHuntAlarmDao {
    @Query("SELECT * FROM job_hunt_alarms")
    suspend fun getAll(): List<JobHuntAlarmEntity>

    @Query("SELECT * FROM job_hunt_alarms WHERE kind = :kind AND remoteId = :remoteId")
    suspend fun get(kind: String, remoteId: Int): JobHuntAlarmEntity?

    @Upsert
    suspend fun upsert(alarm: JobHuntAlarmEntity)

    @Query("DELETE FROM job_hunt_alarms WHERE kind = :kind AND remoteId = :remoteId")
    suspend fun delete(kind: String, remoteId: Int)

    @Query("DELETE FROM job_hunt_alarms")
    suspend fun deleteAll()
}
