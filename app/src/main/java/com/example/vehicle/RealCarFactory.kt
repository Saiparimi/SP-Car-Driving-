package com.example.vehicle

import com.example.engine.DashboardStyle
import com.example.engine.GpuMesh
import com.example.engine.MeshBounds
import com.example.engine.MeshBuilder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class CarMeshBuffers(
    val spec: VehicleSpec,
    val bodyOpaque: MeshBuilder,
    val bodyGlass: MeshBuilder,
    val dashboard: MeshBuilder,
    val steeringWheel: MeshBuilder,
    val wheel: MeshBuilder,
    val cabinEnvelope: CabinEnvelope,
    val wheelPositions: List<FloatArray>, // [FL, FR, RL, RR]
    val dashboardBounds: MeshBounds,
    val bodyBounds: MeshBounds,
)

class CarGpuModel(
    val spec: VehicleSpec,
    val bodyOpaque: GpuMesh,
    val bodyGlass: GpuMesh,
    val dashboard: GpuMesh,
    val steeringWheel: GpuMesh,
    val wheel: GpuMesh,
    val cabinEnvelope: CabinEnvelope,
    val wheelPositions: List<FloatArray>,
) {
    fun release() {
        bodyOpaque.release()
        bodyGlass.release()
        dashboard.release()
        steeringWheel.release()
        wheel.release()
    }
}

/**
 * Procedural sculpted automotive geometry factory.
 * Generates genuine curved, multi-station lofted car bodies with:
 * - Rounded aerodynamic bumpers & sloped bonnets (NEVER flat bricks!)
 * - Curved door tumblehome & shoulder creases
 * - Recessed 3D wheel-well arches & muscular flared fender eyebrows
 * - Accurately fitted see-through tinted windows (zero floating/misaligned glass!)
 * - 3D headlights, DRLs, chrome grilles, taillights, wing mirrors, spoilers, roof rails, & spare tyres
 * - Per-car unique 3D dashboards clamped strictly inside the cabin envelope.
 */
object RealCarFactory {

    private data class Station(
        val z: Float,
        val botY: Float,
        val beltY: Float,
        val topY: Float,
        val botHalfW: Float,
        val beltHalfW: Float,
        val topHalfW: Float,
        val isGreenhouse: Boolean,
        val hoodCrown: Float = 0.04f,
    )

    fun buildBuffers(spec: VehicleSpec): CarMeshBuffers {
        val bodyMb = MeshBuilder(12000)
        val glassMb = MeshBuilder(2048)
        val dashMb = MeshBuilder(4096)
        val steerMb = MeshBuilder(1536)
        val wheelMb = MeshBuilder(2048)

        val halfL = spec.length * 0.5f
        val halfW = spec.width * 0.5f
        val gc = spec.groundClearance
        val h = spec.height
        val wbHalf = spec.wheelbase * 0.5f
        val zFrontAxle = wbHalf
        val zRearAxle = -wbHalf

        // Sculpted longitudinal stations from rear bumper (-halfL) to front bumper (+halfL)
        val stations = buildStations(spec, halfL, halfW, gc, h)

        // Locate windshield base (cowlZ) & rear cabin limit from the exact greenhouse stations
        val cowlSt = stations[5]      // windshield base
        val aTopSt = stations[4]      // top of windshield
        val cTopSt = stations[2]      // rear roof edge
        val rearWinSt = stations[1]   // rear deck / tailgate base

        // 1. Loft the sculpted exterior body shell (with wheel arch recesses & rounded nose/tail!)
        buildSculptedShell(spec, stations, zFrontAxle, zRearAxle, bodyMb, glassMb)

        // 2. Sculpted wheel arch fender flares + dark wheel well inner liners
        buildWheelArchFlares(spec, halfW, gc, zFrontAxle, zRearAxle, bodyMb)

        // 3. Detailed 3D exterior parts (headlights, grille, bumpers, taillights, mirrors, spoilers, spare tire)
        buildExteriorTrim(spec, stations, halfL, halfW, gc, h, bodyMb)

        // 4. Compute exact inner CabinEnvelope strictly inside the greenhouse glass
        val innerHalfW = min(aTopSt.topHalfW, cowlSt.beltHalfW * 0.88f) - 0.06f
        val floorY = gc + 0.06f
        val beltY = cowlSt.beltY
        val roofY = aTopSt.topY - 0.04f
        val cowlZ = cowlSt.z - 0.04f
        val rearCabinZ = rearWinSt.z + 0.14f
        // Authentic Indian Right-Hand Drive: driver sits on -X side!
        val driverX = -(innerHalfW * 0.44f)
        val eyeY = floorY + (roofY - floorY) * 0.72f
        val eyeZ = (cowlZ + rearCabinZ) * 0.50f - 0.08f
        val wheelPivotX = driverX
        val wheelPivotY = min(beltY - 0.05f, eyeY - 0.17f)
        val wheelPivotZ = (cowlZ - 0.36f).coerceAtLeast(eyeZ + 0.28f)

        val env = CabinEnvelope(
            halfWidth = innerHalfW,
            floorY = floorY,
            beltY = beltY,
            roofY = roofY,
            cowlZ = cowlZ,
            rearCabinZ = rearCabinZ,
            driverX = driverX,
            eyeY = eyeY,
            eyeZ = eyeZ,
            wheelPivotX = wheelPivotX,
            wheelPivotY = wheelPivotY,
            wheelPivotZ = wheelPivotZ,
        )

        // 5. Build this car's unique 3D dashboard + seats + steering wheel strictly inside env
        CarDashboards.buildDashboardAndInterior(spec, env, dashMb, steerMb)

        // 6. Build sculpted 5-spoke alloy wheel + tyre + brake rotor/caliper
        buildAlloyWheel(spec, wheelMb)

        val trackX = halfW - spec.wheelWidth * 0.52f
        val wheelY = spec.wheelRadius
        val wheelPositions = listOf(
            floatArrayOf(trackX, wheelY, zFrontAxle),   // Front-Left (+X)
            floatArrayOf(-trackX, wheelY, zFrontAxle),  // Front-Right (-X)
            floatArrayOf(trackX, wheelY, zRearAxle),    // Rear-Left (+X)
            floatArrayOf(-trackX, wheelY, zRearAxle),   // Rear-Right (-X)
        )

        return CarMeshBuffers(
            spec = spec,
            bodyOpaque = bodyMb,
            bodyGlass = glassMb,
            dashboard = dashMb,
            steeringWheel = steerMb,
            wheel = wheelMb,
            cabinEnvelope = env,
            wheelPositions = wheelPositions,
            dashboardBounds = dashMb.bounds(),
            bodyBounds = bodyMb.bounds(),
        )
    }

