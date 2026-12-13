package com.example.world

import com.example.engine.GpuMesh
import com.example.engine.MeshBuilder
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

enum class TrafficType {
    AUTO_RICKSHAW,
    INDIAN_TRUCK,
    CITY_BUS,
    COMPACT_CAR,
}

data class TrafficRoute(
    val points: List<Pair<Float, Float>>,
)

class TrafficAgent(
    val type: TrafficType,
    val route: TrafficRoute,
    var segIdx: Int,
    var segT: Float,
    val baseSpeedMps: Float,
    val colorRgb: FloatArray,
    var x: Float = 0f,
    var z: Float = 0f,
    var yawDeg: Float = 0f,
    val radius: Float = 1.6f,
)

class TrafficGpuMeshes(
    val meshes: Map<TrafficType, GpuMesh>,
) {
    fun release() {
        meshes.values.forEach { it.release() }
    }
}

/**
 * Live left-hand Indian road traffic (Auto-Rickshaws, Colorful Highway Trucks, City Buses, & Sedans)
 * patrolling Central Highways, Inner Ring, Jaipur Bazaar, Bengaluru Tech Expressway, and Outer Ring.
 */
class IndianTraffic {
    val agents: List<TrafficAgent>

    init {
        val routes = buildRoutes()
        val list = ArrayList<TrafficAgent>(36)
        val carColors = arrayOf(
            floatArrayOf(0.92f, 0.93f, 0.95f),
            floatArrayOf(0.84f, 0.16f, 0.18f),
            floatArrayOf(0.14f, 0.42f, 0.80f),
            floatArrayOf(0.96f, 0.72f, 0.12f),
            floatArrayOf(0.20f, 0.62f, 0.54f),
        )

        fun spawnOn(routeIdx: Int, count: Int, types: Array<TrafficType>, speedRange: ClosedFloatingPointRange<Float>) {
            val r = routes[routeIdx]
            for (i in 0 until count) {
                val frac = i.toFloat() / count
                val seg = (frac * r.points.size).toInt().coerceIn(0, r.points.lastIndex)
                val t = (frac * r.points.size) - seg
                val tp = types[i % types.size]
                val speed = speedRange.start + (speedRange.endInclusive - speedRange.start) * ((i * 37 % 10) / 10f)
                val col = when (tp) {
                    TrafficType.AUTO_RICKSHAW -> floatArrayOf(0.08f, 0.56f, 0.24f)
                    TrafficType.INDIAN_TRUCK -> floatArrayOf(0.92f, 0.44f, 0.10f)
                    TrafficType.CITY_BUS -> floatArrayOf(0.76f, 0.12f, 0.16f)
                    TrafficType.COMPACT_CAR -> carColors[i % carColors.size]
                }
                val rad = when (tp) {
                    TrafficType.AUTO_RICKSHAW -> 1.1f
                    TrafficType.COMPACT_CAR -> 1.6f
                    TrafficType.INDIAN_TRUCK, TrafficType.CITY_BUS -> 2.4f
                }
                val a = TrafficAgent(tp, r, seg, t, speed, col, radius = rad)
                updateAgentPosition(a, 0f)
                list.add(a)
            }
        }

        // Central Mumbai <-> Delhi <-> Goa highway (Left-hand driving lanes!)
        spawnOn(0, 8, arrayOf(TrafficType.COMPACT_CAR, TrafficType.AUTO_RICKSHAW, TrafficType.CITY_BUS, TrafficType.INDIAN_TRUCK), 11f..19f)
        // Central Bengaluru <-> Mumbai <-> Jaipur highway
        spawnOn(1, 8, arrayOf(TrafficType.AUTO_RICKSHAW, TrafficType.COMPACT_CAR, TrafficType.INDIAN_TRUCK, TrafficType.CITY_BUS), 11f..19f)
        // Inner Ring Expressway (clockwise & counter-clockwise loops)
        spawnOn(2, 10, arrayOf(TrafficType.INDIAN_TRUCK, TrafficType.COMPACT_CAR, TrafficType.CITY_BUS), 15f..24f)
        // Outer Expressways (high-speed NH-48 highway traffic)
        spawnOn(3, 8, arrayOf(TrafficType.INDIAN_TRUCK, TrafficType.COMPACT_CAR, TrafficType.CITY_BUS), 18f..27f)

        agents = list
    }

    private fun buildRoutes(): List<TrafficRoute> {
        // Left-hand traffic rule in India:
        // Going +Z (south): stay on +X lane (+4.5m); going -Z (north): stay on -X lane (-4.5m)
        // Going +X (east): stay on -Z lane (-4.5m); going -X (west): stay on +Z lane (+4.5m)
        val nsHighway = TrafficRoute(
            listOf(
                Pair(4.8f, -1420f), Pair(4.8f, 860f),
                Pair(-4.8f, 860f), Pair(-4.8f, -1420f),
            ),
        )
        val ewHighway = TrafficRoute(
            listOf(
                Pair(-1420f, -4.8f), Pair(1420f, -4.8f),
                Pair(1420f, 4.8f), Pair(-1420f, 4.8f),
            ),
        )
        val innerRing = TrafficRoute(
            listOf(
                Pair(-884f, -884f), Pair(884f, -884f),
                Pair(884f, 884f), Pair(-884f, 884f),
            ),
        )
        val outerRing = TrafficRoute(
            listOf(
                Pair(-1504f, -1504f), Pair(1504f, -1504f),
                Pair(1504f, 884f), Pair(-1504f, 884f),
            ),
        )
        return listOf(nsHighway, ewHighway, innerRing, outerRing)
    }

