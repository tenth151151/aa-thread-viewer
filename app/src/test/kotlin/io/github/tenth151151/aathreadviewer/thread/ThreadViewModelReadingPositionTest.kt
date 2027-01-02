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
class ThreadViewModelReadingPositionTest {
    private val testDispatcher = StandardTestDispatcher()
    private val boardUrl = "https://example.com/board/"
    private val threadKey = "1700000001"

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    private fun loaded(count: Int) =
        LoadedThread(DatThread(title = "題", posts = (1..count).map { Post.Readable(it, "n", "m", "d", "b$it") }), fileName = null)

    private fun found(
        lastViewed: Int,
        readUpTo: Int,
    ) = FakeReadingPositionRepository(CompletableDeferred(ReadingPositionResult.Found(ReadingPosition(lastViewed, readUpTo))))

    // ViewModel を作り、uiState を集め続ける。`stateIn` の StateFlow は、集める側がいないと value が変わらないため。
    private fun TestScope.newViewModel(
        source: ThreadSource,
        repository: FakeThreadRepository,
        positions: FakeReadingPositionRepository,
    ): ThreadViewModel {
        val viewModel = ThreadViewModel(source, repository, positions, FakeUnknownErrorLog())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    /** 板のスレッドを [count] 件のレスで開いて、読み終えた ViewModel を返す。 */
    private fun TestScope.opened(
        positions: FakeReadingPositionRepository,
        count: Int = 10,
        repository: FakeThreadRepository = FakeThreadRepository(),
    ): ThreadViewModel {
        val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository, positions)
        repository.boardThreadResult.complete(Result.success(loaded(count)))
        advanceUntilIdle()
        return viewModel
    }

    private fun success(viewModel: ThreadViewModel) = viewModel.uiState.value as ThreadUiState.Success

    // --- 開いたとき ---

    @Test
    fun `記録を読み終えるまで読み込み中で、最後に見ていた位置と、読んだところの次の線を持つ`() =
        runViewModelTest {
            val positions = FakeReadingPositionRepository(CompletableDeferred())
            val viewModel = opened(positions)

            assertEquals(ThreadUiState.Loading, viewModel.uiState.value)
            assertEquals(listOf(boardUrl to threadKey), positions.requestedLoads)

            positions.result.complete(ReadingPositionResult.Found(ReadingPosition(lastViewed = 3, readUpTo = 7)))
            advanceUntilIdle()

            assertEquals(3, success(viewModel).initialPosition)
            assertEquals(8, success(viewModel).unreadFrom)
        }

    @Test
    fun `記録がないときは、先頭から線なしで出す`() =
        runViewModelTest {
            val viewModel = opened(FakeReadingPositionRepository())

            assertEquals(1, success(viewModel).initialPosition)
            assertEquals(null, success(viewModel).unreadFrom)
        }

    @Test
    fun `未読がないときは線を出さない`() =
        runViewModelTest {
            val viewModel = opened(found(lastViewed = 4, readUpTo = 10))

            assertEquals(null, success(viewModel).unreadFrom)
        }

    @Test
    fun `読んだところが 0 のときは線を出さない`() =
        runViewModelTest {
            val viewModel = opened(found(lastViewed = 1, readUpTo = 0))

            assertEquals(null, success(viewModel).unreadFrom)
        }

    @Test
    fun `記録の番号がレスの数より大きいときは、レスの数に丸める`() =
        runViewModelTest {
            val viewModel = opened(found(lastViewed = 30, readUpTo = 30))

            assertEquals(10, success(viewModel).initialPosition)
            assertEquals(null, success(viewModel).unreadFrom)
        }