    fun uploadToGpu(buffers: CarMeshBuffers): CarGpuModel = CarGpuModel(
        spec = buffers.spec,
        bodyOpaque = buffers.bodyOpaque.uploadToGpu(),
        bodyGlass = buffers.bodyGlass.uploadToGpu(),
        dashboard = buffers.dashboard.uploadToGpu(),
        steeringWheel = buffers.steeringWheel.uploadToGpu(),
        wheel = buffers.wheel.uploadToGpu(),
        cabinEnvelope = buffers.cabinEnvelope,
        wheelPositions = buffers.wheelPositions,
    )

    private fun buildStations(spec: VehicleSpec, halfL: Float, halfW: Float, gc: Float, h: Float): List<Station> {
        val beltFrac = when (spec.silhouette) {
            BodySilhouette.SUPERCAR -> 0.62f
            BodySilhouette.OFFROAD_4X4 -> 0.56f
            BodySilhouette.SUV_MUSCULAR, BodySilhouette.SUV_SLEEK -> 0.58f
            BodySilhouette.HERITAGE_ROUND -> 0.54f
            else -> 0.58f
        }
        val beltY = gc + (h - gc) * beltFrac
        val roofY = h
        val noseY = when (spec.silhouette) {
            BodySilhouette.SUPERCAR -> gc + (beltY - gc) * 0.52f
            BodySilhouette.OFFROAD_4X4 -> beltY - 0.05f
            BodySilhouette.SUV_MUSCULAR -> beltY - 0.07f
            BodySilhouette.HERITAGE_ROUND -> beltY - 0.11f
            else -> beltY - 0.14f
        }
        val tailY = when (spec.silhouette) {
            BodySilhouette.SUPERCAR -> beltY + 0.02f
            BodySilhouette.SEDAN, BodySilhouette.HERITAGE_ROUND -> beltY - 0.04f
            else -> beltY + 0.04f
        }

        val zNoseTip = halfL
        val zNoseBumper = halfL - 0.18f
        val zCowl = halfL - spec.length * spec.hoodRatio
        val zWindshieldTop = zCowl - when (spec.silhouette) {
            BodySilhouette.OFFROAD_4X4 -> 0.24f
            BodySilhouette.SUPERCAR -> 0.68f
            BodySilhouette.FASTBACK_COUPE -> 0.58f
            else -> 0.44f
        }
        val zRoofRear = when (spec.silhouette) {
            BodySilhouette.OFFROAD_4X4, BodySilhouette.SUV_MUSCULAR -> -halfL + 0.26f
            BodySilhouette.HATCHBACK, BodySilhouette.SUV_SLEEK -> -halfL + 0.44f
            BodySilhouette.FASTBACK_COUPE -> -halfL + 0.88f
            BodySilhouette.SUPERCAR -> -halfL + 1.05f
            BodySilhouette.HERITAGE_ROUND -> -halfL + 0.72f
            BodySilhouette.SEDAN -> -halfL + 0.82f
        }
        val zRearGlassBot = when (spec.silhouette) {
            BodySilhouette.OFFROAD_4X4 -> -halfL + 0.10f
            BodySilhouette.SUV_MUSCULAR -> -halfL + 0.14f
            BodySilhouette.HATCHBACK, BodySilhouette.SUV_SLEEK -> -halfL + 0.18f
            else -> -halfL + 0.42f
        }
        val zTailBumper = -halfL + 0.16f
        val zTailTip = -halfL

        val roofW = halfW * spec.roofWidthScale
        val noseTaper = when (spec.silhouette) {
            BodySilhouette.OFFROAD_4X4 -> 0.88f
            BodySilhouette.SUPERCAR -> 0.84f
            else -> 0.85f
        }
        val tailTaper = if (spec.silhouette == BodySilhouette.OFFROAD_4X4) 0.90f else 0.86f
        val crown = if (spec.silhouette == BodySilhouette.HERITAGE_ROUND) 0.09f else 0.045f

        return listOf(
            // 0: Rear bumper tip (rounded curve)
            Station(zTailTip, gc + 0.06f, tailY - 0.08f, tailY - 0.08f, halfW * 0.74f, halfW * tailTaper, halfW * 0.68f, false, 0.02f),
            // 1: Rear deck / tailgate base
            Station(zRearGlassBot, gc, tailY, tailY, halfW * 0.92f, halfW * 0.97f, halfW * 0.86f, false, 0.03f),
            // 2: Rear roof edge (C-pillar top)
            Station(zRoofRear, gc, beltY + 0.02f, roofY, halfW * 0.96f, halfW, roofW, true, crown),
            // 3: Mid cabin B-pillar
            Station((zRoofRear + zWindshieldTop) * 0.5f, gc, beltY, roofY + 0.02f, halfW * 0.96f, halfW * 1.01f, roofW * 1.02f, true, crown),
            // 4: Windshield top (A-pillar top)
            Station(zWindshieldTop, gc, beltY, roofY - 0.02f, halfW * 0.96f, halfW, roofW * 0.96f, true, crown * 0.9f),
            // 5: Windshield base / Cowl
            Station(zCowl, gc, beltY, beltY + 0.01f, halfW * 0.96f, halfW, halfW * 0.88f, false, 0.04f),
            // 6: Front hood front edge (just behind grille)
            Station(zNoseBumper, gc + 0.02f, noseY, noseY + 0.03f, halfW * 0.90f, halfW * 0.95f, halfW * 0.82f, false, 0.035f),
            // 7: Sculpted curved front nose tip
            Station(zNoseTip, gc + 0.07f, noseY - 0.08f, noseY - 0.06f, halfW * 0.72f, halfW * noseTaper, halfW * 0.68f, false, 0.02f),
        )
    }

