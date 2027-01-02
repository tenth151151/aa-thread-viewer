---
paths:
  - "app/src/{main,test}/kotlin/**/{data,dat,di,log}/**"
---

# データ層と DI のアーキテクチャのルール

`data/`、`dat/`、`di/`、`log/` の決まりです。`.claude/rules/architecture.md` とあわせて従います。

## スレッドの切り替え

スレッドを塞ぐ処理 (ブロッキングの I/O、重い CPU の処理) をする suspend 関数を持つクラスは、その関数を main-safe (メインスレッドから呼んでも安全) にします。層は問いません。Repository、データ源、UseCase が対象です。公式の Coroutines のベストプラクティスのページとデータ層のページが、処理をするクラスの責任としているためです。

- 切り替えは、処理をするクラス自身が `withContext` で行います。呼び出し側 (ViewModel など) には任せません。
- 切り替えに使うディスパッチャーは、コンストラクタで受け取ります。`Dispatchers.IO` などを `withContext` やコルーチンの起動に直接書きません。JVM のテストで動かさないデータ源の実装 (`ContentResolverDatSource` など) も対象です。
- ディスパッチャーの引数に、既定値を付けません。渡し忘れをコンパイルで見つけるためと、テストで差し替え忘れたときに本物のディスパッチャーで動くのを防ぐためです。Hilt の Module (`di/` の `DispatchersModule`) の qualifier `@Dispatcher(AatvDispatchers.<種類>)` で必ず渡します。`AatvDispatchers` の種類は今は `IO` だけです。`Default` などが要るときは、enum に種類を足し、`DispatchersModule` に `@Provides` を足します。渡し忘れの確かめは、`.claude/rules/build-upgrades.md` の「Hilt の注意」の節の「渡し忘れ」の項にあります。
- `DispatchersModule` で渡すディスパッチャーは、ブロッキングの I/O をするなら `Dispatchers.IO`、CPU の処理だけなら `Dispatchers.Default`、両方を 1 つの流れでするなら `Dispatchers.IO` にします。この使い分けは、公式の例に合わせた本プロジェクトの決まりです。
- データ源と、それを使う Repository が、どちらもブロッキングの処理を含むときは、両方が自分で切り替えます (`ContentResolverDatSource` と `DefaultThreadRepository`)。両方に同じ `Dispatchers.IO` を渡します。解析はデータ源の `read` に渡すブロックの中で動くので、Repository に別のディスパッチャーを渡しても、解析のスレッドは変わりません。
- ViewModel は対象外です (`.claude/rules/architecture-ui.md` の「ViewModel の DI」の節)。
- Room の DAO を呼ぶだけのデータ源 (`RoomBoardStore`、`RoomReadingPositionStore`) は、自分で切り替えません。DAO の問い合わせは、データベースの `setQueryCoroutineContext` に渡したディスパッチャーで動くためです (`DatabaseModule`。次の項の場合を除きます)。DAO の呼び出しと軽い詰め替えのほかに、ブロッキングの処理や重い CPU の処理を足すときは、この節のほかの決まりのとおり、自分で切り替えます。この配線を確かめる JVM のテストは、今はありません。
- `CoroutineStart.UNDISPATCHED` で起こしたコルーチンは、最初に中断するまで、呼び出し元のスレッドで動きます。scope と同じディスパッチャーへの `withContext` も、scope と同じディスパッチャーを渡した Room の DAO の呼び出しも、別のスレッドに移すとは限らないので、ブロッキングの処理が呼び出し元 (メインスレッドのこともある) で動くことがあります。この形でブロッキングの処理を呼びません。受けた順を保つために `UNDISPATCHED` を使うときは、順番 (ロックなど) を取ったあと、ブロッキングの処理の前に、`yield()` で scope のディスパッチャーに移します (例は `DefaultReadingPositionRepository.save`)。
- JVM でテストするクラスは、渡したディスパッチャーで処理が動くことを、テストで確かめます。書き方は、`/tdd` スキルの「ディスパッチャーを受け取るクラスのテスト」の節にあります。

