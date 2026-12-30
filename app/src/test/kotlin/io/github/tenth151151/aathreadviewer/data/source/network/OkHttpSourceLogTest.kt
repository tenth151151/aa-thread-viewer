package io.github.tenth151151.aathreadviewer.data.source.network

import io.github.tenth151151.aathreadviewer.log.FakeLogcatLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import logcat.LogPriority
import logcat.LogcatLogger
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** [OkHttpSource] の、通信の結果のログ。 */
class OkHttpSourceLogTest {
    private val server = MockWebServer()
    private val logger = FakeLogcatLogger()
    private var originalLoggers = emptyList<LogcatLogger>()

    @Before
    fun setUp() {
        server.start()
        // install と loggers はプロセス全体の状態なので、テストのあとで元に戻す。
        originalLoggers = LogcatLogger.loggers.toList()
        LogcatLogger.loggers.clear()
        LogcatLogger.loggers.add(logger)
        LogcatLogger.install()
    }

    @After
    fun tearDown() {
        LogcatLogger.uninstall()
        LogcatLogger.loggers.clear()
        LogcatLogger.loggers.addAll(originalLoggers)
        server.close()
    }

    private fun TestScope.source() =
        OkHttpSource(
            client = OkHttpClient(),
            dispatcher = StandardTestDispatcher(testScheduler),
        )

    private fun url() = server.url("/dat").toString()

    private fun partialBody() =
        MockResponse
            .Builder()
            .code(206)
            .addHeader("Content-Range", "bytes 9-12/13")
            .body("\nabc")
            .build()

    private fun body(text: String) = MockResponse.Builder().body(text).build()

    // ログに 1 行だけ出ていて、その文が [before] と、かかった時間と、「 ミリ秒。」でできていることを確かめる。
    private fun assertLogged(before: String) {
        assertEquals("出たログ: ${logger.entries}", 1, logger.entries.size)
        val entry = logger.entries[0]
        assertEquals(LogPriority.DEBUG, entry.priority)
        assertEquals("OkHttpSource", entry.tag)
        assertTrue(entry.message, Regex(Regex.escape(before) + """\d+ ミリ秒。""").matches(entry.message))
    }

    @Test
    fun `取得できたときは、URLとステータスと読んだバイト数と時間を1行出す`() =
        runTest {
            server.enqueue(body("abc"))

            source().read(url(), maxBytes = 1024, timeout = null) { it.readBytes() }

            assertLogged("${url()} を取得しました。ステータス 200、3 バイト、")
        }

    @Test
    fun `バイト数は、応答の本文の大きさではなく、読んだ数である`() =
        runTest {
            server.enqueue(body("abcde"))

            source().read(url(), maxBytes = 1024, timeout = null) { it.read() }

            assertLogged("${url()} を取得しました。ステータス 200、1 バイト、")
        }

    @Test
    fun `始まりの位置を渡して取るときは、何バイト目からかも出す`() =
        runTest {
            server.enqueue(partialBody())

            source().readFrom(url(), 9, 1024, timeout = null) { it.stream.readBytes() }

            assertLogged("${url()} を 9 バイト目から取得しました。ステータス 206、4 バイト、")
        }

    // 失敗のログが、WARN と DEBUG の 1 件ずつであることを確かめて、この順で返す。
    private fun failureEntries(): Pair<String, String> {
        assertEquals("出たログ: ${logger.entries}", listOf(LogPriority.WARN, LogPriority.DEBUG), logger.entries.map { it.priority })
        assertEquals(listOf("OkHttpSource", "OkHttpSource"), logger.entries.map { it.tag })
        return logger.entries[0].message to logger.entries[1].message
    }

    // 本文を読む側が [error] を投げる読み込みをして、失敗させる。
    private suspend fun TestScope.failInBlock(
        error: IOException,
        source: OkHttpSource = source(),
    ) {
        server.enqueue(body("abc"))
        val thrown = runCatching { source.read(url(), maxBytes = 1024, timeout = null) { throw error } }.exceptionOrNull()
        // 失敗の文に [thrown] を入れない。CountingException の toString を呼ぶ回数が変わるため。
        assertTrue(thrown is IOException)
    }