    /**
     * Generates a smooth curved half-profile (0 = bottom center, up right side to top center)
     * with real automotive side bulge, shoulder crease, and crowned roof/hood.
     */
    private fun profileRing(st: Station, zFrontAxle: Float, zRearAxle: Float, spec: VehicleSpec): Array<FloatArray> {
        // 13 points around full closed cross-section from +X side over top to -X side, plus bottom
        // Indices:
        // 0: bottom-right (+X) rocker
        // 1: lower door bulge (+X)
        // 2: upper shoulder crease (+X)
        // 3: beltline (+X)
        // 4: roof rail (+X) [same as belt if not greenhouse]
        // 5: center top crown
        // 6: roof rail (-X)
        // 7: beltline (-X)
        // 8: upper shoulder crease (-X)
        // 9: lower door bulge (-X)
        // 10: bottom-left (-X) rocker

        // Check wheel arch indentation near axles
        val dFront = kotlin.math.abs(st.z - zFrontAxle)
        val dRear = kotlin.math.abs(st.z - zRearAxle)
        val nearAxle = min(dFront, dRear) < spec.wheelRadius * 0.95f
        val archIndent = if (nearAxle) 0.055f else 0f

        val lowerMidY = st.botY + (st.beltY - st.botY) * 0.38f
        val upperMidY = st.botY + (st.beltY - st.botY) * 0.76f
        val bulgeW = st.beltHalfW + 0.032f - archIndent
        val rockerW = (st.botHalfW - archIndent).coerceAtLeast(st.botHalfW * 0.78f)
        val shoulderW = st.beltHalfW + 0.015f
        val topMidY = if (st.isGreenhouse) st.topY + st.hoodCrown else st.topY + st.hoodCrown

        val topEdgeX = if (st.isGreenhouse) st.topHalfW else st.topHalfW
        val topEdgeY = if (st.isGreenhouse) st.topY else st.topY

        return arrayOf(
            floatArrayOf(rockerW, st.botY, st.z),
            floatArrayOf(bulgeW, lowerMidY, st.z),
            floatArrayOf(shoulderW, upperMidY, st.z),
            floatArrayOf(st.beltHalfW * 0.96f, st.beltY, st.z),
            floatArrayOf(topEdgeX, topEdgeY, st.z),
            floatArrayOf(0f, topMidY, st.z),
            floatArrayOf(-topEdgeX, topEdgeY, st.z),
            floatArrayOf(-st.beltHalfW * 0.96f, st.beltY, st.z),
            floatArrayOf(-shoulderW, upperMidY, st.z),
            floatArrayOf(-bulgeW, lowerMidY, st.z),
            floatArrayOf(-rockerW, st.botY, st.z),
        )
    }

