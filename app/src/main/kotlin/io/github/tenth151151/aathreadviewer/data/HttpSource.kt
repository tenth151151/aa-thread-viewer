package io.github.tenth151151.aathreadviewer.data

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
}
