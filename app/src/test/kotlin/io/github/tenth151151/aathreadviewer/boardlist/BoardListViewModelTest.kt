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

    // uiState は、集める側がいないと更新されないので、空の collector を付けて作る。
    private fun TestScope.collectedViewModel(
        repository: BoardRepository,
        savedStateHandle: SavedStateHandle,
        errorLog: UnknownErrorLog,
    ) = BoardListViewModel(repository, savedStateHandle, errorLog).also { viewModel ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
    }

    @Test
    fun `一覧が届くまでは読み込み中で、届いたら板の一覧になる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())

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
            val viewModel = collectedViewModel(FakeBoardRepository(), SavedStateHandle(), FakeUnknownErrorLog())
            assertEquals(null, viewModel.uiState.value.addDialog)

            viewModel.openAddDialog()
            runCurrent()
            assertEquals(AddBoardDialogState(), viewModel.uiState.value.addDialog)

            viewModel.closeAddDialog()
            runCurrent()
            assertEquals(null, viewModel.uiState.value.addDialog)
        }

    @Test
    fun `足している間は足している途中になり、足せたらダイアログが閉じる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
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
            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())

            viewModel.openAddDialog()

            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `足すダイアログを閉じると、閉じたことを保存する`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())
            viewModel.openAddDialog()

            viewModel.closeAddDialog()

            assertEquals(false, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `板を足せてダイアログが閉じたときは、閉じたことを保存する`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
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
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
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

            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())

            assertEquals(AddBoardDialogState(), viewModel.uiState.value.addDialog)
        }

    @Test
    fun `閉じたことを示す値を持つ SavedStateHandle で作ると、ダイアログは閉じて始まる`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle(mapOf(BoardListViewModel.ADD_DIALOG_OPEN_KEY to false))

            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())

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
                val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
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
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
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
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            viewModel.closeAddDialog()

            runCurrent()
            assertEquals(AddBoardDialogState(isAdding = true), viewModel.uiState.value.addDialog)
            assertEquals(true, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `ダイアログを開いていないときは、足す操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())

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
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openAddDialog()
            viewModel.addBoard("https://example.com/a/")
            advanceUntilIdle()

            // 保存した値が書き換わらないことを見分けられるよう、値を変えてから操作する。
            savedStateHandle[BoardListViewModel.ADD_DIALOG_OPEN_KEY] = false

            viewModel.openAddDialog()

            runCurrent()
            assertEquals(AddBoardDialogState(isAdding = true), viewModel.uiState.value.addDialog)
            assertEquals(false, savedStateHandle.get<Boolean>(BoardListViewModel.ADD_DIALOG_OPEN_KEY))
        }

    @Test
    fun `理由を出しているときも、ダイアログを開く操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            viewModel.openAddDialog()
            viewModel.addBoard("http://example.com/a/")
            repository.addResult.complete(AddBoardResult.NotHttps)
            advanceUntilIdle()

            viewModel.openAddDialog()

            runCurrent()
            assertEquals(AddBoardDialogState(failure = AddBoardFailure.NotHttps), viewModel.uiState.value.addDialog)
        }

    @Test
    fun `一覧の読み込みが BoardListLoadException で終わったときは、一覧を読めなかった状態になる`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            advanceUntilIdle()

            repository.failBoards(BoardListLoadException(IOException("読めない")))
            advanceUntilIdle()

            assertEquals(BoardListState.LoadFailed(BoardListFailure.Unreadable), viewModel.uiState.value.boards)
        }

    private val url = "https://example.com/a/"

    private fun savedDialog(
        kind: String,
        url: String = this.url,
        name: String = "A",
    ) = SavedStateHandle(
        mapOf(
            BoardListViewModel.BOARD_DIALOG_KIND_KEY to kind,
            BoardListViewModel.BOARD_DIALOG_URL_KEY to url,
            BoardListViewModel.BOARD_DIALOG_NAME_KEY to name,
        ),
    )

    @Test
    fun `名前を変えるダイアログは、板を指して開くと出て、閉じると消える`() =
        runViewModelTest {
            val viewModel = collectedViewModel(FakeBoardRepository(), SavedStateHandle(), FakeUnknownErrorLog())

            viewModel.openRenameDialog(url, "A")
            runCurrent()
            assertEquals(RenameBoardDialogState(url, "A"), viewModel.uiState.value.renameDialog)

            viewModel.closeRenameDialog()
            runCurrent()
            assertEquals(null, viewModel.uiState.value.renameDialog)
        }

    @Test
    fun `消すダイアログは、板を指して開くと出て、閉じると消える`() =
        runViewModelTest {
            val viewModel = collectedViewModel(FakeBoardRepository(), SavedStateHandle(), FakeUnknownErrorLog())

            viewModel.openDeleteDialog(url, "A")
            runCurrent()
            assertEquals(DeleteBoardDialogState(url, "A"), viewModel.uiState.value.deleteDialog)

            viewModel.closeDeleteDialog()
            runCurrent()
            assertEquals(null, viewModel.uiState.value.deleteDialog)
        }

    @Test
    fun `ダイアログを1つ開いているときは、ほかのダイアログを開く操作を受けない`() =
        runViewModelTest {
            val viewModel = collectedViewModel(FakeBoardRepository(), SavedStateHandle(), FakeUnknownErrorLog())
            viewModel.openRenameDialog(url, "A")

            viewModel.openDeleteDialog(url, "A")
            viewModel.openAddDialog()
            viewModel.openRenameDialog("https://example.com/b/", "B")

            runCurrent()
            assertEquals(BoardListUiState(renameDialog = RenameBoardDialogState(url, "A")), viewModel.uiState.value)

            viewModel.closeRenameDialog()
            viewModel.openDeleteDialog(url, "A")
            viewModel.openRenameDialog(url, "A")
            viewModel.openAddDialog()
            viewModel.openDeleteDialog("https://example.com/b/", "B")

            runCurrent()
            assertEquals(BoardListUiState(deleteDialog = DeleteBoardDialogState(url, "A")), viewModel.uiState.value)

            viewModel.closeDeleteDialog()
            viewModel.openAddDialog()
            viewModel.openRenameDialog(url, "A")
            viewModel.openDeleteDialog(url, "A")

            runCurrent()
            assertEquals(BoardListUiState(addDialog = AddBoardDialogState()), viewModel.uiState.value)
        }

    @Test
    fun `一覧を読めていて、その板がないときは、名前を変えるダイアログも消すダイアログも開かず、保存もしない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            repository.emitBoards(listOf(Board("https://example.com/b/", "B", BoardType.ZeroChannelPlus)))
            advanceUntilIdle()

            viewModel.openRenameDialog(url, "A")
            runCurrent()
            assertEquals(null, viewModel.uiState.value.renameDialog)
            assertEquals(emptySet<String>(), savedStateHandle.keys())

            viewModel.openDeleteDialog(url, "A")
            runCurrent()
            assertEquals(null, viewModel.uiState.value.deleteDialog)
            assertEquals(emptySet<String>(), savedStateHandle.keys())
        }

    @Test
    fun `一覧を読めていて、その板があるときは、名前を変えるダイアログも消すダイアログも開く`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            repository.emitBoards(listOf(Board(url, "A", BoardType.ZeroChannelPlus)))
            advanceUntilIdle()

            viewModel.openRenameDialog(url, "A")
            runCurrent()
            assertEquals(RenameBoardDialogState(url, "A"), viewModel.uiState.value.renameDialog)

            viewModel.closeRenameDialog()
            viewModel.openDeleteDialog(url, "A")
            runCurrent()
            assertEquals(DeleteBoardDialogState(url, "A"), viewModel.uiState.value.deleteDialog)
        }

    @Test
    fun `一覧を読めなかったときは、名前を変えるダイアログも消すダイアログも開く`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            repository.failBoards(BoardListLoadException(IOException("読めない")))
            advanceUntilIdle()

            viewModel.openRenameDialog(url, "A")
            runCurrent()
            assertEquals(RenameBoardDialogState(url, "A"), viewModel.uiState.value.renameDialog)

            viewModel.closeRenameDialog()
            viewModel.openDeleteDialog(url, "A")
            runCurrent()
            assertEquals(DeleteBoardDialogState(url, "A"), viewModel.uiState.value.deleteDialog)
        }

    @Test
    fun `名前を変えるダイアログを開くと、種類と板を保存し、閉じると保存を消す`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())

            viewModel.openRenameDialog(url, "A")
            assertEquals("rename", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
            assertEquals(url, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_URL_KEY))
            assertEquals("A", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_NAME_KEY))

            viewModel.closeRenameDialog()
            assertEquals(null, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `消すダイアログを開くと、種類と板を保存し、閉じると保存を消す`() =
        runViewModelTest {
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(FakeBoardRepository(), savedStateHandle, FakeUnknownErrorLog())

            viewModel.openDeleteDialog(url, "A")
            assertEquals("delete", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
            assertEquals(url, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_URL_KEY))
            assertEquals("A", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_NAME_KEY))

            viewModel.closeDeleteDialog()
            assertEquals(null, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `保存した名前を変えるダイアログの値で作ると、途中でも理由もない同じダイアログで始まる`() =
        runViewModelTest {
            val viewModel = collectedViewModel(FakeBoardRepository(), savedDialog("rename", name = "名前"), FakeUnknownErrorLog())

            assertEquals(RenameBoardDialogState(url, "名前"), viewModel.uiState.value.renameDialog)
            assertEquals(null, viewModel.uiState.value.deleteDialog)
        }

    @Test
    fun `保存した消すダイアログの値で作ると、途中でも理由もない同じダイアログで始まる`() =
        runViewModelTest {
            val viewModel = collectedViewModel(FakeBoardRepository(), savedDialog("delete", name = "名前"), FakeUnknownErrorLog())

            assertEquals(DeleteBoardDialogState(url, "名前"), viewModel.uiState.value.deleteDialog)
            assertEquals(null, viewModel.uiState.value.renameDialog)
        }

    @Test
    fun `保存した値が足りないときや種類が分からないときは、ダイアログを開かずに始まる`() =
        runViewModelTest {
            val unknown = collectedViewModel(FakeBoardRepository(), savedDialog("other"), FakeUnknownErrorLog())
            val noUrl =
                collectedViewModel(
                    FakeBoardRepository(),
                    SavedStateHandle(
                        mapOf(BoardListViewModel.BOARD_DIALOG_KIND_KEY to "rename"),
                    ),
                    FakeUnknownErrorLog(),
                )

            assertEquals(BoardListUiState(), unknown.uiState.value)
            assertEquals(BoardListUiState(), noUrl.uiState.value)
        }

    @Test
    fun `名前を変えている間は変えている途中になり、変えられたらダイアログが閉じて保存も消える`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openRenameDialog(url, "A")

            viewModel.renameBoard(" 新しい ")
            advanceUntilIdle()
            assertEquals(RenameBoardDialogState(url, "A", isRenaming = true), viewModel.uiState.value.renameDialog)
            assertEquals(listOf(url to " 新しい "), repository.renamed)

            repository.renameResult.complete(RenameBoardResult.Renamed)
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.renameDialog)
            assertEquals(null, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `名前を変えられなかったときは、ダイアログを開いたまま、理由を出し、保存は残す`() =
        runViewModelTest {
            val expected =
                mapOf(
                    RenameBoardResult.EmptyName to RenameBoardFailure.EmptyName,
                    RenameBoardResult.SaveFailed to RenameBoardFailure.SaveFailed,
                )
            for ((result, failure) in expected) {
                val repository = FakeBoardRepository()
                val savedStateHandle = SavedStateHandle()
                val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
                viewModel.openRenameDialog(url, "A")
                viewModel.renameBoard("")

                repository.renameResult.complete(result)
                advanceUntilIdle()

                assertEquals(RenameBoardDialogState(url, "A", failure = failure), viewModel.uiState.value.renameDialog)
                assertEquals("rename", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
            }
        }

    @Test
    fun `名前を変えている途中は、変える操作も閉じる操作も受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openRenameDialog(url, "A")
            viewModel.renameBoard("B")
            advanceUntilIdle()

            viewModel.renameBoard("C")
            viewModel.closeRenameDialog()
            advanceUntilIdle()

            assertEquals(listOf(url to "B"), repository.renamed)
            assertEquals(RenameBoardDialogState(url, "A", isRenaming = true), viewModel.uiState.value.renameDialog)
            assertEquals("rename", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `名前を変えるダイアログを開いていないときは、変える操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())

            viewModel.renameBoard("B")
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, String>>(), repository.renamed)
            assertEquals(BoardListUiState(), viewModel.uiState.value)
        }

    @Test
    fun `消している間は消している途中になり、消せたらダイアログが閉じて保存も消える`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")

            viewModel.deleteBoard(deleteData = true)
            advanceUntilIdle()
            assertEquals(DeleteBoardDialogState(url, "A", isDeleting = true), viewModel.uiState.value.deleteDialog)
            assertEquals(listOf(url to true), repository.deleted)

            repository.deleteResult.complete(DeleteBoardResult.Deleted)
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.deleteDialog)
            assertEquals(null, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `データを消さない指定は、そのまま Repository に渡す`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")

            viewModel.deleteBoard(deleteData = false)
            advanceUntilIdle()

            assertEquals(listOf(url to false), repository.deleted)
        }

    @Test
    fun `消せなかったときは、ダイアログを開いたまま、理由を出し、保存は残す`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")
            viewModel.deleteBoard(deleteData = true)

            repository.deleteResult.complete(DeleteBoardResult.Failed)
            advanceUntilIdle()

            assertEquals(DeleteBoardDialogState(url, "A", failure = DeleteBoardFailure.Failed), viewModel.uiState.value.deleteDialog)
            assertEquals("delete", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `板は消せたがデータを消せなかったときは、そのことを知らせて閉じるだけの状態にし、保存は消す`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")
            viewModel.deleteBoard(deleteData = true)

            repository.deleteResult.complete(DeleteBoardResult.DataNotDeleted)
            advanceUntilIdle()

            assertEquals(
                DeleteBoardDialogState(url, "A", failure = DeleteBoardFailure.DataNotDeleted),
                viewModel.uiState.value.deleteDialog,
            )
            assertEquals(null, savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))

            viewModel.closeDeleteDialog()
            runCurrent()
            assertEquals(null, viewModel.uiState.value.deleteDialog)
        }

    @Test
    fun `消している途中は、消す操作も閉じる操作も受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val savedStateHandle = SavedStateHandle()
            val viewModel = collectedViewModel(repository, savedStateHandle, FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")
            viewModel.deleteBoard(deleteData = true)
            advanceUntilIdle()

            viewModel.deleteBoard(deleteData = false)
            viewModel.closeDeleteDialog()
            advanceUntilIdle()

            assertEquals(listOf(url to true), repository.deleted)
            assertEquals(DeleteBoardDialogState(url, "A", isDeleting = true), viewModel.uiState.value.deleteDialog)
            assertEquals("delete", savedStateHandle.get<String>(BoardListViewModel.BOARD_DIALOG_KIND_KEY))
        }

    @Test
    fun `消すダイアログを開いていないときは、消す操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())

            viewModel.deleteBoard(deleteData = true)
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, Boolean>>(), repository.deleted)
            assertEquals(BoardListUiState(), viewModel.uiState.value)
        }

    @Test
    fun `データを消せなかった状態では、消す操作を受けない`() =
        runViewModelTest {
            val repository = FakeBoardRepository()
            val viewModel = collectedViewModel(repository, SavedStateHandle(), FakeUnknownErrorLog())
            viewModel.openDeleteDialog(url, "A")
            viewModel.deleteBoard(deleteData = true)
            repository.deleteResult.complete(DeleteBoardResult.DataNotDeleted)
            advanceUntilIdle()
            val before = viewModel.uiState.value

            viewModel.deleteBoard(deleteData = false)
            advanceUntilIdle()

            assertEquals(listOf(url to true), repository.deleted)
            assertEquals(before, viewModel.uiState.value)
        }
}
