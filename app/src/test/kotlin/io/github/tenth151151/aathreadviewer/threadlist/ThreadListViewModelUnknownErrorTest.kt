package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.FakeReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.FakeThreadListRepository
import io.github.tenth151151.aathreadviewer.data.PastLog
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure
import io.github.tenth151151.aathreadviewer.data.ThreadListResult
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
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
class ThreadListViewModelUnknownErrorTest {
    private val testDispatcher = StandardTestDispatcher()
    private val log = FakeUnknownErrorLog()
    private val repository = FakeThreadListRepository()
    private val positions = FakeReadingPositionRepository()
    private val boardUrl = "https://example.com/a/"
    private val first = listOf(SubjectEntry("1700000001", "first", 1))
    private val second = listOf(SubjectEntry("1700000002", "second", 2))
    private val unknown = ThreadListUiState.LoadFailed(ThreadListFailure.Unknown)
    private val unknownRefreshing = ThreadListUiState.LoadFailed(ThreadListFailure.Unknown, isRefreshing = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    private fun TestScope.newViewModel(): ThreadListViewModel {
        val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.completeLoad(result: ThreadListResult = ThreadListResult.Loaded(first)) {
        repository.loads
            .single()
            .result
            .complete(result)
        advanceUntilIdle()
    }

    private fun TestScope.completeRefresh(result: ThreadListResult = ThreadListResult.Loaded(second)) {
        repository.refreshes
            .last()
            .result
            .complete(result)
        advanceUntilIdle()
    }

    // 板の記録の Flow を、[recordsError] があれば投げ、なければ [record] を 1 件出すものにする。
    private var recordsError: Throwable? = null

    // 板の記録の Flow が集められた回数。
    private var recordCollections = 0
    private val record = ReadingPosition(lastViewed = 1, readUpTo = 1, datPostCount = 1)
    private val records = mapOf("1700000001" to record)

    private fun failRecords(error: Throwable?) {
        recordsError = error
        positions.endingBoardRecords[boardUrl] =
            flow {
                recordCollections++
                recordsError?.let { throw it }
                emit(records)
                awaitCancellation()
            }
    }

    private fun failedOnce(operation: String) = listOf(operation to "想定外")

    private val recordsFailed = failedOnce("スレッド一覧の板の記録の読み込み")

    @Test
    fun `最初の読み込みの想定していない例外は、不明な問題にして、ログに残し、そのあと取り直せる`() =
        runViewModelTest {
            val viewModel = newViewModel()

            repository.loads
                .single()
                .result
                .completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(unknown, viewModel.uiState.value)
            assertEquals(failedOnce("スレッド一覧の読み込み"), log.messages())
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(unknownRefreshing, viewModel.uiState.value)
            completeRefresh()
            assertEquals(ThreadListUiState.Loaded(second), viewModel.uiState.value)
        }

    @Test
    fun `一覧を出しているときの取り直しの想定していない例外は、一覧を残して知らせ、もう一度取り直せる`() =
        runViewModelTest {
            val viewModel = newViewModel()
            completeLoad()
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, refreshFailure = ThreadListFailure.Unknown), viewModel.uiState.value)
            assertEquals(failedOnce("スレッド一覧の取り直し"), log.messages())
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(2, repository.refreshes.size)
        }

