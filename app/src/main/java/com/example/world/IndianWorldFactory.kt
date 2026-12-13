package com.example.world

import com.example.engine.GpuMesh
import com.example.engine.MeshBuilder
import com.example.engine.SpatialColliderGrid
import com.example.engine.WorldMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class WorldMeshBuffers(
    val opaque: MeshBuilder,
    val translucent: MeshBuilder,
    val showroomFloor: MeshBuilder,
    val colliders: SpatialColliderGrid,
)

class WorldGpuMeshes(
    val opaque: GpuMesh,
    val translucent: GpuMesh,
    val showroomFloor: GpuMesh,
    val colliders: SpatialColliderGrid,
) {
    fun release() {
        opaque.release()
        translucent.release()
        showroomFloor.release()
    }
}

/**
 * Builds the seamless 4km x 4km Indian open world:
 * - Uniform seam-free terrain grid (zero Z-fighting!)
 * - Multi-lane asphalt highways, ring expressways, and lane markings
 * - Night-illuminated Mumbai skyscrapers, Delhi India Gate, Jaipur Pink City Bazaar,
 *   Bengaluru Tech Towers & NH-48 gantries/toll plaza, Goa Coastal Lighthouse, and Western Ghats village
 * - Every building, gantry pillar, monument leg, tree trunk, and streetlamp registers in SpatialColliderGrid.
 */
object IndianWorldFactory {

    fun buildBuffers(): WorldMeshBuffers {
        val op = MeshBuilder(140_000)
        val tr = MeshBuilder(16_000)
        val showroom = MeshBuilder(2048)
        val colliders = SpatialColliderGrid(32f)

        buildSeamlessTerrain(op)
        buildRoadNetwork(op)
        buildMumbaiSkyline(op, colliders)
        buildDelhiIndiaGate(op, colliders)
        buildJaipurPinkCity(op, colliders)
        buildBengaluruTechAndToll(op, colliders)
        buildGoaCoastAndLighthouse(op, tr, colliders)
        buildWesternGhatsVillage(op, colliders)
        buildBoulevardStreetlampsAndTrees(op, tr, colliders)
        buildShowroomTurntable(showroom)

        return WorldMeshBuffers(op, tr, showroom, colliders)
    }

    fun uploadToGpu(buffers: WorldMeshBuffers): WorldGpuMeshes = WorldGpuMeshes(
        opaque = buffers.opaque.uploadToGpu(),
        translucent = buffers.translucent.uploadToGpu(),
        showroomFloor = buffers.showroomFloor.uploadToGpu(),
        colliders = buffers.colliders,
    )

    private fun buildSeamlessTerrain(mb: MeshBuilder) {
        // Single uniform 80x80 grid spanning -2000..+2000m (step = 50m) -> ZERO seams, ZERO overlapping terrain!
        val half = WorldMath.WORLD_HALF
        val count = 80
        val step = (half * 2f) / count

        for (ix in 0 until count) {
            val x0 = -half + ix * step
            val x1 = x0 + step
            for (iz in 0 until count) {
                val z0 = -half + iz * step
                val z1 = z0 + step

                val h00 = WorldMath.terrainHeight(x0, z0)
                val h10 = WorldMath.terrainHeight(x1, z0)
                val h11 = WorldMath.terrainHeight(x1, z1)
                val h01 = WorldMath.terrainHeight(x0, z1)

                val cx = (x0 + x1) * 0.5f
                val cz = (z0 + z1) * 0.5f
                val avgH = (h00 + h10 + h11 + h01) * 0.25f

                // Regional Indian biome coloring
                val (r, g, b) = when {
                    cz > 1020f -> Triple(0.76f, 0.68f, 0.48f) // Goa golden sandy coast
                    cx > 500f && abs(cz) < 600f -> Triple(0.56f, 0.45f, 0.34f) // Rajasthan warm terracotta earth
                    avgH > 4f -> Triple(0.18f, 0.36f, 0.16f) // Western Ghats lush green hills
                    abs(cx) < 420f && abs(cz) < 420f -> Triple(0.24f, 0.27f, 0.25f) // Urban city concrete/parks
                    else -> Triple(0.23f, 0.39f, 0.20f) // Lush Indian plains
                }

                // Slightly lower terrain under roads by 0.02m to prevent any Z-fighting with flat asphalt
                val yOff = -0.02f
                mb.addQuad(
                    x0, h00 + yOff, z0,
                    x0, h01 + yOff, z1,
                    x1, h11 + yOff, z1,
                    x1, h10 + yOff, z0,
                    r, g, b,
                    MeshBuilder.MAT_MATTE,
                )
            }
        }
    }

