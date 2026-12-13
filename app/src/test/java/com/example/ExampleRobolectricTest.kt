package com.example

import com.example.engine.CameraMode
import com.example.engine.TimeOfDay
import com.example.engine.WorldMath
import com.example.ui.DriveViewModel
import com.example.vehicle.VehicleCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleRobolectricTest {

    @Test
    fun showroomToDrivingAndGpsCujWorkCleanly() {
        val vm = DriveViewModel()
        assertTrue(vm.uiState.value.inShowroom)

        // Select an Indian SUV and custom paint
        val scorpio = VehicleCatalog.byId("scorpio_n")
        vm.selectCar(scorpio)
        assertEquals("scorpio_n", vm.uiState.value.selectedCar.id)
        vm.selectPaint(VehicleCatalog.paintSwatches.first())
        assertEquals("Saffron Blaze", vm.uiState.value.selectedPaint.name)

        // Switch to Night mode and enter driving
        vm.setTimeOfDay(TimeOfDay.NIGHT)
        assertTrue(vm.uiState.value.headlightsOn)
        vm.enterDriving()
        assertFalse(vm.uiState.value.inShowroom)

        // Cycle camera to Cockpit interior view
        vm.cycleCamera()
        assertEquals(CameraMode.COCKPIT, vm.uiState.value.cameraMode)

        // Open GPS map and set route to Delhi India Gate
        vm.setGpsSheetVisible(true)
        assertTrue(vm.uiState.value.showGpsSheet)
        val indiaGate = WorldMath.landmarks.first { it.id == "delhi" }
        vm.setGpsTarget(indiaGate)
        assertNotNull(vm.uiState.value.activeGpsTarget)
        assertFalse(vm.uiState.value.showGpsSheet)

        // Return to Showroom clears held inputs cleanly
        vm.setGas(true)
        vm.returnToShowroom()
        assertTrue(vm.uiState.value.inShowroom)
        assertEquals(0f, vm.currentControls().throttle, 0.001f)
    }
}
