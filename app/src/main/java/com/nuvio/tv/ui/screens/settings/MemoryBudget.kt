package com.nuvio.tv.ui.screens.settings

import android.content.Context
import android.util.Log
import com.nuvio.tv.ui.screens.player.NuvioExoPlayerPerformanceHelper

/**
 * How much memory the app really gets on this box. MonPlayer keeps only what Live TV reads
 * (the heap figure and the low-RAM tier); the figures are worked out exactly as before.
 */
object MemoryBudget {
    const val TAG = "MemoryBudget"

    private const val HIGH_HEAP_THRESHOLD_MB = 512L
    private const val ONE_GB_CLASS_MAX_BYTES = (1.15 * 1024 * 1024 * 1024).toLong()

    internal data class Snapshot(
        /** Heap the budgets are taken from; half of maxMemory() on a 1 GB device with a 512 MB+ largeHeap. */
        val heapMb: Long,
        val isLowRamTier: Boolean,
    )

    @Volatile
    private var snapshot: Snapshot? = null

    /** Takes the device's memory snapshot once (Application.onCreate, before super.onCreate()). */
    fun init(context: Context) {
        snapshot = snapshotFor(
            maxHeapMb = runtimeMaxHeapMb(),
            physicalRamBytes = NuvioExoPlayerPerformanceHelper.getDevicePhysicalRamBytes(context),
        )
        Log.i(TAG, "Memory budget: $snapshot")
    }

    // A read before init() gets the max-heap figure for this read only, so a later init() still applies.
    private val current: Snapshot
        get() = snapshot ?: snapshotFor(runtimeMaxHeapMb(), physicalRamBytes = 0L)

    /** Heap the player's buffer and the image cache are sized from. */
    val heapMb: Long get() = current.heapMb

    /** True when the budget heap is below the high-RAM threshold. */
    val isLowRamTier: Boolean get() = current.isLowRamTier

    private fun runtimeMaxHeapMb(): Long = Runtime.getRuntime().maxMemory() / (1024L * 1024L)

    internal fun snapshotFor(maxHeapMb: Long, physicalRamBytes: Long): Snapshot {
        val heapMb = budgetHeapMb(maxHeapMb, physicalRamBytes)
        return Snapshot(heapMb = heapMb, isLowRamTier = heapMb < HIGH_HEAP_THRESHOLD_MB)
    }

    // Some 1 GB TVs ship dalvik.vm.heapsize=512m, so largeHeap reports a high-RAM heap on a device
    // that can't back it. Only that case is resized: half the heap, the same 1 GB class as
    // NuvioExoPlayerPerformanceHelper.getSafeNativeMemoryLimitMb().
    internal fun budgetHeapMb(maxHeapMb: Long, physicalRamBytes: Long): Long =
        if (maxHeapMb >= HIGH_HEAP_THRESHOLD_MB && physicalRamBytes in 1 until ONE_GB_CLASS_MAX_BYTES) {
            maxHeapMb / 2
        } else {
            maxHeapMb
        }
}