    private fun buildRoadNetwork(mb: MeshBuilder) {
        val roadW = 18f
        val yRoad = 0.03f
        val yMark = 0.055f

        fun addRoadZ(cx: Float, zStart: Float, zEnd: Float, width: Float = roadW) {
            val hw = width * 0.5f
            // Sidewalk curbs
            mb.addBoxMinMax(cx - hw - 2.2f, 0f, zStart, cx - hw, 0.16f, zEnd, 0.52f, 0.53f, 0.56f)
            mb.addBoxMinMax(cx + hw, 0f, zStart, cx + hw + 2.2f, 0.16f, zEnd, 0.52f, 0.53f, 0.56f)
            // Dark asphalt surface
            mb.addQuad(cx - hw, yRoad, zStart, cx - hw, yRoad, zEnd, cx + hw, yRoad, zEnd, cx + hw, yRoad, zStart, 0.13f, 0.14f, 0.16f)
            // Center saffron-amber double divider line
            mb.addQuad(cx - 0.18f, yMark, zStart, cx - 0.18f, yMark, zEnd, cx + 0.18f, yMark, zEnd, cx + 0.18f, yMark, zStart, 0.92f, 0.68f, 0.12f)
            // Dashed white lane markers
            var z = zStart + 10f
            while (z < zEnd - 10f) {
                for (lx in floatArrayOf(cx - hw * 0.5f, cx + hw * 0.5f)) {
                    mb.addQuad(lx - 0.12f, yMark, z, lx - 0.12f, yMark, z + 7f, lx + 0.12f, yMark, z + 7f, lx + 0.12f, yMark, z, 0.90f, 0.92f, 0.95f)
                }
                z += 20f
            }
        }

        fun addRoadX(cz: Float, xStart: Float, xEnd: Float, width: Float = roadW) {
            val hw = width * 0.5f
            mb.addBoxMinMax(xStart, 0f, cz - hw - 2.2f, xEnd, 0.16f, cz - hw, 0.52f, 0.53f, 0.56f)
            mb.addBoxMinMax(xStart, 0f, cz + hw, xEnd, 0.16f, cz + hw + 2.2f, 0.52f, 0.53f, 0.56f)
            mb.addQuad(xStart, yRoad + 0.005f, cz - hw, xStart, yRoad + 0.005f, cz + hw, xEnd, yRoad + 0.005f, cz + hw, xEnd, yRoad + 0.005f, cz - hw, 0.13f, 0.14f, 0.16f)
            mb.addQuad(xStart, yMark + 0.005f, cz - 0.18f, xStart, yMark + 0.005f, cz + 0.18f, xEnd, yMark + 0.005f, cz + 0.18f, xEnd, yMark + 0.005f, cz - 0.18f, 0.92f, 0.68f, 0.12f)
            var x = xStart + 10f
            while (x < xEnd - 10f) {
                for (lz in floatArrayOf(cz - hw * 0.5f, cz + hw * 0.5f)) {
                    mb.addQuad(x, yMark + 0.005f, lz - 0.12f, x, yMark + 0.005f, lz + 0.12f, x + 7f, yMark + 0.005f, lz + 0.12f, x + 7f, yMark + 0.005f, lz - 0.12f, 0.90f, 0.92f, 0.95f)
                }
                x += 20f
            }
        }

        // Grand Central Axes (Delhi <-> Mumbai <-> Goa, Bengaluru <-> Mumbai <-> Jaipur)
        addRoadZ(0f, -1520f, 1020f, 20f)
        addRoadX(0f, -1520f, 1520f, 20f)

        // Inner Ring Expressway (±880m) connecting all major landmarks
        addRoadZ(-880f, -1520f, 940f, 16f)
        addRoadZ(880f, -1520f, 940f, 16f)
        addRoadX(-880f, -1520f, 1520f, 16f)
        addRoadX(880f, -1520f, 1520f, 16f)

        // Outer Ring Highway (±1500m) for long high-speed runs
        addRoadZ(-1500f, -1520f, 940f, 16f)
        addRoadZ(1500f, -1520f, 940f, 16f)
        addRoadX(-1500f, -1520f, 1520f, 16f)
    }

