package io.github.tenth151151.aathreadviewer.threadlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.ThreadListRepository
import io.github.tenth151151.aathreadviewer.data.ThreadListResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ThreadListViewModel.Factory::class)
class ThreadListViewModel
    @AssistedInject
    constructor(
        @Assisted private val boardUrl: String,
        private val repository: ThreadListRepository,
    ) : ViewModel() {
        // 読み込みと取り直しの結果を持つ、中の状態。保存済みのキーは入れない。
        private val _uiState = MutableStateFlow<ThreadListUiState>(ThreadListUiState.Loading)

        /** 中の状態に、保存済みのスレッドのキーを足したもの。キーは [ThreadListUiState.Loaded] のときだけ入る。 */
        val uiState: StateFlow<ThreadListUiState> =
            combine(_uiState, repository.savedThreadKeys(boardUrl)) { state, savedThreadKeys ->
                if (state is ThreadListUiState.Loaded) state.copy(savedThreadKeys = savedThreadKeys) else state
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThreadListUiState.Loading)

        init {
            viewModelScope.launch {
                _uiState.value =
                    when (val result = repository.load(boardUrl)) {
                        is ThreadListResult.Loaded -> ThreadListUiState.Loaded(result.threads, saveFailed = result.saveFailed)
                        is ThreadListResult.Failed -> ThreadListUiState.LoadFailed(result.failure)
                    }
            }
        }

        /**
         * 取り直す。最初の読み込みの途中と、取り直しの途中は、何もしない。
         * 始めるときに、前の保存できなかった知らせと失敗の理由を消す。
         * 取り直しの途中であることは、コルーチンを始める前に中の状態へ反映する。続けて呼ばれたときに、2 回目を断るため。
         */
        fun refresh() {
            val next =
                when (val current = _uiState.value) {
                    ThreadListUiState.Loading -> {
                        return
                    }

                    is ThreadListUiState.Loaded -> {
                        if (current.isRefreshing) {
                            return
                        } else {
                            current.copy(
                                isRefreshing = true,
                                refreshFailure = null,
                                saveFailed = false,
                            )
                        }
                    }

                    is ThreadListUiState.LoadFailed -> {
                        if (current.isRefreshing) return else current.copy(isRefreshing = true)
                    }
                }
            _uiState.value = next
            viewModelScope.launch {
                _uiState.value =
                    when (val result = repository.refresh(boardUrl)) {
                        is ThreadListResult.Loaded -> {
                            ThreadListUiState.Loaded(result.threads, saveFailed = result.saveFailed)
                        }

                        is ThreadListResult.Failed -> {
                            when (next) {
                                is ThreadListUiState.Loaded -> next.copy(isRefreshing = false, refreshFailure = result.failure)
                                else -> ThreadListUiState.LoadFailed(result.failure)
                            }
                        }
                    }
            }
        }

        /**
         * 取り直しの失敗の知らせを出し終えたことを受け、失敗の理由を消す。
         * 一覧を出しているときだけ受ける。
         */
        fun refreshFailureShown() {
            val current = _uiState.value
            if (current is ThreadListUiState.Loaded) {
                _uiState.value = current.copy(refreshFailure = null)
            }
        }

        /** 保存できなかった知らせを出し終えたことを受け、保存できなかったことを消す。受ける条件は [refreshFailureShown] と同じ。 */
        fun saveFailedShown() {
            val current = _uiState.value
            if (current is ThreadListUiState.Loaded) {
                _uiState.value = current.copy(saveFailed = false)
            }
        }

        /** 板の URL [boardUrl] (`Board.url`) を渡して、ViewModel を作る。 */
        @AssistedFactory
        interface Factory {
            fun create(boardUrl: String): ThreadListViewModel
        }
    }
