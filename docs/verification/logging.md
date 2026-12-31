# ログ

`.claude/rules/architecture.md` の「ログ」の節の根拠と、確かめた記録です。

## レベルの使い分け

対象の決まりは、ログのレベルの使い分けと、INFO 以上にクリティカルな情報を書かないことです。

- どの失敗をどのレベルにするかの指針は、下の 2 つの公式のページと `android.util.Log` のリファレンスには見つからなかったので、ログのレベルの使い分けはこのプロジェクトの決めごとです。
- Android のログのレベルの指針 (https://source.android.com/docs/core/tests/debug/understanding-logging): "These logs are always kept."
- ログのリスクのページ (https://developer.android.com/privacy-and-security/risks/log-info-disclosure): "use tools like R8 to remove all log levels except warning and error."

## square/logcat のソース

対象の決まりは、`logcat` でログを書き、`AatvApplication` が出力先を入れることです。

square/logcat 0.4 のソースを読んで分かったこと:

- `AndroidLogcatLogger.installOnDebuggableApp` は、`ApplicationInfo.FLAG_DEBUGGABLE` が立っていないと、何もしません。debuggable でないビルドでも WARN 以上を出すので、`AatvApplication` は、`LogcatLogger.install()` をして、`AndroidLogcatLogger(minPriority)` を `LogcatLogger.loggers` に足します。最小のレベルと debuggable の判定は、`log/LogSetup.kt` にあります。
- `AndroidLogcatLogger` の `isLoggable` は、`minPriority` 以上のレベルで true を返します。
- `logcat` は、install していないときと、出すレベルの出力先がないときは、文を作るラムダを呼びません。そのため、install しない単体テストでは、`android.util.Log` は呼ばれません。
- タグを指定しないと、`this` のクラス名 (パッケージと、`$` から後ろを除いたもの) になります。

## タグになるクラス名

対象の決まりは、`logcat` をコルーチンのブロックの中で直接呼ばず、クラスの関数から呼ぶことです。

logcat 0.4、kotlinx.coroutines 1.11.0 の JVM の単体テストで、`OkHttpSource` のコルーチンのブロックの中に一時的に呼び出しを足して 1 回ずつ動かすと、タグは、`async` の中では `DeferredCoroutine`、`coroutineScope` の中では `ScopeCoroutine`、`withContext` の中では `DispatchedCoroutine` でした。`OkHttpSource` の private の関数から呼ぶと、`OkHttpSource` でした。

## OkHttpSource のログ

対象の決まりは、debuggable でないビルドでは WARN 以上だけを出し、INFO 以上にクリティカルな情報を書かないことです。

Android 17 のエミュレータの使い捨てのアプリで、`OkHttpSource` のログを、次の場面ごとに 1 回ずつ見ました。

- debuggable でないビルド (R8 なし): 3 回の取得が成功した場面では、ログは出ませんでした。404 では、ステータスと時間の WARN だけが出ました。名前解決の失敗 (`UnknownHostException`) では、例外の型の名前、スタックトレース、原因の型 (`GaiException`) を書いた WARN だけが出て、URL、ホスト名、例外のメッセージは出ませんでした。
- debuggable なビルド: 成功は DEBUG に出ました。404 と名前解決の失敗では、WARN と、URL を書いた DEBUG が出ました。
- `Range` を付けた取得、取り消し、URL を読めないときの端末でのログと、R8 を有効にしたビルドは、確かめていません。
