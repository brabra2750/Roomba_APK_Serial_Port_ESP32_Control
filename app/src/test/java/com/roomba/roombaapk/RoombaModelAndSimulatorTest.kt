package com.roomba.roombaapk

import com.roomba.roombaapk.data.model.AppSettings
import com.roomba.roombaapk.data.model.RoombaStatus
import org.junit.Assert.assertEquals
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


}
