# アーキテクチャのルール

本プロジェクトの設計の方針と、パッケージの分け方を定めます。アプリのコードを追加、変更するときは、必ず従います。

アプリのコードを追加、変更、レビューするときは、`.claude/rules/architecture-details.md` も読みます。画面ごとの詳細、確かめた事実、資料から分かったことは、そちらに置いています。これから足す確かめた記録と資料の引用は、`docs/verification/` に置きます。

## 画面の設計

MVVM + UDF (単方向データフロー) で作ります。

- ViewModel は画面ごとに置きます。置くのは、画面が状態を持つときか、データ層とやり取りする操作があるときです。再利用する小さな UI の部品には置きません。
  - ここでの状態は、画面に表示するデータなどの、画面の UI state です。スクロールの位置や開け閉めのフラグのような UI 要素の状態 (`remember` や `rememberSaveable` で Composable に持つもの) は入りません。UI 要素の状態は Composable に置いてよく、それだけでは ViewModel を置く理由にしません。公式の state holder のページが、UI 要素の状態を Composable や普通のクラスの state holder に持たせるものとし、UI のロジックを UI の中に直接書くことも認めているためです。
  - ただし、UI 要素の状態でも、ViewModel のビジネスロジックが読んだり書いたりするものは、ViewModel に上げて UI state に含めます。ビジネスロジックが読み書きしないものは、Composable に置きます。例は、板一覧の、板を足すダイアログの開け閉めです。`addBoard` が、ダイアログが開いていないときの操作を受けず (読む)、足せたときにダイアログを閉じる (書く) ため、足している途中か、足せなかった理由と一緒に `BoardListUiState` に持っています。公式の state hoisting のページは、ビジネスロジックが読み書きする UI 要素の状態を、画面の state holder に上げてよいとしています。本プロジェクトでは、これを上げる決まりにします。ダイアログの開け閉めと、足している途中か、足せなかった理由を、1 つの UI state で一緒に扱えるようにするためです。ビジネスロジックで使わない UI 要素の状態は、上げません。
    - スクロールの位置 (`LazyListState`) は、画面が計算した番号などの値を ViewModel のビジネスロジックが使うときも、Composable に置いたままにします。ViewModel は、その値だけをメソッドで受け取り、受け取るたびに UI state を更新しません。公式の state hoisting のページは、`LazyListState` を、当てる UI のロジックに要る高さまで上げるとし ("`LazyListState` is hoisted as high as required for the UI logic that has to be applied.")、例でも Composable に置いています。計算した値だけを ViewModel に渡す形は、このページには書かれていないので、本プロジェクトの決まりです。例は `ThreadViewModel` で、詳細は `.claude/rules/architecture-details.md` の「スレッドの読んだ位置」の節にあります。
- プロセスが作り直されたあとに戻したい画面の状態は、次のように保存します。
  - ViewModel が持つ状態 (ビジネスロジックで使うもの。上の、ビジネスロジックが読み書きする UI 要素の状態を含みます) のうち、作り直されたあとに戻したいものは、`SavedStateHandle` に保存します。何を保存するかは、画面ごとに決めます (詳細は `.claude/rules/architecture-details.md` の「プロセスが作り直されたあとに戻す状態」の節)。`SavedStateHandle` は、ViewModel のコンストラクタで受け取ります。`@HiltViewModel` と `@Inject constructor` の ViewModel (`BoardListViewModel`) は、`SavedStateHandle` を引数に足すだけで、ほかの注釈は要りません。assisted injection (`@AssistedInject`。`ThreadViewModel`) の ViewModel で `SavedStateHandle` を受け取れるかは、確かめていません。
  - UI 要素の状態 (入れかけの文字など。UI のロジックで使うもの) は、Composable の `rememberSaveable` で保存します。
  - 何を保存するかの画面ごとの詳細 (`BoardListViewModel` と `ThreadListViewModel` の例、保存しないもの、確かめた事実) は、`.claude/rules/architecture-details.md` の「プロセスが作り直されたあとに戻す状態」の節にあります。
  - 単体テストは Hilt を使わず、値を入れた `SavedStateHandle` を ViewModel のコンストラクタに渡します。
