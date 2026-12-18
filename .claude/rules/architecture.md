# アーキテクチャのルール

本プロジェクトの設計の方針と、パッケージの分け方を定めます。アプリのコードを追加、変更するときは、必ず従います。

## 画面の設計

MVVM + UDF (単方向データフロー) で作ります。

- ViewModel は画面ごとに置きます。置くのは、画面が状態を持つときか、データ層とやり取りする操作があるときです。再利用する小さな UI の部品には置きません。
  - ここでの状態は、画面に表示するデータなどの、画面の UI state です。スクロールの位置や開け閉めのフラグのような UI 要素の状態 (`remember` や `rememberSaveable` で Composable に持つもの) は入りません。UI 要素の状態は Composable に置いてよく、それだけでは ViewModel を置く理由にしません。公式の state holder のページが、UI 要素の状態を Composable や普通のクラスの state holder に持たせるものとし、UI のロジックを UI の中に直接書くことも認めているためです。
  - ただし、UI 要素の状態でも、ViewModel のビジネスロジックが読んだり書いたりするものは、ViewModel に上げて UI state に含めます。ビジネスロジックが読み書きしないものは、Composable に置きます。例は、板一覧の、板を足すダイアログの開け閉めです。`addBoard` が、ダイアログが開いていないときの操作を受けず (読む)、足せたときにダイアログを閉じる (書く) ため、足している途中か、足せなかった理由と一緒に `BoardListUiState` に持っています。公式の state hoisting のページは、ビジネスロジックが読み書きする UI 要素の状態を、画面の state holder に上げてよいとしています。本プロジェクトでは、これを上げる決まりにします。ダイアログの開け閉めと、足している途中か、足せなかった理由を、1 つの UI state で一緒に扱えるようにするためです。ビジネスロジックで使わない UI 要素の状態は、上げません。
- プロセスが作り直されたあとに戻したい画面の状態は、次のように保存します。
  - ViewModel が持つ状態 (ビジネスロジックで使うもの。上の、ビジネスロジックが読み書きする UI 要素の状態を含みます) のうち、作り直されたあとに戻したいものは、`SavedStateHandle` に保存します。何を保存するかは、画面ごとに決めます (下の項目)。`SavedStateHandle` は、ViewModel のコンストラクタで受け取ります。`@HiltViewModel` と `@Inject constructor` の ViewModel (`BoardListViewModel`) は、`SavedStateHandle` を引数に足すだけで、ほかの注釈は要りません。assisted injection (`@AssistedInject`。`ThreadViewModel`) の ViewModel で `SavedStateHandle` を受け取れるかは、確かめていません。
  - UI 要素の状態 (入れかけの文字など。UI のロジックで使うもの) は、Composable の `rememberSaveable` で保存します。
  - 何を保存するかは、画面ごとに決めます。`BoardListViewModel` は、次のものだけを `SavedStateHandle` に保存します (どちらも、上の、ビジネスロジックが読み書きする UI 要素の状態の例です)。
    - 板を足すダイアログが開いているか。
    - 開いている、表示名を変えるダイアログか板を消すダイアログの、種類と対象の板 (URL と、開いたときの表示名)。ダイアログは同時に 1 つだけ開くので、組を 1 つだけ持ちます。次のときに、この組を消します。ダイアログを閉じたとき、表示名を変えられたとき、板を消せたとき、板を消したあとで「取得済みのデータを消せなかった」ことを知らせる状態に入ったときです。表示名を変えられなかったときと、板を消せなかったときは、もう一度操作できるように、組を残します。名前を変えたあとや板が消えたあとにも組を残すと、プロセスが作り直されたときに、終わった操作のダイアログが開き直されるためです。

    次のものは保存しません。
    - 板の一覧は、データ層から読み直せるためです。
    - 足している途中か (`isAdding`)、変えている途中か (`isRenaming`)、消している途中か (`isDeleting`) は、その処理が `viewModelScope` のコルーチンで動いています (`addBoard`、`renameBoard`、`deleteBoard`)。プロセスが作り直されると、このコルーチンは残らない (推論です。資料では確かめていません) ので、戻すと終わらない「足している途中」になります。戻した状態では、閉じる操作と実行する操作が、途中のときは何もせずに戻る (`BoardListViewModel.kt`) ので、ダイアログを閉じることも、もう一度実行することもできなくなります。
    - 足せなかった理由、変えられなかった理由、消せなかった理由は、もう一度操作すれば出し直せるためです。
  - 入れかけの URL と、入れかけの表示名と、板を消すダイアログの「取得済みのデータも削除する」のチェックは、ダイアログの中の `rememberSaveable` で保存します。チェックの初期値は、外した状態です。
  - `ThreadListViewModel` (スレッド一覧) は、`SavedStateHandle` に何も保存せず、受け取りません。一覧は、保存した `subject.txt` から作り直せるためです。板の URL は、画面のキー (`ThreadListKey`) がバックスタックと一緒に戻るためです。
  - 確かめた事実: Android 17 のエミュレータで確かめました。板を足すダイアログを開いて URL を入れかけ、ホームで裏に回してから `am kill` し、最近使ったアプリから戻すと、ダイアログが開いた状態で、入れかけの URL が 1 回分だけ入って戻りました。板を足すダイアログで、開け閉めを保存しないと、ダイアログが閉じて戻り、次に開くと前の文字の後ろに入れた文字がつながりました。同じ手順で、表示名を変えるダイアログに名前を入れかけて戻すと、ダイアログが開いた状態で、入れかけの名前が 1 回分だけ入って戻りました。板を消すダイアログで「取得済みのデータも削除する」のチェックを入れて戻すと、ダイアログが開いた状態で、チェックが入ったまま戻りました。表示名を変えるダイアログと板を消すダイアログで確かめたのは、画面の部品の一覧 (`uiautomator dump`) の文字とチェックの状態です。戻したあとの見た目は、スクリーンショットでは確かめていません。
  - 単体テストは Hilt を使わず、値を入れた `SavedStateHandle` を ViewModel のコンストラクタに渡します。
  - 公式の ViewModel と `SavedStateHandle` のページが、ビジネスロジックで使う状態は ViewModel に持たせて `SavedStateHandle` で保存し、UI のロジックで使う状態は Compose の `rememberSaveable` で保存するとしているためです。同じページが、`SavedStateHandle` を受け取る ViewModel のテストは、必要な値を入れた `SavedStateHandle` を作って渡すとしています。公式の Hilt と Jetpack のページは、`@HiltViewModel` を付け、ViewModel のコンストラクタに `@Inject` を付けるとしています (例のコンストラクタが `SavedStateHandle` を受け取っています)。
  - 公式の ViewModel と `SavedStateHandle` のページには、Compose では、ホストの `Activity` が stop したとき (アプリを裏に回したときなど) にだけ、書き込んだデータが保存されるとあります。
