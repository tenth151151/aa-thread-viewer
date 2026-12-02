package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class FileBoardFileStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun TestScope.store(root: File = folder.root) = FileBoardFileStore(root, StandardTestDispatcher(testScheduler))

    @Test
    fun `SETTING_TXTを、板のディレクトリの下に、渡したバイトのまま保存する`() =
        runTest {
            val bytes = byteArrayOf(0x42, 0x42, 0x53, 0x3d, 0x82.toByte(), 0xa0.toByte(), 0x0d, 0x0a)

            store().saveSetting("example.com~test", bytes)

            assertArrayEquals(bytes, File(folder.root, "example.com~test/SETTING.TXT").readBytes())
        }

    @Test
    fun `同じ板のディレクトリが残っていれば、そのまま使って、SETTING_TXTを置き換える`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            File(directory, "SETTING.TXT").writeText("old")
            File(directory, "other.txt").writeText("other")

            store().saveSetting("example.com~test", "new".toByteArray())

            assertEquals("new", File(directory, "SETTING.TXT").readText())
            assertEquals("other", File(directory, "other.txt").readText())
        }

    // setWritable(false) は、root で動かすと書き込みを止められないので、このテストは root では成り立たない。CI (ubuntu-latest) は非 root で動く。
    @Test
    fun `置き換えに失敗したときは、IOExceptionを投げて、前のファイルも、ディレクトリの中身も変えない`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            File(directory, "SETTING.TXT").writeText("old")
            assertTrue(directory.setWritable(false))
            try {
                val result = runCatching { store().saveSetting("example.com~test", "new".toByteArray()) }

                assertTrue(result.exceptionOrNull() is IOException)
            } finally {
                directory.setWritable(true)
            }
            assertEquals("old", File(directory, "SETTING.TXT").readText())
            assertEquals(listOf("SETTING.TXT"), directory.list()!!.toList())
        }

    @Test
    fun `置き換え先がディレクトリで移せないときも、IOExceptionを投げて、一時ファイルを残さない`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            val blocker = File(directory, "SETTING.TXT")
            blocker.mkdir()
            File(blocker, "child").writeText("x")

            val result = runCatching { store().saveSetting("example.com~test", "new".toByteArray()) }

            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(listOf("SETTING.TXT"), directory.list()!!.toList())
        }

    @Test
    fun `保存は、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            val dispatcher = ManualDispatcher()
            val store = FileBoardFileStore(folder.root, dispatcher)
            val deferred = async { store.saveSetting("example.com~test", "new".toByteArray()) }
            advanceUntilIdle()
            try {
                assertFalse(deferred.isCompleted)
                assertFalse(File(folder.root, "example.com~test").exists())
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertTrue(deferred.isCompleted)
            assertEquals("new", File(folder.root, "example.com~test/SETTING.TXT").readText())
        }
}
