package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DiagnosticDao {
    @Query(
        """
        SELECT * FROM diagnostics
        WHERE :query = ''
           OR make LIKE '%' || :query || '%'
           OR model LIKE '%' || :query || '%'
           OR obdCode LIKE '%' || :query || '%'
           OR symptoms LIKE '%' || :query || '%'
        ORDER BY timestamp DESC
        LIMIT 50
        """
    )
    fun observeRecentDiagnostics(query: String): Flow<List<DiagnosticEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDiagnostic(entity: DiagnosticEntity): Long

    @Query("SELECT * FROM diagnostics WHERE id = :id LIMIT 1")
    suspend fun getDiagnosticById(id: Long): DiagnosticEntity?

    @Query("UPDATE diagnostics SET reportJson = :reportJson WHERE id = :id")
    suspend fun updateReportJson(id: Long, reportJson: String)

    @Query("DELETE FROM diagnostics WHERE id = :id")
    suspend fun deleteDiagnosticById(id: Long)
}