    /**
     * Adds a multi-story building with illuminated night windows (MAT_NIGHT_WINDOW) on all 4 facades
     * and automatically registers its solid footprint in [colliders].
     */
    private fun addLitBuilding(
        mb: MeshBuilder,
        colliders: SpatialColliderGrid,
        cx: Float, cz: Float,
        w: Float, d: Float, h: Float,
        wallR: Float, wallG: Float, wallB: Float,
        winR: Float, winG: Float, winB: Float,
        roofAccent: Boolean = true,
        tag: String = "building",
    ) {
        val hw = w * 0.5f
        val hd = d * 0.5f
        // Main architectural mass
        mb.addBoxMinMax(cx - hw, 0f, cz - hd, cx + hw, h, cz + hd, wallR, wallG, wallB, MeshBuilder.MAT_MATTE)
        if (roofAccent) {
            mb.addBoxMinMax(cx - hw - 0.35f, h, cz - hd - 0.35f, cx + hw + 0.35f, h + 0.7f, cz + hd + 0.35f, wallR * 0.75f, wallG * 0.75f, wallB * 0.78f)
            // Glowing rooftop crown band visible across skyline at night!
            mb.addBoxMinMax(cx - hw + 0.4f, h + 0.7f, cz - hd + 0.4f, cx + hw - 0.4f, h + 1.15f, cz + hd - 0.4f, winR, winG, winB, MeshBuilder.MAT_NIGHT_WINDOW)
        }

        // Illuminated window strips on every floor (dark glass by day -> vivid glowing rooms at night!)
        val floorH = 3.6f
        var wy = 3.2f
        var floorIdx = 0
        while (wy < h - 1.8f) {
            val winH = 1.45f
            val eps = 0.08f
            // Subtle warm/cool variation per floor so skyline looks alive and realistic at night
            val shade = if ((floorIdx + (cx.toInt() / 17)) % 3 == 0) 0.95f else 1.0f
            val r = (winR * shade).coerceAtMost(1f)
            val g = (winG * shade).coerceAtMost(1f)
            val b = (winB * shade).coerceAtMost(1f)

            // Front (+Z) & Back (-Z) window bands
            mb.addQuad(cx - hw + 1.2f, wy, cz + hd + eps, cx + hw - 1.2f, wy, cz + hd + eps, cx + hw - 1.2f, wy + winH, cz + hd + eps, cx - hw + 1.2f, wy + winH, cz + hd + eps, r, g, b, MeshBuilder.MAT_NIGHT_WINDOW)
            mb.addQuad(cx + hw - 1.2f, wy, cz - hd - eps, cx - hw + 1.2f, wy, cz - hd - eps, cx - hw + 1.2f, wy + winH, cz - hd - eps, cx + hw - 1.2f, wy + winH, cz - hd - eps, r, g, b, MeshBuilder.MAT_NIGHT_WINDOW)
            // Left (-X) & Right (+X) window bands
            mb.addQuad(cx + hw + eps, wy, cz + hd - 1.2f, cx + hw + eps, wy, cz - hd + 1.2f, cx + hw + eps, wy + winH, cz - hd + 1.2f, cx + hw + eps, wy + winH, cz + hd - 1.2f, r, g, b, MeshBuilder.MAT_NIGHT_WINDOW)
            mb.addQuad(cx - hw - eps, wy, cz - hd + 1.2f, cx - hw - eps, wy, cz + hd - 1.2f, cx - hw - eps, wy + winH, cz + hd - 1.2f, cx - hw - eps, wy + winH, cz - hd + 1.2f, r, g, b, MeshBuilder.MAT_NIGHT_WINDOW)

            wy += floorH
            floorIdx++
        }

        colliders.addBox(cx, cz, hw, hd, h, tag)
    }

