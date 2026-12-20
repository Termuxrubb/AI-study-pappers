package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ActiveExamDao {
    @Query("SELECT * FROM active_exam WHERE id = :id LIMIT 1")
    suspend fun getActiveExam(id: String = ActiveExamEntity.SINGLETON_ID): ActiveExamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(exam: ActiveExamEntity)

    @Query("UPDATE active_exam SET phase = :phase, pendingAutoSubmit = :pendingAutoSubmit, isPaused = 0, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun markPhase(
        phase: String,
        pendingAutoSubmit: Boolean,
        updatedAt: Long = System.currentTimeMillis(),
        id: String = ActiveExamEntity.SINGLETON_ID
    )

    @Query("DELETE FROM active_exam WHERE id = :id")
    suspend fun clear(id: String = ActiveExamEntity.SINGLETON_ID)
}
