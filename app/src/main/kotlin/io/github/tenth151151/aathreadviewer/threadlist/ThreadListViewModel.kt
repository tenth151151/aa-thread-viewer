package io.github.tenth151151.aathreadviewer.threadlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tenth151151.aathreadviewer.data.ReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import io.github.tenth151151.aathreadviewer.data.ThreadListRepository
import io.github.tenth151151.aathreadviewer.data.ThreadListResult
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel(assistedFactory = ThreadListViewModel.Factory::class)
class ThreadListViewModel
    @AssistedInject
    constructor(
        @Assisted private val boardUrl: String,
        private val repository: ThreadListRepository,
        private val positionRepository: ReadingPositionRepository,
    ) : ViewModel() {
        // 読み込みと取り直しの結果を持つ、中の状態。保存済みのキーと板の記録は入れない。
        private val _uiState = MutableStateFlow<ThreadListUiState>(ThreadListUiState.Loading)

        private val savedKeys = repository.savedThreadKeys(boardUrl)

        // 最後に読めた一覧のキー。一覧を中の状態に書くのと同時に書く。一覧がまだないときは null。
        private var listKeys: Set<String>? = null

        // 今の過去ログを作る前に見えていた、保存済みのキーの集合。作る間に増えた dat は含まないことがあるが、減らすことはない。
        private var pastLogsBasis: Set<String>? = null

        // 一覧を中の状態に書くたびに増やす。過去ログの集め直しの結果が古いかどうかの判定と、集め直しの要るかどうかの見直しに使う。
        private val listGeneration = MutableStateFlow(0)

        /**
         * 中の状態に、保存済みのスレッドのキーと、板の記録を足したもの。どちらも [ThreadListUiState.Loaded] のときだけ入る。
         * どちらかが届くまでは、[ThreadListUiState.Loading] のままにする。記録が変わっても、過去ログは集め直さない。
         * 集めている間は、保存済みのキーが変わるか一覧が書き換わるたびに、過去ログを集め直すかを見直す ([refreshPastLogs])。
         */
        val uiState: StateFlow<ThreadListUiState> =
            flow {
                coroutineScope {
                    val saved = MutableStateFlow<Set<String>?>(null)
                    launch { savedKeys.collect { saved.value = it } }
                    launch {
                        combine(saved.filterNotNull(), listGeneration) { keys, _ -> keys }.collectLatest { refreshPastLogs(it) }
                    }
                    combine(
                        _uiState,
                        saved.filterNotNull(),
                        positionRepository.observeByBoard(boardUrl),
                    ) { state, savedThreadKeys, positions ->
                        if (state is ThreadListUiState.Loaded) {
                            state.copy(savedThreadKeys = savedThreadKeys, readingPositions = positions)
                        } else {
                            state
                        }
                    }.collect { emit(it) }
                }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThreadListUiState.Loading)

        init {
            viewModelScope.launch {
                // 過去ログが分かるまでは、結果を公開しない (読み込み中のままにする)。
                when (val result = repository.load(boardUrl)) {
                    is ThreadListResult.Loaded -> publishLoaded(result)
                    is ThreadListResult.Failed -> publishFailed(result.failure)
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
                                loadFailure = null,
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
                // 過去ログを読み直す間も、取り直しの途中のまま、前の一覧と過去ログを出す。一覧と過去ログは、分かってから一緒に切り替える。
                when (val result = repository.refresh(boardUrl)) {
                    is ThreadListResult.Loaded -> {
                        publishLoaded(result)
                    }

                    is ThreadListResult.Failed -> {
                        if (next is ThreadListUiState.Loaded) {
                            // 取り直しの途中に集め直した過去ログを残すため、始める前の値ではなく、今の値に重ねる。
                            _uiState.update {
                                if (it is ThreadListUiState.Loaded) it.copy(isRefreshing = false, refreshFailure = result.failure) else it
                            }
                        } else {
                            publishFailed(result.failure)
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

        /** 最初の取得の失敗の知らせを出し終えたことを受け、その理由を消す。受ける条件は [refreshFailureShown] と同じ。 */
        fun loadFailureShown() {
            val current = _uiState.value
            if (current is ThreadListUiState.Loaded) {
                _uiState.value = current.copy(loadFailure = null)
            }
        }

        /** 保存できなかった知らせを出し終えたことを受け、保存できなかったことを消す。受ける条件は [refreshFailureShown] と同じ。 */
        fun saveFailedShown() {
            val current = _uiState.value
            if (current is ThreadListUiState.Loaded) {
                _uiState.value = current.copy(saveFailed = false)
            }
        }

        // 取れた一覧 [result] と、その一覧にない保存済みの dat (過去ログ) を、分かってから 1 回で中の状態に書く。
        private suspend fun publishLoaded(result: ThreadListResult.Loaded) {
            val keys = result.threads.mapTo(mutableSetOf()) { it.key }
            val basis = savedKeys.first()
            val pastLogs = pastLogItems(keys)
            listKeys = keys
            pastLogsBasis = basis
            _uiState.value = ThreadListUiState.Loaded(threads = result.threads, pastLogs = pastLogs, saveFailed = result.saveFailed)
            listGeneration.update { it + 1 }
        }

        // 一覧を取れなかったとき、過去ログがあれば、過去ログだけの一覧と最初の失敗の理由にする。なければ、失敗だけにする。
        private suspend fun publishFailed(failure: ThreadListFailure) {
            val basis = savedKeys.first()
            val pastLogs = pastLogItems(emptySet())
            if (pastLogs.isEmpty()) {
                listKeys = null
                _uiState.value = ThreadListUiState.LoadFailed(failure)
            } else {
                listKeys = emptySet()
                pastLogsBasis = basis
                _uiState.value = ThreadListUiState.Loaded(emptyList(), pastLogs = pastLogs, loadFailure = failure)
            }
            listGeneration.update { it + 1 }
        }

        // 保存済みのキー [saved] が、今の過去ログを作ったときから、過去ログになるキーを変えていれば、今の一覧のキーで過去ログを集め直す。
        // 結果は、今の値の過去ログだけに重ねる (取り直しの途中も、知らせも、そのまま残す)。集めている間に一覧が書き換わっていたら、捨てる。書き換えたあとの見直しが、集め直す。
        private suspend fun refreshPastLogs(saved: Set<String>) {
            val keys = listKeys ?: return
            if (_uiState.value !is ThreadListUiState.Loaded) return
            val basis = pastLogsBasis
            if (basis != null && saved - keys == basis - keys) return
            val generation = listGeneration.value
            val pastLogs = pastLogItems(keys)
            if (listGeneration.value != generation) return
            pastLogsBasis = saved
            _uiState.update { if (it is ThreadListUiState.Loaded) it.copy(pastLogs = pastLogs) else it }
        }

        private suspend fun pastLogItems(currentKeys: Set<String>): List<PastLogItem> =
            repository.pastLogs(boardUrl, currentKeys).map { PastLogItem(it.key, it.title ?: "${it.key}.dat") }

        /** 板の URL [boardUrl] (`Board.url`) を渡して、ViewModel を作る。 */
        @AssistedFactory
        interface Factory {
            fun create(boardUrl: String): ThreadListViewModel
        }
    }
