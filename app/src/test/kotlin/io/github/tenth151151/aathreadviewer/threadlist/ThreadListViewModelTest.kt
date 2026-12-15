package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.FakeThreadListRepository
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import io.github.tenth151151.aathreadviewer.data.ThreadListResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
    private fun TestScope.newViewModel(repository: FakeThreadListRepository): ThreadListViewModel {
        val viewModel = ThreadListViewModel(boardUrl, repository)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    // 最初の読み込みを一覧つきで終えた状態の ViewModel を返す。
    private fun TestScope.loadedViewModel(repository: FakeThreadListRepository): ThreadListViewModel {
        val viewModel = newViewModel(repository)
        advanceUntilIdle()
        repository.loads
            .single()
            .result
            .complete(ThreadListResult.Loaded(first))
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `作られたときに1回だけ、開いたときの読み込みを始め、終わるまでは読み込み中になる`() =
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
}
