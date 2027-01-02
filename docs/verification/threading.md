# スレッドの切り替えと DI

`.claude/rules/architecture-data.md` の「スレッドの切り替え」と「DI」の節の根拠です。

## main-safe にする責任

対象の決まりは、スレッドを塞ぐ処理をする suspend 関数を、処理をするクラス自身が main-safe にすることです。

Coroutines のベストプラクティス (https://developer.android.com/kotlin/coroutines/coroutines-best-practices) と Data layer (https://developer.android.com/topic/architecture/data-layer): 公式の Coroutines のベストプラクティスのページは、main-safe にすることを「処理をするクラスの責任」とし、アプリのすべてのクラスに当てはまるとしています。データ層のページも、長く塞ぐ処理をするクラスが、自分の処理を適切なスレッドに移す責任を持つとしています。

## ディスパッチャーの注入

- ディスパッチャーをコンストラクタで受け取り、`Dispatchers.IO` などを直接書かない決まりの根拠: 公式のページが、`Dispatchers` を直接書かず、アプリではディスパッチャーを注入するよう求めています。
- ディスパッチャーの引数に既定値を付けない決まりについて: 公式のページの例は、既定値 (`Dispatchers.Default`) を付けていますが、ページに既定値の理由の説明はありません。
- `DispatchersModule` で渡すディスパッチャーの使い分け (ブロッキングの I/O をするなら `Dispatchers.IO`、CPU の処理だけなら `Dispatchers.Default`、両方なら `Dispatchers.IO`) は、公式のページがはっきり書いているものではなく、公式の例に合わせた本プロジェクトの決まりです。
- Room の DAO を呼ぶだけのデータ源は自分でスレッドを切り替えない決まりの根拠。Data layer (https://developer.android.com/topic/architecture/data-layer) の「Threading」の見出しの下は、Room の suspend のメソッドの呼び出しを、main-safe な API の例に挙げています: "Note that most data sources already provide main-safe APIs like the suspend method calls provided by Room, Retrofit or Ktor."
- 同じ決まりの根拠。Room 3 の `RoomDatabase.Builder` のリファレンス (https://developer.android.com/reference/kotlin/androidx/room3/RoomDatabase.Builder) の `setQueryCoroutineContext`: "Sets the CoroutineContext that will be used to execute all asynchronous queries and tasks, such as Flow emissions and InvalidationTracker notifications."
- 公式の例。Now in Android の `OfflineFirstTopicsRepository.kt` (https://github.com/android/nowinandroid/blob/main/core/data/src/main/kotlin/com/google/samples/apps/nowinandroid/core/data/repository/OfflineFirstTopicsRepository.kt、main ブランチを読んだもの) は、ディスパッチャーを受け取らず、DAO の呼び出しに `withContext` も `flowOn` も付けていません。architecture-samples の `DefaultTaskRepository.kt` (https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/data/DefaultTaskRepository.kt、main ブランチを読んだもの) は、DAO の呼び出しに切り替えを付ける関数と付けない関数があります。

## Room の DAO が動くディスパッチャー

- 確かめたこと: `ReadingPositionDao` の `find`、`upsert`、`observeByBoard` の SQL が、呼び出し側のスレッドではなく、`setQueryCoroutineContext` に渡したディスパッチャーで実行されるか。
- 版と環境: Room 3.0.3、`androidx.sqlite` 2.7.1 (`sqlite-bundled-jvm`)、kotlinx.coroutines 1.11.0、Kotlin 2.5.0、AGP 9.5.3、JDK 25.0.3。開発用のコンテナの JVM の単体テスト (`testDebugUnitTest`)。
- やり方と回数: 使い捨てのテストで、`BundledSQLiteDriver` を包み、`reading_positions` を含む SQL の `prepare` と `step` を呼んだスレッドを記録しました。名前を付けた単一スレッドのディスパッチャーを `setQueryCoroutineContext` に渡し、別の単一スレッドから DAO を呼びました。メモリ上のデータベースとファイルのデータベースで、データベースを開く最初の `find`、`upsert` と `find` を各 100 回、`observeByBoard` の最初の値と `upsert` 1 回のあとの値を見ました。テストは 3 回実行しました。対照として、`setQueryCoroutineContext` を呼ばないメモリ上のデータベースでも、同じ操作をしました。
- 結果: 3 回とも、記録した `prepare` と `step` は、すべて渡したディスパッチャーのスレッドでした。呼び出し側のスレッドの記録はありませんでした。対照では、`DefaultDispatcher-worker` のスレッドでした。
- 確かめていないこと: 端末やエミュレータ、`BoardDao`、`@Transaction` の関数、`SQLiteDriver.open` を呼ぶスレッド。

### `UNDISPATCHED` で起こしたコルーチンから呼ぶとき

次の記録は、`save` に `yield()` のない形のものです。`yield()` のある形の記録は、下の見出しにあります。

- 確かめたこと: `DefaultReadingPositionRepository.save` の INSERT と、`load` の SELECT が実行されるスレッド。
- 版と環境: 上の記録と同じです。
- やり方: 使い捨てのテストで、本物の `DefaultReadingPositionRepository` と `RoomReadingPositionStore`、メモリ上の `BoardDatabase` を使い、`reading_positions` を含む SQL の `step` を呼んだスレッドを記録しました。scope と `setQueryCoroutineContext` の両方に `Dispatchers.IO` を渡し、先に `load` を 1 回呼んでから、名前を付けた単一スレッドで `save` と `load` を交互に 5 回ずつ呼びました。同じスレッドから `Dispatchers.IO` の scope で `UNDISPATCHED` のコルーチンを起こし、その中の `withContext(Dispatchers.IO)` のスレッドも見ました。対照として、scope だけを `Dispatchers.Default` にしました。
- 回数: テストを 6 回実行しました (`save` と `load` は、条件ごとに各 30 回です)。
- 結果: `save` の INSERT は、30 回のうち 29 回が呼び出し元のスレッドで、残りの 1 回は `DefaultDispatcher-worker` のスレッドでした。`load` の SELECT は、30 回とも `DefaultDispatcher-worker` のスレッドでした。`withContext` の中は、呼び出し元のスレッドでした。対照では、`save` の INSERT が呼び出し元のスレッドで実行された記録はありませんでした。
- 確かめていないこと: 端末やエミュレータ、`Dispatchers.Main` からの呼び出し、ファイルのデータベース、ロックを待つときの `save`、残りの 1 回が呼び出し元のスレッドにならなかった理由。

#### `save` がロックを取ったあとに `yield()` を呼ぶ形

- 確かめたこと: `save` の `mutex.withLock` の直後に `yield()` を呼ぶと、INSERT が呼び出し元のスレッドの外で実行されるか。受けた順が保たれるか。`yield()` のない形と、`yield()` の代わりに `withContext(Dispatchers.IO)` で書き込みを囲む形とも比べました。
- 版と環境: 上の記録と同じです。
- やり方: リポジトリの使い捨てのコピーで、本物の `DefaultReadingPositionRepository` と `RoomReadingPositionStore`、メモリ上の `BoardDatabase` を使い、`reading_positions` の INSERT の `prepare` と `step` を呼んだスレッドを記録しました。scope と `setQueryCoroutineContext` の両方に `Dispatchers.IO` を渡し、先に `load` を 1 回呼び、名前を付けた単一スレッドから呼びました。次の場面を見ました。
  - ロックが空き: `save` と `load` を交互に 200 回ずつ呼びます。
  - 作り直したデータベースの最初の `save`: データベースを作り、`load` を 1 回呼んでから `save` する操作を、150 回繰り返します。
  - ロック待ち: 包んだ Store で先の `save` を止めている間に、次の `save` を呼ぶ操作を、200 回繰り返します。
  - 続けて呼ぶ: `save` を 100 件続けて呼び、すぐ `load` する操作を、50 回繰り返します。
- 回数: 形ごとに、テストを 3 回実行しました。
- 結果: 呼び出し元のスレッドで実行された INSERT の `step` の数は、次のとおりでした (3 回の値です)。

  | 場面 (1 回の実行の `save` の数) | `yield()` なし | `yield()` あり | `withContext(Dispatchers.IO)` |
  |---|---|---|---|
  | ロックが空き (200) | 183、183、173 | 0、0、0 | 180、187、185 |
  | ロック待ち (200) | 0、0、0 | 0、0、0 | 0、0、0 |

  - 作り直したデータベースの最初の `save` (各回 150) は、`prepare` と `step` のどちらも、`yield()` なしと `withContext` ではすべて呼び出し元のスレッド、`yield()` ありでは呼び出し元のスレッドが 0 でした。
  - 続けて呼ぶ場面の `yield()` ありでは、3 回の実行のすべてで、50 回とも `load` が最後の値を返し、INSERT の順は呼んだ順でした。呼び出し元のスレッドで実行された INSERT は 0 でした。
  - 続けて呼ぶ場面のほかの 2 つの形では、呼び出し元のスレッドで実行された INSERT の `step` は、各回 5000 件のうち、`yield()` なしが 100、96、95 件、`withContext(Dispatchers.IO)` が 91、93、88 件でした (3 回の値です)。どちらの形も、3 回の実行のすべてで、50 回とも `load` が最後の値を返し、INSERT の順は呼んだ順でした。
- 確かめていないこと: 端末やエミュレータ、`Dispatchers.Main` からの呼び出し、ファイルのデータベース、`load` より先に `save` がデータベースを開く場合、`SQLiteDriver.open` とトランザクションの `BEGIN`、`END` を呼ぶスレッド。

資料の原文は、次のとおりです。

- kotlinx.coroutines の `yield` (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/yield.html):
  - "Suspends this coroutine and immediately schedules it for further execution."
  - "Note: if there is only a single coroutine executing on the current dispatcher, it is possible that yield will not actually suspend."
  - カスタムの `CoroutineDispatcher` について: "this function checks CoroutineDispatcher.isDispatchNeeded and then invokes CoroutineDispatcher.dispatch regardless of the result; no way is provided to change this behavior."
- kotlinx.coroutines の `CoroutineStart.UNDISPATCHED` (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/-coroutine-start/-u-n-d-i-s-p-a-t-c-h-e-d/):
  - "Immediately executes the coroutine until its first suspension point _in the current thread_."
  - "Resumptions from later suspensions will properly use the actual dispatcher from the coroutine's context."

上の `yield` の資料の、実際には中断しないことがあるという注と、測定の結果の関係は、次のとおりです。

- 測定: `Dispatchers.IO` の scope で、`yield()` ありの `save` の INSERT が呼び出し元のスレッドで実行された記録はありませんでした。
- バイトコード: kotlinx.coroutines 1.11.0 の jar を `javap` で読みました。
  - `yield` は、継続が `DispatchedContinuation` のとき、`CoroutineDispatcher.isDispatchNeeded` が true なら `dispatchYield` を呼んで中断します。
  - `CoroutineDispatcher.isDispatchNeeded` は、true を返します。
  - `Dispatchers.IO` の実装 (`DefaultIoScheduler` と、その親の `ExecutorCoroutineDispatcher`、`UnlimitedIoScheduler`) に、`isDispatchNeeded` の上書きはありません。
- 確かめていないこと: `Dispatchers.IO` のほかのディスパッチャーの scope。

## 処理を動かす scope の選び方

対象の決まりは、次の順に当てはめて scope を選ぶことです。アプリが終了しても終える必要がある処理と、画面を閉じている間も定期的に動かす処理は、WorkManager を候補にします。そのほかで、利用者がデータを追加、変更、削除する操作は、画面を閉じても終えたいと決めたものを除き、ViewModel が `viewModelScope` から Repository の suspend 関数を呼びます。5 秒以上かかりうる操作を足すときは、先にユーザーに相談します。残りのうち、画面を閉じても終えたい処理は `@ApplicationScope`、画面を閉じたら要らなくなる処理は `viewModelScope` で動かします。

- Data layer (https://developer.android.com/topic/architecture/data-layer) の「Types of data operations」の見出しの下: "UI-oriented operations are only relevant when the user is on a specific screen," / "App-oriented operations are relevant as long as the app is open." / "Business-oriented operations cannot be canceled."
- State production (https://developer.android.com/topic/architecture/ui-layer/state-production) の「Mutating the UI state from asynchronous calls」の見出しの下: "Don't use the `viewModelScope` to run requests that last for 5 seconds or more. Instead, enqueue them as deferred or long-running work with WorkManager."
- Background tasks overview (https://developer.android.com/develop/background-work/background-tasks): "If the task does not need to continue running while the app is in the background, you should use asynchronous work."
- Task scheduling (https://developer.android.com/develop/background-work/background-tasks/persistent) の「Use WorkManager for reliable work」の見出しの下: "WorkManager is intended for work that is required to run reliably even if the user navigates off a screen, the app exits, or the device restarts. For example:" と、その下の例の 1 つ "Periodically syncing application data with a server."
- 画面を閉じたら要らない処理を、5 秒を超えても `viewModelScope` で動かすのは、State production のページの勧めと違う、本プロジェクトの決まりです。dat の取得は、呼び出しごとのタイムアウトが 120 秒です (`DefaultThreadRepository` の `FETCH_TIMEOUT`)。
- 利用者がデータを追加、変更、削除する操作を `viewModelScope` で動かす決まりの根拠。公式の推奨と、公式のページとサンプルの例が、この形です。サンプルは main ブランチを読んだものです。
  - Architecture recommendations (https://developer.android.com/topic/architecture/recommendations) の "Use coroutines and flows." (Strongly recommended): "`suspend` functions for performing actions using `viewModelScope`"
  - State production (https://developer.android.com/topic/architecture/ui-layer/state-production): 利用者の操作による削除の例が `fun deleteTask() = viewModelScope.launch { tasksRepository.deleteTask(taskId) … }` です。`viewModelScope` のコルーチンについて: "This is typically fine for most requests as they tend to be short lived."
  - architecture-samples の `TaskDetailViewModel.kt` (https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/taskdetail/TaskDetailViewModel.kt): `deleteTask()` は `viewModelScope.launch` から `taskRepository.deleteTask(taskId)` を呼びます。
  - architecture-samples の `DefaultTaskRepository.kt` (https://github.com/android/architecture-samples/blob/main/app/src/main/java/com/example/android/architecture/blueprints/todoapp/data/DefaultTaskRepository.kt): `deleteTask` は suspend の関数で、`localDataSource.deleteById(taskId)` のあとに `saveTasksToNetwork()` を呼びます。`@ApplicationScope` の scope で起こすのは `saveTasksToNetwork` の中で、scope の KDoc は "The coroutine scope used for deferred jobs where the result isn't important, such as sending data to the network." です。
  - Now in Android の `BookmarksViewModel.kt` (https://github.com/android/nowinandroid/blob/main/feature/bookmarks/impl/src/main/kotlin/com/google/samples/apps/nowinandroid/feature/bookmarks/impl/BookmarksViewModel.kt): `removeFromSavedResources` は `viewModelScope.launch` から `setNewsResourceBookmarked(newsResourceId, false)` を呼びます。呼ばれる側の `OfflineFirstUserDataRepository` は、コンストラクタで scope を受け取りません。
- 別の読み方ができる資料。Coroutines のベストプラクティス (https://developer.android.com/kotlin/coroutines/coroutines-best-practices): "If the work to be done is relevant as long as the app is opened, and the work is not bound to a particular screen, then the work should outlive the caller's lifecycle." 例の `bookmarkArticle` は、ブックマークの保存を外の scope の `launch { … }.join()` で行い、コメントは "As we want to complete bookmarking the article even if the user moves away from the screen" です。本プロジェクトは、板の追加、表示名の変更、削除を、画面を閉じても終えたい処理とは決めていません。
- 読んだサンプルの範囲では、データベースとファイルの両方を消す例は見ていません。読んだファイルは、architecture-samples の `TaskDetailViewModel.kt`、`TasksViewModel.kt`、`DefaultTaskRepository.kt`、Now in Android の `BookmarksViewModel.kt`、`OfflineFirstUserDataRepository.kt`、compose-samples の Jetcaster の `EpisodeStore.kt` と `PodcastsRepository.kt` です。
- 板の追加は `SETTING.TXT` の取得を含み、呼び出し全体のタイムアウトは 30 秒です (`NetworkModule`。`DefaultBoardRepository` は、呼び出しごとのタイムアウトに `null` を渡します)。そのため、5 秒を超えることがありえます。これは、State production のページの勧めから外れます。

## Hilt で渡すクラス

対象の決まりは、自分で持っていないクラスを、Module の `@Provides` で渡すことです。

Hilt の基本 (https://developer.android.com/training/dependency-injection/hilt-android): 公式のページは、外部のライブラリのクラス (Retrofit、OkHttpClient、Room のデータベースなど) は自分で持っていないので、コンストラクタ注入ができず、Hilt の Module の `@Provides` を付けた関数で渡せるとしています。

## Room のデータベースと scope

- `BoardDatabase` をアプリで 1 つにする決まりの根拠。Room のページ (https://developer.android.com/training/data-storage/room): 公式の Room のページが、アプリが単一のプロセスで動くときは、シングルトンのパターンでデータベースのインスタンスを作るよう勧めているためです。今のアプリは単一のプロセスです (`AndroidManifest.xml` に `android:process` の指定がありません)。
- `di/DatabaseModule` でドライバー (`BundledSQLiteDriver`) を渡す理由: Room 3 では、データベースを作るのにドライバーの指定が必須です。
- 画面より長く続ける処理の scope を、Repository がコンストラクタで受け取る決まりの根拠。Data layer (https://developer.android.com/topic/architecture/data-layer): 公式のデータ層のページが、Repository は自分で scope を作らず、コンストラクタで受け取るとしているためです。
- 読んだ位置の保存と読み出しを、1 つの `Mutex` で呼んだ順に行う実装 (`DefaultReadingPositionRepository`) の根拠。kotlinx.coroutines の `Mutex.lock` (https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines.sync/-mutex/lock.html): kotlinx.coroutines の `Mutex.lock` の資料は、待つ側を先入れ先出しで再開するとしています。