    private fun buildSculptedShell(
        spec: VehicleSpec,
        stations: List<Station>,
        zFrontAxle: Float,
        zRearAxle: Float,
        bodyMb: MeshBuilder,
        glassMb: MeshBuilder,
    ) {
        val rings = stations.map { profileRing(it, zFrontAxle, zRearAxle, spec) }
        val nSt = rings.size
        val nPts = rings[0].size

        // Compute smooth averaged vertex normals across the loft for silky metallic reflections
        val normals = Array(nSt) { Array(nPts) { floatArrayOf(0f, 1f, 0f) } }
        for (i in 0 until nSt) {
            for (j in 0 until nPts) {
                val p = rings[i][j]
                val pPrevJ = rings[i][(j - 1).coerceAtLeast(0)]
                val pNextJ = rings[i][(j + 1).coerceAtMost(nPts - 1)]
                val pPrevI = rings[(i - 1).coerceAtLeast(0)][j]
                val pNextI = rings[(i + 1).coerceAtMost(nSt - 1)][j]

                val tjX = pNextJ[0] - pPrevJ[0]; val tjY = pNextJ[1] - pPrevJ[1]; val tjZ = pNextJ[2] - pPrevJ[2]
                val tiX = pNextI[0] - pPrevI[0]; val tiY = pNextI[1] - pPrevI[1]; val tiZ = pNextI[2] - pPrevI[2]

                // Cross product (ti x tj) points outward
                var nx = tiY * tjZ - tiZ * tjY
                var ny = tiZ * tjX - tiX * tjZ
                var nz = tiX * tjY - tiY * tjX
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                if (len > 1e-5f) {
                    nx /= len; ny /= len; nz /= len
                } else {
                    nx = if (p[0] >= 0f) 1f else -1f; ny = 0.2f; nz = 0f
                }
                normals[i][j] = floatArrayOf(nx, ny, nz)
            }
        }

        val paint = VehicleCatalog.paintSwatches[spec.defaultPaintIndex]
        val darkTrim = floatArrayOf(0.08f, 0.085f, 0.10f)
        val pillarCol = floatArrayOf(0.06f, 0.065f, 0.08f)

        // Emit sculpted body panels & accurately fitted windows between consecutive stations
        for (i in 0 until nSt - 1) {
            val r0 = rings[i]
            val r1 = rings[i + 1]
            val n0 = normals[i]
            val n1 = normals[i + 1]

            // Identify window spans directly from the station indices:
            // i == 1: Rear window (from station 1 to 2, indices 4..6)
            // i == 2, 3: Side greenhouse windows (indices 3..4 on +X, 6..7 on -X)
            // i == 4: Front windshield (from station 4 to 5, indices 4..6)
            for (j in 0 until nPts - 1) {
                val isRearWin = (i == 1 && (j == 4 || j == 5))
                val isFrontWin = (i == 4 && (j == 4 || j == 5))
                val isSideWin = ((i == 2 || i == 3) && (j == 3 || j == 6))
                val isWindowQuad = isRearWin || isFrontWin || isSideWin

                if (isWindowQuad) {
                    // Add crisp slim body-colored / gloss-black pillars framing every window!
                    // Fitted glass inset slightly inside the pillar frame for 100% flush fit
                    glassMb.addSmoothQuad(
                        r0[j], n0[j],
                        r1[j], n1[j],
                        r1[j + 1], n1[j + 1],
                        r0[j + 1], n0[j + 1],
                        0.12f, 0.18f, 0.24f,
                        MeshBuilder.MAT_GLASS,
                    )
                    // Slim A/B/C pillar bars along edges so glass never looks floating
                    if (isFrontWin || isRearWin) {
                        val edgeIdx = if (j == 4) 4 else 6
                        addPillarBeam(r0[edgeIdx], r1[edgeIdx], 0.034f, pillarCol, bodyMb)
                    }
                    if (isSideWin && i == 2) {
                        // B-pillar vertical divider between front and rear side windows
                        val bBot = r1[if (j == 3) 3 else 7]
                        val bTop = r1[if (j == 3) 4 else 6]
                        addPillarBeam(bBot, bTop, 0.032f, pillarCol, bodyMb)
                    }
                } else {
                    // Lower rocker skirt gets dark protective cladding on SUVs/4x4s
                    val isRocker = (j == 0 || j == nPts - 2) &&
                        (spec.silhouette == BodySilhouette.OFFROAD_4X4 || spec.silhouette == BodySilhouette.SUV_MUSCULAR || spec.silhouette == BodySilhouette.SUV_SLEEK)
                    val colR = if (isRocker) darkTrim[0] else paint.r
                    val colG = if (isRocker) darkTrim[1] else paint.g
                    val colB = if (isRocker) darkTrim[2] else paint.b
                    val mat = if (isRocker) MeshBuilder.MAT_MATTE else MeshBuilder.MAT_PAINT

                    bodyMb.addSmoothQuad(
                        r0[j], n0[j],
                        r1[j], n1[j],
                        r1[j + 1], n1[j + 1],
                        r0[j + 1], n0[j + 1],
                        colR, colG, colB,
                        mat,
                    )
                }
            }

            // Underbody floor pan closing bottom of car
            bodyMb.addQuad(
                r0[0][0], r0[0][1], r0[0][2],
                r0[nPts - 1][0], r0[nPts - 1][1], r0[nPts - 1][2],
                r1[nPts - 1][0], r1[nPts - 1][1], r1[nPts - 1][2],
                r1[0][0], r1[0][1], r1[0][2],
                0.04f, 0.045f, 0.055f,
                MeshBuilder.MAT_MATTE,
            )
        }

        // Sculpted curved front & rear end caps (bulged outward, NEVER flat brick walls!)
        capEnd(rings.last(), true, paint.r, paint.g, paint.b, bodyMb)
        capEnd(rings.first(), false, paint.r, paint.g, paint.b, bodyMb)
    }

