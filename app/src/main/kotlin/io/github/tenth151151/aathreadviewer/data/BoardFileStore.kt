package io.github.tenth151151.aathreadviewer.data

import java.io.IOException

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
}