- ViewModel は `StateFlow<XxxUiState>` で UI state を公開します。
  - データ層から `Flow` で来るデータを UI state に含めるときは、`stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), <初期値>)` で `StateFlow` にして公開します。データ層の `Flow` がないときは、`MutableStateFlow` を読み取り専用の `StateFlow` として公開してかまいません。公式の Architecture recommendations のページが、データが階層のほかの層からのストリームで来るなら、`WhileSubscribed(5000)` の方針の `stateIn` で `uiState` を作る ("Create the `uiState` using the `stateIn` operator with the `WhileSubscribed(5000)` policy if the data comes as a stream of data from other layers of the hierarchy.") とし、データ層からのストリームがない単純なときは、`MutableStateFlow` を不変の `StateFlow` として公開してよい ("For simpler cases with no streams of data coming from the data layer, it's acceptable to use a `MutableStateFlow` exposed as an immutable `StateFlow`.") としているためです。5000 ミリ秒の理由は、このページに書かれていません。
  - `WhileSubscribed(5_000)` の 5000 ミリ秒は、公式の例に合わせた値です。変える理由が出るまで変えません。
  - `BoardListViewModel` と `ThreadListViewModel` の今の形は、`.claude/rules/architecture-details.md` の「UI state の公開」の節にあります。
  - この形のテストの書き方は、「テスト」の節の `StateFlow` の項と、`/tdd` スキルの「ViewModel のテスト」の節に従います。
- 画面からの操作は、次のように受けます。
  - ビジネスロジックが要らない画面の切り替えと、Activity の仕組み (ファイルの選択画面など) を開く操作は、ViewModel を持つ画面でも持たない画面でも、ラムダで呼び出し元に知らせます (今の `BoardListScreen` の `onOpenDat` など)。ViewModel を持つ画面では、`XxxScreen` がこのラムダを呼び出し元から受け取り、ViewModel を経由せずに `XxxContent` へそのまま渡します。公式の UI events のページが、画面の切り替えを UI が扱うもの (UI behavior logic) とし、呼び出し元の Composable にラムダで知らせる例を示しているためです。Activity の仕組みを開く操作は、ViewModel に `Activity` や `Context` を渡さない決まりがあるので、UI で扱います。
  - 画面を切り替える前にビジネスロジック (確かめごとなど) が要るときは、操作を ViewModel のメソッドで受け、結果を UI state に反映します。画面はその UI state を見て、切り替えます (呼び出し元のラムダを呼びます)。ViewModel は画面を切り替えず、UI にイベントも送りません。
    - 切り替え (呼び出し元のラムダを呼ぶこと) は、Composable の本体で直接呼ばず、`LaunchedEffect` の中で呼びます。本体で呼ぶと、組み直すたびに呼ばれて、同じ画面が何度もバックスタックに積まれるためです。呼び出し元のラムダは、`rememberUpdatedState` で持ちます。公式の UI events のページの例も、この形です。
    - 切り替えたあとに、戻ってきたときにまた切り替わらないようにします。ViewModel は画面のエントリーにスコープしていて、次の画面にいる間も残るので、ViewModel の UI state だけで切り替えを決めると、戻ってきたときにまた切り替わるためです。公式のページは、元の画面がバックスタックに残るときは、切り替えるかどうかを示す追加の状態を UI に持つとしています (画面の切り替えのロジックは UI の関心ごとであるため)。例では、操作を受けたときに `rememberSaveable` のフラグを true にし、フラグが true の間だけ UI state を見て切り替え、切り替える直前にフラグを false に戻しています。このフラグと上の `LaunchedEffect` は、UI state を集める `XxxScreen` に置き、状態を持たない `XxxContent` には置きません。
  - それ以外の操作 (状態を変える操作、データ層とやり取りする操作) は、ViewModel のメソッドで受けます。ただし、UI 要素の状態だけを変える操作 (開け閉めの切り替えなど) は、Composable の中で扱ってかまいません。ただし、ビジネスロジックが読んだり書いたりする UI 要素の状態を変える操作は除きます (「画面の設計」の節の、ViewModel に上げる項目。その下のスクロールの位置の項目に当たるものは、除かずに Composable の中で扱います)。
  - ViewModel は、今の状態で受けてはいけない操作を、自分で断ります。画面がボタンを隠したり押せなくしたりするだけにしません。画面の作りが変わったときや、組み直しの間の操作で、ViewModel に届くおそれがあるためです。
    - 受けてはいけない操作は、受けると、次のようになるものです。
      - 同じ処理が重なって動く。
      - 利用者にまだ要る状態や失敗の理由が、意図せず失われる。利用者がやり直すときに、前の失敗の理由を消すのは、これに当たりません。
      - ViewModel が持つ状態や受け取った値から、操作の対象がないと分かる (ダイアログを開いていないのに確定する、端末の dat を更新するなど)。データ層で初めて分かるときは、データ層で扱います。
    - メソッドの先頭で今の状態を見て、何もせずに返ります。入力の誤りのように、利用者が直せるものは、理由を UI state に入れて知らせます。
    - 処理の途中であることは、コルーチンを起こす前に UI state に反映します。続けて呼ばれたときに、2 回目を断るためです。
    - 画面でも、受けない操作のボタンやメニューの項目は、押せなくするか隠します。利用者に、今はできないと分かるようにするためです。
    - 断ることを、ViewModel の単体テストで確かめます。
    - 根拠: 公式の State production のページの `initialize` の例は、2 回目の呼び出しを先頭で断っています。公式の Room の codelab は、保存ボタンの `enabled` と、ViewModel の `saveItem()` の中の確かめの両方で、入力を確かめています。無効な操作を ViewModel で断るべきだとする公式の文は、UI layer の下のページや Architecture recommendations などを調べた範囲 (語句の検索を含みます) では見つかりませんでした。architecture-samples の `TasksViewModel.refresh()` は、更新中の 2 回目の更新を断っていません。すべての操作にこの決まりを当てるのは、本プロジェクトの決めごとです。
