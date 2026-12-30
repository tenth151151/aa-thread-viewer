package io.github.tenth151151.aathreadviewer.data.source.file

import java.io.IOException
import java.io.InputStream

/**
 * dat のストリームとファイル名を渡すデータ源。
 * スレッドを塞ぐ実装は、[read] を main-safe にする (受け取ったディスパッチャーで切り替える)。
 */
interface DatSource {
    /**
     * [uri] を開き、ストリームとファイル名を [block] に渡して、[block] の結果を返す。ストリームは、[block] が終わったら閉じる。
     * ファイル名は、取れないときは null。取れないことは、失敗にしない。
     * 開けないときは [IOException] を投げる。[block] の中で起きた例外は、そのまま投げる。
     */
    suspend fun <T> read(
        uri: String,
        block: (stream: InputStream, fileName: String?) -> T,
    ): T
}

// dat を読む大きさの上限は 32 MiB。端末の dat ([DatSource]) と、取る dat ([HttpSource]) で同じ値を使う。これを超えると、解析の途中でも読むのをやめて [FileTooLargeException] にする。
// Android 17 のエミュレータ (heap の上限 192 MB) で、上限を上げて測ると、32 MB、48 MB、64 MB の dat はどれも表示できた。
// 開いた直後の Java Heap は、32 MB で約 65 MB、48 MB で約 88 MB、64 MB で約 120 MB だった。
// heap の上限は端末ごとに違うので、192 MB より小さい端末でも余裕を残すため、上限は 32 MiB にしている。
// この測定は、端末の dat を読みながら解析する経路のもので、取る dat の経路は測っていない。
// 取る dat は、応答の全体をバイト列に持ってから解析し、保存が終わるまでそのバイト列を持つので、同じ大きさでも、端末の dat より heap を多く使うかもしれない (推論)。
internal const val MAX_DAT_BYTES = 32 * 1024 * 1024
