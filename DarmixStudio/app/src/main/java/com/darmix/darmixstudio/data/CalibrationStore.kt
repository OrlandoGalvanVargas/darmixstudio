package com.darmix.darmixstudio.data

import android.content.Context
import androidx.core.content.edit

data class RouteCalibration(val frames: Long, val exact: Boolean)

class CalibrationStore(context: Context) {

    private val prefs = context.getSharedPreferences("route_calibration", Context.MODE_PRIVATE)

    fun correctionFrames(routeKey: String): Long? = lookup(routeKey)?.frames

    fun lookup(routeKey: String): RouteCalibration? {
        if (routeKey.isEmpty()) return null
        if (prefs.contains(frameKey(routeKey))) return RouteCalibration(prefs.getLong(frameKey(routeKey), 0L), true)
        val device = deviceKey(routeKey)
        if (prefs.contains(deviceFrameKey(device))) return RouteCalibration(prefs.getLong(deviceFrameKey(device), 0L), false)
        return null
    }

    fun save(routeKey: String, correctionFrames: Long) {
        if (routeKey.isEmpty()) return
        val now = System.currentTimeMillis()
        prefs.edit {
            putLong(frameKey(routeKey), correctionFrames)
            putLong(timeKey(routeKey), now)
            putLong(deviceFrameKey(deviceKey(routeKey)), correctionFrames)
        }
    }

    fun clear(routeKey: String) {
        if (routeKey.isEmpty()) return
        prefs.edit {
            remove(frameKey(routeKey))
            remove(timeKey(routeKey))
            remove(deviceFrameKey(deviceKey(routeKey)))
        }
    }

    private fun deviceKey(routeKey: String): String {
        val output = routeKey.substringBefore('|')
        return output.substringBeforeLast(':')
    }

    private fun frameKey(routeKey: String) = "frames::$routeKey"
    private fun timeKey(routeKey: String) = "time::$routeKey"
    private fun deviceFrameKey(deviceKey: String) = "device::$deviceKey"
}
