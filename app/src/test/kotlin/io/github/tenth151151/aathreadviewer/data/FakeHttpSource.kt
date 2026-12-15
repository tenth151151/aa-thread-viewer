package io.github.tenth151151.aathreadviewer.data

import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.time.Duration

/**
 * [bytes] から作ったストリームをブロックに渡すか、[error] (取り消しの CancellationException も渡せる) を投げるデータ源。
 * 本物と同じく、ストリームは [maxBytes] を超えると [FileTooLargeException] を投げる。
 * 呼ばれた URL は [requestedUrls] に、そのときの上限は [requestedMaxBytes] に残す。
 */
class FakeHttpSource(
    private val bytes: ByteArray = ByteArray(0),
    private val error: Exception? = null,
) : HttpSource {
    val requestedUrls = mutableListOf<String>()
    val requestedMaxBytes = mutableListOf<Int>()
    val requestedTimeouts = mutableListOf<Duration?>()

    override suspend fun <T> read(
        url: String,
        maxBytes: Int,
        timeout: Duration?,
        block: (stream: InputStream) -> T,
    ): T {
        requestedUrls += url
        requestedMaxBytes += maxBytes
        requestedTimeouts += timeout
        error?.let { throw it }
        return LimitedInputStream(ByteArrayInputStream(bytes), maxBytes).use(block)
    }
}
