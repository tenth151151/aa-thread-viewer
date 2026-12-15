package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.DatParser
import io.github.tenth151151.aathreadviewer.dat.DatThread
import io.github.tenth151151.aathreadviewer.dat.LineTooLongException
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

class DefaultThreadRepository
    @Inject
    constructor(
        private val datSource: DatSource,
        private val httpSource: HttpSource,
        private val boardFileStore: BoardFileStore,
        private val boardType: BoardType,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : ThreadRepository {
        // runCatching は CancellationException も捕まえてしまうので、IOException だけを捕まえる。
        // 1 行が長すぎるときは、dat として読めないので、NotDat にする。
        // 解析は、データ源の read に渡すブロックの中で動く。本番のデータ源は、ブロックを自分のディスパッチャーの中で呼ぶので、解析はそのスレッドで動く。
        // ここで渡されたディスパッチャーに切り替えるのは、データ源の実装が切り替えるかどうかに頼らず、この関数自身を main-safe にするため。
        override suspend fun loadThread(uri: String): Result<LoadedThread> =
            try {
                withContext(dispatcher) {
                    datSource.read(uri) { stream, fileName ->
                        // 1 行ずつ、文字コードを変換しながら読んで解析する。変換できないバイトは、置き換え文字になる。
                        val thread =
                            try {
                                DatParser.parse(InputStreamReader(stream, boardType.charset))
                            } catch (e: LineTooLongException) {
                                return@read Result.failure(ThreadLoadException(ThreadLoadFailure.NotDat, "1 行が長すぎます。", e))
                            }
                        // 1 行も dat として読めないときは、違うファイルを選んだと考えて、エラーにする。
                        if (thread.posts.any { it is Post.Readable }) {
                            Result.success(LoadedThread(thread, fileName))
                        } else {
                            Result.failure(ThreadLoadException(ThreadLoadFailure.NotDat, "dat として読める行がありません。"))
                        }
                    }
                }
            } catch (e: IOException) {
                val failure = if (e is FileTooLargeException) ThreadLoadFailure.TooLarge else ThreadLoadFailure.CannotOpen
                Result.failure(ThreadLoadException(failure, "dat を読めません。", e))
            }

        override suspend fun loadBoardThread(
            boardUrl: String,
            threadKey: String,
        ): Result<LoadedThread> =
            withContext(dispatcher) {
                val board = (BoardUrl.parse(boardUrl) as? BoardUrlResult.Valid)?.board ?: throw IllegalArgumentException("板の URL として読めません。")
                val fileName = "$threadKey.dat"
                val saved = readSaved(board, threadKey)
                if (saved != null) Result.success(LoadedThread(saved, fileName)) else fetch(board, threadKey, fileName)
            }

        // 読めないときも、読める行がないときも、1 行が長すぎるときも、保存していないものとみなす。IOException だけを捕まえる (CancellationException を捕まえないため)。
        // キーが数字だけでないときの IllegalArgumentException は、捕まえずに投げる。
        private suspend fun readSaved(
            board: BoardUrl,
            threadKey: String,
        ): DatThread? =
            try {
                boardFileStore.readDat(board.directoryName, threadKey) { stream -> parse(stream) }
            } catch (_: IOException) {
                null
            }

        private suspend fun fetch(
            board: BoardUrl,
            threadKey: String,
            fileName: String,
        ): Result<LoadedThread> {
            // 上限超えは IOException の下位なので、先に捕まえる。runCatching は CancellationException も捕まえるので使わない。
            val bytes =
                try {
                    httpSource.read(board.datUrl(threadKey), MAX_DAT_BYTES, FETCH_TIMEOUT) { it.readBytes() }
                } catch (e: FileTooLargeException) {
                    return Result.failure(ThreadLoadException(ThreadLoadFailure.TooLarge, "dat が大きすぎます。", e))
                } catch (e: IOException) {
                    return Result.failure(ThreadLoadException(ThreadLoadFailure.FetchFailed, "dat を取れません。", e))
                }
            val thread =
                parse(ByteArrayInputStream(bytes)) ?: return Result.failure(ThreadLoadException(ThreadLoadFailure.NotDat, "dat として読めません。"))
            // 保存に失敗しても、取れたスレッドは返す。saveDat は、失敗したときは前のファイルを変えない。
            val saveFailed =
                try {
                    boardFileStore.saveDat(board.directoryName, threadKey, bytes)
                    false
                } catch (_: IOException) {
                    true
                }
            return Result.success(LoadedThread(thread, fileName, saveFailed))
        }

        // 読めないバイトは置き換え文字にして解析する (端末の dat と同じ)。読める行がないときと、1 行が長すぎるときは、解析できないものとして null にする。
        private fun parse(stream: InputStream): DatThread? {
            val thread =
                try {
                    DatParser.parse(InputStreamReader(stream, boardType.charset))
                } catch (_: LineTooLongException) {
                    return null
                }
            return thread.takeIf { it.posts.any { post -> post is Post.Readable } }
        }

        private companion object {
            // 取る呼び出しごとのタイムアウト。測った値ではなく、決めた値。
            val FETCH_TIMEOUT = 120.seconds
        }
    }
