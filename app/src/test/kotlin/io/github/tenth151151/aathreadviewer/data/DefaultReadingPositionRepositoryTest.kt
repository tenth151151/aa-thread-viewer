package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.data.source.database.FakeReadingPositionStore
import io.github.tenth151151.aathreadviewer.data.source.database.ReadingPositionStore
import io.github.tenth151151.aathreadviewer.log.FakeUnknownErrorLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultReadingPositionRepositoryTest {
    private val uncaught = mutableListOf<Throwable>()
    private val log = FakeUnknownErrorLog()

    private fun TestScope.repository(store: ReadingPositionStore) =
        DefaultReadingPositionRepository(
            store,
            CoroutineScope(
                SupervisorJob() + StandardTestDispatcher(testScheduler) + CoroutineExceptionHandler { _, e -> uncaught += e },
            ),
            log,
        )

    @Test
    fun `読み出しは、保存の記録があればそれを返し、なければ記録なしを返す`() =
        runTest {
            val store = FakeReadingPositionStore()
            store.save(BOARD_URL, "100", ReadingPosition(3, 10))
            val repository = repository(store)

            assertEquals(found(3, 10), repository.load(BOARD_URL, "100"))
            assertEquals(ReadingPositionResult.NotRecorded, repository.load(BOARD_URL, "200"))
        }

    @Test
    fun `データベースの失敗で読めなかったときは、記録なしと区別して返す`() =
        runTest {
            val repository = repository(FakeReadingPositionStore(findError = SQLiteException("disk I/O error")))

            assertEquals(ReadingPositionResult.Unreadable, repository.load(BOARD_URL, "100"))
        }

    @Test
    fun `保存は、呼び出し元では書かず、scopeのディスパッチャーで書く`() =
        runTest {
            val dispatcher = ManualDispatcher()
            val store = FakeReadingPositionStore()
            val repository = DefaultReadingPositionRepository(store, CoroutineScope(dispatcher), FakeUnknownErrorLog())

            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))

            assertEquals(null, store.find(BOARD_URL, "100"))
            dispatcher.runAll()
            assertEquals(ReadingPosition(3, 10), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `保存のすぐあとの読み出しは、scopeのディスパッチャーが動く前に呼んでも、保存した値を返す`() =
        runTest {
            // 手で動かすディスパッチャーの scope にして、保存を書く前に読み出しを待たせる。
            val dispatcher = ManualDispatcher()
            val repository =
                DefaultReadingPositionRepository(FakeReadingPositionStore(), CoroutineScope(dispatcher), FakeUnknownErrorLog())

            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))
            // UNDISPATCHED にして、ディスパッチャーを動かす前に、読み出しがロックを取りに行くようにする。
            val loading = async(start = CoroutineStart.UNDISPATCHED) { repository.load(BOARD_URL, "100") }
            dispatcher.runAll()

            assertEquals(found(3, 10), loading.await())
        }

    @Test
    fun `先に受けた保存を書き終えていないときは、書き終えた後の値を読み出す`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository = repository(FakeReadingPositionStore(firstSaveGate = gate))
            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))

            val loading = async { repository.load(BOARD_URL, "100") }
            advanceUntilIdle()
            assertFalse(loading.isCompleted)
            gate.complete(Unit)

            assertEquals(found(3, 10), loading.await())
        }

    @Test
    fun `先の保存が遅くても、最後に渡した値が残る`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val store = FakeReadingPositionStore(firstSaveGate = gate)
            val repository = repository(store)

            repository.save(BOARD_URL, "100", ReadingPosition(30, 40))
            repository.save(BOARD_URL, "100", ReadingPosition(2, 5))
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(ReadingPosition(2, 5), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `データベースの失敗で保存できなくても知らせず、そのあとの保存は受ける`() =
        runTest {
            val store = FakeReadingPositionStore(saveErrors = listOf(SQLiteException("database or disk is full")))
            val repository = repository(store)

            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))
            advanceUntilIdle()
            repository.save(BOARD_URL, "100", ReadingPosition(4, 11))
            advanceUntilIdle()

            assertEquals(emptyList<Throwable>(), uncaught)
            assertEquals(ReadingPosition(4, 11), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `保存を呼んだコルーチンが取り消されても、受けた保存は書き終える`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val store = FakeReadingPositionStore(firstSaveGate = gate)
            val repository = repository(store)
            val caller =
                launch {
                    repository.save(BOARD_URL, "100", ReadingPosition(3, 10))
                    awaitCancellation()
                }
            advanceUntilIdle()

            caller.cancel()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(ReadingPosition(3, 10), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `データベースの失敗ではない例外は、読み出しでは捕まえない`() =
        runTest {
            val failure = IllegalStateException("bug")
            val repository = repository(FakeReadingPositionStore(findError = failure))

            val loaded = runCatching { repository.load(BOARD_URL, "100") }

            assertEquals(failure.message, loaded.exceptionOrNull()?.message)
        }

    @Test
    fun `保存の想定していない例外は、ログに残すだけにして、そのあとの保存は受ける`() =
        runTest {
            val store = FakeReadingPositionStore(saveErrors = listOf(IllegalStateException("bug")))
            val repository = repository(store)

            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))
            advanceUntilIdle()
            repository.save(BOARD_URL, "100", ReadingPosition(4, 11))
            advanceUntilIdle()

            assertEquals(emptyList<Throwable>(), uncaught)
            assertEquals(listOf("読んだ位置の保存" to "bug"), log.messages())
            assertEquals(ReadingPosition(4, 11), store.find(BOARD_URL, "100"))
        }

    @Test
    fun `保存のデータベースの失敗と取り消しは、ログに残さない`() =
        runTest {
            val errors = listOf(SQLiteException("disk I/O error"), CancellationException("cancelled"))
            val repository = repository(FakeReadingPositionStore(saveErrors = errors))

            repository.save(BOARD_URL, "100", ReadingPosition(3, 10))
            repository.save(BOARD_URL, "100", ReadingPosition(4, 11))
            advanceUntilIdle()

            assertEquals(emptyList<Pair<String, String?>>(), log.messages())
            assertEquals(emptyList<Throwable>(), uncaught)
        }

    @Test
    fun `読み出しの取り消しは、捕まえずに伝える`() =
        runTest {
            val repository = repository(FakeReadingPositionStore(findError = CancellationException("cancelled")))
            var returned = false

            val loading =
                launch {
                    repository.load(BOARD_URL, "100")
                    returned = true
                }
            advanceUntilIdle()

            assertTrue(loading.isCancelled)
            assertFalse(returned)
        }

    @Test
    fun `板の記録は、スレッドのキーごとに出し、保存すると新しい値を出す`() =
        runTest {
            val store = FakeReadingPositionStore()
            store.save(BOARD_URL, "100", ReadingPosition(3, 10))
            val repository = repository(store)
            val values = repository.observeByBoard(BOARD_URL).produceIn(this)
            assertEquals(mapOf("100" to ReadingPosition(3, 10)), values.receive())

            repository.save(BOARD_URL, "200", ReadingPosition(4, 11))

            assertEquals(mapOf("100" to ReadingPosition(3, 10), "200" to ReadingPosition(4, 11)), values.receive())
            values.cancel()
        }

    @Test
    fun `板の記録がデータベースの失敗で読めなくなったときは、空を1回出して終わり、集め直すと読み直す`() =
        runTest {
            val store = FakeReadingPositionStore(observeErrors = listOf(SQLiteException("disk I/O error")))
            store.save(BOARD_URL, "100", ReadingPosition(3, 10))
            val repository = repository(store)
            val records = repository.observeByBoard(BOARD_URL)

            assertEquals(listOf(mapOf("100" to ReadingPosition(3, 10)), emptyMap()), records.toList())
            assertEquals(mapOf("100" to ReadingPosition(3, 10)), records.first())
        }

    @Test
    fun `板の記録の、データベースの失敗ではない例外は捕まえない`() =
        runTest {
            val failure = IllegalStateException("bug")
            val repository = repository(FakeReadingPositionStore(observeErrors = listOf(failure)))

            val collected = runCatching { repository.observeByBoard(BOARD_URL).toList() }

            assertEquals(failure.message, collected.exceptionOrNull()?.message)
        }

    @Test
    fun `板の記録の読み出しの取り消しは、捕まえずに伝える`() =
        runTest {
            val repository =
                repository(FakeReadingPositionStore(observeErrors = listOf(CancellationException("cancelled"))))
            val values = mutableListOf<Map<String, ReadingPosition>>()
            var completed = false

            val collecting =
                launch {
                    repository.observeByBoard(BOARD_URL).toList(values)
                    completed = true
                }
            advanceUntilIdle()

            assertTrue(collecting.isCancelled)
            assertFalse(completed)
            assertEquals(listOf(emptyMap<String, ReadingPosition>()), values)
        }

    private fun found(
        lastViewed: Int,
        readUpTo: Int,
    ) = ReadingPositionResult.Found(ReadingPosition(lastViewed, readUpTo))

    private companion object {
        const val BOARD_URL = "https://example.com/a/"
    }
}