    private fun buildMumbaiSkyline(mb: MeshBuilder, colliders: SpatialColliderGrid) {
        // Dense modern skyscrapers lining central Mumbai boulevards (kept cleanly off the ±12m road corridor!)
        val towerCoords = listOf(
            // Quadrant NW & NE along central avenue
            Triple(-44f, -70f, 52f), Triple(44f, -70f, 64f),
            Triple(-46f, -155f, 74f), Triple(46f, -155f, 58f),
            Triple(-48f, -245f, 44f), Triple(48f, -245f, 82f),
            Triple(-92f, -110f, 68f), Triple(92f, -110f, 56f),
            Triple(-96f, -210f, 48f), Triple(96f, -210f, 70f),
            // Quadrant SW & SE
            Triple(-44f, 70f, 60f), Triple(44f, 70f, 54f),
            Triple(-48f, 165f, 72f), Triple(48f, 165f, 66f),
            Triple(-94f, 120f, 50f), Triple(94f, 120f, 78f),
            // East-West boulevard towers
            Triple(-160f, -46f, 56f), Triple(-245f, -46f, 44f),
            Triple(-160f, 46f, 62f), Triple(-245f, 46f, 48f),
            Triple(160f, -46f, 54f), Triple(245f, -46f, 66f),
            Triple(160f, 46f, 46f), Triple(245f, 46f, 58f),
        )
        towerCoords.forEachIndexed { idx, (x, z, h) ->
            val w = 22f + (idx % 3) * 5f
            val d = 20f + ((idx + 1) % 3) * 5f
            val warmWin = idx % 2 == 0
            addLitBuilding(
                mb, colliders, x, z, w, d, h,
                wallR = 0.24f + (idx % 3) * 0.05f,
                wallG = 0.27f + (idx % 2) * 0.05f,
                wallB = 0.34f + (idx % 3) * 0.04f,
                winR = if (warmWin) 1.0f else 0.72f,
                winG = if (warmWin) 0.84f else 0.90f,
                winB = if (warmWin) 0.48f else 1.0f,
                tag = "mumbai_tower_$idx",
            )
        }
    }

    private fun buildDelhiIndiaGate(mb: MeshBuilder, colliders: SpatialColliderGrid) {
        // Monumental sandstone India Gate arch spanning the boulevard at (0, -880)
        // Wide 24m clear drive-through arch opening in center; solid colliders on the two massive legs!
        val gz = -880f
        val sandR = 0.82f; val sandG = 0.65f; val sandB = 0.44f
        val darkSandR = 0.68f; val darkSandG = 0.50f; val darkSandB = 0.32f

        // Left & right monumental piers (leave -13..+13 clear for road traffic!)
        for (side in floatArrayOf(-1f, 1f)) {
            val px = side * 19f
            mb.addBoxMinMax(px - 6f, 0f, gz - 6f, px + 6f, 28f, gz + 6f, sandR, sandG, sandB)
            mb.addBoxMinMax(px - 6.8f, 0f, gz - 6.8f, px + 6.8f, 4.5f, gz + 6.8f, darkSandR, darkSandG, darkSandB)
            // Warm monument uplight bands at night
            mb.addBoxMinMax(px - 6.2f, 12f, gz - 6.2f, px + 6.2f, 13.4f, gz + 6.2f, 1.0f, 0.72f, 0.28f, MeshBuilder.MAT_NIGHT_WINDOW)
            colliders.addBox(px, gz, 6.8f, 6.8f, 28f, "india_gate_pier")
        }
        // Grand overhead lintel & stepped sandstone crown (high enough at y=22..35m to drive cleanly underneath!)
        mb.addBoxMinMax(-26f, 22f, gz - 6.5f, 26f, 31f, gz + 6.5f, sandR, sandG, sandB)
        mb.addBoxMinMax(-28f, 31f, gz - 7.5f, 28f, 33.5f, gz + 7.5f, darkSandR, darkSandG, darkSandB)
        mb.addBoxMinMax(-21f, 33.5f, gz - 5.2f, 21f, 36.5f, gz + 5.2f, sandR, sandG, sandB)
        // Tricolor night illumination accent band across the arch crown
        mb.addBoxMinMax(-20f, 26.8f, gz + 6.6f, -6.5f, 28.4f, gz + 6.9f, 1.0f, 0.56f, 0.14f, MeshBuilder.MAT_NIGHT_WINDOW)
        mb.addBoxMinMax(-6.5f, 26.8f, gz + 6.6f, 6.5f, 28.4f, gz + 6.9f, 0.96f, 0.98f, 1.0f, MeshBuilder.MAT_NIGHT_WINDOW)
        mb.addBoxMinMax(6.5f, 26.8f, gz + 6.6f, 20f, 28.4f, gz + 6.9f, 0.12f, 0.78f, 0.34f, MeshBuilder.MAT_NIGHT_WINDOW)

        // Surrounding Connaught Place heritage colonnade buildings (warm cream & sandstone)
        for (side in floatArrayOf(-1f, 1f)) {
            for (dz in floatArrayOf(-780f, -700f, -970f, -1060f)) {
                addLitBuilding(
                    mb, colliders, side * 52f, dz, 32f, 26f, 18f,
                    wallR = 0.88f, wallG = 0.82f, wallB = 0.72f,
                    winR = 1.0f, winG = 0.80f, winB = 0.42f,
                    tag = "delhi_colonnade",
                )
            }
        }
    }

