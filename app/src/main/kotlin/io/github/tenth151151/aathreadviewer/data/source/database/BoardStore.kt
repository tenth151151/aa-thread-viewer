package io.github.tenth151151.aathreadviewer.data.source.database

import io.github.tenth151151.aathreadviewer.data.Board
import kotlinx.coroutines.flow.Flow

/** 板の一覧を保存するデータ源。保存先 (Room) を隠す。 */
interface BoardStore {
    /** 板を、足した順に出す。足されたり変わったりするたびに、新しい一覧を出す。 */
    fun observeAll(): Flow<List<Board>>

    /** 板を足して true を返す。同じ URL の板がすでにあるときは、足さずに false を返す。 */
    suspend fun insert(board: Board): Boolean

    /** URL が [url] の板の表示名を [displayName] に変える。その板がなければ何もしない。 */
    suspend fun rename(
        url: String,
        displayName: String,
    )

    /**
     * URL が [url] の板を、一覧から消す。その板がなければ何もしない。板のファイルには触れない。
     * [deleteReadingPositions] が true のときは、その板のスレッドの記録も、同じトランザクションで消す。失敗したときは、どちらも残る。
     */
    suspend fun delete(
        url: String,
        deleteReadingPositions: Boolean,
    )
}
