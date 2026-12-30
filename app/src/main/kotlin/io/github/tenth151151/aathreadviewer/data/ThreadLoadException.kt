package io.github.tenth151151.aathreadviewer.data

import java.io.IOException

/** 上限を超える大きさのデータ。[IOException] なので、データ源の失敗として扱われる。 */
class FileTooLargeException(
    message: String,
) : IOException(message)

/** スレッドを読めなかった原因。 */
enum class ThreadLoadFailure {
    /** 開けない。権限がないときを含む。 */
    CannotOpen,

    /** dat として読める行が 1 つもない。 */
    NotDat,

    /** 大きすぎる。 */
    TooLarge,

    /** 取れなかった。2xx 以外の応答と、つながらないときを含む。板のスレッドを取るときだけの理由。 */
    FetchFailed,

    /** 取り直したスレッドのレスの数が、保存した dat より減っていた。保存した dat は変えない。更新のときだけの理由。 */
    PostsDecreased,

    /** 不明な問題。[ThreadRepository] は返さない。ViewModel が、想定していない例外を受けたときに使う。 */
    Unknown,
}

/** [ThreadRepository] が、読めなかった原因を [failure] に持たせて、失敗の [Result] に入れる例外。 */
class ThreadLoadException(
    val failure: ThreadLoadFailure,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)
