package io.github.tenth151151.aathreadviewer.data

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
}
