package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.dat.DatThread
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.FakeReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.FakeThreadRepository
import io.github.tenth151151.aathreadviewer.data.LoadedThread
import io.github.tenth151151.aathreadviewer.data.ReadingPosition
import io.github.tenth151151.aathreadviewer.data.ReadingPositionResult
import io.github.tenth151151.aathreadviewer.data.ThreadLoadException
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
class ThreadViewModelUnknownErrorTest {
    private val testDispatcher = StandardTestDispatcher()
    private val log = FakeUnknownErrorLog()
    private val repository = FakeThreadRepository()
    private val source = ThreadSource.BoardThread("https://example.com/a/", "1700000001")
    private val loaded = LoadedThread(DatThread("title", listOf(Post.Readable(1, "n", "m", "d", "b"))), "1700000001.dat")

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
    private fun TestScope.newViewModel(positions: FakeReadingPositionRepository = FakeReadingPositionRepository()): ThreadViewModel {
        val viewModel = ThreadViewModel(source, repository, positions, log)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        advanceUntilIdle()
        return viewModel
    }

    private fun TestScope.opened(result: Result<LoadedThread>): ThreadViewModel {
        repository.boardThreadResult.complete(result)
        return newViewModel()
    }

    private fun fetchFailure() = Result.failure<LoadedThread>(ThreadLoadException(ThreadLoadFailure.FetchFailed, "失敗"))

    private fun success(viewModel: ThreadViewModel) = viewModel.uiState.value as ThreadUiState.Success

    @Test
    fun `最初の読み込みの想定していない例外は、不明な問題のエラーにして、ログに残す`() =
        runViewModelTest {
            repository.boardThreadResult.completeExceptionally(IllegalStateException("想定外"))

            val viewModel = newViewModel()

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.Unknown), viewModel.uiState.value)
            assertEquals(listOf("スレッドの読み込み" to "想定外"), log.messages())
        }

    private fun failingPositions(error: Throwable): FakeReadingPositionRepository {
        val result = CompletableDeferred<ReadingPositionResult>()
        result.completeExceptionally(error)
        return FakeReadingPositionRepository(result)
    }

    private fun TestScope.openedWithoutPosition(positions: FakeReadingPositionRepository): ThreadViewModel {
        repository.boardThreadResult.complete(Result.success(loaded))
        return newViewModel(positions)
    }

    @Test
    fun `読んだ位置の読み込みの想定していない例外は、レスを先頭から出して知らせ、ログに残す`() =
        runViewModelTest {
            val viewModel = openedWithoutPosition(failingPositions(IllegalStateException("想定外")))

            assertEquals(
                ThreadUiState.Success(heading = ThreadHeading.Title("title"), posts = loaded.thread.posts, unknownError = true),
                viewModel.uiState.value,
            )
            assertEquals(listOf("スレッドの読んだ位置の読み込み" to "想定外"), log.messages())
        }

    @Test
    fun `読んだ位置を想定していない例外で読めなかったスレッドは、位置を保存しない`() =
        runViewModelTest {
            val positions = failingPositions(IllegalStateException("想定外"))
            val viewModel = openedWithoutPosition(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 1, readUpTo = 1))
            viewModel.savePosition()

            assertEquals(emptyList<Triple<String, String, ReadingPosition>>(), positions.saved)
        }

    @Test
    fun `読んだ位置の想定していない例外の知らせは、出し終えたら消す`() =
        runViewModelTest {
            val viewModel = openedWithoutPosition(failingPositions(IllegalStateException("想定外")))

            viewModel.unknownErrorShown()
            runCurrent()

            assertEquals(false, success(viewModel).unknownError)
        }

    @Test
    fun `更新を始めるときに、読んだ位置の知らせを消し、位置は読み直さない`() =
        runViewModelTest {
            val positions = failingPositions(IllegalStateException("想定外"))
            val viewModel = openedWithoutPosition(positions)

            viewModel.update()
            runCurrent()

            assertEquals(false, success(viewModel).unknownError)
            repository.updateResult.complete(Result.success(loaded))
            advanceUntilIdle()
            assertEquals(false, success(viewModel).unknownError)
            assertEquals(1, positions.requestedLoads.size)
        }

    @Test
    fun `読めなかった画面の更新で開けたときも、位置の想定していない例外は、レスを出して知らせ、保存しない`() =
        runViewModelTest {
            val positions = failingPositions(IllegalStateException("想定外"))
            repository.boardThreadResult.complete(fetchFailure())
            val viewModel = newViewModel(positions)
            viewModel.update()
            repository.updateResult.complete(Result.success(loaded))
            advanceUntilIdle()

            assertEquals(loaded.thread.posts, success(viewModel).posts)
            assertEquals(true, success(viewModel).unknownError)
            assertEquals(false, success(viewModel).isUpdating)
            viewModel.positionShown(ReadingPosition(lastViewed = 1, readUpTo = 1))
            viewModel.savePosition()
            assertEquals(emptyList<Triple<String, String, ReadingPosition>>(), positions.saved)
        }

    @Test
    fun `読んだ位置の読み込みの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val viewModel = openedWithoutPosition(failingPositions(CancellationException("取り消し")))

            assertEquals(ThreadUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `失敗の結果が想定した型でないときは、ログに残す`() =
        runViewModelTest {
            opened(Result.failure(IllegalStateException("想定外")))

            assertEquals(listOf("スレッドの読み込み" to "想定外"), log.messages())
        }

    @Test
    fun `想定した失敗は、ログに残さない`() =
        runViewModelTest {
            val viewModel = opened(fetchFailure())
            repository.updateResult.complete(fetchFailure())
            viewModel.update()
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `最初の読み込みの結果に入った取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val viewModel = opened(Result.failure(CancellationException("取り消し")))

            assertEquals(ThreadUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `出しているスレッドの更新の想定していない例外は、レスを残して知らせ、もう一度更新できる`() =
        runViewModelTest {
            val viewModel = opened(Result.success(loaded))
            viewModel.update()
            advanceUntilIdle()

            repository.updateResult.completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(loaded.thread.posts, success(viewModel).posts)
            assertEquals(false, success(viewModel).isUpdating)
            assertEquals(UpdateNotice.Failed(ThreadLoadFailure.Unknown), success(viewModel).updateNotice)
            assertEquals(listOf("スレッドの更新" to "想定外"), log.messages())
            viewModel.update()
            advanceUntilIdle()
            assertEquals(2, repository.requestedUpdates.size)
        }

    @Test
    fun `読めなかった画面の更新の想定していない例外は、不明な問題のエラーにして、もう一度更新できる`() =
        runViewModelTest {
            val viewModel = opened(fetchFailure())
            viewModel.update()
            advanceUntilIdle()

            repository.updateResult.completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.Unknown), viewModel.uiState.value)
            viewModel.update()
            advanceUntilIdle()
            assertEquals(2, repository.requestedUpdates.size)
        }

    @Test
    fun `更新の結果に入った取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val viewModel = opened(Result.success(loaded))
            repository.updateResult.complete(Result.failure(CancellationException("取り消し")))

            viewModel.update()
            advanceUntilIdle()

            assertEquals(true, success(viewModel).isUpdating)
            assertEquals(null, success(viewModel).updateNotice)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }
}
