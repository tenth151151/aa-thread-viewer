package io.github.tenth151151.aathreadviewer.boardlist

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.sqlite.SQLiteException
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.AddBoardResult
import io.github.tenth151151.aathreadviewer.data.BoardRepository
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
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                BoardListUiState(
                    // 作り直されたあとは、開いていたダイアログを、足している途中でも理由もない状態で開く。
                    addDialog = if (savedStateHandle.get<Boolean>(ADD_DIALOG_OPEN_KEY) == true) AddBoardDialogState() else null,
                ),
            )
        val uiState: StateFlow<BoardListUiState> = _uiState.asStateFlow()

        init {
            viewModelScope.launch {
                repository
                    .observeBoards()
                    // 読めなかった原因だけを捕まえる。ほかの例外と CancellationException は、そのまま投げる。
                    .catch { cause ->
                        if (cause !is IOException && cause !is SQLiteException) throw cause
                        _uiState.update { it.copy(boards = BoardListState.LoadFailed) }
                    }.collect { boards ->
                        _uiState.update { it.copy(boards = BoardListState.Loaded(boards)) }
                    }
            }
        }

        fun openAddDialog() {
            // 開いているときは、足している途中の状態や理由を捨てないよう、何もしない。
            if (_uiState.value.addDialog != null) return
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

        companion object {
            const val ADD_DIALOG_OPEN_KEY = "addDialogOpen"
        }
    }
