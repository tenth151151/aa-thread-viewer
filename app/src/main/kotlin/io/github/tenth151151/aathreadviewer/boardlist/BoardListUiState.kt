package io.github.tenth151151.aathreadviewer.boardlist

import io.github.tenth151151.aathreadviewer.data.Board

/**
 * 板一覧の画面の UI state。[addDialog]、[renameDialog]、[deleteDialog] は、null のときは、そのダイアログを出さない。
 * ダイアログは、同時に 1 つだけ開く。
 */
data class BoardListUiState(
    val boards: BoardListState = BoardListState.Loading,
    val addDialog: AddBoardDialogState? = null,
    val renameDialog: RenameBoardDialogState? = null,
    val deleteDialog: DeleteBoardDialogState? = null,
)

/** 板の一覧の読み込みの状態。 */
sealed interface BoardListState {
    data object Loading : BoardListState

    /** 一覧を読めなかった。[failure] は、その原因。 */
    data class LoadFailed(
        val failure: BoardListFailure,
    ) : BoardListState

    /** 読み込めた一覧。空のこともある。 */
    data class Loaded(
        val boards: List<Board>,
    ) : BoardListState
}

/** 板の一覧を読めなかった原因。 */
enum class BoardListFailure {
    /** 保存した一覧を読めなかった。 */
    Unreadable,

    /** 不明な問題。想定していない例外が出た。 */
    Unknown,
}

/** 板を足すダイアログの状態。 */
data class AddBoardDialogState(
    val isAdding: Boolean = false,
    val failure: AddBoardFailure? = null,
) {
    /** 確定できるか。ボタンと完了キーで使う。URL が空でも確定でき、失敗の理由は確定のあとに出す。 */
    val canConfirm: Boolean get() = !isAdding
}

/** 板を足せなかった理由。画面が、理由ごとに違う文を出す。 */
enum class AddBoardFailure {
    AlreadyAdded,
    NotHttps,
    Unreadable,
    SaveFailed,

    /** 不明な問題。想定していない例外が出た。 */
    Unknown,
}

/** 表示名を変えるダイアログの状態。[url] の板を指す。[displayName] は、ダイアログを開いたときの表示名。 */
data class RenameBoardDialogState(
    val url: String,
    val displayName: String,
    val isRenaming: Boolean = false,
    val failure: RenameBoardFailure? = null,
) {
    /** 入力欄の文字が [input] のときに確定できるか。ボタンと完了キーで使う。 */
    fun canConfirm(input: String): Boolean = !isRenaming && input.trim().isNotEmpty()
}

/** 表示名を変えられなかった理由。画面が、理由ごとに違う文を出す。 */
enum class RenameBoardFailure {
    EmptyName,
    SaveFailed,

    /** 不明な問題。想定していない例外が出た。 */
    Unknown,
}

/**
 * 板を消すダイアログの状態。[url] の板を指す。[displayName] は、ダイアログを開いたときの表示名。
 * [failure] が [DeleteBoardFailure.DataNotDeleted] のときは、板はもう消えていて、画面は、そのことを知らせて閉じるだけにする。
 */
data class DeleteBoardDialogState(
    val url: String,
    val displayName: String,
    val isDeleting: Boolean = false,
    val failure: DeleteBoardFailure? = null,
)

/** 板を消せなかった、または消し切れなかった理由。画面が、理由ごとに違う文を出す。 */
enum class DeleteBoardFailure {
    /** 板を消せなかった。 */
    Failed,

    /** 板は消したが、取得済みのデータを消せなかった。 */
    DataNotDeleted,

    /** 不明な問題。想定していない例外が出た。 */
    Unknown,
}
