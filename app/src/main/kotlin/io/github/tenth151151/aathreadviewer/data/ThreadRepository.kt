package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource

/**
 * スレッドの dat を読む Repository。
 * 読めなかったときは、[ThreadLoadException] を持つ失敗の [Result] を返す。
 * これ以外の例外 (取り消しの [kotlinx.coroutines.CancellationException] と、呼び出し側の誤りを示す [IllegalArgumentException] を含む) は、捕まえずに投げる。
 *
 * 同じスレッド (板とキーの組) の、取りに行く処理 (保存した dat を読んで解析できないときの [loadBoardThread] と、[updateBoardThread]) は 1 つずつ行い、後の呼び出しは先の呼び出しが終わるのを待つ。保存した dat を読んで解析できるときの [loadBoardThread] は待たない。別のスレッドと、別の板の同じキーは待たない。
 * 先の呼び出しの結果は、待っていた呼び出しに渡さない。
 * 先の呼び出しが取り消されても、その通信が止まるまでは待つ。
 * 名前引きの途中のように、取り消してもすぐ止まらないことがある (OkHttp 5.5.1 で、`Dns` の `lookup` が戻らない間を作った使い捨てのテストで確かめた)。端末の名前引きでどのくらい待つかは、確かめていない。
 */
interface ThreadRepository {
    /** [uri] の dat を読んでスレッドにする。読めないときは失敗の [Result] を返す。 */
    suspend fun loadThread(uri: String): Result<LoadedThread>

    /**
     * 板 [boardUrl] (板一覧の板の URL。`Board.url`) のスレッド [threadKey] を、保存した dat から読むか、取って保存する。
     * - 保存した dat を読んで解析できれば (読める行が 1 行以上あり、1 行が長すぎない。読めないバイトは置き換え文字にする) それを返し、取りに行かない。
     * - 保存した dat を読んで解析できれば、同じスレッドの更新の途中でも、待たずに返す。
     * - 保存していないか、保存したものを読めないか、解析できないときは、同じスレッドのほかの呼び出しを待ってから保存した dat を読み直し、それでもだめなら取りに行く。
     *   先の呼び出しが失敗したときや取り消されたとき、保存できなかったときは自分で取るので、返るまでの時間が取得のタイムアウトより長くなることがある。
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

    /**
     * 板 [boardUrl] のスレッド [threadKey] を更新する。保存した dat に、新しいレスだけを取り足す。続きとして取れないときは、全部を取り直す。
     * 保存した dat を読むところから保存するまでを、同じスレッドのほかの取得や更新と重ねずに行う。
     * 先の呼び出しを待つときと、続きとして取れずに全部を取り直すときは、返るまでの時間が取得のタイムアウトより長くなることがある。
     * 結果の [LoadedThread.fileName] は `<threadKey>.dat`。
     *
     * 保存した dat がないか、読めないか、解析できない (読める行がない、1 行が長すぎる) ときは、`Range` なしで全部取る。このときは、レスの数を比べない。
     * 解析できても `\n` で終わらないときは、`Range` なしで全部取る。このときは、レスの数を比べる。
     *
     * 解析できて `\n` で終わるときは、最後の 1024 バイト (短ければ全体) を重ねて、そこから後ろを `Range` で取る ([HttpSource.readFrom])。1024 は、測った値ではなく、決めた値である。応答は次の順に扱う。
     * 1. 全体が返ったとき (206 以外の 2xx) は、その本文を取り直したものとして使う。もう 1 回は取らない。
     * 2. `Content-Range` の始まりが頼んだ位置と違うとき (ヘッダーがないときと、読み取れないときを含む) と、本文の先頭の重ねた分が保存した dat の末尾と違うとき (重ねた分より短いときを含む) は、全部取り直す。続きでないと分かったら、残りの本文は読まない。
     * 3. 重ねた部分のあとのうち、最後の `\n` より後ろは、行の途中とみなして捨てる。何も残らないときは、新しいレスはない。保存した dat は書き換えず、保存した dat を解析したスレッドを返す ([LoadedThread.saveFailed] は false。件数は返さない)。
     * 4. 残った分に読める行が 1 行もないときと、1 行が長すぎるときは、全部取り直す。
     * 5. 足した合計が上限 32 MiB を超えるときは [ThreadLoadFailure.TooLarge] にする。全部は取り直さない。
     * 6. 足したものを解析して保存する。保存できなかったときは、失敗にせず [LoadedThread.saveFailed] を true にしてスレッドを返す。
     *
     * 416 のときは `Range` なしで全部取り直す。ほかの 2xx 以外の応答とつながらないときは、取り直さず [ThreadLoadFailure.FetchFailed] にする。取った大きさが上限を超えたときは [ThreadLoadFailure.TooLarge] にする。
     * 全部取り直したとき (全体が返ったときを含む) は、解析できて、レスの数 (読めなかったレスを含む) が保存した dat を解析した数より減っていないときだけ、置き換えて保存する。解析できないときは [ThreadLoadFailure.NotDat]、減っていたときは [ThreadLoadFailure.PostsDecreased] にする。どちらも、保存した dat は変えない。
     * 失敗のときは、どれも保存した dat を変えない。
     * 板の URL として読めないときと、[threadKey] が数字だけでないときは、[IllegalArgumentException] を投げる。
     */
    suspend fun updateBoardThread(
        boardUrl: String,
        threadKey: String,
    ): Result<LoadedThread>
}