    @Test
    fun `2xx以外のときは、WARNにステータスと時間だけを出し、DEBUGにURLを出す`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(404).build())

            val error = runCatching { source().read(url(), maxBytes = 1024, timeout = null) { it.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is HttpStatusException)
            val (warn, debug) = failureEntries()
            assertTrue(warn, Regex("""取得できませんでした。ステータス 404、\d+ ミリ秒。""").matches(warn))
            assertEquals("失敗した取得: ${url()}", debug)
        }

    @Test
    fun `始まりの位置を渡した取得が2xx以外のときは、DEBUGに何バイト目からかも出す`() =
        runTest {
            server.enqueue(MockResponse.Builder().code(416).build())

            val thrown = runCatching { source().readFrom(url(), 9, 1024, timeout = null) { it.stream.readBytes() } }.exceptionOrNull()

            assertTrue("thrown: $thrown", thrown is HttpStatusException)

            assertEquals("失敗した取得: ${url()} (9 バイト目から)", failureEntries().second)
        }

    @Test
    fun `応答を待つ間のIOExceptionは、WARNに時間とスタックトレースを出す`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .headersDelay(1, TimeUnit.SECONDS)
                    .build(),
            )
            val client = OkHttpClient.Builder().readTimeout(100, TimeUnit.MILLISECONDS).build()
            val source = OkHttpSource(client = client, dispatcher = StandardTestDispatcher(testScheduler))

            val error =
                runCatching { source.read(url(), maxBytes = 1024, timeout = null) { it.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is SocketTimeoutException)
            val warn = failureEntries().first
            assertTrue(warn, Regex("""取得できませんでした。\d+ ミリ秒。\njava\.net\.SocketTimeoutException\n\tat [\s\S]*""").matches(warn))
        }

    @Test
    fun `WARNには、URLと、例外と原因の例外のメッセージを出さず、原因の型とスタックトレースを出す`() =
        runTest {
            val error = FileNotFoundException("秘密のメッセージ")
            error.initCause(IllegalStateException("秘密の原因"))

            failInBlock(error)

            val warn = failureEntries().first
            assertFalse(warn, url() in warn)
            assertFalse(warn, "秘密" in warn)
            assertTrue(warn, "java.io.FileNotFoundException\n\tat " in warn)
            assertTrue(warn, "Caused by: java.lang.IllegalStateException\n\tat " in warn)
        }

    @Test
    fun `DEBUGには、URLと始まりの位置と、原因の連なりの型とメッセージを1行で出す`() =
        runTest {
            server.enqueue(partialBody())
            val error = FileNotFoundException("秘密のメッセージ")
            error.initCause(IllegalStateException("秘密の原因"))

            val thrown = runCatching { source().readFrom(url(), 9, 1024, timeout = null) { throw error } }.exceptionOrNull()

            assertTrue("thrown: $thrown", thrown is FileNotFoundException)

            assertEquals(
                "失敗した取得: ${url()} (9 バイト目から)\n" +
                    "java.io.FileNotFoundException: 秘密のメッセージ / java.lang.IllegalStateException: 秘密の原因",
                failureEntries().second,
            )
        }

    @Test(timeout = 5_000)
    fun `原因が輪になっていても、ログを出し終える`() =
        runTest {
            val first = IOException("1 つ目")
            val second = IOException("2 つ目", first)
            first.initCause(second)

            failInBlock(first)

            assertEquals(
                "失敗した取得: ${url()}\njava.io.IOException: 1 つ目 / java.io.IOException: 2 つ目",
                failureEntries().second,
            )
        }

    @Test
    fun `ホスト名を解決できないときも、WARNにスタックトレースを出す`() =
        runTest {
            val client = OkHttpClient.Builder().dns { throw UnknownHostException("秘密のホスト") }.build()
            val source = OkHttpSource(client = client, dispatcher = StandardTestDispatcher(testScheduler))

            val error =
                runCatching { source.read("http://example.invalid/dat", 1024, timeout = null) { it.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is UnknownHostException)
            val warn = failureEntries().first
            assertTrue(warn, "java.net.UnknownHostException\n\tat " in warn)
            assertFalse(warn, "秘密" in warn)
            assertFalse(warn, "example.invalid" in warn)
        }

    // toString を呼んだ回数を数える。WARN の文は型の名前から作るので、呼ばれるのは DEBUG の文を作るときだけである。
    private class CountingException : IOException() {
        var toStringCount = 0

        override fun toString(): String {
            toStringCount++
            return "CountingException"
        }
    }

    @Test
    fun `DEBUGを出す出力先があるときは、DEBUGの文を作る`() =
        runTest {
            val error = CountingException()

            failInBlock(error)

            assertEquals(1, error.toStringCount)
        }

    @Test
    fun `WARN以上だけを出す出力先では、DEBUGを出さず、DEBUGの文も作らない`() =
        runTest {
            val warnLogger = FakeLogcatLogger(LogPriority.WARN)
            LogcatLogger.loggers.clear()
            LogcatLogger.loggers.add(warnLogger)
            val error = CountingException()

            failInBlock(error)

            assertEquals(listOf(LogPriority.WARN), warnLogger.entries.map { it.priority })
            assertEquals(0, error.toStringCount)
        }

    // 読む側が [started] を完了してから取り消し、読む側の残りを [readRest] で動かす。
    private fun assertNotLoggedWhenCancelled(
        response: MockResponse,
        readRest: (InputStream, CountDownLatch) -> Any,
    ) = runBlocking {
        server.enqueue(response)
        val started = CompletableDeferred<Unit>()
        val cancelled = CountDownLatch(1)
        val job =
            async {
                OkHttpSource(client = OkHttpClient(), dispatcher = Dispatchers.IO).read(url(), 1024, timeout = null) {
                    started.complete(Unit)
                    readRest(it, cancelled)
                }
            }
        started.await()

        job.cancel()
        cancelled.countDown()
        job.join()

        assertTrue(job.isCancelled)
        assertEquals(emptyList<FakeLogcatLogger.Entry>(), logger.entries.toList())
    }

    @Test
    fun `取り消されたあとに読む側が終わっても、取得できたとは出さない`() = assertNotLoggedWhenCancelled(body("abc")) { _, cancelled -> cancelled.await() }

    @Test
    fun `取り消しで読み込みがIOExceptionになっても、出さない`() =
        // 全部返すには約 4 秒かかるので、読んでいる途中で呼び出しが取り消される。
        assertNotLoggedWhenCancelled(
            MockResponse
                .Builder()
                .body("a".repeat(20_000))
                .throttleBody(100, 20, TimeUnit.MILLISECONDS)
                .build(),
        ) { stream, cancelled ->
            cancelled.await()
            stream.readBytes()
        }

    // OkHttp が URL を読めない文字列。スキームがないので、通信を始める前に失敗する。
    private val unreadableUrl = "秘密の宛先"

    @Test
    fun `URLを読めないときは、WARNにURLとメッセージを除いたスタックトレースを出し、DEBUGにURLを出す`() =
        runTest {
            val error =
                runCatching { source().read(unreadableUrl, maxBytes = 1024, timeout = null) { it.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is IOException)
            val (warn, debug) = failureEntries()
            assertTrue(warn, warn.startsWith("URL を読めませんでした。\njava.io.IOException\n\tat "))
            assertTrue(warn, "Caused by: java.lang.IllegalArgumentException\n\tat " in warn)
            assertFalse(warn, unreadableUrl in warn)
            assertFalse(warn, "URL を読めません。" in warn)
            assertFalse(warn, "Expected URL scheme" in warn)
            val prefix =
                "失敗した取得: $unreadableUrl\n" +
                    "java.io.IOException: URL を読めません。 / java.lang.IllegalArgumentException: Expected URL scheme"
            assertTrue(debug, debug.startsWith(prefix))
        }

    @Test
    fun `始まりの位置を渡した取得でURLを読めないときは、DEBUGに何バイト目からかも出す`() =
        runTest {
            val error =
                runCatching { source().readFrom(unreadableUrl, 9, 1024, timeout = null) { it.stream.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is IOException)
            val debug = failureEntries().second
            assertTrue(debug, debug.startsWith("失敗した取得: $unreadableUrl (9 バイト目から)\n"))
        }

    @Test
    fun `引数の誤りでは出さない`() =
        runTest {
            val error =
                runCatching { source().readFrom(url(), -1, 1024, timeout = null) { it.stream.readBytes() } }.exceptionOrNull()

            assertTrue("error: $error", error is IllegalArgumentException)
            assertEquals(emptyList<FakeLogcatLogger.Entry>(), logger.entries.toList())
        }

    @Test
    fun `読む側のIOException以外の例外では出さない`() =
        runTest {
            server.enqueue(body("abc"))

            val error =
                runCatching { source().read(url(), 1024, timeout = null) { error("読む側の失敗") } }.exceptionOrNull()

            assertTrue("error: $error", error is IllegalStateException)
            assertEquals(emptyList<FakeLogcatLogger.Entry>(), logger.entries.toList())
        }

    @Test
    fun `時間は、応答を待った時間を含めて測る`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .body("abc")
                    .headersDelay(300, TimeUnit.MILLISECONDS)
                    .build(),
            )

            source().read(url(), maxBytes = 1024, timeout = null) { it.readBytes() }

            val millis =
                Regex("""、(\d+) ミリ秒。""")
                    .find(logger.entries.single().message)!!
                    .groupValues[1]
                    .toLong()
            assertTrue("millis: $millis", millis >= 300)
        }

    @Test
    fun `installしていないときは、何も出さずに、取った結果を返す`() =
        runTest {
            LogcatLogger.uninstall()
            server.enqueue(body("abc"))

            val size = source().read(url(), maxBytes = 1024, timeout = null) { it.readBytes().size }

            assertEquals(3, size)
            assertEquals(emptyList<FakeLogcatLogger.Entry>(), logger.entries.toList())
        }
}
