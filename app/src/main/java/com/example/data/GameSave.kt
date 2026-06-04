package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "game_saves")
data class GameSave(
    @PrimaryKey val id: Int, // Slot 1, 2, 3
    val saveName: String,
    val timestamp: Long,
    val playerX: Float,
    val playerY: Float,
    val playerZ: Float,
    val health: Float,
    val hunger: Float,
    val thirst: Float,
    val energy: Float,
    val coins: Int,
    val xp: Int,
    val raftWidth: Int,
    val raftLength: Int,
    val raftGridString: String, // format "x,z;x,z;..."
    val inventoryString: String, // format "itemName,count;itemName,count;..."
    val dayCount: Int,
    val dayProgress: Float,
    val weatherState: Int // 0=Clear, 1=Rain, 2=Storm
)

@Dao
interface GameSaveDao {
    @Query("SELECT * FROM game_saves ORDER BY id ASC")
    fun getAllSaves(): Flow<List<GameSave>>

    @Query("SELECT * FROM game_saves WHERE id = :id LIMIT 1")
    suspend fun getSaveById(id: Int): GameSave?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSave(save: GameSave)

    @Query("DELETE FROM game_saves WHERE id = :id")
    suspend fun deleteSaveById(id: Int)
}
