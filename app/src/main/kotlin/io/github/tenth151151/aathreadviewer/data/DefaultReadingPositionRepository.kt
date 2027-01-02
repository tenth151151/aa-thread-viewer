package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.data.source.database.ReadingPositionStore
import io.github.tenth151151.aathreadviewer.di.ApplicationScope
import io.github.tenth151151.aathreadviewer.log.UnknownErrorLog
import io.github.tenth151151.aathreadviewer.log.recoverUnknownError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import javax.inject.Inject

class DefaultReadingPositionRepository
    @Inject
    constructor(
        private val store: ReadingPositionStore,
        @ApplicationScope private val scope: CoroutineScope,
        private val errorLog: UnknownErrorLog,
    ) : ReadingPositionRepository {
        // 待っている順に取れる (kotlinx.coroutines の Mutex は公平である) ので、保存と、スレッド 1 つの記録の読み出し (`load`) は、受けた順に行う。
        private val mutex = Mutex()

        override suspend fun load(
            boardUrl: String,
            threadKey: String,
        ): ReadingPositionResult =
            mutex.withLock {
                try {
                    store.find(boardUrl, threadKey)?.let(ReadingPositionResult::Found) ?: ReadingPositionResult.NotRecorded
                } catch (_: SQLiteException) {
                    ReadingPositionResult.Unreadable
                }
            }

        // データベースの失敗だけを受ける。ほかの例外 (`CancellationException` を含む) は投げ直す。
        override fun observeByBoard(boardUrl: String): Flow<Map<String, ReadingPosition>> =
            store.observeByBoard(boardUrl).catch {
                if (it !is SQLiteException) throw it
                emit(emptyMap())
            }

        override fun save(
            boardUrl: String,
            threadKey: String,
            position: ReadingPosition,
        ) {
            // UNDISPATCHED にして、戻る前にロックの順番を取る。ディスパッチャーが動かす順に頼らない。
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                // 呼び出し側に返せないので、想定していない例外は、ここで受けてログに残すだけにする。
                errorLog.recoverUnknownError("読んだ位置の保存", onUnknownError = {}) {
                    mutex.withLock {
                        // 順番を取ったあとで、書き込みを呼び出し元のスレッドの外に移す。scope と同じディスパッチャーへの `withContext` では移るとは限らない。
                        yield()
                        try {
                            store.save(boardUrl, threadKey, position)
                        } catch (_: SQLiteException) {
                            // 保存の失敗は、呼び出し側に知らせない。
                        }
                    }
                }
            }
        }
    }
