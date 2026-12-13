package com.roomba.roombaapk

import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.RoombaStatus
import com.roomba.roombaapk.data.model.SuctionPower
import com.roomba.roombaapk.data.repository.DemoRoombaSimulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoombaModelAndSimulatorTest {

    @Test
    fun statusFromApiMapsAllExpectedAliases() {
        assertEquals(RoombaStatus.OFFLINE, RoombaStatus.fromApi("offline"))
        assertEquals(RoombaStatus.ONLINE, RoombaStatus.fromApi("ready"))
        assertEquals(RoombaStatus.IDLE, RoombaStatus.fromApi("sleep"))
        assertEquals(RoombaStatus.CLEANING, RoombaStatus.fromApi("CLEAN"))
        assertEquals(RoombaStatus.PAUSED, RoombaStatus.fromApi("paused"))
        assertEquals(RoombaStatus.CHARGING, RoombaStatus.fromApi("charging"))
        assertEquals(RoombaStatus.RETURNING, RoombaStatus.fromApi("docking"))
        assertEquals(RoombaStatus.ERROR, RoombaStatus.fromApi("fault"))
        assertEquals(RoombaStatus.OFFLINE, RoombaStatus.fromApi(null))
    }

    @Test
    fun appSettingsBaseUrlStripsSchemeAndTrailingSlash() {
        val settings = AppSettings(espHost = "http://192.168.1.42/", espPort = 8080)
        assertEquals("http://192.168.1.42:8080", settings.baseUrl)
    }

    @Test
    fun simulatorTransitionsThroughCleanPauseDockAndError() {
        val sim = DemoRoombaSimulator()
        assertEquals(RoombaStatus.ONLINE, sim.currentState().status)

        val (cleaning, _) = sim.applyCommand("clean", SuctionPower.TURBO)
        assertEquals(RoombaStatus.CLEANING, cleaning.status)
        assertEquals(SuctionPower.TURBO, cleaning.suctionPower)
        assertTrue(cleaning.mainBrushOn)
        assertTrue(cleaning.sideBrushOn)

        val (paused, _) = sim.applyCommand("pause")
        assertEquals(RoombaStatus.PAUSED, paused.status)
        assertFalse(paused.mainBrushOn)

        val (returning, _) = sim.applyCommand("dock")
        assertEquals(RoombaStatus.RETURNING, returning.status)

        val errorState = sim.forceStatus(RoombaStatus.ERROR)
        assertEquals(RoombaStatus.ERROR, errorState.status)
        assertTrue(!errorState.errorMessage.isNullOrBlank())
    }
}
