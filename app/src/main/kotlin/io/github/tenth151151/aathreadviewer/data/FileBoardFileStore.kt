package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.BoardsDirectory
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject

/**
 * [boardsDirectory] の下に、板ごとのディレクトリを作ってファイルを保存するデータ源。
 * 同じディレクトリに一時ファイルを書き、同期してから、`ATOMIC_MOVE` で置き換える。
 */
class FileBoardFileStore
    @Inject
    constructor(
        @BoardsDirectory private val boardsDirectory: File,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : BoardFileStore {
        override suspend fun saveSetting(
            directoryName: String,
            bytes: ByteArray,
        ) {
            withContext(dispatcher) {
                val directory = File(boardsDirectory, directoryName)
                // mkdirs は、すでにあるときも false を返すので、結果は見ない。作れていなければ、一時ファイルの作成が失敗する。
                directory.mkdirs()
                val temp = File.createTempFile("SETTING", ".tmp", directory)
                try {
                    FileOutputStream(temp).use { output ->
                        output.write(bytes)
                        output.fd.sync()
                    }
                    Files.move(temp.toPath(), File(directory, "SETTING.TXT").toPath(), StandardCopyOption.ATOMIC_MOVE)
                } finally {
                    // 失敗したときの一時ファイルを、実行時の例外も含めて残さない。移せたあとは temp がもうなく、delete は何もせず false を返す。
                    temp.delete()
                }
            }
        }
    }
