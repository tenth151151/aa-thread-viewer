package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.FakeReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.FakeThreadListRepository
import io.github.tenth151151.aathreadviewer.data.PastLog
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import io.github.tenth151151.aathreadviewer.data.ThreadListResult
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val boardUrl = "https://example.com/test/"
    private val first = listOf(SubjectEntry("1", "first", 1))
    private val second = listOf(SubjectEntry("2", "second", 2), SubjectEntry("1", "first", 5))

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    // ViewModel を作り、uiState を集め続ける。`stateIn` の StateFlow は、集める側がいないと value が変わらないため。
    private fun TestScope.newViewModel(
        repository: FakeThreadListRepository,
        positions: FakeReadingPositionRepository = FakeReadingPositionRepository(),
    ): ThreadListViewModel {
        val viewModel = ThreadListViewModel(boardUrl, repository, positions, FakeUnknownErrorLog())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    // 最初の読み込みを一覧つきで終えた状態の ViewModel を返す。
    private fun TestScope.loadedViewModel(
        repository: FakeThreadListRepository,
        positions: FakeReadingPositionRepository = FakeReadingPositionRepository(),
    ): ThreadListViewModel {
        val viewModel = newViewModel(repository, positions)
        advanceUntilIdle()
        repository.loads
            .single()
            .result
            .complete(ThreadListResult.Loaded(first))
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `集め始めたときに1回だけ、開いたときの読み込みを始め、終わるまでは読み込み中になる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)

            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            assertEquals(listOf(boardUrl), repository.loads.map { it.boardUrl })
            assertEquals(0, repository.refreshes.size)
        }

    @Test
    fun `読み込めたら、一覧を出す`() =
        runViewModelTest {
            val viewModel = loadedViewModel(FakeThreadListRepository())

            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)
        }

    @Test
    fun `空の一覧が読めたら、空の一覧を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(emptyList()))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(emptyList()), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みに失敗したら、出すものがなく、理由を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `保存済みのスレッドのキーがあっても、最初の読み込みに失敗したら、読み込みに失敗した状態のままになる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setSavedThreadKeys(boardUrl, setOf("1700000001"))
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みで取れたが保存できなかったときは、一覧と、保存できなかったことを出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, saveFailed = true), viewModel.uiState.value)
        }

    @Test
    fun `取り直しで取れたが保存できなかったときは、新しい一覧と、保存できなかったことを出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second, saveFailed = true))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(second, saveFailed = true), viewModel.uiState.value)
        }

    @Test
    fun `次の取り直しを始めたら、保存できなかったことを消し、そのあと保存できれば出さない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()

            viewModel.refresh()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true), viewModel.uiState.value)
            advanceUntilIdle()
            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()
            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `保存できなかったことを出していて取り直しに失敗したときは、保存できなかったことを出さず、失敗の理由を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, refreshFailure = ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `読み込めたとき、保存済みのスレッドのキーを一覧と一緒に出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setSavedThreadKeys(boardUrl, setOf("1700000001"))
            val viewModel = loadedViewModel(repository)

            assertEquals(ThreadListUiState.Loaded(first, savedThreadKeys = setOf("1700000001")), viewModel.uiState.value)
        }

    @Test
    fun `渡された板の URL で、保存済みのスレッドのキーを求める`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            loadedViewModel(repository)

            assertEquals(listOf(boardUrl), repository.requestedSavedKeys)
        }

    @Test
    fun `保存済みのスレッドのキーが変わると、出す集合も変わる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setSavedThreadKeys(boardUrl, setOf("1700000001"))
            val viewModel = loadedViewModel(repository)

            repository.setSavedThreadKeys(boardUrl, setOf("1700000001", "1700000002"))
            runCurrent()

            assertEquals(
                ThreadListUiState.Loaded(first, savedThreadKeys = setOf("1700000001", "1700000002")),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `取り直しの途中も、そのあとも、保存済みのスレッドのキーを保つ`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setSavedThreadKeys(boardUrl, setOf("1700000001"))
            val viewModel = loadedViewModel(repository)

            viewModel.refresh()
            runCurrent()
            assertEquals(
                ThreadListUiState.Loaded(first, isRefreshing = true, savedThreadKeys = setOf("1700000001")),
                viewModel.uiState.value,
            )

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()
            assertEquals(ThreadListUiState.Loaded(second, savedThreadKeys = setOf("1700000001")), viewModel.uiState.value)
        }

    @Test
    fun `取り直しを始めると、一覧を出したまま取り直しの途中になり、終わると新しい一覧になる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)

            viewModel.refresh()
            runCurrent()

            // 取り直しの結果が出る前から、取り直しの途中が出る。
            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true), viewModel.uiState.value)
            advanceUntilIdle()
            assertEquals(listOf(boardUrl), repository.refreshes.map { it.boardUrl })

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `取り直しに失敗したら、前の一覧を出したまま、理由を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.EmptyResponse))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, refreshFailure = ThreadListFailure.EmptyResponse), viewModel.uiState.value)
        }

    @Test
    fun `次の取り直しを始めたら、前の失敗の理由を消す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()
            repository.refreshes[0].result.complete(ThreadListResult.Failed(ThreadListFailure.TooLarge))
            advanceUntilIdle()

            viewModel.refresh()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true), viewModel.uiState.value)
            advanceUntilIdle()
            repository.refreshes[1].result.complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()
            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みに失敗したあとの取り直しで、読めたら一覧を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            viewModel.refresh()
            runCurrent()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed, isRefreshing = true), viewModel.uiState.value)
            advanceUntilIdle()
            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(first))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みに失敗したあとの取り直しも失敗したら、新しい理由で出すものがないままになる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.Unreadable))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.Unreadable), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みの途中は、取り直しを受けない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(0, repository.refreshes.size)
            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `取り直しの途中は、続けて取り直しを呼んでも、取り直しは1回だけ始まる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)

            viewModel.refresh()
            viewModel.refresh()
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(1, repository.refreshes.size)
            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みに失敗したあとの取り直しの途中も、取り直しを受けない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            viewModel.refresh()
            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(1, repository.refreshes.size)
        }

    // 取り直しに失敗して、失敗の理由を出している状態の ViewModel を返す。
    private fun TestScope.refreshFailedViewModel(repository: FakeThreadListRepository): ThreadListViewModel {
        val viewModel = loadedViewModel(repository)
        viewModel.refresh()
        advanceUntilIdle()
        repository.refreshes
            .single()
            .result
            .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `取り直しの失敗を出し終えたら、失敗の理由を消す`() =
        runViewModelTest {
            val viewModel = refreshFailedViewModel(FakeThreadListRepository())

            viewModel.refreshFailureShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)
        }

    @Test
    fun `保存できなかったことを出し終えたら、保存できなかったことを消す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()

            viewModel.saveFailedShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)
        }

    @Test
    fun `失敗の理由を出し終えても、保存できなかったことは消さない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()

            viewModel.refreshFailureShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first, saveFailed = true), viewModel.uiState.value)
        }

    @Test
    fun `保存できなかったことを出し終えても、失敗の理由は消さない`() =
        runViewModelTest {
            val viewModel = refreshFailedViewModel(FakeThreadListRepository())

            viewModel.saveFailedShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(first, refreshFailure = ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `読み込み中の状態では、出し終えたことを受けない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()

            viewModel.refreshFailureShown()
            viewModel.saveFailedShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
        }

    @Test
    fun `読み込みに失敗した状態では、出し終えたことを受けない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            viewModel.refreshFailureShown()
            viewModel.saveFailedShown()
            runCurrent()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    private val past1 = PastLog("1", "過去 1")
    private val past9 = PastLog("9", null)
    private val items1 = PastLogItem("1", "過去 1")
    private val items9 = PastLogItem("9", "9.dat")

    // 最初の読み込みを終え、過去ログを求める呼び出しが、まだ待たされている状態の ViewModel を返す。
    private fun TestScope.loadAndComplete(
        repository: FakeThreadListRepository,
        result: ThreadListResult,
    ): ThreadListViewModel {
        val viewModel = newViewModel(repository)
        advanceUntilIdle()
        repository.loads
            .single()
            .result
            .complete(result)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `読み込めたとき、現行にない過去ログを、一覧と一緒に出し、タイトルがなければ キー と dat にする`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past9, past1, PastLog("2", "現行")))

            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(listOf(SubjectEntry("2", "現行", 3))))

            assertEquals(
                ThreadListUiState.Loaded(listOf(SubjectEntry("2", "現行", 3)), pastLogs = listOf(items9, items1)),
                viewModel.uiState.value,
            )
            assertEquals(listOf(boardUrl to setOf("2")), repository.pastLogRequests)
        }

    @Test
    fun `過去ログが分かるまでは、一覧を出さず、読み込み中のままにする`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val release = repository.holdPastLogs()
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(emptyList()))

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            release.complete(Unit)
            advanceUntilIdle()
            assertEquals(ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1)), viewModel.uiState.value)
        }

    @Test
    fun `過去ログが分かるまでは、失敗を出さず、読み込み中のままにする`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val release = repository.holdPastLogs()
            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            release.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), loadFailure = ThreadListFailure.FetchFailed),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `最初の読み込みに失敗しても、過去ログがあるときは、過去ログだけの一覧と、最初の失敗の理由を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past9, past1))

            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.Unreadable))

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items9, items1), loadFailure = ThreadListFailure.Unreadable),
                viewModel.uiState.value,
            )
            assertEquals(listOf(boardUrl to emptySet<String>()), repository.pastLogRequests)
        }

    @Test
    fun `最初の読み込みに失敗して過去ログもないときは、これまでどおり失敗だけを出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()

            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `一覧が空でも、過去ログがあれば出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))

            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(emptyList()))

            assertEquals(ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1)), viewModel.uiState.value)
        }

    @Test
    fun `保存済みのスレッドのキーは、過去ログがあるときも出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setSavedThreadKeys(boardUrl, setOf("1"))
            repository.setPastLogs(boardUrl, listOf(past1))

            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(emptyList()))

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), savedThreadKeys = setOf("1")),
                viewModel.uiState.value,
            )
        }

    private fun TestScope.refreshWith(
        repository: FakeThreadListRepository,
        viewModel: ThreadListViewModel,
        result: ThreadListResult,
        index: Int = 0,
    ) {
        viewModel.refresh()
        advanceUntilIdle()
        repository.refreshes[index].result.complete(result)
        advanceUntilIdle()
    }

    @Test
    fun `取り直しで subject_txt からなくなったスレッドは、現行から過去ログに移る`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(first))
            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)

            refreshWith(repository, viewModel, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))

            assertEquals(
                ThreadListUiState.Loaded(listOf(SubjectEntry("2", "second", 2)), pastLogs = listOf(items1)),
                viewModel.uiState.value,
            )
            assertEquals(listOf(boardUrl to setOf("1"), boardUrl to setOf("2")), repository.pastLogRequests)
        }

    @Test
    fun `取り直しで subject_txt に戻ったスレッドは、過去ログから消えて現行だけになる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))
            assertEquals(listOf(items1), (viewModel.uiState.value as ThreadListUiState.Loaded).pastLogs)

            refreshWith(repository, viewModel, ThreadListResult.Loaded(second))

            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `取り直しの結果が出たあと、過去ログが分かるまでは、前の一覧と過去ログを取り直しの途中として出し、分かったら一緒に切り替える`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))
            val before = viewModel.uiState.value as ThreadListUiState.Loaded
            val release = repository.holdPastLogs()

            refreshWith(repository, viewModel, ThreadListResult.Loaded(second))

            assertEquals(before.copy(isRefreshing = true), viewModel.uiState.value)
            release.complete(Unit)
            advanceUntilIdle()
            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `過去ログを読み直している間も、取り直しの途中なので、続けて取り直しを呼んでも始まらない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(first))
            repository.holdPastLogs()
            refreshWith(repository, viewModel, ThreadListResult.Loaded(second))

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(1, repository.refreshes.size)
        }

    @Test
    fun `取り直しに失敗したときは、過去ログを読み直さず、前の過去ログを残す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))

            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(
                ThreadListUiState.Loaded(
                    listOf(SubjectEntry("2", "second", 2)),
                    pastLogs = listOf(items1),
                    refreshFailure = ThreadListFailure.FetchFailed,
                ),
                viewModel.uiState.value,
            )
            assertEquals(1, repository.pastLogRequests.size)
        }

    @Test
    fun `一覧が空で過去ログがあるときの取り直しの失敗は、過去ログを残して取り直しの失敗として出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(emptyList()))

            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.EmptyResponse))

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), refreshFailure = ThreadListFailure.EmptyResponse),
                viewModel.uiState.value,
            )
        }

    // 最初の読み込みに失敗して、過去ログだけを出している状態の ViewModel を返す。
    private fun TestScope.pastLogOnlyViewModel(repository: FakeThreadListRepository): ThreadListViewModel {
        repository.setPastLogs(boardUrl, listOf(past1))
        return loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))
    }

    @Test
    fun `過去ログだけを出しているときも、取り直しを始められ、途中は取り直しの途中になり、最初の失敗の理由は消える`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = pastLogOnlyViewModel(repository)

            viewModel.refresh()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), isRefreshing = true), viewModel.uiState.value)
        }

    @Test
    fun `過去ログだけを出している状態からの取り直しが成功したら、現行のスレッドも出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = pastLogOnlyViewModel(repository)

            refreshWith(repository, viewModel, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))

            assertEquals(
                ThreadListUiState.Loaded(listOf(SubjectEntry("2", "second", 2)), pastLogs = listOf(items1)),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `過去ログだけを出している状態からの取り直しがまた失敗したら、過去ログを残して、取り直しの失敗として知らせる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = pastLogOnlyViewModel(repository)

            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.TooLarge))

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), refreshFailure = ThreadListFailure.TooLarge),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `最初の失敗の知らせを出し終えたら、知らせだけを消し、過去ログは残す`() =
        runViewModelTest {
            val viewModel = pastLogOnlyViewModel(FakeThreadListRepository())

            viewModel.loadFailureShown()
            runCurrent()

            assertEquals(ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1)), viewModel.uiState.value)
        }

    @Test
    fun `取り直しの失敗を出し終えても、最初の失敗の理由は消さない`() =
        runViewModelTest {
            val viewModel = pastLogOnlyViewModel(FakeThreadListRepository())

            viewModel.refreshFailureShown()
            runCurrent()

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), loadFailure = ThreadListFailure.FetchFailed),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `最初の失敗の知らせを出し終えたことは、一覧を出していないときは受けない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            viewModel.loadFailureShown()
            runCurrent()

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みに失敗して過去ログもないときの取り直しがまた失敗しても、過去ログがなければ失敗だけを出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.Unreadable))

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.Unreadable), viewModel.uiState.value)
            assertEquals(listOf(boardUrl to emptySet<String>(), boardUrl to emptySet()), repository.pastLogRequests)
        }

    @Test
    fun `最初の読み込みに失敗したあとの取り直しの失敗のときに過去ログがあれば、過去ログだけの一覧を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            repository.setPastLogs(boardUrl, listOf(past1))

            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.Unreadable))

            assertEquals(
                ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(items1), loadFailure = ThreadListFailure.Unreadable),
                viewModel.uiState.value,
            )
        }

    private val past2 = PastLog("2", "過去 2")
    private val past5 = PastLog("5", "過去 5")
    private val items2 = PastLogItem("2", "過去 2")
    private val items5 = PastLogItem("5", "過去 5")

    // uiState に出た値を、出た順に集める。一覧と過去ログに同じスレッドが同時に出ないことの確かめに使う。
    private fun TestScope.collectStates(viewModel: ThreadListViewModel): List<ThreadListUiState> {
        val states = mutableListOf<ThreadListUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect { states += it } }
        return states
    }

    private fun assertNoOverlap(states: List<ThreadListUiState>) {
        states.filterIsInstance<ThreadListUiState.Loaded>().forEach { state ->
            val both = state.threads.map { it.key }.toSet() intersect state.pastLogs.map { it.key }.toSet()
            assertEquals("一覧と過去ログの両方に出たキー: $both", emptySet<String>(), both)
        }
    }

    @Test
    fun `取り直しの途中に開いたスレッドの dat が、取り直しのあとで保存されたら、過去ログに出る`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            refreshWith(repository, viewModel, ThreadListResult.Loaded(listOf(SubjectEntry("2", "second", 2))))
            assertEquals(ThreadListUiState.Loaded(listOf(SubjectEntry("2", "second", 2))), viewModel.uiState.value)

            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(
                    listOf(SubjectEntry("2", "second", 2)),
                    pastLogs = listOf(items5),
                    savedThreadKeys = setOf("5"),
                ),
                viewModel.uiState.value,
            )
            assertEquals(boardUrl to setOf("2"), repository.pastLogRequests.last())
        }

    @Test
    fun `現行の一覧にあるスレッドが保存されただけなら、過去ログを集め直さず、中身も変わらない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past9))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(first))
            val requests = repository.pastLogRequests.size

            repository.setSavedThreadKeys(boardUrl, setOf("1"))
            advanceUntilIdle()

            assertEquals(requests, repository.pastLogRequests.size)
            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items9), savedThreadKeys = setOf("1")),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `集め直している間も、出ている一覧と過去ログを消さず、読み込み中に戻さない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past9))
            val viewModel = loadAndComplete(repository, ThreadListResult.Loaded(first))
            val states = collectStates(viewModel)
            val release = repository.holdPastLogs()

            repository.setPastLogs(boardUrl, listOf(past5, past9))
            repository.setSavedThreadKeys(boardUrl, setOf("5", "9"))
            advanceUntilIdle()
            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items9), savedThreadKeys = setOf("5", "9")),
                viewModel.uiState.value,
            )
            release.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items5, items9), savedThreadKeys = setOf("5", "9")),
                viewModel.uiState.value,
            )
            assertEquals(false, states.any { it is ThreadListUiState.Loading })
        }

    @Test
    fun `集め直しの途中に取り直しが終わったら、古い一覧のキーで集めた結果で、新しい状態を上書きしない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            val states = collectStates(viewModel)
            viewModel.refresh()
            advanceUntilIdle()
            val stale = repository.holdPastLogs(uncancellable = true)
            repository.setPastLogs(boardUrl, listOf(past2, past5))
            repository.setSavedThreadKeys(boardUrl, setOf("2", "5"))
            advanceUntilIdle()
            val fresh = repository.holdPastLogs()
            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()

            fresh.complete(Unit)
            advanceUntilIdle()
            stale.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(second, pastLogs = listOf(items5), savedThreadKeys = setOf("2", "5")),
                viewModel.uiState.value,
            )
            assertNoOverlap(states)
        }

    @Test
    fun `取り直しの結果を待つ間に集め直しが終わっても、取り直しの途中のまま保ち、そのあと取り直しが終われば、一覧と過去ログを一緒に切り替える`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            val states = collectStates(viewModel)
            viewModel.refresh()
            advanceUntilIdle()
            val stale = repository.holdPastLogs()
            repository.setPastLogs(boardUrl, listOf(past2, past5))
            repository.setSavedThreadKeys(boardUrl, setOf("2", "5"))
            advanceUntilIdle()
            val fresh = repository.holdPastLogs()
            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()

            stale.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                ThreadListUiState.Loaded(
                    first,
                    pastLogs = listOf(items2, items5),
                    isRefreshing = true,
                    savedThreadKeys = setOf("2", "5"),
                ),
                viewModel.uiState.value,
            )
            fresh.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(second, pastLogs = listOf(items5), savedThreadKeys = setOf("2", "5")),
                viewModel.uiState.value,
            )
            assertNoOverlap(states)
        }

    @Test
    fun `取り直しの途中に過去ログを集め直したあと、取り直しに失敗しても、集め直した過去ログを残す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()
            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(
                    first,
                    pastLogs = listOf(items5),
                    refreshFailure = ThreadListFailure.FetchFailed,
                    savedThreadKeys = setOf("5"),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `出し終えた取り直しの失敗の知らせは、過去ログを集め直しても復活しない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            viewModel.refreshFailureShown()
            runCurrent()

            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items5), savedThreadKeys = setOf("5")),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `出し終えた保存できなかった知らせは、過去ログを集め直しても復活しない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = newViewModel(repository)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first, saveFailed = true))
            advanceUntilIdle()
            viewModel.saveFailedShown()
            runCurrent()

            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items5), savedThreadKeys = setOf("5")),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `出している途中の知らせは、過去ログを集め直しても消えない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = loadedViewModel(repository)
            refreshWith(repository, viewModel, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(
                    first,
                    pastLogs = listOf(items5),
                    refreshFailure = ThreadListFailure.FetchFailed,
                    savedThreadKeys = setOf("5"),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `最初の取得に失敗して過去ログだけを出しているときも、保存された dat を過去ログに足し、最初の失敗の理由を残す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = loadAndComplete(repository, ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            repository.setPastLogs(boardUrl, listOf(past5, past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1", "5"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(
                    emptyList(),
                    pastLogs = listOf(items5, items1),
                    loadFailure = ThreadListFailure.FetchFailed,
                    savedThreadKeys = setOf("1", "5"),
                ),
                viewModel.uiState.value,
            )
            assertEquals(boardUrl to emptySet<String>(), repository.pastLogRequests.last())
        }

    @Test
    fun `集める側がいない間に保存されても、集め始めたあとに過去ログに出る`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first))
            advanceUntilIdle()
            collector.cancel()
            advanceTimeBy(10_000)
            runCurrent()

            repository.setPastLogs(boardUrl, listOf(past5))
            repository.setSavedThreadKeys(boardUrl, setOf("5"))
            advanceUntilIdle()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(items5), savedThreadKeys = setOf("5")),
                viewModel.uiState.value,
            )
        }

    // --- 読み込みを始める時期 ---

    @Test
    fun `集め始めるまで、開いたときの読み込みを始めない`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
            advanceUntilIdle()
            assertEquals(0, repository.loads.size)

            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(1, repository.loads.size)
        }

    // 最初の読み込みを [result] で終えてから、集める側が 5 秒を超えて離れ、集め直す。読み込みの回数と、集め直した側に届いた値を確かめる。
    private fun TestScope.assertNotReloadedAfterRecollect(
        result: ThreadListResult,
        expected: ThreadListUiState,
    ) {
        val repository = FakeThreadListRepository()
        val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceUntilIdle()
        repository.loads
            .single()
            .result
            .complete(result)
        advanceUntilIdle()
        collector.cancel()
        advanceTimeBy(10_000)
        runCurrent()

        val states = collectStates(viewModel)
        advanceUntilIdle()

        assertEquals(1, repository.loads.size)
        assertEquals(listOf(expected), states)
    }

    @Test
    fun `読み込めたあと、5 秒を超えて離れて集め直しても、読み込み直さず、読み込み中に戻さない`() =
        runViewModelTest {
            assertNotReloadedAfterRecollect(ThreadListResult.Loaded(first), ThreadListUiState.Loaded(first))
        }

    @Test
    fun `読み込みに失敗したあと、5 秒を超えて離れて集め直しても、読み込み直さず、読み込み中に戻さない`() =
        runViewModelTest {
            assertNotReloadedAfterRecollect(
                ThreadListResult.Failed(ThreadListFailure.FetchFailed),
                ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed),
            )
        }

    @Test
    fun `読み込みの途中で 5 秒を超えて離れても、読み込みを取り消さず、集め直すと結果を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            collector.cancel()
            advanceTimeBy(10_000)
            runCurrent()

            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first))
            advanceUntilIdle()
            val states = collectStates(viewModel)
            advanceUntilIdle()

            assertEquals(1, repository.loads.size)
            assertEquals(ThreadListUiState.Loaded(first), states.last())
        }

    @Test
    fun `取り直しの途中で 5 秒を超えて離れても、取り直しを取り消さず、集め直すと結果を出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first))
            advanceUntilIdle()
            viewModel.refresh()
            advanceUntilIdle()
            collector.cancel()
            advanceTimeBy(10_000)
            runCurrent()

            repository.refreshes
                .single()
                .result
                .complete(ThreadListResult.Loaded(second))
            advanceUntilIdle()
            val states = collectStates(viewModel)
            advanceUntilIdle()

            assertEquals(1, repository.refreshes.size)
            assertEquals(ThreadListUiState.Loaded(second), states.last())
        }

    // --- 読んだ位置の記録 ---

    private val record = ReadingPosition(lastViewed = 1, readUpTo = 110, datPostCount = 120)
    private val hundred = listOf(SubjectEntry("1", "first", 100))

    private fun loadedState(viewModel: ThreadListViewModel) = viewModel.uiState.value as ThreadListUiState.Loaded

    @Test
    fun `一覧を読めても、記録が届くまでは読み込み中で、届いたら一覧と数を一緒に出す`() =
        runViewModelTest {
            val positions = FakeReadingPositionRepository()
            positions.setBoardRecords(boardUrl, null)
            val viewModel = loadedViewModel(FakeThreadListRepository(), positions)

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            positions.setBoardRecords(boardUrl, mapOf("1" to record))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, readingPositions = mapOf("1" to record)), viewModel.uiState.value)
        }

    @Test
    fun `記録が変わると、一覧を取り直さず、過去ログも読み直さずに、数が変わる`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            repository.setPastLogs(boardUrl, listOf(past5))
            val positions = FakeReadingPositionRepository()
            val viewModel = newViewModel(repository, positions)
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(hundred))
            advanceUntilIdle()
            val pastLogRequests = repository.pastLogRequests.size

            positions.setBoardRecords(boardUrl, mapOf("1" to record, "5" to ReadingPosition(1, 3, datPostCount = 5)))
            advanceUntilIdle()

            val loaded = loadedState(viewModel)
            assertEquals(ThreadRowCounts(120, 10), loaded.countsOf(hundred.single()))
            assertEquals(2, loaded.unreadCountOf(items5))
            assertEquals(pastLogRequests, repository.pastLogRequests.size)
            assertEquals(1, repository.loads.size)
            assertEquals(0, repository.refreshes.size)
        }

    @Test
    fun `記録の Flow が空を出して終わっても、一覧を出し、取り直した一覧も出す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val positions = FakeReadingPositionRepository()
            positions.endingBoardRecords[boardUrl] = flowOf(emptyMap())
            val viewModel = loadedViewModel(repository, positions)
            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)

            refreshWith(repository, viewModel, ThreadListResult.Loaded(second))

            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `集め始め直すと、記録の Flow も集め直す`() =
        runViewModelTest {
            val repository = FakeThreadListRepository()
            val positions = FakeReadingPositionRepository()
            positions.endingBoardRecords[boardUrl] = flowOf(emptyMap())
            val viewModel = ThreadListViewModel(boardUrl, repository, positions, FakeUnknownErrorLog())
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            repository.loads
                .single()
                .result
                .complete(ThreadListResult.Loaded(first))
            advanceUntilIdle()
            collector.cancel()
            advanceTimeBy(10_000)
            runCurrent()

            positions.endingBoardRecords.remove(boardUrl)
            positions.setBoardRecords(boardUrl, mapOf("1" to record))
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(mapOf("1" to record), loadedState(viewModel).readingPositions)
        }
}
