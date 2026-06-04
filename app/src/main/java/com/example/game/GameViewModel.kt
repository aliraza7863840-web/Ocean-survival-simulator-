package com.example.game

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GameDatabase
import com.example.data.GameRepository
import com.example.data.GameSave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ScreenState {
    MAIN_MENU,
    PLAYING,
    SETTINGS,
    SLOT_SELECTOR,
    CRAFTING,
    INVENTORY,
    PAUSED,
    GAME_OVER
}

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val database = GameDatabase.getDatabase(application)
    private val repository = GameRepository(database.gameSaveDao())

    // Expose all game save slots to the view
    val gameSaves: StateFlow<List<GameSave>> = repository.allSaves
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Current screen orientation/navigation state
    private val _screenState = MutableStateFlow(ScreenState.MAIN_MENU)
    val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()

    // Game Engine state holder
    private val _engineFlow = MutableStateFlow(GameEngine())
    val engineFlow: StateFlow<GameEngine> = _engineFlow.asStateFlow()

    private var gameLoopJob: Job? = null
    var activeSaveSlot: Int = 1

    // Graphic quality settings (Low, Medium, High)
    private val _graphicsQuality = MutableStateFlow("High")
    val graphicsQuality: StateFlow<String> = _graphicsQuality.asStateFlow()

    // Sound effects volume toggler
    private val _soundEnabled = MutableStateFlow(true)
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    init {
        // Prepare initial engine copy
        _engineFlow.value = GameEngine()
    }

    // --- Main Game Cycle thread manager ---
    fun startGameLoop() {
        gameLoopJob?.cancel()
        
        // Revive vitals if coming from Game Over
        val currentEngine = _engineFlow.value
        if (currentEngine.health <= 0f) {
            val freshEngine = GameEngine()
            freshEngine.dayCount = currentEngine.dayCount
            _engineFlow.value = freshEngine
        }

        gameLoopJob = viewModelScope.launch(Dispatchers.Default) {
            var lastTime = System.currentTimeMillis()
            while (isActive) {
                if (_screenState.value == ScreenState.PLAYING) {
                    val now = System.currentTimeMillis()
                    val dt = ((now - lastTime) / 1000f).coerceIn(0.01f, 0.05f) // cap dt spikes
                    lastTime = now

                    // Run thread-safe update cycle
                    val updatedEngine = _engineFlow.value
                    updatedEngine.update(dt)

                    // Check Game Over triggers
                    if (updatedEngine.health <= 0f) {
                        launch(Dispatchers.Main) {
                            _screenState.value = ScreenState.GAME_OVER
                        }
                    }

                    // Force recomposition
                    _engineFlow.value = updatedEngine
                } else {
                    // Update timestamp even when paused to avoid drift spikes
                    lastTime = System.currentTimeMillis()
                }
                delay(16) // Solid ~60 FPS update interval
            }
        }
    }

    fun stopGameLoop() {
        gameLoopJob?.cancel()
        gameLoopJob = null
    }

    // --- Navigation Core Methods ---
    fun navigateTo(state: ScreenState) {
        _screenState.value = state
        if (state == ScreenState.PLAYING) {
            startGameLoop()
        } else if (state == ScreenState.MAIN_MENU || state == ScreenState.GAME_OVER) {
            stopGameLoop()
        }
    }

    // --- Mobile Joystick controller handlers ---
    fun updatePlayerInputs(joyX: Float, joyY: Float) {
        if (_screenState.value == ScreenState.PLAYING) {
            val current = _engineFlow.value
            current.movePlayer(joyX, joyY, 0.016f)
            _engineFlow.value = current
        }
    }

    fun triggerJump() {
        val current = _engineFlow.value
        current.jump()
        _engineFlow.value = current
    }

    fun triggerAttack() {
        val current = _engineFlow.value
        current.attackWithSpear()
        _engineFlow.value = current
    }

    fun triggerFish() {
        val current = _engineFlow.value
        current.fishWithRod()
        _engineFlow.value = current
    }

    fun triggerInteract() {
        val current = _engineFlow.value
        current.tryInteract()
        _engineFlow.value = current
    }

    fun triggerConsume(itemName: String) {
        val current = _engineFlow.value
        current.consumeItem(itemName)
        _engineFlow.value = current
    }

    fun triggerCraftBuy(recipe: String) {
        val current = _engineFlow.value
        current.craftItem(recipe)
        _engineFlow.value = current
    }

    // --- Settings controls ---
    fun setGraphicsQuality(quality: String) {
        _graphicsQuality.value = quality
    }

    fun toggleSounds(enabled: Boolean) {
        _soundEnabled.value = enabled
    }

    // --- Database Save and Load operations ---
    fun saveProgressToSlot(slotId: Int) {
        activeSaveSlot = slotId
        val save = _engineFlow.value.toSaveEntity(slotId)
        viewModelScope.launch(Dispatchers.IO) {
            repository.insertSave(save)
        }
        _engineFlow.value.playSoundCraft()
    }

    fun loadProgressFromSlot(slotId: Int) {
        activeSaveSlot = slotId
        viewModelScope.launch(Dispatchers.IO) {
            val save = repository.getSaveById(slotId)
            if (save != null) {
                // Return to main thread to populate engine
                launch(Dispatchers.Main) {
                    val loadedEngine = GameEngine()
                    loadedEngine.loadFromSaveEntity(save)
                    _engineFlow.value = loadedEngine
                    navigateTo(ScreenState.PLAYING)
                }
            } else {
                // No save slot found, start fresh
                launch(Dispatchers.Main) {
                    _engineFlow.value = GameEngine()
                    navigateTo(ScreenState.PLAYING)
                }
            }
        }
    }

    fun deleteSlot(slotId: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSaveById(slotId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopGameLoop()
    }
}
