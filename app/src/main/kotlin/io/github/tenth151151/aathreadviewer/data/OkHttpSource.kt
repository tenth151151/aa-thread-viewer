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
        ): T =
            withContext(dispatcher) {
                require(timeout == null || timeout >= 1.milliseconds) { "timeout は 1 ミリ秒以上にしてください。" }
                val request =
                    try {
                        Request.Builder().url(url).build()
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
                                    block(LimitedInputStream(response.body.byteStream(), maxBytes))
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
    }
