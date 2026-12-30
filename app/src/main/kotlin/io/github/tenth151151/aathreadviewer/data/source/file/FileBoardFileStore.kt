package io.github.tenth151151.aathreadviewer.data.source.file

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.BoardsDirectory
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.DirectoryIteratorException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [boardsDirectory] の下に、板ごとのディレクトリを作って `SETTING.TXT` と `subject.txt` を保存するデータ源。
 * 同じディレクトリに一時ファイルを書き、同期してから、`ATOMIC_MOVE` で置き換える。
 * 板のディレクトリを消すときは、シンボリックリンクをたどらず、リンクそのものだけを消す。
 * [@Singleton] にして、アプリの中で 1 つのインスタンスを使う。保存済みの dat のキーの Flow は、同じインスタンスの [saveDat] で保存したときだけ新しい集合を出す。
 * 別のインスタンスや、ほかのプロセスによる変更では出さない。
 */
@Singleton
class FileBoardFileStore
    @Inject
    constructor(
        @BoardsDirectory private val boardsDirectory: File,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : BoardFileStore {
        private val datVersion = MutableStateFlow(0)

        override suspend fun deleteBoardDirectory(directoryName: String) {
            val root = boardsDirectory.toPath().toAbsolutePath().normalize()
            val target = root.resolve(directoryName).normalize()
            // 柵は文字列の上の正規化で見る。リンクはたどらない。名前が範囲の外を指すときは、何も消さない。
            require(target.parent == root) { "板のディレクトリの名前が、範囲の外を指しています。" }
            withContext(dispatcher) {
                // walkFileTree は、FOLLOW_LINKS を渡さないとリンクをたどらない。リンクはリンクそのものだけが消える (Files.delete)。
                if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) return@withContext
                Files.walkFileTree(
                    target,
                    object : SimpleFileVisitor<Path>() {
                        override fun visitFile(
                            file: Path,
                            attrs: BasicFileAttributes,
                        ): FileVisitResult {
                            Files.delete(file)
                            return FileVisitResult.CONTINUE
                        }

                        override fun postVisitDirectory(
                            dir: Path,
                            exc: IOException?,
                        ): FileVisitResult {
                            if (exc != null) throw exc
                            Files.delete(dir)
                            return FileVisitResult.CONTINUE
                        }
                    },
                )
            }
        }

        override suspend fun readSubject(directoryName: String): ByteArray? =
            withContext(dispatcher) {
                val path = File(File(boardsDirectory, directoryName), SUBJECT_FILE_NAME).toPath()
                try {
                    Files.readAllBytes(path)
                } catch (_: NoSuchFileException) {
                    null
                }
            }

        override suspend fun saveSubject(
            directoryName: String,
            bytes: ByteArray,
        ) = saveFile(File(boardsDirectory, directoryName), SUBJECT_FILE_NAME, "subject", bytes)

        override suspend fun saveSetting(
            directoryName: String,
            bytes: ByteArray,
        ) = saveFile(File(boardsDirectory, directoryName), SETTING_FILE_NAME, "SETTING", bytes)

        private suspend fun saveFile(
            directory: File,
            fileName: String,
            tempPrefix: String,
            bytes: ByteArray,
        ) {
            withContext(dispatcher) {
                // mkdirs は、すでにあるときも false を返すので、結果は見ない。作れていなければ、一時ファイルの作成が失敗する。
                directory.mkdirs()
                val temp = File.createTempFile(tempPrefix, ".tmp", directory)
                try {
                    FileOutputStream(temp).use { output ->
                        output.write(bytes)
                        output.fd.sync()
                    }
                    Files.move(temp.toPath(), File(directory, fileName).toPath(), StandardCopyOption.ATOMIC_MOVE)
                } finally {
                    // 失敗したときの一時ファイルを、実行時の例外も含めて残さない。移せたあとは temp がもうなく、delete は何もせず false を返す。
                    temp.delete()
                }
            }
        }

        override suspend fun <T> readDat(
            directoryName: String,
            threadKey: String,
            block: (stream: InputStream) -> T,
        ): T? {
            requireThreadKey(threadKey)
            return withContext(dispatcher) {
                val file = datFile(directoryName, threadKey)
                // Files.newInputStream はディレクトリも開けて、readBytes() が OutOfMemoryError になったので、dat のパスがディレクトリのとき、開く時点で FileNotFoundException になる FileInputStream を使う。
                val stream =
                    try {
                        FileInputStream(file)
                    } catch (e: FileNotFoundException) {
                        // 途中のパスが、ディレクトリではなくファイルのときも FileNotFoundException になる。そのときは読めないので投げ、ファイルがないだけのときだけ null にする。
                        val blocked =
                            generateSequence(file.parentFile) { it.parentFile }.takeWhile { it != boardsDirectory }.any {
                                it.exists() &&
                                    !it.isDirectory
                            }
                        if (!blocked && !file.exists()) return@withContext null
                        throw e
                    }
                stream.use(block)
            }
        }

        override suspend fun saveDat(
            directoryName: String,
            threadKey: String,
            bytes: ByteArray,
        ) {
            requireThreadKey(threadKey)
            val file = datFile(directoryName, threadKey)
            saveFile(file.parentFile!!, file.name, "dat-$threadKey", bytes)
            datVersion.update { it + 1 }
        }

        override fun savedDatKeys(directoryName: String): Flow<Set<String>> =
            datVersion
                .map { listDatKeys(directoryName) }
                .distinctUntilChanged()
                .flowOn(dispatcher)

        private fun listDatKeys(directoryName: String): Set<String> =
            try {
                Files.newDirectoryStream(File(File(boardsDirectory, directoryName), DAT_DIRECTORY_NAME).toPath()).use { entries ->
                    entries
                        .mapNotNull { DAT_FILE_NAME_PATTERN.matchEntire(it.fileName.toString())?.groupValues?.get(1) }
                        .toSet()
                }
            } catch (_: IOException) {
                emptySet()
            } catch (_: DirectoryIteratorException) {
                // 一覧を読む途中の失敗は、IOException ではなく、この例外で、反復の中で投げられる。
                emptySet()
            }

        private fun requireThreadKey(threadKey: String) {
            require(THREAD_KEY_PATTERN.matches(threadKey)) { "スレッドのキーが、数字だけではありません。" }
        }

        private fun datFile(
            directoryName: String,
            threadKey: String,
        ) = File(File(File(boardsDirectory, directoryName), DAT_DIRECTORY_NAME), "$threadKey.dat")

        private companion object {
            const val SETTING_FILE_NAME = "SETTING.TXT"
            const val SUBJECT_FILE_NAME = "subject.txt"
            const val DAT_DIRECTORY_NAME = "dat"
            val THREAD_KEY_PATTERN = Regex("[0-9]+")
            val DAT_FILE_NAME_PATTERN = Regex("([0-9]+)\\.dat")
        }
    }
