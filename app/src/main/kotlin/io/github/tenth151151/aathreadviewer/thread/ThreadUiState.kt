package io.github.tenth151151.aathreadviewer.thread

import io.github.tenth151151.aathreadviewer.dat.Post
import io.github.tenth151151.aathreadviewer.data.ThreadLoadFailure

/** スレッドの見出し。 */
sealed interface ThreadHeading {
    /** dat のタイトル。 */
    data class Title(
        val text: String,
    ) : ThreadHeading

    /** dat にタイトルがないときの、ファイル名。 */
    data class FileName(
        val name: String,
    ) : ThreadHeading

    /** タイトルもファイル名もない。 */
    data object None : ThreadHeading
}

/** 更新が終わったときの知らせ。 */
sealed interface UpdateNotice {
    /** 画面に出ていたレスより [count] 件増えた。 */
    data class NewPosts(
        val count: Int,
    ) : UpdateNotice

    /** 画面に出ていたレスより増えていない。 */
    data object NoNewPosts : UpdateNotice

    /** 更新できなかった。[failure] は、その原因。 */
    data class Failed(
        val failure: ThreadLoadFailure,
    ) : UpdateNotice
}

sealed interface ThreadUiState {
    /**
     * この状態で更新を受けるか。最初の読み込みの途中と、更新の途中は受けない。[ThreadViewModel.update] と画面のメニューが使う。
     * 端末の dat を更新しないことは含まない ([ThreadViewModel.canUpdate])。
     */
    val isReadyForUpdate: Boolean
        get() =
            when (this) {
                Loading -> false
                is Success -> !isUpdating
                is Error -> !isUpdating
            }

    data object Loading : ThreadUiState

    data class Success(
        val heading: ThreadHeading,
        val posts: List<Post>,
        /** 板のスレッドを取れて解析できたのに保存できなかったとき true。 */
        val saveFailed: Boolean = false,
        /** 更新の途中のとき true。 */
        val isUpdating: Boolean = false,
        /** 更新が終わったときの知らせ。出し終えるまで残る。 */
        val updateNotice: UpdateNotice? = null,
        /** 開いたときに最初に出すレス番号。記録がないときと端末の dat では 1。 */
        val initialPosition: Int = 1,
        /** 前に区切り線を出すレス番号。線を出さないときは null。 */
        val unreadFrom: Int? = null,
        /** 読んだ位置を、想定していない例外で読めなかったことの知らせ。出し終えるまで残る。 */
        val unknownError: Boolean = false,
    ) : ThreadUiState

    /** [failure] は、読めなかった原因。 */
    data class Error(
        val failure: ThreadLoadFailure,
        /** 更新の途中のとき true。 */
        val isUpdating: Boolean = false,
    ) : ThreadUiState
}

/** 上のバーに出す題名。一覧を出しているとき以外は、バーの題名を空にするので null。 */
fun barHeading(uiState: ThreadUiState): ThreadHeading? = (uiState as? ThreadUiState.Success)?.heading
