package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class KeyedMutexTest {
    @Test
    fun `複数のスレッドから呼んでも、同じキーは同時に動かず、鍵は残らない`() {
        val locks = KeyedMutex<Int>()
        val running = List(KEYS) { AtomicInteger() }
        val overlaps = AtomicInteger()

        // 重なりはタイミングで起きるので、複数のスレッドを持つ Dispatchers.Default で、何度も呼ぶ。
        runBlocking(Dispatchers.Default) {
            repeat(ROUNDS) {
                coroutineScope {
                    repeat(CALLS) { call ->
                        launch {
                            val key = call % KEYS
                            locks.withLock(key) {
                                if (running[key].incrementAndGet() != 1) overlaps.incrementAndGet()
                                yield()
                                running[key].decrementAndGet()
                            }
                        }
                    }
                }
            }
        }

        assertEquals(0, overlaps.get())
        assertEquals(0, locks.size)
    }

    private companion object {
        const val KEYS = 4
        const val CALLS = 1000
        const val ROUNDS = 100
    }
}
