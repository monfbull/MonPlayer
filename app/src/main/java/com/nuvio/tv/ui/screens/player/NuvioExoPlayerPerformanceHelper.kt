package com.nuvio.tv.ui.screens.player

import android.content.Context

/** MonPlayer keeps only the device-memory reading Live TV uses. */
object NuvioExoPlayerPerformanceHelper {
    private fun getRamFromMemInfo(): Long = try {
        val file = java.io.File("/proc/meminfo")
        if (file.exists()) {
            file.useLines { lines ->
                val firstLine = lines.firstOrNull() ?: ""
                val match = java.util.regex.Pattern.compile("\\d+").matcher(firstLine)
                if (match.find()) match.group().toLong() * 1024L else 0L
            }
        } else 0L
    } catch (e: Exception) {
        0L
    }

    @Volatile
    private var cachedDevicePhysicalRamBytes: Long = 0L

    /** The total physical memory of the device in bytes. */
    fun getDevicePhysicalRamBytes(context: Context): Long {
        if (cachedDevicePhysicalRamBytes > 0L) return cachedDevicePhysicalRamBytes
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        if (activityManager != null) {
            val memoryInfo = android.app.ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            if (memoryInfo.totalMem > 0L) {
                cachedDevicePhysicalRamBytes = memoryInfo.totalMem
                return memoryInfo.totalMem
            }
        }
        val ram = getRamFromMemInfo()
        if (ram > 0L) cachedDevicePhysicalRamBytes = ram
        return ram
    }
}
