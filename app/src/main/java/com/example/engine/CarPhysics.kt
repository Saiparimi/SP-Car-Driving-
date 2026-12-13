package com.example.engine

import com.example.vehicle.VehicleSpec
import com.example.world.TrafficAgent
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class DriveControls(
    val throttle: Float = 0f,   // 0..1
    val brake: Float = 0f,      // 0..1
    val steer: Float = 0f,      // -1 (right) .. +1 (left) in OpenGL +Z fwd / +X left
)

/**
 * Bulletproof vehicle dynamics & swept substep collision solver.
 * Guarantees cars NEVER pass through buildings, thin streetlamps, highway gantry poles,
 * India Gate piers, or AI traffic—even at 280+ km/h!
 */
class CarPhysics(var spec: VehicleSpec) {
    var x: Float = -4.5f // Left-hand Indian lane heading north (-Z) or south (+Z)
    var y: Float = 0f
    var z: Float = -120f
    var yawDeg: Float = 180f // Facing north towards Mumbai Skyline & India Gate!

    var vx: Float = 0f
    var vz: Float = 0f
    var speedMps: Float = 0f
    var steerAngleDeg: Float = 0f
    var wheelSpinDeg: Float = 0f
    var gearText: String = "N"
    var rpmFrac: Float = 0.14f
    var isBraking: Boolean = false
    var collisionImpacts: Int = 0
        private set

    private val nearby = ArrayList<WorldBoxCollider>(32)

    fun resetTo(nx: Float, nz: Float, nYawDeg: Float) {
        x = nx
        z = nz
        y = WorldMath.terrainHeight(nx, nz)
        yawDeg = nYawDeg
        vx = 0f
        vz = 0f
        speedMps = 0f
        steerAngleDeg = 0f
        isBraking = false
    }

    fun step(
        dt: Float,
        controls: DriveControls,
        colliders: SpatialColliderGrid?,
        traffic: List<TrafficAgent> = emptyList(),
    ) {
        val safeDt = dt.coerceIn(0f, 0.05f)
        if (safeDt <= 0f) return

        val yawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad)
        val rightZ = sin(yawRad)

        val fwdSpeed = vx * fwdX + vz * fwdZ
        val latSpeed = vx * rightX + vz * rightZ

        val maxSpeedMps = spec.topSpeedKmh / 3.6f
        val maxRevMps = 15f

        var newFwd = fwdSpeed
        isBraking = false

        if (controls.throttle > 0.05f) {
            // Smooth acceleration curve tapering near top speed
            val speedRatio = (abs(newFwd) / maxSpeedMps).coerceIn(0f, 1f)
            val accelGain = 1f - speedRatio * 0.62f
            newFwd += spec.accelMps2 * accelGain * controls.throttle * safeDt
        }

        if (controls.brake > 0.05f) {
            isBraking = true
            if (newFwd > 0.6f) {
                newFwd = max(0f, newFwd - spec.brakeMps2 * controls.brake * safeDt)
            } else {
                // Reverse gear
                newFwd = max(-maxRevMps, newFwd - spec.accelMps2 * 0.55f * controls.brake * safeDt)
            }
        }

        // Natural rolling resistance + aerodynamic drag
        val drag = (0.38f + 0.0022f * abs(newFwd) * abs(newFwd)) * safeDt
        if (abs(newFwd) <= drag && controls.throttle < 0.05f && controls.brake < 0.05f) {
            newFwd = 0f
        } else if (newFwd > 0f) {
            newFwd = max(0f, newFwd - drag)
        } else if (newFwd < 0f) {
            newFwd = min(0f, newFwd + drag)
        }
        newFwd = newFwd.coerceIn(-maxRevMps, maxSpeedMps)

        // Speed-sensitive steering smoothing
        val speedFactor = 1f - (abs(newFwd) / (maxSpeedMps * 1.15f)).coerceIn(0f, 0.65f)
        val targetSteer = controls.steer * spec.maxSteerDeg * speedFactor
        steerAngleDeg += (targetSteer - steerAngleDeg) * min(1f, safeDt * 11f)

        // Bicycle turning kinematics
        if (abs(newFwd) > 0.15f && abs(steerAngleDeg) > 0.2f) {
            val steerRad = Math.toRadians(steerAngleDeg.toDouble()).toFloat()
            val turnRate = (newFwd / spec.wheelbase) * kotlin.math.tan(steerRad)
            yawDeg = WorldMath.normalizeAngleDeg(yawDeg + Math.toDegrees(turnRate.toDouble()).toFloat() * safeDt)
        }

        // Recompute basis after yaw update & damp lateral tyre slip cleanly
        val newYawRad = Math.toRadians(yawDeg.toDouble()).toFloat()
        val nFwdX = sin(newYawRad)
        val nFwdZ = cos(newYawRad)
        val nRightX = -cos(newYawRad)
        val nRightZ = sin(newYawRad)
        val dampedLat = latSpeed * (1f - min(1f, safeDt * 9.5f))

        vx = nFwdX * newFwd + nRightX * dampedLat
        vz = nFwdZ * newFwd + nRightZ * dampedLat

