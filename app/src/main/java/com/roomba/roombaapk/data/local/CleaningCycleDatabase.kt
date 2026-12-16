package com.roomba.roombaapk.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.roomba.roombaapk.data.model.CleaningLogEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(tableName = "cleaning_cycles")
data class CleaningCycleEntity(
    @field:PrimaryKey val id: String,
    val timestampMillis: Long,
    val modeLabel: String,
    val durationSec: Int,
    val areaM2: Float,
    val batteryDelta: Int,
    val statusLabel: String,
    val isSuccess: Boolean,
    val errorMessage: String?,
    val isSynced: Boolean = false
) {
    fun toModel(): CleaningLogEntry = CleaningLogEntry(
        id = id,
        timestampLabel = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(timestampMillis)),
        modeLabel = modeLabel,
        durationSec = durationSec,
        areaM2 = areaM2,
        batteryDelta = batteryDelta,
        statusLabel = statusLabel,
        isSuccess = isSuccess,
        timestampMillis = timestampMillis,
        errorMessage = errorMessage
    )

    companion object {
        fun fromModel(entry: CleaningLogEntry, synced: Boolean = false) = CleaningCycleEntity(
            id = entry.id,
            timestampMillis = entry.timestampMillis,
            modeLabel = entry.modeLabel,
            durationSec = entry.durationSec,
            areaM2 = entry.areaM2,
            batteryDelta = entry.batteryDelta,
            statusLabel = entry.statusLabel,
            isSuccess = entry.isSuccess,
            errorMessage = entry.errorMessage,
            isSynced = synced
        )
    }
}

@Dao
interface CleaningCycleDao {
    @Query("SELECT * FROM cleaning_cycles ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<CleaningCycleEntity>>

    @Query("SELECT * FROM cleaning_cycles ORDER BY timestampMillis DESC")
    suspend fun getAll(): List<CleaningCycleEntity>

    @Query("SELECT * FROM cleaning_cycles WHERE isSynced = 0")
    suspend fun getPendingSync(): List<CleaningCycleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(entry: CleaningCycleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: CleaningCycleEntity)

    @Query("UPDATE cleaning_cycles SET isSynced = 1 WHERE id = :id")
    suspend fun markSynced(id: String)

    @Query("DELETE FROM cleaning_cycles WHERE isSynced = 1")
    suspend fun clearSynced()

    @Query("DELETE FROM cleaning_cycles WHERE isSynced = 1 AND id NOT IN (:remoteIds)")
    suspend fun deleteSyncedMissing(remoteIds: List<String>)

    @Query("DELETE FROM cleaning_cycles WHERE timestampMillis <= :timestampMillis")
    suspend fun deleteAtOrBefore(timestampMillis: Long)

    @Query("DELETE FROM cleaning_cycles")
    suspend fun clearAll()
}

@Database(entities = [CleaningCycleEntity::class], version = 1, exportSchema = false)
abstract class CleaningCycleDatabase : RoomDatabase() {
    abstract fun cleaningCycleDao(): CleaningCycleDao

    companion object {
        @Volatile private var instance: CleaningCycleDatabase? = null

        fun get(context: Context): CleaningCycleDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    CleaningCycleDatabase::class.java,
                    "roomba_history.db"
                ).build().also { instance = it }
            }
    }
}

class CleaningCycleRepository(context: Context) {
    private val dao = CleaningCycleDatabase.get(context).cleaningCycleDao()

    val logs: Flow<List<CleaningLogEntry>> = dao.observeAll().map { rows -> rows.map(CleaningCycleEntity::toModel) }

    suspend fun addIfMissing(entry: CleaningLogEntry): Boolean =
        dao.insertIfMissing(CleaningCycleEntity.fromModel(entry)) != -1L

    suspend fun pendingSync(): List<CleaningCycleEntity> = dao.getPendingSync()

    suspend fun all(): List<CleaningCycleEntity> = dao.getAll()

    suspend fun markSynced(id: String) = dao.markSynced(id)

    suspend fun mergeRemote(entries: List<CleaningCycleEntity>) {
        entries.forEach { dao.insertIfMissing(it.copy(isSynced = true)) }
    }

    suspend fun replaceSyncedRemote(entries: List<CleaningCycleEntity>, resetAtMillis: Long = 0L) {
        if (resetAtMillis > 0L) dao.deleteAtOrBefore(resetAtMillis)
        val remoteIds = entries.map { it.id }
        if (remoteIds.isEmpty()) dao.clearSynced()
        else dao.deleteSyncedMissing(remoteIds)
        mergeRemote(entries.filter { it.timestampMillis > resetAtMillis })
    }

    suspend fun deleteAtOrBefore(timestampMillis: Long) = dao.deleteAtOrBefore(timestampMillis)

    suspend fun clearAll() = dao.clearAll()
}
