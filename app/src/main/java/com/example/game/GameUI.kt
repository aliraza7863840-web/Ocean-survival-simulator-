package com.example.game

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.GameSave
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun GameUI(
    viewModel: GameViewModel,
    modifier: Modifier = Modifier
) {
    val screenState by viewModel.screenState.collectAsState()
    val engine by viewModel.engineFlow.collectAsState()
    val savesList by viewModel.gameSaves.collectAsState()

    Box(modifier = modifier.fillMaxSize()) {
        // Render 3D environment behind any HUD overlay if playing or in menus
        if (screenState != ScreenState.MAIN_MENU && screenState != ScreenState.SETTINGS && screenState != ScreenState.SLOT_SELECTOR) {
            GameRenderer(engine = engine)
        }

        // --- Layout Switching States ---
        when (screenState) {
            ScreenState.MAIN_MENU -> {
                MainMenuScreen(
                    onNewGame = {
                        viewModel.loadProgressFromSlot(1) // Slot 1 default fresh
                    },
                    onSelectSave = {
                        viewModel.navigateTo(ScreenState.SLOT_SELECTOR)
                    },
                    onSettings = {
                        viewModel.navigateTo(ScreenState.SETTINGS)
                    }
                )
            }
            ScreenState.SETTINGS -> {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { viewModel.navigateTo(ScreenState.MAIN_MENU) }
                )
            }
            ScreenState.SLOT_SELECTOR -> {
                SlotSelectorScreen(
                    saves = savesList,
                    onSelectSlot = { slot ->
                        viewModel.loadProgressFromSlot(slot)
                    },
                    onDeleteSlot = { slot ->
                        viewModel.deleteSlot(slot)
                    },
                    onBack = {
                        viewModel.navigateTo(ScreenState.MAIN_MENU)
                    }
                )
            }
            ScreenState.PLAYING -> {
                GamePlayHUD(
                    engine = engine,
                    viewModel = viewModel,
                    onOpenCrafting = { viewModel.navigateTo(ScreenState.CRAFTING) },
                    onOpenInventory = { viewModel.navigateTo(ScreenState.INVENTORY) },
                    onPause = { viewModel.navigateTo(ScreenState.PAUSED) }
                )
            }
            ScreenState.CRAFTING -> {
                GamePlayHUD(
                    engine = engine,
                    viewModel = viewModel,
                    onOpenCrafting = {},
                    onOpenInventory = {},
                    onPause = {}
                )
                CraftingDialog(
                    engine = engine,
                    onCraft = { recipe -> viewModel.triggerCraftBuy(recipe) },
                    onDismiss = { viewModel.navigateTo(ScreenState.PLAYING) }
                )
            }
            ScreenState.INVENTORY -> {
                GamePlayHUD(
                    engine = engine,
                    viewModel = viewModel,
                    onOpenCrafting = {},
                    onOpenInventory = {},
                    onPause = {}
                )
                InventoryDialog(
                    engine = engine,
                    onUseItem = { item -> viewModel.triggerConsume(item) },
                    onDismiss = { viewModel.navigateTo(ScreenState.PLAYING) }
                )
            }
            ScreenState.PAUSED -> {
                PauseMenuOverlay(
                    activeSlot = viewModel.activeSaveSlot,
                    onSave = { slot ->
                        viewModel.saveProgressToSlot(slot)
                    },
                    onResume = {
                        viewModel.navigateTo(ScreenState.PLAYING)
                    },
                    onQuit = {
                        viewModel.navigateTo(ScreenState.MAIN_MENU)
                    }
                )
            }
            ScreenState.GAME_OVER -> {
                GameOverOverlay(
                    engine = engine,
                    onRespawn = {
                        viewModel.loadProgressFromSlot(viewModel.activeSaveSlot)
                    },
                    onQuit = {
                        viewModel.navigateTo(ScreenState.MAIN_MENU)
                    }
                )
            }
        }
    }
}