- 知らせ (取り直しの失敗、保存できなかったことなど) は、UI state に持たせます。画面 (`XxxScreen`) の `LaunchedEffect` で Snackbar に出し、出し終えたら ViewModel のメソッドを呼んで、UI state から消してもらいます (`ThreadListScreen` の `NoticeEffects` と `ThreadListViewModel.refreshFailureShown()` と `loadFailureShown()` と `saveFailedShown()` と `unknownErrorShown()`、`ThreadScreen` の `NoticeEffects` と `ThreadViewModel.updateNoticeShown()` と `saveFailedShown()` と `unknownErrorShown()`)。「公式の推奨のうち、特に守るものは次のとおりです」の箇条書きの「ViewModel から UI にイベントを送りません」の項に沿う形です。
  - 出し終える前にほかの画面へ移ったときに、同じ知らせがもう一度出ることと、確かめた事実は、`.claude/rules/architecture-details.md` の「知らせ」の節にあります。
- UI state を sealed にするか data class にするかは、画面ごとに決めます。
- ViewModel を持つ画面は、2 つの Composable に分けます。ViewModel を受け取る画面 (例: `XxxScreen(viewModel)`) と、UI state と操作のラムダだけを受け取る、状態を持たない Composable (例: `XxxContent(uiState, onXxx)`) です。プレビューは、状態を持たない Composable で行います。Compose の UI テストは、今は書きません (テストは JVM の JUnit 4 で動かしていて、エミュレータを使う計装テスト (`androidTest`) は使わない前提のためです)。UI テストが要るときは、ユーザーに相談します。
- 画面 (`XxxScreen`) は、`collectAsStateWithLifecycle` (`androidx.lifecycle:lifecycle-runtime-compose`) で UI state を集め、状態を持たない Composable に渡します。このライブラリの版は、`.claude/rules/build-upgrades.md` の「Navigation 3 と Lifecycle の注意」の節を参照してください。

```kotlin
@Composable
fun XxxScreen(
    viewModel: XxxViewModel,
    onNavigateToYyy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // 画面の切り替えのラムダは、呼び出し元から受け取り、ViewModel を通さずにそのまま渡す。
    XxxContent(
        uiState = uiState,
        onXxx = viewModel::onXxx,
        onNavigateToYyy = onNavigateToYyy,
        modifier = modifier,
    )
}

@Composable
fun XxxContent(
    uiState: XxxUiState,
    onXxx: () -> Unit,
    onNavigateToYyy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // uiState を表示し、操作は onXxx や onNavigateToYyy などのラムダで通知する。ViewModel は参照しない。
    // modifier は、最上位のレイアウトに渡す。
}
```

公式の推奨のうち、特に守るものは次のとおりです。

- ViewModel に `Activity`、`Context`、`Resources` を渡しません。ViewModel で `Context` が要りそうなときは、置き場所の層が正しいかを見直します。
- ViewModel から UI にイベントを送りません。イベントは ViewModel で処理し、結果を UI state の更新として反映します。
- ViewModel は、データ層とのやり取りに Kotlin の Flow と、`viewModelScope` で呼ぶ suspend 関数を使います。

### 画面の切り替え

