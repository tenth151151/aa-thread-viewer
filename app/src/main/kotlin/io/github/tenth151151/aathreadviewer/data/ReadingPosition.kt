package io.github.tenth151151.aathreadviewer.data

/**
 * 板のスレッドの記録。[lastViewed] と [readUpTo] はレス番号で、読めなかったレスも番号を持つ。
 * [lastViewed] は最後に見ていた位置、[readUpTo] は読んだところである。
 * [datPostCount] は、保存したときの dat のレス数 (読めなかったレスも含む) である。
 * レス数の列がない版で保存した記録と、画面から受けたばかりの位置では null になる。
 */
data class ReadingPosition(
    val lastViewed: Int,
    val readUpTo: Int,
    val datPostCount: Int? = null,
)
