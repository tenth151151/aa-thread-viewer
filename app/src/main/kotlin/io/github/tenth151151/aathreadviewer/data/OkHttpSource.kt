package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject

/**
 * OkHttp で URL を取るデータ源。渡された URL のスキームは見ない (https かどうかの検査は、URL をそろえる [BoardUrl] で行う)。
 * `User-Agent` は付けず、OkHttp の既定の値のままにする。
 * 2xx 以外のステータスは [HttpStatusException] にして、本文をブロックに渡さない。
 * URL として読めないときも、[IOException] にして投げる。
 * コルーチンの取り消しを [okhttp3.Call.cancel] に結びつけていない。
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
            block: (stream: InputStream) -> T,
        ): T =
            withContext(dispatcher) {
                val request =
                    try {
                        Request.Builder().url(url).build()
                    } catch (e: IllegalArgumentException) {
                        throw IOException("URL を読めません。", e)
                    }
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw HttpStatusException(response.code)
                    block(LimitedInputStream(response.body.byteStream(), maxBytes))
                }
            }
    }
