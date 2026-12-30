package io.github.tenth151151.aathreadviewer.log

import android.util.Log

/** logcat に出す [UnknownErrorLog]。[debuggable] でないビルドでは、例外のメッセージを出さない ([loggedThrowable])。 */
class AndroidUnknownErrorLog(
    private val debuggable: Boolean,
) : UnknownErrorLog {
    override fun log(
        operation: String,
        error: Throwable,
    ) {
        Log.e(TAG, "「$operation」で不明な問題が発生しました。", loggedThrowable(error, includeMessage = debuggable))
    }

    private companion object {
        const val TAG = "AaThreadViewer"
    }
}
