package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry
import io.github.tenth151151.aathreadviewer.data.BoardType
import io.github.tenth151151.aathreadviewer.data.DefaultThreadListRepository
import io.github.tenth151151.aathreadviewer.data.FakeReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.source.file.FileBoardFileStore
import io.github.tenth151151.aathreadviewer.data.source.network.FakeHttpSource
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * [ThreadListViewModel] を、本物の [DefaultThreadListRepository] と [FileBoardFileStore] (一時ディレクトリが相手) で確かめる。
 * 取得のデータ源は、`subject.txt` のバイトを返す Fake。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ThreadListViewModelSavedDatTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private val boardUrl = "https://example.com/test/"
    private val directoryName = "example.com~test"

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `subject_txt にないスレッドの dat を保存すると、一覧を取り直さずに、過去ログに出る`() =
        runTest(testDispatcher) {
            val store = FileBoardFileStore(folder.root, testDispatcher)
            val repository =
                DefaultThreadListRepository(
                    httpSource = FakeHttpSource("2.dat<>second (2)\n".toByteArray(Charsets.US_ASCII)),
                    boardFileStore = store,
                    boardType = BoardType.ZeroChannelPlus,
                    dispatcher = testDispatcher,
                )
            val viewModel = ThreadListViewModel(boardUrl, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()
            assertEquals(
                ThreadListUiState.Loaded(listOf(SubjectEntry("2", "second", 2))),
                viewModel.uiState.value,
            )

            store.saveDat(directoryName, "5", "a<>b<>c<>d<>開いたスレッド\n".toByteArray(BoardType.ZeroChannelPlus.charset))
            advanceUntilIdle()

            assertEquals(
                ThreadListUiState.Loaded(
                    listOf(SubjectEntry("2", "second", 2)),
                    pastLogs = listOf(PastLogItem("5", "開いたスレッド")),
                    savedThreadKeys = setOf("5"),
                ),
                viewModel.uiState.value,
            )
        }
}
