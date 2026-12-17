package io.github.tenth151151.aathreadviewer.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.LoadedThread
import io.github.tenth151151.aathreadviewer.data.ThreadLoadException
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.data.ThreadRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ThreadViewModel.Factory::class)
class ThreadViewModel
    @AssistedInject
    constructor(
        @Assisted private val source: ThreadSource,
        private val repository: ThreadRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow<ThreadUiState>(ThreadUiState.Loading)
        val uiState: StateFlow<ThreadUiState> = _uiState.asStateFlow()

        /** 更新の操作を受けられる読む元か。読む元は途中で変わらないので、UI state には入れない。 */
        val canUpdate: Boolean = source is ThreadSource.BoardThread

        init {
            viewModelScope.launch {
                _uiState.value =
                    loadSource(source).fold(
                        onSuccess = {
                            ThreadUiState.Success(
                                heading = headingOf(it),
                                posts = it.thread.posts,
                                saveFailed = it.saveFailed,
                            )
                        },
                        onFailure = { ThreadUiState.Error((it as? ThreadLoadException)?.failure ?: ThreadLoadFailure.CannotOpen) },
                    )
            }
        }

        private suspend fun loadSource(source: ThreadSource): Result<LoadedThread> =
            when (source) {
                is ThreadSource.LocalDat -> repository.loadThread(source.uri)
                is ThreadSource.BoardThread -> repository.loadBoardThread(source.boardUrl, source.threadKey)
            }

        /**
         * 板のスレッドを更新する。端末の dat と、最初の読み込みの途中と、更新の途中は、何もしない。
         * 始めるときに、前の知らせと保存できなかったことを消す。
         * 更新の途中であることは、コルーチンを始める前に反映する。続けて呼ばれたときに、2 回目を断るため。
         * 終わったときの状態は、そのときの状態から作る (途中で知らせを消されても、更新の途中の印を保つため)。
         */
        fun update() {
            val boardThread = source as? ThreadSource.BoardThread ?: return
            val started =
                when (val current = _uiState.value) {
                    ThreadUiState.Loading -> {
                        return
                    }

                    is ThreadUiState.Success -> {
                        if (current.isUpdating) {
                            return
                        } else {
                            current.copy(
                                isUpdating = true,
                                updateNotice = null,
                                saveFailed = false,
                            )
                        }
                    }

                    is ThreadUiState.Error -> {
                        if (current.isUpdating) return else current.copy(isUpdating = true)
                    }
                }
            _uiState.value = started
            viewModelScope.launch {
                val result = repository.updateBoardThread(boardThread.boardUrl, boardThread.threadKey)
                _uiState.update { current -> updated(current, result) }
            }
        }

        private fun updated(
            current: ThreadUiState,
            result: Result<LoadedThread>,
        ): ThreadUiState =
            when (current) {
                ThreadUiState.Loading -> {
                    current
                }

                is ThreadUiState.Success -> {
                    result.fold(
                        onSuccess = {
                            val added = it.thread.posts.size - current.posts.size
                            ThreadUiState.Success(
                                heading = headingOf(it),
                                posts = it.thread.posts,
                                saveFailed = it.saveFailed,
                                updateNotice = if (added > 0) UpdateNotice.NewPosts(added) else UpdateNotice.NoNewPosts,
                            )
                        },
                        onFailure = { current.copy(isUpdating = false, updateNotice = UpdateNotice.Failed(failureOf(it))) },
                    )
                }

                is ThreadUiState.Error -> {
                    result.fold(
                        onSuccess = { ThreadUiState.Success(heading = headingOf(it), posts = it.thread.posts, saveFailed = it.saveFailed) },
                        onFailure = { ThreadUiState.Error(failureOf(it)) },
                    )
                }
            }

        // 更新で原因が分からない失敗は、取れなかった理由にする。
        private fun failureOf(error: Throwable): ThreadLoadFailure =
            (error as? ThreadLoadException)?.failure ?: ThreadLoadFailure.FetchFailed

        /** 更新の知らせを出し終えたことを受け、知らせを消す。受ける条件は [saveFailedShown] と同じ。 */
        fun updateNoticeShown() {
            val current = _uiState.value
            if (current is ThreadUiState.Success) {
                _uiState.value = current.copy(updateNotice = null)
            }
        }

        /** 保存できなかった知らせを出し終えたことを受け、保存できなかったことを消す。 */
        fun saveFailedShown() {
            val current = _uiState.value
            if (current is ThreadUiState.Success) {
                _uiState.value = current.copy(saveFailed = false)
            }
        }

        // タイトルを優先し、なければファイル名を見出しにする。
        private fun headingOf(loaded: LoadedThread): ThreadHeading {
            val title = loaded.thread.title
            val fileName = loaded.fileName
            return when {
                title != null -> ThreadHeading.Title(title)
                !fileName.isNullOrBlank() -> ThreadHeading.FileName(fileName)
                else -> ThreadHeading.None
            }
        }

        /** 読む元 [source] を渡して、ViewModel を作る。 */
        @AssistedFactory
        interface Factory {
            fun create(source: ThreadSource): ThreadViewModel
        }
    }