    @Test
    fun `読み込みに失敗した状態からの取り直しの想定していない例外は、不明な問題にする`() =
        runViewModelTest {
            val viewModel = newViewModel()
            completeLoad(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(unknown, viewModel.uiState.value)
        }

    @Test
    fun `最初の読み込みと取り直しの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val viewModel = newViewModel()
            completeLoad()
            viewModel.refresh()
            advanceUntilIdle()

            repository.refreshes
                .single()
                .result
                .completeExceptionally(CancellationException("取り消し"))
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true), viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `一覧が出る前の板の記録の想定していない例外は、記録なしの一覧を出して知らせ、ログに残す`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(ThreadListUiState.Loaded(first, unknownError = true), viewModel.uiState.value)
            assertEquals(recordsFailed, log.messages())
        }

    @Test
    fun `不明な問題の知らせは、出し終えたら消す`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            val viewModel = newViewModel()
            completeLoad()

            viewModel.unknownErrorShown()
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first), viewModel.uiState.value)
        }

    @Test
    fun `取り直しを始めるときに知らせを消し、失敗した板の記録を集め直して、直っていれば出す`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            val viewModel = newViewModel()
            completeLoad()
            recordsError = null

            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, isRefreshing = true, readingPositions = records), viewModel.uiState.value)
            completeRefresh()
            assertEquals(ThreadListUiState.Loaded(second, readingPositions = records), viewModel.uiState.value)
            assertEquals(recordsFailed, log.messages())
        }

    @Test
    fun `集め直した板の記録がまた失敗したら、また知らせて、ログに残す`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            val viewModel = newViewModel()
            completeLoad()
            viewModel.unknownErrorShown()

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh()

            assertEquals(ThreadListUiState.Loaded(second, unknownError = true), viewModel.uiState.value)
            assertEquals(recordsFailed + recordsFailed, log.messages())
            assertEquals(2, recordCollections)
        }

    @Test
    fun `板の記録の失敗がないときは、記録の Flow が終わっていても、取り直しで集め直さない`() =
        runViewModelTest {
            positions.endingBoardRecords[boardUrl] =
                flow {
                    recordCollections++
                    emit(records)
                }
            val viewModel = newViewModel()
            completeLoad()

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh()

            assertEquals(ThreadListUiState.Loaded(second, readingPositions = records), viewModel.uiState.value)
            assertEquals(1, recordCollections)
        }

    @Test
    fun `板の記録の取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            failRecords(CancellationException("取り消し"))

            val viewModel = newViewModel()
            completeLoad()

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    // 板の記録が失敗して知らせを出し終えたあと、集める側をなくして `WhileSubscribed` の待ち時間を超え、集め始め直す。
    private fun TestScope.viewModelRecollectedAfterFailure(beforeRecollect: () -> Unit): ThreadListViewModel {
        failRecords(IllegalStateException("想定外"))
        val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceUntilIdle()
        completeLoad()
        viewModel.unknownErrorShown()
        advanceUntilIdle()

        collector.cancel()
        advanceTimeBy(5_001)
        runCurrent()
        beforeRecollect()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `集め始め直したときに原因がなければ、取り直さずに板の記録が出て、知らせない`() =
        runViewModelTest {
            val viewModel = viewModelRecollectedAfterFailure { recordsError = null }

            assertEquals(ThreadListUiState.Loaded(first, readingPositions = records), viewModel.uiState.value)
            assertEquals(0, repository.refreshes.size)
            assertEquals(recordsFailed, log.messages())
        }

    @Test
    fun `集め始め直したときに原因が残っていれば、また知らせて、ログが増える`() =
        runViewModelTest {
            val viewModel = viewModelRecollectedAfterFailure {}

            assertEquals(ThreadListUiState.Loaded(first, unknownError = true), viewModel.uiState.value)
            assertEquals(recordsFailed + recordsFailed, log.messages())
        }

    private val past1 = PastLog("1600000001", "past one")
    private val past2 = PastLog("1600000002", "past two")
    private val item1 = PastLogItem("1600000001", "past one")
    private val item2 = PastLogItem("1600000002", "past two")

    // 過去ログ 1 件の一覧を出したあと、2 件目が保存されて、集め直しが失敗した状態にする。
    private fun TestScope.viewModelFailedToRecollectPastLogs(): ThreadListViewModel {
        repository.setPastLogs(boardUrl, listOf(past1))
        val viewModel = newViewModel()
        completeLoad()
        repository.setPastLogs(boardUrl, listOf(past2, past1))
        repository.pastLogsError = IllegalStateException("想定外")
        repository.setSavedThreadKeys(boardUrl, setOf("1600000002"))
        advanceUntilIdle()
        return viewModel
    }

    private fun loaded(viewModel: ThreadListViewModel) = viewModel.uiState.value as ThreadListUiState.Loaded

    private val recollectFailed = failedOnce("スレッド一覧の過去ログの集め直し")

    @Test
    fun `過去ログの集め直しの想定していない例外は、出ている過去ログを残して知らせ、同じ集め直しを繰り返さない`() =
        runViewModelTest {
            val viewModel = viewModelFailedToRecollectPastLogs()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(item1), savedThreadKeys = setOf("1600000002"), unknownError = true),
                viewModel.uiState.value,
            )
            assertEquals(recollectFailed, log.messages())
            assertEquals(2, repository.pastLogRequests.size)
        }

