package com.example

import com.example.engine.CarPhysics
import com.example.engine.DriveControls
import com.example.engine.SpatialColliderGrid
import com.example.engine.WorldMath
import com.example.vehicle.RealCarFactory
import com.example.vehicle.VehicleCatalog
import com.example.world.IndianTraffic
import com.example.world.IndianWorldFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun all14IndianCarsHaveValidGeometryAndDashboardFitsStrictlyInsideCabin() {
        assertEquals("Expected 14 Indian cars in catalog", 14, VehicleCatalog.all.size)
        val distinctIds = VehicleCatalog.all.map { it.id }.toSet()
        assertEquals(14, distinctIds.size)

        val distinctDashStyles = VehicleCatalog.all.map { it.dashboardStyle }.toSet()
        assertTrue("Expected diverse dashboard architectures across cars", distinctDashStyles.size >= 7)

        for (spec in VehicleCatalog.all) {
            val bufs = RealCarFactory.buildBuffers(spec)
            assertTrue("${spec.id} opaque mesh empty", bufs.bodyOpaque.vertexCount > 500)
            assertTrue("${spec.id} fitted glass mesh empty", bufs.bodyGlass.vertexCount > 30)
            assertTrue("${spec.id} dashboard mesh empty", bufs.dashboard.vertexCount > 100)
            assertTrue("${spec.id} steering wheel empty", bufs.steeringWheel.vertexCount > 100)
            assertEquals(4, bufs.wheelPositions.size)

            // CRITICAL INVARIANT: Dashboard & instrument cluster NEVER poke outside cabin glass or windshield!
            val db = bufs.dashboardBounds
            val env = bufs.cabinEnvelope
            val halfW = spec.width * 0.5f
            assertTrue("${spec.id} dash pokes past -X side (${db.minX} < -$halfW)", db.minX >= -env.halfWidth - 0.01f)
            assertTrue("${spec.id} dash pokes past +X side (${db.maxX} > $halfW)", db.maxX <= env.halfWidth + 0.01f)
            assertTrue("${spec.id} dash pokes through windshield (${db.maxZ} > ${env.cowlZ})", db.maxZ <= env.cowlZ)
            assertTrue("${spec.id} dash pokes through roof (${db.maxY} > ${env.roofY})", db.maxY <= env.roofY)
            // Authentic Indian Right-Hand Drive check (driver sits at negative X)
            assertTrue("${spec.id} driver should be Indian RHD (-X)", env.driverX < 0f)
        }
    }

    @Test
    fun highSpeedCarNeverPassesThroughThinPoleOrBuildingWall() {
        val grid = SpatialColliderGrid(32f)
        // Thin 0.7m streetlamp pole dead ahead at (0, 20)
        grid.addBox(0f, 20f, 0.35f, 0.35f, 9f, "thin_pole")

        val gtr = VehicleCatalog.byId("tiranga_gtr")
        val physics = CarPhysics(gtr)
        physics.resetTo(0f, 0f, 0f) // Facing +Z directly at the thin pole
        physics.vz = 72f // ~260 km/h!

        repeat(40) {
            physics.step(0.016f, DriveControls(throttle = 1f), grid)
        }

        assertTrue("Car should register collision with thin pole", physics.collisionImpacts > 0)
        assertTrue(
            "Car must NEVER tunnel past thin pole at z=20 (actual z=${physics.z})",
            physics.z < 20f,
        )
    }

    @Test
    fun expandedIndianWorldBuildsWithCollidersAndTrafficRoutes() {
        val world = IndianWorldFactory.buildBuffers()
        assertTrue("World opaque mesh should be rich", world.opaque.vertexCount > 10_000)
        assertTrue("World translucent mesh should include sea & night halos", world.translucent.vertexCount > 100)
        assertTrue("World must register solid building/lamp/gantry colliders", world.colliders.size > 120)

        // Ensure central highway corridors remain flat at y=0 (zero terrain seam bumps)
        assertEquals(0f, WorldMath.terrainHeight(0f, -120f), 0.001f)
        assertEquals(0f, WorldMath.terrainHeight(880f, 0f), 0.001f)
        assertEquals(0f, WorldMath.terrainHeight(-880f, -880f), 0.001f)

        val traffic = IndianTraffic()
        assertTrue("Expected at least 30 live Indian AI vehicles", traffic.agents.size >= 30)
        val firstStartZ = traffic.agents.first().z
        traffic.update(0.05f, 5000f, 5000f)
        assertTrue("Traffic agents should advance along routes", traffic.agents.first().z != firstStartZ)
    }
}
