package com.example.game

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

// Point helper to hold 3D projected coordinates
data class ProjectPoint(val x: Float, val y: Float, val depth: Float)

@Composable
fun GameRenderer(
    engine: GameEngine,
    modifier: Modifier = Modifier
) {
    // Generate static noise for stars once so they don't jump around
    val starsList = remember {
        List(60) {
            Vector3(
                (Random.nextFloat() * 200f - 100f),
                (Random.nextFloat() * 50f + 20f),
                (Random.nextFloat() * 150f + 50f)
            )
        }
    }

    // Capture ticking waves animation state
    var waveTick by remember { mutableStateOf(0f) }
    LaunchedEffect(engine.weatherState) {
        while (true) {
            val speed = if (engine.weatherState == 2) 0.08f else 0.04f
            waveTick += speed
            if (waveTick > 1000f) waveTick = 0f
            kotlinx.coroutines.delay(16)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val centerX = width / 2f
        val centerY = height / 2.2f

        // --- Camera Calculations ---
        // Smooth follow camera: locked behind the player
        val px = engine.playerPos.x
        val py = engine.playerPos.y
        val pz = engine.playerPos.z

        // Camera is positioned back and up relative to the player
        val cx = px
        val cy = py + 6.2f
        val cz = pz - 8.2f

        // Projection Helper Function
        fun project(v3: Vector3): ProjectPoint? {
            val dx = v3.x - cx
            val dy = v3.y - cy
            val dz = v3.z - cz

            // Pitch rotation (tilt camera down to point at raft)
            val pitchRad = Math.toRadians(-26.0).toFloat()
            val cosP = cos(pitchRad)
            val sinP = sin(pitchRad)

            // Dynamic camera rotational transformation
            val rx = dx
            val ry = dy * cosP - dz * sinP
            val rz = dy * sinP + dz * cosP

            if (rz <= 0.15f) return null // Clip behind clipping plane

            val fov = height * 1.15f // Focal size adjusted to vertical screen
            val sx = centerX + rx * (fov / rz)
            val sy = centerY - ry * (fov / rz)
            return ProjectPoint(sx, sy, rz)
        }

        // --- 1. Draw Ambiance Sky Gradient Dome ---
        // Interpolate colors based on diurnal Day/Night progress
        val p = engine.dayProgress
        val topSky: ComposeColor
        val botSky: ComposeColor

        if (p < 0.2f) {
            // Sunrise: Yellow-Orange to Soft Blue
            val ratio = p / 0.2f
            topSky = ComposeColor.DarkGray.blend(ComposeColor(0xFF2B4468), ratio)
            botSky = ComposeColor(0xFFFF8C3B).blend(ComposeColor(0xFF8AC1E6), ratio)
        } else if (p < 0.5f) {
            // Day: Sky Blue
            topSky = ComposeColor(0xFF1B6EB5)
            botSky = ComposeColor(0xFF88D1FC)
        } else if (p < 0.65f) {
            // Sunset: Pink-Orange to Blazing Indigo
            val ratio = (p - 0.5f) / 0.15f
            topSky = ComposeColor(0xFF1B6EB5).blend(ComposeColor(0xFF3F195E), ratio)
            botSky = ComposeColor(0xFF88D1FC).blend(ComposeColor(0xFFFF496C), ratio)
        } else {
            // Night: Cosmic Deep Blue Navy
            val ratio = if (p < 0.85f) (p - 0.65f) / 0.2f else (1.0f - p) / 0.15f
            topSky = ComposeColor(0xFF3F195E).blend(ComposeColor(0xFF030713), ratio)
            botSky = ComposeColor(0xFFFF496C).blend(ComposeColor(0xFF0C142B), ratio)
        }

        // Apply storm sky dampener
        val finalTopSky: ComposeColor
        val finalBotSky: ComposeColor
        if (engine.weatherState == 2) {
            finalTopSky = topSky.blend(ComposeColor(0xFF1C212B), 0.75f)
            finalBotSky = botSky.blend(ComposeColor(0xFF323A44), 0.82f)
        } else if (engine.weatherState == 1) {
            finalTopSky = topSky.blend(ComposeColor(0xFF3A4454), 0.45f)
            finalBotSky = botSky.blend(ComposeColor(0xFF556070), 0.50f)
        } else {
            finalTopSky = topSky
            finalBotSky = botSky
        }

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(finalTopSky, finalBotSky),
                startY = 0f,
                endY = height * 0.52f
            ),
            size = size
        )

        // --- 2. Draw Stars during Night ---
        if (p > 0.62f || p < 0.25f) {
            val alpha = if (p >= 0.75f) 1.0f else if (p > 0.62f) (p - 0.62f) / 0.13f else (0.25f - p) / 0.25f
            starsList.forEach { s ->
                // Translate star relative to camera to give scrolling feel
                val offsetStar = s.copy(x = s.x + px * 0.05f, z = s.z + pz * 0.05f)
                val proj = project(offsetStar)
                if (proj != null && proj.y < centerY) {
                    drawCircle(
                        color = ComposeColor.White.copy(alpha = alpha * (0.3f + 0.7f * sin(waveTick + s.x).absoluteValue)),
                        radius = 2.2f,
                        center = Offset(proj.x, proj.y)
                    )
                }
            }

            // Draw Crescent Moon
            val moonPos = Vector3(px + 40f, py + 22f, pz + 140f)
            val moonProj = project(moonPos)
            if (moonProj != null && moonProj.y < centerY) {
                drawCircle(
                    color = ComposeColor(0xFFFFFEE0).copy(alpha = alpha),
                    radius = 24.dp.toPx(),
                    center = Offset(moonProj.x, moonProj.y)
                )
                // Shadow mask to make it crescent
                drawCircle(
                    color = finalTopSky,
                    radius = 24.dp.toPx(),
                    center = Offset(moonProj.x - 12.dp.toPx(), moonProj.y - 4.dp.toPx())
                )
            }
        }

        // --- Lightning Flash Screen overlay ---
        var triggerLightning = false
        if (engine.weatherState == 2) {
            // Chance of random flash
            if (Random.nextFloat() < 0.007f) {
                triggerLightning = true
                drawRect(
                    color = ComposeColor.White.copy(alpha = Random.nextFloat() * 0.45f + 0.3f),
                    size = size
                )
            }
        }

        // --- 3. Draw Large Oceanscape Wavy Water Layers ---
        val seaBaseColor = when (engine.weatherState) {
            2 -> ComposeColor(0xFF132D42) // Dark storm waves
            1 -> ComposeColor(0xFF1B4E63) // Chandelier dark water
            else -> ComposeColor(0xFF0F6E8F) // Tropical turquoise
        }

        // Draw multiple horizontal perspective ocean wave sections
        val levels = 8
        for (i in levels downTo 1) {
            val layerZ = pz + (i * 9f)  // Depths of wave divisions
            val waveHeightScale = if (engine.weatherState == 2) 0.65f else 0.22f
            
            val wavePath = ComposePath()
            var first = true

            for (cxCoord in -30..30 step 2) {
                val worldX = px + cxCoord * 1.5f
                // Wave wave sine displacements
                val yWave = sin(worldX * 0.3f + waveTick + i) * waveHeightScale
                val proj = project(Vector3(worldX, yWave - 0.28f, layerZ))
                if (proj != null) {
                    if (first) {
                        wavePath.moveTo(proj.x, proj.y)
                        first = false
                    } else {
                        wavePath.lineTo(proj.x, proj.y)
                    }
                }
            }

            // Seal the polygon to the bottom screen
            wavePath.lineTo(width, height)
            wavePath.lineTo(0f, height)
            wavePath.close()

            // Dynamic color shading towards foreground (dark deep to bright translucent surface)
            val shadeRatio = i.toFloat() / levels.toFloat()
            val waveColor = seaBaseColor.blend(ComposeColor(0xFF3ED2E6), 0.7f - shadeRatio * 0.6f)
            
            // Adjust opacity depending if evening/storm
            val finalWaveColor = if (p > 0.65f || p < 0.2f) {
                waveColor.blend(ComposeColor(0xFF040B1A), 0.72f) // Night water darkening
            } else {
                waveColor
            }

            drawPath(
                path = wavePath,
                color = finalWaveColor.copy(alpha = 0.96f)
            )

            // Add sparkling highlights on wave vertices
            if (engine.weatherState == 0 && i < 6) {
                for (cxCoord in -15..15 step 3) {
                    val worldX = px + cxCoord * 3.0f
                    val yWave = sin(worldX * 0.3f + waveTick + i) * waveHeightScale
                    val proj = project(Vector3(worldX, yWave - 0.20f, layerZ + 1.5f))
                    if (proj != null && proj.x in 0f..width && proj.y in centerY..height) {
                        drawCircle(
                            color = ComposeColor.White.copy(alpha = 0.25f * sin(waveTick * 2f + cxCoord).absoluteValue),
                            radius = 4.dp.toPx() / proj.depth.coerceAtLeast(1f),
                            center = Offset(proj.x, proj.y)
                        )
                    }
                }
            }
        }

        // --- 4. Draw Islands on the Ocean Edge ---
        engine.islands.forEach { isld ->
            val isldProj = project(isld.position)
            if (isldProj != null && isldProj.depth < 120f) {
                val scale = 1.0f / isldProj.depth
                val radPx = isld.radius * height * 1.15f * scale
                
                // Draw island sand base
                val beachColor = ComposeColor(android.graphics.Color.parseColor(isld.colorHex))
                drawCircle(
                    color = beachColor,
                    radius = radPx,
                    center = Offset(isldProj.x, isldProj.y)
                )

                // Grassy island inner mound
                drawCircle(
                    color = ComposeColor(0xFF2E7D32).blend(ComposeColor(0xFF81C784), if (p > 0.65f) 0.1f else 0.4f),
                    radius = radPx * 0.7f,
                    center = Offset(isldProj.x, isldProj.y - radPx * 0.05f)
                )

                // Draw a simple 3D Palm Tree on the Island center
                val trunkBase = isld.position
                val trunkTop = isld.position + Vector3(0f, 4.0f, -0.2f)
                val pBase = project(trunkBase)
                val pTop = project(trunkTop)

                if (pBase != null && pTop != null) {
                    val trunkWidth = 14.dp.toPx() * scale
                    // Draw trunk
                    drawLine(
                        color = ComposeColor(0xFF8D6E63),
                        start = Offset(pBase.x, pBase.y),
                        end = Offset(pTop.x, pTop.y),
                        strokeWidth = trunkWidth
                    )

                    // Draw Palm leaves drooping down
                    val leafColors = listOf(ComposeColor(0xFF1B5E20), ComposeColor(0xFF2E7D32), ComposeColor(0xFF4CAF50))
                    val leafSize = 4.2f * height * 1.15f * scale
                    
                    for (leafIdx in 0..5) {
                        val angle = (leafIdx * 60.0).toFloat()
                        val leafDirX = cos(Math.toRadians(angle.toDouble())).toFloat()
                        val leafDirZ = sin(Math.toRadians(angle.toDouble())).toFloat()
                        val leafPos = trunkTop + Vector3(leafDirX * 3f, -1.0f, leafDirZ * 3f)
                        val pLeaf = project(leafPos)
                        if (pLeaf != null) {
                            val leafPath = ComposePath().apply {
                                moveTo(pTop.x, pTop.y)
                                quadraticTo(
                                    (pTop.x + pLeaf.x) / 2f,
                                    (pTop.y + pLeaf.y) / 2f - 20f * scale,
                                    pLeaf.x,
                                    pLeaf.y
                                )
                                lineTo(pLeaf.x + 5f * scale, pLeaf.y + 5f * scale)
                                close()
                            }
                            drawPath(
                                path = leafPath,
                                color = leafColors[leafIdx % leafColors.size]
                            )
                        }
                    }

                    // Gold metal spots representing harvest items
                    if (isld.hasMetal) {
                        drawCircle(
                            color = ComposeColor(0xFFFFD700),
                            radius = 6.dp.toPx() * scale,
                            center = Offset(pBase.x - 20f * scale, pBase.y + 5f * scale)
                        )
                        drawCircle(
                            color = ComposeColor(0xFFB0BEC5), // silver metal ore
                            radius = 7.dp.toPx() * scale,
                            center = Offset(pBase.x + 15f * scale, pBase.y - 12f * scale)
                        )
                    }
                }
            }
        }

        // --- 5. Draw Floating Debris Resource items ---
        engine.debrisList.forEach { debris ->
            val dProj = project(debris.position)
            if (dProj != null && dProj.depth < 45f) {
                val scale = 1.0f / dProj.depth
                val itemSize = 45.dp.toPx() * scale * debris.size

                val shadowColor = ComposeColor(0xFF06141F).copy(alpha = 0.45f)
                drawOval(
                    color = shadowColor,
                    topLeft = Offset(dProj.x - itemSize * 0.9f, dProj.y - itemSize * 0.2f),
                    size = androidx.compose.ui.geometry.Size(itemSize * 1.8f, itemSize * 0.45f)
                )

                when (debris.type) {
                    DebrisType.WOOD -> {
                        // Drawing a floating flat log of wood
                        val pEnd = project(debris.position + Vector3(2f, 0f, 0.4f))
                        if (pEnd != null) {
                            drawLine(
                                color = ComposeColor(0xFF5D4037),
                                start = Offset(dProj.x, dProj.y),
                                end = Offset(pEnd.x, pEnd.y),
                                strokeWidth = 14.dp.toPx() * scale
                            )
                        }
                    }
                    DebrisType.ROPE_PRIMITIVE -> {
                        // Coiled coil string rope representation
                        drawCircle(
                            color = ComposeColor(0xFFD7CCC8),
                            radius = itemSize * 0.45f,
                            center = Offset(dProj.x, dProj.y),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                        )
                    }
                    DebrisType.METAL_CHUNK -> {
                        // Metal scrap chunks
                        val path = ComposePath().apply {
                            moveTo(dProj.x, dProj.y - itemSize * 0.4f)
                            lineTo(dProj.x + itemSize * 0.4f, dProj.y)
                            lineTo(dProj.x, dProj.y + itemSize * 0.4f)
                            lineTo(dProj.x - itemSize * 0.4f, dProj.y)
                            close()
                        }
                        drawPath(
                            path = path,
                            color = ComposeColor(0xFF90A4AE)
                        )
                    }
                    DebrisType.WATER_BARREL -> {
                        // Cargo salvage barrel
                        drawRect(
                            color = ComposeColor(0xFF8D6E63),
                            topLeft = Offset(dProj.x - itemSize * 0.35f, dProj.y - itemSize * 0.55f),
                            size = androidx.compose.ui.geometry.Size(itemSize * 0.7f, itemSize * 0.9f)
                        )
                        // Steel rings
                        drawLine(
                            color = ComposeColor(0xFF37474F),
                            start = Offset(dProj.x - itemSize * 0.35f, dProj.y - itemSize * 0.2f),
                            end = Offset(dProj.x + itemSize * 0.35f, dProj.y - itemSize * 0.2f),
                            strokeWidth = 3.dp.toPx()
                        )
                        drawLine(
                            color = ComposeColor(0xFF37474F),
                            start = Offset(dProj.x - itemSize * 0.35f, dProj.y + itemSize * 0.2f),
                            end = Offset(dProj.x + itemSize * 0.35f, dProj.y + itemSize * 0.2f),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                    DebrisType.FISH_RAW -> {
                        // Swimming fish
                        val fishOffset = sin(waveTick * 1.5f + debris.position.x) * itemSize * 0.4f
                        val path = ComposePath().apply {
                            moveTo(dProj.x - itemSize * 0.5f, dProj.y + fishOffset)
                            quadraticTo(
                                dProj.x, dProj.y - itemSize * 0.35f + fishOffset,
                                dProj.x + itemSize * 0.5f, dProj.y + fishOffset
                            )
                            quadraticTo(
                                dProj.x, dProj.y + itemSize * 0.35f + fishOffset,
                                dProj.x - itemSize * 0.5f, dProj.y + fishOffset
                            )
                        }
                        drawPath(path = path, color = ComposeColor(0xFFFF7043)) // orange goldfish
                        // Fin tail
                        val tailPath = ComposePath().apply {
                            moveTo(dProj.x - itemSize * 0.45f, dProj.y + fishOffset)
                            lineTo(dProj.x - itemSize * 0.75f, dProj.y - itemSize * 0.25f + fishOffset)
                            lineTo(dProj.x - itemSize * 0.75f, dProj.y + itemSize * 0.25f + fishOffset)
                            close()
                        }
                        drawPath(path = tailPath, color = ComposeColor(0xFFF4511E))
                    }
                    DebrisType.COCONUT -> {
                        // Green textured round spheres
                        drawCircle(
                            color = ComposeColor(0xFF4E342E).blend(ComposeColor(0xFF8D6E63), 0.3f),
                            radius = itemSize * 0.4f,
                            center = Offset(dProj.x, dProj.y)
                        )
                        drawCircle(
                            color = ComposeColor(0xFF1B5E20), // husk remains
                            radius = itemSize * 0.25f,
                            center = Offset(dProj.x - itemSize * 0.1f, dProj.y - itemSize * 0.1f)
                        )
                    }
                }
            }
        }

        // --- 6. Draw 3D Modular Raft Planks & Utilities ---
        val tileSize = 2.0f
        engine.raftGrid.forEach { tile ->
            val tileWorldX = tile.first * tileSize
            val tileWorldZ = tile.second * tileSize

            // Corner offsets of the 3D grid block slab (thickness y from 0.0 to 0.4)
            val w = tileSize / 2f
            val hPlank = 0.35f

            val corners = listOf(
                Vector3(tileWorldX - w, 0.4f, tileWorldZ - w), // Top-Back-Left 0
                Vector3(tileWorldX + w, 0.4f, tileWorldZ - w), // Top-Back-Right 1
                Vector3(tileWorldX + w, 0.4f, tileWorldZ + w), // Top-Front-Right 2
                Vector3(tileWorldX - w, 0.4f, tileWorldZ + w), // Top-Front-Left 3
                Vector3(tileWorldX - w, 0.4f - hPlank, tileWorldZ - w), // Bot-Back-Left 4
                Vector3(tileWorldX + w, 0.4f - hPlank, tileWorldZ - w), // Bot-Back-Right 5
                Vector3(tileWorldX + w, 0.4f - hPlank, tileWorldZ + w), // Bot-Front-Right 6
                Vector3(tileWorldX - w, 0.4f - hPlank, tileWorldZ + w)  // Bot-Front-Left 7
            )

            val p = corners.map { project(it) }

            // Project top wooden surface hexagon
            if (p[0] != null && p[1] != null && p[2] != null && p[3] != null) {
                // Slab highlight color
                val topSurfaceColor = ComposeColor(0xFF8D6E63)
                val topPath = ComposePath().apply {
                    moveTo(p[0]!!.x, p[0]!!.y)
                    lineTo(p[1]!!.x, p[1]!!.y)
                    lineTo(p[2]!!.x, p[2]!!.y)
                    lineTo(p[3]!!.x, p[3]!!.y)
                    close()
                }
                drawPath(path = topPath, color = topSurfaceColor)

                // Render visual separation groove lines between tied raft logs
                for (grv in -2..2) {
                    val splitRatio = grv / 3f
                    val rxL = tileWorldX - w + (tileWorldX + w - (tileWorldX - w)) * (0.5f + splitRatio * 0.4f)
                    val pG1 = project(Vector3(rxL, 0.4f, tileWorldZ - w))
                    val pG2 = project(Vector3(rxL, 0.4f, tileWorldZ + w))
                    if (pG1 != null && pG2 != null) {
                        drawLine(
                            color = ComposeColor(0xFF4E342E),
                            start = Offset(pG1.x, pG1.y),
                            end = Offset(pG2.x, pG2.y),
                            strokeWidth = 2.dp.toPx()
                        )
                    }
                }

                // Front 3D Side depth edge
                if (p[7] != null && p[6] != null) {
                    val frontEdgePath = ComposePath().apply {
                        moveTo(p[3]!!.x, p[3]!!.y)
                        lineTo(p[2]!!.x, p[2]!!.y)
                        lineTo(p[6]!!.x, p[6]!!.y)
                        lineTo(p[7]!!.x, p[7]!!.y)
                        close()
                    }
                    drawPath(path = frontEdgePath, color = ComposeColor(0xFF5D4037))
                }

                // Right 3D Side depth edge
                if (p[5] != null && p[6] != null) {
                    val rightEdgePath = ComposePath().apply {
                        moveTo(p[1]!!.x, p[1]!!.y)
                        lineTo(p[2]!!.x, p[2]!!.y)
                        lineTo(p[6]!!.x, p[6]!!.y)
                        lineTo(p[5]!!.x, p[5]!!.y)
                        close()
                    }
                    drawPath(path = rightEdgePath, color = ComposeColor(0xFF4E342E))
                }

                // Rope ties on raft corners to look secure & stylized
                drawLine(
                    color = ComposeColor(0xFFD7CCC8),
                    start = Offset(p[0]!!.x, p[0]!!.y),
                    end = Offset(p[2]!!.x, p[2]!!.y),
                    strokeWidth = 1.dp.toPx(),
                    alpha = 0.5f
                )
            }

            // --- Draw Utilities standing on Raft ---
            // If Water Purifier is crafted, put on the tile (0,0)
            if (engine.hasWaterPurifier && tile.first == 0 && tile.second == 0) {
                val cen = Vector3(tileWorldX, 0.4f, tileWorldZ)
                val topCone = cen + Vector3(0f, 1.8f, 0f)
                val pCen = project(cen)
                val pCone = project(topCone)

                if (pCen != null && pCone != null) {
                    val scalePur = 1.0f / pCen.depth
                    // Three tripod metal legs
                    val tripods = listOf(
                        cen + Vector3(-0.6f, 0f, -0.6f),
                        cen + Vector3(0.6f, 0f, -0.6f),
                        cen + Vector3(0f, 0f, 0.7f)
                    )
                    tripods.forEach { leg ->
                        val pLeg = project(leg)
                        if (pLeg != null) {
                            drawLine(
                                color = ComposeColor(0xFF37474F),
                                start = Offset(pCone.x, pCone.y),
                                end = Offset(pLeg.x, pLeg.y),
                                strokeWidth = 3.dp.toPx()
                            )
                        }
                    }

                    // A bright blue suspended bowl containing purified clear water
                    val pBowl = project(cen + Vector3(0f, 0.6f, 0f))
                    if (pBowl != null) {
                        drawCircle(
                            color = ComposeColor(0xFF00E5FF),
                            radius = 16.dp.toPx() * scalePur,
                            center = Offset(pBowl.x, pBowl.y)
                        )
                        drawCircle(
                            color = ComposeColor(0xFFECEFF1), // metallic rim
                            radius = 16.dp.toPx() * scalePur,
                            center = Offset(pBowl.x, pBowl.y),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                        )

                        // If purified water contains cups, draw visual fluid fill
                        if (engine.purifiedWaterStock > 0) {
                            drawCircle(
                                color = ComposeColor(0xFF29B6F6),
                                radius = 10.dp.toPx() * scalePur,
                                center = Offset(pBowl.x, pBowl.y)
                            )
                        }
                    }
                }
            }
        }

        // --- 7. Draw the Threat: Shark AI (submerged or jumping) ---
        if (engine.sharkState != SharkAIState.DEAD) {
            val sProj = project(engine.sharkPos)
            if (sProj != null && sProj.depth < 50f) {
                val scale = 1.0f / sProj.depth
                val shkSize = 48.dp.toPx() * scale

                // Dynamic shark side slithering wiggle animation
                val wiggle = sin(waveTick * 3.0f) * shkSize * 0.25f

                // Bluish underwater shadow silhouette representing body
                drawOval(
                    color = ComposeColor(0xFF0D47A1).copy(alpha = 0.58f),
                    topLeft = Offset(sProj.x - shkSize * 1.5f + wiggle, sProj.y - shkSize * 0.35f),
                    size = androidx.compose.ui.geometry.Size(shkSize * 3.0f, shkSize * 0.75f)
                )

                // High contrast Shark fin protruding from wave!
                val finHeight = 35.dp.toPx() * scale
                val finPath = ComposePath().apply {
                    moveTo(sProj.x - shkSize * 0.4f + wiggle, sProj.y)
                    quadraticTo(
                        sProj.x + wiggle, sProj.y - finHeight,
                        sProj.x + shkSize * 0.4f + wiggle, sProj.y
                    )
                    close()
                }

                val finBaseColor = if (engine.sharkState == SharkAIState.CHARGING) {
                    ComposeColor(0xFFBF360C) // aggressive flashing predator red!
                } else {
                    ComposeColor(0xFF37474F) // steel slate gray
                }
                
                drawPath(
                    path = finPath,
                    color = finBaseColor.blend(ComposeColor.Black, if (p > 0.65f) 0.6f else 0.1f)
                )

                // Draw floating attack range warning circle
                if (engine.sharkState == SharkAIState.CHARGING) {
                    drawCircle(
                        color = ComposeColor.Red.copy(alpha = 0.35f * sin(waveTick * 5f).absoluteValue),
                        radius = 28.dp.toPx() * scale,
                        center = Offset(sProj.x, sProj.y),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx() * scale)
                    )
                }
            }
        }

        // --- 8. Draw Player Character mannequin in 3D Space ---
        val playProj = project(engine.playerPos)
        if (playProj != null) {
            val scale = 1.0f / playProj.depth
            val pHeadY = playProj.y - 48.dp.toPx() * scale
            val charWidth = 18.dp.toPx() * scale

            // Draw player shadow on raft
            drawOval(
                color = ComposeColor(0xFF06141F).copy(alpha = 0.5f),
                topLeft = Offset(playProj.x - charWidth * 1.2f, playProj.y - charWidth * 0.25f),
                size = androidx.compose.ui.geometry.Size(charWidth * 2.4f, charWidth * 0.5f)
            )

            // Dynamic swim check coloring (semi-transmerged when swimming)
            val baseBodyColor = if (engine.isSwimming) ComposeColor(0xFFFFF176).copy(alpha = 0.6f) else ComposeColor(0xFFFFF176) // Yellow t-shirt
            val skinTone = ComposeColor(0xFFD7CCC8)

            // Compute running foot cycle swing ratio
            val speedMag = if (engine.isSwimming) 1.5f else 2.5f
            val legSwing = sin(waveTick * 3.5f) * speedMag * 15f * scale

            // A. Draw Legs
            if (!engine.isSwimming) {
                // Left leg (moving)
                drawLine(
                    color = ComposeColor(0xFF0D47A1), // blue pants
                    start = Offset(playProj.x - charWidth * 0.4f, playProj.y),
                    end = Offset(playProj.x - charWidth * 0.4f + legSwing, playProj.y + 25.dp.toPx() * scale),
                    strokeWidth = 6.dp.toPx() * scale
                )
                // Right leg (opposite swinging)
                drawLine(
                    color = ComposeColor(0xFF0D47A1),
                    start = Offset(playProj.x + charWidth * 0.4f, playProj.y),
                    end = Offset(playProj.x + charWidth * 0.4f - legSwing, playProj.y + 25.dp.toPx() * scale),
                    strokeWidth = 6.dp.toPx() * scale
                )
            } else {
                // Swimming leg splash lines
                drawLine(
                    color = ComposeColor.White.copy(alpha = 0.6f),
                    start = Offset(playProj.x - 20f, playProj.y),
                    end = Offset(playProj.x - 50f + legSwing, playProj.y + 10f),
                    strokeWidth = 3.dp.toPx()
                )
            }

            // B. Draw Body torso (cylinder block)
            drawRect(
                color = baseBodyColor,
                topLeft = Offset(playProj.x - charWidth * 0.8f, playProj.y - 36.dp.toPx() * scale),
                size = androidx.compose.ui.geometry.Size(charWidth * 1.6f, 36.dp.toPx() * scale)
            )

            // C. Draw Head (Sphere block)
            drawCircle(
                color = skinTone,
                radius = 12.dp.toPx() * scale,
                center = Offset(playProj.x, pHeadY)
            )
            // Cute brown hair
            val hairPath = ComposePath().apply {
                moveTo(playProj.x - 12.dp.toPx() * scale, pHeadY - 3.dp.toPx() * scale)
                quadraticTo(
                    playProj.x, pHeadY - 18.dp.toPx() * scale,
                    playProj.x + 12.dp.toPx() * scale, pHeadY - 3.dp.toPx() * scale
                )
                lineTo(playProj.x + 6.dp.toPx() * scale, pHeadY - 14.dp.toPx() * scale)
                close()
            }
            drawPath(path = hairPath, color = ComposeColor(0xFF42221D))

            // D. Draw swinging arms & Equipped weapon attachments!
            val armSwingLeft = sin(waveTick * 2.8f) * 12f * scale
            // Left arm
            drawLine(
                color = baseBodyColor,
                start = Offset(playProj.x - charWidth * 0.9f, playProj.y - 32.dp.toPx() * scale),
                end = Offset(playProj.x - charWidth * 1.5f, playProj.y - 12.dp.toPx() * scale + armSwingLeft),
                strokeWidth = 5.dp.toPx() * scale
            )

            // Spear weapon dynamic rendering
            if (engine.hasSpear) {
                val spearYEnd = playProj.y + 5.dp.toPx() * scale
                val spearXEnd = playProj.x + charWidth * 2.0f
                // Spear shaft
                drawLine(
                    color = ComposeColor(0xFF5D4037),
                    start = Offset(playProj.x + charWidth * 0.9f, playProj.y - 35.dp.toPx() * scale),
                    end = Offset(spearXEnd, spearYEnd),
                    strokeWidth = 4.dp.toPx() * scale
                )
                // Gray steel spear pointy tip
                val tipProj = Offset(spearXEnd, spearYEnd)
                drawCircle(
                    color = ComposeColor(0xFFCFD8DC),
                    radius = 5.dp.toPx() * scale,
                    center = tipProj
                )
            } else if (engine.hasFishingRod) {
                // Render fishing line
                val rodTopX = playProj.x + charWidth * 2.5f
                val rodTopY = playProj.y - 45.dp.toPx() * scale
                
                // Wooden rod stick
                drawLine(
                    color = ComposeColor(0xFF8D6E63),
                    start = Offset(playProj.x + charWidth * 0.9f, playProj.y - 20.dp.toPx() * scale),
                    end = Offset(rodTopX, rodTopY),
                    strokeWidth = 4.dp.toPx() * scale
                )
                // Thin dangling fishing wire rope entering wave
                val wireWaterProj = Offset(rodTopX + 25f, playProj.y + 40f)
                drawLine(
                    color = ComposeColor.White.copy(alpha = 0.55f),
                    start = Offset(rodTopX, rodTopY),
                    end = wireWaterProj,
                    strokeWidth = 1.dp.toPx()
                )
                // Small red indicator buoy bobbing
                drawCircle(
                    color = ComposeColor.Red,
                    radius = 3.dp.toPx(),
                    center = wireWaterProj
                )
            } else {
                // Plain right hand
                drawLine(
                    color = baseBodyColor,
                    start = Offset(playProj.x + charWidth * 0.9f, playProj.y - 32.dp.toPx() * scale),
                    end = Offset(playProj.x + charWidth * 1.3f, playProj.y - 14.dp.toPx() * scale),
                    strokeWidth = 5.dp.toPx() * scale
                )
            }
        }

        // --- 9. Dynamic Rain Particles Overlay (Storm / Rain) ---
        if (engine.weatherState >= 1) {
            val qty = if (engine.weatherState == 2) 75 else 25
            for (rn in 0 until qty) {
                val rx = (rn * 4124L + System.currentTimeMillis() / 4L) % width.toLong()
                val ry = (rn * 7393L + System.currentTimeMillis() * 1.25f) % height.toLong()
                // Angled storm rain drop streaks
                drawLine(
                    color = ComposeColor(0xFFE3F2FD).copy(alpha = 0.45f),
                    start = Offset(rx.toFloat(), ry.toFloat()),
                    end = Offset(rx.toFloat() - 10f, ry.toFloat() + 25f),
                    strokeWidth = 1.5.dp.toPx()
                )
            }
        }
    }
}

// Blend standard hex compose colors together beautifully
fun ComposeColor.blend(other: ComposeColor, ratio: Float): ComposeColor {
    val r = this.red + (other.red - this.red) * ratio
    val g = this.green + (other.green - this.green) * ratio
    val b = this.blue + (other.blue - this.blue) * ratio
    val a = this.alpha + (other.alpha - this.alpha) * ratio
    return ComposeColor(red = r, green = g, blue = b, alpha = a)
}
