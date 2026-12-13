package com.example.engine

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.vehicle.CarGpuModel
import com.example.vehicle.PaintSwatch
import com.example.vehicle.RealCarFactory
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleSpec
import com.example.world.IndianTraffic
import com.example.world.IndianWorldFactory
import com.example.world.TrafficGpuMeshes
import com.example.world.WorldGpuMeshes
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class TelemetrySnapshot(
    val speedKmh: Int = 0,
    val gear: String = "N",
    val rpmFrac: Float = 0.14f,
    val carX: Float = 0f,
    val carZ: Float = -120f,
    val yawDeg: Float = 180f,
    val gpsBearingDeg: Float? = null,
    val gpsDistanceM: Int = 0,
    val fps: Int = 60,
)

/**
 * High-performance, zero-lag OpenGL ES 3.0 Renderer for Bharat Drive.
 * Supports both:
 * - Interactive 3D Showroom Lobby turntable (live rotating car preview with custom paint)
 * - Seamless 4km Open-World Driving with Chase, Zero-Lag Cockpit Interior, Bonnet, & Orbit cameras.
 */
class CarGlRenderer(
    initialSpec: VehicleSpec,
    initialPaint: PaintSwatch,
) : GLSurfaceView.Renderer {

    @Volatile var isShowroomMode: Boolean = true
    @Volatile var cameraMode: CameraMode = CameraMode.CHASE
    @Volatile var timeOfDay: TimeOfDay = TimeOfDay.NIGHT
    @Volatile var graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH
    @Volatile var headlightsOn: Boolean = true
    @Volatile var trafficEnabled: Boolean = true
    @Volatile var activeGpsTarget: GpsLandmark? = null
    @Volatile var controls: DriveControls = DriveControls()
    @Volatile var showroomOrbitYaw: Float = 38f

    val telemetryRef = AtomicReference(TelemetrySnapshot())

    private var currentSpec: VehicleSpec = initialSpec
    private var currentPaint: PaintSwatch = initialPaint
    @Volatile private var pendingSpec: VehicleSpec? = null
    @Volatile private var pendingPaint: PaintSwatch? = null
    @Volatile private var pendingTeleport: GpsLandmark? = null
    @Volatile private var pendingResetRoad: Boolean = false

    val physics = CarPhysics(initialSpec)
    private val traffic = IndianTraffic()
    private val gaugeRenderer = GaugeDisplayRenderer()

    private var mainProgram = 0
    private var skyProgram = 0
    private var skyVao = 0
    private var skyVbo = 0

    private var worldMeshes: WorldGpuMeshes? = null
    private var trafficMeshes: TrafficGpuMeshes? = null
    private var carModel: CarGpuModel? = null
    private var gpsBeaconMesh: GpuMesh? = null

    private var viewportW = 1
    private var viewportH = 1
    private var lastFrameNs = 0L
    private var fpsSmooth = 60f
    private var orbitTime = 0f

    // Uniform locations (cached once onSurfaceCreated -> zero JNI lookup overhead per frame!)
    private var uMvp = 0; private var uModel = 0; private var uCamPos = 0
    private var uSunDir = 0; private var uSunColor = 0; private var uSkyTop = 0; private var uSkyHorizon = 0
    private var uNight = 0; private var uHeadlights = 0; private var uBraking = 0
    private var uCarPos = 0; private var uCarFwd = 0; private var uUsePaintOverride = 0; private var uPaintColor = 0
    private var uDrawDist = 0; private var uGaugeTex = 0

    private var skyTopLoc = 0; private var skyHorizonLoc = 0; private var skySunColLoc = 0
    private var skySunDirLoc = 0; private var skyInvVpLoc = 0; private var skyNightLoc = 0

    // Pre-allocated matrices (zero per-frame allocations!)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val invVpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)

    // Smoothed chase camera state
    private var camX = 0f; private var camY = 3.2f; private var camZ = -110f

    fun requestCarChange(spec: VehicleSpec, paint: PaintSwatch) {
        pendingSpec = spec
        pendingPaint = paint
    }

    fun requestPaintChange(paint: PaintSwatch) {
        pendingPaint = paint
    }

    fun requestFastTravel(landmark: GpsLandmark) {
        pendingTeleport = landmark
    }

    fun requestResetToRoad() {
        pendingResetRoad = true
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        mainProgram = Shaders.compileProgram(Shaders.VERTEX_SHADER, Shaders.FRAGMENT_SHADER)
        skyProgram = Shaders.compileProgram(Shaders.SKY_VERTEX_SHADER, Shaders.SKY_FRAGMENT_SHADER)
        cacheUniforms()
        initSkyQuad()

        gaugeRenderer.initGlTexture()

        // Build & upload expanded 4km Indian world + AI traffic + selected car
        val worldBufs = IndianWorldFactory.buildBuffers()
        worldMeshes = IndianWorldFactory.uploadToGpu(worldBufs)
        trafficMeshes = IndianTraffic.buildGpuMeshes()
        carModel = RealCarFactory.uploadToGpu(RealCarFactory.buildBuffers(currentSpec))

        // Tall translucent cyan GPS destination sky beacon
        val beaconMb = MeshBuilder(128)
        beaconMb.addCylinderY(0f, 0f, 120f, 0f, 3.2f, 0.8f, 12, 0.0f, 0.90f, 1.0f, MeshBuilder.MAT_GLASS, capTop = false)
        gpsBeaconMesh = beaconMb.uploadToGpu()

        lastFrameNs = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportW = width.coerceAtLeast(1)
        viewportH = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, viewportW, viewportH)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1e9f).coerceIn(0.001f, 0.05f)
        lastFrameNs = now
        fpsSmooth += ((1f / dt) - fpsSmooth) * 0.08f
        orbitTime += dt

        // Handle pending car/paint/teleport swaps cleanly on GL thread
        pendingPaint?.let {
            currentPaint = it
            pendingPaint = null
        }
        pendingSpec?.let { newSpec ->
            pendingSpec = null
            if (newSpec.id != currentSpec.id) {
                currentSpec = newSpec
                physics.spec = newSpec
                carModel?.release()
                carModel = RealCarFactory.uploadToGpu(RealCarFactory.buildBuffers(newSpec))
            }
        }
        pendingTeleport?.let { lm ->
            pendingTeleport = null
            physics.resetTo(lm.x, lm.z, lm.spawnYawDeg)
            snapChaseCamera()
        }
        if (pendingResetRoad) {
            pendingResetRoad = false
            // Snap gently back to nearest grand highway
            val rx = if (kotlin.math.abs(physics.x) < kotlin.math.abs(physics.z)) -4.5f else physics.x.coerceIn(-1400f, 1400f)
            val rz = if (kotlin.math.abs(physics.x) < kotlin.math.abs(physics.z)) physics.z.coerceIn(-1400f, 920f) else 4.5f
            physics.resetTo(rx, rz, physics.yawDeg)
            snapChaseCamera()
        }

        val activeTraffic = if (trafficEnabled && !isShowroomMode) traffic.agents else emptyList()
        if (!isShowroomMode) {
            if (trafficEnabled) traffic.update(dt, physics.x, physics.z)
            physics.step(dt, controls, worldMeshes?.colliders, activeTraffic)
        } else {
            showroomOrbitYaw = (showroomOrbitYaw + dt * 16f) % 360f
        }

        // Update zero-lag GPU dashboard gauge display (only repaints when speed/gear/rpm changes!)
        val speedKmh = (physics.speedMps * 3.6f).toInt()
        gaugeRenderer.updateIfDirty(
            style = currentSpec.dashboardStyle,
            speedKmh = if (isShowroomMode) 0 else speedKmh,
            rpmFrac = if (isShowroomMode) 0.16f else physics.rpmFrac,
            gear = if (isShowroomMode) "P" else physics.gearText,
            headlights = headlightsOn,
            carName = currentSpec.name,
            steerFrac = physics.steerAngleDeg / currentSpec.maxSteerDeg.coerceAtLeast(1f),
        )

        // Publish telemetry to Compose HUD
        publishTelemetry(speedKmh)

        // Compute Projection & View matrices
        val aspect = viewportW.toFloat() / viewportH.toFloat()
        val fov = if (!isShowroomMode && cameraMode == CameraMode.COCKPIT) 68f else 56f
        val near = if (!isShowroomMode && cameraMode == CameraMode.COCKPIT) 0.08f else 0.25f
        val far = graphicsQuality.drawDistance + 120f
        Matrix.perspectiveM(projMatrix, 0, fov, aspect, near, far)

        val camTarget = computeCamera(dt)
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, camTarget[0], camTarget[1], camTarget[2], 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        Matrix.invertM(invVpMatrix, 0, vpMatrix, 0)

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // Atmosphere colors by Time of Day (or luxury twilight studio in Showroom)
        val night = if (isShowroomMode) 0.65f else timeOfDay.nightFactor
        val sunset = if (isShowroomMode) 0.25f else timeOfDay.sunsetFactor
        val skyTop = when {
            isShowroomMode -> floatArrayOf(0.04f, 0.07f, 0.14f)
            timeOfDay == TimeOfDay.DAY -> floatArrayOf(0.16f, 0.48f, 0.88f)
            timeOfDay == TimeOfDay.SUNSET -> floatArrayOf(0.18f, 0.15f, 0.36f)
            else -> floatArrayOf(0.02f, 0.04f, 0.10f)
        }
        val skyHorizon = when {
            isShowroomMode -> floatArrayOf(0.09f, 0.13f, 0.22f)
            timeOfDay == TimeOfDay.DAY -> floatArrayOf(0.68f, 0.84f, 0.96f)
            timeOfDay == TimeOfDay.SUNSET -> floatArrayOf(0.96f, 0.46f, 0.22f)
            else -> floatArrayOf(0.06f, 0.09f, 0.18f)
        }
        val sunColor = when {
            isShowroomMode -> floatArrayOf(0.95f, 0.92f, 0.88f)
            timeOfDay == TimeOfDay.DAY -> floatArrayOf(1.0f, 0.97f, 0.90f)
            timeOfDay == TimeOfDay.SUNSET -> floatArrayOf(1.0f, 0.58f, 0.26f)
            else -> floatArrayOf(0.45f, 0.56f, 0.82f)
        }
        val sunDir = when {
            isShowroomMode -> floatArrayOf(0.4f, 0.82f, 0.4f)
            timeOfDay == TimeOfDay.DAY -> floatArrayOf(0.35f, 0.85f, 0.38f)
            timeOfDay == TimeOfDay.SUNSET -> floatArrayOf(-0.65f, 0.24f, -0.72f)
            else -> floatArrayOf(-0.30f, 0.72f, 0.62f)
        }

        // 1. Render Sky Dome (with stars & moon at night!)
        drawSky(skyTop, skyHorizon, sunColor, sunDir, night + sunset * 0.1f)

        // 2. Activate main PBR shader
        GLES30.glUseProgram(mainProgram)
        GLES30.glUniform3f(uCamPos, camX, camY, camZ)
        GLES30.glUniform3f(uSunDir, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniform3f(uSunColor, sunColor[0], sunColor[1], sunColor[2])
        GLES30.glUniform3f(uSkyTop, skyTop[0], skyTop[1], skyTop[2])
        GLES30.glUniform3f(uSkyHorizon, skyHorizon[0], skyHorizon[1], skyHorizon[2])
        GLES30.glUniform1f(uNight, night)
        GLES30.glUniform1f(uHeadlights, if (headlightsOn || night > 0.4f) 1f else 0f)
        GLES30.glUniform1f(uBraking, if (physics.isBraking) 1f else 0f)
        GLES30.glUniform1f(uDrawDist, graphicsQuality.drawDistance)

        val carYawRad = Math.toRadians((if (isShowroomMode) 0f else physics.yawDeg).toDouble()).toFloat()
        val fwdX = sin(carYawRad)
        val fwdZ = cos(carYawRad)
        GLES30.glUniform3f(uCarPos, if (isShowroomMode) 0f else physics.x, if (isShowroomMode) 0f else physics.y, if (isShowroomMode) 0f else physics.z)
        GLES30.glUniform3f(uCarFwd, fwdX, 0f, fwdZ)

        // Bind live 3D gauge texture to texture unit 0
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, gaugeRenderer.texId)
        GLES30.glUniform1i(uGaugeTex, 0)

        if (isShowroomMode) {
            // Draw showroom studio turntable
            Matrix.setIdentityM(modelMatrix, 0)
            GLES30.glUniform1f(uUsePaintOverride, 0f)
            uploadModelAndDraw(modelMatrix, worldMeshes?.showroomFloor)
            drawPlayerCar(0f, 0f, 0f, 0f, isInteriorView = false)
        } else {
            // Draw open world opaque terrain, highways, skyscrapers, India Gate, Pink City Bazaar, Goa Lighthouse
            Matrix.setIdentityM(modelMatrix, 0)
            GLES30.glUniform1f(uUsePaintOverride, 0f)
            uploadModelAndDraw(modelMatrix, worldMeshes?.opaque)

            // Draw live Indian AI traffic
            if (trafficEnabled) {
                drawTraffic()
            }

            // Draw player car (opaque body + unique 3D dashboard + steering wheel + spinning alloy wheels)
            drawPlayerCar(physics.x, physics.y, physics.z, physics.yawDeg, isInteriorView = cameraMode == CameraMode.COCKPIT)

            // Draw translucent pass (Arabian Sea, night streetlamp ground pools, car glass, GPS sky beacon)
            GLES30.glDepthMask(false)
            Matrix.setIdentityM(modelMatrix, 0)
            GLES30.glUniform1f(uUsePaintOverride, 0f)
            uploadModelAndDraw(modelMatrix, worldMeshes?.translucent)

            // GPS destination sky pillar
            activeGpsTarget?.let { target ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, target.x, 0f, target.z)
                uploadModelAndDraw(modelMatrix, gpsBeaconMesh)
            }

            // Player car fitted translucent windows
            carModel?.let { cm ->
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, physics.x, physics.y, physics.z)
                Matrix.rotateM(modelMatrix, 0, physics.yawDeg, 0f, 1f, 0f)
                uploadModelAndDraw(modelMatrix, cm.bodyGlass)
            }
            GLES30.glDepthMask(true)
        }
    }

    private fun drawPlayerCar(px: Float, py: Float, pz: Float, yawDeg: Float, isInteriorView: Boolean) {
        val cm = carModel ?: return

        // Base car world transform
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, px, py, pz)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)

        // Apply custom paint color override
        GLES30.glUniform1f(uUsePaintOverride, 1f)
        GLES30.glUniform3f(uPaintColor, currentPaint.r, currentPaint.g, currentPaint.b)

        // Body shell + unique 3D dashboard
        uploadModelAndDraw(modelMatrix, cm.bodyOpaque)
        GLES30.glUniform1f(uUsePaintOverride, 0f)
        uploadModelAndDraw(modelMatrix, cm.dashboard)

        // Animated rotatable steering wheel at exact Indian RHD pivot!
        val env = cm.cabinEnvelope
        System.arraycopy(modelMatrix, 0, tempMatrix, 0, 16)
        Matrix.translateM(tempMatrix, 0, env.wheelPivotX, env.wheelPivotY, env.wheelPivotZ)
        Matrix.rotateM(tempMatrix, 0, -18f, 1f, 0f, 0f) // ergonomic steering tilt
        Matrix.rotateM(tempMatrix, 0, -physics.steerAngleDeg * 5.2f, 0f, 0f, 1f)
        uploadModelAndDraw(tempMatrix, cm.steeringWheel)

        // 4 spinning alloy wheels (front two visibly steer!)
        if (!isInteriorView) {
            cm.wheelPositions.forEachIndexed { idx, wp ->
                System.arraycopy(modelMatrix, 0, tempMatrix, 0, 16)
                Matrix.translateM(tempMatrix, 0, wp[0], wp[1], wp[2])
                if (idx < 2) {
                    Matrix.rotateM(tempMatrix, 0, physics.steerAngleDeg, 0f, 1f, 0f)
                }
                Matrix.rotateM(tempMatrix, 0, physics.wheelSpinDeg, 1f, 0f, 0f)
                uploadModelAndDraw(tempMatrix, cm.wheel)
            }
        }

        // In showroom mode, render fitted glass right after car body
        if (isShowroomMode) {
            GLES30.glDepthMask(false)
            uploadModelAndDraw(modelMatrix, cm.bodyGlass)
            GLES30.glDepthMask(true)
        }
    }

    private fun drawTraffic() {
        val tm = trafficMeshes ?: return
        val maxDist = graphicsQuality.drawDistance * 0.72f
        for (a in traffic.agents) {
            if (hypot(a.x - physics.x, a.z - physics.z) > maxDist) continue
            val mesh = tm.meshes[a.type] ?: continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, a.x, WorldMath.terrainHeight(a.x, a.z), a.z)
            Matrix.rotateM(modelMatrix, 0, a.yawDeg, 0f, 1f, 0f)
            GLES30.glUniform1f(uUsePaintOverride, 1f)
            GLES30.glUniform3f(uPaintColor, a.colorRgb[0], a.colorRgb[1], a.colorRgb[2])
            uploadModelAndDraw(modelMatrix, mesh)
        }
        GLES30.glUniform1f(uUsePaintOverride, 0f)
    }

    private fun computeCamera(dt: Float): FloatArray {
        if (isShowroomMode) {
            val rad = Math.toRadians(showroomOrbitYaw.toDouble()).toFloat()
            val dist = (currentSpec.length * 1.18f).coerceIn(4.6f, 6.2f)
            camX = sin(rad) * dist
            camY = currentSpec.height * 0.92f + 0.45f
            camZ = cos(rad) * dist
            return floatArrayOf(0f, currentSpec.height * 0.46f, 0f)
        }

        val yawRad = Math.toRadians(physics.yawDeg.toDouble()).toFloat()
        val fwdX = sin(yawRad)
        val fwdZ = cos(yawRad)
        val rightX = -cos(yawRad)
        val rightZ = sin(yawRad)

        return when (cameraMode) {
            CameraMode.COCKPIT -> {
                // Authentic Indian Right-Hand Drive driver eye position with clear view of BOTH 3D dashboard AND road ahead!
                val env = carModel?.cabinEnvelope
                val lx = env?.driverX ?: -0.34f
                val ly = (env?.eyeY ?: 1.24f) + 0.03f
                val lz = (env?.eyeZ ?: -0.10f) - 0.02f
                camX = physics.x + fwdX * lz - rightX * lx
                camY = physics.y + ly
                camZ = physics.z + fwdZ * lz - rightZ * lx
                // Subtle look-into-turn head rotation + slight downward pitch so full 3D dashboard & steering wheel are clearly visible!
                val lookYaw = Math.toRadians((physics.yawDeg + physics.steerAngleDeg * 0.25f).toDouble()).toFloat()
                floatArrayOf(
                    camX + sin(lookYaw) * 14f,
                    camY - 1.45f,
                    camZ + cos(lookYaw) * 14f,
                )
            }

            CameraMode.HOOD -> {
                val hoodZ = currentSpec.length * 0.14f
                val hoodY = currentSpec.height * 0.78f
                camX = physics.x + fwdX * hoodZ
                camY = physics.y + hoodY
                camZ = physics.z + fwdZ * hoodZ
                floatArrayOf(physics.x + fwdX * 26f, physics.y + hoodY - 0.8f, physics.z + fwdZ * 26f)
            }

            CameraMode.ORBIT -> {
                val a = yawRad + PI.toFloat() + sin(orbitTime * 0.55f) * 0.75f
                val d = currentSpec.length * 1.65f
                camX = physics.x + sin(a) * d
                camY = physics.y + currentSpec.height * 1.45f + 0.9f
                camZ = physics.z + cos(a) * d
                floatArrayOf(physics.x, physics.y + currentSpec.height * 0.5f, physics.z)
            }

            CameraMode.CHASE -> {
                val followDist = (currentSpec.length * 1.38f + (physics.speedMps * 0.045f)).coerceIn(5.4f, 8.6f)
                val followHeight = currentSpec.height * 1.18f + 0.85f
                val desiredX = physics.x - fwdX * followDist
                val desiredY = maxOf(WorldMath.terrainHeight(desiredX, physics.z - fwdZ * followDist) + 1.2f, physics.y + followHeight)
                val desiredZ = physics.z - fwdZ * followDist
                val lerp = 1f - kotlin.math.exp(-dt * 8.5f)
                camX += (desiredX - camX) * lerp
                camY += (desiredY - camY) * lerp
                camZ += (desiredZ - camZ) * lerp
                floatArrayOf(
                    physics.x + fwdX * 7.5f,
                    physics.y + currentSpec.height * 0.58f,
                    physics.z + fwdZ * 7.5f,
                )
            }
        }
    }

    private fun snapChaseCamera() {
        val yawRad = Math.toRadians(physics.yawDeg.toDouble()).toFloat()
        camX = physics.x - sin(yawRad) * 6.4f
        camY = physics.y + 2.8f
        camZ = physics.z - cos(yawRad) * 6.4f
    }

    private fun publishTelemetry(speedKmh: Int) {
        val target = activeGpsTarget
        var bearingRel: Float? = null
        var distM = 0
        if (target != null) {
            val dx = target.x - physics.x
            val dz = target.z - physics.z
            distM = hypot(dx, dz).toInt()
            val worldBearingDeg = (atan2(dx.toDouble(), dz.toDouble()) * 180.0 / PI).toFloat()
            // Relative angle for HUD GPS navigation arrow (0° = straight ahead!)
            bearingRel = WorldMath.normalizeAngleDeg(physics.yawDeg - worldBearingDeg)
            if (distM < 22) {
                activeGpsTarget = null
            }
        }
        telemetryRef.set(
            TelemetrySnapshot(
                speedKmh = speedKmh,
                gear = physics.gearText,
                rpmFrac = physics.rpmFrac,
                carX = physics.x,
                carZ = physics.z,
                yawDeg = physics.yawDeg,
                gpsBearingDeg = bearingRel,
                gpsDistanceM = distM,
                fps = fpsSmooth.toInt().coerceIn(1, 120),
            ),
        )
    }

    private fun uploadModelAndDraw(model: FloatArray, mesh: GpuMesh?) {
        if (mesh == null) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvpMatrix, 0)
        mesh.draw()
    }

    private fun drawSky(top: FloatArray, hor: FloatArray, sunCol: FloatArray, sunDir: FloatArray, night: Float) {
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProgram)
        GLES30.glUniform3f(skyTopLoc, top[0], top[1], top[2])
        GLES30.glUniform3f(skyHorizonLoc, hor[0], hor[1], hor[2])
        GLES30.glUniform3f(skySunColLoc, sunCol[0], sunCol[1], sunCol[2])
        GLES30.glUniform3f(skySunDirLoc, sunDir[0], sunDir[1], sunDir[2])
        GLES30.glUniformMatrix4fv(skyInvVpLoc, 1, false, invVpMatrix, 0)
        GLES30.glUniform1f(skyNightLoc, night)
        GLES30.glBindVertexArray(skyVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
        GLES30.glDepthMask(true)
    }

    private fun initSkyQuad() {
        val verts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val vaos = IntArray(1); val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        skyVao = vaos[0]; skyVbo = vbos[0]
        GLES30.glBindVertexArray(skyVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        val bb = ByteBuffer.allocateDirect(verts.size * 4).order(ByteOrder.nativeOrder())
        bb.asFloatBuffer().put(verts).position(0)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, bb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun cacheUniforms() {
        uMvp = GLES30.glGetUniformLocation(mainProgram, "uMvp")
        uModel = GLES30.glGetUniformLocation(mainProgram, "uModel")
        uCamPos = GLES30.glGetUniformLocation(mainProgram, "uCamPos")
        uSunDir = GLES30.glGetUniformLocation(mainProgram, "uSunDir")
        uSunColor = GLES30.glGetUniformLocation(mainProgram, "uSunColor")
        uSkyTop = GLES30.glGetUniformLocation(mainProgram, "uSkyTop")
        uSkyHorizon = GLES30.glGetUniformLocation(mainProgram, "uSkyHorizon")
        uNight = GLES30.glGetUniformLocation(mainProgram, "uNight")
        uHeadlights = GLES30.glGetUniformLocation(mainProgram, "uHeadlights")
        uBraking = GLES30.glGetUniformLocation(mainProgram, "uBraking")
        uCarPos = GLES30.glGetUniformLocation(mainProgram, "uCarPos")
        uCarFwd = GLES30.glGetUniformLocation(mainProgram, "uCarFwd")
        uUsePaintOverride = GLES30.glGetUniformLocation(mainProgram, "uUsePaintOverride")
        uPaintColor = GLES30.glGetUniformLocation(mainProgram, "uPaintColor")
        uDrawDist = GLES30.glGetUniformLocation(mainProgram, "uDrawDist")
        uGaugeTex = GLES30.glGetUniformLocation(mainProgram, "uGaugeTex")

        skyTopLoc = GLES30.glGetUniformLocation(skyProgram, "uSkyTop")
        skyHorizonLoc = GLES30.glGetUniformLocation(skyProgram, "uSkyHorizon")
        skySunColLoc = GLES30.glGetUniformLocation(skyProgram, "uSunColor")
        skySunDirLoc = GLES30.glGetUniformLocation(skyProgram, "uSunDir")
        skyInvVpLoc = GLES30.glGetUniformLocation(skyProgram, "uInvViewProj")
        skyNightLoc = GLES30.glGetUniformLocation(skyProgram, "uNight")
    }
}
