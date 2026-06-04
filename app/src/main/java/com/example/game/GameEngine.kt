package com.example.game

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log
import com.example.data.GameSave
import java.util.UUID
import kotlin.math.*
import kotlin.random.Random

enum class DebrisType {
    WOOD, ROPE_PRIMITIVE, METAL_CHUNK, WATER_BARREL, FISH_RAW, COCONUT
}

data class Debris(
    val id: String = UUID.randomUUID().toString(),
    val type: DebrisType,
    var position: Vector3,
    var size: Float = 1.0f,
    var rotation: Float = 0f
)

data class Island(
    val id: String,
    val name: String,
    val position: Vector3,
    val radius: Float,
    val colorHex: String,
    var hasMetal: Boolean = true,
    var metalCount: Int = 3
)

enum class SharkAIState {
    CIRCLING,   // Circles around the raft, occasionally stalking
    CHARGING,   // Running directly to attack the raft or player
    RETREATING, // Escaping after being hit or biting
    DEAD        // Slain, sinking, waiting for respawn
}

class GameEngine {

    // --- Sound Synthesis ---
    private val toneGen: ToneGenerator? by lazy {
        try { ToneGenerator(AudioManager.STREAM_MUSIC, 60) } catch (e: Exception) { null }
    }

    fun playBeep(toneType: Int, durationMs: Int) {
        try {
            toneGen?.startTone(toneType, durationMs)
        } catch (e: Exception) {
            Log.e("GameEngine", "Audio beep error", e)
        }
    }

