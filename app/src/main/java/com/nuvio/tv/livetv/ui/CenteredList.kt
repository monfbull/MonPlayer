package com.nuvio.tv.livetv.ui

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos

/**
 * The row at the top of the screen that puts row [target] in the middle one, of [rows] on screen
 * and [count] in the list. Near either end the list stays put and the highlight does the moving.
 */
internal fun centeredTop(target: Int, count: Int, rows: Int): Int =
    (target - (rows - 1).coerceAtLeast(0) / 2).coerceIn(0, (count - rows).coerceAtLeast(0))

/** How many whole rows fit, going by the usual row (a playlist's heading is a little different). */
private fun LazyListLayoutInfo.wholeRows(): Int {
    val size = visibleItemsInfo.groupingBy { it.size }.eachCount().maxByOrNull { it.value }?.key ?: return 0
    val pitch = size + mainAxisItemSpacing
    return if (pitch <= 0) 0 else ((viewportEndOffset + mainAxisItemSpacing) / pitch).coerceAtLeast(1)
}

internal fun LazyListState.isWhollyVisible(index: Int): Boolean = layoutInfo.let { info ->
    info.visibleItemsInfo.any {
        it.index == index && it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
    }
}

/** Moves the list, in whole rows, so [target] is the middle row (see [centeredTop]). */
internal suspend fun LazyListState.centerRow(target: Int, count: Int = layoutInfo.totalItemsCount) {
    if (layoutInfo.visibleItemsInfo.isEmpty()) {
        // Not laid out yet: near enough first, then the middle once the rows can be measured.
        scrollToItem((target - 3).coerceAtLeast(0))
        repeat(2) { withFrameNanos { } }
    }
    val rows = layoutInfo.wholeRows()
    if (rows == 0) return
    var top = centeredTop(target, maxOf(count, target + 1), rows)
    if (firstVisibleItemIndex != top || firstVisibleItemScrollOffset != 0) scrollToItem(top)
    // Taller headings on screen can push the last rows partly off the bottom.
    repeat(3) {
        if (top >= target || isWhollyVisible(target)) return
        scrollToItem(++top)
    }
}