この節と、`.claude/rules/architecture-details.md` の「画面の切り替え」の節 (デコレーター) と、`.claude/rules/build-upgrades.md` の「Navigation 3 と Lifecycle の注意」の節 (足すライブラリと時期) が、画面の切り替えの決まりの正です。ほかの節からは、この節を指します。ViewModel を持つ画面があるときは、`entryDecorators` に `rememberSaveableStateHolderNavEntryDecorator()` と `rememberViewModelStoreNavEntryDecorator()` を、この順で並べます。`entryDecorators` を指定すると既定のリストが置き換わるので、指定するときは `rememberSaveableStateHolderNavEntryDecorator()` を省きません (理由と詳細は、`.claude/rules/architecture-details.md` の「デコレーター」の節にあります)。

- 画面の切り替えには Navigation 3 を使います (`docs/adr/0001-navigation-3.md`)。Navigation Compose は使いません。

#### ViewModel のスコープ

- `NavDisplay` を使うときは、ViewModel を画面のエントリーにスコープします (同じ画面がバックスタックに複数あるときは、エントリーごとに別の ViewModel になります)。
- 画面をまたいで ViewModel を共有したいとき (Activity にスコープして複数の画面で使うものや、複数の画面のエントリーで共有するものを作るとき) は、必ずユーザーに相談します。画面のエントリーにスコープする今の形から外れるためです。

## 層

UI 層とデータ層の 2 層で作ります。

- データは、Repository を通して公開します。データ源が 1 つだけでも、Repository を作ります。
- UI 層 (Composable、ViewModel) は、データベース、DataStore、SharedPreferences、Firebase の API などのデータ源を直接使いません。
- domain 層 (UseCase) は、必要になるまで作りません。足すのは、次のどちらかのときです。
  - 複数の ViewModel で、データ層とやり取りする同じロジックを使うとき。
  - ViewModel のロジックが複雑になったとき。

### スレッドの切り替え

スレッドを塞ぐ処理 (ブロッキングの I/O、重い CPU の処理) をする suspend 関数を持つクラスは、その関数を main-safe (メインスレッドから呼んでも安全) にします。層は問いません。Repository、データ源、UseCase が対象です。公式の Coroutines のベストプラクティスのページは、これを「処理をするクラスの責任」とし、アプリのすべてのクラスに当てはまるとしています。データ層のページも、長く塞ぐ処理をするクラスが、自分の処理を適切なスレッドに移す責任を持つとしています。

- 切り替えは、処理をするクラス自身が `withContext` で行います。呼び出し側 (ViewModel など) には任せません。
- 切り替えに使うディスパッチャーは、コンストラクタで受け取ります。`Dispatchers.IO` などを `withContext` やコルーチンの起動に直接書きません。公式のページが、`Dispatchers` を直接書かず、アプリではディスパッチャーを注入するよう求めているためです。JVM のテストで動かさないデータ源の実装 (`ContentResolverDatSource` など) も対象です。
- ディスパッチャーの引数に、既定値を付けません。Hilt の Module (`di/` の `DispatchersModule`) の qualifier `@Dispatcher(AatvDispatchers.<種類>)` で必ず渡します。`AatvDispatchers` の種類は今は `IO` だけです。`Default` などが要るときは、enum に種類を足し、`DispatchersModule` に `@Provides` を足します。公式のページの例は、既定値 (`Dispatchers.Default`) を付けていますが、ページに既定値の理由の説明はありません。本プロジェクトでは、渡し忘れをコンパイルで見つけるため、テストで差し替え忘れたときに本物のディスパッチャーで動くのを防ぐために、既定値を付けません。渡し忘れの確かめは、`.claude/rules/build-upgrades.md` の「Hilt の注意」の節の「渡し忘れ」の項にあります。
- `DispatchersModule` で渡すディスパッチャーは、ブロッキングの I/O をするなら `Dispatchers.IO`、CPU の処理だけなら `Dispatchers.Default`、両方を 1 つの流れでするなら `Dispatchers.IO` にします。この使い分けは、公式のページがはっきり書いているものではなく、公式の例に合わせた本プロジェクトの決まりです。
- データ源と、それを使う Repository が、どちらもブロッキングの処理を含むときは、両方が自分で切り替えます。理由と詳細は、`.claude/rules/architecture-details.md` の「スレッドの切り替え」の節にあります。
- ViewModel は対象外です。`viewModelScope` は Main に決まっているので、ディスパッチャーを注入しません。テストでは `Dispatchers.setMain` で差し替えます (`/tdd` スキルの「ViewModel のテスト」の節)。
- 例外は、Room の DAO を使う `RoomBoardStore` だけです。ほかのクラスには広げません。Room の DAO は、データベースの `setQueryCoroutineContext` に渡したディスパッチャーで動くので (`DatabaseModule`)、DAO を使う `RoomBoardStore` は自分で切り替えません。Room の DAO が main-safe だと明記した公式の文は、見つかっていません。この `setQueryCoroutineContext` の配線を確かめる JVM のテストも、今はありません。
- JVM でテストするクラスは、渡したディスパッチャーで処理が動くことを、テストで確かめます。書き方は、`/tdd` スキルの「ディスパッチャーを受け取るクラスのテスト」の節にあります。

