package io.github.tenth151151.aathreadviewer.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.LoadedThread
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.ReadingPositionResult
import io.github.tenth151151.aathreadviewer.data.ThreadLoadException
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.data.ThreadRepository
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.recoverUnknownError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ThreadViewModel.Factory::class)
class ThreadViewModel
    @AssistedInject
    constructor(
        @Assisted private val source: ThreadSource,
        private val repository: ThreadRepository,
        private val positionRepository: ReadingPositionRepository,
        private val errorLog: UnknownErrorLog,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow<ThreadUiState>(ThreadUiState.Loading)

        // 最初の読み込みを始めたか。
        private var loadStarted = false

        /**
         * 画面の状態。この ViewModel を作ってから初めて集め始めたときに、最初の読み込みを始める。
         * 読み込みは 1 回だけで、失敗しても、集め直したときにやり直さない。読み込みと更新は、集める側がいなくなっても止めない。
         * 集める側がいないと (いなくなって 5 秒 (`WhileSubscribed(5_000)`) を超えると)、`value` が中の状態に追い付かないことがある。
         */
        val uiState: StateFlow<ThreadUiState> =
            _uiState
                .onStart { startInitialLoad() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThreadUiState.Loading)

        // 記録を読めなかった画面では false にし、前の記録があれば上書きしないように、この ViewModel が生きている間は保存しない。
        // 作り直された ViewModel は記録を読み直すので、SavedStateHandle には残さない。
        private var savable = true

        // 読んだところ。今のレスの数を超えない。
        private var readUpTo = 0

        // 画面から受けた今の位置。受ける前と、端末の dat では null。dat のレス数は持たない (保存するときに入れる)。
        private var position: ReadingPosition? = null

        // 最後に保存した記録 (開いたときは、読んだ記録)。同じ記録を書き直さないために持つ。
        private var savedPosition: ReadingPosition? = null

        /** 更新の操作を受けられる読む元か。読む元は途中で変わらないので、UI state には入れない。 */
        val canUpdate: Boolean = source is ThreadSource.BoardThread

        // 最初の読み込みを始める。2 回目からは何もしない。
        // 集める側がいなくなっても取り消されないように、集めるコルーチンの子ではなく、`viewModelScope` で起こす。
        private fun startInitialLoad() {
            if (loadStarted) return
            loadStarted = true
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "スレッドの読み込み",
                    onUnknownError = { _uiState.value = ThreadUiState.Error(ThreadLoadFailure.Unknown) },
                ) {
                    _uiState.value =
                        loadSource(source).fold(
                            onSuccess = { openedState(it) },
                            onFailure = { ThreadUiState.Error(failureOf(it)) },
                        )
                }
            }
        }

        // 開いたときの状態を作る。板のスレッドは、記録も読み終えてから返す。
        // 記録の読み込みで想定していない例外が出ても、読めたレスは出し、知らせる。記録を読めなかったときと同じく、先頭から出して、保存しない。
        private suspend fun openedState(loaded: LoadedThread): ThreadUiState.Success {
            val success = ThreadUiState.Success(heading = headingOf(loaded), posts = loaded.thread.posts, saveFailed = loaded.saveFailed)
            val boardThread = source as? ThreadSource.BoardThread ?: return success
            val result =
                errorLog.recoverUnknownError("スレッドの読んだ位置の読み込み", onUnknownError = { null }) {
                    positionRepository.load(boardThread.boardUrl, boardThread.threadKey)
                }
            if (result == null) {
                savable = false
                return success.copy(unknownError = true)
            }
            savable = result != ReadingPositionResult.Unreadable
            val position = (result as? ReadingPositionResult.Found)?.position ?: return success
            val postCount = success.posts.size
            savedPosition = position
            readUpTo = position.readUpTo.coerceAtMost(postCount)
            return success.copy(
                initialPosition = position.lastViewed.coerceAtMost(postCount),
                unreadFrom = unreadFrom(readUpTo, postCount),
            )
        }

        private suspend fun loadSource(source: ThreadSource): Result<LoadedThread> =
            when (source) {
                is ThreadSource.LocalDat -> repository.loadThread(source.uri)
                is ThreadSource.BoardThread -> repository.loadBoardThread(source.boardUrl, source.threadKey)
            }

        /**
         * 板のスレッドを更新する。端末の dat と、最初の読み込みの途中と、更新の途中は、何もしない。
         * 始めるときに、前の知らせと、保存できなかったことと、読んだ位置を読めなかった知らせを消す。
         * 更新の途中であることは、コルーチンを始める前に反映する。続けて呼ばれたときに、2 回目を断るため。
         * 終わったときの状態は、そのときの状態から作る (途中で知らせを消されても、更新の途中の印を保つため)。
         */
        fun update() {
            val boardThread = source as? ThreadSource.BoardThread ?: return
            val current = _uiState.value
            if (!current.isReadyForUpdate) return
            val started =
                when (current) {
                    // 読み込みの途中は、上で断っている。
                    ThreadUiState.Loading -> {
                        return
                    }

                    is ThreadUiState.Success -> {
                        current.copy(
                            isUpdating = true,
                            updateNotice = null,
                            saveFailed = false,
                            unknownError = false,
                        )
                    }

                    is ThreadUiState.Error -> {
                        current.copy(isUpdating = true)
                    }
                }
            _uiState.value = started
            viewModelScope.launch {
                errorLog.recoverUnknownError("スレッドの更新", onUnknownError = { showUnknownUpdateFailure() }) {
                    val result = repository.updateBoardThread(boardThread.boardUrl, boardThread.threadKey)
                    // 読めなかった画面では記録を読むので中断する。その間も更新の途中のままなので、ほかの操作で状態は変わらない。
                    _uiState.value = updated(_uiState.value, result)
                }
            }
        }

        // 途中で知らせが消されていても壊さないよう、今の状態から作る。
        private fun showUnknownUpdateFailure() {
            _uiState.update {
                when (it) {
                    ThreadUiState.Loading -> {
                        it
                    }

                    is ThreadUiState.Success -> {
                        it.copy(isUpdating = false, updateNotice = UpdateNotice.Failed(ThreadLoadFailure.Unknown))
                    }

                    is ThreadUiState.Error -> {
                        ThreadUiState.Error(ThreadLoadFailure.Unknown)
                    }
                }
            }
        }

        private suspend fun updated(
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
                            // 線の場所は、更新が成功したこのときに決め直す。
                            readUpTo = readUpTo.coerceAtMost(it.thread.posts.size)
                            ThreadUiState.Success(
                                heading = headingOf(it),
                                posts = it.thread.posts,
                                saveFailed = it.saveFailed,
                                updateNotice = if (added > 0) UpdateNotice.NewPosts(added) else UpdateNotice.NoNewPosts,
                                initialPosition = current.initialPosition,
                                unreadFrom = unreadFrom(readUpTo, it.thread.posts.size),
                            )
                        },
                        onFailure = { current.copy(isUpdating = false, updateNotice = UpdateNotice.Failed(failureOf(it))) },
                    )
                }

                is ThreadUiState.Error -> {
                    result.fold(
                        onSuccess = { openedState(it) },
                        onFailure = { ThreadUiState.Error(failureOf(it)) },
                    )
                }
            }

        // 結果の失敗が Repository の約束の型でないときは、そのまま投げ、処理の入口で受ける (取り消しは投げ直され、ほかは不明な問題になる)。
        private fun failureOf(error: Throwable): ThreadLoadFailure = (error as? ThreadLoadException)?.failure ?: throw error

        /** 更新の知らせを出し終えたことを受け、知らせを消す。受ける条件は [saveFailedShown] と同じ。 */
        fun updateNoticeShown() {
            val current = _uiState.value
            if (current is ThreadUiState.Success) {
                _uiState.value = current.copy(updateNotice = null)
            }
        }

        /** 読んだ位置を読めなかった知らせを出し終えたことを受け、知らせを消す。受ける条件は [saveFailedShown] と同じ。 */
        fun unknownErrorShown() {
            val current = _uiState.value
            if (current is ThreadUiState.Success) {
                _uiState.value = current.copy(unknownError = false)
            }
        }

        /** 保存できなかった知らせを出し終えたことを受け、保存できなかったことを消す。 */
        fun saveFailedShown() {
            val current = _uiState.value
            if (current is ThreadUiState.Success) {
                _uiState.value = current.copy(saveFailed = false)
            }
        }

        /**
         * 画面に出ている位置 [shown] を受ける。[ReadingPosition.readUpTo] は今の画面で下端まで出たレスの番号で、読んだところは小さくしない。
         * 板のスレッドを出していないときは、何もしない。保存はしない ([savePosition] で保存する)。
         */
        fun positionShown(shown: ReadingPosition) {
            if (source !is ThreadSource.BoardThread || _uiState.value !is ThreadUiState.Success) return
            readUpTo = maxOf(readUpTo, shown.readUpTo)
            position = ReadingPosition(lastViewed = shown.lastViewed, readUpTo = readUpTo)
        }

        /**
         * 最後に受けた位置を、今の dat のレス数と一緒に保存する。位置を受けていないときと、前に保存した記録と位置もレス数も同じときは、何もしない。
         */
        fun savePosition() {
            val boardThread = source as? ThreadSource.BoardThread ?: return
            val shown = position?.takeIf { savable } ?: return
            val success = _uiState.value as? ThreadUiState.Success ?: return
            // 更新でレスが増えたあとは、新しい位置を受けていなくても、新しいレス数にする。
            val current = shown.copy(datPostCount = success.posts.size)
            if (current == savedPosition) return
            savedPosition = current
            positionRepository.save(boardThread.boardUrl, boardThread.threadKey, current)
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
