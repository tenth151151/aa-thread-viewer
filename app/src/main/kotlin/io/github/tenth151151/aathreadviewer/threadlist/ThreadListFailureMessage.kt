package io.github.tenth151151.aathreadviewer.threadlist

import androidx.annotation.StringRes
import io.github.tenth151151.aathreadviewer.R
import io.github.tenth151151.aathreadviewer.data.ThreadListFailure

/** スレッド一覧を読めなかった理由 [failure] に対応する、画面に出す文字列のリソースの ID。 */
@StringRes
fun failureMessage(failure: ThreadListFailure): Int =
    when (failure) {
        ThreadListFailure.FetchFailed -> R.string.thread_list_error_fetch_failed
        ThreadListFailure.TooLarge -> R.string.thread_list_error_too_large
        ThreadListFailure.Unreadable -> R.string.thread_list_error_unreadable
        ThreadListFailure.EmptyResponse -> R.string.thread_list_error_empty_response
        ThreadListFailure.Unknown -> R.string.unknown_error
    }