- ViewModel は `StateFlow<XxxUiState>` で UI state を公開します。
  - データ層から `Flow` で来るデータを UI state に含めるときは、`stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), <初期値>)` で `StateFlow` にして公開します。データ層の `Flow` がないときは、`MutableStateFlow` を読み取り専用の `StateFlow` として公開してかまいません。公式の Architecture recommendations のページが、データが階層のほかの層からのストリームで来るなら、`WhileSubscribed(5000)` の方針の `stateIn` で `uiState` を作る ("Create the `uiState` using the `stateIn` operator with the `WhileSubscribed(5000)` policy if the data comes as a stream of data from other layers of the hierarchy.") とし、データ層からのストリームがない単純なときは、`MutableStateFlow` を不変の `StateFlow` として公開してよい ("For simpler cases with no streams of data coming from the data layer, it's acceptable to use a `MutableStateFlow` exposed as an immutable `StateFlow`.") としているためです。5000 ミリ秒の理由は、このページに書かれていません。
  - `WhileSubscribed(5_000)` の 5000 ミリ秒は、公式の例に合わせた値です。変える理由が出るまで変えません。
  - 今の `BoardListViewModel` は、データ層の `Flow` (板の一覧。`BoardRepository.observeBoards()`) を `init` で集めて `MutableStateFlow` に書き、`asStateFlow()` で公開していて、この決まりに合わせていません。合わせるかどうかは、別に決めます。
  - 例は `ThreadListViewModel` です。読み込みと取り直しの結果を持つ中の状態 (`MutableStateFlow`) と、保存済みのスレッドのキーの集合の `Flow` を `combine` でまとめ、`stateIn` で公開します。読み込みと取り直しの処理は、中の状態を読み書きします。中の状態と `combine` でまとめる形は、公式のページ (UI layer、State holders and UI state、Architecture recommendations、Flow のテスト、StateFlow と SharedFlow のページ) には見つかりませんでした。
  - この形のテストの書き方は、「テスト」の節の `StateFlow` の項と、`/tdd` スキルの「ViewModel のテスト」の節に従います。
