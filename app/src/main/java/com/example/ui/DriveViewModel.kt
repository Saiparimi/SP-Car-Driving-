package com.example.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.lifecycle.ViewModel
import com.example.engine.CameraMode
import com.example.engine.DriveControls
import com.example.engine.GpsLandmark
import com.example.engine.GraphicsQuality
import com.example.engine.TelemetrySnapshot
import com.example.engine.TimeOfDay
import com.example.vehicle.PaintSwatch
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleCategory
import com.example.vehicle.VehicleSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.PI
import kotlin.math.sin

data class DriveUiState(
    val inShowroom: Boolean = true,
    val selectedCategory: VehicleCategory = VehicleCategory.ALL,
    val selectedCar: VehicleSpec = VehicleCatalog.all.first(),
    val selectedPaint: PaintSwatch = VehicleCatalog.paintSwatches[VehicleCatalog.all.first().defaultPaintIndex],
    val cameraMode: CameraMode = CameraMode.CHASE,
    val timeOfDay: TimeOfDay = TimeOfDay.NIGHT,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.HIGH,
    val headlightsOn: Boolean = true,
    val trafficEnabled: Boolean = true,
    val showGpsSheet: Boolean = false,
    val showQuickMenu: Boolean = false,
    val activeGpsTarget: GpsLandmark? = null,
    val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
)

class DriveViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(DriveUiState())
    val uiState: StateFlow<DriveUiState> = _uiState.asStateFlow()

    private var gasPressed = false
    private var brakePressed = false
    private var leftPressed = false
    private var rightPressed = false

    fun currentControls(): DriveControls {
        val steer = (if (leftPressed) 1f else 0f) + (if (rightPressed) -1f else 0f)
        return DriveControls(
            throttle = if (gasPressed) 1f else 0f,
            brake = if (brakePressed) 1f else 0f,
            steer = steer,
        )
    }

    fun selectCategory(cat: VehicleCategory) {
        _uiState.update { it.copy(selectedCategory = cat) }
    }

    fun selectCar(spec: VehicleSpec) {
        val paint = VehicleCatalog.paintSwatches.getOrElse(spec.defaultPaintIndex) { VehicleCatalog.paintSwatches.first() }
        _uiState.update { it.copy(selectedCar = spec, selectedPaint = paint) }
    }

    fun selectPaint(paint: PaintSwatch) {
        _uiState.update { it.copy(selectedPaint = paint) }
    }

    fun enterDriving() {
        _uiState.update { it.copy(inShowroom = false, showQuickMenu = false, showGpsSheet = false) }
    }

    fun returnToShowroom() {
        clearInputs()
        _uiState.update { it.copy(inShowroom = true, showQuickMenu = false, showGpsSheet = false) }
    }

    fun cycleCamera() {
        _uiState.update { state ->
            val modes = CameraMode.entries
            val next = modes[(state.cameraMode.ordinal + 1) % modes.size]
            state.copy(cameraMode = next)
        }
    }

    fun setCameraMode(mode: CameraMode) {
        _uiState.update { it.copy(cameraMode = mode) }
    }

    fun setTimeOfDay(tod: TimeOfDay) {
        _uiState.update {
            it.copy(
                timeOfDay = tod,
                headlightsOn = if (tod == TimeOfDay.NIGHT) true else it.headlightsOn,
            )
        }
    }

    fun toggleHeadlights() {
        _uiState.update { it.copy(headlightsOn = !it.headlightsOn) }
    }

    fun toggleTraffic() {
        _uiState.update { it.copy(trafficEnabled = !it.trafficEnabled) }
    }

    fun toggleQuality() {
        _uiState.update {
            it.copy(
                graphicsQuality = if (it.graphicsQuality == GraphicsQuality.HIGH) GraphicsQuality.ECO else GraphicsQuality.HIGH,
            )
        }
    }

    fun setGpsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showGpsSheet = visible, showQuickMenu = false) }
    }

    fun setQuickMenuVisible(visible: Boolean) {
        _uiState.update { it.copy(showQuickMenu = visible) }
    }

    fun setGpsTarget(landmark: GpsLandmark?) {
        _uiState.update { it.copy(activeGpsTarget = landmark, showGpsSheet = false) }
    }

    fun updateTelemetry(snapshot: TelemetrySnapshot) {
        _uiState.update { state ->
            // Clear target when arrived
            val target = if (snapshot.gpsBearingDeg == null && state.activeGpsTarget != null && snapshot.gpsDistanceM < 25) {
                null
            } else {
                state.activeGpsTarget
            }
            state.copy(telemetry = snapshot, activeGpsTarget = target)
        }
    }

    fun setGas(pressed: Boolean) { gasPressed = pressed }
    fun setBrake(pressed: Boolean) { brakePressed = pressed }
    fun setLeft(pressed: Boolean) { leftPressed = pressed }
    fun setRight(pressed: Boolean) { rightPressed = pressed }

    fun clearInputs() {
        gasPressed = false
        brakePressed = false
        leftPressed = false
        rightPressed = false
    }

    fun honkHorn() {
        Thread {
            try {
                val sampleRate = 22050
                val durationMs = 260
                val count = (sampleRate * durationMs) / 1000
                val samples = ShortArray(count)
                // Classic Indian dual-tone F# / A# car horn!
                for (i in 0 until count) {
                    val t = i.toDouble() / sampleRate
                    val env = when {
                        i < 400 -> i / 400.0
                        i > count - 600 -> (count - i) / 600.0
                        else -> 1.0
                    }
                    val wave = 0.55 * sin(2.0 * PI * 420.0 * t) + 0.45 * sin(2.0 * PI * 525.0 * t)
                    samples[i] = (wave * env * 18000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(durationMs + 40L)
                track.release()
            } catch (_: Throwable) {
                // Safe fallback if audio device is unavailable
            }
        }.start()
    }
}
