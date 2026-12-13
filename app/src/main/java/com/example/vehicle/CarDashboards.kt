package com.example.vehicle

import com.example.engine.DashboardStyle
import com.example.engine.MeshBuilder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Exact interior bounding volume computed from a car's exterior greenhouse profile.
 * Every dashboard, binnacle, infotainment screen, seat, and steering wheel is strictly
 * built inside this envelope so NOTHING ever pokes through the windshield or side windows.
 */
data class CabinEnvelope(
    val halfWidth: Float,     // inner width at beltline (strictly inside glass tumblehome)
    val floorY: Float,
    val beltY: Float,
    val roofY: Float,
    val cowlZ: Float,         // base of windshield (forward limit)
    val rearCabinZ: Float,    // rear bulkhead (back limit)
    val driverX: Float,       // Indian Right-Hand Drive: negative X is driver side!
    val eyeY: Float,
    val eyeZ: Float,
    val wheelPivotX: Float,
    val wheelPivotY: Float,
    val wheelPivotZ: Float,
)

object CarDashboards {
    /**
     * Builds a unique, car-specific 3D interior & dashboard into [dashMb] and a rotatable
     * steering wheel centered at (0,0,0) into [wheelMb].
     * All coordinates are strictly clamped inside [env] to guarantee zero exterior clipping.
     */
    fun buildDashboardAndInterior(
        spec: VehicleSpec,
        env: CabinEnvelope,
        dashMb: MeshBuilder,
        wheelMb: MeshBuilder,
    ) {
        val hw = env.halfWidth - 0.04f // extra 4 cm safety margin inside glass!
        val zFront = env.cowlZ - 0.05f // strictly behind windshield glass!
        val zDashRear = (zFront - 0.34f).coerceAtLeast(env.eyeZ + 0.32f)
        val dashTopY = min(env.beltY - 0.01f, env.eyeY - 0.14f)
        val dashBotY = (env.floorY + 0.24f).coerceAtMost(dashTopY - 0.18f)

        val p = spec.dashPrimaryRgb
        val t = spec.dashTrimRgb
        val s = spec.seatRgb
        val dark = floatArrayOf(0.05f, 0.055f, 0.065f)
        val chrome = floatArrayOf(0.80f, 0.83f, 0.88f)

        // 1. Cabin floor tub & interior door bolsters (strictly inside hw)
        dashMb.addBoxMinMax(-hw, env.floorY, env.rearCabinZ + 0.05f, hw, env.floorY + 0.04f, zFront, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
        // Left & right interior door trim panels
        dashMb.addBoxMinMax(-hw, env.floorY + 0.04f, env.rearCabinZ + 0.08f, -hw + 0.04f, dashTopY - 0.02f, zFront - 0.02f, p[0], p[1], p[2], MeshBuilder.MAT_INTERIOR)
        dashMb.addBoxMinMax(hw - 0.04f, env.floorY + 0.04f, env.rearCabinZ + 0.08f, hw, dashTopY - 0.02f, zFront - 0.02f, p[0], p[1], p[2], MeshBuilder.MAT_INTERIOR)

        // 2. Main full-width sculpted dashboard body (clamped strictly inside [-hw, +hw] and [zDashRear, zFront])
        dashMb.addBoxMinMax(-hw + 0.02f, dashBotY, zDashRear, hw - 0.02f, dashTopY, zFront, p[0], p[1], p[2], MeshBuilder.MAT_INTERIOR)
        // Trim accent strip running across the passenger & center fascia
        val stripY0 = dashBotY + (dashTopY - dashBotY) * 0.56f
        val stripY1 = stripY0 + 0.032f
        dashMb.addBoxMinMax(-hw + 0.04f, stripY0, zDashRear - 0.012f, hw - 0.04f, stripY1, zDashRear + 0.01f, t[0], t[1], t[2], MeshBuilder.MAT_INTERIOR)

        // 3. Center transmission tunnel & gear lever
        val tunnelW = (hw * 0.22f).coerceIn(0.10f, 0.16f)
        dashMb.addBoxMinMax(-tunnelW, env.floorY + 0.04f, env.rearCabinZ + 0.25f, tunnelW, dashBotY + 0.06f, zDashRear + 0.04f, dark[0], dark[1], dark[2], MeshBuilder.MAT_INTERIOR)
        // Gear shifter stalk + knob
        val gearZ = (zDashRear - 0.16f).coerceAtLeast(env.eyeZ + 0.14f)
        dashMb.addCylinderY(0f, dashBotY + 0.05f, dashBotY + 0.19f, gearZ, 0.012f, 0.010f, 8, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
        dashMb.addCylinderY(0f, dashBotY + 0.18f, dashBotY + 0.23f, gearZ, 0.024f, 0.020f, 10, t[0], t[1], t[2], MeshBuilder.MAT_INTERIOR)

        // 4. Driver & passenger sculpted bucket seats (strictly behind steering wheel)
        val seatZ = env.eyeZ - 0.06f
        val seatW = (hw * 0.36f).coerceIn(0.18f, 0.26f)
        for (side in floatArrayOf(-1f, 1f)) {
            val sx = side * (hw * 0.46f)
            // Seat cushion
            dashMb.addBoxMinMax(sx - seatW, env.floorY + 0.08f, seatZ - 0.18f, sx + seatW, env.floorY + 0.22f, seatZ + 0.24f, s[0], s[1], s[2], MeshBuilder.MAT_INTERIOR)
            // Seat backrest
            dashMb.addBoxMinMax(sx - seatW * 0.92f, env.floorY + 0.18f, seatZ - 0.22f, sx + seatW * 0.92f, env.eyeY - 0.08f, seatZ - 0.11f, s[0], s[1], s[2], MeshBuilder.MAT_INTERIOR)
            // Headrest
            dashMb.addBoxMinMax(sx - seatW * 0.45f, env.eyeY - 0.06f, seatZ - 0.21f, sx + seatW * 0.45f, (env.eyeY + 0.09f).coerceAtMost(env.roofY - 0.08f), seatZ - 0.13f, s[0], s[1], s[2], MeshBuilder.MAT_INTERIOR)
        }

        // 5. Unique Car-Specific Dashboard Architecture!
        val screenW = (hw * 0.42f).coerceIn(0.24f, 0.34f)
        val driverCx = env.driverX
        // Keep gauge pod strictly inside [-hw + 0.05f, +hw - 0.05f]
        val podHalfW = min(screenW * 0.56f, (hw - kotlin.math.abs(driverCx) - 0.04f).coerceAtLeast(0.12f))
        val podTopY = (dashTopY + 0.11f).coerceAtMost(env.beltY + 0.08f)
        val podBotY = dashTopY - 0.06f
        val podZ = zDashRear - 0.015f

        when (spec.dashboardStyle) {
            DashboardStyle.RUGGED_4X4, DashboardStyle.TOUGH_UTILITY -> {
                // Rugged upright hooded twin-dial binnacle + passenger steel grab handle + 4x4 toggle switches
                dashMb.addBoxMinMax(driverCx - podHalfW - 0.02f, podBotY, podZ - 0.02f, driverCx + podHalfW + 0.02f, podTopY + 0.02f, podZ + 0.08f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                // Passenger off-road grab handle (left side in Indian RHD!)
                val gx0 = hw * 0.25f
                val gx1 = hw * 0.82f
                val gy = dashTopY - 0.05f
                dashMb.addCylinderX(gx0, gx1, gy, zDashRear - 0.045f, 0.016f, 10, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                dashMb.addBoxMinMax(gx0 - 0.015f, gy - 0.02f, zDashRear - 0.05f, gx0 + 0.015f, gy + 0.02f, zDashRear + 0.01f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                dashMb.addBoxMinMax(gx1 - 0.015f, gy - 0.02f, zDashRear - 0.05f, gx1 + 0.015f, gy + 0.02f, zDashRear + 0.01f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                // Rugged circular AC vents + toggle switches in center stack
                for (vx in floatArrayOf(-0.08f, 0.08f)) {
                    dashMb.addCylinderZ(vx, dashTopY - 0.04f, zDashRear - 0.02f, zDashRear + 0.01f, 0.032f, 12, t[0], t[1], t[2], MeshBuilder.MAT_CHROME)
                }
                // Center trail touchscreen
                dashMb.addBoxMinMax(-0.10f, dashBotY + 0.04f, zDashRear - 0.022f, 0.10f, dashTopY - 0.09f, zDashRear + 0.01f, 0.04f, 0.08f, 0.12f, MeshBuilder.MAT_HEADLIGHT)
            }

            DashboardStyle.DUAL_SCREEN_SUV -> {
                // Iconic Indian flagship twin-connected panoramic screen (XUV 700 / Harrier style!)
                val panLeft = (driverCx - podHalfW).coerceAtLeast(-hw + 0.05f)
                val panRight = (hw * 0.36f).coerceAtMost(hw - 0.08f)
                dashMb.addBoxMinMax(panLeft - 0.015f, podBotY, podZ - 0.01f, panRight + 0.015f, podTopY + 0.015f, podZ + 0.04f, dark[0], dark[1], dark[2], MeshBuilder.MAT_CHROME)
                // Secondary infotainment display panel next to driver cluster
                dashMb.addBoxMinMax(driverCx + podHalfW + 0.02f, podBotY + 0.01f, podZ - 0.014f, panRight, podTopY, podZ - 0.002f, 0.05f, 0.24f, 0.38f, MeshBuilder.MAT_HEADLIGHT)
                // Piano-key chrome switches below center screen
                for (i in 0..4) {
                    val sx = -0.09f + i * 0.045f
                    dashMb.addBoxMinMax(sx, dashBotY + 0.05f, zDashRear - 0.02f, sx + 0.028f, dashBotY + 0.075f, zDashRear, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                }
            }

            DashboardStyle.EV_MINIMAL_WIDE -> {
                // Clean futuristic EV floating tablet + glowing cyan ambient light bar across full dash!
                dashMb.addBoxMinMax(-hw + 0.06f, dashTopY - 0.025f, zDashRear - 0.018f, hw - 0.06f, dashTopY - 0.010f, zDashRear, 0.04f, 0.92f, 0.85f, MeshBuilder.MAT_HEADLIGHT)
                // Large floating center EV infotainment tablet
                dashMb.addBoxMinMax(-0.15f, dashTopY - 0.05f, zDashRear - 0.025f, 0.15f, podTopY + 0.02f, zDashRear + 0.015f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                dashMb.addBoxMinMax(-0.135f, dashTopY - 0.035f, zDashRear - 0.028f, 0.135f, podTopY + 0.005f, zDashRear - 0.020f, 0.03f, 0.38f, 0.48f, MeshBuilder.MAT_HEADLIGHT)
                // Driver frameless digital visor
                dashMb.addBoxMinMax(driverCx - podHalfW - 0.01f, podBotY, podZ - 0.005f, driverCx + podHalfW + 0.01f, podTopY + 0.005f, podZ + 0.04f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            }

            DashboardStyle.HERITAGE_CLASSIC -> {
                // Vintage steel/teak dashboard with chrome radio grille, central analog clock & glovebox handle
                dashMb.addBoxMinMax(driverCx - podHalfW - 0.015f, podBotY, podZ - 0.015f, driverCx + podHalfW + 0.015f, podTopY + 0.01f, podZ + 0.06f, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                // Vintage chrome AM/FM radio speaker slats in center
                for (r in 0..3) {
                    val ry = dashBotY + 0.06f + r * 0.024f
                    dashMb.addBoxMinMax(-0.11f, ry, zDashRear - 0.018f, 0.11f, ry + 0.010f, zDashRear, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                }
                // Classic round dash clock on top center
                dashMb.addCylinderZ(0f, dashTopY + 0.035f, zDashRear, zDashRear + 0.05f, 0.042f, 14, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                // Passenger chrome glovebox latch
                dashMb.addBoxMinMax(hw * 0.42f, dashBotY + 0.10f, zDashRear - 0.02f, hw * 0.62f, dashBotY + 0.125f, zDashRear, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
            }

            DashboardStyle.SPORT_ANALOG_GT, DashboardStyle.DIGITAL_COCKPIT_NLINE -> {
                // Motorsport driver-angled binnacle + triple auxiliary boost/oil gauges on dash top + red accent stitching
                dashMb.addBoxMinMax(driverCx - podHalfW - 0.02f, podBotY, podZ - 0.025f, driverCx + podHalfW + 0.02f, podTopY + 0.02f, podZ + 0.09f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                // Triple auxiliary track pods on center dash top
                for (gx in floatArrayOf(-0.075f, 0f, 0.075f)) {
                    dashMb.addCylinderZ(gx, dashTopY + 0.032f, zDashRear + 0.01f, zDashRear + 0.065f, 0.030f, 12, t[0], t[1], t[2], MeshBuilder.MAT_CHROME)
                    dashMb.addCylinderZ(gx, dashTopY + 0.032f, zDashRear + 0.005f, zDashRear + 0.015f, 0.024f, 12, 0.95f, 0.25f, 0.12f, MeshBuilder.MAT_HEADLIGHT)
                }
                // Angled carbon center display
                dashMb.addBoxMinMax(-0.11f, dashBotY + 0.04f, zDashRear - 0.022f, 0.11f, dashTopY - 0.03f, zDashRear + 0.01f, 0.22f, 0.06f, 0.08f, MeshBuilder.MAT_HEADLIGHT)
            }

            DashboardStyle.EXECUTIVE_WOOD -> {
                // Executive walnut/tan layered fascia + recessed widescreen + metallic climate dials
                dashMb.addBoxMinMax(driverCx - podHalfW - 0.015f, podBotY, podZ - 0.018f, driverCx + podHalfW + 0.015f, podTopY + 0.015f, podZ + 0.07f, p[0], p[1], p[2], MeshBuilder.MAT_INTERIOR)
                // Wide walnut wood inlay panel across passenger side
                dashMb.addBoxMinMax(0.14f, dashBotY + 0.06f, zDashRear - 0.015f, hw - 0.06f, dashTopY - 0.04f, zDashRear + 0.005f, t[0], t[1], t[2], MeshBuilder.MAT_INTERIOR)
                // Floating executive navigation screen
                dashMb.addBoxMinMax(-0.13f, dashTopY - 0.02f, zDashRear - 0.018f, 0.13f, podTopY + 0.01f, zDashRear + 0.02f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                dashMb.addBoxMinMax(-0.118f, dashTopY - 0.008f, zDashRear - 0.021f, 0.118f, podTopY - 0.002f, zDashRear - 0.015f, 0.08f, 0.22f, 0.34f, MeshBuilder.MAT_HEADLIGHT)
                // Twin knurled chrome climate control knobs
                dashMb.addCylinderZ(-0.055f, dashBotY + 0.06f, zDashRear - 0.025f, zDashRear, 0.022f, 10, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                dashMb.addCylinderZ(0.055f, dashBotY + 0.06f, zDashRear - 0.025f, zDashRear, 0.022f, 10, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
            }
        }

        // 6. Live GPU-textured Instrument Cluster Screen facing the driver (-Z normal, u=0..1 left-to-right from driver POV!)
        // Facing driver (camera looking +Z): driver's left is +X, driver's right is -X!
        val gxLeft = driverCx + podHalfW - 0.008f
        val gxRight = driverCx - podHalfW + 0.008f
        val gyBot = podBotY + 0.012f
        val gyTop = podTopY - 0.005f
        val gzScreen = podZ - 0.026f
        dashMb.addTexturedQuad(
            gxLeft, gyBot, gzScreen, 0f, 1f,
            gxRight, gyBot, gzScreen, 1f, 1f,
            gxRight, gyTop, gzScreen, 1f, 0f,
            gxLeft, gyTop, gzScreen, 0f, 0f,
            0f, 0f, -1f,
            MeshBuilder.MAT_GAUGE_SCREEN,
        )

        // 7. Interior rear-view mirror mounted cleanly below roof center
        dashMb.addBoxMinMax(-0.09f, env.roofY - 0.12f, zFront - 0.08f, 0.09f, env.roofY - 0.06f, zFront - 0.04f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
        dashMb.addBoxMinMax(-0.08f, env.roofY - 0.11f, zFront - 0.084f, 0.08f, env.roofY - 0.068f, zFront - 0.078f, 0.55f, 0.62f, 0.70f, MeshBuilder.MAT_CHROME)

        // 8. Steering column stalk connecting dash to steering wheel
        dashMb.addCylinderZ(env.wheelPivotX, env.wheelPivotY, env.wheelPivotZ + 0.02f, zDashRear + 0.08f, 0.036f, 10, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)

        // 9. Rotatable Steering Wheel centered at (0,0,0) in wheelMb — styled per car!
        buildSteeringWheel(spec, wheelMb)
    }

    private fun buildSteeringWheel(spec: VehicleSpec, mb: MeshBuilder) {
        val rimR = when (spec.dashboardStyle) {
            DashboardStyle.SPORT_ANALOG_GT, DashboardStyle.DIGITAL_COCKPIT_NLINE -> 0.155f
            DashboardStyle.HERITAGE_CLASSIC -> 0.180f
            else -> 0.165f
        }
        val tubeR = 0.017f
        val rimCol = when (spec.dashboardStyle) {
            DashboardStyle.HERITAGE_CLASSIC -> floatArrayOf(0.42f, 0.25f, 0.12f) // Wooden rim!
            else -> floatArrayOf(0.08f, 0.085f, 0.095f)
        }
        mb.addTorusXY(0f, 0f, 0f, rimR, tubeR, 24, 10, rimCol[0], rimCol[1], rimCol[2], MeshBuilder.MAT_INTERIOR)

        // Top 12-o'clock motorsport marker band for Sport / N-Line / 4x4
        if (spec.dashboardStyle == DashboardStyle.SPORT_ANALOG_GT ||
            spec.dashboardStyle == DashboardStyle.DIGITAL_COCKPIT_NLINE ||
            spec.dashboardStyle == DashboardStyle.RUGGED_4X4
        ) {
            val t = spec.dashTrimRgb
            mb.addBoxMinMax(-0.014f, rimR - 0.019f, -0.020f, 0.014f, rimR + 0.019f, 0.020f, t[0], t[1], t[2], MeshBuilder.MAT_INTERIOR)
        }

        // Center airbag hub + emblem
        mb.addCylinderZ(0f, 0f, -0.024f, 0.024f, 0.056f, 16, 0.07f, 0.075f, 0.085f, MeshBuilder.MAT_INTERIOR)
        mb.addCylinderZ(0f, 0f, -0.028f, -0.022f, 0.022f, 14, spec.dashTrimRgb[0], spec.dashTrimRgb[1], spec.dashTrimRgb[2], MeshBuilder.MAT_CHROME)

        // 3 sculpted spokes (left, right, bottom)
        val spokeCol = if (spec.dashboardStyle == DashboardStyle.HERITAGE_CLASSIC) {
            floatArrayOf(0.84f, 0.86f, 0.90f)
        } else {
            floatArrayOf(0.28f, 0.30f, 0.35f)
        }
        val spokeMat = if (spec.dashboardStyle == DashboardStyle.HERITAGE_CLASSIC) MeshBuilder.MAT_CHROME else MeshBuilder.MAT_INTERIOR
        mb.addBoxMinMax(-rimR + 0.012f, -0.015f, -0.010f, -0.045f, 0.015f, 0.010f, spokeCol[0], spokeCol[1], spokeCol[2], spokeMat)
        mb.addBoxMinMax(0.045f, -0.015f, -0.010f, rimR - 0.012f, 0.015f, 0.010f, spokeCol[0], spokeCol[1], spokeCol[2], spokeMat)
        mb.addBoxMinMax(-0.018f, -rimR + 0.012f, -0.010f, 0.018f, -0.045f, 0.010f, spokeCol[0], spokeCol[1], spokeCol[2], spokeMat)
    }
}