    private fun buildJaipurPinkCity(mb: MeshBuilder, colliders: SpatialColliderGrid) {
        // Terracotta Pink City Bazaar lining the eastern boulevard around x = 620..1120, z = ±42..±130
        val neonColors = arrayOf(
            floatArrayOf(1.0f, 0.32f, 0.58f), // Festive magenta
            floatArrayOf(1.0f, 0.76f, 0.18f), // Marigold gold
            floatArrayOf(0.14f, 0.92f, 0.86f), // Peacock cyan
            floatArrayOf(1.0f, 0.45f, 0.12f), // Saffron neon
        )
        var idx = 0
        for (bx in 560..1160 step 76) {
            for (side in floatArrayOf(-1f, 1f)) {
                if (abs(bx - 880) < 48) continue // Keep intersection clear!
                val bz = side * 38f
                val h = 13f + (idx % 3) * 5.5f
                addLitBuilding(
                    mb, colliders, bx.toFloat(), bz, 28f, 20f, h,
                    wallR = 0.84f, wallG = 0.44f, wallB = 0.42f, // Jaipur sandstone pink
                    winR = 1.0f, winG = 0.82f, winB = 0.44f,
                    tag = "jaipur_bazaar_$idx",
                )
                // Vibrant glowing Indian market neon signboard facing the road!
                val nc = neonColors[idx % neonColors.size]
                val signZ = bz - side * 10.2f
                mb.addBoxMinMax(bx - 8f, 4.2f, signZ - 0.3f, bx + 8f, 6.2f, signZ + 0.3f, nc[0], nc[1], nc[2], MeshBuilder.MAT_NIGHT_WINDOW)
                idx++
            }
        }
    }

    private fun buildBengaluruTechAndToll(mb: MeshBuilder, colliders: SpatialColliderGrid) {
        // Modern IT Park Glass Towers in Bengaluru West District (-600..-1150)
        var idx = 0
        for (bx in -1160..-560 step 88) {
            if (abs(bx + 880) < 55) continue
            for (side in floatArrayOf(-1f, 1f)) {
                val bz = side * 46f
                val h = 34f + (idx % 4) * 14f
                addLitBuilding(
                    mb, colliders, bx.toFloat(), bz, 30f, 24f, h,
                    wallR = 0.18f, wallG = 0.24f, wallB = 0.32f,
                    winR = 0.46f, winG = 0.90f, winB = 1.0f,
                    tag = "blr_tech_tower_$idx",
                )
                idx++
            }
        }

        // NH-48 Highway Overhead Gantries with SOLID steel leg colliders
        val gantryLocations = listOf(
            Pair(0f, -450f), Pair(0f, 450f), Pair(880f, -450f), Pair(-880f, -450f),
        )
        for ((gx, gz) in gantryLocations) {
            for (side in floatArrayOf(-1f, 1f)) {
                val px = gx + side * 12.5f
                mb.addBoxMinMax(px - 0.65f, 0f, gz - 0.65f, px + 0.65f, 9.2f, gz + 0.65f, 0.72f, 0.75f, 0.78f, MeshBuilder.MAT_CHROME)
                colliders.addBox(px, gz, 0.85f, 0.85f, 9.2f, "highway_gantry_leg")
            }
            // Iconic Indian green NH highway sign overhead
            mb.addBoxMinMax(gx - 12.5f, 7.2f, gz - 0.5f, gx + 12.5f, 9.6f, gz + 0.5f, 0.06f, 0.48f, 0.24f)
            mb.addBoxMinMax(gx - 11.6f, 7.6f, gz + 0.52f, gx + 11.6f, 9.2f, gz + 0.62f, 0.92f, 0.98f, 0.94f, MeshBuilder.MAT_NIGHT_WINDOW)
        }

        // NH-48 Grand Toll Plaza at (1280, -880) with drive-through lanes & solid toll booth islands
        val tx = 1280f; val tz = -880f
        mb.addBoxMinMax(tx - 6f, 6.4f, tz - 14f, tx + 6f, 8.2f, tz + 14f, 0.12f, 0.36f, 0.68f)
        mb.addBoxMinMax(tx - 6.2f, 6.8f, tz - 13.5f, tx + 6.2f, 7.6f, tz + 13.5f, 1.0f, 0.65f, 0.14f, MeshBuilder.MAT_NIGHT_WINDOW)
        for (bz in floatArrayOf(tz - 11f, tz, tz + 11f)) {
            mb.addBoxMinMax(tx - 2.2f, 0f, bz - 1.1f, tx + 2.2f, 6.4f, bz + 1.1f, 0.85f, 0.87f, 0.90f)
            colliders.addBox(tx, bz, 2.3f, 1.2f, 6.4f, "toll_booth")
        }
    }

