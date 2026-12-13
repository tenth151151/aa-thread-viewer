package io.github.tenth151151.aathreadviewer.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream

/**
 * 渡されたものを [saved] と [savedSubjects] に残す板のファイルの保存。
 * [error] を渡すと、`SETTING.TXT` の保存が、その例外を投げる。[deleteError] を渡すと、ディレクトリを消す操作が、消さずにその例外を投げる。
 * [subjectReadError] と [subjectSaveError] を渡すと、`subject.txt` を読む操作と保存する操作が、その例外を投げる。
 * [datReadError] と [datSaveError] を渡すと、dat を読む操作と保存する操作が、その例外を投げる。
 * dat を保存すると、保存済みのキーの Flow が新しい集合を出す。
 */
class FakeBoardFileStore(
    private val error: IOException? = null,
    private val deleteError: IOException? = null,
    private val subjectReadError: IOException? = null,
    private val subjectSaveError: IOException? = null,
    private val datReadError: IOException? = null,
    private val datSaveError: IOException? = null,
) : BoardFileStore {
    /** 保存した `SETTING.TXT`。キーは、板のディレクトリの名前。 */
    val saved = mutableMapOf<String, ByteArray>()

    /** 保存した `subject.txt`。キーは、板のディレクトリの名前。 */
    val savedSubjects = mutableMapOf<String, ByteArray>()

    /** 保存した dat。外側のキーは板のディレクトリの名前、内側のキーはスレッドのキー。 */
    val savedDats = mutableMapOf<String, MutableMap<String, ByteArray>>()

    private val datVersion = MutableStateFlow(0)

    /** 消すように頼まれた板のディレクトリの名前。頼まれた順。 */
    val deleted = mutableListOf<String>()

    override suspend fun saveSetting(
        directoryName: String,
        bytes: ByteArray,
    ) {
        error?.let { throw it }
        saved[directoryName] = bytes
    }

    override suspend fun readSubject(directoryName: String): ByteArray? {
        subjectReadError?.let { throw it }
        return savedSubjects[directoryName]
    }

    override suspend fun saveSubject(
        directoryName: String,
        bytes: ByteArray,
    ) {
        subjectSaveError?.let { throw it }
        savedSubjects[directoryName] = bytes
    }

    override suspend fun deleteBoardDirectory(directoryName: String) {
        deleteError?.let { throw it }
        deleted += directoryName
        saved.remove(directoryName)
        savedSubjects.remove(directoryName)
        savedDats.remove(directoryName)
    }

    override suspend fun <T> readDat(
        directoryName: String,
        threadKey: String,
        block: (stream: InputStream) -> T,
    ): T? {
        datReadError?.let { throw it }
        val bytes = savedDats[directoryName]?.get(threadKey) ?: return null
        return ByteArrayInputStream(bytes).use(block)
    }

    override suspend fun saveDat(
        directoryName: String,
        threadKey: String,
        bytes: ByteArray,
    ) {
        datSaveError?.let { throw it }
        savedDats.getOrPut(directoryName) { mutableMapOf() }[threadKey] = bytes
        datVersion.update { it + 1 }
    }

    override fun savedDatKeys(directoryName: String): Flow<Set<String>> =
        datVersion.map { savedDats[directoryName]?.keys.orEmpty().toSet() }
}
