package io.github.tenth151151.aathreadviewer.boardlist

import androidx.lifecycle.SavedStateHandle
import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.data.AddBoardResult
import io.github.tenth151151.aathreadviewer.data.Board
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.FakeBoardRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class BoardListViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun runViewModelTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher, testBody = block)

    @Test
    fun `一覧が届くまでは読み込み中で、届いたら板の一覧になる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())

            advanceUntilIdle()
            assertEquals(BoardListState.Loading, viewModel.uiState.value.boards)

            val boards = listOf(Board("https://example.com/a/", "A", BoardType.ZeroChannelPlus))
            repository.emitBoards(boards)
            advanceUntilIdle()
            assertEquals(BoardListState.Loaded(boards), viewModel.uiState.value.boards)

            repository.emitBoards(emptyList())
            advanceUntilIdle()
            assertEquals(BoardListState.Loaded(emptyList()), viewModel.uiState.value.boards)
        }

    @Test
    fun `足すダイアログは、開くと出て、閉じると消える`() =
        runViewModelTest {
            val viewModel = BoardListViewModel(FakeBoardRepository(), SavedStateHandle())
            assertEquals(null, viewModel.uiState.value.addDialog)

            viewModel.openAddDialog()
            assertEquals(AddBoardDialogState(), viewModel.uiState.value.addDialog)

            viewModel.closeAddDialog()
            assertEquals(null, viewModel.uiState.value.addDialog)
        }

    @Test
    fun `足している間は足している途中になり、足せたらダイアログが閉じる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())
            viewModel.openAddDialog()

            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()
            assertEquals(AddBoardDialogState(isAdding = true), viewModel.uiState.value.addDialog)
            assertEquals(listOf("https://example.com/a/"), repository.addedInputs)

            repository.addResult.complete(AddBoardResult.Added)
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.addDialog)
        }

    @Test
    fun `足すダイアログを開くと、開いたことを保存する`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(FakeBoardRepository(), savedStateHandle)

            viewModel.openAddDialog()

            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `足すダイアログを閉じると、閉じたことを保存する`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(FakeBoardRepository(), savedStateHandle)
            viewModel.openAddDialog()

            viewModel.closeAddDialog()

            assertEquals(false, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `板を足せてダイアログが閉じたときは、閉じたことを保存する`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(repository, savedStateHandle)
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")

            repository.addResult.complete(AddBoardResult.Added)
            advanceUntilIdle()

            assertEquals(false, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `足せなかったときは、ダイアログが開いたままなので、開いたことを保存したままにする`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(repository, savedStateHandle)
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")

            repository.addResult.complete(AddBoardResult.NotHttps)
            advanceUntilIdle()

            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `開いたことを示す値を持つ SavedStateHandle で作ると、足している途中でも理由もない開いたダイアログで始まる`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle(mapOf(BoardListViewModel.ADD_DIALOG_OPEN_KEY to true))

            val viewModel = BoardListViewModel(FakeBoardRepository(), savedStateHandle)

            assertEquals(AddBoardDialogState(), viewModel.uiState.value.addDialog)
        }

    @Test
    fun `閉じたことを示す値を持つ SavedStateHandle で作ると、ダイアログは閉じて始まる`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle(mapOf(BoardListViewModel.ADD_DIALOG_OPEN_KEY to false))

            val viewModel = BoardListViewModel(FakeBoardRepository(), savedStateHandle)

            assertEquals(null, viewModel.uiState.value.addDialog)
        }

    @Test
    fun `足せなかったときは、ダイアログを開いたまま、理由を出す`() =
        runViewModelTest {
            val expected =
                mapOf(
                    AddBoardResult.AlreadyAdded to AddBoardFailure.AlreadyAdded,
                    AddBoardResult.NotHttps to AddBoardFailure.NotHttps,
                    AddBoardResult.Unreadable to AddBoardFailure.Unreadable,
                    AddBoardResult.SaveFailed to AddBoardFailure.SaveFailed,
                )
            for ((result, failure) in expected) {
                val repository = FakeBoardRepository()
                val viewModel = BoardListViewModel(repository, SavedStateHandle())
                viewModel.openAddDialog()
                viewModel.addBoard("http://example.com/a/")

                repository.addResult.complete(result)
                advanceUntilIdle()

                assertEquals(AddBoardDialogState(isAdding = false, failure = failure), viewModel.uiState.value.addDialog)
            }
        }

    @Test
    fun `足している途中は、足す操作を重ねて受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            viewModel.addBoard("https://example.com/b/")
            advanceUntilIdle()

            assertEquals(listOf("https://example.com/a/"), repository.addedInputs)
        }

    @Test
    fun `足している途中は、閉じる操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(repository, savedStateHandle)
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            viewModel.closeAddDialog()

            assertEquals(AddBoardDialogState(isAdding = true), viewModel.uiState.value.addDialog)
            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `ダイアログを開いていないときは、足す操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())

            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            assertEquals(emptyList<String>(), repository.addedInputs)
            assertEquals(null, viewModel.uiState.value.addDialog)
        }

    @Test
    fun `足している途中は、ダイアログを開く操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = BoardListViewModel(repository, savedStateHandle)
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            // 保存した値が書き換わらないことを見分けられるよう、値を変えてから操作する。
            savedStateHandle[BoardListViewModel.ADD_DIALOG_OPEN_KEY] = false

            viewModel.openAddDialog()

            assertEquals(AddBoardDialogState(isAdding = true), viewModel.uiState.value.addDialog)
            assertEquals(false, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `理由を出しているときも、ダイアログを開く操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())
            viewModel.openAddDialog()
            viewModel.addBoard("http://example.com/a/")
            repository.addResult.complete(AddBoardResult.NotHttps)
            advanceUntilIdle()

            viewModel.openAddDialog()

            assertEquals(AddBoardDialogState(failure = AddBoardFailure.NotHttps), viewModel.uiState.value.addDialog)
        }

    @Test
    fun `一覧の読み込みが IOException で終わったときは、一覧を読めなかった状態になる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())
            advanceUntilIdle()

            repository.failBoards(IOException("読めない"))
            advanceUntilIdle()

            assertEquals(BoardListState.LoadFailed, viewModel.uiState.value.boards)
        }

    @Test
    fun `一覧の読み込みが SQLiteException で終わったときは、一覧を読めなかった状態になる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = BoardListViewModel(repository, SavedStateHandle())
            advanceUntilIdle()

            repository.failBoards(SQLiteException("読めない"))
            advanceUntilIdle()

            assertEquals(BoardListState.LoadFailed, viewModel.uiState.value.boards)
        }

    @Test
    fun `一覧の読み込みが IOException と SQLiteException 以外で終わったときは、一覧を読めなかった状態にせず、例外を捕まえない`() {
        val repository = FakeBoardRepository()
        var boardsAfterFailure: BoardListState? = null

        // viewModelScope で捕まえない例外は、runTest が最後に投げ直す。
        val thrown =
            assertThrows(IllegalStateException::class.java) {
                runViewModelTest {
                    val viewModel = BoardListViewModel(repository, SavedStateHandle())
                    advanceUntilIdle()

                    repository.failBoards(IllegalStateException("想定外"))
                    advanceUntilIdle()

                    boardsAfterFailure = viewModel.uiState.value.boards
                }
            }

        assertEquals("想定外", thrown.message)
        assertEquals(BoardListState.Loading, boardsAfterFailure)
    }
}
