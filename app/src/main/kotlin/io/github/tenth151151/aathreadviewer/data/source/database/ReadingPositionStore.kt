package io.github.tenth151151.aathreadviewer.data.source.database

import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import kotlinx.coroutines.flow.Flow

/** 板のスレッドごとの記録を保存するデータ源。保存先 (Room) を隠す。 */
interface ReadingPositionStore {
    /** 板 [boardUrl] (`Board.url`) のスレッド [threadKey] の記録を返す。記録がなければ null を返す。 */
    suspend fun find(
        boardUrl: String,
        threadKey: String,
    ): ReadingPosition?

    /** 板 [boardUrl] の記録を、スレッドのキーごとの Map で出す。記録が変わるたびに、新しい Map を出す。 */
    fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>>

    /** 板 [boardUrl] のスレッド [threadKey] の記録を、[position] で上書きする。 */
    suspend fun save(
        boardUrl: String,
        threadKey: String,
        position: ReadingPosition,
    )
}
