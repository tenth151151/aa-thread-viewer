package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.dat.SettingParser
import io.github.tenth151151.aathreadviewer.data.source.database.BoardStore
import io.github.tenth151151.aathreadviewer.data.source.file.BoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.HttpSource
import io.github.tenth151151.aathreadviewer.di.AatvDispatchers
import io.github.tenth151151.aathreadviewer.di.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStreamReader
import javax.inject.Inject

/**
 * 板を足す前に URL をそろえ、`SETTING.TXT` を取って解析し、取れて解析できたときだけ保存する。取れなかったときも板は足す。
 * 取得、解析、保存はブロッキングの処理なので、[addBoard] の全体を [dispatcher] で動かす。
 * [renameBoard] と [deleteBoard] は、自分ではブロッキングの処理をせず、板の保存 (Room) と板のファイルの保存 (`FileBoardFileStore`) が、それぞれ自分で切り替える。そのため、[dispatcher] では動かさない。
 */
class DefaultBoardRepository
    @Inject
    constructor(
        private val httpSource: HttpSource,
        private val boardStore: BoardStore,
        private val boardFileStore: BoardFileStore,
        private val boardType: BoardType,
        @Dispatcher(AatvDispatchers.IO) private val dispatcher: CoroutineDispatcher,
    ) : BoardRepository {
        override fun observeBoards(): Flow<List<Board>> =
            boardStore.observeAll().catch {
                if (it !is IOException && it !is SQLiteException) throw it
                throw BoardListLoadException(it)
            }

        override suspend fun addBoard(input: String): AddBoardResult = withContext(dispatcher) { add(input) }

        private suspend fun add(input: String): AddBoardResult {
            val board =
                when (val parsed = BoardUrl.parseForAdding(input)) {
                    BoardUrlResult.NotHttps -> return AddBoardResult.NotHttps
                    BoardUrlResult.Unreadable -> return AddBoardResult.Unreadable
                    is BoardUrlResult.Valid -> parsed.board
                }
            // データベースの失敗 (ディスクの空きがないときなど) は、足せなかった理由として、保存できなかったにまとめる。
            // 一覧を読む所は、`observeBoards()` が `BoardListLoadException` に直すのと同じ `IOException` と `SQLiteException` を、読めなかったものとして扱う。
            val alreadyAdded =
                try {
                    boardStore.observeAll().first().any { it.url == board.value }
                } catch (_: SQLiteException) {
                    return AddBoardResult.SaveFailed
                } catch (_: IOException) {
                    return AddBoardResult.SaveFailed
                }
            if (alreadyAdded) return AddBoardResult.AlreadyAdded
            // 取得の失敗 (上限超えと 2xx 以外を含む) は、板を足さない理由にしない。runCatching は CancellationException も捕まえるので、IOException だけを捕まえる。
            val bytes =
                try {
                    httpSource.read(board.settingUrl, MAX_SETTING_BYTES, null) { it.readBytes() }
                } catch (_: IOException) {
                    null
                }
            val setting = bytes?.let { SettingParser.parse(InputStreamReader(ByteArrayInputStream(it), boardType.charset)) }
            if (bytes != null && setting != null) {
                try {
                    boardFileStore.saveSetting(board.directoryName, bytes)
                } catch (_: IOException) {
                    return AddBoardResult.SaveFailed
                }
            }
            // 一覧を読んだあとに同じ URL の板が足されていたときは、足さなかったことが戻り値で分かる。
            return try {
                val inserted = boardStore.insert(Board(board.value, setting?.boardTitle ?: board.lastDirectoryName, boardType))
                if (inserted) AddBoardResult.Added else AddBoardResult.AlreadyAdded
            } catch (_: SQLiteException) {
                AddBoardResult.SaveFailed
            }
        }

        override suspend fun renameBoard(
            url: String,
            displayName: String,
        ): RenameBoardResult {
            // 入力欄は 1 行だが、貼り付けた改行が入力欄で取り除かれるかは確かめていないので、ここで空白に置き換える。
            val name = displayName.replace(NEWLINE, " ").trim()
            if (name.isEmpty()) return RenameBoardResult.EmptyName
            return try {
                boardStore.rename(url, name)
                RenameBoardResult.Renamed
            } catch (_: SQLiteException) {
                RenameBoardResult.SaveFailed
            }
        }

        override suspend fun deleteBoard(
            url: String,
            deleteData: Boolean,
        ): DeleteBoardResult {
            // ディレクトリの名前は、一覧から消す前に決める。読めないときは、どちらも消さない。
            val directoryName =
                if (deleteData) {
                    (BoardUrl.parse(url) as? BoardUrlResult.Valid)?.board?.directoryName ?: return DeleteBoardResult.Failed
                } else {
                    null
                }
            try {
                boardStore.delete(url, deleteReadingPositions = deleteData)
            } catch (_: SQLiteException) {
                return DeleteBoardResult.Failed
            }
            if (directoryName == null) return DeleteBoardResult.Deleted
            return try {
                boardFileStore.deleteBoardDirectory(directoryName)
                DeleteBoardResult.Deleted
            } catch (_: IOException) {
                DeleteBoardResult.DataNotDeleted
            }
        }

        private companion object {
            // SETTING.TXT として十分に大きく、巨大な応答でメモリを使い切らない値として、1 MiB を上限にする。
            const val MAX_SETTING_BYTES = 1024 * 1024
            val NEWLINE = Regex("\r\n|\r|\n")
        }
    }
