package io.github.tenth151151.aathreadviewer.data

import io.github.tenth151151.aathreadviewer.dat.DatParser
import io.github.tenth151151.aathreadviewer.dat.LineTooLongException
import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.dat.SubjectParser
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource
import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import javax.inject.Inject

/**
 * 板の `subject.txt` を、保存したものから読むか、取って解析して保存する。
 * 取得、保存、解析はブロッキングの処理なので、[load] と [refresh] の全体を [dispatcher] で動かす。
 * 取るのは、保存した `subject.txt` を読めないか解析できないとき (空のファイルを含む) の [load] と、いつもの [refresh]。取って解析できたときだけ、保存したものを置き換える。
 * 文字コードは板の種類のもので、読めないバイトと写せない文字があれば、解析できなかったものとして扱う。
 * 取れた中身が空 (0 バイト) のときは、保存しない。保存した一覧がなければ空の一覧を返し、保存した一覧を解析できるときは、[ThreadListFailure.EmptyResponse] で返して前の一覧を残す。
 * [savedThreadKeys] は、板のディレクトリの保存済みの dat のキーの集合を、`BoardFileStore.savedDatKeys` のまま返す。
 * [pastLogs] は、保存済みの dat のキーから現行のキーを除いて並べ、1 つずつ 1 行目だけを読んでタイトルを取る。IOException と [LineTooLongException] は、その dat のタイトルなしとして扱い、ほかの dat は出す (CancellationException は捕まえない)。全体を [dispatcher] で動かす。
 * [boardUrl] は板一覧の板の URL (`Board.url`) で、`BoardUrl` として読めなければ [IllegalArgumentException] を投げる。
 */
class DefaultThreadListRepository
    @Inject
    constructor(
        private val httpSource: HttpSource,
        private val boardFileStore: BoardFileStore,
        private val boardType: BoardType,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : ThreadListRepository {
        override suspend fun load(boardUrl: String): ThreadListResult =
            withContext(dispatcher) {
                val board = boardOf(boardUrl)
                readSaved(board)?.let { ThreadListResult.Loaded(it) } ?: fetch(board)
            }

        override suspend fun refresh(boardUrl: String): ThreadListResult = withContext(dispatcher) { fetch(boardOf(boardUrl)) }

        override fun savedThreadKeys(boardUrl: String): Flow<Set<String>> = boardFileStore.savedDatKeys(boardOf(boardUrl).directoryName)

        override suspend fun pastLogs(
            boardUrl: String,
            currentKeys: Set<String>,
        ): List<PastLog> =
            withContext(dispatcher) {
                val board = boardOf(boardUrl)
                boardFileStore
                    .savedDatKeys(board.directoryName)
                    .first()
                    .filter { it !in currentKeys }
                    .sortedWith(pastLogKeyOrder)
                    .mapNotNull { readPastLog(board, it) }
            }

        private fun boardOf(boardUrl: String): BoardUrl =
            (BoardUrl.parse(boardUrl) as? BoardUrlResult.Valid)?.board
                ?: throw IllegalArgumentException("板の URL として読めません。")

        // 読めないときも、空のファイルのときも、解析できないときも、保存していないものとみなす。IOException だけを捕まえる (CancellationException を捕まえないため)。
        private suspend fun readSaved(board: BoardUrl): List<SubjectEntry>? {
            val bytes =
                try {
                    boardFileStore.readSubject(board.directoryName)
                } catch (_: IOException) {
                    null
                }
            return bytes?.takeIf { it.isNotEmpty() }?.let { parse(it) }
        }

        private suspend fun fetch(board: BoardUrl): ThreadListResult {
            // 上限超えは IOException の下位なので、先に捕まえる。runCatching は CancellationException も捕まえるので使わない。
            val bytes =
                try {
                    httpSource.read(board.subjectUrl, MAX_SUBJECT_BYTES, null) { it.readBytes() }
                } catch (_: FileTooLargeException) {
                    return ThreadListResult.Failed(ThreadListFailure.TooLarge)
                } catch (_: IOException) {
                    return ThreadListResult.Failed(ThreadListFailure.FetchFailed)
                }
            if (bytes.isEmpty()) {
                // 空は保存しない。保存した一覧を空で置き換えると、前の一覧が消えるため。
                return if (readSaved(board) != null) {
                    ThreadListResult.Failed(ThreadListFailure.EmptyResponse)
                } else {
                    ThreadListResult.Loaded(emptyList())
                }
            }
            val threads = parse(bytes) ?: return ThreadListResult.Failed(ThreadListFailure.Unreadable)
            // 保存に失敗しても、取れた一覧は返す。保存した subject.txt は、saveSubject が前のまま残す。
            val saveFailed =
                try {
                    boardFileStore.saveSubject(board.directoryName, bytes)
                    false
                } catch (_: IOException) {
                    true
                }
            return ThreadListResult.Loaded(threads, saveFailed = saveFailed)
        }

        // 読めないバイトと写せない文字は、置き換えずに CharacterCodingException (IOException の下位) で報告させ、解析できなかったものとする。
        // デコーダーは、スレッドで共有できないので、呼び出しごとに作る。
        private fun parse(bytes: ByteArray): List<SubjectEntry>? {
            val decoder =
                boardType.charset
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
            return try {
                SubjectParser.parse(InputStreamReader(ByteArrayInputStream(bytes), decoder))
            } catch (_: CharacterCodingException) {
                null
            }
        }

        // 1 行目だけを読む。読んだものが null (ファイルがない) のときだけ行を出さない。読めないか長すぎるときは、タイトルなしで出す。
        // IOException と LineTooLongException だけを捕まえる (CancellationException を捕まえないため)。IllegalArgumentException は呼び出し側の誤りなので捕まえない。
        private suspend fun readPastLog(
            board: BoardUrl,
            key: String,
        ): PastLog? =
            try {
                boardFileStore.readDat(board.directoryName, key) { stream ->
                    PastLog(key, DatParser.parseTitle(InputStreamReader(stream, boardType.charset)))
                }
            } catch (_: IOException) {
                PastLog(key, null)
            } catch (_: LineTooLongException) {
                PastLog(key, null)
            }

        private companion object {
            // 過去ログのキーを、数として大きい順に並べる。キーは桁数に上限がないので、先頭の 0 を除いた桁数と、文字列で比べる。
            // 数として同じキー (先頭の 0 の違い) は、元の文字列の大きい順にして、順番を決める。
            val pastLogKeyOrder: Comparator<String> =
                compareByDescending<String> { numericPart(it).length }
                    .thenByDescending { numericPart(it) }
                    .thenByDescending { it }

            fun numericPart(key: String): String = key.trimStart('0').ifEmpty { "0" }

            // SETTING.TXT と同じ値にした決めごとで、測った値ではない。巨大な応答でメモリを使い切らないための上限。
            const val MAX_SUBJECT_BYTES = 1024 * 1024
        }
    }