    fun update(dt: Float, playerX: Float, playerZ: Float) {
        val safeDt = dt.coerceIn(0f, 0.05f)
        for (a in agents) {
            // Yield gently if directly in front of player car
            val distToPlayer = hypot(a.x - playerX, a.z - playerZ)
            val speedScale = if (distToPlayer < 8.5f) 0.15f else 1f
            updateAgentPosition(a, safeDt * speedScale)
        }
    }

    private fun updateAgentPosition(a: TrafficAgent, dt: Float) {
        val pts = a.route.points
        val p0 = pts[a.segIdx]
        val nextIdx = (a.segIdx + 1) % pts.size
        val p1 = pts[nextIdx]
        val dx = p1.first - p0.first
        val dz = p1.second - p0.second
        val len = hypot(dx, dz).coerceAtLeast(1f)

        a.segT += (a.baseSpeedMps * dt) / len
        while (a.segT >= 1f) {
            a.segT -= 1f
            a.segIdx = (a.segIdx + 1) % pts.size
        }

        val c0 = pts[a.segIdx]
        val c1 = pts[(a.segIdx + 1) % pts.size]
        a.x = c0.first + (c1.first - c0.first) * a.segT
        a.z = c0.second + (c1.second - c0.second) * a.segT
        a.yawDeg = (atan2((c1.first - c0.first).toDouble(), (c1.second - c0.second).toDouble()) * 180.0 / PI).toFloat()
    }