    @Test
    fun `過去ログの集め直しに失敗したあとも、キーが変われば集め直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToRecollectPastLogs()
            repository.pastLogsError = null

            repository.setSavedThreadKeys(boardUrl, setOf("1600000002", "1600000003"))
            advanceUntilIdle()

            assertEquals(listOf(item2, item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `取り直せなくても、失敗した過去ログの集め直しはやり直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToRecollectPastLogs()
            repository.pastLogsError = null

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(listOf(item2, item1), loaded(viewModel).pastLogs)
            assertEquals(ThreadListFailure.FetchFailed, loaded(viewModel).refreshFailure)
            assertEquals(false, loaded(viewModel).unknownError)
        }

    private val keysFailed = "スレッド一覧の保存済みのキーの読み込み"
    private val publishPastLogsFailed = "スレッド一覧の過去ログの読み込み"

    @Test
    fun `板の URL として読めないときは、不明な問題の読めなかった状態にする`() =
        runViewModelTest {
            repository.savedKeysCallError = IllegalArgumentException("想定外")
            val viewModel = newViewModel()

            repository.loads
                .single()
                .result
                .completeExceptionally(IllegalArgumentException("想定外"))
            advanceUntilIdle()

            assertEquals(unknown, viewModel.uiState.value)
        }

    @Test
    fun `保存済みのキーの想定していない例外は、保存の印なしの一覧を出して知らせ、ログに残す`() =
        runViewModelTest {
            repository.savedKeysError = IllegalStateException("想定外")
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(ThreadListUiState.Loaded(first, unknownError = true), viewModel.uiState.value)
            assertEquals(listOf(keysFailed, publishPastLogsFailed), log.messages().map { it.first })
        }

    @Test
    fun `保存済みのキーを読めないときは、過去ログを集め直さず、出ている過去ログを残す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1600000001"))
            val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            completeLoad()

            collector.cancel()
            advanceTimeBy(5_001)
            runCurrent()
            repository.savedKeysError = IllegalStateException("想定外")
            repository.setPastLogs(boardUrl, emptyList())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(ThreadListUiState.Loaded(first, pastLogs = listOf(item1), unknownError = true), viewModel.uiState.value)
            assertEquals(1, repository.pastLogRequests.size)
        }

    @Test
    fun `取り直しで、失敗した保存済みのキーを集め直す`() =
        runViewModelTest {
            repository.savedKeysError = IllegalStateException("想定外")
            val viewModel = newViewModel()
            completeLoad()
            repository.savedKeysError = null
            repository.setSavedThreadKeys(boardUrl, setOf("1700000002"))

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh()

            assertEquals(ThreadListUiState.Loaded(second, savedThreadKeys = setOf("1700000002")), viewModel.uiState.value)
        }

    // 一覧を書くときの過去ログの読み出しが失敗した状態にする。
    private fun TestScope.viewModelFailedToReadPastLogs(): ThreadListViewModel {
        repository.setPastLogs(boardUrl, listOf(past1))
        repository.pastLogsError = IllegalStateException("想定外")
        val viewModel = newViewModel()
        completeLoad()
        return viewModel
    }

    @Test
    fun `一覧を書くときの過去ログの想定していない例外は、過去ログなしの一覧を出して知らせ、すぐには読み直さない`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadPastLogs()

            assertEquals(ThreadListUiState.Loaded(first, unknownError = true), viewModel.uiState.value)
            assertEquals(failedOnce(publishPastLogsFailed), log.messages())
            assertEquals(1, repository.pastLogRequests.size)
        }

    @Test
    fun `一覧を書くときに読めなかった過去ログは、取り直せなくても読み直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadPastLogs()
            repository.pastLogsError = null

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧を書くときに読めなかった過去ログは、集め始め直したときに読み直す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.pastLogsError = IllegalStateException("想定外")
            val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            completeLoad()

            collector.cancel()
            advanceTimeBy(5_001)
            runCurrent()
            repository.pastLogsError = null
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧を取れず過去ログも読めないときは、取れなかった理由を出し、ログに残す`() =
        runViewModelTest {
            repository.pastLogsError = IllegalStateException("想定外")
            val viewModel = newViewModel()

            completeLoad(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(ThreadListUiState.LoadFailed(ThreadListFailure.FetchFailed), viewModel.uiState.value)
            assertEquals(failedOnce(publishPastLogsFailed), log.messages())
        }

    @Test
    fun `取り直しが想定していない例外で終わっても、失敗した過去ログの集め直しはやり直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToRecollectPastLogs()
            repository.pastLogsError = null

            viewModel.refresh()
            advanceUntilIdle()
            repository.refreshes
                .single()
                .result
                .completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(listOf(item2, item1), loaded(viewModel).pastLogs)
        }

    // 過去ログ [logs] を出した一覧から、過去ログを読めない状態で取り直し、[result] を返す。
    private fun TestScope.viewModelRefreshedWithoutPastLogs(
        logs: List<PastLog>,
        result: ThreadListResult = ThreadListResult.Loaded(second),
    ): ThreadListViewModel {
        repository.setPastLogs(boardUrl, logs)
        val viewModel = newViewModel()
        completeLoad()
        repository.pastLogsError = IllegalStateException("想定外")
        viewModel.refresh()
        advanceUntilIdle()
        completeRefresh(result)
        return viewModel
    }

    @Test
    fun `取り直せて過去ログを読めないときは、前の過去ログを残して知らせる`() =
        runViewModelTest {
            val viewModel = viewModelRefreshedWithoutPastLogs(listOf(past1))

            assertEquals(ThreadListUiState.Loaded(second, pastLogs = listOf(item1), unknownError = true), viewModel.uiState.value)
            assertEquals(failedOnce(publishPastLogsFailed), log.messages())
        }

    @Test
    fun `残す前の過去ログから、新しい一覧にあるスレッドを除く`() =
        runViewModelTest {
            val listed = SubjectEntry("1600000001", "past one", 1)
            val viewModel = viewModelRefreshedWithoutPastLogs(listOf(past2, past1), ThreadListResult.Loaded(listOf(listed)))

            assertEquals(listOf(item2), loaded(viewModel).pastLogs)
        }

    @Test
    fun `取り直しの途中に集め直した過去ログも、読めないときに残す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = newViewModel()
            completeLoad()
            viewModel.refresh()
            advanceUntilIdle()
            repository.setPastLogs(boardUrl, listOf(past2, past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1600000002"))
            advanceUntilIdle()
            repository.pastLogsError = IllegalStateException("想定外")

            completeRefresh()

            assertEquals(listOf(item2, item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `過去ログだけを出している画面からの取り直しで過去ログを読めないときも、前の過去ログを残す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = newViewModel()
            completeLoad(ThreadListResult.Failed(ThreadListFailure.FetchFailed))
            repository.pastLogsError = IllegalStateException("想定外")

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh()

            assertEquals(ThreadListUiState.Loaded(second, pastLogs = listOf(item1), unknownError = true), viewModel.uiState.value)
        }

    // 保存済みのキーを集める側が読んだあと、一覧を書くときのキーの読み出しだけが失敗した状態にする。
    private fun TestScope.viewModelFailedToReadKeysForPublish(): ThreadListViewModel {
        repository.setPastLogs(boardUrl, listOf(past1))
        repository.setSavedThreadKeys(boardUrl, setOf("1600000001"))
        val viewModel = newViewModel()
        repository.savedKeysError = IllegalStateException("想定外")
        completeLoad()
        repository.savedKeysError = null
        return viewModel
    }

    @Test
    fun `一覧を書くときの保存済みのキーだけの失敗のあとは、過去ログをすぐには読み直さない`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadKeysForPublish()

            assertEquals(
                ThreadListUiState.Loaded(first, savedThreadKeys = setOf("1600000001"), unknownError = true),
                viewModel.uiState.value,
            )
            assertEquals(failedOnce(publishPastLogsFailed), log.messages())
            assertEquals(0, repository.pastLogRequests.size)
        }

    @Test
    fun `一覧を書くときに保存済みのキーを読めなかったあとも、キーが変われば読み直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadKeysForPublish()

            repository.setSavedThreadKeys(boardUrl, setOf("1600000001", "1600000002"))
            advanceUntilIdle()

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧を書くときに保存済みのキーを読めなかった過去ログは、取り直せたときに読み直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadKeysForPublish()

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh()

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧を書くときに保存済みのキーを読めなかった過去ログは、取り直せなくても読み直す`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadKeysForPublish()

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧を書くときに保存済みのキーを読めなかった過去ログは、集め始め直したときに読み直す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1600000001"))
            val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            repository.savedKeysError = IllegalStateException("想定外")
            completeLoad()

            collector.cancel()
            advanceTimeBy(5_001)
            runCurrent()
            repository.savedKeysError = null
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `集める側がまだ保存済みのキーを読めていないうちの失敗は、キーが届いたときに読み直す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1600000001"))
            val gate = repository.holdSavedKeys()
            val viewModel = newViewModel()
            repository.savedKeysError = IllegalStateException("想定外")
            completeLoad()
            repository.savedKeysError = null

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            assertEquals(failedOnce(publishPastLogsFailed), log.messages())

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf(item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `一覧が出る前に受けた知らせを出し終えた操作は、受けない`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            val viewModel = newViewModel()

            viewModel.unknownErrorShown()
            completeLoad()

            assertEquals(ThreadListUiState.Loaded(first, unknownError = true), viewModel.uiState.value)
        }

    @Test
    fun `保存済みのキーが失敗しても、板の記録は出る`() =
        runViewModelTest {
            repository.savedKeysError = IllegalStateException("想定外")
            positions.setBoardRecords(boardUrl, records)
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(ThreadListUiState.Loaded(first, readingPositions = records, unknownError = true), viewModel.uiState.value)
        }

    @Test
    fun `板の記録が失敗しても、保存済みの印と過去ログは出る`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.setSavedThreadKeys(boardUrl, setOf("1600000001"))
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(item1), savedThreadKeys = setOf("1600000001"), unknownError = true),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `保存済みのキーの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            repository.savedKeysError = CancellationException("取り消し")
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `一覧を書くときの過去ログの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            repository.pastLogsError = CancellationException("取り消し")
            val viewModel = newViewModel()

            completeLoad()

            assertEquals(ThreadListUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `過去ログの集め直しの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = newViewModel()
            completeLoad()
            repository.pastLogsError = CancellationException("取り消し")

            repository.setSavedThreadKeys(boardUrl, setOf("1600000002"))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(first, pastLogs = listOf(item1), savedThreadKeys = setOf("1600000002")),
                viewModel.uiState.value,
            )
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `過去ログの集め直しに失敗したあと、集め始め直したときに読み直す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = ThreadListViewModel(boardUrl, repository, positions, log)
            val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            completeLoad()
            repository.setPastLogs(boardUrl, listOf(past2, past1))
            repository.pastLogsError = IllegalStateException("想定外")
            repository.setSavedThreadKeys(boardUrl, setOf("1600000002"))
            advanceUntilIdle()

            collector.cancel()
            advanceTimeBy(5_001)
            runCurrent()
            repository.pastLogsError = null
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            assertEquals(listOf(item2, item1), loaded(viewModel).pastLogs)
        }

    @Test
    fun `過去ログだけを出しているときは、板の記録の失敗を、取得の失敗と別に知らせる`() =
        runViewModelTest {
            failRecords(IllegalStateException("想定外"))
            repository.setPastLogs(boardUrl, listOf(past1))
            val viewModel = newViewModel()

            completeLoad(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(
                ThreadListUiState.Loaded(
                    emptyList(),
                    pastLogs = listOf(item1),
                    loadFailure = ThreadListFailure.FetchFailed,
                    unknownError = true,
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `一覧の取り直しに失敗したときは、過去ログの失敗を、取得の失敗と別に知らせる`() =
        runViewModelTest {
            val viewModel = viewModelFailedToReadPastLogs()

            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh(ThreadListResult.Failed(ThreadListFailure.FetchFailed))

            assertEquals(
                ThreadListUiState.Loaded(first, refreshFailure = ThreadListFailure.FetchFailed, unknownError = true),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `スレッドが 0 件の一覧を取れて過去ログを読めないときは、0 件の表示のまま知らせ、取り直せば読み直す`() =
        runViewModelTest {
            repository.setPastLogs(boardUrl, listOf(past1))
            repository.pastLogsError = IllegalStateException("想定外")
            val viewModel = newViewModel()

            completeLoad(ThreadListResult.Loaded(emptyList()))

            assertEquals(ThreadListUiState.Loaded(emptyList(), unknownError = true), viewModel.uiState.value)
            assertEquals(LoadedBody.Empty, loaded(viewModel).body)
            repository.pastLogsError = null
            viewModel.refresh()
            advanceUntilIdle()
            completeRefresh(ThreadListResult.Loaded(emptyList()))
            assertEquals(ThreadListUiState.Loaded(emptyList(), pastLogs = listOf(item1)), viewModel.uiState.value)
        }
}