### 例外の扱い

想定した失敗は、型を決めて捕まえ、理由の分かる形で画面に出します。それ以外の例外は、処理の入口で受けてログに残し、不明な問題が起きたことを画面に出して、アプリを落としません。起きた例外を集める仕組みがないので、落としても開発する側に伝わらず、原因が残ると起動のたびに落ちて利用者が何もできないためです。

想定した失敗は、次のとおりです。

- 捕まえるのは、外から来る失敗 (通信、ファイル、データベース、外から来るデータの解析) として決めた、具体的な型だけです。捕まえるのは、基本は Repository です。捕まえたら、失敗の結果や UI state にして画面に出すか、知らせなくてよいと決めたことを、KDoc かコメントに書きます。
- Repository の interface の KDoc には、失敗を何で返すか (結果の型など) と、それ以外の例外は捕まえずに投げることを書きます (interface 全体に 1 文でかまいません)。例外の型の名前まで書くのは、呼び出し側が型を見て扱うとき (約束の例外で終える形の `observeBoards()` など) と、引数の誤りで投げるとき (`ThreadRepository` の `IllegalArgumentException`) です。結果の型で返すときは、もとの例外の型を書かなくてかまいません。Flow を約束の例外で終える形にするとき (`BoardRepository.observeBoards()`) は、想定した失敗を `data/` に置いた独自の例外 (`BoardListLoadException`) に直して終え、集める ViewModel は、その型だけを失敗の理由にします。
- 広く捕まえてよい相手は、ほかのアプリが実装するもの (`ContentProvider` と、それが返すストリーム) だけです。投げる型を決められないためです。データ源で、その相手への呼び出しだけを囲み、`IOException` などの約束の型に直すか、失敗にしないと決めた値にします (`ContentResolverDatSource`、`LimitedInputStream`)。ライブラリ (OkHttp、Room など) は当たらず、決めた型だけを捕まえます。ただし、`LimitedInputStream` は OkHttp の本文にも使うので、通信の本文の読み込みでも広く捕まえて `IOException` に直します。この例外は、ほかに広げません。

それ以外の例外 (コードの誤り、呼び出し側の誤りを示す `IllegalArgumentException`、データベースを開く段階の `IllegalStateException` など) は、次のように扱います。

- ViewModel の処理の入口 (`launch` の中の全体) と、`stateIn` の上流の、例外を投げうる処理ごとに受けます。
  - `viewModelScope.launch` で起こす処理は、`launch` の中の全体を囲みます。Repository の呼び出しだけでなく、結果を状態に直す処理も囲みます。`launch` で Flow を集めるときは、Flow の `catch` 演算子が下流の例外を受けないので、集める処理の全体を囲みます。
  - `stateIn` の上流 (その中で起こす `launch` を含みます) では、集める Flow は、もとの Flow に `catch` を付けて、もとの側の例外だけを受け、`catch` の中で `recoverUnknownError` を使います (`ThreadListViewModel` の `auxiliary`)。Flow の値を受けて行う処理は、1 回分ごとに `recoverUnknownError` で囲みます (`ThreadListViewModel` の過去ログの集め直し)。
