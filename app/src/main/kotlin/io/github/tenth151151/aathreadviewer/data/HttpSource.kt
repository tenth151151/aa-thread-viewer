package io.github.tenth151151.aathreadviewer.data

import java.io.IOException
import java.io.InputStream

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
     * [block] の中で起きた例外は、そのまま投げる。
     */
    suspend fun <T> read(
        url: String,
        maxBytes: Int,
        block: (stream: InputStream) -> T,
    ): T
}
