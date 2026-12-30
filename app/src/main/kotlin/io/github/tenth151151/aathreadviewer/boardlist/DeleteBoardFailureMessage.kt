package io.github.tenth151151.aathreadviewer.boardlist

import androidx.annotation.StringRes
import io.github.tenth151151.aathreadviewer.R

/** 板を消せなかった、または消し切れなかった理由 [failure] に対応する、画面に出す文字列のリソースの ID。 */
@StringRes
fun deleteFailureMessage(failure: DeleteBoardFailure): Int =
    when (failure) {
        DeleteBoardFailure.Failed -> R.string.delete_board_error_failed
        DeleteBoardFailure.DataNotDeleted -> R.string.delete_board_error_data_not_deleted
        DeleteBoardFailure.Unknown -> R.string.unknown_error
    }
