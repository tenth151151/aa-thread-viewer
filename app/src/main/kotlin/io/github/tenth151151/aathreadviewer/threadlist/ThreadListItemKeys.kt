package io.github.tenth151151.aathreadviewer.threadlist

import io.github.tenth151151.aathreadviewer.dat.SubjectEntry

// スレッドの一覧とは別の LazyColumn (MessageList) の項目の key。
const val MESSAGE_ITEM_KEY = "notice:message"

/**
 * 一覧のスレッドの項目の key を、[threads] と同じ順で返す。
 * key は、スレッドのキーと、同じキーがそれより前に何回出たかの組から作る (1 回目は `thread:<キー>`、2 回目は `thread:<キー>#1`)。
 * 位置は入れない。取り直しで位置がずれても、同じスレッドの key が変わらないようにするため。
 * キーに "#" が入っていて別のスレッドの key と重なるときは、重ならなくなるまで数を進める。
 */
fun threadItemKeys(threads: List<SubjectEntry>): List<String> {
    val seen = mutableMapOf<String, Int>()
    val used = mutableSetOf<String>()
    return threads.map { thread ->
        var count = seen.getOrDefault(thread.key, 0)
        // キーに "#" が入っていて、別のスレッドの key と偶然重なるときは、重ならなくなるまで数を進める。
        var candidate = if (count == 0) "thread:${thread.key}" else "thread:${thread.key}#$count"
        while (!used.add(candidate)) {
            count++
            candidate = "thread:${thread.key}#$count"
        }
        seen[thread.key] = count + 1
        candidate
    }
}

/**
 * 過去ログの項目の key。現行のスレッドの項目 (`thread:` で始まる) とは、先頭が違うので重ならない。
 * 過去ログのキーは、保存した dat のファイル名なので、同じキーが 2 つ出ることはない。
 */
fun pastLogItemKey(key: String): String = "pastlog:$key"