// --- SCREEN: MAIN MENU ---
@Composable
fun MainMenuScreen(
    onNewGame: () -> Unit,
    onSelectSave: () -> Unit,
    onSettings: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to ComposeColor(0xFF7DD3FC), // sky-300
                        0.38f to ComposeColor(0xFFF0F9FF), // sky-50 (horizon)
                        0.40f to ComposeColor(0xFF22D3EE), // cyan-400
                        0.70f to ComposeColor(0xFF3B82F6), // blue-500
                        1.0f to ComposeColor(0xFF1D4ED8)  // blue-700
                    )
                )
            )
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .clip(RoundedCornerShape(32.dp))
                .background(ComposeColor.White.copy(alpha = 0.2f))
                .border(width = 1.5.dp, color = ComposeColor.White.copy(alpha = 0.35f), shape = RoundedCornerShape(32.dp))
                .padding(vertical = 36.dp, horizontal = 24.dp)
        ) {
            // High contrast game logo icon with rounded-2xl (M3 inspired style)
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(ComposeColor(0xFF2563EB)) // Custom geometric deep/vibrant blue bg
                    .border(width = 2.dp, color = ComposeColor.White.copy(alpha = 0.5f), shape = RoundedCornerShape(24.dp))
                    .shadow(12.dp, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsBoat,
                    contentDescription = "Raft Logo",
                    tint = ComposeColor.White,
                    modifier = Modifier.size(52.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "OCEAN SURVIVAL 3D",
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                color = ComposeColor(0xFF0F172A), // Slate-900 high contrast dark
                textAlign = TextAlign.Center,
                lineHeight = 34.sp
            )

            Text(
                text = "Raft Crafting Simulator",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = ComposeColor(0xFF1D4ED8), // Deep blue-700 subtitle
                modifier = Modifier.padding(top = 4.dp, bottom = 32.dp)
            )

            Button(
                onClick = onNewGame,
                colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFF0284C7)), // sky-600 / cyan equivalent
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("new_game_btn")
                    .shadow(4.dp, RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, ComposeColor.White.copy(alpha = 0.3f))
            ) {
                Text(
                    text = "RUN NEW GAME",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = ComposeColor.White
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onSelectSave,
                colors = ButtonDefaults.buttonColors(containerColor = ComposeColor.White.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("load_game_btn")
                    .border(1.dp, ComposeColor.White.copy(alpha = 0.6f), RoundedCornerShape(24.dp)),
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(
                    text = "SAVE SLOTS",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    color = ComposeColor(0xFF1E293B)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onSettings,
                colors = ButtonDefaults.buttonColors(containerColor = ComposeColor.Transparent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings Icon",
                    tint = ComposeColor(0xFF1E293B).copy(alpha = 0.8f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "SETTINGS",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = ComposeColor(0xFF1E293B).copy(alpha = 0.8f)
                )
            }
        }
    }
}

// --- SCREEN: SETTINGS ---
@Composable
fun SettingsScreen(
    viewModel: GameViewModel,
    onBack: () -> Unit
) {
    val graphics by viewModel.graphicsQuality.collectAsState()
    val sounds by viewModel.soundEnabled.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFF102027))
            .padding(24.dp)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 32.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = ComposeColor.White)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text("GAME SETTINGS", fontSize = 24.sp, fontWeight = FontWeight.Black, color = ComposeColor.White)
            }

            Text("GRAPHICS QUALITY", fontSize = 14.sp, color = ComposeColor(0xFF80DEEA), fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf("Low", "Medium", "High").forEach { q ->
                    val isSel = graphics == q
                    Button(
                        onClick = { viewModel.setGraphicsQuality(q) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSel) ComposeColor(0xFF00ACC1) else ComposeColor(0xFF37474F)
                        ),
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    ) {
                        Text(q, color = if (isSel) ComposeColor.White else ComposeColor.White.copy(alpha = 0.6f))
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            Text("AUDIO SETTINGS", fontSize = 14.sp, color = ComposeColor(0xFF80DEEA), fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ComposeColor(0xFF37474F), RoundedCornerShape(12.dp))
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (sounds) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                        contentDescription = "Volume icon",
                        tint = ComposeColor.White
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text("System Tones & Synth beeps", color = ComposeColor.White)
                }
                Switch(
                    checked = sounds,
                    onCheckedChange = { viewModel.toggleSounds(it) },
                    colors = SwitchDefaults.colors(checkedThumbColor = ComposeColor(0xFF00ACC1))
                )
            }
        }
    }
}

