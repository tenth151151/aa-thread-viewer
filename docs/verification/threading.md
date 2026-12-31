# スレッドの切り替えと DI

`.claude/rules/architecture-data.md` の「スレッドの切り替え」と「DI」の節の根拠です。

## main-safe にする責任

対象の決まりは、スレッドを塞ぐ処理をする suspend 関数を、処理をするクラス自身が main-safe にすることです。

Coroutines のベストプラクティス (https://developer.android.com/kotlin/coroutines/coroutines-best-practices) と Data layer (https://developer.android.com/topic/architecture/data-layer): 公式の Coroutines のベストプラクティスのページは、main-safe にすることを「処理をするクラスの責任」とし、アプリのすべてのクラスに当てはまるとしています。データ層のページも、長く塞ぐ処理をするクラスが、自分の処理を適切なスレッドに移す責任を持つとしています。

## ディスパッチャーの注入

- ディスパッチャーをコンストラクタで受け取り、`Dispatchers.IO` などを直接書かない決まりの根拠: 公式のページが、`Dispatchers` を直接書かず、アプリではディスパッチャーを注入するよう求めています。
- ディスパッチャーの引数に既定値を付けない決まりについて: 公式のページの例は、既定値 (`Dispatchers.Default`) を付けていますが、ページに既定値の理由の説明はありません。
- `DispatchersModule` で渡すディスパッチャーの使い分け (ブロッキングの I/O をするなら `Dispatchers.IO`、CPU の処理だけなら `Dispatchers.Default`、両方なら `Dispatchers.IO`) は、公式のページがはっきり書いているものではなく、公式の例に合わせた本プロジェクトの決まりです。
- `RoomBoardStore` は自分でスレッドを切り替えない決まりについて: Room の DAO が main-safe だと明記した公式の文は、見つかっていません。

## Hilt で渡すクラス

対象の決まりは、自分で持っていないクラスを、Module の `@Provides` で渡すことです。

Hilt の基本 (https://developer.android.com/training/dependency-injection/hilt-android): 公式のページは、外部のライブラリのクラス (Retrofit、OkHttpClient、Room のデータベースなど) は自分で持っていないので、コンストラクタ注入ができず、Hilt の Module の `@Provides` を付けた関数で渡せるとしています。

## Room のデータベースと scope

- `BoardDatabase` をアプリで 1 つにする決まりの根拠。Room のページ (https://developer.android.com/training/data-storage/room): 公式の Room のページが、アプリが単一のプロセスで動くときは、シングルトンのパターンでデータベースのインスタンスを作るよう勧めているためです。今のアプリは単一のプロセスです (`AndroidManifest.xml` に `android:process` の指定がありません)。
- `di/DatabaseModule` でドライバー (`BundledSQLiteDriver`) を渡す理由: Room 3 では、データベースを作るのにドライバーの指定が必須です。
- 画面より長く続ける処理の scope を、Repository がコンストラクタで受け取る決まりの根拠。Data layer (https://developer.android.com/topic/architecture/data-layer): 公式のデータ層のページが、Repository は自分で scope を作らず、コンストラクタで受け取るとしているためです。
- 読んだ位置の保存と読み出しを、1 つの `Mutex` で呼んだ順に行う実装 (`DefaultReadingPositionRepository`) の根拠。kotlinx.coroutines の `Mutex.lock` (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.sync/-mutex/lock.html): kotlinx.coroutines の `Mutex.lock` の資料は、待つ側を先入れ先出しで再開するとしています。
