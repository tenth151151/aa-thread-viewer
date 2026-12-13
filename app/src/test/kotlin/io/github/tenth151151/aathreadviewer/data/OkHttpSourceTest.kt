package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.NetworkModule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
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
                source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024) { stream ->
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
                    source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024) { stream ->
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
                    source().read(server.url("/SETTING.TXT").toString(), maxBytes = 10) { stream ->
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
                source().read(server.url("/SETTING.TXT").toString(), maxBytes = 10) { stream ->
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
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024) { stream ->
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
                    source().read(url, maxBytes = 1024) { stream ->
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

            source().read(server.url("/SETTING.TXT").toString(), maxBytes = 1024) { it.readBytes() }

            val userAgent = server.takeRequest().headers["User-Agent"]
            assertTrue("User-Agent: $userAgent", userAgent?.startsWith("okhttp/") == true)
        }

    @Test
    fun `URLとして読めないときは、ブロックを呼ばずにIOExceptionを投げる`() =
        runTest {
            var called = false

            val error =
                runCatching {
                    source().read("not a url", maxBytes = 1024) { stream ->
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
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024) { stream ->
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
                    source.read(server.url("/SETTING.TXT").toString(), maxBytes = 1024 * 1024) { stream ->
                        stream.readBytes()
                    }
                }.exceptionOrNull()

            assertTrue("error: $error", error is IOException)
        }
}