// --- SCREEN: SLOT SELECTOR ---
@Composable
fun SlotSelectorScreen(
    saves: List<GameSave>,
    onSelectSlot: (Int) -> Unit,
    onDeleteSlot: (Int) -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor(0xFF0D1017))
            .padding(24.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 24.dp)) {
                IconButton(onClick = onBack) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Back", tint = ComposeColor.White)
                }
                Spacer(modifier = Modifier.width(16.dp))
                Text("CHOOSE SLOTS", fontSize = 24.sp, fontWeight = FontWeight.Black, color = ComposeColor.White)
            }

            for (slotId in 1..3) {
                val save = saves.find { it.id == slotId }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(ComposeColor(0xFF1E2638))
                        .border(
                            1.dp,
                            if (save != null) ComposeColor(0xFF00ACC1) else ComposeColor.White.copy(alpha = 0.15f),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable { onSelectSlot(slotId) }
                        .padding(20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Slot $slotId",
                                fontWeight = FontWeight.Bold,
                                color = ComposeColor(0xFF80DEEA),
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            if (save != null) {
                                Text(
                                    text = save.saveName,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black,
                                    color = ComposeColor.White
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(save.timestamp))
                                Text(
                                    text = "$dateStr • ${save.coins} Coins",
                                    fontSize = 12.sp,
                                    color = ComposeColor.White.copy(alpha = 0.5f)
                                )
                            } else {
                                Text(
                                    text = "EMPTY SLOT",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = ComposeColor.White.copy(alpha = 0.4f)
                                )
                                Text(
                                    text = "Start a fresh new ocean journey.",
                                    fontSize = 12.sp,
                                    color = ComposeColor.White.copy(alpha = 0.3f)
                                )
                            }
                        }

                        if (save != null) {
                            IconButton(
                                onClick = { onDeleteSlot(slotId) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete Save",
                                    tint = ComposeColor.Red.copy(alpha = 0.8f)
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.AddCircle,
                                contentDescription = "New Game icon",
                                tint = ComposeColor(0xFF00ACC1)
                            )
                        }
                    }
                }
            }
        }
    }
}

