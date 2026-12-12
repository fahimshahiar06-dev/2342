package com.ringlight.studio.data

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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "moods")
data class MoodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val stepsJson: String,
    val loop: Boolean,
    val favorite: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "scripts")
data class ScriptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val code: String,
    val language: String,
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface MoodDao {
    @Query("SELECT * FROM moods ORDER BY favorite DESC, updatedAt DESC")
    fun observeAll(): Flow<List<MoodEntity>>

    @Query("SELECT * FROM moods WHERE id = :id")
    suspend fun get(id: Long): MoodEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MoodEntity): Long

    @Query("DELETE FROM moods WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ScriptDao {
    @Query("SELECT * FROM scripts ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ScriptEntity>>

    @Query("SELECT * FROM scripts WHERE id = :id")
    suspend fun get(id: Long): ScriptEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ScriptEntity): Long

    @Query("DELETE FROM scripts WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [MoodEntity::class, ScriptEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun moods(): MoodDao
    abstract fun scripts(): ScriptDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "ringlight.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
