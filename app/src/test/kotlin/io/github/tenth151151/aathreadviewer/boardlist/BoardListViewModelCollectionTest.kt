package io.github.tenth151151.aathreadviewer.boardlist

import androidx.lifecycle.SavedStateHandle
import io.github.tenth151151.aathreadviewer.data.Board
import io.github.tenth151151.aathreadviewer.data.BoardListLoadException
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.FakeBoardRepository
import io.github.tenth151151.aathreadviewer.data.RenameBoardResult
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import java.io.IOException

/** 一覧を集める時期と、集め直しの確かめ。 */
@OptIn(ExperimentalCoroutinesApi::class)
class BoardListViewModelCollectionTest {
    private val testDispatcher = StandardTestDispatcher()
    private val repository = FakeBoardRepository()
    private val url = "https://example.com/a/"
    private val oldBoards = listOf(Board(url, "A", BoardType.ZeroChannelPlus))
    private val newBoards = listOf(Board(url, "B", BoardType.ZeroChannelPlus))
    private val unreadable = BoardListState.LoadFailed(BoardListFailure.Unreadable)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    private fun viewModel(savedStateHandle: SavedStateHandle = SavedStateHandle()) =
        BoardListViewModel(repository, savedStateHandle, FakeUnknownErrorLog())

    // 集め始めて、流れた一覧の状態を values に並べる。返した Job を取り消すと、集めるのをやめる。
    private fun TestScope.collect(
        viewModel: BoardListViewModel,
        values: MutableList<BoardListState> = mutableListOf(),
    ): Job {
        val job =
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.uiState.collect { if (values.lastOrNull() != it.boards) values += it.boards }
            }
        runCurrent()
        return job
    }

    // 集めるのをやめて、上流が止まるまで待つ。
    private fun TestScope.stopCollecting(job: Job) {
        job.cancel()
        advanceTimeBy(5_001)
        runCurrent()
    }

    @Test
    fun `作っただけでは一覧を集めず、集め始めると集める`() =
        runViewModelTest {
            val viewModel = viewModel()
            advanceUntilIdle()
            assertEquals(0, repository.collectorCount)

            collect(viewModel)

            assertEquals(1, repository.collectorCount)
        }

    @Test
    fun `集める側がいなくなって5秒以内は集め続け、超えたらやめる`() =
        runViewModelTest {
            val job = collect(viewModel())

            job.cancel()
            advanceTimeBy(4_999)
            assertEquals(1, repository.collectorCount)

            advanceTimeBy(1)
            runCurrent()
            assertEquals(0, repository.collectorCount)
        }

    @Test
    fun `5秒を超えたあとに集め始めると、前の一覧を出したまま読み直して、新しい一覧に置き換える`() =
        runViewModelTest {
            val viewModel = viewModel()
            repository.emitBoards(oldBoards)
            stopCollecting(collect(viewModel))
            repository.resetBoards()
            val values = mutableListOf<BoardListState>()

            collect(viewModel, values)
            assertEquals(1, repository.collectorCount)
            assertEquals(BoardListState.Loaded(oldBoards), viewModel.uiState.value.boards)
            repository.emitBoards(newBoards)
            advanceUntilIdle()

            assertEquals(listOf(BoardListState.Loaded(oldBoards), BoardListState.Loaded(newBoards)), values)
        }

    @Test
    fun `読めなかった状態から5秒を超えて集め始めると、再試行なしで読み直す`() =
        runViewModelTest {
            val viewModel = viewModel()
            repository.failBoards(BoardListLoadException(IOException("読めない")))
            stopCollecting(collect(viewModel))
            repository.resetBoards()
            val values = mutableListOf<BoardListState>()

            collect(viewModel, values)
            assertEquals(1, repository.collectorCount)
            assertEquals(unreadable, viewModel.uiState.value.boards)
            repository.emitBoards(newBoards)
            advanceUntilIdle()

            assertEquals(listOf(unreadable, BoardListState.Loaded(newBoards)), values)
        }

    @Test
    fun `再試行したことがあるあとの読み直しでも、読み込み中に戻らない`() =
        runViewModelTest {
            val viewModel = viewModel()
            repository.failBoards(BoardListLoadException(IOException("読めない")))
            val job = collect(viewModel)
            repository.resetBoards()
            viewModel.retry()
            repository.emitBoards(oldBoards)
            advanceUntilIdle()
            stopCollecting(job)
            repository.resetBoards()
            val values = mutableListOf<BoardListState>()

            collect(viewModel, values)
            assertEquals(1, repository.collectorCount)
            assertEquals(BoardListState.Loaded(oldBoards), viewModel.uiState.value.boards)
            repository.emitBoards(newBoards)
            advanceUntilIdle()

            assertEquals(listOf(BoardListState.Loaded(oldBoards), BoardListState.Loaded(newBoards)), values)
        }

    @Test
    fun `戻したダイアログは、集める前のuiStateに出る`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle(mapOf(BoardListViewModel.ADD_DIALOG_OPEN_KEY to true))

            val viewModel = viewModel(savedStateHandle)

            assertEquals(BoardListUiState(addDialog = AddBoardDialogState()), viewModel.uiState.value)
        }

    @Test
    fun `一覧を読めなかったあと、集める側がいない間も、ダイアログの操作と断る確かめが働き、集め始めると出る`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = viewModel(savedStateHandle)
            repository.failBoards(BoardListLoadException(IOException("読めない")))
            stopCollecting(collect(viewModel))

            viewModel.openRenameDialog(url, "A")
            viewModel.openAddDialog()
            viewModel.renameBoard("B")
            viewModel.renameBoard("C")
            viewModel.closeRenameDialog()
            repository.renameResult.complete(RenameBoardResult.SaveFailed)
            advanceUntilIdle()

            assertEquals(listOf(url to "B"), repository.renamed)
            assertEquals(null, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
            assertEquals("rename", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
            assertEquals(0, repository.collectorCount)

            collect(viewModel)
            advanceUntilIdle()

            assertEquals(
                BoardListUiState(
                    boards = unreadable,
                    renameDialog = RenameBoardDialogState(url, "A", failure = RenameBoardFailure.SaveFailed),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `集める側がいない間に再試行したら、集め始めたときに読む`() =
        runViewModelTest {
            val viewModel = viewModel()
            repository.failBoards(BoardListLoadException(IOException("読めない")))
            stopCollecting(collect(viewModel))
            repository.resetBoards()
            repository.emitBoards(newBoards)

            viewModel.retry()
            advanceUntilIdle()
            assertEquals(0, repository.collectorCount)

            collect(viewModel)
            advanceUntilIdle()

            assertEquals(1, repository.collectorCount)
            assertEquals(BoardListState.Loaded(newBoards), viewModel.uiState.value.boards)
        }
}
