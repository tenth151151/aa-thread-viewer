package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow

/** 板の一覧を保存するデータ源。保存先 (Room) を隠す。 */
interface BoardStore {
    /** 板を、足した順に出す。足されたり変わったりするたびに、新しい一覧を出す。 */
    fun observeAll(): Flow<List<Board>>

    /** 板を足して true を返す。同じ URL の板がすでにあるときは、足さずに false を返す。 */
    suspend fun insert(board: Board): Boolean
}