- 画面からの操作は、次のように受けます。
  - ビジネスロジックが要らない画面の切り替えと、Activity の仕組み (ファイルの選択画面など) を開く操作は、ViewModel を持つ画面でも持たない画面でも、ラムダで呼び出し元に知らせます (今の `BoardListScreen` の `onOpenDat` など)。ViewModel を持つ画面では、`XxxScreen` がこのラムダを呼び出し元から受け取り、ViewModel を経由せずに `XxxContent` へそのまま渡します。公式の UI events のページが、画面の切り替えを UI が扱うもの (UI behavior logic) とし、呼び出し元の Composable にラムダで知らせる例を示しているためです。Activity の仕組みを開く操作は、ViewModel に `Activity` や `Context` を渡さない決まりがあるので、UI で扱います。
  - 画面を切り替える前にビジネスロジック (確かめごとなど) が要るときは、操作を ViewModel のメソッドで受け、結果を UI state に反映します。画面はその UI state を見て、切り替えます (呼び出し元のラムダを呼びます)。ViewModel は画面を切り替えず、UI にイベントも送りません。
    - 切り替え (呼び出し元のラムダを呼ぶこと) は、Composable の本体で直接呼ばず、`LaunchedEffect` の中で呼びます。本体で呼ぶと、組み直すたびに呼ばれて、同じ画面が何度もバックスタックに積まれるためです。呼び出し元のラムダは、`rememberUpdatedState` で持ちます。公式の UI events のページの例も、この形です。
    - 切り替えたあとに、戻ってきたときにまた切り替わらないようにします。ViewModel は画面のエントリーにスコープしていて、次の画面にいる間も残るので、ViewModel の UI state だけで切り替えを決めると、戻ってきたときにまた切り替わるためです。公式のページは、元の画面がバックスタックに残るときは、切り替えるかどうかを示す追加の状態を UI に持つとしています (画面の切り替えのロジックは UI の関心ごとであるため)。例では、操作を受けたときに `rememberSaveable` のフラグを true にし、フラグが true の間だけ UI state を見て切り替え、切り替える直前にフラグを false に戻しています。このフラグと上の `LaunchedEffect` は、UI state を集める `XxxScreen` に置き、状態を持たない `XxxContent` には置きません。
  - それ以外の操作 (状態を変える操作、データ層とやり取りする操作) は、ViewModel のメソッドで受けます。ただし、UI 要素の状態だけを変える操作 (開け閉めの切り替えなど) は、Composable の中で扱ってかまいません。ただし、ビジネスロジックが読んだり書いたりする UI 要素の状態を変える操作は除きます (「画面の設計」の節の、ViewModel に上げる項目)。
- 知らせ (取り直しの失敗、保存できなかったことなど) は、UI state に持たせます。画面 (`XxxScreen`) の `LaunchedEffect` で Snackbar に出し、出し終えたら ViewModel のメソッドを呼んで、UI state から消してもらいます (`ThreadListScreen` の `NoticeEffects` と `ThreadListViewModel.refreshFailureShown()` と `saveFailedShown()`、`ThreadScreen` の `NoticeEffects` と `ThreadViewModel.updateNoticeShown()` と `saveFailedShown()`)。「公式の推奨のうち、特に守るものは次のとおりです」の箇条書きの「ViewModel から UI にイベントを送りません」の項に沿う形です。
  - 出している途中にほかの画面へ移ると、出し終えたことが ViewModel に届かず、戻ったときに同じ知らせがもう一度出ることがあります。移ると `LaunchedEffect` が取り消され、`showSnackbar` のあとに出し終えたことを知らせる作りでは、そこに届かないためと考えられます (取り消しの経路は、確かめていません)。ViewModel は画面のエントリーにスコープしていて残ります。どの知らせも同じ仕組みなので、同じことが起きうるものとして受け入れます。知らせは、出し終えるまで残るものとして扱います。
  - 確かめた事実: Android 17 のエミュレータで、スレッド一覧で取り直しに失敗した Snackbar が出たあと、約 1 秒でスレッドの画面へ移って戻ると、戻って約 1 秒後に同じ Snackbar がもう一度出ました。3 回試して 3 回とも出ました (そのうち 1 回は、スレッドの画面に 15 秒いてから戻りました)。取り直しをせずにスレッドを開いて戻ったときは、1 回試して、Snackbar は出ませんでした。保存できなかったことの Snackbar (スレッド一覧とスレッドの画面) では、確かめていません。画面を回したときにも同じことが起きるかは、確かめていません。
