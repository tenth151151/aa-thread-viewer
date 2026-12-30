package io.github.tenth151151.aathreadviewer.boardlist

import androidx.annotation.StringRes
import io.github.tenth151151.aathreadviewer.R

/** 表示名を変えられなかった理由 [failure] に対応する、画面に出す文字列のリソースの ID。 */
@StringRes
fun renameFailureMessage(failure: RenameBoardFailure): Int =
    when (failure) {
        RenameBoardFailure.EmptyName -> R.string.rename_board_error_empty_name
        RenameBoardFailure.SaveFailed -> R.string.rename_board_error_save_failed
        RenameBoardFailure.Unknown -> R.string.unknown_error
    }
