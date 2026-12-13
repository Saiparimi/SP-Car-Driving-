package com.example.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class TimeOfDay(val label: String, val nightFactor: Float, val sunsetFactor: Float) {
    DAY("Day", 0.0f, 0.0f),
    SUNSET("Sunset", 0.35f, 1.0f),
    NIGHT("Night", 1.0f, 0.0f),
}

enum class CameraMode(val label: String) {
    CHASE("Chase"),
    COCKPIT("Interior"),
    HOOD("Bonnet"),
    ORBIT("Orbit"),
}

enum class GraphicsQuality(val label: String, val drawDistance: Float) {
    ECO("Smooth", 520f),
    HIGH("Ultra", 900f),
}

data class WorldBoxCollider(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float,
    val maxY: Float = 20f,
    val tag: String = "obstacle",
)

data class GpsLandmark(
    val id: String,
    val name: String,
    val district: String,
    val x: Float,
    val z: Float,
    val spawnYawDeg: Float,
    val accentHex: Long,
)

/**
 * Spatial hash grid (32m cells) for O(1) collision queries against thousands of world obstacles.
 * Eliminates both tunneling lag and per-frame full-list scans.
 */
class SpatialColliderGrid(private val cellSize: Float = 32f) {
    private val grid = HashMap<Long, ArrayList<WorldBoxCollider>>(1024)
    private val all = ArrayList<WorldBoxCollider>(2048)

    val size: Int get() = all.size

    private fun key(cx: Int, cz: Int): Long = (cx.toLong() shl 32) or (cz.toLong() and 0xFFFFFFFFL)

    fun clear() {
        grid.clear()
        all.clear()
    }

    fun add(collider: WorldBoxCollider) {
        all.add(collider)
        val x0 = floor(collider.minX / cellSize).toInt()
        val x1 = floor(collider.maxX / cellSize).toInt()
        val z0 = floor(collider.minZ / cellSize).toInt()
        val z1 = floor(collider.maxZ / cellSize).toInt()
        for (cx in x0..x1) {
            for (cz in z0..z1) {
                grid.getOrPut(key(cx, cz)) { ArrayList(4) }.add(collider)
            }
        }
    }

    fun addBox(cx: Float, cz: Float, halfW: Float, halfD: Float, maxY: Float = 20f, tag: String = "obstacle") {
        add(WorldBoxCollider(cx - halfW, cx + halfW, cz - halfD, cz + halfD, maxY, tag))
    }

    fun query(x: Float, z: Float, radius: Float, out: ArrayList<WorldBoxCollider>) {
        out.clear()
        val x0 = floor((x - radius) / cellSize).toInt()
        val x1 = floor((x + radius) / cellSize).toInt()
        val z0 = floor((z - radius) / cellSize).toInt()
        val z1 = floor((z + radius) / cellSize).toInt()
        for (cx in x0..x1) {
            for (cz in z0..z1) {
                val bucket = grid[key(cx, cz)] ?: continue
                for (i in bucket.indices) {
                    val c = bucket[i]
                    if (c.maxX >= x - radius && c.minX <= x + radius &&
                        c.maxZ >= z - radius && c.minZ <= z + radius
                    ) {
                        out.add(c)
                    }
                }
            }
        }
    }
}

object WorldMath {
    const val WORLD_HALF = 2000f

    val landmarks: List<GpsLandmark> = listOf(
        GpsLandmark("mumbai", "Marine Drive Skyline", "Mumbai", 0f, -120f, 0f, 0xFF00D4FF),
        GpsLandmark("delhi", "India Gate Boulevard", "New Delhi", 0f, -880f, 0f, 0xFFFF9933),
        GpsLandmark("jaipur", "Pink City Bazaar", "Jaipur", 880f, 0f, 90f, 0xFFFF5E7E),
        GpsLandmark("bengaluru", "Tech Ring Expressway", "Bengaluru", -880f, 0f, -90f, 0xFF38EF7D),
        GpsLandmark("goa", "Goa Coastal Lighthouse", "Goa", 0f, 920f, 180f, 0xFFFFD166),
        GpsLandmark("ghats", "Western Ghats Village", "Sahyadri", -1150f, -980f, 45f, 0xFFA78BFA),
        GpsLandmark("toll", "NH-48 Grand Toll Plaza", "Expressway", 1280f, -920f, -45f, 0xFF06D6A0),
        GpsLandmark("harbor", "Arabian Sea Pier", "Port Town", 940f, 940f, 135f, 0xFF60A5FA),
    )

    /**
     * Smooth height function that stays strictly flat (y = 0) across all roads, expressways,
     * urban districts, and coastal plains, and rises into scenic Western Ghats hills in outer corners.
     */
    fun terrainHeight(x: Float, z: Float): Float {
        // Keep central 2x2km road corridors and city blocks flat at y = 0 for clean asphalt & zero Z-fighting
        if (abs(x) < 115f || abs(z) < 115f) return 0f
        if (abs(abs(x) - 880f) < 95f || abs(abs(z) - 880f) < 95f) return 0f
        if (abs(abs(x) - 1500f) < 75f || abs(abs(z) - 1500f) < 75f) return 0f
        if (z > 1060f) return -0.35f // Sea / beach apron

        // Gentle scenic hills in the outer mountainous quadrants
        val dx = max(0f, abs(x) - 1100f)
        val dz = max(0f, abs(z) - 1100f)
        val hillBlend = min(1f, (dx + dz) / 700f)
        if (hillBlend <= 0.001f) return 0f
        val wave = (sin(x * 0.0045f) * cos(z * 0.0045f) + 0.5f * sin((x + z) * 0.0028f) + 1.2f)
        return (wave * 18f * hillBlend * hillBlend).coerceAtLeast(0f)
    }

    fun clamp(v: Float, lo: Float, hi: Float): Float = max(lo, min(hi, v))

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a < -180f) a += 360f
        return a
    }
}
