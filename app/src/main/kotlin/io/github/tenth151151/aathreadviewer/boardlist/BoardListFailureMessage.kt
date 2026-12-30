package io.github.tenth151151.aathreadviewer.boardlist

import androidx.annotation.StringRes
import io.github.tenth151151.aathreadviewer.R

/** 板の一覧を読めなかった原因 [failure] に対応する、画面に出す文字列のリソースの ID。 */
@StringRes
fun loadFailureMessage(failure: BoardListFailure): Int =
    when (failure) {
        BoardListFailure.Unreadable -> R.string.board_list_load_failed
        BoardListFailure.Unknown -> R.string.unknown_error
    }