(確かめた記録: `docs/verification/threading.md` の「main-safe にする責任」と「ディスパッチャーの注入」と「Room の DAO が動くディスパッチャー」の節)

## Repository とデータ源の例外の扱い

何を捕まえるかは、`.claude/rules/architecture.md` の「例外の扱い」の節にあります。

- Repository の interface の KDoc には、失敗を何で返すか (結果の型など) と、それ以外の例外は捕まえずに投げることを書きます (interface 全体に 1 文でかまいません)。例外の型の名前まで書くのは、呼び出し側が型を見て扱うとき (約束の例外で終える形の `observeBoards()` など) と、引数の誤りで投げるとき (`ThreadRepository` の `IllegalArgumentException`) です。結果の型で返すときは、もとの例外の型を書かなくてかまいません。Flow を約束の例外で終える形にするとき (`BoardRepository.observeBoards()`) は、想定した失敗を `data/` に置いた独自の例外 (`BoardListLoadException`) に直して終えます (集める ViewModel の扱いは、`.claude/rules/architecture-ui.md` の「ViewModel での例外の受け方」の節)。
- Repository で広く受けてよいのは、呼び出し側に例外を返せない `@ApplicationScope` の処理の入口だけです。今、これに当たるのは `DefaultReadingPositionRepository.save` だけです。受けた例外は、画面には出さず、ログに残します。
- アプリが保存した板の URL を `BoardUrl.parse` で読めないときは、アプリの側の誤りとして、Repository は `IllegalArgumentException` を投げ、想定していない例外の扱いになります (`DefaultThreadRepository` と `DefaultThreadListRepository`)。板をデータごと消すとき (`DefaultBoardRepository.deleteBoard`) は、`DeleteBoardResult.Failed` を返します。

## DI

- Repository とデータ源は、interface と、`@Inject constructor` の実装にします。Module の `@Binds` で、interface に実装を結び付けます。
- 自分で持っていないクラス (Android の framework のクラスや外部のライブラリのクラス。`ContentResolver`) は、コンストラクタに `@Inject` を付けられないので、Module の `@Provides` で渡します。
- enum の値のように、`@Inject constructor` で作れない値 (`BoardType`) も、Module の `@Provides` で渡します。
- 板のデータのディレクトリ (`filesDir/boards`) は、qualifier `@BoardsDirectory` を付けた `File` で、`DataModule` の `@Provides` から渡します。データ源が `Context` に頼らず、JVM のテストで本物のファイルを書けるようにするためです。
- Hilt の Module は、`di/` に置きます。`@InstallIn(SingletonComponent::class)` を付けます。
- 同じ型の束縛が複数あるときは、qualifier で区別します (ディスパッチャーは `@Dispatcher(AatvDispatchers.IO)` です。「スレッドの切り替え」の節)。`Context` が要るときは、`@ApplicationContext` で受け取ります。
- Hilt と Room の版を上げたり、足したりするときの注意は、`.claude/rules/build-upgrades.md` の「Hilt の注意」と「Room の注意」の節にあります。

(確かめた記録: `docs/verification/threading.md` の「Hilt で渡すクラス」の節)

### Room のデータベース

- `BoardDatabase` は、アプリで 1 つにし、`di/DatabaseModule` の `@Singleton` の `@Provides` で渡します。ドライバーと、問い合わせを動かすディスパッチャーも、そこで渡します。
- enum の保存: `BoardType` などの enum は、Room に定数の名前の文字列で保存されます (`TypeConverter` はなく、スキーマの JSON で `type` 列は `TEXT` です)。保存した値が読めなくなるので、定数の名前を変えません。
- データベースの version を上げるときは、保存してあるデータを残す移行を付けます。`fallbackToDestructiveMigration` の類い (データを消して作り直す設定) は使いません。移行は、JVM のテストで確かめます (`.claude/rules/architecture-test.md` の「テスト」の節)。
- Room の `@Upsert` は使いません。例外のメッセージで主キーの重なりを見分けるので、`message` が null になる JVM の単体テストでは、主キーが重なる書き込みが失敗するためです (Room 3.0.3)。`SQLiteException` のメッセージに頼る処理の JVM の単体テストは、`.claude/rules/architecture-test.md` の「Room のテスト」の節を見ます。