        // Substepped swept movement (max 0.20m per substep -> ZERO tunneling through thin poles!)
        val moveX = vx * safeDt
        val moveZ = vz * safeDt
        val travel = hypot(moveX, moveZ)
        val subSteps = ceil(travel / 0.20f).toInt().coerceIn(1, 28)
        val stepDx = moveX / subSteps
        val stepDz = moveZ / subSteps

        val bodyR = spec.width * 0.46f
        val circleOffsets = floatArrayOf(-spec.length * 0.30f, 0f, spec.length * 0.30f)

        for (s in 0 until subSteps) {
            val prevX = x
            val prevZ = z
            var nextX = x + stepDx
            var nextZ = z + stepDz

            // Keep inside world limits
            val lim = WorldMath.WORLD_HALF - 18f
            if (nextX < -lim || nextX > lim) {
                nextX = nextX.coerceIn(-lim, lim)
                vx *= -0.25f
            }
            if (nextZ < -lim || nextZ > 1042f) { // Stop cleanly before deep ocean
                nextZ = nextZ.coerceIn(-lim, 1042f)
                vz *= -0.25f
            }

            if (colliders != null) {
                colliders.query(nextX, nextZ, spec.length * 0.7f + 2f, nearby)
                for (i in nearby.indices) {
                    val c = nearby[i]
                    for (off in circleOffsets) {
                        val px = nextX + nFwdX * off
                        val pz = nextZ + nFwdZ * off
                        val closestX = px.coerceIn(c.minX, c.maxX)
                        val closestZ = pz.coerceIn(c.minZ, c.maxZ)
                        val dx = px - closestX
                        val dz = pz - closestZ
                        val distSq = dx * dx + dz * dz
                        if (distSq < bodyR * bodyR) {
                            collisionImpacts++
                            if (distSq > 1e-6f) {
                                val dist = kotlin.math.sqrt(distSq)
                                val nx = dx / dist
                                val nz = dz / dist
                                val push = (bodyR - dist) + 0.01f
                                nextX += nx * push
                                nextZ += nz * push
                                // Cancel velocity into the obstacle & allow smooth wall sliding
                                val vn = vx * nx + vz * nz
                                if (vn < 0f) {
                                    vx -= nx * vn * 1.18f
                                    vz -= nz * vn * 1.18f
                                    vx *= 0.86f
                                    vz *= 0.86f
                                }
                            } else {
                                // Center entered thin obstacle: push strictly back to previous safe position!
                                nextX = prevX
                                nextZ = prevZ
                                vx *= -0.18f
                                vz *= -0.18f
                            }
                        }
                    }
                }
            }

            // Solid collision with live Indian AI traffic vehicles
            for (t in traffic) {
                val dx = nextX - t.x
                val dz = nextZ - t.z
                val minDist = bodyR + t.radius
                val distSq = dx * dx + dz * dz
                if (distSq < minDist * minDist && distSq > 1e-5f) {
                    val dist = kotlin.math.sqrt(distSq)
                    val nx = dx / dist
                    val nz = dz / dist
                    val push = (minDist - dist) + 0.02f
                    nextX += nx * push
                    nextZ += nz * push
                    val vn = vx * nx + vz * nz
                    if (vn < 0f) {
                        vx -= nx * vn * 1.15f
                        vz -= nz * vn * 1.15f
                        vx *= 0.78f
                        vz *= 0.78f
                    }
                    collisionImpacts++
                }
            }

            x = nextX
            z = nextZ
        }

        // Smooth terrain elevation tracking
        val targetY = WorldMath.terrainHeight(x, z)
        y += (targetY - y) * min(1f, safeDt * 18f)

        // Update speed, wheel spin, automatic gear & RPM for 3D dashboard
        val signedSpeed = vx * nFwdX + vz * nFwdZ
        speedMps = abs(signedSpeed)
        val circ = (2.0 * PI * spec.wheelRadius).toFloat().coerceAtLeast(0.5f)
        wheelSpinDeg = (wheelSpinDeg + (signedSpeed * safeDt / circ) * 360f) % 360f

        val kmh = speedMps * 3.6f
        if (signedSpeed < -0.5f) {
            gearText = "R"
            rpmFrac = (0.20f + (kmh / 55f) * 0.68f).coerceIn(0.18f, 0.95f)
        } else if (kmh < 1.5f) {
            gearText = if (controls.throttle > 0.1f) "1" else "N"
            rpmFrac = 0.14f + controls.throttle * 0.25f
        } else {
            val gearSpan = (spec.topSpeedKmh / 6f).coerceAtLeast(22f)
            val gear = (kmh / gearSpan).toInt().coerceIn(0, 5) + 1
            gearText = gear.toString()
            val lowKmh = (gear - 1) * gearSpan
            val gearFrac = ((kmh - lowKmh) / gearSpan).coerceIn(0f, 1f)
            rpmFrac = (0.28f + gearFrac * 0.68f).coerceIn(0.22f, 0.98f)
        }
    }
}
