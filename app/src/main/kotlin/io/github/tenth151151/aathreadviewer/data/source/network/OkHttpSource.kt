package io.github.tenth151151.aathreadviewer.data.source.network

import io.github.tenth151151.aathreadviewer.data.BoardUrl
import io.github.tenth151151.aathreadviewer.data.source.LimitedInputStream
import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import io.github.tenth151151.aathreadviewer.log.loggedThrowable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import logcat.LogPriority
import logcat.asLog
import logcat.logcat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * OkHttp で URL を取るデータ源。渡された URL のスキームは見ない (https かどうかの検査は、URL をそろえる [BoardUrl] で行う)。
 * `User-Agent` は付けず、OkHttp の既定の値のままにする。
 * 2xx 以外のステータスは [HttpStatusException] にして、本文をブロックに渡さない。
 * URL として読めないときも、[IOException] にして投げる。
 * コルーチンを取り消すと、[okhttp3.Call.cancel] を呼ぶ。応答を待っている間も、[read] の `block` が本文を読んでいる間も、取り消しはすぐに効き、[kotlinx.coroutines.CancellationException] で終わる (`cancel()` が起こす IOException は出さない)。
 * ただし、名前引きの途中は、取り消しても、呼び出し全体の時間切れになっても、名前引きが戻るまで [read] は終わらない (OkHttp 5.5.1 で、`Dns` の `lookup` が戻らない間を作った使い捨てのテストで確かめた)。
 * `timeout` が null でないときは、その呼び出しの [okhttp3.Call.timeout] に設定する。OkHttp 5.5.1 では、クライアントの呼び出し全体のタイムアウトより、長くても短くても、こちらが使われた (テストで確かめた)。
 * `timeout` が 1 ミリ秒より短いときは、呼び出しを作る前に [IllegalArgumentException] を投げる。
 * OkHttp 5.5.1 の既定では、呼び出し全体のタイムアウトはなく、接続、書き込み、読み込みのタイムアウトは 10 秒である。
 * 通信の結果はログに出す。成功は DEBUG に 1 件出す。バイト数は、本文を読む側が読んだ数である。
 * 失敗は、WARN に、ステータス (2xx 以外のとき) か、メッセージを除いたスタックトレース ([IOException] のとき。URL を読めないときを含む) を出し、DEBUG に URL と Range の始まりの位置 (と例外のメッセージ) を出す。
 * 取り消し、引数の誤り、[IOException] ではない例外では出さない。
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
        ): T = execute(url, null, maxBytes, timeout) { _, stream -> block(stream) }

        override suspend fun <T> readFrom(
            url: String,
            start: Long,
            maxBytes: Int,
            timeout: Duration?,
            block: (body: RangedBody) -> T,
        ): T =
            execute(url, start, maxBytes, timeout) { response, stream ->
                block(
                    if (response.code == HTTP_PARTIAL_CONTENT) {
                        RangedBody.Partial(parseContentRangeStart(response.header("Content-Range")), stream)
                    } else {
                        RangedBody.Whole(stream)
                    },
                )
            }

        // 取る処理の共通の部分。[start] が null でなければ Range ヘッダーを付ける。[onBody] は、2xx の応答の本文を [maxBytes] で打ち切るストリームにして読む側で、応答が閉じられる前に呼ぶ。
        private suspend fun <T> execute(
            url: String,
            start: Long?,
            maxBytes: Int,
            timeout: Duration?,
            onBody: (response: Response, stream: InputStream) -> T,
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
                        val error = IOException("URL を読めません。", e)
                        logUrlFailure(url, start, error)
                        throw error
                    }
                val call = client.newCall(request)
                if (timeout != null) call.timeout().timeout(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
                // 塞がる処理は子のコルーチンで動かし、親は待つだけにする。親が取り消されたときに、待ちから抜けて call.cancel() を呼ぶため。
                coroutineScope {
                    val work =
                        async {
                            val startMark = TimeSource.Monotonic.markNow()
                            try {
                                call.execute().use { response ->
                                    if (!response.isSuccessful) throw HttpStatusException(response.code)
                                    val stream = LimitedInputStream(response.body.byteStream(), maxBytes)
                                    onBody(response, stream).also {
                                        // 読む側が取り消しのあとに終わったときは、呼び出し側は取り消しで終わるので、出さない。
                                        if (isActive) logSuccess(url, start, response.code, stream.bytesRead, startMark)
                                    }
                                }
                            } catch (e: IOException) {
                                // 取り消しで call.cancel() が起こす IOException を、そのまま出さない。呼び出し側は IOException を取得の失敗として扱うため。
                                if (isActive) {
                                    if (e is HttpStatusException) {
                                        logStatusFailure(url, start, e.code, startMark)
                                    } else {
                                        logFailure(url, start, e, startMark)
                                    }
                                    throw e
                                }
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

        // logcat のタグは this のクラス名なので、コルーチンのブロックの中では呼ばず、このクラスの関数から呼ぶ。
        private fun logSuccess(
            url: String,
            start: Long?,
            status: Int,
            bytes: Long,
            startMark: TimeMark,
        ) {
            logcat { "${target(url, start)}取得しました。ステータス $status、$bytes バイト、${startMark.elapsedNow().inWholeMilliseconds} ミリ秒。" }
        }

        private fun logStatusFailure(
            url: String,
            start: Long?,
            status: Int,
            startMark: TimeMark,
        ) {
            val millis = startMark.elapsedNow().inWholeMilliseconds
            logcat(LogPriority.WARN) { "取得できませんでした。ステータス $status、$millis ミリ秒。" }
            logcat { failedTarget(url, start) }
        }

        // WARN は debuggable でないビルドでも出るので、URL を書かず、例外のメッセージを除く。URL とメッセージは DEBUG に分ける。
        private fun logFailure(
            url: String,
            start: Long?,
            error: IOException,
            startMark: TimeMark,
        ) {
            val millis = startMark.elapsedNow().inWholeMilliseconds
            logcat(LogPriority.WARN) { "取得できませんでした。$millis ミリ秒。\n${loggedThrowable(error, includeMessage = false).asLog()}" }
            logFailureDetail(url, start, error)
        }

        // 通信を始める前の失敗なので、時間は書かない。WARN と DEBUG の分け方は [logFailure] と同じ。
        private fun logUrlFailure(
            url: String,
            start: Long?,
            error: IOException,
        ) {
            logcat(LogPriority.WARN) { "URL を読めませんでした。\n${loggedThrowable(error, includeMessage = false).asLog()}" }
            logFailureDetail(url, start, error)
        }

        private fun logFailureDetail(
            url: String,
            start: Long?,
            error: IOException,
        ) {
            logcat { "${failedTarget(url, start)}\n${causeMessages(error)}" }
        }

        // 失敗した取得の URL と、Range で取ったときの始まりの位置。
        private fun failedTarget(
            url: String,
            start: Long?,
        ) = if (start == null) "失敗した取得: $url" else "失敗した取得: $url ($start バイト目から)"

        // [error] と原因の型とメッセージを、1 行に並べる。原因が輪になっていても終わるように、同じ例外は 2 回並べない。
        private fun causeMessages(error: Throwable): String {
            val seen: MutableSet<Throwable> = Collections.newSetFromMap(IdentityHashMap())
            return generateSequence(error) { it.cause }.takeWhile { seen.add(it) }.joinToString(" / ")
        }

        // 成功のログの文の書き出し。
        private fun target(
            url: String,
            start: Long?,
        ) = if (start == null) "$url を" else "$url を $start バイト目から"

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
