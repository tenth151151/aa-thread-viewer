package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Entity

/**
 * 保存する、板のスレッドごとの記録。板の URL ([boardUrl]) とスレッドのキー ([threadKey]) の組で 1 件になる。
 * データを残して板を消したときに記録を残すため、`boards` への外部キーは付けない。
 */
@Entity(tableName = "reading_positions", primaryKeys = ["boardUrl", "threadKey"])
data class ReadingPositionEntity(
    val boardUrl: String,
    val threadKey: String,
    val lastViewedNumber: Int,
    val readUpToNumber: Int,
    // 保存したときの dat のレス数 (読めなかったレスも含む)。この列がない版で保存した記録は null である。
    val datPostCount: Int?,
)
