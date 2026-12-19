package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExamRecordDao {
    @Query("SELECT * FROM exam_records ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<ExamRecordEntity>>

    @Query("SELECT * FROM exam_records WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ExamRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(record: ExamRecordEntity)

    @Query("UPDATE exam_records SET certificateImagePath = :path WHERE id = :id")
    suspend fun updateCertificatePath(id: String, path: String)

    @Query("DELETE FROM exam_records WHERE id = :id")
    suspend fun deleteById(id: String)
}
