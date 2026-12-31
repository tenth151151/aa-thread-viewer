package io.github.tenth151151.aathreadviewer.boardlist

import androidx.lifecycle.SavedStateHandle
import io.github.tenth151151.aathreadviewer.data.AddBoardResult
import io.github.tenth151151.aathreadviewer.data.Board
import io.github.tenth151151.aathreadviewer.data.BoardListLoadException
import io.github.tenth151151.aathreadviewer.data.BoardRepository
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.DeleteBoardResult
import io.github.tenth151151.aathreadviewer.data.FakeBoardRepository
import io.github.tenth151151.aathreadviewer.data.RenameBoardResult
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class BoardListViewModelUnknownErrorTest {
    private val testDispatcher = StandardTestDispatcher()
    private val log = FakeUnknownErrorLog()
    private val url = "https://example.com/a/"
    private val boards = listOf(Board(url, "A", BoardType.ZeroChannelPlus))

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    // uiState は、集める側がいないと更新されないので、空の collector を付けて作る。
    private fun TestScope.collectedViewModel(
        repository: BoardRepository,
        savedStateHandle: SavedStateHandle,
        errorLog: UnknownErrorLog,
    ) = BoardListViewModel(repository, savedStateHandle, errorLog).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    private fun TestScope.viewModelAfterFailure(
        repository: FakeBoardRepository,
        cause: Throwable,
    ): BoardListViewModel {
        val viewModel = collectedViewModel(repository, SavedStateHandle(), log)
        advanceUntilIdle()
        repository.failBoards(cause)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `一覧の読み込みが想定していない例外で終わったら、不明な問題の状態にして、ログに残す`() =
        runViewModelTest {
            val viewModel = viewModelAfterFailure(FakeBoardRepository(), IllegalStateException("想定外"))

            assertEquals(BoardListState.LoadFailed(BoardListFailure.Unknown), viewModel.uiState.value.boards)
            assertEquals(listOf("板の一覧の読み込み" to "想定外"), log.messages())
        }

    @Test
    fun `一覧の読み込みが、BoardListLoadExceptionに包まれていないIOExceptionで終わったら、不明な問題の状態にして、ログに残す`() =
        runViewModelTest {
            val viewModel = viewModelAfterFailure(FakeBoardRepository(), IOException("包まれていない"))

            assertEquals(BoardListState.LoadFailed(BoardListFailure.Unknown), viewModel.uiState.value.boards)
            assertEquals(listOf("板の一覧の読み込み" to "包まれていない"), log.messages())
        }

    @Test
    fun `一覧のFlowを返す呼び出しが想定していない例外を投げたら、不明な問題の状態にして、ログに残す`() =
        runViewModelTest {
            val repository =
                object : BoardRepository by FakeBoardRepository() {
                    override fun observeBoards(): Flow<List<Board>> = throw IllegalStateException("想定外")
                }

            val viewModel = collectedViewModel(repository, SavedStateHandle(), log)
            advanceUntilIdle()

            assertEquals(BoardListState.LoadFailed(BoardListFailure.Unknown), viewModel.uiState.value.boards)
            assertEquals(listOf("板の一覧の読み込み" to "想定外"), log.messages())
        }

    @Test
    fun `一覧の読み込みの想定した失敗は、ログに残さない`() =
        runViewModelTest {
            viewModelAfterFailure(FakeBoardRepository(), BoardListLoadException(IOException("読めない")))

            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `一覧の読み込みの取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val viewModel = viewModelAfterFailure(FakeBoardRepository(), CancellationException("取り消し"))

            assertEquals(BoardListState.Loading, viewModel.uiState.value.boards)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }

    @Test
    fun `想定した失敗のあとの再試行は、読み込み中にしてから、一覧を集め直す`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = viewModelAfterFailure(repository, BoardListLoadException(IOException("読めない")))
            repository.resetBoards()

            viewModel.retry()
            runCurrent()
            assertEquals(BoardListState.Loading, viewModel.uiState.value.boards)
            repository.emitBoards(boards)
            advanceUntilIdle()

            assertEquals(BoardListState.Loaded(boards), viewModel.uiState.value.boards)
        }

    @Test
    fun `不明な問題のあとの再試行がまた失敗したら、また不明な問題になり、もう一度再試行できる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = viewModelAfterFailure(repository, IllegalStateException("想定外"))

            viewModel.retry()
            advanceUntilIdle()
            assertEquals(BoardListState.LoadFailed(BoardListFailure.Unknown), viewModel.uiState.value.boards)
            assertEquals(2, log.logged.size)

            repository.emitBoards(boards)
            viewModel.retry()
            advanceUntilIdle()
            assertEquals(BoardListState.Loaded(boards), viewModel.uiState.value.boards)
        }

    @Test
    fun `再試行を続けて呼んでも、一覧を集める処理は1つだけで、読めたあとの再試行は何もしない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = viewModelAfterFailure(repository, BoardListLoadException(IOException("読めない")))
            repository.emitBoards(boards)

            viewModel.retry()
            viewModel.retry()
            advanceUntilIdle()
            assertEquals(1, repository.collectorCount)

            repository.resetBoards()
            viewModel.retry()
            runCurrent()
            assertEquals(BoardListState.Loaded(boards), viewModel.uiState.value.boards)
            advanceUntilIdle()
            assertEquals(1, repository.collectorCount)
        }

    @Test
    fun `板を足すときの想定していない例外は、ダイアログを開いたまま不明な問題にして、もう一度足せる`() =
        runViewModelTest {
            val result = CompletableDeferred<AddBoardResult>()
            val repository = FakeBoardRepository(addResult = result)
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, log)
            viewModel.openAddDialog()
            viewModel.addBoard(url)

            result.completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(AddBoardDialogState(failure = AddBoardFailure.Unknown), viewModel.uiState.value.addDialog)
            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
            assertEquals(listOf("板の追加" to "想定外"), log.messages())
            viewModel.addBoard(url)
            advanceUntilIdle()
            assertEquals(listOf(url, url), repository.addedInputs)
        }

    @Test
    fun `表示名を変えるときの想定していない例外は、ダイアログを開いたまま不明な問題にして、もう一度変えられる`() =
        runViewModelTest {
            val result = CompletableDeferred<RenameBoardResult>()
            val repository = FakeBoardRepository(renameResult = result)
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, log)
            viewModel.openRenameDialog(url, "A")
            viewModel.renameBoard("B")

            result.completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(
                RenameBoardDialogState(url, "A", failure = RenameBoardFailure.Unknown),
                viewModel.uiState.value.renameDialog,
            )
            assertEquals(url, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_URL_KEY))
            assertEquals(listOf("板の表示名の変更" to "想定外"), log.messages())
            viewModel.renameBoard("B")
            advanceUntilIdle()
            assertEquals(2, repository.renamed.size)
        }

    @Test
    fun `板を消すときの想定していない例外は、ダイアログを開いたまま不明な問題にして、もう一度消せて、作り直されたあとは開き直さない`() =
        runViewModelTest {
            val result = CompletableDeferred<DeleteBoardResult>()
            val repository = FakeBoardRepository(deleteResult = result)
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, log)
            viewModel.openDeleteDialog(url, "A")
            viewModel.deleteBoard(true)

            result.completeExceptionally(IllegalStateException("想定外"))
            advanceUntilIdle()

            assertEquals(
                DeleteBoardDialogState(url, "A", failure = DeleteBoardFailure.Unknown),
                viewModel.uiState.value.deleteDialog,
            )
            assertNull(collectedViewModel(repository, savedStateHandle, log).uiState.value.deleteDialog)
            assertEquals(listOf("板の削除" to "想定外"), log.messages())
            viewModel.deleteBoard(true)
            advanceUntilIdle()
            assertEquals(2, repository.deleted.size)
        }

    @Test
    fun `板の追加、表示名の変更、削除の取り消しは、失敗にせず、ログにも残さない`() =
        runViewModelTest {
            val cancelled = CancellationException("取り消し")
            val repository =
                FakeBoardRepository(
                    addResult = CompletableDeferred<AddBoardResult>().apply { completeExceptionally(cancelled) },
                    renameResult = CompletableDeferred<RenameBoardResult>().apply { completeExceptionally(cancelled) },
                    deleteResult = CompletableDeferred<DeleteBoardResult>().apply { completeExceptionally(cancelled) },
                )
            val adding = collectedViewModel(repository, SavedStateHandle(), log)
            adding.openAddDialog()
            adding.addBoard(url)
            val renaming = collectedViewModel(repository, SavedStateHandle(), log)
            renaming.openRenameDialog(url, "A")
            renaming.renameBoard("B")
            val deleting = collectedViewModel(repository, SavedStateHandle(), log)
            deleting.openDeleteDialog(url, "A")
            deleting.deleteBoard(true)

            advanceUntilIdle()

            assertEquals(AddBoardDialogState(isAdding = true), adding.uiState.value.addDialog)
            assertEquals(RenameBoardDialogState(url, "A", isRenaming = true), renaming.uiState.value.renameDialog)
            assertEquals(DeleteBoardDialogState(url, "A", isDeleting = true), deleting.uiState.value.deleteDialog)
            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
        }
}
