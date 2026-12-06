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
import java.nio.file.Files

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

    private fun File.writeBoard(
        name: String,
        vararg files: String,
    ): File {
        val directory = File(this, name)
        for (file in files) {
            File(directory, file).apply { parentFile!!.mkdirs() }.writeText(file)
        }
        return directory
    }

    @Test
    fun `板のディレクトリは、SETTING_TXTと、datの下のファイルまで、中身ごと消える`() =
        runTest {
            val directory = folder.root.writeBoard("example.com~test", "SETTING.TXT", "dat/1.dat", "dat/sub/2.dat")

            store().deleteBoardDirectory("example.com~test")

            assertFalse(directory.exists())
            assertTrue(folder.root.exists())
        }

    @Test
    fun `板のディレクトリがなくても、成功する`() =
        runTest {
            store().deleteBoardDirectory("example.com~test")

            assertEquals(emptyList<String>(), folder.root.list()!!.toList())
        }

    @Test
    fun `ほかの板のディレクトリは、消えない`() =
        runTest {
            folder.root.writeBoard("example.com~test", "SETTING.TXT")
            val other = folder.root.writeBoard("example.com~test2", "SETTING.TXT", "dat/1.dat")

            store().deleteBoardDirectory("example.com~test")

            assertEquals(listOf("example.com~test2"), folder.root.list()!!.toList())
            assertTrue(File(other, "dat/1.dat").exists())
        }

    @Test
    fun `範囲の外を指す名前では、何も消さずに、IllegalArgumentExceptionを投げる`() =
        runTest {
            val boards = folder.newFolder("boards")
            val sibling = folder.root.writeBoard("sibling", "keep.txt")
            val board = boards.writeBoard("example.com~test", "SETTING.TXT")
            val names = listOf("", ".", "..", "../sibling", "example.com~test/dat", "example.com~test/..", "/", sibling.absolutePath)

            for (name in names) {
                val result = runCatching { store(boards).deleteBoardDirectory(name) }

                assertTrue("$name -> $result", result.exceptionOrNull() is IllegalArgumentException)
            }

            assertTrue(File(sibling, "keep.txt").exists())
            assertTrue(File(board, "SETTING.TXT").exists())
            assertTrue(boards.exists())
        }

    @Test
    fun `板のディレクトリの中の外を指すリンクは、リンクだけが消え、リンクの先は残る`() =
        runTest {
            val outside = folder.root.writeBoard("outside", "keep.txt")
            val directory = folder.root.writeBoard("example.com~test", "SETTING.TXT")
            Files.createSymbolicLink(File(directory, "link").toPath(), outside.toPath())

            store().deleteBoardDirectory("example.com~test")

            assertFalse(directory.exists())
            assertEquals("keep.txt", File(outside, "keep.txt").readText())
        }

    @Test
    fun `板のディレクトリ自体が外を指すリンクのときは、リンクだけが消え、リンクの先は残る`() =
        runTest {
            val boards = folder.newFolder("boards")
            val outside = folder.root.writeBoard("outside", "keep.txt")
            val link = File(boards, "example.com~test")
            Files.createSymbolicLink(link.toPath(), outside.toPath())

            store(boards).deleteBoardDirectory("example.com~test")

            assertFalse(Files.exists(link.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
            assertEquals("keep.txt", File(outside, "keep.txt").readText())
        }

    // setWritable(false) は、root で動かすと書き込みを止められないので、このテストは root では成り立たない。CI (ubuntu-latest) は非 root で動く。
    @Test
    fun `消せなかったときは、IOExceptionを投げる`() =
        runTest {
            val directory = folder.root.writeBoard("example.com~test", "dat/1.dat")
            val dat = File(directory, "dat")
            assertTrue(dat.setWritable(false))
            try {
                val result = runCatching { store().deleteBoardDirectory("example.com~test") }

                assertTrue(result.exceptionOrNull() is IOException)
            } finally {
                dat.setWritable(true)
            }
        }

    @Test
    fun `消す処理は、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            val directory = folder.root.writeBoard("example.com~test", "SETTING.TXT")
            val dispatcher = ManualDispatcher()
            val store = FileBoardFileStore(folder.root, dispatcher)
            val deferred = async { store.deleteBoardDirectory("example.com~test") }
            advanceUntilIdle()
            try {
                assertFalse(deferred.isCompleted)
                assertTrue(directory.exists())
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertTrue(deferred.isCompleted)
            assertFalse(directory.exists())
        }
}
