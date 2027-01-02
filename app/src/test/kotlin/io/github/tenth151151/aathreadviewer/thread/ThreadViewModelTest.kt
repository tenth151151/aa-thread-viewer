package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.dat.DatThread
import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.FakeReadingPositionRepository
import io.github.tenth151151.aathreadviewer.data.FakeThreadRepository
import io.github.tenth151151.aathreadviewer.data.LoadedThread
import io.github.tenth151151.aathreadviewer.data.ThreadLoadException
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.CompletableDeferred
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

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadViewModelTest {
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

    // ViewModel を作り、uiState を集め続ける。`stateIn` の StateFlow は、集める側がいないと value が変わらないため。
    private fun TestScope.newViewModel(
        source: ThreadSource,
        repository: FakeThreadRepository,
    ) = ThreadViewModel(source, repository, FakeReadingPositionRepository(), FakeUnknownErrorLog()).also { collect(it) }

    @Test
    fun `読み込みの間は読み込み中で、読めたら表示できるになる`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.LocalDat("content://example/thread.dat"), repository)

            advanceUntilIdle()
            assertEquals(ThreadUiState.Loading, viewModel.uiState.value)

            val posts = listOf(Post.Readable(1, "n", "m", "d", "b"), Post.Unreadable(2))
            repository.result.complete(Result.success(LoadedThread(DatThread(title = "題", posts = posts), fileName = null)))
            advanceUntilIdle()

            assertEquals(ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = posts), viewModel.uiState.value)
            assertEquals(listOf("content://example/thread.dat"), repository.requestedUris)
        }

    private suspend fun TestScope.headingOf(
        title: String?,
        fileName: String?,
    ): ThreadHeading {
        val repository = FakeThreadRepository()
        val viewModel = newViewModel(ThreadSource.LocalDat("content://example/thread.dat"), repository)
        repository.result.complete(Result.success(LoadedThread(DatThread(title = title, posts = emptyList()), fileName)))
        advanceUntilIdle()
        return (viewModel.uiState.value as ThreadUiState.Success).heading
    }

    @Test
    fun `タイトルがあればファイル名があってもタイトルを見出しにする`() =
        runViewModelTest {
            assertEquals(ThreadHeading.Title("題"), headingOf(title = "題", fileName = "thread.dat"))
        }

    @Test
    fun `タイトルがなくファイル名があればファイル名を見出しにする`() =
        runViewModelTest {
            assertEquals(ThreadHeading.FileName("thread.dat"), headingOf(title = null, fileName = "thread.dat"))
        }

    @Test
    fun `タイトルもファイル名もなければ見出しはない`() =
        runViewModelTest {
            assertEquals(ThreadHeading.None, headingOf(title = null, fileName = null))
        }

    @Test
    fun `ファイル名が空白だけなら見出しはない`() =
        runViewModelTest {
            assertEquals(ThreadHeading.None, headingOf(title = null, fileName = " "))
        }

    private suspend fun TestScope.uiStateAfterFailure(error: Throwable): ThreadUiState {
        val repository = FakeThreadRepository()
        val viewModel = newViewModel(ThreadSource.LocalDat("content://example/thread.dat"), repository)

        advanceUntilIdle()
        assertEquals(ThreadUiState.Loading, viewModel.uiState.value)

        repository.result.complete(Result.failure(error))
        advanceUntilIdle()
        return viewModel.uiState.value
    }

    @Test
    fun `開けなかったら開けない原因のエラーになる`() =
        runViewModelTest {
            val state = uiStateAfterFailure(ThreadLoadException(ThreadLoadFailure.CannotOpen, "開けません"))

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.CannotOpen), state)
        }

    @Test
    fun `datとして読めなかったらdatとして読めない原因のエラーになる`() =
        runViewModelTest {
            val state = uiStateAfterFailure(ThreadLoadException(ThreadLoadFailure.NotDat, "dat ではありません"))

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.NotDat), state)
        }

    @Test
    fun `大きすぎたら大きすぎる原因のエラーになる`() =
        runViewModelTest {
            val state = uiStateAfterFailure(ThreadLoadException(ThreadLoadFailure.TooLarge, "大きすぎます"))

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.TooLarge), state)
        }

    @Test
    fun `原因が分からない失敗は不明な問題のエラーにする`() =
        runViewModelTest {
            val state = uiStateAfterFailure(IOException("読めません"))

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.Unknown), state)
        }

    private val boardUrl = "https://example.com/board/"
    private val threadKey = "1700000001"

    @Test
    fun `板のスレッドを渡すと板の URL とキーで板のスレッドを読み、端末の dat は読まない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)

            advanceUntilIdle()

            assertEquals(listOf(boardUrl to threadKey), repository.requestedBoardThreads)
            assertEquals(emptyList<String>(), repository.requestedUris)
        }

    @Test
    fun `板のスレッドが読めたら見出しとレスを出し、保存できなかったことも写す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)
            val posts = listOf(Post.Readable(1, "n", "m", "d", "b"), Post.Unreadable(2))
            repository.boardThreadResult.complete(
                Result.success(LoadedThread(DatThread(title = "題", posts = posts), fileName = "1700000001.dat", saveFailed = true)),
            )
            advanceUntilIdle()

            assertEquals(
                ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = posts, saveFailed = true),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `保存できなかった知らせを出し終えたら、保存できなかったことを消す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)
            val posts = listOf(Post.Readable(1, "n", "m", "d", "b"))
            repository.boardThreadResult.complete(
                Result.success(LoadedThread(DatThread(title = "題", posts = posts), fileName = null, saveFailed = true)),
            )
            advanceUntilIdle()

            viewModel.saveFailedShown()
            runCurrent()

            assertEquals(
                ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = posts, saveFailed = false),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `板のスレッドを取れなかったら取れない原因のエラーになる`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)
            repository.boardThreadResult.complete(Result.failure(ThreadLoadException(ThreadLoadFailure.FetchFailed, "取れません")))
            advanceUntilIdle()

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.FetchFailed), viewModel.uiState.value)
        }

    // --- 更新 ---

    private fun readable(number: Int) = Post.Readable(number, "n", "m", "d", "b$number")

    private fun loaded(
        count: Int,
        title: String? = "題",
        saveFailed: Boolean = false,
    ) = LoadedThread(DatThread(title = title, posts = (1..count).map(::readable)), fileName = "$threadKey.dat", saveFailed = saveFailed)

    private fun fetchFailure(failure: ThreadLoadFailure = ThreadLoadFailure.FetchFailed) =
        Result.failure<LoadedThread>(ThreadLoadException(failure, "失敗"))

    /** 板のスレッドを [initial] のレスで開いて、読み終えた ViewModel を返す。 */
    private suspend fun TestScope.openedBoardThread(
        repository: FakeThreadRepository,
        initial: Result<LoadedThread> = Result.success(loaded(2)),
    ): ThreadViewModel {
        val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)
        repository.boardThreadResult.complete(initial)
        advanceUntilIdle()
        return viewModel
    }

    private fun success(viewModel: ThreadViewModel) = viewModel.uiState.value as ThreadUiState.Success

    @Test
    fun `板のスレッドは更新できて、端末の dat は更新できない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()

            assertEquals(
                true,
                ThreadViewModel(
                    ThreadSource.BoardThread(boardUrl, threadKey),
                    repository,
                    FakeReadingPositionRepository(),
                    FakeUnknownErrorLog(),
                ).canUpdate,
            )
            assertEquals(
                false,
                ThreadViewModel(
                    ThreadSource.LocalDat("content://example/thread.dat"),
                    repository,
                    FakeReadingPositionRepository(),
                    FakeUnknownErrorLog(),
                ).canUpdate,
            )
        }

    @Test
    fun `更新を始めると更新の途中になり、板の URL とキーで更新を呼ぶ`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            runCurrent()
            assertEquals(true, success(viewModel).isUpdating)
            advanceUntilIdle()

            assertEquals(listOf(boardUrl to threadKey), repository.requestedUpdates)
            assertEquals(true, success(viewModel).isUpdating)
        }

    @Test
    fun `レスが増えたら増えた件数を知らせ、見出しとレスを替える`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(5, title = "新しい題")))
            advanceUntilIdle()

            assertEquals(
                ThreadUiState.Success(
                    heading = ThreadHeading.Title("新しい題"),
                    posts = loaded(5).thread.posts,
                    updateNotice = UpdateNotice.NewPosts(3),
                ),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `レスが増えていなければ増えていない知らせにする`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(2)))
            advanceUntilIdle()

            assertEquals(UpdateNotice.NoNewPosts, success(viewModel).updateNotice)
            assertEquals(false, success(viewModel).isUpdating)
        }

    @Test
    fun `レスの数が減っていても増えていない知らせにして、返ったレスに替える`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, Result.success(loaded(3)))

            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(2)))
            advanceUntilIdle()

            assertEquals(UpdateNotice.NoNewPosts, success(viewModel).updateNotice)
            assertEquals(loaded(2).thread.posts, success(viewModel).posts)
        }

    @Test
    fun `数が同じで中身が違うときは増えていない知らせにして、新しい中身に替える`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)
            val changed = listOf(readable(1), Post.Readable(2, "n", "m", "d", "書き換え"))

            viewModel.update()
            repository.updateResult.complete(Result.success(LoadedThread(DatThread(title = "題", posts = changed), "$threadKey.dat")))
            advanceUntilIdle()

            assertEquals(UpdateNotice.NoNewPosts, success(viewModel).updateNotice)
            assertEquals(changed, success(viewModel).posts)
        }

    @Test
    fun `件数は更新が終わった時点で出ているレスの数との差にする`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, Result.success(loaded(2)))

            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(4)))
            advanceUntilIdle()
            assertEquals(UpdateNotice.NewPosts(2), success(viewModel).updateNotice)

            viewModel.updateNoticeShown()
            repository.updateResult = CompletableDeferred()
            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(5)))
            advanceUntilIdle()

            assertEquals(UpdateNotice.NewPosts(1), success(viewModel).updateNotice)
        }

    @Test
    fun `更新で保存できなかったときは、件数の知らせと保存できなかったことの両方を写す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(3, saveFailed = true)))
            advanceUntilIdle()

            assertEquals(UpdateNotice.NewPosts(1), success(viewModel).updateNotice)
            assertEquals(true, success(viewModel).saveFailed)
        }

    @Test
    fun `更新できなかった理由ごとに、見出しとレスを変えずに失敗の知らせにする`() =
        runViewModelTest {
            for (failure in ThreadLoadFailure.entries) {
                val repository = FakeThreadRepository()
                val viewModel = openedBoardThread(repository)
                val before = success(viewModel)

                viewModel.update()
                repository.updateResult.complete(fetchFailure(failure))
                advanceUntilIdle()

                assertEquals(before.copy(updateNotice = UpdateNotice.Failed(failure)), viewModel.uiState.value)
            }
        }

    @Test
    fun `更新の失敗が原因の分からない例外のときは、不明な問題の知らせにする`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            repository.updateResult.complete(Result.failure(IOException("つながりません")))
            advanceUntilIdle()

            assertEquals(UpdateNotice.Failed(ThreadLoadFailure.Unknown), success(viewModel).updateNotice)
        }

    @Test
    fun `読めなかった画面から更新できたら、レスを出して件数は知らせない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, fetchFailure())
            assertEquals(ThreadUiState.Error(ThreadLoadFailure.FetchFailed), viewModel.uiState.value)

            viewModel.update()
            runCurrent()
            assertEquals(ThreadUiState.Error(ThreadLoadFailure.FetchFailed, isUpdating = true), viewModel.uiState.value)
            repository.updateResult.complete(Result.success(loaded(3, saveFailed = true)))
            advanceUntilIdle()

            assertEquals(
                ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = loaded(3).thread.posts, saveFailed = true),
                viewModel.uiState.value,
            )
        }

    @Test
    fun `読めなかった画面から更新できなかったら、理由を新しいものに替えて知らせは出さない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, fetchFailure())

            viewModel.update()
            repository.updateResult.complete(fetchFailure(ThreadLoadFailure.TooLarge))
            advanceUntilIdle()

            assertEquals(ThreadUiState.Error(ThreadLoadFailure.TooLarge), viewModel.uiState.value)
        }

    @Test
    fun `読み込み中は更新を受けない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.BoardThread(boardUrl, threadKey), repository)
            advanceUntilIdle()

            viewModel.update()
            advanceUntilIdle()

            assertEquals(ThreadUiState.Loading, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String>>(), repository.requestedUpdates)
        }

    @Test
    fun `更新の途中は更新を受けない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)

            viewModel.update()
            advanceUntilIdle()
            viewModel.update()
            advanceUntilIdle()

            assertEquals(1, repository.requestedUpdates.size)
        }

    @Test
    fun `読めなかった画面でも更新の途中は更新を受けない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, fetchFailure())

            viewModel.update()
            advanceUntilIdle()
            viewModel.update()
            advanceUntilIdle()

            assertEquals(1, repository.requestedUpdates.size)
        }

    @Test
    fun `更新を始めるときに、前の知らせと保存できなかったことを消す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, Result.success(loaded(2, saveFailed = true)))
            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(3, saveFailed = true)))
            advanceUntilIdle()
            assertEquals(UpdateNotice.NewPosts(1), success(viewModel).updateNotice)
            assertEquals(true, success(viewModel).saveFailed)

            repository.updateResult = CompletableDeferred()
            viewModel.update()
            runCurrent()

            assertEquals(null, success(viewModel).updateNotice)
            assertEquals(false, success(viewModel).saveFailed)
            assertEquals(true, success(viewModel).isUpdating)
        }

    @Test
    fun `更新の知らせを出し終えたら知らせを消す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository)
            viewModel.update()
            repository.updateResult.complete(Result.success(loaded(3)))
            advanceUntilIdle()

            viewModel.updateNoticeShown()
            runCurrent()

            assertEquals(null, success(viewModel).updateNotice)
            assertEquals(loaded(3).thread.posts, success(viewModel).posts)
        }

    @Test
    fun `更新の途中に知らせを消しても更新の途中の印は残る`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = openedBoardThread(repository, Result.success(loaded(2, saveFailed = true)))
            viewModel.update()
            advanceUntilIdle()

            viewModel.saveFailedShown()
            viewModel.updateNoticeShown()
            runCurrent()

            assertEquals(true, success(viewModel).isUpdating)
            repository.updateResult.complete(Result.success(loaded(3)))
            advanceUntilIdle()
            assertEquals(UpdateNotice.NewPosts(1), success(viewModel).updateNotice)
            assertEquals(false, success(viewModel).isUpdating)
        }

    @Test
    fun `端末の dat では更新の操作が呼ばれても何もしない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = newViewModel(ThreadSource.LocalDat("content://example/thread.dat"), repository)
            repository.result.complete(Result.success(loaded(2)))
            advanceUntilIdle()
            val before = viewModel.uiState.value

            viewModel.update()
            advanceUntilIdle()

            assertEquals(before, viewModel.uiState.value)
            assertEquals(emptyList<Pair<String, String>>(), repository.requestedUpdates)
        }

    // --- 読み込みを始める時期 ---

    private fun boardThreadViewModel(repository: FakeThreadRepository) =
        ThreadViewModel(
            ThreadSource.BoardThread(boardUrl, threadKey),
            repository,
            FakeReadingPositionRepository(),
            FakeUnknownErrorLog(),
        )

    private fun TestScope.collect(viewModel: ThreadViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }

    // uiState に出た値を、出た順に集める。
    private fun TestScope.collectStates(viewModel: ThreadViewModel): List<ThreadUiState> {
        val states = mutableListOf<ThreadUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect { states += it } }
        return states
    }

    // 集める側 [collector] をなくし、5 秒を超えて時間を進める。
    private fun TestScope.leave(collector: Job) {
        collector.cancel()
        advanceTimeBy(10_000)
        runCurrent()
    }

    @Test
    fun `集め始めるまで、開いたときの読み込みを始めない`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = boardThreadViewModel(repository)
            advanceUntilIdle()
            assertEquals(0, repository.requestedBoardThreads.size)

            collect(viewModel)
            advanceUntilIdle()

            assertEquals(1, repository.requestedBoardThreads.size)
        }

    // 最初の読み込みを [result] で終えてから、集める側が 5 秒を超えて離れ、集め直す。読み込みの回数と、集め直した側に届いた値を確かめる。
    private fun TestScope.assertNotReloadedAfterRecollect(
        result: Result<LoadedThread>,
        expected: ThreadUiState,
    ) {
        val repository = FakeThreadRepository()
        val viewModel = boardThreadViewModel(repository)
        val collector = collect(viewModel)
        advanceUntilIdle()
        repository.boardThreadResult.complete(result)
        advanceUntilIdle()
        leave(collector)

        val states = collectStates(viewModel)
        advanceUntilIdle()

        assertEquals(1, repository.requestedBoardThreads.size)
        assertEquals(listOf(expected), states)
    }

    @Test
    fun `読み込めたあと、5 秒を超えて離れて集め直しても、読み込み直さず、読み込み中に戻さない`() =
        runViewModelTest {
            assertNotReloadedAfterRecollect(
                Result.success(loaded(2)),
                ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = loaded(2).thread.posts),
            )
        }

    @Test
    fun `読み込みに失敗したあと、5 秒を超えて離れて集め直しても、読み込み直さず、読み込み中に戻さない`() =
        runViewModelTest {
            assertNotReloadedAfterRecollect(fetchFailure(), ThreadUiState.Error(ThreadLoadFailure.FetchFailed))
        }

    @Test
    fun `読み込みの途中で 5 秒を超えて離れても、読み込みを取り消さず、集め直すと結果を出す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = boardThreadViewModel(repository)
            val collector = collect(viewModel)
            advanceUntilIdle()
            leave(collector)

            repository.boardThreadResult.complete(Result.success(loaded(2)))
            advanceUntilIdle()
            val states = collectStates(viewModel)
            advanceUntilIdle()

            assertEquals(1, repository.requestedBoardThreads.size)
            assertEquals(ThreadUiState.Success(heading = ThreadHeading.Title("題"), posts = loaded(2).thread.posts), states.last())
        }

    @Test
    fun `更新の途中で 5 秒を超えて離れても、集め直すと更新の結果を出す`() =
        runViewModelTest {
            val repository = FakeThreadRepository()
            val viewModel = boardThreadViewModel(repository)
            val collector = collect(viewModel)
            repository.boardThreadResult.complete(Result.success(loaded(2)))
            advanceUntilIdle()
            viewModel.update()
            advanceUntilIdle()
            leave(collector)

            repository.updateResult.complete(Result.success(loaded(3)))
            advanceUntilIdle()
            val states = collectStates(viewModel)
            advanceUntilIdle()

            assertEquals(
                ThreadUiState.Success(
                    heading = ThreadHeading.Title("題"),
                    posts = loaded(3).thread.posts,
                    updateNotice = UpdateNotice.NewPosts(1),
                ),
                states.last(),
            )
            assertEquals(1, repository.requestedUpdates.size)
        }

    @Test
    fun `続けて呼んだ更新は、コルーチンが動く前でも 2 回目を受けない`() =
        runViewModelTest {
            for (initial in listOf(Result.success(loaded(2)), fetchFailure())) {
                val repository = FakeThreadRepository()
                val viewModel = openedBoardThread(repository, initial)

                viewModel.update()
                viewModel.update()
                advanceUntilIdle()

                assertEquals(1, repository.requestedUpdates.size)
            }
        }
}
