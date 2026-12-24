package io.github.tenth151151.aathreadviewer.data

import androidx.sqlite.SQLiteException
import io.github.tenth151151.aathreadviewer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

class DefaultReadingPositionRepository
    @Inject
    constructor(
        private val store: ReadingPositionStore,
        @ApplicationScope private val scope: CoroutineScope,
    ) : ReadingPositionRepository {
        // 待っている順に取れる (kotlinx.coroutines の Mutex は公平である) ので、読み書きは受けた順に行う。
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

        override fun save(
            boardUrl: String,
            threadKey: String,
            position: ReadingPosition,
        ) {
            // UNDISPATCHED にして、戻る前にロックの順番を取る。ディスパッチャーが動かす順に頼らない。
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                mutex.withLock {
                    try {
                        store.save(boardUrl, threadKey, position)
                    } catch (_: SQLiteException) {
                        // 保存の失敗は、呼び出し側に知らせない。
                    }
                }
            }
        }
    }
