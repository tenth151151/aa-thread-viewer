---
paths:
  - "app/src/**"
---

# アーキテクチャのルール

本プロジェクトの設計の方針と、パッケージの分け方を定めます。アプリのコードを追加、変更、レビューするときは、必ず従います。

## 読むルール

architecture のルールは 4 つに分かれていて、触るファイルに合わせて読みます。依存やビルドのファイルを変えるときに読むルールも、下の表にあります。`paths` による読み込みは、`sed -i` などのシェルのコマンドでファイルを変えるときには起きないので、そのときは、この表のファイルを Read で読みます。

| ファイル | 中身 | 読むとき (断りがなければ `app/src/` の下) |
|---|---|---|
| このファイル (`.claude/rules/architecture.md`) | 層、例外の扱いの共通の部分、ログ、DI の共通の部分、パッケージ | どのファイルを触るときも |
| `.claude/rules/architecture-ui.md` | 画面の設計と切り替え、ViewModel、読んだ位置の画面側 | 画面のパッケージ (`boardlist`、`threadlist`、`thread`、`fontlicense`、`ui`)、`MainActivity.kt`、`AatvNavDisplay.kt`、`BackStack*.kt`、名前に `Screen`、`ViewModel`、`UiState` を含む Kotlin のファイル |
| `.claude/rules/architecture-data.md` | スレッドの切り替え、Repository とデータ源、DI の残り、Room、OkHttp | `data/`、`dat/`、`di/`、`log/` |
| `.claude/rules/architecture-test.md` | テストの書き方 | `test/` |
| `.claude/rules/build-upgrades.md` | 版を上げたり、依存を足したりするときの注意 | 依存やビルドのファイル (`gradle/libs.versions.toml`、`app/build.gradle.kts` など。全部は `build-upgrades.md` の `paths`) |

## 層

設計は、Android の公式ガイド (Guide to app architecture) を正にします。クリーンアーキテクチャから取り入れるのは、下の層が画面に依存しないという考え方だけです。domain 層とデータ層の依存の向きは、公式ガイドに従い、domain 層がデータ層に依存する形にします。公式の勧めとの違いを書いた決まりは、その決まりに従います。

UI 層とデータ層の 2 層で作ります。

- データは、Repository を通して公開します。データ源が 1 つだけでも、Repository を作ります。
- UI 層 (Composable、ViewModel) は、データベース、DataStore、SharedPreferences、Firebase の API などのデータ源を直接使いません。
- `data/` と `dat/` は、画面のパッケージ (機能のパッケージ、ルートのパッケージ、`ui/`) に依存しません。
- domain 層 (UseCase) は、必要になるまで作りません。足すのは、次のどちらかのときです。
  - 複数の ViewModel で、データ層とやり取りする同じロジックを使うとき。
  - ViewModel のロジックが複雑になったとき。

(確かめた記録: `docs/verification/architecture-direction.md` の「公式ガイドの依存の向き」の節)

スレッドを塞ぐ処理 (ブロッキングの I/O、重い CPU の処理) をする suspend 関数を持つクラスは、層を問わず、`.claude/rules/architecture-data.md` の「スレッドの切り替え」の節に従います。`data/` などの外でそのクラスを書くときは、`architecture-data.md` は自動では読み込まれないので、Read で読みます。

## 例外の扱い

想定した失敗は、型を決めて捕まえ、理由の分かる形で画面に出します。それ以外の例外は、処理の入口で受けてログに残し、不明な問題が起きたことを画面に出して、アプリを落としません。起きた例外を集める仕組みがないので、落としても開発する側に伝わらず、原因が残ると起動のたびに落ちて利用者が何もできないためです。

処理の入口での受け方は、ViewModel については `.claude/rules/architecture-ui.md` の「ViewModel での例外の受け方」の節、Repository については `.claude/rules/architecture-data.md` の「Repository とデータ源の例外の扱い」の節にあります。

### 想定した失敗

- 捕まえるのは、外から来る失敗 (通信、ファイル、データベース、外から来るデータの解析) として決めた、具体的な型だけです。捕まえるのは、基本は Repository です。捕まえたら、失敗の結果や UI state にして画面に出すか、知らせなくてよいと決めたことを、KDoc かコメントに書きます。
- 広く捕まえてよい相手は、ほかのアプリが実装するもの (`ContentProvider` と、それが返すストリーム) だけです。投げる型を決められないためです。データ源で、その相手への呼び出しだけを囲み、`IOException` などの約束の型に直すか、失敗にしないと決めた値にします (`ContentResolverDatSource`、`LimitedInputStream`)。ライブラリ (OkHttp、Room など) は当たらず、決めた型だけを捕まえます。ただし、`LimitedInputStream` は OkHttp の本文にも使うので、通信の本文の読み込みでも広く捕まえて `IOException` に直します。この例外は、ほかに広げません。

