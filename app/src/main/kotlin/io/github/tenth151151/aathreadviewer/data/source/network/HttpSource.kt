package io.github.tenth151151.aathreadviewer.data.source.network

import io.github.tenth151151.aathreadviewer.data.FileTooLargeException
import java.io.IOException
import java.io.InputStream
import kotlin.time.Duration

/**
 * HTTP で取ったファイル (`SETTING.TXT`、`subject.txt`、dat など) のストリームを渡すデータ源。
 * スレッドを塞ぐ実装は、[read] を main-safe にする (受け取ったディスパッチャーで切り替える)。
 */
interface HttpSource {
    /**
     * [url] を取り、本文のストリームを [block] に渡して、[block] の結果を返す。ストリームは、[block] が終わったら閉じる。
     * [url] のスキームは見ない (https かどうかの検査は、呼び出し側が行う)。
     * ストリームは、読んだバイト数が [maxBytes] を超えると [FileTooLargeException] を投げる。
     * 取れないときは [IOException] を投げて、[block] を呼ばない。つながらないときは、つなぐ処理が投げた [IOException] である。
     * ステータスが 2xx ではないときは [HttpStatusException] である。
     * [block] の中で起きた例外は、同じ型のまま投げる (元の例外か、元の例外を `cause` に持つ例外)。
     * [timeout] は、呼び出し全体のタイムアウトである。null のときは、クライアントの設定のままにする。
     * 1 ミリ秒以上にする。1 ミリ秒より短いときは、呼び出しを作る前に [IllegalArgumentException] を投げる (呼び出し側の誤りなので、呼び出し側は捕まえない)。
     * 呼び出したコルーチンが取り消されたときは、取得を止めて [kotlinx.coroutines.CancellationException] を投げる ([IOException] にはしない)。
     */
    suspend fun <T> read(
        url: String,
        maxBytes: Int,
        timeout: Duration?,
        block: (stream: InputStream) -> T,
    ): T

    /**
     * [url] を、[start] バイト目から後ろだけ取る (`Range: bytes=<start>-` を付ける)。応答を [RangedBody] にして [block] に渡し、[block] の結果を返す。
     * 206 は [RangedBody.Partial]、206 以外の 2xx は [RangedBody.Whole] で、本文を読む前に見分けられる。
     * 416 を含む 2xx 以外は、[read] と同じく [HttpStatusException] で、[block] を呼ばない。
     * [start] が負のときは、呼び出しを作る前に [IllegalArgumentException] を投げる (呼び出し側の誤りなので、呼び出し側は捕まえない)。
     * [maxBytes]、[timeout]、取り消し、[block] の例外、ストリームが [FileTooLargeException] を投げることは [read] と同じである。
     * [maxBytes] は、返った本文の大きさに対する上限である。[start] の分は含まない。
     */
    suspend fun <T> readFrom(
        url: String,
        start: Long,
        maxBytes: Int,
        timeout: Duration?,
        block: (body: RangedBody) -> T,
    ): T
}

/**
 * [HttpSource.readFrom] の応答。本文のストリームと、どの範囲が返ったかを持つ。
 * ストリームは [HttpSource.readFrom] の `block` が終わったら閉じる。
 */
sealed interface RangedBody {
    val stream: InputStream

    /** ステータスが 206 の応答。[contentRangeStart] は `Content-Range` の始まりの位置で、ヘッダーがないときと読み取れないときは null。 */
    class Partial(
        val contentRangeStart: Long?,
        override val stream: InputStream,
    ) : RangedBody

    /** 206 以外の 2xx の応答。`Range` が無視されて全体が返ったものとして扱う。 */
    class Whole(
        override val stream: InputStream,
    ) : RangedBody
}
