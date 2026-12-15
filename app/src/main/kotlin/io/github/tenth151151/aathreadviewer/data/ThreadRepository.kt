package io.github.tenth151151.aathreadviewer.data

/**
 * スレッドの dat を読む Repository。
 * 読めなかったときは、[ThreadLoadException] を持つ失敗の [Result] を返す。
 * 取り消し ([kotlinx.coroutines.CancellationException]) と、呼び出し側の誤りを示す [IllegalArgumentException] は、捕まえずに投げる。
 */
interface ThreadRepository {
    /** [uri] の dat を読んでスレッドにする。読めないときは失敗の [Result] を返す。 */
    suspend fun loadThread(uri: String): Result<LoadedThread>

    /**
     * 板 [boardUrl] (板一覧の板の URL。`Board.url`) のスレッド [threadKey] を、保存した dat から読むか、取って保存する。
     * - 保存した dat を読んで解析できれば (読める行が 1 行以上あり、1 行が長すぎない。読めないバイトは置き換え文字にする) それを返し、取りに行かない。
     * - 保存していないか、保存したものを読めないか、解析できないときは、取りに行く。
     * - 取るのは、dat の URL を、上限 32 MiB (端末の dat と同じ)、呼び出しごとのタイムアウト 120 秒で。
     * - 取った大きさが上限を超えたときは [ThreadLoadFailure.TooLarge]、ほかの取れなかったとき (2xx 以外の応答とつながらないときを含む) は [ThreadLoadFailure.FetchFailed]、中身が空か解析できないときは [ThreadLoadFailure.NotDat] で返す。どのときも保存しない。
     * - 取れて解析できたときだけ、取ったバイトのまま保存する。保存できなかったときは、失敗にせず、[LoadedThread.saveFailed] を true にしてスレッドを返す。
     * - 結果の [LoadedThread.fileName] は `<threadKey>.dat`。
     * 板の URL として読めないときと、[threadKey] が数字だけでないときは、[IllegalArgumentException] を投げる。
     */
    suspend fun loadBoardThread(
        boardUrl: String,
        threadKey: String,
    ): Result<LoadedThread>
}
