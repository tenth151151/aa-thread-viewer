package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.BoardsDirectory
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import javax.inject.Inject

/**
 * [boardsDirectory] の下に、板ごとのディレクトリを作って `SETTING.TXT` と `subject.txt` を保存するデータ源。
 * 同じディレクトリに一時ファイルを書き、同期してから、`ATOMIC_MOVE` で置き換える。
 * 板のディレクトリを消すときは、シンボリックリンクをたどらず、リンクそのものだけを消す。
 */
class FileBoardFileStore
    @Inject
    constructor(
        @BoardsDirectory private val boardsDirectory: File,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : BoardFileStore {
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
        ) = saveFile(directoryName, SUBJECT_FILE_NAME, bytes)

        override suspend fun saveSetting(
            directoryName: String,
            bytes: ByteArray,
        ) = saveFile(directoryName, SETTING_FILE_NAME, bytes)

        private suspend fun saveFile(
            directoryName: String,
            fileName: String,
            bytes: ByteArray,
        ) {
            withContext(dispatcher) {
                val directory = File(boardsDirectory, directoryName)
                // mkdirs は、すでにあるときも false を返すので、結果は見ない。作れていなければ、一時ファイルの作成が失敗する。
                directory.mkdirs()
                val temp = File.createTempFile(fileName.substringBefore('.'), ".tmp", directory)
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

        private companion object {
            const val SETTING_FILE_NAME = "SETTING.TXT"
            const val SUBJECT_FILE_NAME = "subject.txt"
        }
    }