// --- HUD: SURVIVAL OVERLAYS ---
@Composable
fun GamePlayHUD(
    engine: GameEngine,
    viewModel: GameViewModel,
    onOpenCrafting: () -> Unit,
    onOpenInventory: () -> Unit,
    onPause: () -> Unit
) {
    var rawJoyX by remember { mutableStateOf(0f) }
    var rawJoyY by remember { mutableStateOf(0f) }

    // Pipe inputs continuously down to the ViewModel
    LaunchedEffect(rawJoyX, rawJoyY) {
        if (rawJoyX != 0f || rawJoyY != 0f) {
            viewModel.updatePlayerInputs(rawJoyX, rawJoyY)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // --- A. TOP Vitals Indicators (Geometric Balance, glassmorphism columns) ---
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 48.dp, start = 16.dp)
        ) {
            VitalBar(label = "Health", icon = Icons.Default.Favorite, value = engine.health, maxColor = ComposeColor(0xFFEF4444)) // red-500
            VitalBar(label = "Hunger", icon = Icons.Default.Restaurant, value = engine.hunger, maxColor = ComposeColor(0xFFF59E0B)) // orange-500
            VitalBar(label = "Thirst", icon = Icons.Default.LocalDrink, value = engine.thirst, maxColor = ComposeColor(0xFF3B82F6)) // blue-500
            VitalBar(label = "Energy", icon = Icons.Default.Bolt, value = engine.energy, maxColor = ComposeColor(0xFFEAB308)) // yellow-500
        }

        // --- B. TOP RIGHT Context Info (Day cycle, gold status cards) ---
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 48.dp, end = 16.dp),
            horizontalAlignment = Alignment.End
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(ComposeColor.White.copy(alpha = 0.8f)) // bg-white/80
                    .border(width = 1.dp, color = ComposeColor.White.copy(alpha = 0.4f), shape = RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WbSunny,
                            contentDescription = "Day status",
                            tint = ComposeColor(0xFFF59E0B)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "DAY ${engine.dayCount}",
                            color = ComposeColor(0xFF0F172A),
                            fontWeight = FontWeight.Black,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "${engine.coins} GOLD",
                        color = ComposeColor(0xFFB45309),
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "LVL ${engine.level} (${engine.xp} XP)",
                        color = ComposeColor(0xFF0284C7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Action overlay Buttons row (Gear/Settings Button matching HTML w-11 h-11 border-white/40)
            Row {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ComposeColor.White.copy(alpha = 0.8f))
                        .border(1.dp, ComposeColor.White.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .clickable { onPause() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings Menu",
                        tint = ComposeColor(0xFF0F172A),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // --- C. Animated Flash messaging (Shark bite alarms!) ---
        if (engine.actionMessage.isNotEmpty() && engine.actionTimer > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 180.dp)
                    .background(ComposeColor.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = engine.actionMessage,
                    color = if (engine.actionMessage.contains("SHARK") || engine.actionMessage.contains("Low")) ComposeColor.Red else ComposeColor.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        // --- D. BOTTOM CONTROLS ---
        // Left Analog Joystick
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = 80.dp, start = 24.dp)
        ) {
            OnScreenJoystick(
                onMove = { x, y ->
                    rawJoyX = x
                    rawJoyY = y
                }
            )
        }

        // Right Action Cluster (Tactile Glass Buttons: Blue "JUMP", Red "ATTACK/SWORD", Green "INTERACT")
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 80.dp, end = 24.dp),
            horizontalAlignment = Alignment.End
        ) {
            // Weapon Tool triggers
            if (engine.hasSpear) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(ComposeColor(0xFFDC2626).copy(alpha = 0.6f)) // red-600/60
                        .border(2.dp, ComposeColor.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { viewModel.triggerAttack() }
                        .testTag("spear_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.FlashOn, 
                        contentDescription = "Attack Spear", 
                        tint = ComposeColor.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            } else if (engine.hasFishingRod) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(ComposeColor(0xFF2563EB).copy(alpha = 0.6f)) // blue-600/60
                        .border(2.dp, ComposeColor.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { viewModel.triggerFish() }
                        .testTag("fish_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Anchor, 
                        contentDescription = "Cast Line", 
                        tint = ComposeColor.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Interact / Hand custom grab button: bg-green-600/70 backdrop-blur rounded-3xl
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(ComposeColor(0xFF16A34A).copy(alpha = 0.7f)) // green-600/70
                        .border(2.dp, ComposeColor.White.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                        .clickable { viewModel.triggerInteract() }
                        .testTag("interact_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Handshake, 
                        contentDescription = "Interact Grab", 
                        tint = ComposeColor.White,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                // Jump button: Blue capsule bubble
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(ComposeColor(0xFF2563EB).copy(alpha = 0.6f)) // blue-600/60
                        .border(2.dp, ComposeColor.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { viewModel.triggerJump() }
                        .testTag("jump_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "JUMP",
                        color = ComposeColor.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black
                    )
                }
            }
        }

        // --- E. CENTERED BOTTOM TOOLBELT DOCK (5 geometric slot tiles) ---
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
                .widthIn(max = 280.dp)
                .fillMaxWidth(0.85f)
                .clip(RoundedCornerShape(20.dp))
                .background(ComposeColor(0xFF0F172A).copy(alpha = 0.40f)) // bg-slate-900/40
                .border(1.dp, ComposeColor.White.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
                .padding(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Slot 1: Fishing Rod action tool indicator 🎣
                ToolbeltSlot(
                    icon = "🎣",
                    isActive = engine.hasFishingRod,
                    activeBg = ComposeColor(0xFF0EA5E9).copy(alpha = 0.4f),
                    activeBorder = ComposeColor(0xFF38BDF8).copy(alpha = 0.5f),
                    onClick = {
                        if (engine.hasFishingRod) {
                            viewModel.triggerFish()
                        } else {
                            onOpenCrafting()
                        }
                    }
                )

                // Slot 2: Spear weapon tool indicator 🔱
                ToolbeltSlot(
                    icon = "🔱",
                    isActive = engine.hasSpear,
                    activeBg = ComposeColor(0xFFEF4444).copy(alpha = 0.4f),
                    activeBorder = ComposeColor(0xFFF87171).copy(alpha = 0.5f),
                    onClick = {
                        if (engine.hasSpear) {
                            viewModel.triggerAttack()
                        } else {
                            onOpenCrafting()
                        }
                    }
                )

                // Slot 3: Crafting hammer / blueprints 🪓
                ToolbeltSlot(
                    icon = "🪓",
                    isActive = true,
                    onClick = { onOpenCrafting() }
                )

                // Slot 4: Apple / consume status items 🍎
                ToolbeltSlot(
                    icon = "🍎",
                    isActive = true,
                    onClick = { onOpenInventory() }
                )

                // Slot 5: Backpack / Inventory Trigger 🎒
                ToolbeltSlot(
                    icon = "🎒",
                    isActive = false,
                    onClick = { onOpenInventory() }
                )
            }
        }

        // --- F. EXPERIENCE LEVEL PROGRESSION UNDERLAY ---
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .width(112.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(ComposeColor.Black.copy(alpha = 0.25f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((engine.xp / 100f).coerceIn(0f, 1f))
                    .background(ComposeColor(0xFF34D399)) // emerald-400
            )
        }
    }
}

@Composable
fun RowScope.ToolbeltSlot(
    icon: String,
    isActive: Boolean,
    activeBg: ComposeColor = ComposeColor.White.copy(alpha = 0.2f),
    activeBorder: ComposeColor = ComposeColor.White.copy(alpha = 0.15f),
    onClick: () -> Unit
) {
    val bg = if (isActive) activeBg else ComposeColor.White.copy(alpha = 0.08f)
    val borderCol = if (isActive) activeBorder else ComposeColor.White.copy(alpha = 0.05f)
    Box(
        modifier = Modifier
            .weight(1f)
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = borderCol,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text = icon, fontSize = 18.sp)
    }
}

// --- SUBMOD: ON-SCREEN ANALOG JOYSTICK ---
@Composable
fun OnScreenJoystick(
    onMove: (Float, Float) -> Unit
) {
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    val radius = 64.dp
    val radiusPx = with(LocalDensity.current) { radius.toPx() }

    Box(
        modifier = Modifier
            .size(radius * 2)
            .background(ComposeColor.Black.copy(alpha = 0.12f), CircleShape)
            .border(4.dp, ComposeColor.White.copy(alpha = 0.25f), CircleShape)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        dragOffset = Offset.Zero
                        onMove(0f, 0f)
                    },
                    onDragCancel = {
                        dragOffset = Offset.Zero
                        onMove(0f, 0f)
                    }
                ) { change, dragAmount ->
                    change.consume()
                    val rawX = dragOffset.x + dragAmount.x
                    val rawY = dragOffset.y + dragAmount.y
                    val dist = sqrt(rawX * rawX + rawY * rawY)
                    
                    dragOffset = if (dist <= radiusPx) {
                        Offset(rawX, rawY)
                    } else {
                        Offset(rawX * (radiusPx / dist), rawY * (radiusPx / dist))
                    }
                    onMove(dragOffset.x / radiusPx, -dragOffset.y / radiusPx)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
                .size(54.dp)
                .clip(CircleShape)
                .background(ComposeColor.White.copy(alpha = 0.35f))
                .border(2.dp, ComposeColor.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(ComposeColor.White.copy(alpha = 0.85f))
            )
        }
    }
}

// --- SUBMOD: STANDARD VITALITY BAR ---
@Composable
fun VitalBar(
    label: String,
    icon: ImageVector,
    value: Float,
    maxColor: ComposeColor
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(ComposeColor.White.copy(alpha = 0.75f))
            .border(
                width = 1.dp,
                color = ComposeColor.White.copy(alpha = 0.35f),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = maxColor,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .width(82.dp)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(ComposeColor(0xFFE2E8F0))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth((value / 100f).coerceIn(0f, 1f))
                    .background(maxColor)
            )
        }
    }
}