    companion object {
        fun buildGpuMeshes(): TrafficGpuMeshes {
            val map = HashMap<TrafficType, GpuMesh>()
            map[TrafficType.AUTO_RICKSHAW] = buildAutoRickshaw().uploadToGpu()
            map[TrafficType.INDIAN_TRUCK] = buildIndianTruck().uploadToGpu()
            map[TrafficType.CITY_BUS] = buildCityBus().uploadToGpu()
            map[TrafficType.COMPACT_CAR] = buildCompactTrafficCar().uploadToGpu()
            return TrafficGpuMeshes(map)
        }

        private fun buildAutoRickshaw(): MeshBuilder {
            val mb = MeshBuilder(1024)
            // Classic Indian Green body + Yellow canopy roof + single front headlamp
            mb.addBoxMinMax(-0.68f, 0.28f, -1.25f, 0.68f, 0.92f, 1.15f, 0.08f, 0.56f, 0.24f, MeshBuilder.MAT_PAINT)
            mb.addBoxMinMax(-0.64f, 0.92f, -1.18f, 0.64f, 1.66f, 0.85f, 0.96f, 0.80f, 0.10f, MeshBuilder.MAT_MATTE)
            // Windshield
            mb.addBoxMinMax(-0.58f, 0.95f, 0.84f, 0.58f, 1.54f, 0.92f, 0.14f, 0.20f, 0.28f, MeshBuilder.MAT_GLASS)
            // Front round headlamp + rear brake lights
            mb.addCylinderZ(0f, 0.72f, 1.14f, 1.22f, 0.14f, 10, 1.0f, 0.96f, 0.80f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(-0.58f, 0.52f, -1.29f, -0.34f, 0.70f, -1.24f, 0.95f, 0.10f, 0.10f, MeshBuilder.MAT_TAILLIGHT)
            mb.addBoxMinMax(0.34f, 0.52f, -1.29f, 0.58f, 0.70f, -1.24f, 0.95f, 0.10f, 0.10f, MeshBuilder.MAT_TAILLIGHT)
            // 3 wheels
            mb.addCylinderX(-0.14f, 0.14f, 0.26f, 0.92f, 0.26f, 12, 0.08f, 0.08f, 0.09f)
            mb.addCylinderX(-0.74f, -0.52f, 0.26f, -0.82f, 0.26f, 12, 0.08f, 0.08f, 0.09f)
            mb.addCylinderX(0.52f, 0.74f, 0.26f, -0.82f, 0.26f, 12, 0.08f, 0.08f, 0.09f)
            return mb
        }

        private fun buildIndianTruck(): MeshBuilder {
            val mb = MeshBuilder(1200)
            // Colorful Indian highway truck cab + decorated cargo body
            mb.addBoxMinMax(-1.12f, 0.55f, 1.45f, 1.12f, 2.55f, 3.25f, 0.94f, 0.48f, 0.10f, MeshBuilder.MAT_PAINT)
            mb.addBoxMinMax(-1.05f, 1.55f, 3.22f, 1.05f, 2.35f, 3.29f, 0.15f, 0.22f, 0.30f, MeshBuilder.MAT_GLASS)
            // Cargo box with saffron/green/blue stripe
            mb.addBoxMinMax(-1.18f, 0.72f, -3.35f, 1.18f, 2.95f, 1.38f, 0.78f, 0.58f, 0.26f)
            mb.addBoxMinMax(-1.20f, 1.50f, -3.36f, 1.20f, 1.95f, 1.39f, 0.14f, 0.62f, 0.34f)
            // Headlights & taillights
            mb.addBoxMinMax(-0.92f, 0.85f, 3.24f, -0.52f, 1.15f, 3.31f, 1.0f, 0.96f, 0.82f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(0.52f, 0.85f, 3.24f, 0.92f, 1.15f, 3.31f, 1.0f, 0.96f, 0.82f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(-0.98f, 0.82f, -3.39f, -0.52f, 1.08f, -3.33f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            mb.addBoxMinMax(0.52f, 0.82f, -3.39f, 0.98f, 1.08f, -3.33f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            for (z in floatArrayOf(2.2f, -1.6f, -2.6f)) {
                mb.addCylinderX(-1.22f, -0.92f, 0.48f, z, 0.48f, 12, 0.07f, 0.07f, 0.08f)
                mb.addCylinderX(0.92f, 1.22f, 0.48f, z, 0.48f, 12, 0.07f, 0.07f, 0.08f)
            }
            return mb
        }

        private fun buildCityBus(): MeshBuilder {
            val mb = MeshBuilder(1200)
            // Classic Indian red state city bus with glowing night windows
            mb.addBoxMinMax(-1.20f, 0.50f, -4.2f, 1.20f, 2.95f, 4.2f, 0.78f, 0.14f, 0.16f, MeshBuilder.MAT_PAINT)
            mb.addBoxMinMax(-1.22f, 1.55f, -3.8f, 1.22f, 2.48f, 3.9f, 1.0f, 0.88f, 0.56f, MeshBuilder.MAT_NIGHT_WINDOW)
            mb.addBoxMinMax(-0.95f, 0.75f, 4.18f, -0.55f, 1.05f, 4.25f, 1.0f, 0.96f, 0.82f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(0.55f, 0.75f, 4.18f, 0.95f, 1.05f, 4.25f, 1.0f, 0.96f, 0.82f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(-0.98f, 0.80f, -4.25f, -0.52f, 1.12f, -4.18f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            mb.addBoxMinMax(0.52f, 0.80f, -4.25f, 0.98f, 1.12f, -4.18f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            for (z in floatArrayOf(2.6f, -2.5f)) {
                mb.addCylinderX(-1.24f, -0.94f, 0.48f, z, 0.48f, 12, 0.07f, 0.07f, 0.08f)
                mb.addCylinderX(0.94f, 1.24f, 0.48f, z, 0.48f, 12, 0.07f, 0.07f, 0.08f)
            }
            return mb
        }

        private fun buildCompactTrafficCar(): MeshBuilder {
            val mb = MeshBuilder(1200)
            // Clean tapered compact sedan/hatch for AI traffic
            mb.addBoxMinMax(-0.84f, 0.28f, -2.05f, 0.84f, 0.94f, 2.05f, 0.90f, 0.92f, 0.95f, MeshBuilder.MAT_PAINT)
            mb.addBoxMinMax(-0.74f, 0.94f, -1.15f, 0.74f, 1.48f, 0.75f, 0.14f, 0.18f, 0.24f, MeshBuilder.MAT_GLASS)
            mb.addBoxMinMax(-0.76f, 1.44f, -1.10f, 0.76f, 1.52f, 0.70f, 0.90f, 0.92f, 0.95f, MeshBuilder.MAT_PAINT)
            mb.addBoxMinMax(-0.72f, 0.56f, 2.03f, -0.40f, 0.74f, 2.10f, 1.0f, 0.96f, 0.86f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(0.40f, 0.56f, 2.03f, 0.72f, 0.74f, 2.10f, 1.0f, 0.96f, 0.86f, MeshBuilder.MAT_HEADLIGHT)
            mb.addBoxMinMax(-0.74f, 0.58f, -2.10f, -0.40f, 0.76f, -2.03f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            mb.addBoxMinMax(0.40f, 0.58f, -2.10f, 0.74f, 0.76f, -2.03f, 0.95f, 0.08f, 0.08f, MeshBuilder.MAT_TAILLIGHT)
            for (z in floatArrayOf(1.25f, -1.25f)) {
                mb.addCylinderX(-0.88f, -0.66f, 0.32f, z, 0.32f, 12, 0.08f, 0.08f, 0.09f)
                mb.addCylinderX(0.66f, 0.88f, 0.32f, z, 0.32f, 12, 0.08f, 0.08f, 0.09f)
            }
            return mb
        }
    }
}
