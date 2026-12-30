package io.github.tenth151151.aathreadviewer.data.source.network

import io.github.tenth151151.aathreadviewer.data.FileTooLargeException
import io.github.tenth151151.aathreadviewer.data.ManualDispatcher
import io.github.tenth151151.aathreadviewer.di.NetworkModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class OkHttpSourceTest {
    private val server = MockWebServer()

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun TestScope.source() =
        OkHttpSource(
            client = OkHttpClient(),
            dispatcher = StandardTestDispatcher(testScheduler),
        )

    private fun body(text: String) = MockResponse.Builder().body(text).build()

    @Test
    fun `200のときは本文をブロックに渡して、ブロックの結果を返す`() =
        runTest {
            server.enqueue(body("abc"))

            val text =
                source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024, timeout = null) { stream ->
                    stream.readBytes().toString(Charsets.US_ASCII)
                }

            assertEquals("abc", text)
        }

    @Test
    fun `2xx以外のときはブロックを呼ばずに、ステータスを持つ例外を投げる`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(404)
                    .body("<html>Not Found</html>")
                    .build(),
            )
            var called = false

            val error =
                runCatching {
                    source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024, timeout = null) { stream ->
                        called = true
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertEquals(404, (error as? HttpStatusException)?.code)
            assertFalse(called)
        }

    @Test
    fun `本文が上限を超えるときは、ブロックの読み込みが上限の例外になる`() =
        runTest {
            server.enqueue(body("a".repeat(11)))

            val error =
                runCatching {
                    source().read(server.url("/SETTING.TXT").toString(), maxBytes = 10, timeout = null) { stream ->
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue(error is FileTooLargeException)
        }

    @Test
    fun `本文が上限ちょうどのときは、すべて読める`() =
        runTest {
            server.enqueue(body("a".repeat(10)))

            val size =
                source().read(server.url("/SETTING.TXT").toString(), maxBytes = 10, timeout = null) { stream ->
                    stream.readBytes().size
                }

            assertEquals(10, size)
        }

    @Test
    fun `取る前に渡されたディスパッチャーへ切り替える`() =
        runTest {
            // 仕事を溜めるだけで、手で動かすまで実行しないディスパッチャーを渡す。理由は、/tdd スキルの「ディスパッチャーを受け取るクラスのテスト」の節を見る。
            val workerDispatcher = ManualDispatcher()
            server.enqueue(body("abc"))
            val source = OkHttpSource(client = OkHttpClient(), dispatcher = workerDispatcher)

            val result =
                async {
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024, timeout = null) { stream ->
                        stream.readBytes().size
                    }
                }
            advanceUntilIdle()
            // 確認が失敗しても、溜まった仕事を流してから終わる。流さないと、runTest のタイムアウトまで待って失敗し、本当の失敗が隠れる。
            try {
                assertFalse(result.isCompleted)
                assertEquals(0, server.requestCount)
            } finally {
                workerDispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(3, result.await())
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `つながらないときは、ブロックを呼ばずにIOExceptionを投げる`() =
        runTest {
            val url = server.url("/SETTING.TXT").toString()
            server.close()
            var called = false

            val error =
                runCatching {
                    source().read(url, maxBytes = 1024, timeout = null) { stream ->
                        called = true
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue(error is IOException)
            assertFalse(error is HttpStatusException)
            assertFalse(called)
        }

    @Test
    fun `User-Agentを自分で付けず、OkHttpの既定の値のままにする`() =
        runTest {
            server.enqueue(body("abc"))

            source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024, timeout = null) { it.readBytes() }

            val userAgent = server.takeRequest().headers["User-Agent"]
            assertTrue("User-Agent: $userAgent", userAgent?.startsWith("okhttp/") == true)
        }

    @Test
    fun `URLとして読めないときは、ブロックを呼ばずにIOExceptionを投げる`() =
        runTest {
            var called = false

            val error =
                runCatching {
                    source().read("not a url", maxBytes = 1024, timeout = null) { stream ->
                        called = true
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue(error is IOException)
            assertFalse(called)
        }

    @Test
    fun `NetworkModuleのクライアントは、スキームが変わる転送を追わずに、3xxの例外にする`() =
        runTest {
            // 同じ MockWebServer のポートを、https のスキームで指す。外のネットワークには出ない。
            val httpsUrl = "https://${server.hostName}:${server.port}/redirected"
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(302)
                    .addHeader("Location", httpsUrl)
                    .build(),
            )
            val source =
                OkHttpSource(
                    client = NetworkModule.providesOkHttpClient(),
                    dispatcher = StandardTestDispatcher(testScheduler),
                )
            var called = false

            val error =
                runCatching {
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024, timeout = null) { stream ->
                        called = true
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertEquals("error: $error", 302, (error as? HttpStatusException)?.code)
            assertFalse(called)
        }

    @Test
    fun `NetworkModuleのクライアントは、呼び出し全体のタイムアウトが30秒である`() {
        assertEquals(30_000, NetworkModule.providesOkHttpClient().callTimeoutMillis)
    }

    @Test
    fun `呼び出し全体のタイムアウトに達したら、読み込みのタイムアウトより短い間隔で本文が届いていても、IOExceptionで止まる`() =
        runTest {
            // 20 ミリ秒ごとに 100 バイトを返すので、読み込みのタイムアウト (10 秒) には掛からず、全体では約 4 秒かかる。
            server.enqueue(
                MockResponse
                    .Builder()
                    .body("a".repeat(20_000))
                    .throttleBody(100, 20, TimeUnit.MILLISECONDS)
                    .build(),
            )
            val client =
                NetworkModule
                    .providesOkHttpClient()
                    .newBuilder()
                    .callTimeout(300, TimeUnit.MILLISECONDS)
                    .build()
            val source = OkHttpSource(client = client, dispatcher = StandardTestDispatcher(testScheduler))

            val error =
                runCatching {
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024 * 1024, timeout = null) { stream ->
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue("error: $error", error is IOException)
        }

    private fun realSource(client: OkHttpClient = OkHttpClient()) = OkHttpSource(client = client, dispatcher = Dispatchers.IO)

    private fun slowBody() =
        MockResponse
            .Builder()
            .body("a".repeat(20_000))
            .throttleBody(100, 20, TimeUnit.MILLISECONDS)
            .build()

    @Test
    fun `本文を読んでいる途中で取り消すと、すぐにCancellationExceptionで終わる`() =
        runBlocking {
            // 全部返すには約 4 秒かかる。
            server.enqueue(slowBody())
            val reading = CompletableDeferred<Unit>()
            var thrown: Throwable? = null
            val job =
                launch {
                    try {
                        realSource().read(server.url("/dat").toString(), maxBytes = 1024 * 1024, timeout = null) { stream ->
                            stream.read()
                            reading.complete(Unit)
                            stream.readBytes()
                        }
                    } catch (e: Throwable) {
                        thrown = e
                        throw e
                    }
                }
            reading.await()

            val elapsedMillis =
                measureTimeMillis {
                    job.cancel()
                    job.join()
                }

            assertTrue("elapsed: $elapsedMillis ms", elapsedMillis < 1_000)
            assertTrue("thrown: $thrown", thrown is CancellationException)
        }

    @Test
    fun `応答のヘッダーを待っている途中で取り消すと、すぐにCancellationExceptionで終わる`() =
        runBlocking {
            server.enqueue(
                MockResponse
                    .Builder()
                    .body("abc")
                    .headersDelay(4, TimeUnit.SECONDS)
                    .build(),
            )
            var called = false
            var thrown: Throwable? = null
            val job =
                launch {
                    try {
                        realSource().read(server.url("/dat").toString(), maxBytes = 1024, timeout = null) { stream ->
                            called = true
                            stream.readBytes()
                        }
                    } catch (e: Throwable) {
                        thrown = e
                        throw e
                    }
                }
            withContext(Dispatchers.IO) { server.takeRequest() }
            delay(100)

            val elapsedMillis =
                measureTimeMillis {
                    job.cancel()
                    job.join()
                }

            assertTrue("elapsed: $elapsedMillis ms", elapsedMillis < 1_000)
            assertTrue("thrown: $thrown", thrown is CancellationException)
            assertFalse(called)
        }

    @Test
    fun `呼び出しごとのタイムアウトは、クライアントより短いときに、その時間で切れる`() =
        runBlocking {
            server.enqueue(slowBody())
            val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()

            var error: Throwable? = null
            val elapsedMillis =
                measureTimeMillis {
                    error =
                        runCatching {
                            realSource(client).read(
                                server.url("/dat").toString(),
                                maxBytes = 1024 * 1024,
                                timeout = 300.milliseconds,
                            ) { it.readBytes() }
                        }.exceptionOrNull()
                }

            assertTrue("error: $error", error is IOException)
            assertTrue("elapsed: $elapsedMillis ms", elapsedMillis < 2_000)
        }

    @Test
    fun `呼び出しごとのタイムアウトは、クライアントより長いときに、クライアントの時間を過ぎても切れない`() =
        runBlocking {
            // 全部返すのに約 1 秒かかる。クライアントは 300 ミリ秒、呼び出しごとは 10 秒にする。
            server.enqueue(
                MockResponse
                    .Builder()
                    .body("a".repeat(5_000))
                    .throttleBody(100, 20, TimeUnit.MILLISECONDS)
                    .build(),
            )
            val client = OkHttpClient.Builder().callTimeout(300, TimeUnit.MILLISECONDS).build()

            val size =
                realSource(client).read(
                    server.url("/dat").toString(),
                    maxBytes = 1024 * 1024,
                    timeout = 10.seconds,
                ) { it.readBytes().size }

            assertEquals(5_000, size)
        }

    @Test
    fun `タイムアウトがnullのときは、クライアントの設定のままで切れる`() =
        runBlocking {
            server.enqueue(slowBody())
            val client = OkHttpClient.Builder().callTimeout(300, TimeUnit.MILLISECONDS).build()

            val error =
                runCatching {
                    realSource(client).read(server.url("/dat").toString(), maxBytes = 1024 * 1024, timeout = null) {
                        it.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue("error: $error", error is IOException)
        }

    private fun assertRejectedTimeout(timeout: Duration) =
        runBlocking {
            server.enqueue(body("abc"))
            var called = false

            val error =
                runCatching {
                    realSource().read(server.url("/dat").toString(), maxBytes = 1024, timeout = timeout) {
                        called = true
                        it.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue("error: $error", error is IllegalArgumentException && error.message?.contains("1 ミリ秒以上") == true)
            assertFalse(called)
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `タイムアウトが0のときは、要求を出さずにIllegalArgumentExceptionを投げる`() = assertRejectedTimeout(Duration.ZERO)

    @Test
    fun `タイムアウトが負のときは、要求を出さずにIllegalArgumentExceptionを投げる`() = assertRejectedTimeout((-1).seconds)

    @Test
    fun `タイムアウトが1ミリ秒より短い正の値のときは、要求を出さずにIllegalArgumentExceptionを投げる`() = assertRejectedTimeout(500.microseconds)

    @Test
    fun `ブロックがIOException以外の例外を投げたときは、IOExceptionに変えずに、同じ型の例外を出す`() =
        runBlocking {
            server.enqueue(body("abc"))
            val thrown = IllegalStateException("ブロックの失敗")

            val error =
                runCatching {
                    realSource().read(server.url("/dat").toString(), maxBytes = 1024, timeout = null) {
                        throw thrown
                    }
                }.exceptionOrNull()

            // このテストでは、出てきた例外は元の例外と同じインスタンスではなく、同じ型で作り直されたもので、元の例外はその cause だった。そのため、元の例外が error か error.cause であることを確かめる。
            assertTrue("error: $error", error is IllegalStateException && (error === thrown || error.cause === thrown))
        }

    // ---- 始まりの位置を渡して取る (readFrom) ----

    private fun partial(
        text: String,
        contentRange: String?,
    ) = MockResponse
        .Builder()
        .code(206)
        .apply { if (contentRange != null) addHeader("Content-Range", contentRange) }
        .body(text)
        .build()

    private suspend fun TestScope.readFromTest(
        start: Long,
        maxBytes: Int = 1024,
    ): Pair<RangedBody, String> {
        var kind: RangedBody? = null
        val text =
            source().readFrom(server.url("/dat").toString(), start, maxBytes, timeout = null) { body ->
                kind = body
                body.stream.readBytes().toString(Charsets.US_ASCII)
            }
        return kind!! to text
    }

    @Test
    fun `始まりの位置を渡すと、Rangeのヘッダーに始まりの位置を付けて取る`() =
        runTest {
            server.enqueue(partial("\nabc", "bytes 9-12/13"))

            readFromTest(start = 9)

            assertEquals("bytes=9-", server.takeRequest(5, TimeUnit.SECONDS)!!.headers["Range"])
            assertEquals(1, server.requestCount)
        }

    @Test
    fun `Rangeを付けた要求には、Accept-Encodingを付けない`() =
        runTest {
            server.enqueue(partial("\nabc", "bytes 9-12/13"))

            readFromTest(start = 9)

            assertNull(server.takeRequest(5, TimeUnit.SECONDS)!!.headers["Accept-Encoding"])
        }

    @Test
    fun `206のときは、Content-Rangeの始まりの位置と本文をブロックに渡す`() =
        runTest {
            server.enqueue(partial("\nabc", "bytes 9-12/13"))

            val (kind, text) = readFromTest(start = 9)

            assertEquals(9L, (kind as RangedBody.Partial).contentRangeStart)
            assertEquals("\nabc", text)
        }

    @Test
    fun `Content-Rangeの全体の大きさが不明のときも、始まりの位置を読める`() =
        runTest {
            server.enqueue(partial("\nabc", "bytes 9-12/*"))

            val (kind, _) = readFromTest(start = 9)

            assertEquals(9L, (kind as RangedBody.Partial).contentRangeStart)
        }

    @Test
    fun `206でContent-Rangeがないときは、始まりの位置はnullになる`() =
        runTest {
            server.enqueue(partial("\nabc", null))

            val (kind, _) = readFromTest(start = 9)

            assertNull((kind as RangedBody.Partial).contentRangeStart)
        }

    @Test
    fun `206でContent-Rangeを読み取れないときは、始まりの位置はnullになる`() =
        runTest {
            server.enqueue(partial("\nabc", "bytes */13"))

            val (kind, _) = readFromTest(start = 9)

            assertNull((kind as RangedBody.Partial).contentRangeStart)
        }

    @Test
    fun `206以外の2xxのときは、全体が返ったものとして本文をブロックに渡す`() =
        runTest {
            server.enqueue(body("whole"))

            val (kind, text) = readFromTest(start = 9)

            assertTrue(kind is RangedBody.Whole)
            assertEquals("whole", text)
        }

    @Test
    fun `416のときは、ブロックを呼ばずにステータスを持つ例外を投げる`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(416).build())
            var called = false

            val error =
                runCatching {
                    source().readFrom(server.url("/dat").toString(), 9, 1024, timeout = null) { called = true }
                }.exceptionOrNull()

            assertEquals(416, (error as? HttpStatusException)?.code)
            assertFalse(called)
        }

    @Test
    fun `始まりの位置が負のときは、要求を出さずにIllegalArgumentExceptionを投げる`() =
        runTest {
            var called = false

            val error =
                runCatching {
                    source().readFrom(server.url("/dat").toString(), -1, 1024, timeout = null) { called = true }
                }.exceptionOrNull()

            assertTrue(error is IllegalArgumentException)
            assertFalse(called)
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `始まりの位置を渡して取るときも、本文が上限を超えると上限の例外になる`() =
        runTest {
            server.enqueue(partial("a".repeat(11), "bytes 9-19/20"))

            val error = runCatching { readFromTest(start = 9, maxBytes = 10) }.exceptionOrNull()

            assertTrue(error is FileTooLargeException)
        }

    @Test
    fun `始まりの位置を渡して取るときも、渡されたディスパッチャーへ切り替えてから要求を出す`() =
        runTest {
            val workerDispatcher = ManualDispatcher()
            server.enqueue(partial("\nabc", "bytes 9-12/13"))
            val source = OkHttpSource(client = OkHttpClient(), dispatcher = workerDispatcher)

            val result = async { source.readFrom(server.url("/dat").toString(), 9, 1024, timeout = null) { it.stream.readBytes().size } }
            advanceUntilIdle()
            try {
                assertFalse(result.isCompleted)
                assertEquals(0, server.requestCount)
            } finally {
                workerDispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(4, result.await())
        }
}
