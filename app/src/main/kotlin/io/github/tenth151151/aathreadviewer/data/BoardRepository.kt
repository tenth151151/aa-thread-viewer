package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow

/**
 * 板の一覧を扱う Repository。
 * 各関数に書いた失敗のほかの例外は、捕まえずに投げる。
 */
interface BoardRepository {
    /**
     * 板を、足した順に出す。足されたり変わったりするたびに、新しい一覧を出す。
     *
     * データベースのファイルが壊れていて読めないときなどは、Flow を [BoardListLoadException] で終える。
     * 呼び出し側は、これだけを「一覧を読めなかった」ものとして扱う。
     * 次のときは、この約束の外になる。
     * - データベースを開く段階で、ロックのファイルを開けないときや、スキーマや version が今のアプリと合わないと分かったときは、ほかの例外で終わることがある (Room 3.0.3 では [IllegalStateException])。
     * - 保存した値や列が今の型に合わないとき (例: [BoardType] の定数の名前を変えたり消したりしたあと) は、ほかの例外で終わることがある。
     * - 一覧を出したあとの読み直しで、変更の確認に失敗したときは、Flow を終えず、新しい一覧も出さないことがある (Room 3.0.3)。
     */
    fun observeBoards(): Flow<List<Board>>

    /**
     * 利用者が入れた [input] の URL の板を足す。[input] は、板のトップの URL か、スレッドの URL (`read.cgi` か `r.cgi` の形)。
     * スレッドの URL のときは、補った板の URL の板を足す ([BoardUrl.parseForAdding])。
     * 足さなかったときの理由は、[AddBoardResult] で返す。
     */
    suspend fun addBoard(input: String): AddBoardResult

    /**
     * URL が [url] の板の表示名を、[displayName] の改行 (`\r\n`、`\r`、`\n`) をそれぞれ半角の空白 1 つに置き換え、前後の空白を削ったものに変える。
     * 削ったあとが空のときは、変えずに [RenameBoardResult.EmptyName] を返す。
     */
    suspend fun renameBoard(
        url: String,
        displayName: String,
    ): RenameBoardResult

    /**
     * URL が [url] の板を、一覧から消す。[deleteData] が true のときは、板のスレッドの記録と、板のディレクトリ (取得済みのデータ) も消す。false のときは、どちらも残す。
     * 記録は、板の一覧の行と一緒に消す。片方を消せないときは、どちらも残す。
     * 板の一覧を先に消し、そのあとでディレクトリを消す。結果は [DeleteBoardResult] で返す。
     * [deleteData] が true で、[url] を板の URL ([BoardUrl.parse]) として読めないときは、何も消さずに [DeleteBoardResult.Failed] を返す。
     */
    suspend fun deleteBoard(
        url: String,
        deleteData: Boolean,
    ): DeleteBoardResult
}

/**
 * [BoardRepository.observeBoards] が、板の一覧を読めなかったときに、Flow を終える例外。もとの例外は [cause] に持つ。
 * データベースのライブラリの型を、画面に出さないためにある。
 */
class BoardListLoadException(
    cause: Throwable,
) : Exception(cause)

/** 板を足した結果。画面が、利用者に違う文で知らせるために分ける。 */
sealed interface AddBoardResult {
    /** 板を足した。 */
    data object Added : AddBoardResult

    /** 同じ URL の板がすでにある。足していない。 */
    data object AlreadyAdded : AddBoardResult

    /** https の URL ではない。足していない。 */
    data object NotHttps : AddBoardResult

    /** 板かスレッドの URL として読めない。足していない。 */
    data object Unreadable : AddBoardResult

    /** 板のファイルか、板の一覧を、保存できなかった、または読めなかった。足していない。 */
    data object SaveFailed : AddBoardResult
}

/** 板の表示名を変えた結果。画面が、利用者に違う文で知らせるために分ける。 */
sealed interface RenameBoardResult {
    /** 表示名を変えた。 */
    data object Renamed : RenameBoardResult

    /** 前後の空白を削ったあとが空だった。変えていない。 */
    data object EmptyName : RenameBoardResult

    /** 板の一覧に保存できなかった。変えていない。 */
    data object SaveFailed : RenameBoardResult
}

/** 板を消した結果。画面が、利用者に違う文で知らせるために分ける。 */
sealed interface DeleteBoardResult {
    /** 板を消した。データも消すよう頼まれたときは、スレッドの記録とディレクトリも消した。 */
    data object Deleted : DeleteBoardResult

    /** 板は一覧から消したが、取得済みのデータ (ディレクトリ) を消せなかった。 */
    data object DataNotDeleted : DeleteBoardResult

    /** 板を消せなかった。板の一覧も、スレッドの記録も、ディレクトリも、変えていない。 */
    data object Failed : DeleteBoardResult
}