(確かめた記録: `docs/verification/threading.md` の「Room のデータベースと scope」の節、`docs/verification/room.md` の「SQLiteException のメッセージと @Upsert」の節)

### OkHttpClient

- `OkHttpClient` は、アプリで 1 つにし、`di/NetworkModule` の `@Singleton` の `@Provides` で渡します。接続のプールとスレッドのプールをクライアントごとに持つためです。
- https から http への転送を追うと、暗号化されない通信に落ちるので、スキームをまたぐ転送は追いません (`followSslRedirects(false)`)。
- 呼び出し全体のタイムアウトは 30 秒にします (`callTimeout`)。OkHttp 5.5.1 は、既定では呼び出し全体のタイムアウトがなく、本文を少しずつ返すサーバーだと、読み込みの上限の大きさまで終わらないおそれがあるためです (この挙動は確かめていません)。
- dat の取得だけ、呼び出しごとのタイムアウトを 120 秒にします (`DefaultThreadRepository` の `FETCH_TIMEOUT`)。`SETTING.TXT` と `subject.txt` は `null` を渡し、30 秒のままです。約 2.2 Mbps より遅い回線では上限の大きさの dat を取り切れないことがあり、本文を少しずつ返す相手には 120 秒まで待つことを、受け入れた値です。

(確かめた記録: `docs/verification/okhttp-timeout.md` の「クライアントの呼び出し全体のタイムアウト」と「dat の取得の 120 秒」の節)

### 画面より長く続ける処理

処理を動かす scope は、次の基準を上から順に当てはめて選びます。画面を閉じても取得を続けるなど、求めることが変わったら、この基準で選び直します。

- アプリが終了しても終える必要がある処理と、画面を閉じている間も定期的に動かす処理は、WorkManager を候補にし、先にユーザーに相談します。
- そのほかで、利用者がデータを追加、変更、削除する操作は、公式のサンプルと同じく、ViewModel が `viewModelScope` から Repository の suspend 関数を呼びます (例は板の表示名の変更と削除です)。5 秒以上かかりうる操作を足すときは、先にユーザーに相談します。公式の State production のページが、5 秒以上かかる要求に `viewModelScope` を使わないよう勧めているためです。画面を閉じても終えたいと決めたもの (例は読んだ位置の保存) は、次の項に当てます。
- そのほかで、画面を閉じても (呼び出し側のコルーチンが取り消されても) 終えたい処理は、Repository が、qualifier `@ApplicationScope` の `CoroutineScope` をコンストラクタで受け取って起こします。Repository は自分で scope を作りません。
- 画面を閉じたら要らなくなる処理は、5 秒を超えることがあっても `viewModelScope` で動かします。公式の State production のページは、5 秒以上かかる要求には `viewModelScope` でなく WorkManager を使うよう勧めていますが、閉じたら要らない処理を WorkManager で最後まで動かす必要はないためです。今の dat の取得は、これに当たります。

`@ApplicationScope` の処理には、次の決まりがあります。

- scope は `di/CoroutineScopeModule` の `@Singleton` の `@Provides` で渡し、引数に既定値を付けません。
- 呼んだ順に保存と読み出しをするために Repository のインスタンスで順番を保つときは、`di/DataModule` の束縛に `@Singleton` を付けます。インスタンスが分かれると、順番が保たれないためです (例は `DefaultReadingPositionRepository`)。
- 読んだ位置の保存に、タイマーは使いません。画面より長く生きる場所で保存を遅らせると、板を消したあとに記録が書かれるおそれがあるためです。

(確かめた記録: `docs/verification/threading.md` の「Room のデータベースと scope」と「処理を動かす scope の選び方」の節)