- 受けるには、`log/` の `recoverUnknownError` を使います。受けるのは `Exception` だけで、取り消しの `CancellationException` はこの関数が投げ直すので、場所ごとに書きません。
- 受けたら、ログに残し、途中の状態 (追加中、更新中など) を戻して、「不明な問題が発生しました。」を、想定した失敗と同じ場所に出します。受けたあとの状態は、今の状態から作ります。スレッド一覧で、補助の情報の失敗を知らせない場面は、`.claude/rules/architecture-details.md` の「例外の扱い」の節にあります。
- 主な情報 (スレッドの一覧、スレッドの本文) を読めているときは、補助の情報 (保存済みのスレッドのキー、板の記録、過去ログ、読んだ位置) の失敗で、画面全体を失敗にしません。補助の処理ごとに受け、主な情報を出して、「不明な問題が発生しました。」を知らせます。
- 理由の enum の `Unknown` は、ViewModel が使うもので、Repository は返しません。`Result` の失敗が約束の型でないときも、同じに扱います。
- Repository で広く受けてよいのは、呼び出し側に例外を返せない `@ApplicationScope` の処理の入口だけです。今、これに当たるのは `DefaultReadingPositionRepository.save` だけです。受けた例外は、画面には出さず、ログに残します。
- アプリが保存した板の URL を `BoardUrl.parse` で読めないときは、アプリの側の誤りとして、Repository は `IllegalArgumentException` を投げ、ここに書いた扱いになります (`DefaultThreadRepository` と `DefaultThreadListRepository`)。板をデータごと消すとき (`DefaultBoardRepository.deleteBoard`) は、`DeleteBoardResult.Failed` を返します。

想定していない例外のログは、`UnknownErrorLog` に渡します。ほかのログの決まりは、「ログ」の節にあります。

- 書くのは、どの処理かを示す決まった文と、例外の型とスタックトレースです。例外のメッセージは、debug ビルドでは書き、release ビルドでは書きません (板の URL やファイルのパスが入ることがあるため)。
- 処理を示す文に、URL、板の名前、スレッドのキー、入力した文字を入れません。
- 想定した失敗は、`UnknownErrorLog` には残しません。

取り消しと、受けられないものは、次のとおりです。

- コルーチンの取り消し (`CancellationException`) は、失敗として扱いません。取り消しの例外が通りうる所を広く捕まえるときは、先に投げ直します。`runCatching` は `CancellationException` も捕まえるので、そこでは使いません。`CancellationException` は `IllegalStateException` の子なので、`IllegalStateException` を捕まえるときも同じです。`withTimeout` の時間切れの例外 (`TimeoutCancellationException`) は `CancellationException` の子なので、取り消しと同じに投げ直すと、失敗として知らされません。時間切れを失敗として扱うときは、`withTimeout` を呼んだ所で、失敗の結果に直します (`withTimeoutOrNull` を使うなど)。
- `CoroutineExceptionHandler` や既定の例外ハンドラだけで受ける形は作りません。呼ばれたときにはコルーチンが終わっていて、途中の状態のまま画面が残るおそれがあるためです。
- 画面の描画中の例外、処理の入口で囲んだ外で出る例外、`Error` は、受けられず、アプリが落ちます。
- 根拠と確かめた事実は、`.claude/rules/architecture-details.md` の「例外の扱い」の節にあります。

## ログ

- ログは、square/logcat の `logcat { "…" }` で書きます (DEBUG 以外は `logcat(LogPriority.WARN) { "…" }` の形です)。`AatvApplication` が出力先を入れ、debuggable なビルドではすべてのレベル、そうでないビルドでは WARN 以上だけを出します。
- `android.util.Log`、`print`、`println`、`System.out`、`System.err`、`printStackTrace` は、直接使いません。例外は `log/AndroidUnknownErrorLog` だけです。`bin/check-direct-logging.sh` が、CI と pre-push で検査します。
- `logcat` はグローバルな関数で、「DI」の節の「グローバルな状態から取り出したりしません」の項の例外です。例外は、`logcat` でのログ出力に限ります。
- レベルは、次のように使い分けます。迷ったら DEBUG にします。どの失敗をどのレベルにするかの指針は、下の 2 つの公式のページと `android.util.Log` のリファレンスには見つからなかったので、この使い分けはこのプロジェクトの決めごとです。

  | レベル | 使うところ |
  |---|---|
  | VERBOSE | 調べものの間だけ要る細かい経過 |
  | DEBUG | 処理の結果 |
  | INFO | まれな節目 |
  | WARN | 想定した失敗 (通信の失敗など) と、処理は続けられたがアプリかデータがおかしいとき |
  | ERROR | `UnknownErrorLog` だけ |
  | ASSERT | 使いません |