    private fun buildGoaCoastAndLighthouse(mb: MeshBuilder, tr: MeshBuilder, colliders: SpatialColliderGrid) {
        // Expansive Arabian Sea plane south of Goa Coastal Highway (z > 1060)
        tr.addQuad(-2000f, -0.10f, 1060f, -2000f, -0.10f, 2000f, 2000f, -0.10f, 2000f, 2000f, -0.10f, 1060f, 0.06f, 0.44f, 0.66f, MeshBuilder.MAT_GLASS)

        // Iconic Red-and-White Goa Lighthouse at (42, 995)
        val lx = 42f; val lz = 995f
        for (tier in 0..4) {
            val y0 = tier * 5.2f
            val y1 = y0 + 5.2f
            val r0 = 4.4f - tier * 0.45f
            val r1 = 4.4f - (tier + 1) * 0.45f
            val red = tier % 2 == 0
            mb.addCylinderY(lx, y0, y1, lz, r0, r1, 14, if (red) 0.86f else 0.94f, if (red) 0.14f else 0.95f, if (red) 0.14f else 0.96f)
        }
        // Glowing lighthouse beacon lantern
        mb.addCylinderY(lx, 26f, 29.5f, lz, 2.1f, 2.1f, 12, 1.0f, 0.94f, 0.56f, MeshBuilder.MAT_HEADLIGHT)
        mb.addCylinderY(lx, 29.5f, 32.0f, lz, 2.5f, 0.2f, 12, 0.82f, 0.12f, 0.12f)
        colliders.addBox(lx, lz, 4.6f, 4.6f, 32f, "goa_lighthouse")

        // Coastal resorts & harbor warehouses along z = 955
        for (rx in floatArrayOf(-220f, -120f, 140f, 260f, 940f)) {
            addLitBuilding(
                mb, colliders, rx, 955f, 26f, 18f, 11f,
                wallR = 0.94f, wallG = 0.90f, wallB = 0.80f,
                winR = 1.0f, winG = 0.86f, winB = 0.52f,
                tag = "goa_resort",
            )
        }
    }

    private fun buildWesternGhatsVillage(mb: MeshBuilder, colliders: SpatialColliderGrid) {
        // Warm scenic Indian village houses around (-1150, -980) with glowing golden night windows!
        val homes = listOf(
            Pair(-1080f, -940f), Pair(-1140f, -940f), Pair(-1210f, -940f),
            Pair(-1080f, -1020f), Pair(-1155f, -1025f), Pair(-1225f, -1020f),
        )
        homes.forEachIndexed { i, (hx, hz) ->
            addLitBuilding(
                mb, colliders, hx, hz, 14f, 12f, 6.8f + (i % 2) * 2.8f,
                wallR = 0.86f, wallG = 0.72f, wallB = 0.50f,
                winR = 1.0f, winG = 0.78f, winB = 0.34f,
                roofAccent = false,
                tag = "village_home_$i",
            )
            // Sloped Mangalore clay tile roof
            mb.addBoxMinMax(hx - 7.8f, 6.8f + (i % 2) * 2.8f, hz - 6.8f, hx + 7.8f, 8.2f + (i % 2) * 2.8f, hz + 6.8f, 0.68f, 0.24f, 0.14f)
        }
    }

