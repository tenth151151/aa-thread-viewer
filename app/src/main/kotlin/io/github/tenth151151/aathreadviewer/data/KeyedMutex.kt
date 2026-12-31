package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * キーごとの [Mutex]。同じキーの [withLock] は 1 つずつ動き、別のキーどうしは待たせない。
 * 鍵は、持っている側と待っている側がいなくなったら消す。
 * [Mutex] と同じく再入できないので、ブロックの中から同じキーで [withLock] を呼ばない。
 */
internal class KeyedMutex<K : Any> {
    private class Entry {
        val mutex = Mutex()
        var users = 0
    }

    // IO のディスパッチャーは複数のスレッドで動くので、entries と users は、entries の synchronized の中だけで読み書きする。
    private val entries = mutableMapOf<K, Entry>()

    /** 残っている鍵の数。鍵が残らないことを、テストで確かめるために使う。 */
    val size: Int get() = synchronized(entries) { entries.size }

    suspend fun <T> withLock(
        key: K,
        block: suspend () -> T,
    ): T {
        // 待ち始める前に数えて、待っている側がいる鍵を、先に終えた側が消さないようにする。
        val entry = synchronized(entries) { entries.getOrPut(key) { Entry() }.also { it.users++ } }
        try {
            return entry.mutex.withLock { block() }
        } finally {
            synchronized(entries) {
                if (--entry.users == 0) entries.remove(key)
            }
        }
    }
}