- UI state を sealed にするか data class にするかは、画面ごとに決めます。
- ViewModel を持つ画面は、2 つの Composable に分けます。ViewModel を受け取る画面 (例: `XxxScreen(viewModel)`) と、UI state と操作のラムダだけを受け取る、状態を持たない Composable (例: `XxxContent(uiState, onXxx)`) です。プレビューは、状態を持たない Composable で行います。Compose の UI テストは、今は書きません (テストは JVM の JUnit 4 で動かしていて、エミュレータを使う計装テスト (`androidTest`) は使わない前提のためです)。UI テストが要るときは、ユーザーに相談します。
- 画面 (`XxxScreen`) は、`collectAsStateWithLifecycle` (`androidx.lifecycle:lifecycle-runtime-compose`) で UI state を集め、状態を持たない Composable に渡します。このライブラリの版は、「画面の切り替え」の節を参照してください。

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

この節が、画面の切り替えの決まりの正です。ほかの節からは、この節を指します。

- 画面の切り替えには Navigation 3 を使います (`docs/adr/0001-navigation-3.md`)。Navigation Compose は使いません。

#### 足すライブラリと時期

- 画面を 2 つ以上にするとき (`NavDisplay` を入れるとき) に、`androidx.navigation3` の `navigation3-runtime` と `navigation3-ui` を足します。あわせて、`kotlinx-serialization-core` と、Kotlin の serialization のプラグイン (`org.jetbrains.kotlin.plugin.serialization`) を足します。`kotlinx-serialization-core` は、画面のキーをシリアライズできるようにするためです (出典は「出典」の節の Navigation 3 のはじめかた)。プラグインは公式では任意とされていますが、本プロジェクトでは、画面のキーに `@Serializable` を付けてシリアライザーを生成するので、足します。serialization のプラグインの版は、Kotlin の版にそろえます。
- `NavDisplay` と ViewModel を持つ画面の両方がそろったときに、`lifecycle-viewmodel-navigation3` を足します。
- Lifecycle のライブラリ (`lifecycle-runtime-compose`、`lifecycle-viewmodel-compose`、`lifecycle-viewmodel-navigation3`) は、同じ安定版にそろえます。版は Lifecycle のリリースノートで確かめます。Navigation 3 が 1.2.0 のとき、公式の Navigation 3 のはじめかたのページの例は、`lifecycle-viewmodel-navigation3` に alpha の版を示していました。

#### デコレーター

`NavDisplay` の `entryDecorators` は、`NavDisplay` 全体で 1 つのリストです。ViewModel を持つ画面があるときは、このリストに `rememberSaveableStateHolderNavEntryDecorator()` と `rememberViewModelStoreNavEntryDecorator()` を、この順で並べます。`entryDecorators` を指定すると既定のリストが置き換わるので、`rememberSaveableStateHolderNavEntryDecorator()` も必ず並べます。並べないと、エントリーごとの `rememberSaveable` の状態が保たれないおそれがあります。出典は「出典」の節の Navigation 3 のレシピです。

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
- データ源と、それを使う Repository が、どちらもブロッキングの処理を含むときは、両方が自分で切り替えます (`ContentResolverDatSource` と `DefaultThreadRepository`)。両方に、同じ `@Dispatcher(AatvDispatchers.IO)` の `Dispatchers.IO` を渡します。解析は、データ源の `read` に渡すブロックの中で動き、データ源のディスパッチャーで動くので、Repository に別のディスパッチャーを渡しても、解析のスレッドは変わらないためです。Repository の切り替えは、データ源の実装が切り替えるかどうかに頼らず、自分の関数を main-safe にするためのものです。二重の `withContext` は、この決まりどおりです。
- ViewModel は対象外です。`viewModelScope` は Main に決まっているので、ディスパッチャーを注入しません。テストでは `Dispatchers.setMain` で差し替えます (`/tdd` スキルの「ViewModel のテスト」の節)。
- 例外は、Room の DAO を使う `RoomBoardStore` だけです。ほかのクラスには広げません。Room の DAO は、データベースの `setQueryCoroutineContext` に渡したディスパッチャーで動くので (`DatabaseModule`)、DAO を使う `RoomBoardStore` は自分で切り替えません。Room の DAO が main-safe だと明記した公式の文は、見つかっていません。この `setQueryCoroutineContext` の配線を確かめる JVM のテストも、今はありません。
- JVM でテストするクラスは、渡したディスパッチャーで処理が動くことを、テストで確かめます。書き方は、`/tdd` スキルの「ディスパッチャーを受け取るクラスのテスト」の節にあります。