    @Test
    fun `端末の dat では記録を読まず、画面から位置を受けても保存しない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = newViewModel(ThreadSource.LocalDat("content://example/thread.dat"), repository, positions)
            repository.result.complete(Result.success(loaded(10)))
            advanceUntilIdle()

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 5))
            viewModel.savePosition()
            runCurrent()

            assertEquals(1, success(viewModel).initialPosition)
            assertEquals(null, success(viewModel).unreadFrom)
            assertEquals(emptyList<Pair<String, String>>(), positions.requestedLoads)
            assertEquals(emptyList<Triple<String, String, ReadingPosition>>(), positions.saved)
        }

    // --- 保存 ---

    private fun savedValues(positions: FakeReadingPositionRepository) = positions.saved.map { it.third }

    @Test
    fun `画面から位置を受けただけでは保存せず、保存の操作で最後に受けた位置を保存する`() =
        runViewModelTest {
            val positions = FakeReadingPositionRepository()
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            viewModel.positionShown(ReadingPosition(lastViewed = 3, readUpTo = 5))
            assertEquals(emptyList<Triple<String, String, ReadingPosition>>(), positions.saved)
            viewModel.savePosition()

            assertEquals(listOf(Triple(boardUrl, threadKey, ReadingPosition(3, 5, datPostCount = 10))), positions.saved)
        }

    @Test
    fun `上に戻っても、読んだところは小さくしない`() =
        runViewModelTest {
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 1, readUpTo = 2))
            viewModel.savePosition()

            assertEquals(listOf(ReadingPosition(1, 7, datPostCount = 10)), savedValues(positions))
        }

    @Test
    fun `画面から位置を受ける前は保存しない`() =
        runViewModelTest {
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = opened(positions)

            viewModel.savePosition()

            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
        }

    @Test
    fun `前に保存した位置と同じときは、続けて保存しない`() =
        runViewModelTest {
            val positions = FakeReadingPositionRepository()
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            viewModel.savePosition()
            viewModel.savePosition()
            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 3))
            viewModel.savePosition()

            assertEquals(listOf(ReadingPosition(2, 4, datPostCount = 10)), savedValues(positions))
        }

    @Test
    fun `読み終える前に受けた位置は保存しない`() =
        runViewModelTest {
            val positions = FakeReadingPositionRepository(CompletableDeferred())
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            viewModel.savePosition()

            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
        }

    @Test
    fun `レスの数より大きい読んだところは、丸めてから保存に使う`() =
        runViewModelTest {
            val positions = found(lastViewed = 30, readUpTo = 30)
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 8, readUpTo = 9))
            viewModel.savePosition()

            assertEquals(listOf(ReadingPosition(8, 10, datPostCount = 10)), savedValues(positions))
        }

    @Test
    fun `位置が記録と同じでも、記録にレス数がなければ、レス数を入れて保存する`() =
        runViewModelTest {
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 3, readUpTo = 7))
            viewModel.savePosition()

            assertEquals(listOf(ReadingPosition(3, 7, datPostCount = 10)), savedValues(positions))
        }

    @Test
    fun `位置もレス数も記録と同じときは、保存しない`() =
        runViewModelTest {
            val positions =
                FakeReadingPositionRepository(
                    CompletableDeferred(ReadingPositionResult.Found(ReadingPosition(3, 7, datPostCount = 10))),
                )
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 3, readUpTo = 7))
            viewModel.savePosition()

            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
        }

    @Test
    fun `更新でレスが増えたあと、新しい位置を受けずに保存しても、新しいレス数で保存する`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = FakeReadingPositionRepository()
            val viewModel = opened(positions, repository = repository)
            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            viewModel.savePosition()

            update(viewModel, repository, Result.success(loaded(12)))
            viewModel.savePosition()
            viewModel.savePosition()

            assertEquals(
                listOf(ReadingPosition(2, 4, datPostCount = 10), ReadingPosition(2, 4, datPostCount = 12)),
                savedValues(positions),
            )
        }

    // --- 読めなかったとき ---

    private fun unreadable() = FakeReadingPositionRepository(CompletableDeferred(ReadingPositionResult.Unreadable))

    @Test
    fun `記録を読めなかったときは、記録がないときと同じに出し、保存しない`() =
        runViewModelTest {
            val positions = unreadable()
            val viewModel = opened(positions)

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            viewModel.savePosition()
            runCurrent()

            assertEquals(1, success(viewModel).initialPosition)
            assertEquals(null, success(viewModel).unreadFrom)
            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
        }

    // --- 更新 ---

    private fun TestScope.update(
        viewModel: ThreadViewModel,
        repository: FakeThreadRepository,
        result: Result<LoadedThread>,
    ) {
        repository.updateResult = CompletableDeferred(result)
        viewModel.update()
        advanceUntilIdle()
    }

    private val updateFailure = Result.failure<LoadedThread>(ThreadLoadException(ThreadLoadFailure.FetchFailed, "失敗"))

    @Test
    fun `位置を受けても線は動かず、更新が成功すると読んだところの次に決め直す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = opened(found(lastViewed = 3, readUpTo = 7), repository = repository)

