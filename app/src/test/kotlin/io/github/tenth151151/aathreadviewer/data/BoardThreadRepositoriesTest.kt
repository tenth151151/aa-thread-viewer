package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * [DefaultThreadRepository] と [DefaultThreadListRepository] が、同じ保存場所 (1 つの本物の [FileBoardFileStore]) でつながることを確かめる。
 * 取得は、本物の [OkHttpSource] (MockWebServer が相手) で行う。
 * 板の URL は https でなければならないが、MockWebServer は http なので、要求の宛先だけを MockWebServer に向け直す。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardThreadRepositoriesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val boardUrl = "https://example.com/test/"
    private val directoryName = "example.com~test"
    private val threadKey = "1700000001"
    private val dat = "a<>b<>c<>d<>t\n".toByteArray(Charsets.US_ASCII)

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private val client =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val request = chain.request()
                    val target =
                        server
                            .url(request.url.encodedPath)
                            .newBuilder()
                            .encodedQuery(request.url.encodedQuery)
                            .build()
                    chain.proceed(request.newBuilder().url(target).build())
                },
            ).build()

    private fun TestScope.dispatcher() = StandardTestDispatcher(testScheduler)

    @Test
    fun `板のスレッドを読んで保存すると、保存済みのスレッドのキーに出て、保存したdatは取ったバイトのままになる`() =
        runTest {
            val store = FileBoardFileStore(folder.root, dispatcher())
            val threadRepository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = OkHttpSource(client, dispatcher()),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            val listRepository =
                DefaultThreadListRepository(
                    httpSource = FakeHttpSource(),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            val emitted = mutableListOf<Set<String>>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                listRepository.savedThreadKeys(boardUrl).collect {
                    emitted +=
                        it
                }
            }
            advanceUntilIdle()
            runCurrent()
            assertEquals(listOf(emptySet<String>()), emitted)
            server.enqueue(MockResponse.Builder().body(okio.Buffer().write(dat)).build())

            val loaded = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()
            advanceUntilIdle()
            runCurrent()

            assertEquals("t", loaded.thread.title)
            assertEquals("/test/dat/$threadKey.dat", server.takeRequest().url.encodedPath)
            assertEquals(setOf(threadKey), emitted.last())
            assertArrayEquals(dat, File(folder.root, "$directoryName/dat/$threadKey.dat").readBytes())
        }

    @Test
    fun `保存したあとにもう一度読むと、取りに行かずに保存したdatを読んで同じスレッドを返す`() =
        runTest {
            val threadRepository =
                DefaultThreadRepository(
                    datSource = FakeDatSource(),
                    httpSource = OkHttpSource(client, dispatcher()),
                    boardFileStore = FileBoardFileStore(folder.root, dispatcher()),
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = dispatcher(),
                )
            server.enqueue(MockResponse.Builder().body(okio.Buffer().write(dat)).build())
            val first = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()
            assertEquals(1, server.requestCount)

            val second = threadRepository.loadBoardThread(boardUrl, threadKey).getOrThrow()

            assertEquals(1, server.requestCount)
            assertEquals(first.thread, second.thread)
            assertEquals("t", second.thread.title)
            assertEquals("$threadKey.dat", second.fileName)
            assertFalse(second.saveFailed)
        }
}