    fun playSoundCollect() = playBeep(ToneGenerator.TONE_PROP_BEEP, 80)
    fun playSoundCraft() = playBeep(ToneGenerator.TONE_SUP_CONFIRM, 150)
    fun playSoundHit() = playBeep(ToneGenerator.TONE_PROP_NACK, 120)
    fun playSoundDamaged() = playBeep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 250)
    fun playSoundWarning() = playBeep(ToneGenerator.TONE_CDMA_PIP, 100)

    // --- Game States ---
    var playerPos = Vector3(0f, 0.5f, 0f)
    var playerRot = 0f // Angle player is facing in degrees
    var playerVerticalVelocity = 0f
    var isGrounded = true
    var isSwimming = false
    var actionMessage = ""
    var actionTimer = 0f

    // Survival core variables
    var health = 100f
    var hunger = 100f
    var thirst = 100f
    var energy = 100f
    var coins = 50
    var xp = 0
    var level = 1
    var dayCount = 1
    var dayProgress = 0.15f // 0 to 1 cycle. Starts at early morning
    var weatherState = 0 // 0 = Clear, 1 = Rain, 2 = Storm
    var weatherTimer = 120f // Change weather every 2 minutes

    // Raft System
    // A grid of (x, z) tiles.
    // Starts with a standard 2x2.
    val raftGrid = mutableSetOf<Pair<Int, Int>>().apply {
        add(Pair(0, 0))
        add(Pair(1, 0))
        add(Pair(0, 1))
        add(Pair(1, 1))
    }

    // Inventory System
    val inventory = mutableMapOf<String, Int>().apply {
        put("Wood", 8)
        put("Rope", 4)
        put("Metal Ores", 0)
        put("Raw Fish", 0)
        put("Clean Water", 2)
        put("Cooked Fish", 1)
        put("Coconut", 2)
    }

    // Unlocked crafting tools or equipment status
    var hasFishingRod = false
    var hasSpear = false
    var hasWaterPurifier = false
    var purifiedWaterStock = 0
    val storageBoxes = mutableListOf<Vector3>() // 3D local offset on raft

    // Entities lists
    val debrisList = mutableListOf<Debris>()
    val islands = mutableListOf<Island>()

    // Shark AI Variables
    var sharkPos = Vector3(0f, -0.2f, 25f)
    var sharkState = SharkAIState.CIRCLING
    var sharkHealth = 100f
    var sharkTargetGrid: Pair<Int, Int>? = null
    var sharkTimer = 10f // Duration of current shark sub-state
    var sharkAngle = 0f // Circling angle helper

    init {
        respawnDebris(initial = true)
        setupIslands()
    }

    private fun setupIslands() {
        islands.clear()
        // Spawn 3 distinct islands on the horizon at different distances
        islands.add(Island("island_tutorial", "Sandy Atoll", Vector3(15f, -0.2f, 80f), 12f, "#E6D5AC", metalCount = 3))
        islands.add(Island("island_volcano", "Volcanic Ridge", Vector3(-90f, -0.2f, -50f), 24f, "#544E45", metalCount = 8))
        islands.add(Island("island_treasure", "Smuggler's Reef", Vector3(100f, -0.2f, 160f), 16f, "#C8D9B4", metalCount = 5))
    }

    private fun respawnDebris(initial: Boolean = false) {
        val qty = if (initial) 15 else 5
        for (i in 0 until qty) {
            val type = DebrisType.values().random()
            // Spawn debris in front of the raft/player movement-wise
            // Or around the start raft
            val zOffset = if (initial) Random.nextFloat() * 60f - 20f else Random.nextFloat() * 40f + 40f
            val xOffset = Random.nextFloat() * 50f - 25f
            
            // Adjust height so items float on water surface (y = 0)
            debrisList.add(
                Debris(
                    type = type,
                    position = Vector3(
                        playerPos.x + xOffset,
                        -0.08f,
                        playerPos.z + zOffset
                    ),
                    size = Random.nextFloat() * 0.4f + 0.8f,
                    rotation = Random.nextFloat() * 360f
                )
            )
        }
    }

    private fun postMessage(msg: String) {
        actionMessage = msg
        actionTimer = 2.5f
    }

    // --- Main Physics/Logic Game Tick ---
    fun update(dt: Float) {
        // 1. Time Cycle
        dayProgress += dt * 0.0025f // Scale day progression speed
        if (dayProgress >= 1.0f) {
            dayProgress = 0f
            dayCount++
            postMessage("Day $dayCount - Survive!")
            xp += 15
            checkLevelUp()
        }

        // 2. Weather Engine
        weatherTimer -= dt
        if (weatherTimer <= 0) {
            weatherTimer = Random.nextFloat() * 100f + 120f // 2-3 mins
            weatherState = Random.nextInt(3) // 0 = Clear, 1 = Rain, 2 = Storm
            when (weatherState) {
                0 -> postMessage("The storm clears. The sea is calm.")
                1 -> postMessage("It begins to rain.")
                2 -> postMessage("A tropical STORM is brewing! Watch the shark!")
            }
        }

        // Action Message decay
        if (actionTimer > 0) {
            actionTimer -= dt
        }

        // 3. Survivor Vitals decay
        // Hunger & thirst decrease over time
        val hungerDecay = if (isSwimming) 0.6f else 0.3f
        val thirstDecay = if (isSwimming) 0.8f else 0.4f
        
        // Storm weather causes slightly faster energy drain
        val weatherMultiplier = if (weatherState == 2) 1.3f else 1.0f

        hunger = (hunger - hungerDecay * weatherMultiplier * dt).coerceIn(0f, 100f)
        thirst = (thirst - thirstDecay * weatherMultiplier * dt).coerceIn(0f, 100f)
        
        // Energy regenerates slightly when resting, drains when moving/scubadiving
        if (isSwimming) {
            energy = (energy - 1.2f * dt).coerceIn(0f, 100f)
        } else {
            energy = (energy + 0.4f * dt).coerceIn(0f, 100f)
        }

        // Health impact if starving or severely dehydrated
        if (hunger <= 0f || thirst <= 0f) {
            if (Random.nextFloat() < 0.15f * dt) {
                health = (health - 1f).coerceIn(0f, 100f)
                if (health <= 15f && health > 14f) {
                    postMessage("Low Health! Find Food/Water!")
                    playSoundWarning()
                }
            }
        }

        // 4. Floating Debris Drifting & Bounds checks
        // Debris floats gently with water currents (slow drift negative z direction relative to player raft)
        val driftSpeed = if (weatherState == 2) 1.5f else 0.5f // Faster drift in storm
        val iterator = debrisList.iterator()
        while (iterator.hasNext()) {
            val d = iterator.next()
            // Drift debris slightly
            d.position = d.position.copy(z = d.position.z - driftSpeed * dt)
            
            // If debris gets too far behind, recycle it
            if (d.position.z < playerPos.z - 40f) {
                iterator.remove()
            }
        }

        // Ensure we always have floating items in the ocean
        if (debrisList.size < 12) {
            respawnDebris(initial = false)
        }

        // 5. Ground checks and swim system
        isGrounded = checkPlayerOnSolidGround()
        
        // Gravity logic
        if (!isGrounded) {
            if (playerPos.y > -0.4f) { // If above sea level
                playerVerticalVelocity -= 9.8f * dt
                playerPos = playerPos.copy(y = playerPos.y + playerVerticalVelocity * dt)
            } else {
                // If fell into water, start swimming!
                playerPos = playerPos.copy(y = -0.4f)
                playerVerticalVelocity = 0f
                if (!isSwimming) {
                    isSwimming = true
                    postMessage("Swimming! Beware of Sharks!")
                    playSoundDamaged() // alarm tone
                }
            }
        } else {
            playerVerticalVelocity = 0f
            if (isSwimming) {
                isSwimming = false
                postMessage("Back on solid ground.")
            }
        }

        // Safe check for vertical bounds
        if (playerPos.y < -0.4f) {
            playerPos = playerPos.copy(y = -0.4f)
        }

        // 6. Shark AI Simulation Loop
        updateSharkState(dt)

        // 7. Auto Purifier processing (passive crafting)
        if (hasWaterPurifier) {
            if (purifiedWaterStock < 5) {
                // Purifies 1 water cup every 45 game updates
                if (Random.nextFloat() < 0.008f * dt) {
                    purifiedWaterStock++
                    postMessage("Water Purifier completed 1 cup of Clean Water!")
                    playSoundCollect()
                }
            }
        }
    }

    // Checking if player is standing on the raft or any island
    private fun checkPlayerOnSolidGround(): Boolean {
        // Check if on standard raft
        // Raft tiles are 1.8dp x 1.8dp in world coordinates centered around grid coordinates
        val tileSize = 2.0f
        val px = playerPos.x
        val pz = playerPos.z

        for (tile in raftGrid) {
            val tx = tile.first * tileSize
            val tz = tile.second * tileSize
            // Check bounding box + slight margin
            if (px >= tx - tileSize/2f && px <= tx + tileSize/2f &&
                pz >= tz - tileSize/2f && pz <= tz + tileSize/2f) {
                // Stand on top of raft (y = 0.4f)
                if (playerPos.y <= 0.45f) {
                    playerPos = playerPos.copy(y = 0.4f)
                    return true
                }
            }
        }

        // Check if on any Island
        for (isld in islands) {
            val dist = playerPos.distance2D(isld.position)
            if (dist <= isld.radius) {
                // Island center dome elevates height
                val rawElevation = (1f - (dist / isld.radius)) * 4.0f
                val elevatedY = max(-0.2f, rawElevation - 0.2f)
                if (playerPos.y <= elevatedY + 0.1f) {
                    playerPos = playerPos.copy(y = elevatedY)
                    return true
                }
            }
        }

        return false
    }

    // Implement Shark behaviors: CIRCLING, CHARGING, RETREATING, DEAD
    private fun updateSharkState(dt: Float) {
        sharkTimer -= dt
        
        // Speed multipliers based on weather and aggression
        val aggroSpeed = if (weatherState == 2) 4.5f else 3.0f

        when (sharkState) {
            SharkAIState.CIRCLING -> {
                sharkAngle += dt * 0.4f
                val circleRadius = 15f + sin(sharkAngle) * 5f
                val targetCircleX = playerPos.x + cos(sharkAngle) * circleRadius
                val targetCircleZ = playerPos.z + sin(sharkAngle) * circleRadius
                
                // Glide toward circle position
                val currentTarget = Vector3(targetCircleX, -0.2f, targetCircleZ)
                val dir = (currentTarget - sharkPos).normalized()
                sharkPos += dir * (aggroSpeed * 1.2f) * dt

                // Periodic attack checks
                if (sharkTimer <= 0f) {
                    sharkTimer = Random.nextFloat() * 10f + 15f
                    // Choose whether to attack raft or player directly
                    if (isSwimming) {
                        sharkState = SharkAIState.CHARGING
                        postMessage("The Shark has spotted you swimming! IT IS CHARGING!")
                        playSoundWarning()
                    } else if (raftGrid.isNotEmpty() && Random.nextFloat() < 0.7f) {
                        // Select a random raft tile to charge
                        sharkTargetGrid = raftGrid.random()
                        sharkState = SharkAIState.CHARGING
                        postMessage("A Shark is charging your raft! Use your spear!")
                        playSoundWarning()
                    }
                }
            }
            SharkAIState.CHARGING -> {
                // Move directly toward target
                val targetPos = if (isSwimming) {
                    playerPos.copy(y = -0.2f)
                } else {
                    val tile = sharkTargetGrid ?: Pair(0, 0)
                    Vector3(tile.first * 2.0f, -0.2f, tile.second * 2.0f)
                }

                val dir = (targetPos - sharkPos).normalized()
                sharkPos += dir * (aggroSpeed * 2.0f) * dt

                // Check collision with player/raft
                val dist = sharkPos.distance(targetPos)
                if (dist <= 1.8f) {
                    if (isSwimming) {
                        // Bite player directly!
                        health = (health - 25f).coerceAtLeast(0f)
                        postMessage("OUCH! The Shark bit you! -25 hp")
                        playSoundDamaged()
                        sharkState = SharkAIState.RETREATING
                        sharkTimer = 8f
                    } else {
                        // Bite raft! Remove tile if not defended
                        val tileToRemove = sharkTargetGrid
                        if (tileToRemove != null && raftGrid.contains(tileToRemove)) {
                            // If raft only has 1 tie left, don't completely break it to maintain core stability
                            if (raftGrid.size > 1) {
                                raftGrid.remove(tileToRemove)
                                postMessage("CRASH! The shark broke a piece of your raft!")
                            } else {
                                postMessage("CRASH! The main raft tile is damaged but held!")
                            }
                            playSoundDamaged()
                        }
                        sharkState = SharkAIState.RETREATING
                        sharkTimer = 7f
                    }
                }

                // Safety timeout
                if (sharkTimer <= -10f) {
                    sharkState = SharkAIState.RETREATING
                    sharkTimer = 5f
                }
            }
            SharkAIState.RETREATING -> {
                // Run far away from player
                val runDir = (sharkPos - playerPos).normalized()
                // If somehow on top, zero out
                val targetRetreat = playerPos + runDir * 35f
                val dir = (targetRetreat - sharkPos).normalized()
                
                sharkPos += dir * (aggroSpeed * 2.2f) * dt

                if (sharkPos.distance(playerPos) >= 30f || sharkTimer <= 0f) {
                    sharkState = SharkAIState.CIRCLING
                    sharkTimer = Random.nextFloat() * 15f + 10f
                    sharkTargetGrid = null
                }
            }
            SharkAIState.DEAD -> {
                // Sink slowly
                sharkPos = sharkPos.copy(y = sharkPos.y - 0.5f * dt)
                if (sharkTimer <= 0f) {
                    // Respawn
                    sharkHealth = 100f
                    sharkState = SharkAIState.CIRCLING
                    sharkTimer = 15f
                    // Choose random starting offset
                    val rollAngle = Random.nextFloat() * 360f
                    sharkPos = Vector3(
                        playerPos.x + cos(rollAngle) * 35f,
                        -0.2f,
                        playerPos.z + sin(rollAngle) * 35f
                    )
                    postMessage("A new shark enters the waters.")
                }
            }
        }
    }

    // --- Actions Triggered by Buttons ---

    fun movePlayer(joyX: Float, joyY: Float, dt: Float) {
        if (joyX == 0f && joyY == 0f) return

        // Speed modified by swimming
        val speed = if (isSwimming) 3.5f else 6.5f
        
        // Project movement vectors relative to camera viewpoint
        // For simplicity, movement is aligned to standard world space coordinates
        // adjusted by player Rot
        val rad = Math.toRadians(playerRot.toDouble())
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()

        // Local forward & right vectors
        val forwardX = -sinR
        val forwardZ = cosR
        val rightX = cosR
        val rightZ = sinR

        val moveX = rightX * joyX + forwardX * joyY
        val moveZ = rightZ * joyX + forwardZ * joyY

        playerPos += Vector3(moveX, 0f, moveZ) * speed * dt

        // Dynamic player heading
        val headingAngle = Math.toDegrees(atan2(-moveX.toDouble(), moveZ.toDouble())).toFloat()
        playerRot = headingAngle
    }

    fun jump() {
        if (isGrounded && !isSwimming && playerVerticalVelocity == 0f) {
            playerVerticalVelocity = 5.2f
            playerPos = playerPos.copy(y = playerPos.y + 0.1f)
            isGrounded = false
            playSoundCollect()
        }
    }

    fun attackWithSpear() {
        if (!hasSpear) {
            postMessage("Needs Spear to attack!")
            return
        }

        playSoundHit()
        
        // Attack range check for shark
        val hitDistance = 4.5f
        val distToShark = playerPos.distance(sharkPos)
        
        if (distToShark <= hitDistance && sharkState != SharkAIState.DEAD) {
            // Inflict spear damage!
            sharkHealth -= 25f
            xp += 10
            coins += 5
            checkLevelUp()
            
            if (sharkHealth <= 0) {
                sharkState = SharkAIState.DEAD
                sharkTimer = 45f // wait 45s to respawn
                xp += 60
                coins += 35
                addItemToInventory("Cooked Fish", 2) // Bonus shark meat of sorts
                addItemToInventory("Wood", 4) // floating wood bits from shark teeth?
                postMessage("SHARK SLAIN! +60 XP, +35 Coins!")
            } else {
                sharkState = SharkAIState.RETREATING
                sharkTimer = 6f
                postMessage("Direct hit on Shark! -25 hp, it is fleeing.")
            }
            playSoundCraft()
        } else {
            // Check if standing near rare metal ores on island
            var hitOre = false
            for (isld in islands) {
                val dist = playerPos.distance2D(isld.position)
                if (dist <= isld.radius + 1.5f && isld.hasMetal) {
                    isld.metalCount--
                    if (isld.metalCount <= 0) {
                        isld.hasMetal = false
                    }
                    addItemToInventory("Metal Ores", 1)
                    xp += 5
                    postMessage("Mined Metal Ore from island!")
                    hitOre = true
                    playSoundCollect()
                    break
                }
            }
            
            if (!hitOre) {
                postMessage("Swung Spear in air...")
            }
        }
    }

    fun fishWithRod() {
        if (!hasFishingRod) {
            postMessage("Needs Fishing Rod!")
            return
        }

        playSoundCollect()
        postMessage("Fishing line cast...")

        // Simple fishing success check
        if (Random.nextFloat() < 0.5f) {
            addItemToInventory("Raw Fish", 1)
            xp += 8
            coins += 3
            checkLevelUp()
            postMessage("Caught a Raw Fish! +8 XP")
            playSoundCraft()
        } else {
            postMessage("Nothing bit...")
        }
    }

    fun tryInteract() {
        // Collect nearby debris
        val grabRadius = 4.5f
        val closestDebris = debrisList.find { playerPos.distance(it.position) <= grabRadius }
        
        if (closestDebris != null) {
            debrisList.remove(closestDebris)
            playSoundCollect()
            
            when (closestDebris.type) {
                DebrisType.WOOD -> {
                    addItemToInventory("Wood", 1)
                    xp += 1
                    postMessage("+1 Wood collected.")
                }
                DebrisType.ROPE_PRIMITIVE -> {
                    addItemToInventory("Rope", 1)
                    xp += 1
                    postMessage("+1 Rope collected.")
                }
                DebrisType.METAL_CHUNK -> {
                    addItemToInventory("Metal Ores", 1)
                    xp += 2
                    postMessage("+1 Metal Ore collected.")
                }
                DebrisType.WATER_BARREL -> {
                    // Refills Purifier stock directly or gives Purifier fuel
                    addItemToInventory("Wood", 1)
                    addItemToInventory("Rope", 1)
                    postMessage("Smashed salvage barrel! +1 Wood +1 Rope.")
                }
                DebrisType.FISH_RAW -> {
                    addItemToInventory("Raw Fish", 1)
                    xp += 2
                    postMessage("+1 Fish harvested!")
                }
                DebrisType.COCONUT -> {
                    addItemToInventory("Coconut", 1)
                    postMessage("+1 Sweet Coconut collected.")
                }
            }
            return
        }

        // Tap Purifier to gather passive water
        if (hasWaterPurifier && purifiedWaterStock > 0) {
            purifiedWaterStock--
            addItemToInventory("Clean Water", 1)
            postMessage("Claimed 1 Clean Water from Purifier.")
            playSoundCollect()
            return
        }

        // Search island for coconuts automatically
        for (isld in islands) {
            if (playerPos.distance2D(isld.position) < isld.radius) {
                if (Random.nextFloat() < 0.4f) {
                    addItemToInventory("Coconut", 1)
                    postMessage("Found a Coconut on the beach!")
                    playSoundCollect()
                } else {
                    postMessage("Searched the shore but found nothing.")
                }
                return
            }
        }

        postMessage("Nothing nearby to interact with.")
    }

    private fun addItemToInventory(name: String, amt: Int) {
        val current = inventory[name] ?: 0
        inventory[name] = current + amt
    }

    fun consumeItem(name: String) {
        val count = inventory[name] ?: 0
        if (count <= 0) {
            postMessage("Don't have $name")
            return
        }
        
        when (name) {
            "Clean Water" -> {
                thirst = (thirst + 45f).coerceAtMost(100f)
                inventory[name] = count - 1
                postMessage("Gulp... Refreshed thirst! +45")
                playSoundCollect()
            }
            "Cooked Fish" -> {
                hunger = (hunger + 50f).coerceAtMost(100f)
                health = (health + 10f).coerceAtMost(100f)
                inventory[name] = count - 1
                postMessage("Yum... Cooked fish eaten! +50 Hunger")
                playSoundCollect()
            }
            "Coconut" -> {
                hunger = (hunger + 15f).coerceAtMost(100f)
                thirst = (thirst + 15f).coerceAtMost(100f)
                inventory[name] = count - 1
                postMessage("Cracked Coconut! +15 Hunger/Thirst")
                playSoundCollect()
            }
            "Raw Fish" -> {
                // Uncooked fish gives minor hunger but drops health or thirst
                hunger = (hunger + 15f).coerceAtMost(100f)
                health = (health - 10f).coerceAtLeast(0f)
                inventory[name] = count - 1
                postMessage("Ate raw fish! Tastes bad. -10 Health")
                playSoundDamaged()
            }
            else -> {
                postMessage("Cannot consume $name")
            }
        }
    }

    // --- Crafting Logic ---

    fun canCraftItem(recipe: String): Boolean {
        return when (recipe) {
            "Fishing Rod" -> (inventory["Wood"] ?: 0) >= 4 && (inventory["Rope"] ?: 0) >= 2 && !hasFishingRod
            "Spear" -> (inventory["Wood"] ?: 0) >= 3 && (inventory["Rope"] ?: 0) >= 1 && (inventory["Metal Ores"] ?: 0) >= 1 && !hasSpear
            "Water Purifier" -> (inventory["Wood"] ?: 0) >= 4 && (inventory["Rope"] ?: 0) >= 2 && (inventory["Metal Ores"] ?: 0) >= 1 && !hasWaterPurifier
            "Cook Fish" -> (inventory["Raw Fish"] ?: 0) >= 1 && (inventory["Wood"] ?: 0) >= 1
            "Craft Rope" -> (inventory["Wood"] ?: 0) >= 2 // salvage wood fiber
            "Expand Raft" -> (inventory["Wood"] ?: 0) >= 3 && (inventory["Rope"] ?: 0) >= 1
            else -> false
        }
    }

    fun craftItem(recipe: String) {
        if (!canCraftItem(recipe)) {
            postMessage("Insufficient materials or already owned!")
            return
        }

        when (recipe) {
            "Fishing Rod" -> {
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 4
                inventory["Rope"] = (inventory["Rope"] ?: 0) - 2
                hasFishingRod = true
                postMessage("Fishing Rod crafted! Go search for fish.")
                xp += 25
            }
            "Spear" -> {
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 3
                inventory["Rope"] = (inventory["Rope"] ?: 0) - 1
                inventory["Metal Ores"] = (inventory["Metal Ores"] ?: 0) - 1
                hasSpear = true
                postMessage("Spear crafted! Stand ground against Sharks!")
                xp += 30
            }
            "Water Purifier" -> {
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 4
                inventory["Rope"] = (inventory["Rope"] ?: 0) - 2
                inventory["Metal Ores"] = (inventory["Metal Ores"] ?: 0) - 1
                hasWaterPurifier = true
                postMessage("Water Purifier placed on raft! Generating water.")
                xp += 40
            }
            "Cook Fish" -> {
                inventory["Raw Fish"] = (inventory["Raw Fish"] ?: 0) - 1
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 1
                addItemToInventory("Cooked Fish", 1)
                postMessage("Cooked 1 Raw Fish into juicy Cooked Fish.")
                xp += 10
            }
            "Craft Rope" -> {
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 2
                addItemToInventory("Rope", 1)
                postMessage("Salvaged wood fibers into a Rope.")
                xp += 5
            }
            "Expand Raft" -> {
                inventory["Wood"] = (inventory["Wood"] ?: 0) - 3
                inventory["Rope"] = (inventory["Rope"] ?: 0) - 1
                
                // Add raft tile bordering the edge
                val nextTile = findNextRaftTile()
                raftGrid.add(nextTile)
                postMessage("Raft expanded to size ${raftGrid.size}!")
                xp += 20
                coins += 10
            }
        }
        
        playSoundCraft()
        checkLevelUp()
    }

    private fun findNextRaftTile(): Pair<Int, Int> {
        // Expand outward spiraling or bordering existing tiles
        var maxDist = 0
        var bestPair = Pair(2, 0)
        
        // Find empty adjacent cells adjacent to current grid
        val directions = listOf(Pair(1, 0), Pair(-1, 0), Pair(0, 1), Pair(0, -1))
        for (tile in raftGrid) {
            for (dir in directions) {
                val candidate = Pair(tile.first + dir.first, tile.second + dir.second)
                if (!raftGrid.contains(candidate)) {
                    // Score candidates close to 0,0 to preserve concentric shape
                    val dist = candidate.first * candidate.first + candidate.second * candidate.second
                    if (dist < 16) {
                        return candidate
                    }
                    bestPair = candidate
                }
            }
        }
        return bestPair
    }

    private fun checkLevelUp() {
        val requiredXp = level * 100
        if (xp >= requiredXp) {
            xp -= requiredXp
            level++
            coins += 50
            postMessage("LEVEL UP! Reached Level $level! +50 G")
            playSoundCraft()
        }
    }

    // --- Save & Load Game Mapper ---

    fun toSaveEntity(slotId: Int): GameSave {
        // Stringify raft grid: "0,0;1,0;..."
        val raftStr = raftGrid.joinToString(";") { "${it.first},${it.second}" }
        
        // Stringify inventory maps: "Wood,5;Rope,4;..."
        val invStr = inventory.entries.joinToString(";") { "${it.key},${it.value}" }

        return GameSave(
            id = slotId,
            saveName = "Survival - Day $dayCount (Slot $slotId)",
            timestamp = System.currentTimeMillis(),
            playerX = playerPos.x,
            playerY = playerPos.y,
            playerZ = playerPos.z,
            health = health,
            hunger = hunger,
            thirst = thirst,
            energy = energy,
            coins = coins,
            xp = xp,
            raftWidth = raftGrid.size,
            raftLength = if (hasSpear) 1 else 0, // Abuse field as "hasSpear"
            raftGridString = raftStr,
            inventoryString = invStr,
            dayCount = dayCount,
            dayProgress = dayProgress,
            weatherState = weatherState
        )
    }

    fun loadFromSaveEntity(save: GameSave) {
        playerPos = Vector3(save.playerX, save.playerY, save.playerZ)
        health = save.health
        hunger = save.hunger
        thirst = save.thirst
        energy = save.energy
        coins = save.coins
        xp = save.xp
        dayCount = save.dayCount
        dayProgress = save.dayProgress
        weatherState = save.weatherState
        
        // Restore raft
        raftGrid.clear()
        if (save.raftGridString.isNotEmpty()) {
            val parts = save.raftGridString.split(";")
            for (p in parts) {
                val coords = p.split(",")
                if (coords.size == 2) {
                    val x = coords[0].toIntOrNull() ?: 0
                    val z = coords[1].toIntOrNull() ?: 0
                    raftGrid.add(Pair(x, z))
                }
            }
        } else {
            raftGrid.add(Pair(0, 0))
        }

        // Restore tools
        hasSpear = save.raftLength == 1
        hasFishingRod = save.raftWidth > 4 // crude indicator
        
        // Restore inventory
        inventory.clear()
        if (save.inventoryString.isNotEmpty()) {
            val parts = save.inventoryString.split(";")
            for (p in parts) {
                val entry = p.split(",")
                if (entry.size == 2) {
                    val count = entry[1].toIntOrNull() ?: 0
                    inventory[entry[0]] = count
                }
            }
        }
        
        // Re-setup elements relative to loaded position
        debrisList.clear()
        respawnDebris(initial = true)
        
        postMessage("Game slot loaded successfully!")
    }
}
