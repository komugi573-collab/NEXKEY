package com.nexkey.keyboard.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update

@Entity(tableName = "clips")
data class ClipEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val body: String,
    val title: String,
    val folder: String,
    val favorite: Boolean,
    val pinned: Boolean,
    val created: Long,
    val deletedAt: Long
)

@Entity(tableName = "words")
data class WordEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val body: String)

@Entity(tableName = "themes")
data class ThemeEntity(@PrimaryKey val id: String, val json: String)

@Dao
interface NexDao {
    @Query("SELECT * FROM clips") suspend fun clips(): List<ClipEntity>
    @Insert suspend fun insertClip(clip: ClipEntity): Long
    @Update suspend fun updateClip(clip: ClipEntity)
    @Query("UPDATE clips SET deletedAt = :time WHERE id IN (:ids)") suspend fun setDeleted(ids: List<Long>, time: Long)
    @Query("DELETE FROM clips WHERE id IN (:ids)") suspend fun purge(ids: List<Long>)
    @Query("DELETE FROM clips") suspend fun clearClips()

    @Query("SELECT * FROM words") suspend fun words(): List<WordEntity>
    @Insert suspend fun insertWord(word: WordEntity)
    @Query("DELETE FROM words WHERE id = :id") suspend fun deleteWord(id: Long)
    @Query("DELETE FROM words") suspend fun clearWords()

    @Query("SELECT * FROM themes") suspend fun themes(): List<ThemeEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveTheme(theme: ThemeEntity)
    @Query("DELETE FROM themes WHERE id = :id") suspend fun deleteTheme(id: String)
    @Query("DELETE FROM themes") suspend fun clearThemes()
}

@Database(entities = [ClipEntity::class, WordEntity::class, ThemeEntity::class], version = 1, exportSchema = false)
abstract class NexDatabase : RoomDatabase() {
    abstract fun dao(): NexDao
}
