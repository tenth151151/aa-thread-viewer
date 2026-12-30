package io.github.tenth151151.aathreadviewer.data.source.file

import io.github.tenth151151.aathreadviewer.data.ManualDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun `subject_txtを、板のディレクトリの下に、渡したバイトのまま保存し、読むと同じバイトが返る`() =
        runTest {
            val bytes = byteArrayOf(0x31, 0x2e, 0x64, 0x61, 0x74, 0x3c, 0x3e, 0x82.toByte(), 0xa0.toByte(), 0x0a)

            store().saveSubject("example.com~test", bytes)

            assertArrayEquals(bytes, File(folder.root, "example.com~test/subject.txt").readBytes())
            assertArrayEquals(bytes, store().readSubject("example.com~test"))
        }

    @Test
    fun `subject_txtの保存は、SETTING_TXTを変えず、SETTING_TXTの保存は、subject_txtを変えない`() =
        runTest {
            store().saveSetting("example.com~test", "setting".toByteArray())
            store().saveSubject("example.com~test", "subject".toByteArray())
            store().saveSetting("example.com~test", "setting2".toByteArray())

            assertEquals("setting2", File(folder.root, "example.com~test/SETTING.TXT").readText())
            assertEquals("subject", File(folder.root, "example.com~test/subject.txt").readText())
            assertEquals(listOf("SETTING.TXT", "subject.txt"), File(folder.root, "example.com~test").list()!!.sorted())
        }

    @Test
    fun `subject_txtがないときは、読むとnullを返す`() =
        runTest {
            assertNull(store().readSubject("example.com~test"))

            folder.newFolder("example.com~test")

            assertNull(store().readSubject("example.com~test"))
        }

    @Test
    fun `subject_txtが空のファイルのときは、空のバイト列を返す`() =
        runTest {
            store().saveSubject("example.com~test", ByteArray(0))

            assertArrayEquals(ByteArray(0), store().readSubject("example.com~test"))
        }

    @Test
    fun `subject_txtがディレクトリで読めないときは、IOExceptionを投げる`() =
        runTest {
            File(folder.newFolder("example.com~test"), "subject.txt").mkdir()

            val result = runCatching { store().readSubject("example.com~test") }

            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun `subject_txtの置き換え先がディレクトリで移せないときは、IOExceptionを投げて、一時ファイルを残さない`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            val blocker = File(directory, "subject.txt")
            blocker.mkdir()
            File(blocker, "child").writeText("x")

            val result = runCatching { store().saveSubject("example.com~test", "new".toByteArray()) }

            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(listOf("subject.txt"), directory.list()!!.toList())
        }

    // setWritable(false) は、root で動かすと書き込みを止められないので、このテストは root では成り立たない。CI (ubuntu-latest) は非 root で動く。
    @Test
    fun `subject_txtの置き換えに失敗したときは、前のファイルも、ディレクトリの中身も変えない`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            File(directory, "subject.txt").writeText("old")
            assertTrue(directory.setWritable(false))
            try {
                val result = runCatching { store().saveSubject("example.com~test", "new".toByteArray()) }

                assertTrue(result.exceptionOrNull() is IOException)
            } finally {
                directory.setWritable(true)
            }
            assertEquals("old", File(directory, "subject.txt").readText())
            assertEquals(listOf("subject.txt"), directory.list()!!.toList())
        }

    @Test
    fun `subject_txtの保存と読み込みは、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            File(directory, "subject.txt").writeText("old")
            val dispatcher = ManualDispatcher()
            val store = FileBoardFileStore(folder.root, dispatcher)
            val reading = async { store.readSubject("example.com~test") }
            val saving = async { store.saveSubject("example.com~test", "new".toByteArray()) }
            advanceUntilIdle()
            try {
                assertFalse(saving.isCompleted)
                assertFalse(reading.isCompleted)
                assertEquals("old", File(directory, "subject.txt").readText())
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()

            assertTrue(saving.isCompleted)
            assertArrayEquals("old".toByteArray(), reading.await())
            assertEquals("new", File(directory, "subject.txt").readText())
        }

    @Test
    fun `保存が実行される前に取り消されたときは、何も書かず、前のsubject_txtも変えない`() =
        runTest {
            val directory = folder.newFolder("example.com~test")
            File(directory, "subject.txt").writeText("old")
            val dispatcher = ManualDispatcher()
            val store = FileBoardFileStore(folder.root, dispatcher)
            val saving = async { store.saveSubject("example.com~test", "new".toByteArray()) }
            advanceUntilIdle()
            saving.cancel()
            dispatcher.runAll()
            advanceUntilIdle()

            assertTrue(saving.isCancelled)
            assertEquals("old", File(directory, "subject.txt").readText())
            assertEquals(listOf("subject.txt"), directory.list()!!.toList())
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

    private val dir = "example.com~test"
    private val key = "1234567890"

    private fun datFile(
        name: String = "$key.dat",
        directory: String = dir,
    ) = File(folder.root, "$directory/dat/$name")

    private suspend fun FileBoardFileStore.readAll(
        directory: String = dir,
        threadKey: String = key,
    ): ByteArray? = readDat(directory, threadKey) { it.readBytes() }

    @Test
    fun `datを、板のディレクトリのdatの下に、渡したバイトのまま保存し、読むと同じバイトが返る`() =
        runTest {
            val bytes = byteArrayOf(0x41, 0x3c, 0x3e, 0x82.toByte(), 0xa0.toByte(), 0x0a)

            store().saveDat(dir, key, bytes)

            assertArrayEquals(bytes, datFile().readBytes())
            assertArrayEquals(bytes, store().readAll())
        }

    @Test
    fun `datがないときは、ブロックを呼ばずにnullを返す`() =
        runTest {
            var called = false
            assertNull(store().readDat(dir, key) { called = true })
            File(folder.root, "$dir/dat").mkdirs()
            assertNull(store().readDat(dir, key) { called = true })

            assertFalse(called)
        }

    @Test
    fun `datが空のファイルのときは、空のバイト列を返す`() =
        runTest {
            store().saveDat(dir, key, ByteArray(0))

            assertEquals(0, store().readAll()!!.size)
        }

    @Test
    fun `datがディレクトリで読めないときは、IOExceptionを投げる`() =
        runTest {
            datFile().mkdirs()

            val result = runCatching { store().readAll() }

            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun `datの置き場の名前のdatが普通のファイルのときは、読むとIOExceptionを投げる`() =
        runTest {
            File(folder.root, dir).mkdirs()
            File(folder.root, "$dir/dat").writeText("not a directory")

            val result = runCatching { store().readAll() }

            assertTrue(result.exceptionOrNull() is IOException)
        }

    @Test
    fun `板のディレクトリがないときも、読むとnullを返す`() =
        runTest {
            assertNull(store().readAll())
        }

    @Test
    fun `datの保存は、同じキーのdatを置き換え、ほかのキーのdatは変えない`() =
        runTest {
            store().saveDat(dir, key, "old".toByteArray())
            store().saveDat(dir, "99", "other".toByteArray())
            store().saveDat(dir, key, "new".toByteArray())

            assertEquals("new", datFile().readText())
            assertEquals("other", datFile("99.dat").readText())
        }

    @Test
    fun `datの保存は、1文字と2文字のキーでもできて、一時ファイルを残さない`() =
        runTest {
            store().saveDat(dir, "1", "a".toByteArray())
            store().saveDat(dir, "12", "b".toByteArray())

            assertEquals("a", datFile("1.dat").readText())
            assertEquals("b", datFile("12.dat").readText())
            assertEquals(setOf("1.dat", "12.dat"), datFile("").list()!!.toSet())
        }

    @Test
    fun `datの置き換えに失敗したときは、IOExceptionを投げて、前のファイルも、ディレクトリの中身も変えない`() =
        runTest {
            store().saveDat(dir, key, "old".toByteArray())
            val datDirectory = datFile("")
            assertTrue(datDirectory.setWritable(false))
            try {
                val result = runCatching { store().saveDat(dir, key, "new".toByteArray()) }

                assertTrue(result.exceptionOrNull() is IOException)
            } finally {
                datDirectory.setWritable(true)
            }
            assertEquals("old", datFile().readText())
            assertEquals(listOf("$key.dat"), datDirectory.list()!!.toList())
        }

    @Test
    fun `datの置き換え先がディレクトリで移せないときも、IOExceptionを投げて、一時ファイルを残さない`() =
        runTest {
            File(datFile(), "child").apply { parentFile!!.mkdirs() }.writeText("x")

            val result = runCatching { store().saveDat(dir, key, "new".toByteArray()) }

            assertTrue(result.exceptionOrNull() is IOException)
            assertEquals(listOf("$key.dat"), datFile("").list()!!.toList())
        }

    @Test
    fun `datの保存と読み込みは、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            val dispatcher = ManualDispatcher()
            val store = FileBoardFileStore(folder.root, dispatcher)
            val saving = async { store.saveDat(dir, key, "new".toByteArray()) }
            advanceUntilIdle()
            try {
                assertFalse(saving.isCompleted)
                assertFalse(File(folder.root, dir).exists())
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()
            assertTrue(saving.isCompleted)

            var called = false
            val reading = async { store.readDat(dir, key) { called = true } }
            advanceUntilIdle()
            try {
                assertFalse(reading.isCompleted)
                assertFalse(called)
            } finally {
                dispatcher.runAll()
            }
            advanceUntilIdle()
            assertTrue(called)
        }

    @Test
    fun `数字だけではないキーでは、何にも触らずに、IllegalArgumentExceptionを投げる`() =
        runTest {
            val store = store()
            for (bad in listOf("", "../1", "1/2", "1.dat", "１２３", "a1", "1 ", "-1")) {
                val saving = runCatching { store.saveDat(dir, bad, "x".toByteArray()) }
                val reading = runCatching { store.readDat(dir, bad) { it.readBytes() } }

                assertTrue("save: '$bad'", saving.exceptionOrNull() is IllegalArgumentException)
                assertTrue("read: '$bad'", reading.exceptionOrNull() is IllegalArgumentException)
            }
            assertEquals(emptyList<String>(), folder.root.list()!!.toList())
        }

    private fun TestScope.collectKeys(
        store: FileBoardFileStore,
        directory: String = dir,
    ): MutableList<Set<String>> {
        val emitted = mutableListOf<Set<String>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.savedDatKeys(directory).collect { emitted += it } }
        return emitted
    }

    @Test
    fun `保存済みのキーは、集め始めたときに今の集合を1回出し、同じインスタンスの保存のたびに新しい集合を出す`() =
        runTest {
            val store = store()
            store.saveDat(dir, "1", "a".toByteArray())
            val emitted = collectKeys(store)
            runCurrent()
            assertEquals(listOf(setOf("1")), emitted)

            store.saveDat(dir, "2", "b".toByteArray())
            runCurrent()

            assertEquals(listOf(setOf("1"), setOf("1", "2")), emitted)
        }

    @Test
    fun `保存済みのキーに、数字だけの名前のdat以外のファイルは数えない`() =
        runTest {
            val store = store()
            store.saveDat(dir, "7", "a".toByteArray())
            for (name in listOf("8.dat.tmp", "9.txt", "x.dat", ".dat", "１.dat", "dat-7.tmp")) datFile(name).writeText("x")
            val emitted = collectKeys(store)
            runCurrent()

            assertEquals(listOf(setOf("7")), emitted)
        }

    @Test
    fun `保存済みのキーは、板のディレクトリやdatがないときは、空の集合を出す`() =
        runTest {
            val emitted = collectKeys(store())
            runCurrent()

            assertEquals(listOf(emptySet<String>()), emitted)
        }

    @Test
    fun `保存済みのキーは、datの一覧を読めないときは、空の集合を出し、例外を外に出さない`() =
        runTest {
            File(folder.root, dir).mkdirs()
            File(folder.root, "$dir/dat").writeText("not a directory")
            val emitted = collectKeys(store())
            runCurrent()

            assertEquals(listOf(emptySet<String>()), emitted)
        }

    @Test
    fun `保存済みのキーを読む処理は、渡されたディスパッチャーに切り替えてから行う`() =
        runTest {
            val dispatcher = ManualDispatcher()
            val emitted = collectKeys(FileBoardFileStore(folder.root, dispatcher))
            runCurrent()
            try {
                assertEquals(emptyList<Set<String>>(), emitted)
            } finally {
                dispatcher.runAll()
            }
            runCurrent()

            assertEquals(listOf(emptySet<String>()), emitted)
        }
}
