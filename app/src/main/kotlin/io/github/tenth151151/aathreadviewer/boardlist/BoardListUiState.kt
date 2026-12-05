package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.data.Board

/** 板一覧の画面の UI state。[addDialog] が null のときは、板を足すダイアログを出さない。 */
data class BoardListUiState(
    val boards: BoardListState = BoardListState.Loading,
    val addDialog: AddBoardDialogState? = null,
)

/** 板の一覧の読み込みの状態。 */
sealed interface BoardListState {
    data object Loading : BoardListState

    /** 一覧を読めなかった。 */
    data object LoadFailed : BoardListState

    /** 読み込めた一覧。空のこともある。 */
    data class Loaded(
        val boards: List<Board>,
    ) : BoardListState
}

/** 板を足すダイアログの状態。 */
data class AddBoardDialogState(
    val isAdding: Boolean = false,
    val failure: AddBoardFailure? = null,
)

/** 板を足せなかった理由。画面が、理由ごとに違う文を出す。 */
enum class AddBoardFailure {
    AlreadyAdded,
    NotHttps,
    Unreadable,
    SaveFailed,
}
