package com.example.data

import kotlinx.coroutines.flow.Flow

class GameRepository(private val gameSaveDao: GameSaveDao) {
    val allSaves: Flow<List<GameSave>> = gameSaveDao.getAllSaves()

    suspend fun getSaveById(id: Int): GameSave? {
        return gameSaveDao.getSaveById(id)
    }

    suspend fun insertSave(save: GameSave) {
        gameSaveDao.insertSave(save)
    }

    suspend fun deleteSaveById(id: Int) {
        gameSaveDao.deleteSaveById(id)
    }
}
