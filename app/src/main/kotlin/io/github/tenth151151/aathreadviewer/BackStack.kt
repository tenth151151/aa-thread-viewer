package io.github.tenth151151.aathreadviewer

import androidx.navigation3.runtime.NavKey
import io.github.tenth151151.aathreadviewer.fontlicense.FontLicenseKey
import io.github.tenth151151.aathreadviewer.thread.BoardThreadKey
import io.github.tenth151151.aathreadviewer.thread.LocalDatKey
import io.github.tenth151151.aathreadviewer.threadlist.ThreadListKey

/**
 * 一番上がもうスレッド一覧 (どの板のものでも) かフォントのライセンスなら、スレッド一覧を積まず、false を返す。そうでなければ積んで true を返す。
 * 板の行を押せるのは板一覧だけなので、一番上がこれらなら、板一覧からの切り替えの途中とみなす。
 * 切り替えの途中も押せる板の行が続けて押されても、スレッド一覧を重ねて積まないために使う。
 * 切り替えの途中にメニューのフォントのライセンスと板の行が続けて押されたときも、画面を重ねて積まない。
 */
fun MutableList<NavKey>.pushThreadList(key: ThreadListKey): Boolean {
    if (isBoardListTransition()) return false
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

/**
 * 一番上がもうフォントのライセンスかスレッド一覧 (どの板のものでも) なら、積まず、false を返す。そうでなければ積んで true を返す。
 * メニューを開けるのは板一覧だけなので、一番上がこれらなら、板一覧からの切り替えの途中とみなす。
 * 切り替えの途中も押せるメニューの項目が続けて押されても、フォントのライセンスを重ねて積まないために使う。
 * 切り替えの途中に板の行とメニューのフォントのライセンスが続けて押されたときも、画面を重ねて積まない。
 */
fun MutableList<NavKey>.pushFontLicense(): Boolean {
    if (isBoardListTransition()) return false
    add(FontLicenseKey)
    return true
}

/** 一番上が、板一覧だけから開ける画面 (スレッド一覧かフォントのライセンス) か。 */
private fun List<NavKey>.isBoardListTransition(): Boolean = lastOrNull().let { it is ThreadListKey || it is FontLicenseKey }
