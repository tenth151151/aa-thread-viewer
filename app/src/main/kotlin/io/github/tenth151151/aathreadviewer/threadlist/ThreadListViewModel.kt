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
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.recoverUnknownError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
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
        private val errorLog: UnknownErrorLog,
    ) : ViewModel() {
        // 読み込みと取り直しの結果を持つ、中の状態。保存済みのキーと板の記録は入れない。
        private val _uiState = MutableStateFlow<ThreadListUiState>(ThreadListUiState.Loading)

        // 板の URL として読めないときの例外を、処理の入口で受けられるように、使うときに求める。
        private val savedKeys by lazy { repository.savedThreadKeys(boardUrl) }

        // 最後に読めた一覧のキー。一覧を中の状態に書くのと同時に書く。一覧がまだないときは null。
        private var listKeys: Set<String>? = null

        // 今の過去ログを作る前に見えていた、保存済みのキーの集合。作る間に増えた dat は含まないことがあるが、減らすことはない。
        private var pastLogsBasis: Set<String>? = null

        // 集める側が最後に読めた、保存済みのキーの集合。一覧を書くときにキーを読めなかったときの代わりにする。
        private var lastReadKeys: Set<String>? = null

        // 過去ログを、想定していない例外で読めなかったまま、まだ読み直せていないか。
        private var pastLogsFailed = false

        // 一覧を中の状態に書くたびに増やす。過去ログの集め直しの結果が古いかどうかの判定と、集め直しの要るかどうかの見直しに使う。
        private val listGeneration = MutableStateFlow(0)

        // 補助の情報を、想定していない例外で読めなかった知らせ。一覧がまだないうちの失敗も、一覧が出たときに出すため、中の状態と分けて持つ。
        private val unknownError = MutableStateFlow(false)

        // 取り直しを始めるたびに増やす。失敗して終わった補助の Flow は、これを待って集め直す。
        private val refreshes = MutableStateFlow(0)

        // 最初の読み込みを始めたか。
        private var loadStarted = false

        /**
         * 中の状態に、保存済みのスレッドのキーと、板の記録と、不明な問題の知らせを足したもの。どれも [ThreadListUiState.Loaded] のときだけ入る。
         * キーと記録が届くまでは、[ThreadListUiState.Loading] のままにする。記録が変わっても、過去ログは集め直さない。
         * 集めている間は、保存済みのキーが変わるか一覧が書き換わるたびに、過去ログを集め直すかを見直す ([refreshPastLogs])。
         * キーか記録で想定していない例外が出たときは、空として扱い ([auxiliary])、空のキーは過去ログの集め直しに使わない。
         * 読み直すのは、取り直したときと、集める側がいなくなって 5 秒 (`WhileSubscribed(5_000)`) を超えたあとに集め始めたときである。
         *
         * 一覧の最初の読み込みは、この ViewModel を作ってから初めて集め始めたときに始める。1 回だけで、失敗しても、集め直したときにやり直さない。
         * 読み込みと取り直しは、集める側がいなくなっても止めない。
         */
        val uiState: StateFlow<ThreadListUiState> =
            channelFlow {
                startInitialLoad()
                // 読めなかった過去ログは、集め始めたときに読み直す。
                if (pastLogsFailed) pastLogsBasis = null
                // 画面の印に使うキー。読めなかったときは空の集合。
                val shownKeys = MutableStateFlow<Set<String>?>(null)
                // 過去ログの集め直しに使うキー。読めたものだけを入れる。
                val readKeys = MutableStateFlow<Set<String>?>(null)
                launch {
                    auxiliary<Set<String>?>("スレッド一覧の保存済みのキーの読み込み", null) { savedKeys }.collect { keys ->
                        if (keys != null) {
                            lastReadKeys = keys
                            readKeys.value = keys
                        }
                        shownKeys.value = keys.orEmpty()
                    }
                }
                launch {
                    combine(readKeys.filterNotNull(), listGeneration) { keys, _ -> keys }.collectLatest { keys ->
                        errorLog.recoverUnknownError(
                            "スレッド一覧の過去ログの集め直し",
                            onUnknownError = {
                                pastLogsFailed = true
                                unknownError.value = true
                            },
                        ) { refreshPastLogs(keys) }
                    }
                }
                combine(
                    _uiState,
                    shownKeys.filterNotNull(),
                    auxiliary("スレッド一覧の板の記録の読み込み", emptyMap()) { positionRepository.observeByBoard(boardUrl) },
                    unknownError,
                ) { state, savedThreadKeys, positions, error ->
                    if (state is ThreadListUiState.Loaded) {
                        state.copy(savedThreadKeys = savedThreadKeys, readingPositions = positions, unknownError = error)
                    } else {
                        state
                    }
                }.collect { send(it) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThreadListUiState.Loading)

        // 最初の読み込みを始める。2 回目からは何もしない。
        // 集める側がいなくなっても取り消されないように、集めるコルーチンの子ではなく、`viewModelScope` で起こす。
        private fun startInitialLoad() {
            if (loadStarted) return
            loadStarted = true
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "スレッド一覧の読み込み",
                    onUnknownError = { _uiState.value = ThreadListUiState.LoadFailed(ThreadListFailure.Unknown) },
                ) {
                    // 過去ログが分かるまでは、結果を公開しない (読み込み中のままにする)。
                    when (val result = repository.load(boardUrl)) {
                        is ThreadListResult.Loaded -> publishLoaded(result)
                        is ThreadListResult.Failed -> publishFailed(result.failure)
                    }
                }
            }
        }

        // 想定していない例外 [error] を残し、知らせの印を付ける。取り消しと Error は、そのまま投げる。
        private fun noticeUnknownError(
            operation: String,
            error: Throwable,
        ) {
            errorLog.recoverUnknownError(operation, onUnknownError = { unknownError.value = true }) { throw error }
        }

        // 補助の Flow [source] を集める。想定していない例外が出たら、残して知らせ、[fallback] を出して、次の取り直しで集め直す。
        // 下流の例外を受けないように、`catch` 演算子で、[source] の側の例外だけを受ける。
        private fun <T> auxiliary(
            operation: String,
            fallback: T,
            source: () -> Flow<T>,
        ): Flow<T> =
            flow {
                do {
                    // 失敗した時点の取り直しの回数。失敗のあとの取り直しだけを待つ。
                    var failedAt: Int? = null
                    emitAll(
                        flow { emitAll(source()) }.catch {
                            noticeUnknownError(operation, it)
                            failedAt = refreshes.value
                            emit(fallback)
                        },
                    )
                    failedAt?.let { seen -> refreshes.first { it != seen } }
                } while (failedAt != null)
            }

        /**
         * 取り直す。最初の読み込みの途中と、取り直しの途中は、何もしない。
         * 始めるときに、前の保存できなかった知らせと不明な問題の知らせと失敗の理由を消し、失敗した補助の情報を読み直す。
         * 取り直しの途中であることは、コルーチンを始める前に中の状態へ反映する。続けて呼ばれたときに、2 回目を断るため。
         */
        fun refresh() {
            val current = _uiState.value
            if (!current.isReadyForRefresh) return
            val next =
                when (current) {
                    // 読み込みの途中は、上で断っている。
                    ThreadListUiState.Loading -> {
                        return
                    }

                    is ThreadListUiState.Loaded -> {
                        current.copy(
                            isRefreshing = true,
                            refreshFailure = null,
                            loadFailure = null,
                            saveFailed = false,
                        )
                    }

                    is ThreadListUiState.LoadFailed -> {
                        current.copy(isRefreshing = true)
                    }
                }
            _uiState.value = next
            // 知らせを消してから集め直す。集め直した失敗を、また知らせるため。
            unknownError.value = false
            refreshes.update { it + 1 }
            viewModelScope.launch {
                errorLog.recoverUnknownError(
                    "スレッド一覧の取り直し",
                    onUnknownError = {
                        showUnknownRefreshFailure()
                        retryFailedPastLogs()
                    },
                ) {
                    // 過去ログを読み直す間も、取り直しの途中のまま、前の一覧と過去ログを出す。一覧と過去ログは、分かってから一緒に切り替える。
                    when (val result = repository.refresh(boardUrl)) {
                        is ThreadListResult.Loaded -> {
                            publishLoaded(result)
                        }

                        is ThreadListResult.Failed -> {
                            if (next is ThreadListUiState.Loaded) {
                                // 取り直しの途中に集め直した過去ログを残すため、始める前の値ではなく、今の値に重ねる。
                                _uiState.update {
                                    if (it is ThreadListUiState.Loaded) {
                                        it.copy(isRefreshing = false, refreshFailure = result.failure)
                                    } else {
                                        it
                                    }
                                }
                            } else {
                                publishFailed(result.failure)
                            }
                            retryFailedPastLogs()
                        }
                    }
                }
            }
        }

        // 一覧を出していればそれを残して知らせ、そうでなければ読めなかった状態にする。
        private fun showUnknownRefreshFailure() {
            _uiState.update {
                if (it is ThreadListUiState.Loaded) {
                    it.copy(isRefreshing = false, refreshFailure = ThreadListFailure.Unknown)
                } else {
                    ThreadListUiState.LoadFailed(ThreadListFailure.Unknown)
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

        /** 不明な問題の知らせを出し終えたことを受け、知らせを消す。受ける条件は [refreshFailureShown] と同じ。 */
        fun unknownErrorShown() {
            if (_uiState.value is ThreadListUiState.Loaded) {
                unknownError.value = false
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
        // 過去ログを想定していない例外で読めなかったときは、前に出していた過去ログから一覧にあるキーを除いたもの (前の過去ログがなければ空) を出して知らせる。
        private suspend fun publishLoaded(result: ThreadListResult.Loaded) {
            val keys = result.threads.mapTo(mutableSetOf()) { it.key }
            var basis: Set<String>? = null
            var pastLogs = emptyList<PastLogItem>()
            var failed = false
            errorLog.recoverUnknownError(PAST_LOGS_OPERATION, onUnknownError = { failed = true }) {
                basis = savedKeys.first()
                pastLogs = pastLogItems(keys)
            }
            listKeys = keys
            // 読めなかったときも、見えていたキーを残し、書いた直後の見直しで同じ失敗を繰り返さない。
            // キーを読めなかったときは、集める側が最後に読めたキーにする。まだ読めていなければ null のままで、キーが届いたときに読み直す。
            pastLogsBasis = basis ?: lastReadKeys
            pastLogsFailed = failed
            if (failed) {
                unknownError.value = true
                // 取り直しの途中に集め直した結果を失わないように、書く時点の中の状態から取る。
                val shown = (_uiState.value as? ThreadListUiState.Loaded)?.pastLogs.orEmpty()
                pastLogs = shown.filter { it.key !in keys }
            }
            _uiState.value = ThreadListUiState.Loaded(threads = result.threads, pastLogs = pastLogs, saveFailed = result.saveFailed)
            listGeneration.update { it + 1 }
        }

        // 一覧を取れなかったとき、過去ログがあれば、過去ログだけの一覧と最初の失敗の理由にする。なければ、失敗だけにする。
        // 過去ログを想定していない例外で読めなかったときも、取れなかった理由を出し、知らせない。
        private suspend fun publishFailed(failure: ThreadListFailure) {
            var basis: Set<String>? = null
            var pastLogs = emptyList<PastLogItem>()
            errorLog.recoverUnknownError(PAST_LOGS_OPERATION, onUnknownError = {}) {
                basis = savedKeys.first()
                pastLogs = pastLogItems(emptySet())
            }
            pastLogsFailed = false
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
            pastLogsFailed = false
            _uiState.update { if (it is ThreadListUiState.Loaded) it.copy(pastLogs = pastLogs) else it }
        }

        // 読み直せていない過去ログがあるときは、取り直しで一覧が書き換わらなくても、集め直す。
        private fun retryFailedPastLogs() {
            if (!pastLogsFailed) return
            pastLogsBasis = null
            listGeneration.update { it + 1 }
        }

        private suspend fun pastLogItems(currentKeys: Set<String>): List<PastLogItem> =
            repository.pastLogs(boardUrl, currentKeys).map { PastLogItem(it.key, it.title ?: "${it.key}.dat") }

        private companion object {
            const val PAST_LOGS_OPERATION = "スレッド一覧の過去ログの読み込み"
        }

        /** 板の URL [boardUrl] (`Board.url`) を渡して、ViewModel を作る。 */
        @AssistedFactory
        interface Factory {
            fun create(boardUrl: String): ThreadListViewModel
        }
    }
