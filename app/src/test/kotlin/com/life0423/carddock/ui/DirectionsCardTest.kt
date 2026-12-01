package com.life0423.carddock.ui

import org.junit.Assert.*
import org.junit.Test

class DirectionsCardTest {
    @Test fun coordinatesAndWaypointsFollowTheSelectedMap() {
        val amap = directionsUrl(true, "", "116.48,39.99,终点", "116,39", false)!!
        assertTrue(amap.contains("&via=116%2C39"))
        assertFalse(amap.contains("&from="))
        assertNull(directionsUrl(true, "", "188,26", "", false))
        assertNull(directionsUrl(true, "", "116,39", "116,38", true))
        val maps = directionsUrl(false, "北站", "A&B", "南门", true)!!
        assertTrue(maps.contains("travelmode=walking"))
        assertTrue(maps.contains("&waypoints="))
        assertTrue(maps.contains("destination=A%26B"))
    }
}
