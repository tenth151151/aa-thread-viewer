package io.github.tenth151151.aathreadviewer.data.source.file

import kotlinx.coroutines.flow.Flow
import java.io.IOException
import java.io.InputStream

/**
 * 板ごとのファイル (`SETTING.TXT` と `subject.txt`) を保存するデータ源。
 * スレッドを塞ぐ実装は、関数を main-safe にする (受け取ったディスパッチャーで切り替える)。
 */
interface BoardFileStore {
    /**
     * [bytes] を、板のディレクトリ [directoryName] (`BoardUrl.directoryName`) の `SETTING.TXT` として保存する。
     * ディレクトリがなければ作り、あれば使う。`SETTING.TXT` がすでにあれば置き換える。
     * 保存できないときは [IOException] を投げる。このとき、前の `SETTING.TXT` は変えない。
     */
    suspend fun saveSetting(
        directoryName: String,
        bytes: ByteArray,
    )

    /**
     * 板のディレクトリ [directoryName] (`BoardUrl.directoryName`) を、中身ごと消す。ディレクトリがなければ、何もせず成功する。
     * 消せないときは [IOException] を投げる。このとき、一部のファイルだけが消えていることがある。
     * [directoryName] が、板のデータを置く場所の直下の 1 つの名前ではないとき (空、`.`、`..`、`/` を含む名前など) は、何も消さずに [IllegalArgumentException] を投げる。
     * `BoardUrl.directoryName` はこうならない。この例外は呼び出し側の誤りを示すので、呼び出し側は捕まえない。
     */
    suspend fun deleteBoardDirectory(directoryName: String)

    /**
     * 板のディレクトリ [directoryName] (`BoardUrl.directoryName`) の `subject.txt` を、保存したバイト列のまま返す。
     * ディレクトリか `subject.txt` がないときは null を返す。読めないときは [IOException] を投げる。
     */
    suspend fun readSubject(directoryName: String): ByteArray?

    /**
     * [bytes] を、板のディレクトリ [directoryName] (`BoardUrl.directoryName`) の `subject.txt` として保存する。
     * ディレクトリがなければ作り、あれば使う。`subject.txt` がすでにあれば置き換える。
     * 保存できないときは [IOException] を投げる。このとき、前の `subject.txt` は変えない。
     */
    suspend fun saveSubject(
        directoryName: String,
        bytes: ByteArray,
    )

    /**
     * 板のディレクトリ [directoryName] (`BoardUrl.directoryName`) の `dat/<[threadKey]>.dat` を読み、ストリームを [block] に渡して、[block] の結果を返す。
     * ストリームは、[block] が終わったら閉じる。ファイルがないとき (板のディレクトリや `dat/` がないときを含む) だけ、[block] を呼ばずに null を返す。
     * 読めないときは [IOException] を投げる。`dat/<[threadKey]>.dat` が普通のファイルでないとき (ディレクトリなど) と、途中の `dat` が、ディレクトリではないときも、読めないときに含める。[block] の中で起きた例外は、そのまま投げる。
     * [threadKey] が数字だけ (`[0-9]+`) でないときは、ファイルに触らずに [IllegalArgumentException] を投げる。この例外は呼び出し側の誤りを示すので、呼び出し側は捕まえない。
     */
    suspend fun <T> readDat(
        directoryName: String,
        threadKey: String,
        block: (stream: InputStream) -> T,
    ): T?

    /**
     * [bytes] を、板のディレクトリ [directoryName] の `dat/<[threadKey]>.dat` として保存する。
     * ディレクトリ (`dat/` を含む) がなければ作り、あれば使う。同じ名前のファイルがすでにあれば置き換える。
     * 保存できないときは [IOException] を投げる。このとき、前のファイルは変えない。
     * [threadKey] が数字だけ (`[0-9]+`) でないときは、ファイルに触らずに [IllegalArgumentException] を投げる。この例外は呼び出し側の誤りを示すので、呼び出し側は捕まえない。
     */
    suspend fun saveDat(
        directoryName: String,
        threadKey: String,
        bytes: ByteArray,
    )

    /**
     * 板のディレクトリ [directoryName] の `dat/` の下にある、保存済みの dat のキーの集合を出す。
     * 集め始めたときに、今の集合を 1 回出す。そのあと、同じインスタンスの [saveDat] で保存できて集合が変わったときに、新しい集合を出す (同じキーを保存し直して集合が変わらないときは出さない)。
     * 別のインスタンスや、ほかのプロセスによる変更では出さない。
     * 数えるのは、名前が `<数字だけ>.dat` のファイルだけ。ディレクトリや `dat/` がないときは、空の集合を出す。
     * 一覧を読めないときも、空の集合を出し、例外を Flow から外に出さない。
     */
    fun savedDatKeys(directoryName: String): Flow<Set<String>>
}
