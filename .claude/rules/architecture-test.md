---
paths:
  - "app/src/test/**"
---

# テストのアーキテクチャのルール

テストの作りの決まりです。進め方は `.claude/rules/tdd.md` に従います。

## テスト

Fake を使います。

### Fake の作り方

- ViewModel が Repository の interface に依存する決まりは、`.claude/rules/architecture-ui.md` の「ViewModel の DI」の節にあります。
- `FakeXxxRepository` を、テスト用のソースセット (`app/src/test/kotlin/`) に置き、ViewModel のコンストラクタに渡します。Fake の名前は、Repository の interface の名前の前に `Fake` を付けます (`ThreadRepository` なら `FakeThreadRepository`)。
- Fake とテストは、対象と同じパッケージに置きます。
- Repository のテストでは、データ源の Fake を、Repository のコンストラクタに渡します。名前は同じく interface の名前の前に `Fake` を付けます (`FakeDatSource`、`FakeHttpSource`、`FakeBoardStore`、`FakeBoardFileStore`、`FakeReadingPositionStore`)。
- 単体テストは Hilt を使いません。
- モックのライブラリは、使いません。Fake では書きにくいと分かったときだけ、ユーザーに相談します。

### ViewModel のテスト

- コルーチンのテスト用のライブラリ (`kotlinx-coroutines-test`) を使います。書き方は、`/tdd` スキル (`.claude/skills/tdd/SKILL.md`) の「ViewModel のテスト」の節にあります。
- `StateFlow` は、`value` で検証できる形にします。`stateIn(…, SharingStarted.WhileSubscribed(…), …)` で作った `StateFlow` は、集める側がいないと `value` が初期値のままになります。その場合の空の collector の用意の仕方は、`/tdd` スキルの「ViewModel のテスト」の節にあります (出典は `docs/architecture-sources.md` の「出典」の節の Flow のテストのページ)。
- `SavedStateHandle` を受け取る ViewModel の渡し方は、`.claude/rules/architecture-ui.md` の「プロセスが作り直されたあとに戻す状態」の節にあります。

### データ源の確かめ方

データ源の実装は、Fake ではなく、本物に近い相手で確かめます。

- `OkHttpSource` は、`HttpSource` の Fake を作らず、`MockWebServer` (`mockwebserver3`) を相手に、本物の OkHttp で確かめます。`NetworkModule` のクライアントの設定 (転送を追わないこと、呼び出し全体のタイムアウト) も、同じ `MockWebServer` で確かめます (例は `OkHttpSourceTest`)。`MockWebServer` は、HTTP の実物に近い相手で、モックのライブラリとは別のものとして使います。
- `FileBoardFileStore` は、JUnit の `TemporaryFolder` に本物のファイルを書いて確かめます。

### Room のテスト

- `BoardDao` と `RoomBoardStore` と `RoomReadingPositionStore` は、メモリ上の本物の Room のデータベースで確かめます。
  - `RoomReadingPositionStore` のディスパッチャーの切り替えだけは、Room を使わない DAO を渡して確かめます。Room の問い合わせは Room のディスパッチャーで中断するので、呼び出しが未完了かどうかでは区別できないためです。
  - `RoomBoardStore` の読み取りの失敗だけは、`RoomBoardStoreReadFailureTest` で、`TemporaryFolder` のファイルのデータベースを使います。
- DAO のテストは、`testImplementation` の `androidx.sqlite:sqlite-bundled-jvm` と、`Context` を使わない `Room.inMemoryDatabaseBuilder<T>()` に `setDriver(BundledSQLiteDriver())` を渡して、JVM で動かします。`sqlite-bundled` のままだと `UnsatisfiedLinkError` になります (Room 3.0.3、`androidx.sqlite` 2.7.1)。
- 移行は、`BoardDatabaseMigrationTest` で確かめます。`app/schemas/` の古い版の JSON の SQL でファイルのデータベースを作り、`Context` を使わない `Room.databaseBuilder<BoardDatabase>(パス)` で開きます。端末での移行は、このテストでは確かめられません。
- JVM の単体テストでは、`SQLiteException` の `message` が null になるので、メッセージに頼る処理は動きません (Room 3.0.3、`androidx.sqlite` 2.7.1、AGP 9.5.3、Kotlin 2.5.0)。Room の `@Upsert` を使わない決まりは、`.claude/rules/architecture-data.md` の「Room のデータベース」の節にあります (`ReadingPositionDao` は `@Insert(onConflict = OnConflictStrategy.REPLACE)` です)。

(確かめた記録: `docs/verification/room.md` の「移行のテスト」と「SQLiteException のメッセージと @Upsert」の節)

### ログのテスト

- `log/FakeLogcatLogger` を `LogcatLogger.loggers` に足し、`LogcatLogger.install()` をします。install と `loggers` はプロセス全体の状態なので、`@After` で `uninstall()` をして、`loggers` を元に戻します。例は `OkHttpSourceLogTest` です。
- install しない単体テストでは、`logcat` の文を作るラムダは呼ばれず、`android.util.Log` も呼ばれません。