## DI

Hilt を使い、コンストラクタ注入を守ります。

- `Application` のクラス (`AatvApplication`) に `@HiltAndroidApp` を付け、`AndroidManifest.xml` の `<application>` に `android:name` で登録します。`MainActivity` には `@AndroidEntryPoint` を付けます。
- クラスは、依存するものをコンストラクタで受け取ります。クラスの中で依存先を生成したり、グローバルな状態から取り出したりしません。
- Repository とデータ源は、interface と、`@Inject constructor` の実装にします。Module の `@Binds` で、interface に実装を結び付けます。
- 自分で持っていないクラス (Android の framework のクラスや外部のライブラリのクラス。`ContentResolver`) は、コンストラクタに `@Inject` を付けられないので、Module の `@Provides` で渡します。公式のページは、外部のライブラリのクラス (Retrofit、OkHttpClient、Room のデータベースなど) は自分で持っていないので、コンストラクタ注入ができず、Hilt の Module の `@Provides` を付けた関数で渡せるとしています。
- enum の値のように、`@Inject constructor` で作れない値 (`BoardType`) も、Module の `@Provides` で渡します。
- Room のデータベース (`BoardDatabase`) は、アプリで 1 つにし、`di/DatabaseModule` の `@Singleton` の `@Provides` で渡します。公式の Room のページが、アプリが単一のプロセスで動くときは、シングルトンのパターンでデータベースのインスタンスを作るよう勧めているためです。今のアプリは単一のプロセスです (`AndroidManifest.xml` に `android:process` の指定がありません)。
  - ドライバーは `BundledSQLiteDriver` を `setDriver` で渡します。Room 3 では、データベースを作るのにドライバーの指定が必須です。
  - 問い合わせを動かすディスパッチャーは、注入した `@Dispatcher(AatvDispatchers.IO)` を `setQueryCoroutineContext` で渡します。
  - enum の保存: `BoardType` などの enum は、Room に定数の名前の文字列で保存されます (`TypeConverter` はなく、スキーマの JSON で `type` 列は `TEXT` です)。保存した値が読めなくなるので、定数の名前を変えません。
- `OkHttpClient` は、アプリで 1 つにし、`di/NetworkModule` の `@Singleton` の `@Provides` で渡します。接続のプールとスレッドのプールをクライアントごとに持つので、使い回します。https から http への転送を追うと、暗号化されない通信に落ちるので、スキームをまたぐ転送は追いません (`followSslRedirects(false)`)。呼び出し全体のタイムアウトは 30 秒にします (`callTimeout`)。OkHttp 5.5.1 の `callTimeoutMillis` の KDoc は、既定では呼び出し全体のタイムアウトがなく、呼び出しの中の接続、書き込み、読み込みにはある (既定は各 10 秒) としています。本文を少しずつ返すサーバーだと、読み込みの上限の大きさまで終わらないおそれがあるためです (この挙動は確かめていません)。
  - dat の取得だけ、呼び出しごとのタイムアウトを 120 秒にします (`DefaultThreadRepository` の `FETCH_TIMEOUT`。`HttpSource.read` と `HttpSource.readFrom` の `timeout` に渡します)。`SETTING.TXT` と `subject.txt` は `null` を渡し、クライアントの 30 秒のままです。
  - 呼び出しごとのタイムアウトは、OkHttp 5.5.1 で、クライアントの呼び出し全体のタイムアウトより長くても短くても、こちらが使われました (`MockWebServer` のテストで確かめました。`OkHttpSourceTest` と `OkHttpSource` の KDoc)。呼び出しごとのタイムアウトは 1 ミリ秒以上で、それより短い値は、呼び出しを作る前に `IllegalArgumentException` にします。
  - 120 秒の理由: dat の上限の 32 MiB を 120 秒で取り切るのに要る速さは、計算で約 2.2 Mbps です (32 × 1024 × 1024 × 8 ÷ 120 ≒ 2,236,962 bps)。開発用のコンテナのネットワークで、16,771,173 バイトの dat を 3 回取ったところ、2.1 から 3.0 秒でした。これは端末の回線の速さではありません。
  - 120 秒にした判断: 約 2.2 Mbps より遅い回線では、上限の大きさの dat を取り切れないことがあります。また、本文を少しずつ返す相手には、dat の取得で 120 秒まで待つことになります (上の 30 秒の項で書いているおそれが、dat の取得では 120 秒まで広がります)。
