package dev.bri.polarbear.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import dev.bri.polarbear.data.model.EcgRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface EcgRecordDao {
    @Query("SELECT * FROM ecg_records ORDER BY startedAt DESC, id DESC")
    fun observeAll(): Flow<List<EcgRecord>>

    @Query("SELECT * FROM ecg_records WHERE id = :id")
    fun observeById(id: Long): Flow<EcgRecord?>

    @Query("SELECT * FROM ecg_records WHERE id = :id")
    suspend fun getById(id: Long): EcgRecord?

    @Query("SELECT * FROM ecg_records ORDER BY startedAt DESC, id DESC")
    suspend fun getAll(): List<EcgRecord>

    @Insert
    suspend fun insert(record: EcgRecord): Long

    @Update
    suspend fun update(record: EcgRecord)

    @Query("DELETE FROM ecg_records WHERE id = :id")
    suspend fun deleteById(id: Long)
}
