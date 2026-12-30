package io.github.tenth151151.aathreadviewer.log

import kotlinx.coroutines.CancellationException

/** 想定していない例外を残す先。 */
interface UnknownErrorLog {
    /**
     * 処理 [operation] で出た、想定していない例外 [error] を残す。
     * [operation] は、どの処理かを示す決まった文にする。URL、板の名前、スレッドのキー、入力した文字などの値は入れない。
     */
    fun log(
        operation: String,
        error: Throwable,
    )
}

/**
 * [block] を実行して、その値を返す。想定していない例外 ([Exception]) が出たら、[operation] を付けて残し、[onUnknownError] の値を返す。
 * 取り消しの [CancellationException] は、失敗にせず、残さずに投げ直す。[Error] は受けない。
 * 処理の入口で、想定した失敗の扱いも含めた全体を囲むのに使う。inline なので、[block] と [onUnknownError] では、呼び出し側が suspend なら suspend 関数を呼べる。
 */
inline fun <T> UnknownErrorLog.recoverUnknownError(
    operation: String,
    onUnknownError: () -> T,
    block: () -> T,
): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log(operation, e)
        onUnknownError()
    }
