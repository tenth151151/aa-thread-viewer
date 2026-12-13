package io.github.tenth151151.aathreadviewer

import androidx.navigation3.runtime.NavKey
import io.github.tenth151151.aathreadviewer.thread.BoardThreadKey
import io.github.tenth151151.aathreadviewer.thread.LocalDatKey
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListKey

/**
 * 一番上がもうスレッド一覧 (どの板のものでも) ならスレッド一覧を積まず、false を返す。そうでなければ積んで true を返す。
 * 板の行を押せるのは板一覧だけなので、一番上がスレッド一覧なら、板一覧からの切り替えの途中とみなす。
 * 切り替えの途中も押せる板の行が続けて押されても、スレッド一覧を重ねて積まないために使う。
 */
fun MutableList<NavKey>.pushThreadList(key: ThreadListKey): Boolean {
    if (lastOrNull() is ThreadListKey) return false
    add(key)
    return true
}

/**
 * 一番上がもうスレッドの画面 (端末の dat でも、板のスレッドでも) ならスレッドの画面を積まず、false を返す。そうでなければ積んで true を返す。
 * スレッド一覧の行を押せるのはスレッド一覧だけなので、一番上がスレッドの画面なら、スレッド一覧からの切り替えの途中とみなす。
 * 切り替えの途中も押せる行が続けて押されても、スレッドの画面を重ねて積まないために使う。
 */
fun MutableList<NavKey>.pushThread(key: BoardThreadKey): Boolean {
    val top = lastOrNull()
    if (top is LocalDatKey || top is BoardThreadKey) return false
    add(key)
    return true
}
