package io.github.tenth151151.aathreadviewer.data.source.database

import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import io.github.tenth151151.aathreadviewer.data.BoardType

/**
 * 保存する板。[id] は足した順に増える番号で、一覧の並び順に使う。
 * [url] は、そろえた板のトップの URL で、重複しない。
 */
@Entity(tableName = "boards", indices = [Index(value = ["url"], unique = true)])
data class BoardEntity(
    val url: String,
    val displayName: String,
    val type: BoardType,
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
)
