package com.example.frameline.data

import android.content.Context
import android.net.Uri
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

@Entity(tableName = "recordings")
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val displayName: String,
    val createdAt: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
)

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun get(id: Long): RecordingEntity?

    @Insert
    suspend fun insert(entity: RecordingEntity): Long

    @Delete
    suspend fun delete(entity: RecordingEntity)
}

@Database(entities = [RecordingEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recordingDao(): RecordingDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "frameline.db")
                .build().also { instance = it }
        }
    }
}

class RecordingRepository(private val context: Context, private val dao: RecordingDao) {
    val recordings: Flow<List<RecordingEntity>> = dao.observeAll()

    suspend fun get(id: Long) = dao.get(id)
    suspend fun add(entity: RecordingEntity) = dao.insert(entity)

    /** Deletes the DB row and the MediaStore file this app created. Returns true if a row existed. */
    suspend fun delete(id: Long): Boolean = withContext(Dispatchers.IO) {
        val entity = dao.get(id) ?: return@withContext false
        try {
            context.contentResolver.delete(Uri.parse(entity.uri), null, null)
        } catch (_: Exception) {
            // File may already be gone or no longer owned by us; still drop the row.
        }
        dao.delete(entity)
        true
    }
}
