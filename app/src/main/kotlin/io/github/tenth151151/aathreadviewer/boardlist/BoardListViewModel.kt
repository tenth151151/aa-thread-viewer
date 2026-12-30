package io.github.tenth151151.aathreadviewer.boardlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteException
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.AddBoardResult
import io.github.tenth151151.aathreadviewer.data.BoardRepository
import io.github.tenth151151.aathreadviewer.data.DeleteBoardResult
import io.github.tenth151151.aathreadviewer.data.RenameBoardResult
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.recoverUnknownError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class BoardListViewModel
    @Inject
    constructor(
        private val repository: BoardRepository,
        private val savedStateHandle: SavedStateHandle,
        private val errorLog: UnknownErrorLog,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(restoreUiState())
        val uiState: StateFlow<BoardListUiState> = _uiState.asStateFlow()

        init {
            collectBoards()
        }

        /**
         * 読めなかった板の一覧を、読み込み中にしてから集め直す。読めなかった状態のときだけ受ける。
         * 読み込み中にするのを先にするので、続けて呼んでも、集める処理は 1 つだけになる。
         */
        fun retry() {
            if (_uiState.value.boards !is BoardListState.LoadFailed) return
            _uiState.update { it.copy(boards = BoardListState.Loading) }
            collectBoards()
        }

        private fun collectBoards() {
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "板の一覧の読み込み",
                    onUnknownError = { showBoards(BoardListState.LoadFailed(BoardListFailure.Unknown)) },
                ) {
                    repository
                        .observeBoards()
                        // 読めなかった原因として決めた型だけを捕まえ、ほかは投げる。投げた例外は、外側で受けて不明な問題にする。
                        // catch 演算子は下流の例外を受けないので、外側は集める処理の全体を囲む。
                        .catch { cause ->
                            if (cause !is IOException && cause !is SQLiteException) throw cause
                            showBoards(BoardListState.LoadFailed(BoardListFailure.Unreadable))
                        }.collect { showBoards(BoardListState.Loaded(it)) }
                }
            }
        }

        private fun showBoards(boards: BoardListState) {
            _uiState.update { it.copy(boards = boards) }
        }

        fun openAddDialog() {
            // ダイアログを 1 つ開いているときは、状態や理由を捨てないよう、何もしない。
            if (isAnyDialogOpen()) return
            savedStateHandle[ADD_DIALOG_OPEN_KEY] = true
            _uiState.update { it.copy(addDialog = AddBoardDialogState()) }
        }

        fun closeAddDialog() {
            // 足している途中は閉じない。結果を受けたときに、閉じたダイアログが開き直るのを避ける。
            if (_uiState.value.addDialog?.isAdding == true) return
            savedStateHandle[ADD_DIALOG_OPEN_KEY] = false
            _uiState.update { it.copy(addDialog = null) }
        }

        fun addBoard(input: String) {
            // ダイアログを開いていないときと、足している途中は、操作を受けない。
            if (_uiState.value.addDialog?.isAdding != false) return
            _uiState.update { it.copy(addDialog = AddBoardDialogState(isAdding = true)) }
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "板の追加",
                    onUnknownError = {
                        _uiState.update {
                            it.copy(addDialog = it.addDialog?.copy(isAdding = false, failure = AddBoardFailure.Unknown))
                        }
                    },
                ) {
                    val failure =
                        when (repository.addBoard(input)) {
                            AddBoardResult.Added -> null
                            AddBoardResult.AlreadyAdded -> AddBoardFailure.AlreadyAdded
                            AddBoardResult.NotHttps -> AddBoardFailure.NotHttps
                            AddBoardResult.Unreadable -> AddBoardFailure.Unreadable
                            AddBoardResult.SaveFailed -> AddBoardFailure.SaveFailed
                        }
                    if (failure == null) savedStateHandle[ADD_DIALOG_OPEN_KEY] = false
                    _uiState.update {
                        it.copy(addDialog = failure?.let { reason -> AddBoardDialogState(failure = reason) })
                    }
                }
            }
        }

        fun openRenameDialog(
            url: String,
            displayName: String,
        ) {
            if (isAnyDialogOpen() || isMissingBoard(url)) return
            saveBoardDialog(RENAME_KIND, url, displayName)
            _uiState.update { it.copy(renameDialog = RenameBoardDialogState(url, displayName)) }
        }

        fun closeRenameDialog() {
            // ダイアログを開いていないときと、変えている途中は、閉じない。結果を受けたときに、閉じたダイアログが開き直るのを避ける。
            if (_uiState.value.renameDialog?.isRenaming != false) return
            clearBoardDialog()
            _uiState.update { it.copy(renameDialog = null) }
        }

        fun renameBoard(displayName: String) {
            // ダイアログを開いていないときと、変えている途中は、操作を受けない。
            val dialog = _uiState.value.renameDialog ?: return
            if (dialog.isRenaming) return
            _uiState.update { it.copy(renameDialog = dialog.copy(isRenaming = true, failure = null)) }
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "板の表示名の変更",
                    onUnknownError = {
                        _uiState.update {
                            it.copy(renameDialog = it.renameDialog?.copy(isRenaming = false, failure = RenameBoardFailure.Unknown))
                        }
                    },
                ) {
                    val failure =
                        when (repository.renameBoard(dialog.url, displayName)) {
                            RenameBoardResult.Renamed -> null
                            RenameBoardResult.EmptyName -> RenameBoardFailure.EmptyName
                            RenameBoardResult.SaveFailed -> RenameBoardFailure.SaveFailed
                        }
                    if (failure == null) clearBoardDialog()
                    _uiState.update {
                        it.copy(renameDialog = failure?.let { reason -> dialog.copy(isRenaming = false, failure = reason) })
                    }
                }
            }
        }

        fun openDeleteDialog(
            url: String,
            displayName: String,
        ) {
            if (isAnyDialogOpen() || isMissingBoard(url)) return
            saveBoardDialog(DELETE_KIND, url, displayName)
            _uiState.update { it.copy(deleteDialog = DeleteBoardDialogState(url, displayName)) }
        }

        fun closeDeleteDialog() {
            // ダイアログを開いていないときと、消している途中は、閉じない。結果を受けたときに、閉じたダイアログが開き直るのを避ける。
            if (_uiState.value.deleteDialog?.isDeleting != false) return
            clearBoardDialog()
            _uiState.update { it.copy(deleteDialog = null) }
        }

        fun deleteBoard(deleteData: Boolean) {
            // ダイアログを開いていないときと、消している途中と、板がもう消えていて知らせて閉じるだけの状態は、操作を受けない。
            val dialog = _uiState.value.deleteDialog ?: return
            if (dialog.isDeleting || dialog.failure == DeleteBoardFailure.DataNotDeleted) return
            _uiState.update { it.copy(deleteDialog = dialog.copy(isDeleting = true, failure = null)) }
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "板の削除",
                    onUnknownError = {
                        // 行を消したあとの例外でも、作り直されたあとに、もうない板の確認を開き直さない。ダイアログは開いたままにして、もう一度消せる。
                        clearBoardDialog()
                        _uiState.update {
                            it.copy(deleteDialog = it.deleteDialog?.copy(isDeleting = false, failure = DeleteBoardFailure.Unknown))
                        }
                    },
                ) {
                    val failure =
                        when (repository.deleteBoard(dialog.url, deleteData)) {
                            DeleteBoardResult.Deleted -> null
                            DeleteBoardResult.DataNotDeleted -> DeleteBoardFailure.DataNotDeleted
                            DeleteBoardResult.Failed -> DeleteBoardFailure.Failed
                        }
                    // 板がもう消えているときは、作り直されたあとに、消した板の確認を開き直さない。
                    if (failure != DeleteBoardFailure.Failed) clearBoardDialog()
                    _uiState.update {
                        it.copy(deleteDialog = failure?.let { reason -> dialog.copy(isDeleting = false, failure = reason) })
                    }
                }
            }
        }

        private fun isAnyDialogOpen(): Boolean {
            val state = _uiState.value
            return state.addDialog != null || state.renameDialog != null || state.deleteDialog != null
        }

        // 読めた一覧にない板は、操作の対象がないので、ダイアログを開かない。
        // 読み込み中と読めなかったときは、対象がないとは分からないので、開く。
        private fun isMissingBoard(url: String): Boolean {
            val boards = _uiState.value.boards
            return boards is BoardListState.Loaded && boards.boards.none { it.url == url }
        }

        private fun saveBoardDialog(
            kind: String,
            url: String,
            displayName: String,
        ) {
            savedStateHandle[BOARD_DIALOG_KIND_KEY] = kind
            savedStateHandle[BOARD_DIALOG_URL_KEY] = url
            savedStateHandle[BOARD_DIALOG_NAME_KEY] = displayName
        }

        private fun clearBoardDialog() {
            savedStateHandle.remove<String>(BOARD_DIALOG_KIND_KEY)
            savedStateHandle.remove<String>(BOARD_DIALOG_URL_KEY)
            savedStateHandle.remove<String>(BOARD_DIALOG_NAME_KEY)
        }

        // 作り直されたあとは、開いていたダイアログを、途中でも理由もない状態で開く。
        private fun restoreUiState(): BoardListUiState {
            val url = savedStateHandle.get<String>(BOARD_DIALOG_URL_KEY)
            val name = savedStateHandle.get<String>(BOARD_DIALOG_NAME_KEY)
            val kind = savedStateHandle.get<String>(BOARD_DIALOG_KIND_KEY)
            val hasTarget = url != null && name != null
            return BoardListUiState(
                addDialog = if (savedStateHandle.get<Boolean>(ADD_DIALOG_OPEN_KEY) == true) AddBoardDialogState() else null,
                renameDialog = if (hasTarget && kind == RENAME_KIND) RenameBoardDialogState(url, name) else null,
                deleteDialog = if (hasTarget && kind == DELETE_KIND) DeleteBoardDialogState(url, name) else null,
            )
        }

        companion object {
            const val ADD_DIALOG_OPEN_KEY = "addDialogOpen"
            const val BOARD_DIALOG_KIND_KEY = "boardDialogKind"
            const val BOARD_DIALOG_URL_KEY = "boardDialogUrl"
            const val BOARD_DIALOG_NAME_KEY = "boardDialogName"
            private const val RENAME_KIND = "rename"
            private const val DELETE_KIND = "delete"
        }
    }