- VERBOSE と DEBUG は、書く値を絞りません。例外のメッセージ、URL、利用者が入力した文字も書けます。
- INFO 以上には、クリティカルな情報 (見ている板、スレッド、ファイルを特定できるもの、掲示板から取った中身、利用者が入力した文字、例外のメッセージ。例は、URL、ホスト名、板の名前、板のディレクトリ名、ファイルのパスと URI、スレッドのキーとタイトル、レスの本文、名前、メール欄、ID) を書きません。要るときは、DEBUG に分けて書きます。WARN 以上は debuggable でないビルドでも出るためです。INFO はそのビルドで出しませんが、Android のログのレベルの指針 (https://source.android.com/docs/core/tests/debug/understanding-logging) が、ERROR と WARN と同じく "These logs are always kept." としているので、同じ扱いにします。ログのリスクのページ (https://developer.android.com/privacy-and-security/risks/log-info-disclosure) は、"use tools like R8 to remove all log levels except warning and error." としています。
  - `UnknownErrorLog` が debug ビルドで例外のメッセージを出すのは、この決まりの例外です (「例外の扱い」の節)。
- 例外は、スタックトレースごと書きます (`asLog()`)。INFO 以上では、`loggedThrowable(error, includeMessage = false)` でメッセージを除きます。404 などのステータスの失敗は、ステータスだけを書きます。
- Issue や PR にログを貼るときは、URL、レスの内容、ほかの上のクリティカルな情報を除きます。
- 1 行や 1 レスごとの繰り返しの中と、描画 (Composable の本体) の中には、書きません。
- タグは呼び出した所の `this` のクラス名になるので、コルーチンのブロックの中では直接呼ばず、クラスの関数から呼びます (確かめた事実は、`.claude/rules/architecture-details.md` の「ログ」の節)。

## DI

Hilt を使い、コンストラクタ注入を守ります。

- `Application` のクラス (`AatvApplication`) に `@HiltAndroidApp` を付け、`AndroidManifest.xml` の `<application>` に `android:name` で登録します。`MainActivity` には `@AndroidEntryPoint` を付けます。
- クラスは、依存するものをコンストラクタで受け取ります。クラスの中で依存先を生成したり、グローバルな状態から取り出したりしません。`logcat` でのログ出力の扱いは、「ログ」の節にあります。
- Repository とデータ源は、interface と、`@Inject constructor` の実装にします。Module の `@Binds` で、interface に実装を結び付けます。
- 自分で持っていないクラス (Android の framework のクラスや外部のライブラリのクラス。`ContentResolver`) は、コンストラクタに `@Inject` を付けられないので、Module の `@Provides` で渡します。公式のページは、外部のライブラリのクラス (Retrofit、OkHttpClient、Room のデータベースなど) は自分で持っていないので、コンストラクタ注入ができず、Hilt の Module の `@Provides` を付けた関数で渡せるとしています。
- enum の値のように、`@Inject constructor` で作れない値 (`BoardType`) も、Module の `@Provides` で渡します。
- Room のデータベース (`BoardDatabase`) の渡し方は、`.claude/rules/architecture-details.md` の「Room のデータベース」の節にあります。
  - enum の保存: `BoardType` などの enum は、Room に定数の名前の文字列で保存されます (`TypeConverter` はなく、スキーマの JSON で `type` 列は `TEXT` です)。保存した値が読めなくなるので、定数の名前を変えません。
- `OkHttpClient` は、アプリで 1 つにし、`di/NetworkModule` の `@Singleton` の `@Provides` で渡します。接続のプールとスレッドのプールをクライアントごとに持つので、使い回します。https から http への転送を追うと、暗号化されない通信に落ちるので、スキームをまたぐ転送は追いません (`followSslRedirects(false)`)。呼び出し全体のタイムアウトは 30 秒にします (`callTimeout`)。OkHttp 5.5.1 の `callTimeoutMillis` の KDoc は、既定では呼び出し全体のタイムアウトがなく、呼び出しの中の接続、書き込み、読み込みにはある (既定は各 10 秒) としています。本文を少しずつ返すサーバーだと、読み込みの上限の大きさまで終わらないおそれがあるためです (この挙動は確かめていません)。
  - dat の取得だけ、呼び出しごとのタイムアウトを 120 秒にします。理由と詳細は、`.claude/rules/architecture-details.md` の「dat の取得のタイムアウト」の節にあります。
- 画面より長く続ける処理 (呼び出し側のコルーチンが取り消されても終えるもの) は、Repository が、qualifier `@ApplicationScope` の `CoroutineScope` をコンストラクタで受け取って起こします。scope は `di/CoroutineScopeModule` の `@Singleton` の `@Provides` で渡し、引数に既定値を付けません。公式のデータ層のページが、Repository は自分で scope を作らず、コンストラクタで受け取るとしているためです。詳細は、`.claude/rules/architecture-details.md` の「画面より長く続ける処理」の節にあります。
- Room のデータベースの version を上げるときは、保存してあるデータを残す移行を付けます。`fallbackToDestructiveMigration` の類い (データを消して作り直す設定) は使いません。移行は、JVM のテストで確かめます (`.claude/rules/architecture-details.md` の「テスト」の節)。
- 板のデータのディレクトリ (`filesDir/boards`) は、qualifier `@BoardsDirectory` を付けた `File` で、`DataModule` の `@Provides` から渡します。データ源が `Context` に頼らず、JVM のテストで本物のファイルを書けるようにするためです。
- Hilt の Module は、`di/` に置きます。`@InstallIn(SingletonComponent::class)` を付けます。
- 同じ型の束縛が複数あるときは、qualifier で区別します (ディスパッチャーは、「層」の節の「スレッドの切り替え」のとおり `@Dispatcher(AatvDispatchers.IO)` です)。`Context` が要るときは、`@ApplicationContext` で受け取ります。
- ディスパッチャーの受け取り方は、「層」の節の「スレッドの切り替え」に従います。
- ViewModel には `@HiltViewModel` を付けます。`@Inject constructor` の ViewModel は、`SavedStateHandle` をコンストラクタで受け取れます (assisted injection の ViewModel は、確かめていません。「画面の設計」の節の、プロセスが作り直されたあとに戻す項目)。
  - assisted injection の ViewModel の作り方は、`.claude/rules/architecture-details.md` の「assisted injection」の節にあります。
  - `hiltViewModel` は、`androidx.hilt.lifecycle.viewmodel.compose` のものを使います。`androidx.hilt.navigation.compose` のものは、非推奨なので使いません。
- 単体テストは Hilt を使いません。Fake を、ViewModel のコンストラクタに渡します。`SavedStateHandle` を受け取る ViewModel の渡し方は、「画面の設計」の節の、プロセスが作り直されたあとに戻す項目に従います。

Hilt と Room の版を上げたり、足したりするときの注意は、`.claude/rules/build-upgrades.md` の「Hilt の注意」と「Room の注意」の節にあります。

## パッケージ

機能ごとに分け、共通の `data/` を置きます (`data/` の中の分け方も含めて、architecture-samples に近い形)。`:app` の 1 モジュールのまま、パッケージで分けます。

- 機能のパッケージに、Screen、ViewModel、UiState と、画面のキー (`BoardListKey` など。Navigation 3 の `NavKey`) をまとめます。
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

## テスト

Fake を使います。

- Fake に差し替えられるよう、ViewModel は Repository の interface に依存します。
- `FakeXxxRepository` を、テスト用のソースセット (`app/src/test/kotlin/`) に置き、ViewModel のコンストラクタに渡します。Fake の名前は、Repository の interface の名前の前に `Fake` を付けます (`ThreadRepository` なら `FakeThreadRepository`)。
- Fake とテストは、対象と同じパッケージに置きます。
- Repository のテストでは、データ源の Fake を、Repository のコンストラクタに渡します。名前は同じく interface の名前の前に `Fake` を付けます (`FakeDatSource`、`FakeHttpSource`、`FakeBoardStore`、`FakeBoardFileStore`、`FakeReadingPositionStore`)。
- データ源の実装は、Fake ではなく、本物に近い相手で確かめます。
  - `OkHttpSource`、`FileBoardFileStore`、`BoardDao` と `RoomBoardStore` と `RoomReadingPositionStore` の確かめ方は、`.claude/rules/architecture-details.md` の「テスト」の節にあります。
- ViewModel のテストは、コルーチンのテスト用のライブラリ (`kotlinx-coroutines-test`) を使います。書き方は、`/tdd` スキル (`.claude/skills/tdd/SKILL.md`) の「ViewModel のテスト」の節にあります。
- モックのライブラリは、使いません。Fake では書きにくいと分かったときだけ、ユーザーに相談します。
- `StateFlow` は、`value` で検証できる形にします。`stateIn(…, SharingStarted.WhileSubscribed(…), …)` で作った `StateFlow` は、集める側がいないと `value` が初期値のままになります。その場合の空の collector の用意の仕方は、`/tdd` スキルの「ViewModel のテスト」の節にあります (出典は `docs/architecture-sources.md` の「出典」の節の Flow のテストのページ)。
- テストの進め方は、`.claude/rules/tdd.md` に従います。

## 根拠の資料

決まりの根拠にした資料の一覧は、`docs/architecture-sources.md` にあります。根拠の資料を探すときに読みます。新しい資料を決まりの根拠にしたときは、その一覧に足します。
