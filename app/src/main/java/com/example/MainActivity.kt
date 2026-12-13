package com.example

import android.opengl.GLSurfaceView
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.CarGlRenderer
import com.example.ui.DriveViewModel
import com.example.ui.DrivingHudOverlay
import com.example.ui.GpsMapSheet
import com.example.ui.ShowroomLobbyOverlay
import com.example.ui.theme.BharatDriveTheme
import com.example.ui.theme.ObsidianBg
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BharatDriveTheme {
                BharatDriveApp()
            }
        }
    }
}

@Composable
fun BharatDriveApp(vm: DriveViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val renderer = remember {
        CarGlRenderer(
            initialSpec = state.selectedCar,
            initialPaint = state.selectedPaint,
        )
    }

    val glSurfaceView = remember(context) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(3)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(glSurfaceView) {
        glSurfaceView.onResume()
        onDispose {
            glSurfaceView.onPause()
        }
    }

    // Sync Compose state to OpenGL Renderer lock-free
    LaunchedEffect(
        state.inShowroom,
        state.selectedCar,
        state.selectedPaint,
        state.cameraMode,
        state.timeOfDay,
        state.graphicsQuality,
        state.headlightsOn,
        state.trafficEnabled,
        state.activeGpsTarget,
    ) {
        renderer.isShowroomMode = state.inShowroom
        renderer.requestCarChange(state.selectedCar, state.selectedPaint)
        renderer.cameraMode = state.cameraMode
        renderer.timeOfDay = state.timeOfDay
        renderer.graphicsQuality = state.graphicsQuality
        renderer.headlightsOn = state.headlightsOn
        renderer.trafficEnabled = state.trafficEnabled
        renderer.activeGpsTarget = state.activeGpsTarget
    }

    // Smooth 20 Hz telemetry & control polling loop (keeps Compose recompositions minimal!)
    LaunchedEffect(Unit) {
        while (true) {
            renderer.controls = vm.currentControls()
            vm.updateTelemetry(renderer.telemetryRef.get())
            delay(50L)
        }
    }

    // Predictive & standard Back navigation handling
    BackHandler(enabled = state.showGpsSheet || state.showQuickMenu || !state.inShowroom) {
        when {
            state.showGpsSheet -> vm.setGpsSheetVisible(false)
            state.showQuickMenu -> vm.setQuickMenuVisible(false)
            !state.inShowroom -> vm.returnToShowroom()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        // Live 3D OpenGL ES 3.0 Viewport (Showroom Turntable + 4km Open-World Driving)
        AndroidView(
            factory = { glSurfaceView },
            modifier = Modifier.fillMaxSize(),
        )

        if (state.inShowroom) {
            ShowroomLobbyOverlay(
                state = state,
                onSelectCategory = vm::selectCategory,
                onSelectCar = { car ->
                    vm.selectCar(car)
                },
                onSelectPaint = { paint ->
                    vm.selectPaint(paint)
                    renderer.requestPaintChange(paint)
                },
                onSelectTimeOfDay = vm::setTimeOfDay,
                onOrbitDrag = { delta ->
                    renderer.showroomOrbitYaw = (renderer.showroomOrbitYaw + delta) % 360f
                },
                onStartDriving = vm::enterDriving,
            )
        } else {
            DrivingHudOverlay(
                state = state,
                onOpenGpsMap = { vm.setGpsSheetVisible(true) },
                onToggleMenu = { vm.setQuickMenuVisible(!state.showQuickMenu) },
                onCycleCamera = vm::cycleCamera,
                onToggleHeadlights = vm::toggleHeadlights,
                onHonkHorn = vm::honkHorn,
                onSelectTimeOfDay = vm::setTimeOfDay,
                onToggleTraffic = vm::toggleTraffic,
                onToggleQuality = vm::toggleQuality,
                onResetToRoad = {
                    renderer.requestResetToRoad()
                    vm.setQuickMenuVisible(false)
                },
                onReturnToShowroom = vm::returnToShowroom,
                onLeftChanged = {
                    vm.setLeft(it)
                    renderer.controls = vm.currentControls()
                },
                onRightChanged = {
                    vm.setRight(it)
                    renderer.controls = vm.currentControls()
                },
                onBrakeChanged = {
                    vm.setBrake(it)
                    renderer.controls = vm.currentControls()
                },
                onGasChanged = {
                    vm.setGas(it)
                    renderer.controls = vm.currentControls()
                },
            )
        }

        if (state.showGpsSheet) {
            GpsMapSheet(
                state = state,
                onSetRoute = vm::setGpsTarget,
                onFastTravel = { lm ->
                    renderer.requestFastTravel(lm)
                    vm.setGpsTarget(null)
                    vm.setGpsSheetVisible(false)
                },
                onClearRoute = { vm.setGpsTarget(null) },
                onDismiss = { vm.setGpsSheetVisible(false) },
            )
        }
    }
}
