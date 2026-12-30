package io.github.tenth151151.aathreadviewer.log

/** 残すように頼まれた (処理を示す文, 例外) を [logged] に持つ [UnknownErrorLog]。 */
class FakeUnknownErrorLog : UnknownErrorLog {
    val logged = mutableListOf<Pair<String, Throwable>>()

    override fun log(
        operation: String,
        error: Throwable,
    ) {
        logged += operation to error
    }

    /** 残した順の、処理を示す文と例外のメッセージの組。コルーチンをまたぐと例外が写されることがあるので、例外は同じインスタンスかでは比べない。 */
    fun messages(): List<Pair<String, String?>> = logged.map { it.first to it.second.message }
}