- 板のデータのディレクトリ (`filesDir/boards`) は、qualifier `@BoardsDirectory` を付けた `File` で、`DataModule` の `@Provides` から渡します。データ源が `Context` に頼らず、JVM のテストで本物のファイルを書けるようにするためです。
- Hilt の Module は、`di/` に置きます。`@InstallIn(SingletonComponent::class)` を付けます。
- 同じ型の束縛が複数あるときは、qualifier で区別します (ディスパッチャーは、「層」の節の「スレッドの切り替え」のとおり `@Dispatcher(AatvDispatchers.IO)` です)。`Context` が要るときは、`@ApplicationContext` で受け取ります。
- ディスパッチャーの受け取り方は、「層」の節の「スレッドの切り替え」に従います。
- ViewModel には `@HiltViewModel` を付けます。`@Inject constructor` の ViewModel は、`SavedStateHandle` をコンストラクタで受け取れます (assisted injection の ViewModel は、確かめていません。「画面の設計」の節の、プロセスが作り直されたあとに戻す項目)。
  - 画面のキーの値 (Uri など) を受け取る ViewModel は、assisted injection にします。コンストラクタに `@AssistedInject` を付け、キーの値の引数に `@Assisted` を付けます。ViewModel の中に `@AssistedFactory` の interface (`Factory`) を置き、`@HiltViewModel(assistedFactory = ThreadViewModel.Factory::class)` で結び付けます。
  - 画面 (`XxxScreen` を呼ぶ側。`AatvNavDisplay` のエントリー) は、`hiltViewModel<XxxViewModel, XxxViewModel.Factory>(creationCallback = { it.create(key.uri) })` で ViewModel を受け取ります。公式の Navigation 3 のレシピは、この形 (assisted injection と `creationCallback`) で、画面のキーを ViewModel に渡しています。
    - キーの値をそのまま渡す形のほかに、キーから作った型を渡す形もあります。`ThreadViewModel` は、2 つの画面のキー (`LocalDatKey` (端末で選んだ dat) と `BoardThreadKey` (板のスレッド)) のエントリーから、読む元 (`ThreadSource`) を作って `Factory.create` に渡します (`AatvNavDisplay`)。
  - 画面のキーの値を受け取らない ViewModel (`BoardListViewModel`) は、`@Inject constructor` のままにし、`AatvNavDisplay` のエントリーで `hiltViewModel<BoardListViewModel>()` で受け取ります。
  - `hiltViewModel` は、`androidx.hilt.lifecycle.viewmodel.compose` のものを使います。`androidx.hilt.navigation.compose` のものは、非推奨なので使いません。
- 単体テストは Hilt を使いません。Fake を、ViewModel のコンストラクタに渡します。`SavedStateHandle` を受け取る ViewModel の渡し方は、「画面の設計」の節の、プロセスが作り直されたあとに戻す項目に従います。

Hilt と Room の版を上げたり、足したりするときの注意は、`.claude/rules/build-upgrades.md` の「Hilt の注意」と「Room の注意」の節にあります。

## パッケージ

機能ごとに分け、共通の `data/` を置きます (architecture-samples と同じ形)。`:app` の 1 モジュールのまま、パッケージで分けます。

- 機能のパッケージに、Screen、ViewModel、UiState と、画面のキー (`BoardListKey` など。Navigation 3 の `NavKey`) をまとめます。
- Repository とデータ源は、`data/` に置きます。掲示板のファイル (dat、`SETTING.TXT`、`subject.txt`) を取得したり保存したりするデータ源と Repository も `data/` に置き、`dat/` の解析を使います。
- `dat/` には、掲示板のファイル (dat、`SETTING.TXT`、`subject.txt`) の解析 (`Reader` から読んで `Post` などを作る、取得や保存をしないコード) だけを置きます。
- `dat/` と `ui/theme/` は、共通として今の場所に置きます。
- `MainActivity` と、`NavDisplay` を出す `AatvNavDisplay`、`AatvApplication`、バックスタックの操作の関数 (`BackStack.kt`) は、ルートのパッケージに置きます。
- Hilt の Module と、qualifier (`@Dispatcher`) は、`di/` に置きます。