    private fun buildBoulevardStreetlampsAndTrees(mb: MeshBuilder, tr: MeshBuilder, colliders: SpatialColliderGrid) {
        fun addLamp(x: Float, z: Float, armDirX: Float, armDirZ: Float) {
            mb.addCylinderY(x, 0f, 8.6f, z, 0.20f, 0.13f, 6, 0.30f, 0.33f, 0.38f, MeshBuilder.MAT_CHROME)
            val bx = x + armDirX * 2.2f
            val bz = z + armDirZ * 2.2f
            mb.addBoxMinMax(minOf(x, bx) - 0.1f, 8.4f, minOf(z, bz) - 0.1f, maxOf(x, bx) + 0.1f, 8.65f, maxOf(z, bz) + 0.1f, 0.30f, 0.33f, 0.38f, MeshBuilder.MAT_CHROME)
            // Bulb glows warmly at night!
            mb.addBoxMinMax(bx - 0.42f, 8.15f, bz - 0.42f, bx + 0.42f, 8.45f, bz + 0.42f, 1.0f, 0.88f, 0.58f, MeshBuilder.MAT_NIGHT_WINDOW)
            // Night-only warm ground glow pool on the asphalt!
            val poolR = 5.4f
            val yPool = 0.08f
            tr.addQuad(
                bx - poolR, yPool, bz - poolR,
                bx - poolR, yPool, bz + poolR,
                bx + poolR, yPool, bz + poolR,
                bx + poolR, yPool, bz - poolR,
                1.0f, 0.82f, 0.44f,
                MeshBuilder.MAT_NIGHT_HALO,
            )
            colliders.addBox(x, z, 0.35f, 0.35f, 8.6f, "streetlamp")
        }

        fun addTree(x: Float, z: Float, isPalm: Boolean) {
            val trunkH = if (isPalm) 7.5f else 4.2f
            mb.addCylinderY(x, 0f, trunkH, z, 0.38f, 0.24f, 6, 0.38f, 0.26f, 0.16f)
            if (isPalm) {
                for (i in 0..5) {
                    val a = (i * PI / 3.0).toFloat()
                    val ex = x + cos(a) * 3.2f
                    val ez = z + sin(a) * 3.2f
                    mb.addTri(x, trunkH + 0.4f, z, ex, trunkH - 0.6f, ez, x + cos(a + 0.4f) * 2.2f, trunkH + 0.1f, z + sin(a + 0.4f) * 2.2f, 0.16f, 0.52f, 0.18f)
                }
            } else {
                mb.addCylinderY(x, trunkH - 0.4f, trunkH + 3.8f, z, 2.8f, 0.6f, 7, 0.14f, 0.44f, 0.16f)
            }
            colliders.addBox(x, z, 0.55f, 0.55f, trunkH, "tree")
        }

        // Streetlamps along central N-S avenue
        for (z in -1380..900 step 95) {
            if (abs(z) < 28 || abs(z + 880) < 35 || abs(z - 880) < 28) continue
            addLamp(-12.2f, z.toFloat(), 1f, 0f)
            addLamp(12.2f, z.toFloat(), -1f, 0f)
            if (z % 190 == 0) {
                addTree(-18f, z + 35f, z > 650)
                addTree(18f, z + 35f, z > 650)
            }
        }
        // Streetlamps along central E-W avenue
        for (x in -1380..1380 step 95) {
            if (abs(x) < 28 || abs(x - 880) < 28 || abs(x + 880) < 28) continue
            addLamp(x.toFloat(), -12.2f, 0f, 1f)
            addLamp(x.toFloat(), 12.2f, 0f, -1f)
            if (x % 190 == 0) {
                addTree(x + 35f, -18f, false)
                addTree(x + 35f, 18f, false)
            }
        }
        // Coastal Goa palm trees lining the beach boulevard
        for (x in -760..760 step 64) {
            if (abs(x) < 30) continue
            addTree(x.toFloat(), 910f, true)
        }
    }

    private fun buildShowroomTurntable(mb: MeshBuilder) {
        // Sleek circular luxury dark slate turntable + glowing saffron/cyan rim ring for the Lobby 3D car preview!
        mb.addCylinderY(0f, -0.18f, 0.0f, 0f, 4.4f, 4.2f, 36, 0.08f, 0.10f, 0.14f, MeshBuilder.MAT_CHROME)
        mb.addCylinderY(0f, -0.04f, 0.01f, 0f, 4.52f, 4.52f, 36, 0.0f, 0.85f, 0.95f, MeshBuilder.MAT_HEADLIGHT, capTop = false)
        // Outer dark studio floor
        mb.addQuad(-40f, -0.20f, -40f, -40f, -0.20f, 40f, 40f, -0.20f, 40f, 40f, -0.20f, -40f, 0.04f, 0.05f, 0.08f)
    }
}
