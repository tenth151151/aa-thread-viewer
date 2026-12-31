package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.DatParser
import io.github.tenth151151.aathreadviewer.dat.DatThread
import io.github.tenth151151.aathreadviewer.dat.LineTooLongException
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.file.DatSource
import io.github.tenth151151.aathreadviewer.data.source.file.MAX_DAT_BYTES
import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource
import io.github.tenth151151.aathreadviewer.data.source.network.HttpStatusException
import io.github.tenth151151.aathreadviewer.data.source.network.RangedBody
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
        // 鍵は、保存先と同じ組 (板のディレクトリの名前とスレッドのキー) ごと。
        internal val datLocks = KeyedMutex<Pair<String, String>>()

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
                // 読んで解析できれば、更新の途中でも待たずに返す。
                readSaved(board, threadKey)?.let { return@withContext Result.success(LoadedThread(it, fileName)) }
                datLocks.withLock(board.directoryName to threadKey) {
                    // 待っている間に保存されたかもしれないので、読み直す。
                    val saved = readSaved(board, threadKey)
                    if (saved == null) {
                        fetch(board, threadKey, fileName, previousPosts = null)
                    } else {
                        Result.success(LoadedThread(saved, fileName))
                    }
                }
            }

        override suspend fun updateBoardThread(
            boardUrl: String,
            threadKey: String,
        ): Result<LoadedThread> =
            withContext(dispatcher) {
                val board = (BoardUrl.parse(boardUrl) as? BoardUrlResult.Valid)?.board ?: throw IllegalArgumentException("板の URL として読めません。")
                val fileName = "$threadKey.dat"
                datLocks.withLock(board.directoryName to threadKey) {
                    // 保存した dat は、バイト列で 1 回だけ読む。重ねる位置、比べる相手、解析、つなげる元のすべてにこのバイト列を使い、途中でファイルが変わっても食い違わないようにする。
                    val savedBytes = readSavedBytes(board, threadKey)
                    val saved = savedBytes?.let { parse(ByteArrayInputStream(it)) }
                    when {
                        savedBytes == null || saved == null -> fetch(board, threadKey, fileName, previousPosts = null)

                        // 最後が行の終わりでない dat には、続きを足せない。
                        savedBytes.last() != NEWLINE -> fetch(board, threadKey, fileName, previousPosts = saved.posts.size)

                        else -> update(board, threadKey, fileName, savedBytes, saved)
                    }
                }
            }

        private suspend fun update(
            board: BoardUrl,
            threadKey: String,
            fileName: String,
            savedBytes: ByteArray,
            saved: DatThread,
        ): Result<LoadedThread> {
            val overlap = minOf(savedBytes.size, OVERLAP_BYTES)
            val start = (savedBytes.size - overlap).toLong()
            val outcome =
                try {
                    httpSource.readFrom(
                        board.datUrl(threadKey),
                        start,
                        MAX_DAT_BYTES,
                        FETCH_TIMEOUT,
                    ) { body -> classify(body, start, savedBytes) }
                } catch (e: FileTooLargeException) {
                    return Result.failure(ThreadLoadException(ThreadLoadFailure.TooLarge, "dat が大きすぎます。", e))
                } catch (e: HttpStatusException) {
                    if (e.code == HTTP_RANGE_NOT_SATISFIABLE) {
                        UpdateOutcome.Refetch
                    } else {
                        return Result.failure(ThreadLoadException(ThreadLoadFailure.FetchFailed, "dat を取れません。", e))
                    }
                } catch (e: IOException) {
                    return Result.failure(ThreadLoadException(ThreadLoadFailure.FetchFailed, "dat を取れません。", e))
                }
            return when (outcome) {
                UpdateOutcome.Refetch -> fetch(board, threadKey, fileName, previousPosts = saved.posts.size)
                is UpdateOutcome.Whole -> accept(board, threadKey, fileName, outcome.bytes, saved.posts.size)
                is UpdateOutcome.Appended -> append(board, threadKey, fileName, savedBytes, saved, outcome.bytes)
            }
        }

        // 続きでないと分かったら、残りの本文は読まない。
        private fun classify(
            body: RangedBody,
            start: Long,
            savedBytes: ByteArray,
        ): UpdateOutcome =
            when (body) {
                is RangedBody.Whole -> {
                    UpdateOutcome.Whole(body.stream.readBytes())
                }

                is RangedBody.Partial -> {
                    if (body.contentRangeStart == start && overlapMatches(body.stream, savedBytes, start.toInt())) {
                        UpdateOutcome.Appended(body.stream.readBytes())
                    } else {
                        UpdateOutcome.Refetch
                    }
                }
            }

        // 本文の先頭から、保存した dat の [start] 以降と同じ長さだけ読み、同じかを返す。本文が短いときは false。
        // InputStream.read は頼んだ数より少なく返すことがあるので、そろうまで読む。
        private fun overlapMatches(
            stream: InputStream,
            savedBytes: ByteArray,
            start: Int,
        ): Boolean {
            val expected = savedBytes.size - start
            val actual = ByteArray(expected)
            var filled = 0
            while (filled < expected) {
                val read = stream.read(actual, filled, expected - filled)
                if (read < 0) return false
                filled += read
            }
            return actual.contentEquals(savedBytes.copyOfRange(start, savedBytes.size))
        }

        // [rest] は、重ねた部分に続いて返った本文。
        private suspend fun append(
            board: BoardUrl,
            threadKey: String,
            fileName: String,
            savedBytes: ByteArray,
            saved: DatThread,
            rest: ByteArray,
        ): Result<LoadedThread> {
            val end = rest.lastIndexOf(NEWLINE) + 1
            if (end == 0) return Result.success(LoadedThread(saved, fileName))
            val added = rest.copyOfRange(0, end)
            if (parse(ByteArrayInputStream(added)) == null) return fetch(board, threadKey, fileName, previousPosts = saved.posts.size)
            if (savedBytes.size.toLong() + added.size > MAX_DAT_BYTES) {
                return Result.failure(ThreadLoadException(ThreadLoadFailure.TooLarge, "足したあとの dat が大きすぎます。"))
            }
            val joined = savedBytes + added
            // 保存した dat は `\n` で終わり、足した分は解析できたので、つなげたものも解析できる。
            val thread = parse(ByteArrayInputStream(joined)) ?: return fetch(board, threadKey, fileName, previousPosts = saved.posts.size)
            return Result.success(LoadedThread(thread, fileName, saveFailed = !save(board, threadKey, joined)))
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

        // 保存した dat を、バイト列のまま読む。読めないときは、保存していないものとみなす。IOException だけを捕まえる (CancellationException を捕まえないため)。
        // キーが数字だけでないときの IllegalArgumentException は、捕まえずに投げる。
        private suspend fun readSavedBytes(
            board: BoardUrl,
            threadKey: String,
        ): ByteArray? =
            try {
                boardFileStore.readDat(board.directoryName, threadKey) { stream -> stream.readBytes() }
            } catch (_: IOException) {
                null
            }

        // dat を全部取る。[previousPosts] は、置き換えるときに、レスの数がこれより減っていないことを確かめるための、保存した dat のレスの数。null なら比べない。
        private suspend fun fetch(
            board: BoardUrl,
            threadKey: String,
            fileName: String,
            previousPosts: Int?,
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
            return accept(board, threadKey, fileName, bytes, previousPosts)
        }

        // 全部取った [bytes] を解析して保存する。解析できないときは NotDat、[previousPosts] より減っているときは PostsDecreased にして、保存しない。
        private suspend fun accept(
            board: BoardUrl,
            threadKey: String,
            fileName: String,
            bytes: ByteArray,
            previousPosts: Int?,
        ): Result<LoadedThread> {
            val thread =
                parse(ByteArrayInputStream(bytes)) ?: return Result.failure(ThreadLoadException(ThreadLoadFailure.NotDat, "dat として読めません。"))
            if (previousPosts != null && thread.posts.size < previousPosts) {
                return Result.failure(ThreadLoadException(ThreadLoadFailure.PostsDecreased, "取り直したスレッドのレスが減っています。"))
            }
            return Result.success(LoadedThread(thread, fileName, saveFailed = !save(board, threadKey, bytes)))
        }

        // 保存に失敗しても、取れたスレッドは返すので、例外にせず、保存できたかを返す。saveDat は、失敗したときは前のファイルを変えない。
        private suspend fun save(
            board: BoardUrl,
            threadKey: String,
            bytes: ByteArray,
        ): Boolean =
            try {
                boardFileStore.saveDat(board.directoryName, threadKey, bytes)
                true
            } catch (_: IOException) {
                false
            }

        // 更新で、応答を見て決めた次の動き。
        private sealed interface UpdateOutcome {
            // 続きとして取れないので、全部取り直す。
            data object Refetch : UpdateOutcome

            // 200 で全体が返った。
            class Whole(
                val bytes: ByteArray,
            ) : UpdateOutcome

            // 続きが返った。bytes は、重ねた部分に続く本文。
            class Appended(
                val bytes: ByteArray,
            ) : UpdateOutcome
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

            const val HTTP_RANGE_NOT_SATISFIABLE = 416
            const val NEWLINE = '\n'.code.toByte()

            // 更新で、保存した dat の末尾から重ねて取る大きさ。測った値ではなく、決めた値。
            const val OVERLAP_BYTES = 1024
        }
    }