ルートのパッケージは `io.github.tenth151151.aathreadviewer` で、ファイルは `app/src/main/kotlin/` の下に置きます。

## テスト

Fake を使います。

- Fake に差し替えられるよう、ViewModel は Repository の interface に依存します。
- `FakeXxxRepository` を、テスト用のソースセット (`app/src/test/kotlin/`) に置き、ViewModel のコンストラクタに渡します。Fake の名前は、Repository の interface の名前の前に `Fake` を付けます (`ThreadRepository` なら `FakeThreadRepository`)。
- Repository のテストでは、データ源の Fake を、Repository のコンストラクタに渡します。名前は同じく interface の名前の前に `Fake` を付けます (`FakeDatSource`、`FakeHttpSource`、`FakeBoardStore`、`FakeBoardFileStore`)。
- データ源の実装は、Fake ではなく、本物に近い相手で確かめます。
  - `OkHttpSource` は、`HttpSource` の Fake を作らず、`MockWebServer` (`mockwebserver3`) を相手に、本物の OkHttp で確かめます。`NetworkModule` のクライアントの、転送を追わない設定も、同じ `MockWebServer` で確かめます。呼び出し全体のタイムアウトは、設定の値と、本文をゆっくり返す応答で全体のタイムアウトに掛かることを確かめます。コルーチンを取り消すと、応答のヘッダーを待つ間も本文を読む間も、呼び出しが止まることを、本文をゆっくり返す応答と、ヘッダーを遅らせた応答で確かめます。呼び出しごとのタイムアウトが、クライアントの値より長くても短くても使われることも確かめます。
  - `FileBoardFileStore` は、JUnit の `TemporaryFolder` に本物のファイルを書いて確かめます。
  - `BoardDao` と `RoomBoardStore` は、メモリ上の本物の Room のデータベースで確かめます。
    - DAO のテスト: `testImplementation` の `androidx.sqlite:sqlite-bundled-jvm` と、`Context` を使わない `Room.inMemoryDatabaseBuilder<T>()` に `setDriver(BundledSQLiteDriver())` を渡して、JVM で動かします。Room 3.0.3、`androidx.sqlite` 2.7.1 では、`sqlite-bundled` のままだと、Android 向けのものが選ばれ、`UnsatisfiedLinkError` になりました。`sqlite-bundled-jvm` を使う形が公式のページに書かれているかは、確かめていません。
  - `MockWebServer` は、HTTP の実物に近い相手で、モックのライブラリ (下の項目) とは別のものとして使います。
- ViewModel のテストは、コルーチンのテスト用のライブラリ (`kotlinx-coroutines-test`) を使います。書き方は、`/tdd` スキル (`.claude/skills/tdd/SKILL.md`) の「ViewModel のテスト」の節にあります。
- モックのライブラリは、使いません。Fake では書きにくいと分かったときだけ、ユーザーに相談します。
- `StateFlow` は、`value` で検証できる形にします。`stateIn(…, SharingStarted.WhileSubscribed(…), …)` で作った `StateFlow` は、集める側がいないと `value` が初期値のままになります。その場合の空の collector の用意の仕方は、`/tdd` スキルの「ViewModel のテスト」の節にあります (出典は「出典」の節の Flow のテストのページ)。
- テストの進め方は、`.claude/rules/tdd.md` に従います。

## 出典