### それ以外の例外

コードの誤り、呼び出し側の誤りを示す `IllegalArgumentException`、データベースを開く段階の `IllegalStateException` などです。

- 受けるには、`log/` の `recoverUnknownError` を使います。受けるのは `Exception` だけで、取り消しの `CancellationException` はこの関数が投げ直すので、場所ごとに書きません。
- 理由の enum の `Unknown` は、ViewModel が使うもので、Repository は返しません。`Result` の失敗が約束の型でないときも、同じに扱います。
- ログは、`UnknownErrorLog` に渡します。`android.util.Log` を直接呼ばず interface にするのは、JVM の単体テストで呼ぶと、今の設定では例外になるためです。
  - 書くのは、どの処理かを示す決まった文と、例外の型とスタックトレースです。例外のメッセージは、debug ビルドでは書き、release ビルドでは書きません (板の URL やファイルのパスが入ることがあるため)。
  - 処理を示す文に、URL、板の名前、スレッドのキー、入力した文字を入れません。
  - 想定した失敗は、`UnknownErrorLog` には残しません。

### 取り消しと、受けられないもの

- コルーチンの取り消し (`CancellationException`) は、失敗として扱いません。取り消しの例外が通りうる所を広く捕まえるときは、先に投げ直します。`runCatching` は `CancellationException` も捕まえるので、そこでは使いません。`CancellationException` は `IllegalStateException` の子なので、`IllegalStateException` を捕まえるときも同じです。`withTimeout` の時間切れの例外 (`TimeoutCancellationException`) は `CancellationException` の子なので、取り消しと同じに投げ直すと、失敗として知らされません。時間切れを失敗として扱うときは、`withTimeout` を呼んだ所で、失敗の結果に直します (`withTimeoutOrNull` を使うなど)。
- `CoroutineExceptionHandler` や既定の例外ハンドラだけで受ける形は作りません。呼ばれたときにはコルーチンが終わっていて、途中の状態のまま画面が残るおそれがあるためです。
- 画面の描画中の例外、処理の入口で囲んだ外で出る例外、`Error` は、受けられず、アプリが落ちます。

(確かめた記録: `docs/verification/error-handling.md` の「公式の資料の向き」と「受けないと落ちること」の節)

## ログ

- ログは、square/logcat の `logcat { "…" }` で書きます (DEBUG 以外は `logcat(LogPriority.WARN) { "…" }` の形です)。`AatvApplication` が出力先を入れ、debuggable なビルドではすべてのレベル、そうでないビルドでは WARN 以上だけを出します。
- `android.util.Log`、`print`、`println`、`System.out`、`System.err`、`printStackTrace` は、直接使いません。例外は `log/AndroidUnknownErrorLog` だけです。`bin/check-direct-logging.sh` が、CI と pre-push で検査します。
- `logcat` はグローバルな関数で、「DI」の節の「グローバルな状態から取り出したりしません」の項の例外です。例外は、`logcat` でのログ出力に限ります。
- レベルは、次のように使い分けます。迷ったら DEBUG にします。この使い分けは、本プロジェクトの決めごとです。

  | レベル | 使うところ |
  |---|---|
  | VERBOSE | 調べものの間だけ要る細かい経過 |
  | DEBUG | 処理の結果 |
  | INFO | まれな節目 |
  | WARN | 想定した失敗 (通信の失敗など) と、処理は続けられたがアプリかデータがおかしいとき |
  | ERROR | `UnknownErrorLog` だけ |
  | ASSERT | 使いません |

- VERBOSE と DEBUG は、書く値を絞りません。例外のメッセージ、URL、利用者が入力した文字も書けます。
- INFO 以上には、クリティカルな情報 (見ている板、スレッド、ファイルを特定できるもの、掲示板から取った中身、利用者が入力した文字、例外のメッセージ。例は、URL、ホスト名、板の名前、板のディレクトリ名、ファイルのパスと URI、スレッドのキーとタイトル、レスの本文、名前、メール欄、ID) を書きません。要るときは、DEBUG に分けて書きます。WARN 以上は debuggable でないビルドでも出るためです。INFO はそのビルドで出しませんが、Android のログのレベルの指針で ERROR と WARN と同じく常に残るログとされているので、同じ扱いにします。
  - `UnknownErrorLog` が debug ビルドで例外のメッセージを出すのは、この決まりの例外です (「例外の扱い」の節)。
