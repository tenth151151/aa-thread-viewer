package io.github.tenth151151.aathreadviewer.data.source.network

import io.github.tenth151151.aathreadviewer.data.FileTooLargeException
import io.github.tenth151151.aathreadviewer.data.source.LimitedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import kotlin.time.Duration

/**
 * [bytes] から作ったストリームをブロックに渡すか、[error] (取り消しの CancellationException も渡せる) を投げるデータ源。
 * 本物と同じく、ストリームは [maxBytes] を超えると [FileTooLargeException] を投げる。
 * 呼ばれた URL は [requestedUrls] に、そのときの上限は [requestedMaxBytes] に残す。始まりの位置を渡して取る操作の上限も、[requestedMaxBytes] に残す。
 * 始まりの位置を渡して取る操作は、[ranged] の応答を渡す ([error] があれば、それを投げる)。[ranged] がないときは、呼ばれると失敗する。
 * 呼ばれた URL と始まりの位置は、[requestedFroms] に残す。
 */
class FakeHttpSource(
    private val bytes: ByteArray = ByteArray(0),
    private val error: Exception? = null,
    private val ranged: FakeRangedResponse? = null,
) : HttpSource {
    val requestedUrls = mutableListOf<String>()
    val requestedMaxBytes = mutableListOf<Int>()
    val requestedTimeouts = mutableListOf<Duration?>()
    val requestedFroms = mutableListOf<Pair<String, Long>>()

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

    override suspend fun <T> readFrom(
        url: String,
        start: Long,
        maxBytes: Int,
        timeout: Duration?,
        block: (body: RangedBody) -> T,
    ): T {
        requestedFroms += url to start
        requestedMaxBytes += maxBytes
        requestedTimeouts += timeout
        require(start >= 0) { "始まりの位置が負です。" }
        val response = checkNotNull(ranged) { "ranged が渡されていません。" }
        error?.let { throw it }
        return LimitedInputStream(SmallReadsInputStream(ByteArrayInputStream(response.bytes), response.readSize), maxBytes).use { stream ->
            block(
                if (response.contentRangeStart != null || response.partial) {
                    RangedBody.Partial(response.contentRangeStart, stream)
                } else {
                    RangedBody.Whole(stream)
                },
            )
        }
    }
}

/** [FakeHttpSource.readFrom] が返す応答。[partial] が true なら 206 の応答で、[contentRangeStart] は `Content-Range` の始まり。[readSize] は、1 回の読み込みで返す最大のバイト数。 */
class FakeRangedResponse(
    val bytes: ByteArray,
    val partial: Boolean = true,
    val contentRangeStart: Long? = null,
    val readSize: Int = Int.MAX_VALUE,
)

/** 1 回の読み込みで、最大 [readSize] バイトしか返さないストリーム。本物のネットワークのストリームのように、頼んだ数より少なく返す。 */
private class SmallReadsInputStream(
    private val input: InputStream,
    private val readSize: Int,
) : InputStream() {
    override fun read(): Int = input.read()

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int = input.read(b, off, minOf(len, readSize))

    override fun close() = input.close()
}