- Guide to app architecture: https://developer.android.com/topic/architecture
- Architecture recommendations: https://developer.android.com/topic/architecture/recommendations
- UI layer: https://developer.android.com/topic/architecture/ui-layer
- UI events: https://developer.android.com/topic/architecture/ui-layer/events
- State holders and UI state: https://developer.android.com/topic/architecture/ui-layer/stateholders
- Data layer: https://developer.android.com/topic/architecture/data-layer
- Domain layer: https://developer.android.com/topic/architecture/domain-layer
- Test doubles: https://developer.android.com/training/testing/fundamentals/test-doubles
- Lifecycle のリリースノート: https://developer.android.com/jetpack/androidx/releases/lifecycle
- androidx.hilt のリリースノート (`hiltViewModel` を新しい artifact とパッケージに移したこと): https://developer.android.com/jetpack/androidx/releases/hilt
- androidx.hilt.navigation.compose の `hiltViewModel` のリファレンス (非推奨の表示): https://developer.android.com/reference/kotlin/androidx/hilt/navigation/compose/hiltViewModel.composable
- Hilt と Jetpack (ViewModel の注入と、WorkManager への注入): https://developer.android.com/training/dependency-injection/hilt-jetpack
- ViewModel と `SavedStateHandle` (状態の保存とテスト): https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate
- Compose の状態のホイスティング (ビジネスロジックが読み書きする UI 要素の状態を state holder に上げる): https://developer.android.com/develop/ui/compose/state-hoisting
- Hilt の基本 (@Provides、qualifier、@ApplicationContext): https://developer.android.com/training/dependency-injection/hilt-android
- Flow のテスト (`stateIn` と `backgroundScope`): https://developer.android.com/kotlin/flow/test
- Coroutines のベストプラクティス (ディスパッチャーの注入と main-safe): https://developer.android.com/kotlin/coroutines/coroutines-best-practices
- コルーチンのテスト (`StandardTestDispatcher` と `advanceUntilIdle`): https://developer.android.com/kotlin/coroutines/test
- Navigation 3 のはじめかた: https://developer.android.com/guide/navigation/navigation-3/get-started
- Now in Android の DispatchersModule (@Provides で Dispatchers.IO を返すモジュール): https://github.com/android/nowinandroid/blob/main/core/common/src/main/kotlin/com/google/samples/apps/nowinandroid/core/common/network/di/DispatchersModule.kt
- Now in Android の NiaDispatchers (enum を引数に取る @Dispatcher の qualifier): https://github.com/android/nowinandroid/blob/main/core/common/src/main/kotlin/com/google/samples/apps/nowinandroid/core/common/network/NiaDispatchers.kt
- Navigation 3 のレシピ (画面ごとの ViewModel のスコープと、assisted injection と creationCallback で画面のキーを ViewModel に渡す書き方): https://developer.android.com/guide/navigation/navigation-3/recipes/passingarguments
- Dagger 2.60 のリリースノート: https://github.com/google/dagger/releases/tag/dagger-2.60
- Gradle の依存関係の constraints (既定では「この版以上」を表すこと。推移的に入らなければ何もしないこと): https://docs.gradle.org/9.9.3/userguide/dependency_constraints.html
- Room のページ (データベースのインスタンスはアプリで 1 つ): https://developer.android.com/training/data-storage/room
- Room のテストのページ: https://developer.android.com/training/data-storage/room/testing-db
- Room 3 のリリースノート: https://developer.android.com/jetpack/androidx/releases/room3
- KMP の SQLite のページ (`BundledSQLiteDriver`): https://developer.android.com/kotlin/multiplatform/sqlite
- Room 3 の `RoomDatabase.Builder` のリファレンス: https://developer.android.com/reference/kotlin/androidx/room3/RoomDatabase.Builder
- Kotlin 2.2.0 の新機能 (`-Xwarning-level`): https://kotlinlang.org/docs/whatsnew22.html
- Kotlin 2.1.0 の新機能 (extra checks): https://kotlinlang.org/docs/whatsnew21.html
- KSP の概要: https://kotlinlang.org/docs/ksp-overview.html
- lint の設定 (`lint.xml`): https://developer.android.com/studio/write/lint
- OkHttp 5.5.1 の `OkHttpClient` (共有): https://github.com/square/okhttp/blob/parent-5.5.1/okhttp/src/commonJvmAndroid/kotlin/okhttp3/OkHttpClient.kt
- Material の Snackbar (material-components-android の docs): https://github.com/material-components/material-components-android/blob/master/docs/components/Snackbar.md

Material Design の資料は、m3.material.io を web-fetch で読もうとすると、本文が取れずタイトルだけでした (2 回試しました)。material-components-android の `docs/components/` の Snackbar のページ (Markdown) は、本文が読めました。ほかのコンポーネントのページは確かめていません。

Hilt、KSP、androidx.hilt、Room の版と、ビルドの結果は、このリポジトリで確かめたものです (`.claude/rules/build-upgrades.md` の「Hilt の注意」と「Room の注意」の節)。公式のページに書いてあることではありません。
