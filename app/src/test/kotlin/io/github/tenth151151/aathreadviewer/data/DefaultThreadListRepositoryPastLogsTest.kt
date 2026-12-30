package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FakeBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.concurrent.CancellationException

/**
 * 過去ログを、本物の [FileBoardFileStore] (一時ディレクトリが相手) で確かめる。
 * 過去ログは dat を読むだけなので、取得のデータ源は使わない。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultThreadListRepositoryPastLogsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val boardUrl = "https://example.com/test/"
    private val directoryName = "example.com~test"
    private val windows31j = Charset.forName("windows-31j")

    private fun TestScope.repository(
        boardFileStore: BoardFileStore = FileBoardFileStore(folder.root, StandardTestDispatcher(testScheduler)),
    ) = DefaultThreadListRepository(
        httpSource = FakeHttpSource(),
        boardFileStore = boardFileStore,
        boardType = BoardType.ZeroChannelPlus,
        dispatcher = StandardTestDispatcher(testScheduler),
    )

    private fun datFile(key: String) = File(folder.root, "$directoryName/dat/$key.dat")

    private fun writeDat(
        key: String,
        bytes: ByteArray,
    ) {
        datFile(key).apply { parentFile!!.mkdirs() }.writeBytes(bytes)
    }

    private fun writeDat(
        key: String,
        firstLine: String,
    ) = writeDat(key, "$firstLine\nn<>m<>d<>b<>\n".toByteArray(windows31j))

    private fun writeTitled(
        key: String,
        title: String,
    ) = writeDat(key, "n<>m<>d<>b<>$title")

    // 保存済みのキーの一覧には出るが、読めないファイルを作るために、キーを足す。ファイルがないときは、一覧のあとでなくなったことになる。
    private class ExtraKeyStore(
        private val delegate: BoardFileStore,
        private val extraKeys: Set<String>,
    ) : BoardFileStore by delegate {
        var bytesRead = 0L

        override fun savedDatKeys(directoryName: String) =
            flow {
                delegate.savedDatKeys(directoryName).collect { emit(it + extraKeys) }
            }

        override suspend fun <T> readDat(
            directoryName: String,
            threadKey: String,
            block: (stream: InputStream) -> T,
        ): T? =
            delegate.readDat(directoryName, threadKey) { stream ->
                block(
                    object : InputStream() {
                        override fun read(): Int = stream.read().also { if (it >= 0) bytesRead++ }

                        override fun read(
                            b: ByteArray,
                            off: Int,
                            len: Int,
                        ): Int = stream.read(b, off, len).also { if (it > 0) bytesRead += it }
                    },
                )
            }
    }

    @Test
    fun `保存した dat がないときは、空の一覧を返す`() =
        runTest {
            assertEquals(emptyList<PastLog>(), repository().pastLogs(boardUrl, emptySet()))
        }

    @Test
    fun `現行のキーにない保存済みの dat を、キーとタイトルで返す`() =
        runTest {
            writeTitled("1700000001", "あいう")

            assertEquals(listOf(PastLog("1700000001", "あいう")), repository().pastLogs(boardUrl, emptySet()))
        }

    @Test
    fun `現行のキーの dat は返さず、現行にないキーだけ返す`() =
        runTest {
            writeTitled("1700000001", "現行")
            writeTitled("1700000002", "過去")

            assertEquals(listOf(PastLog("1700000002", "過去")), repository().pastLogs(boardUrl, setOf("1700000001")))
        }

    @Test
    fun `現行のキーとは、文字列として同じものだけを除く`() =
        runTest {
            writeTitled("10", "a")
            writeTitled("010", "b")

            assertEquals(listOf(PastLog("010", "b")), repository().pastLogs(boardUrl, setOf("10")))
        }

    @Test
    fun `キーを数として大きい順に並べ、桁数が多いキーが先で、Long を超えるキーも比べられる`() =
        runTest {
            val keys = listOf("9", "100", "20", "18446744073709551616", "9223372036854775807", "1")
            keys.forEach { writeTitled(it, "t$it") }

            val result = repository().pastLogs(boardUrl, emptySet()).map { it.key }

            assertEquals(listOf("18446744073709551616", "9223372036854775807", "100", "20", "9", "1"), result)
        }

    @Test
    fun `数として同じキーは、文字列の大きい順に並べ、先頭の 0 だけのキーも並べられる`() =
        runTest {
            listOf("010", "10", "0010", "0", "000").forEach { writeTitled(it, "t$it") }

            val result = repository().pastLogs(boardUrl, emptySet()).map { it.key }

            assertEquals(listOf("10", "010", "0010", "000", "0"), result)
        }

    @Test
    fun `タイトルは dat の 1 行目の 5 つ目の欄から、板の文字コードで読み、タグを外し文字参照を戻す`() =
        runTest {
            writeTitled("1", "あ &amp; <b>い</b>")
            writeDat("2", "n<>m<>d<>b<>\uFF71\uFF72 \u2460".toByteArray(windows31j) + "\nx<>x<>x<>x<>other\n".toByteArray(windows31j))

            val result = repository().pastLogs(boardUrl, emptySet())

            assertEquals(listOf(PastLog("2", "\uFF71\uFF72 \u2460"), PastLog("1", "あ & い")), result)
        }

    @Test
    fun `2 行目の 5 つ目の欄はタイトルにしない`() =
        runTest {
            writeDat("1", "n<>m<>d<>b\nx<>x<>x<>x<>other\n".toByteArray(windows31j))

            assertEquals(listOf(PastLog("1", null)), repository().pastLogs(boardUrl, emptySet()))
        }

    @Test
    fun `タイトルの欄がないときと、空白だけのときと、空のファイルのときは、タイトルなしにする`() =
        runTest {
            writeDat("1", "n<>m<>d<>b")
            writeDat("2", "n<>m<>d<>b<>   ")
            writeDat("3", ByteArray(0))
            writeDat("4", "n<>m<>d<>b<>&#32;<b></b>")

            val result = repository().pastLogs(boardUrl, emptySet())

            assertEquals(listOf("4", "3", "2", "1").map { PastLog(it, null) }, result)
        }

    @Test
    fun `読めないバイトは置き換え文字になり、タイトルは取れる`() =
        runTest {
            writeDat("1", "n<>m<>d<>b<>a".toByteArray(windows31j) + byteArrayOf(0xFF.toByte()) + "b\n".toByteArray(windows31j))

            assertEquals(listOf(PastLog("1", "a\uFFFDb")), repository().pastLogs(boardUrl, emptySet()))
        }

    @Test
    fun `1 行目が長すぎる dat はタイトルなしにし、ほかの行は出す`() =
        runTest {
            writeTitled("1", "あ")
            writeDat("2", ByteArray(1024 * 1024 + 1) { 'a'.code.toByte() })
            writeTitled("3", "い")

            val result = repository().pastLogs(boardUrl, emptySet())

            assertEquals(listOf(PastLog("3", "い"), PastLog("2", null), PastLog("1", "あ")), result)
        }

    @Test
    fun `1 行目だけを読み、2 行目より後ろが長すぎても、タイトルを取り、先を読まない`() =
        runTest {
            val head = "n<>m<>d<>b<>タイトル\n".toByteArray(windows31j)
            writeDat("1", head + ByteArray(4 * 1024 * 1024) { 'a'.code.toByte() })
            val store = ExtraKeyStore(FileBoardFileStore(folder.root, StandardTestDispatcher(testScheduler)), emptySet())

            val result = repository(store).pastLogs(boardUrl, emptySet())

            assertEquals(listOf(PastLog("1", "タイトル")), result)
            assertTrue("読んだバイト数: ${store.bytesRead}", store.bytesRead < 64 * 1024)
        }

    @Test
    fun `dat のパスがディレクトリで読めないときは、タイトルなしにし、ほかの dat は出す`() =
        runTest {
            writeTitled("1", "あ")
            datFile("2").mkdirs()
            writeTitled("3", "い")

            val result = repository().pastLogs(boardUrl, emptySet())

            assertEquals(listOf(PastLog("3", "い"), PastLog("2", null), PastLog("1", "あ")), result)
        }

    @Test
    fun `一覧を作る間にファイルがなくなったときは、その行を出さず、ほかは出す`() =
        runTest {
            writeTitled("1", "あ")
            val store = ExtraKeyStore(FileBoardFileStore(folder.root, StandardTestDispatcher(testScheduler)), setOf("2"))

            val result = repository(store).pastLogs(boardUrl, emptySet())

            assertEquals(listOf(PastLog("1", "あ")), result)
        }

    @Test
    fun `取り消しは捕まえずに投げる`() =
        runTest {
            val store = FakeBoardFileStore(datReadError = CancellationException("取り消し"))
            store.saveDat(directoryName, "1", "n<>m<>d<>b<>t\n".toByteArray(windows31j))

            try {
                repository(store).pastLogs(boardUrl, emptySet())
                fail("取り消しが投げられませんでした。")
            } catch (_: CancellationException) {
            }
        }

    @Test
    fun `板の URL として読めないときは、IllegalArgumentException を投げる`() =
        runTest {
            try {
                repository().pastLogs("http://example.com/test/", emptySet())
                fail("IllegalArgumentException が投げられませんでした。")
            } catch (_: IllegalArgumentException) {
            }
        }

    @Test
    fun `渡されたディスパッチャーに切り替えてから、dat を読む`() =
        runTest {
            val store = FakeBoardFileStore()
            store.saveDat(directoryName, "1", "n<>m<>d<>b<>t\n".toByteArray(windows31j))
            val dispatcher = ManualDispatcher()
            val repository =
                DefaultThreadListRepository(FakeHttpSource(), store, BoardType.ZeroChannelPlus, dispatcher)
            val deferred = async { repository.pastLogs(boardUrl, emptySet()) }
            advanceUntilIdle()
            try {
                assertFalse(deferred.isCompleted)
                assertEquals(emptyList<Pair<String, String>>(), store.datReads)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertEquals(listOf(PastLog("1", "t")), deferred.await())
            assertEquals(listOf(directoryName to "1"), store.datReads)
        }
}
