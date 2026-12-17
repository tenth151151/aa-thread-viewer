package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * OkHttp で URL を取るデータ源。渡された URL のスキームは見ない (https かどうかの検査は、URL をそろえる [BoardUrl] で行う)。
 * `User-Agent` は付けず、OkHttp の既定の値のままにする。
 * 2xx 以外のステータスは [HttpStatusException] にして、本文をブロックに渡さない。
 * URL として読めないときも、[IOException] にして投げる。
 * コルーチンを取り消すと、[okhttp3.Call.cancel] を呼ぶ。応答を待っている間も、[read] の `block` が本文を読んでいる間も、取り消しはすぐに効き、[kotlinx.coroutines.CancellationException] で終わる (`cancel()` が起こす IOException は出さない)。
 * `timeout` が null でないときは、その呼び出しの [okhttp3.Call.timeout] に設定する。OkHttp 5.5.1 では、クライアントの呼び出し全体のタイムアウトより、長くても短くても、こちらが使われた (テストで確かめた)。
 * `timeout` が 1 ミリ秒より短いときは、呼び出しを作る前に [IllegalArgumentException] を投げる。
 * OkHttp 5.5.1 の既定では、呼び出し全体のタイムアウトはなく、接続、書き込み、読み込みのタイムアウトは 10 秒である。
 * [readFrom] は、`Range` ヘッダーを付けて取る。OkHttp 5.5.1 の `BridgeInterceptor` は、`Accept-Encoding` も `Range` もない要求にだけ `Accept-Encoding: gzip` を付けるので、[readFrom] の要求には付かない (テストで確かめた)。
 * 渡すクライアントには、呼び出し全体のタイムアウトを設定する (アプリでは [io.github.tenth151151.aathreadviewer.di.NetworkModule] が 30 秒にする)。
 */
class OkHttpSource
    @Inject
    constructor(
        private val client: OkHttpClient,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : HttpSource {
        override suspend fun <T> read(
            url: String,
            maxBytes: Int,
            timeout: Duration?,
            block: (stream: InputStream) -> T,
        ): T = execute(url, null, timeout) { _, body -> block(LimitedInputStream(body, maxBytes)) }

        override suspend fun <T> readFrom(
            url: String,
            start: Long,
            maxBytes: Int,
            timeout: Duration?,
            block: (body: RangedBody) -> T,
        ): T =
            execute(url, start, timeout) { response, body ->
                val stream = LimitedInputStream(body, maxBytes)
                block(
                    if (response.code == HTTP_PARTIAL_CONTENT) {
                        RangedBody.Partial(parseContentRangeStart(response.header("Content-Range")), stream)
                    } else {
                        RangedBody.Whole(stream)
                    },
                )
            }

        // 取る処理の共通の部分。[start] が null でなければ Range ヘッダーを付ける。[onBody] は、2xx の応答の本文を読む側で、応答が閉じられる前に呼ぶ。
        private suspend fun <T> execute(
            url: String,
            start: Long?,
            timeout: Duration?,
            onBody: (response: Response, body: InputStream) -> T,
        ): T =
            withContext(dispatcher) {
                require(timeout == null || timeout >= 1.milliseconds) { "timeout は 1 ミリ秒以上にしてください。" }
                require(start == null || start >= 0) { "start は 0 以上にしてください。" }
                val request =
                    try {
                        Request
                            .Builder()
                            .url(url)
                            .apply { if (start != null) header("Range", "bytes=$start-") }
                            .build()
                    } catch (e: IllegalArgumentException) {
                        throw IOException("URL を読めません。", e)
                    }
                val call = client.newCall(request)
                if (timeout != null) call.timeout().timeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                // 塞がる処理は子のコルーチンで動かし、親は待つだけにする。親が取り消されたときに、待ちから抜けて call.cancel() を呼ぶため。
                coroutineScope {
                    val work =
                        async {
                            try {
                                call.execute().use { response ->
                                    if (!response.isSuccessful) throw HttpStatusException(response.code)
                                    onBody(response, response.body.byteStream())
                                }
                            } catch (e: IOException) {
                                // 取り消しで call.cancel() が起こす IOException を、そのまま出さない。呼び出し側は IOException を取得の失敗として扱うため。
                                if (isActive) throw e
                                throw CancellationException("取り消されました。", e)
                            }
                        }
                    try {
                        work.await()
                    } catch (e: CancellationException) {
                        call.cancel()
                        throw e
                    }
                }
            }

        private companion object {
            const val HTTP_PARTIAL_CONTENT = 206

            // `bytes <始まり>-<終わり>/<全体の大きさか *>` の始まり。読み取れないときは null。
            val CONTENT_RANGE = Regex("""bytes (\d+)-\d+/(?:\d+|\*)""")

            fun parseContentRangeStart(header: String?): Long? =
                header?.let {
                    CONTENT_RANGE
                        .matchEntire(it.trim())
                        ?.groupValues
                        ?.get(1)
                        ?.toLongOrNull()
                }
        }
    }