            viewModel.positionShown(ReadingPosition(lastViewed = 8, readUpTo = 9))
            runCurrent()
            assertEquals(8, success(viewModel).unreadFrom)
            update(viewModel, repository, Result.success(loaded(12)))

            assertEquals(10, success(viewModel).unreadFrom)
            assertEquals(3, success(viewModel).initialPosition)
        }

    @Test
    fun `新しいレスがない更新でも線を決め直し、全部読んでいれば消す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = opened(found(lastViewed = 3, readUpTo = 7), repository = repository)

            viewModel.positionShown(ReadingPosition(lastViewed = 8, readUpTo = 10))
            update(viewModel, repository, Result.success(loaded(10)))

            assertEquals(null, success(viewModel).unreadFrom)
        }

    @Test
    fun `更新に失敗したときは線を変えない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = opened(found(lastViewed = 3, readUpTo = 7), repository = repository)

            viewModel.positionShown(ReadingPosition(lastViewed = 8, readUpTo = 9))
            update(viewModel, repository, updateFailure)

            assertEquals(8, success(viewModel).unreadFrom)
        }

    @Test
    fun `更新でレスが減ったときは、読んだところをレスの数に丸める`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = opened(positions, repository = repository)

            update(viewModel, repository, Result.success(loaded(5)))
            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 2))
            viewModel.savePosition()
            runCurrent()

            assertEquals(null, success(viewModel).unreadFrom)
            assertEquals(listOf(ReadingPosition(2, 5, datPostCount = 5)), savedValues(positions))
        }

    @Test
    fun `記録を読めなかったときも、更新のあとの線は画面の中の読んだところで決め、保存しない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = unreadable()
            val viewModel = opened(positions, repository = repository)

            viewModel.positionShown(ReadingPosition(lastViewed = 2, readUpTo = 4))
            update(viewModel, repository, Result.success(loaded(12)))
            viewModel.savePosition()
            runCurrent()

            assertEquals(5, success(viewModel).unreadFrom)
            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
            assertEquals(1, positions.requestedLoads.size)
        }

    @Test
    fun `読めなかった画面から更新で読めたときは、記録を読んで、開いたときと同じに出して保存する`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = found(lastViewed = 3, readUpTo = 7)
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository, positions)
            repository.boardThreadResult.complete(updateFailure)
            advanceUntilIdle()
            assertEquals(emptyList<Pair<String, String>>(), positions.requestedLoads)

            update(viewModel, repository, Result.success(loaded(10)))

            assertEquals(3, success(viewModel).initialPosition)
            assertEquals(8, success(viewModel).unreadFrom)
            viewModel.positionShown(ReadingPosition(lastViewed = 4, readUpTo = 6))
            viewModel.savePosition()
            assertEquals(listOf(ReadingPosition(4, 7, datPostCount = 10)), savedValues(positions))
        }

    @Test
    fun `読めなかった画面から更新で読めたときは、記録を読み終えるまで更新の途中のままで、2 回目の更新を断る`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = FakeReadingPositionRepository(CompletableDeferred())
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository, positions)
            repository.boardThreadResult.complete(updateFailure)
            advanceUntilIdle()

            update(viewModel, repository, Result.success(loaded(10)))
            assertEquals(listOf(boardUrl to threadKey), positions.requestedLoads)
            assertEquals(ThreadUiState.Error(ThreadLoadFailure.FetchFailed, isUpdating = true), viewModel.uiState.value)
            viewModel.update()
            advanceUntilIdle()

            assertEquals(listOf(boardUrl to threadKey), repository.requestedUpdates)
            positions.result.complete(ReadingPositionResult.Found(ReadingPosition(lastViewed = 3, readUpTo = 7)))
            advanceUntilIdle()
            assertEquals(3, success(viewModel).initialPosition)
            assertEquals(false, success(viewModel).isUpdating)
        }

    @Test
    fun `読めなかった画面から更新で読めたときに記録を読めなければ、保存しない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val positions = unreadable()
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository, positions)
            repository.boardThreadResult.complete(updateFailure)
            advanceUntilIdle()

            update(viewModel, repository, Result.success(loaded(10)))
            assertEquals(1, positions.requestedLoads.size)
            viewModel.positionShown(ReadingPosition(lastViewed = 4, readUpTo = 6))
            viewModel.savePosition()

            assertEquals(emptyList<ReadingPosition>(), savedValues(positions))
        }
}
