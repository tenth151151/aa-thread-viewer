package io.github.tenth151151.aathreadviewer.data

import java.io.IOException

/**
 * 渡されたものを [saved] に残す板のファイルの保存。
 * [error] を渡すと、保存が、その例外を投げる。[deleteError] を渡すと、ディレクトリを消す操作が、消さずにその例外を投げる。
 */
class FakeBoardFileStore(
    private val error: IOException? = null,
    private val deleteError: IOException? = null,
) : BoardFileStore {
    /** 保存した `SETTING.TXT`。キーは、板のディレクトリの名前。 */
    val saved = mutableMapOf<String, ByteArray>()

    /** 消すように頼まれた板のディレクトリの名前。頼まれた順。 */
    val deleted = mutableListOf<String>()

    override suspend fun saveSetting(
        directoryName: String,
        bytes: ByteArray,
    ) {
        error?.let { throw it }
        saved[directoryName] = bytes
    }

    override suspend fun deleteBoardDirectory(directoryName: String) {
        deleteError?.let { throw it }
        deleted += directoryName
        saved.remove(directoryName)
    }
}
