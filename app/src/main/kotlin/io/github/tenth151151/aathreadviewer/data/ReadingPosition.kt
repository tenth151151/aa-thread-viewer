package io.github.tenth151151.aathreadviewer.data

/**
 * 板のスレッドの記録。どちらもレス番号で、読めなかったレスも番号を持つ。
 * [lastViewed] は最後に見ていた位置、[readUpTo] は読んだところである。
 */
data class ReadingPosition(
    val lastViewed: Int,
    val readUpTo: Int,
)