// --- DIALOG: INVENTORY SYSTEM ---
@Composable
fun InventoryDialog(
    engine: GameEngine,
    onUseItem: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(440.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFA0F172A)),
            border = BorderStroke(1.5.dp, ComposeColor(0xFF38BDF8).copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MY BACKPACK INVENTORY", 
                        fontWeight = FontWeight.Black, 
                        color = ComposeColor.White, 
                        fontSize = 15.sp,
                        letterSpacing = 1.sp
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ComposeColor.White.copy(alpha = 0.1f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close, 
                            contentDescription = "Dismiss", 
                            tint = ComposeColor.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.weight(1f)
                ) {
                    items(engine.inventory.entries.toList()) { entry ->
                        val isConsumable = entry.key in listOf("Clean Water", "Cooked Fish", "Coconut", "Raw Fish")
                        val qty = entry.value
                        
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ComposeColor(0xFF1E293B))
                                .border(
                                    width = 1.dp,
                                    color = if (qty > 0) ComposeColor(0xFF38BDF8).copy(alpha = 0.2f) else ComposeColor.White.copy(alpha = 0.05f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable(enabled = qty > 0) {
                                    if (isConsumable) {
                                        onUseItem(entry.key)
                                    }
                                }
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = when (entry.key) {
                                        "Wood" -> Icons.Default.Nature
                                        "Rope" -> Icons.Default.Toll
                                        "Metal Ores" -> Icons.Default.Category
                                        "Raw Fish" -> Icons.Default.Anchor
                                        "Clean Water" -> Icons.Default.LocalDrink
                                        "Cooked Fish" -> Icons.Default.Restaurant
                                        "Coconut" -> Icons.Default.Spa
                                        else -> Icons.Default.Help
                                    },
                                    contentDescription = entry.key,
                                    tint = if (qty > 0) ComposeColor(0xFF38BDF8) else ComposeColor.White.copy(alpha = 0.25f),
                                    modifier = Modifier.size(26.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = entry.key,
                                    fontSize = 11.sp,
                                    color = if (qty > 0) ComposeColor.White else ComposeColor.White.copy(alpha = 0.4f),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Qty: $qty",
                                    fontSize = 10.sp,
                                    color = if (qty > 0) ComposeColor(0xFFF59E0B) else ComposeColor.White.copy(alpha = 0.3f),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 1.dp)
                                )
                                if (isConsumable && qty > 0) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 4.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ComposeColor(0xFF10B981).copy(alpha = 0.2f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "USE",
                                            fontSize = 8.sp,
                                            fontWeight = FontWeight.Black,
                                            color = ComposeColor(0xFF34D399)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- DIALOG: CRAFTING SYSTEM ---
@Composable
fun CraftingDialog(
    engine: GameEngine,
    onCraft: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        "Craft Rope" to "Salvage wood fibers. Requirements: 2 Wood",
        "Fishing Rod" to "Enables fishing raw fish. Requirements: 4 Wood, 2 Rope",
        "Spear" to "Fight sharks / mine metal. Requirements: 3 Wood, 1 Rope, 1 Metal Ore",
        "Water Purifier" to "Generates passive Clean Water. Requirements: 4 Wood, 2 Rope, 1 Metal Ore",
        "Cook Fish" to "Prepare cooked safe food. Requirements: 1 Raw Fish, 1 Wood",
        "Expand Raft" to "Place wood tiles. Requirements: 3 Wood, 1 Rope"
    )

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.72f),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFA0F172A)),
            border = BorderStroke(1.5.dp, ComposeColor(0xFF22D3EE).copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RAFT BLUEPRINTS", 
                        fontWeight = FontWeight.Black, 
                        color = ComposeColor.White, 
                        fontSize = 15.sp,
                        letterSpacing = 1.sp
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ComposeColor.White.copy(alpha = 0.1f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close, 
                            contentDescription = "Dismiss", 
                            tint = ComposeColor.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(1),
                    modifier = Modifier.weight(1f)
                ) {
                    items(options) { opt ->
                        val (recipe, desc) = opt
                        val canCraft = engine.canCraftItem(recipe)
                        
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ComposeColor(0xFF1E293B))
                                .border(1.dp, ComposeColor.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = recipe, 
                                    fontWeight = FontWeight.Bold, 
                                    color = ComposeColor.White, 
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = desc, 
                                    fontSize = 10.sp, 
                                    color = ComposeColor.White.copy(alpha = 0.5f),
                                    lineHeight = 12.sp,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { onCraft(recipe) },
                                enabled = canCraft,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ComposeColor(0xFF0284C7),
                                    disabledContainerColor = ComposeColor.White.copy(alpha = 0.05f)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "CRAFT",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (canCraft) ComposeColor.White else ComposeColor.White.copy(alpha = 0.2f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- OVERLAY: PAUSE MENU ---
@Composable
fun PauseMenuOverlay(
    activeSlot: Int,
    onSave: (Int) -> Unit,
    onResume: () -> Unit,
    onQuit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black.copy(alpha = 0.7f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFA0F172A)),
            border = BorderStroke(1.5.dp, ComposeColor(0xFF38BDF8).copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(0.85f)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "SURVIVAL PAUSED",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = ComposeColor.White,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFF0284C7)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("RESUME GAME", fontWeight = FontWeight.Bold, color = ComposeColor.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Instantly autosaves to current slot
                Button(
                    onClick = { onSave(activeSlot) },
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFFD97706)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("QUICK SAVE (SLOT $activeSlot)", fontWeight = FontWeight.Bold, color = ComposeColor.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onQuit,
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .border(1.dp, ComposeColor(0xFFEF4444).copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("QUIT TO MENU", color = ComposeColor(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// --- OVERLAY: GAME OVER ---
@Composable
fun GameOverOverlay(
    engine: GameEngine,
    onRespawn: () -> Unit,
    onQuit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ComposeColor.Black.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = ComposeColor(0xFA0F172A)),
            border = BorderStroke(2.dp, ComposeColor(0xFFEF4444).copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .padding(16.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(24.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NewReleases,
                    contentDescription = "Skull warning",
                    tint = ComposeColor(0xFFEF4444),
                    modifier = Modifier.size(64.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "YOU SANK INTO THE ABYSS",
                    fontSize = 22.sp,
                    color = ComposeColor(0xFFEF4444),
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                    lineHeight = 28.sp
                )

                Text(
                    text = "Sharks got the best of you, or malnutrition claimed another victim.",
                    fontSize = 12.sp,
                    color = ComposeColor.White.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)
                )

                Text(
                    text = "SURVIVED: ${engine.dayCount} DAYS",
                    fontSize = 16.sp,
                    color = ComposeColor.White,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(32.dp))

                Button(
                    onClick = onRespawn,
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor(0xFF0284C7)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp)
                ) {
                    Text("LOAD LAST SAVE", fontWeight = FontWeight.Bold, color = ComposeColor.White)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = onQuit,
                    colors = ButtonDefaults.buttonColors(containerColor = ComposeColor.Transparent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .border(1.dp, ComposeColor.White.copy(alpha = 0.25f), RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("QUIT TO MENU", color = ComposeColor.White.copy(alpha = 0.6f), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