- 例外は、スタックトレースごと書きます (`asLog()`)。INFO 以上では、`loggedThrowable(error, includeMessage = false)` でメッセージを除きます。404 などのステータスの失敗は、ステータスだけを書きます。
- `Log.e` は、debug ビルドで、原因の連なりに `UnknownHostException` があると、スタックトレースを出さないと、`Log` のリファレンスの記述から読めます (動かして確かめていません。確かめた記録: `docs/verification/error-handling.md` の「Log.e と UnknownHostException」の節)。
- Issue や PR にログを貼るときは、URL、レスの内容、ほかの上のクリティカルな情報を除きます。
- 1 行や 1 レスごとの繰り返しの中と、描画 (Composable の本体) の中には、書きません。
- タグは呼び出した所の `this` のクラス名になるので、コルーチンのブロックの中では直接呼ばず、クラスの関数から呼びます。

(確かめた記録: `docs/verification/logging.md` の「レベルの使い分け」と「タグになるクラス名」の節)

## DI

Hilt を使い、コンストラクタ注入を守ります。ViewModel の DI は `.claude/rules/architecture-ui.md` の「ViewModel の DI」の節、Module の書き方などは `.claude/rules/architecture-data.md` の「DI」の節にあります。

- `Application` のクラス (`AatvApplication`) に `@HiltAndroidApp` を付け、`AndroidManifest.xml` の `<application>` に `android:name` で登録します。`MainActivity` には `@AndroidEntryPoint` を付けます。
- クラスは、依存するものをコンストラクタで受け取ります。クラスの中で依存先を生成したり、グローバルな状態から取り出したりしません。`logcat` でのログ出力の扱いは、「ログ」の節にあります。

## パッケージ

機能ごとに分け、共通の `data/` を置きます (`data/` の中の分け方も含めて、architecture-samples に近い形)。`:app` の 1 モジュールのまま、パッケージで分けます。

- 機能のパッケージに、Screen、ViewModel、UiState と、画面のキー (`BoardListKey` など。Navigation 3 の `NavKey`) をまとめます。
- パッケージを足したら、`.claude/rules/architecture-ui.md` か `.claude/rules/architecture-data.md` の `paths` と、「読むルール」の節の表にも足します。
- Repository (interface と実装) と、Repository が画面に渡す型は、`data/` に置きます。Repository が使う型のうち、特定のデータ源のものではない型 (`BoardUrl`、`FileTooLargeException`) も、`data/` に置きます。
- データ源は、`data/source/` の下に、相手ごとに分けて置きます。データベースは `database/`、端末のファイルは `file/`、通信は `network/` です。複数のデータ源で使うもの (`LimitedInputStream`) は、`data/source/` に置きます。
- UI 層 (機能のパッケージ、ルートのパッケージ、`ui/`) は、`data/source/` を import しません (テストを除きます)。データ源を直接使っていないことを、import から見分けられるようにするためです。
- データベースと通信の型 (`androidx.sqlite`、`androidx.room3`、`android.database`、`okhttp3`) は、`data/` の外で使いません。テストも同じです。依存を組み立てる `di/` だけを除きます。Repository の interface の引数、戻り値、約束の例外にも出しません。保存や通信の方法を変えたときに、画面側を直さずに済むようにするためです。`android.database` を含めるのは、`SQLiteException` の実体が `android.database.SQLException` で、どちらの名前でも捕まえられるためです。
- `BoardDatabase` のパッケージか名前を変えるときは、`app/schemas/` のディレクトリも、同じ名前に移します (書き出し先がクラスの完全な名前で決まるためです)。
- `dat/` には、掲示板のファイル (dat、`SETTING.TXT`、`subject.txt`) の解析 (`Reader` から読んで `Post` などを作る、取得や保存をしないコード) だけを置きます。
- 想定していない例外をログに残す interface と実装と、それを受ける関数、`logcat` の初期化の判定 (`LogSetup.kt`)、ログに渡す例外を作る関数 (`loggedThrowable`) は、`log/` に置きます。
- `dat/` と `ui/theme/` は、共通として今の場所に置きます。
- `MainActivity` と、`NavDisplay` を出す `AatvNavDisplay`、`AatvApplication`、バックスタックの操作の関数 (`BackStack.kt`) は、ルートのパッケージに置きます。
- Hilt の Module と、qualifier (`@Dispatcher`) は、`di/` に置きます。

ルートのパッケージは `io.github.tenth151151.aathreadviewer` で、ファイルは `app/src/main/kotlin/` の下に置きます。

## 根拠の資料

決まりの根拠にした資料の一覧は、`docs/architecture-sources.md` にあります。根拠の資料を探すときに読みます。新しい資料を決まりの根拠にしたときは、その一覧に足します。
