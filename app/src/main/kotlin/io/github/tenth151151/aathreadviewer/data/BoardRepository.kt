package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow

/** 板の一覧を扱う Repository。 */
interface BoardRepository {
    /** 板を、足した順に出す。足されたり変わったりするたびに、新しい一覧を出す。 */
    fun observeBoards(): Flow<List<Board>>

    /**
     * 利用者が入れた [input] の URL の板を足す。
     * 足さなかったときの理由は、[AddBoardResult] で返す。
     */
    suspend fun addBoard(input: String): AddBoardResult
}

/** 板を足した結果。画面が、利用者に違う文で知らせるために分ける。 */
sealed interface AddBoardResult {
    /** 板を足した。 */
    data object Added : AddBoardResult

    /** 同じ URL の板がすでにある。足していない。 */
    data object AlreadyAdded : AddBoardResult

    /** https の URL ではない。足していない。 */
    data object NotHttps : AddBoardResult

    /** 板の URL として読めない。足していない。 */
    data object Unreadable : AddBoardResult

    /** 板のファイルか、板の一覧を、保存できなかった、または読めなかった。足していない。 */
    data object SaveFailed : AddBoardResult
}