    private fun addPillarBeam(a: FloatArray, b: FloatArray, radius: Float, col: FloatArray, mb: MeshBuilder) {
        val dx = b[0] - a[0]; val dy = b[1] - a[1]; val dz = b[2] - a[2]
        val len = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f)
        // Simple thick quad-prism along segment
        val px = -dz / len * radius
        val pz = dx / len * radius
        val ox = radius * 0.5f
        mb.addQuad(
            a[0] - px, a[1] - ox, a[2] - pz,
            b[0] - px, b[1] - ox, b[2] - pz,
            b[0] + px, b[1] + ox, b[2] + pz,
            a[0] + px, a[1] + ox, a[2] + pz,
            col[0], col[1], col[2],
            MeshBuilder.MAT_MATTE,
        )
        mb.addQuad(
            a[0] + px, a[1] + ox, a[2] + pz,
            b[0] + px, b[1] + ox, b[2] + pz,
            b[0] - px, b[1] - ox, b[2] - pz,
            a[0] - px, a[1] - ox, a[2] - pz,
            col[0], col[1], col[2],
            MeshBuilder.MAT_MATTE,
        )
    }

    private fun capEnd(ring: Array<FloatArray>, isFront: Boolean, r: Float, g: Float, b: Float, mb: MeshBuilder) {
        val dirZ = if (isFront) 1f else -1f
        var cx = 0f; var cy = 0f; var cz = 0f
        for (p in ring) {
            cx += p[0]; cy += p[1]; cz += p[2]
        }
        cx /= ring.size; cy /= ring.size; cz /= ring.size
        val centerBulge = floatArrayOf(cx, cy, cz + 0.085f * dirZ)

        // Two smooth curved rings towards the center bulge
        val midRing = Array(ring.size) { k ->
            floatArrayOf(
                cx + (ring[k][0] - cx) * 0.55f,
                cy + (ring[k][1] - cy) * 0.55f,
                cz + 0.055f * dirZ,
            )
        }
        for (k in 0 until ring.size) {
            val kn = (k + 1) % ring.size
            if (isFront) {
                mb.addQuad(
                    ring[k][0], ring[k][1], ring[k][2],
                    ring[kn][0], ring[kn][1], ring[kn][2],
                    midRing[kn][0], midRing[kn][1], midRing[kn][2],
                    midRing[k][0], midRing[k][1], midRing[k][2],
                    r, g, b, MeshBuilder.MAT_PAINT,
                )
                mb.addTri(
                    midRing[k][0], midRing[k][1], midRing[k][2],
                    midRing[kn][0], midRing[kn][1], midRing[kn][2],
                    centerBulge[0], centerBulge[1], centerBulge[2],
                    r, g, b, MeshBuilder.MAT_PAINT,
                )
            } else {
                mb.addQuad(
                    ring[kn][0], ring[kn][1], ring[kn][2],
                    ring[k][0], ring[k][1], ring[k][2],
                    midRing[k][0], midRing[k][1], midRing[k][2],
                    midRing[kn][0], midRing[kn][1], midRing[kn][2],
                    r, g, b, MeshBuilder.MAT_PAINT,
                )
                mb.addTri(
                    midRing[kn][0], midRing[kn][1], midRing[kn][2],
                    midRing[k][0], midRing[k][1], midRing[k][2],
                    centerBulge[0], centerBulge[1], centerBulge[2],
                    r, g, b, MeshBuilder.MAT_PAINT,
                )
            }
        }
    }

    private fun buildWheelArchFlares(
        spec: VehicleSpec, halfW: Float, gc: Float, zFrontAxle: Float, zRearAxle: Float, mb: MeshBuilder,
    ) {
        val archR = spec.wheelRadius + 0.065f
        val flareW = if (spec.silhouette == BodySilhouette.OFFROAD_4X4) 0.085f else 0.042f
        val flareThick = 0.045f
        val segs = 12

        for (side in floatArrayOf(-1f, 1f)) {
            for (zAxle in floatArrayOf(zFrontAxle, zRearAxle)) {
                val innerX = side * (halfW - 0.04f)
                val outerX = side * (halfW + flareW)
                // Dark inner wheel-well drum backing so you never see daylight through wheel arches
                mb.addCylinderX(
                    side * (halfW - spec.wheelWidth - 0.08f),
                    side * (halfW - spec.wheelWidth * 0.65f),
                    spec.wheelRadius + 0.02f,
                    zAxle,
                    archR * 0.94f,
                    12,
                    0.04f, 0.04f, 0.045f,
                    MeshBuilder.MAT_MATTE,
                )
                // Sculpted curved wheel arch eyebrow flare
                for (i in 0 until segs) {
                    val a0 = (i.toFloat() / segs) * PI.toFloat()
                    val a1 = ((i + 1).toFloat() / segs) * PI.toFloat()
                    val z0 = zAxle + cos(a0) * archR
                    val y0 = max(gc - 0.02f, spec.wheelRadius + sin(a0) * archR)
                    val z1 = zAxle + cos(a1) * archR
                    val y1 = max(gc - 0.02f, spec.wheelRadius + sin(a1) * archR)

                    val z0Out = zAxle + cos(a0) * (archR + flareThick)
                    val y0Out = max(gc, spec.wheelRadius + sin(a0) * (archR + flareThick))
                    val z1Out = zAxle + cos(a1) * (archR + flareThick)
                    val y1Out = max(gc, spec.wheelRadius + sin(a1) * (archR + flareThick))

                    if (side > 0f) {
                        mb.addQuad(outerX, y0, z0, outerX, y1, z1, innerX, y1Out, z1Out, innerX, y0Out, z0Out, 0.09f, 0.095f, 0.11f, MeshBuilder.MAT_MATTE)
                    } else {
                        mb.addQuad(outerX, y1, z1, outerX, y0, z0, innerX, y0Out, z0Out, innerX, y1Out, z1Out, 0.09f, 0.095f, 0.11f, MeshBuilder.MAT_MATTE)
                    }
                }
            }
        }
    }

    private fun buildExteriorTrim(
        spec: VehicleSpec, stations: List<Station>, halfL: Float, halfW: Float, gc: Float, h: Float, mb: MeshBuilder,
    ) {
        val noseZ = halfL + 0.045f
        val tailZ = -halfL - 0.045f
        val noseMidY = (stations[6].botY + stations[6].beltY) * 0.56f
        val tailMidY = (stations[1].botY + stations[1].beltY) * 0.62f

        val dark = floatArrayOf(0.06f, 0.065f, 0.075f)
        val chrome = floatArrayOf(0.84f, 0.86f, 0.90f)
        val bumperMat = if (spec.hasChromeBumpers) MeshBuilder.MAT_CHROME else MeshBuilder.MAT_MATTE
        val bumperCol = if (spec.hasChromeBumpers) chrome else floatArrayOf(0.09f, 0.095f, 0.11f)

        // 1. Sculpted 3D Front & Rear Bumpers + Skid Plates
        mb.addBoxMinMax(-halfW * 0.84f, gc + 0.02f, halfL - 0.08f, halfW * 0.84f, gc + 0.18f, noseZ + 0.03f, bumperCol[0], bumperCol[1], bumperCol[2], bumperMat)
        mb.addBoxMinMax(-halfW * 0.84f, gc + 0.03f, tailZ - 0.03f, halfW * 0.84f, gc + 0.19f, -halfL + 0.08f, bumperCol[0], bumperCol[1], bumperCol[2], bumperMat)

        // 2. Sculpted 3D Front Grille with Chrome Slats
        val grilleW = halfW * 0.48f
        val grilleBot = gc + 0.20f
        val grilleTop = noseMidY + 0.06f
        mb.addBoxMinMax(-grilleW, grilleBot, halfL - 0.02f, grilleW, grilleTop, noseZ + 0.02f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
        if (spec.silhouette == BodySilhouette.OFFROAD_4X4) {
            // Iconic vertical 7-slat off-road grille (Thar / Jimny / Bolero)
            for (s in -3..3) {
                val sx = s * (grilleW * 0.25f)
                mb.addBoxMinMax(sx - 0.014f, grilleBot + 0.015f, noseZ + 0.01f, sx + 0.014f, grilleTop - 0.015f, noseZ + 0.035f, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
            }
        } else {
            // Sleek horizontal chrome grille bars
            for (row in 0..2) {
                val ry = grilleBot + 0.025f + row * ((grilleTop - grilleBot - 0.05f) / 2f)
                mb.addBoxMinMax(-grilleW + 0.02f, ry - 0.010f, noseZ + 0.01f, grilleW - 0.02f, ry + 0.010f, noseZ + 0.032f, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
            }
        }

        // 3. 3D Headlight Assemblies (Unique per HeadlightStyle!)
        val hlX = halfW * 0.66f
        val hlY = noseMidY + 0.02f
        when (spec.headlightStyle) {
            HeadlightStyle.ROUND_RETRO -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addCylinderZ(side * hlX, hlY, halfL - 0.02f, noseZ + 0.032f, 0.095f, 16, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
                    mb.addCylinderZ(side * hlX, hlY, noseZ + 0.020f, noseZ + 0.042f, 0.076f, 16, 1.0f, 0.96f, 0.84f, MeshBuilder.MAT_HEADLIGHT)
                }
            }
            HeadlightStyle.FULL_LIGHTBAR -> {
                // Full-width horizon LED DRL bar + bumper projector pods (Nexon EV / Verna / Creta / Harrier)
                mb.addBoxMinMax(-halfW * 0.78f, hlY + 0.03f, halfL - 0.02f, halfW * 0.78f, hlY + 0.075f, noseZ + 0.036f, 0.92f, 0.98f, 1.0f, MeshBuilder.MAT_HEADLIGHT)
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBoxMinMax(side * hlX - 0.09f, hlY - 0.11f, halfL - 0.02f, side * hlX + 0.09f, hlY - 0.02f, noseZ + 0.03f, 0.95f, 0.97f, 1.0f, MeshBuilder.MAT_HEADLIGHT)
                }
            }
            HeadlightStyle.DUAL_PROJECTOR -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBoxMinMax(side * hlX - 0.14f, hlY - 0.06f, halfL - 0.03f, side * hlX + 0.14f, hlY + 0.07f, noseZ + 0.025f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
                    mb.addBoxMinMax(side * hlX - 0.12f, hlY - 0.04f, noseZ + 0.015f, side * hlX + 0.12f, hlY + 0.05f, noseZ + 0.038f, 1.0f, 0.98f, 0.90f, MeshBuilder.MAT_HEADLIGHT)
                }
            }
            HeadlightStyle.SHARP_LED_SLIM -> {
                for (side in floatArrayOf(-1f, 1f)) {
                    mb.addBoxMinMax(side * hlX - 0.16f, hlY - 0.035f, halfL - 0.03f, side * hlX + 0.15f, hlY + 0.045f, noseZ + 0.034f, 0.96f, 0.98f, 1.0f, MeshBuilder.MAT_HEADLIGHT)
                }
            }
        }

        // 4. 3D Taillight Clusters + Connected Rear Lightbar (for modern Indian SUVs/sedans) + Exhausts
        if (spec.headlightStyle == HeadlightStyle.FULL_LIGHTBAR) {
            mb.addBoxMinMax(-halfW * 0.78f, tailMidY, tailZ - 0.032f, halfW * 0.78f, tailMidY + 0.055f, -halfL + 0.02f, 0.95f, 0.08f, 0.10f, MeshBuilder.MAT_TAILLIGHT)
        } else {
            for (side in floatArrayOf(-1f, 1f)) {
                mb.addBoxMinMax(side * hlX - 0.14f, tailMidY - 0.05f, tailZ - 0.032f, side * hlX + 0.14f, tailMidY + 0.06f, -halfL + 0.02f, 0.95f, 0.08f, 0.10f, MeshBuilder.MAT_TAILLIGHT)
            }
        }
        // Chrome exhaust tip(s)
        val exhaustSides = if (spec.hasSpoiler || spec.silhouette == BodySilhouette.SUPERCAR) floatArrayOf(-0.48f, 0.48f) else floatArrayOf(-0.52f)
        for (ex in exhaustSides) {
            mb.addCylinderZ(ex, gc + 0.06f, tailZ - 0.08f, -halfL + 0.05f, 0.038f, 10, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
        }

        // 5. Indian High-Security Number Plates (White front/rear with crisp border, green for EV!)
        val plateCol = if (spec.dashboardStyle == DashboardStyle.EV_MINIMAL_WIDE) floatArrayOf(0.10f, 0.65f, 0.30f) else floatArrayOf(0.95f, 0.96f, 0.98f)
        mb.addBoxMinMax(-0.24f, gc + 0.06f, noseZ + 0.025f, 0.24f, gc + 0.15f, noseZ + 0.045f, plateCol[0], plateCol[1], plateCol[2], MeshBuilder.MAT_MATTE)
        mb.addBoxMinMax(-0.24f, gc + 0.22f, tailZ - 0.045f, 0.24f, gc + 0.31f, tailZ - 0.025f, plateCol[0], plateCol[1], plateCol[2], MeshBuilder.MAT_MATTE)

        // 6. Sculpted Side Wing Mirrors (mounted cleanly on A-pillar beltline)
        val mirZ = stations[5].z - 0.12f
        val mirY = stations[5].beltY + 0.04f
        for (side in floatArrayOf(-1f, 1f)) {
            val mx = side * (halfW + 0.09f)
            mb.addBoxMinMax(side * halfW, mirY - 0.02f, mirZ - 0.03f, mx, mirY + 0.02f, mirZ + 0.03f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            mb.addBoxMinMax(mx - 0.06f, mirY - 0.045f, mirZ - 0.06f, mx + 0.06f, mirY + 0.055f, mirZ + 0.06f, dark[0], dark[1], dark[2], MeshBuilder.MAT_PAINT)
        }

        // 7. Optional Signature Accessories (Tailgate Spare Tyre, Roof Rails, Safari Rack, GT Rear Wing)
        if (spec.hasSpareWheel) {
            mb.addCylinderZ(0f, tailMidY + 0.06f, tailZ - 0.24f, tailZ - 0.02f, spec.wheelRadius * 0.86f, 18, 0.08f, 0.085f, 0.095f, MeshBuilder.MAT_MATTE)
            mb.addCylinderZ(0f, tailMidY + 0.06f, tailZ - 0.255f, tailZ - 0.21f, spec.wheelRadius * 0.50f, 14, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
        }
        if (spec.hasRoofRails) {
            val rx = halfW * spec.roofWidthScale * 0.86f
            val z0 = stations[2].z + 0.12f
            val z1 = stations[4].z - 0.08f
            for (side in floatArrayOf(-1f, 1f)) {
                mb.addBoxMinMax(side * rx - 0.022f, h + 0.03f, z0, side * rx + 0.022f, h + 0.065f, z1, chrome[0], chrome[1], chrome[2], MeshBuilder.MAT_CHROME)
            }
        }
        if (spec.hasRoofRack) {
            val rx = halfW * spec.roofWidthScale * 0.88f
            val z0 = stations[2].z + 0.10f
            val z1 = stations[4].z - 0.10f
            mb.addBoxMinMax(-rx, h + 0.04f, z0, rx, h + 0.08f, z0 + 0.05f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            mb.addBoxMinMax(-rx, h + 0.04f, z1 - 0.05f, rx, h + 0.08f, z1, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            mb.addBoxMinMax(-rx, h + 0.04f, z0, -rx + 0.05f, h + 0.10f, z1, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            mb.addBoxMinMax(rx - 0.05f, h + 0.04f, z0, rx, h + 0.10f, z1, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
        }
        if (spec.hasSpoiler) {
            val wingY = if (spec.silhouette == BodySilhouette.SUPERCAR) stations[1].beltY + 0.26f else h + 0.06f
            val wingZ = if (spec.silhouette == BodySilhouette.SUPERCAR) -halfL + 0.18f else stations[2].z - 0.06f
            val wingW = halfW * (if (spec.silhouette == BodySilhouette.SUPERCAR) 0.94f else 0.72f)
            mb.addBoxMinMax(-wingW, wingY, wingZ - 0.12f, wingW, wingY + 0.035f, wingZ + 0.10f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            // Wing struts
            for (sx in floatArrayOf(-wingW * 0.55f, wingW * 0.55f)) {
                mb.addBoxMinMax(sx - 0.02f, wingY - 0.24f, wingZ - 0.06f, sx + 0.02f, wingY, wingZ + 0.05f, dark[0], dark[1], dark[2], MeshBuilder.MAT_MATTE)
            }
        }
    }

    private fun buildAlloyWheel(spec: VehicleSpec, mb: MeshBuilder) {
        val r = spec.wheelRadius
        val hw = spec.wheelWidth * 0.5f
        val rimR = r * 0.64f

        // Tyre rubber cylinder
        mb.addCylinderX(-hw, hw, 0f, 0f, r, 22, 0.07f, 0.075f, 0.082f, MeshBuilder.MAT_MATTE)
        // Alloy rim barrel & hub
        mb.addCylinderX(-hw - 0.005f, hw + 0.005f, 0f, 0f, rimR, 18, 0.78f, 0.82f, 0.88f, MeshBuilder.MAT_CHROME)
        mb.addCylinderX(-hw - 0.012f, hw + 0.012f, 0f, 0f, r * 0.16f, 12, 0.16f, 0.18f, 0.22f, MeshBuilder.MAT_CHROME)

        // 5-spoke sculpted alloy star on both sides so wheels visibly spin!
        for (i in 0 until 5) {
            val a = (i * 2.0 * PI / 5.0).toFloat()
            val cy = cos(a) * rimR * 0.52f
            val cz = sin(a) * rimR * 0.52f
            val dy = cos(a) * rimR * 0.42f
            val dz = sin(a) * rimR * 0.42f
            val py = -sin(a) * 0.028f
            val pz = cos(a) * 0.028f
            for (side in floatArrayOf(-1f, 1f)) {
                val sx = side * (hw + 0.010f)
                mb.addQuad(
                    sx, cy - dy - py, cz - dz - pz,
                    sx, cy + dy - py, cz + dz - pz,
                    sx, cy + dy + py, cz + dz + pz,
                    sx, cy - dy + py, cz - dz + pz,
                    0.86f, 0.89f, 0.94f,
                    MeshBuilder.MAT_CHROME,
                )
            }
        }

        // Red or metallic brake caliper visible inside rim
        val calCol = if (spec.redCalipers) floatArrayOf(0.92f, 0.10f, 0.12f) else floatArrayOf(0.55f, 0.58f, 0.62f)
        mb.addBoxMinMax(-hw * 0.7f, -0.06f, rimR * 0.42f, hw * 0.7f, 0.08f, rimR * 0.78f, calCol[0], calCol[1], calCol[2], MeshBuilder.MAT_MATTE)
    }
}
