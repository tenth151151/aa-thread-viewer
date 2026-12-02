package io.github.tenth151151.aathreadviewer.data

import java.io.IOException

/** 渡されたものを [saved] に残すか、[error] を投げる板のファイルの保存。 */
class FakeBoardFileStore(
    private val error: IOException? = null,
) : BoardFileStore {
    /** 保存した `SETTING.TXT`。キーは、板のディレクトリの名前。 */
    val saved = mutableMapOf<String, ByteArray>()

    override suspend fun saveSetting(
        directoryName: String,
        bytes: ByteArray,
    ) {
        error?.let { throw it }
        saved[directoryName] = bytes
    }
}
