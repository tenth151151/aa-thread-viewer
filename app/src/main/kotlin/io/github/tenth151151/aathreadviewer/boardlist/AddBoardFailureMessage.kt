package io.github.tenth151151.aathreadviewer.boardlist

import androidx.annotation.StringRes
import io.github.tenth151151.aathreadviewer.R

/** 板を足せなかった理由 [failure] に対応する、画面に出す文字列のリソースの ID。 */
@StringRes
fun failureMessage(failure: AddBoardFailure): Int =
    when (failure) {
        AddBoardFailure.AlreadyAdded -> R.string.add_board_error_already_added
        AddBoardFailure.NotHttps -> R.string.add_board_error_not_https
        AddBoardFailure.Unreadable -> R.string.add_board_error_unreadable
        AddBoardFailure.SaveFailed -> R.string.add_board_error_save_failed
        AddBoardFailure.Unknown -> R.string.unknown_error
    }
