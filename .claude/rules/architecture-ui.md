---
paths:
  - "app/src/{main,test}/kotlin/**/{boardlist,threadlist,thread,fontlicense,ui}/**"
  - "app/src/{main,test}/kotlin/io/github/tenth151151/aathreadviewer/MainActivity.kt"
  - "app/src/{main,test}/kotlin/io/github/tenth151151/aathreadviewer/AatvNavDisplay.kt"
  - "app/src/{main,test}/kotlin/io/github/tenth151151/aathreadviewer/BackStack*.kt"
  - "app/src/{main,test}/kotlin/**/*{Screen,ViewModel,UiState}*.kt"
---

# 画面のアーキテクチャのルール

画面と ViewModel の決まりです。`.claude/rules/architecture.md` とあわせて従います。

## 画面の設計

MVVM + UDF (単方向データフロー) で作ります。

### ViewModel と状態の置き場所

- ViewModel は画面ごとに置きます。置くのは、画面が状態を持つときか、データ層とやり取りする操作があるときです。再利用する小さな UI の部品には置きません。
  - ここでの状態は、画面に表示するデータなどの、画面の UI state です。スクロールの位置や開け閉めのフラグのような UI 要素の状態 (`remember` や `rememberSaveable` で Composable に持つもの) は入りません。UI 要素の状態は Composable に置いてよく、それだけでは ViewModel を置く理由にしません。
  - ただし、UI 要素の状態でも、ViewModel のビジネスロジックが読んだり書いたりするものは、ViewModel に上げて UI state に含めます。ビジネスロジックが読み書きしないものは、Composable に置きます。例は、板一覧の、板を足すダイアログの開け閉めです。`addBoard` が、ダイアログが開いていないときの操作を受けず (読む)、足せたときにダイアログを閉じる (書く) ため、足している途中か、足せなかった理由と一緒に `BoardListUiState` に持っています。1 つの UI state で一緒に扱えるようにするためです。
    - スクロールの位置 (`LazyListState`) は、画面が計算した番号などの値を ViewModel のビジネスロジックが使うときも、Composable に置いたままにします。ViewModel は、その値だけをメソッドで受け取り、受け取るたびに UI state を更新しません。値だけを ViewModel に渡す形は、本プロジェクトの決まりです。例は `ThreadViewModel` です (「スレッドの読んだ位置」の節)。
- UI state を sealed にするか data class にするかは、画面ごとに決めます。

(確かめた記録: `docs/verification/screen-design.md` の「UI 要素の状態の置き場所」の節)

### プロセスが作り直されたあとに戻す状態

- ViewModel が持つ状態 (ビジネスロジックで使うもの。ビジネスロジックが読み書きする UI 要素の状態を含みます) のうち、作り直されたあとに戻したいものは、`SavedStateHandle` に保存します。何を保存するかは、画面ごとに決めます。`SavedStateHandle` は、ViewModel のコンストラクタで受け取ります (「ViewModel の DI」の節)。
- UI 要素の状態 (入れかけの文字など。UI のロジックで使うもの) は、Composable の `rememberSaveable` で保存します。
- データ層から読み直せるものと、失敗の理由は保存しません (理由は、もう一度操作すれば出し直せます)。
- 処理の途中の印 (`isAdding` など) は保存しません。`viewModelScope` のコルーチンはプロセスの作り直しで残らないと考えられ (推論です)、戻すと、途中のときは断る「閉じる」と「実行する」の操作が、どちらもできなくなるためです。
- 終わった操作のダイアログの対象は、`SavedStateHandle` から消します。残すと、作り直されたあとに開き直されるためです。失敗して、もう一度操作できるようにするときは残します。例は `BoardListViewModel` です (削除の不明な問題のように、残さない場合の理由はコメントにあります)。
- `ThreadListViewModel` と `ThreadViewModel` は、`SavedStateHandle` に何も保存せず、受け取りません。保存した `subject.txt`、記録、dat から作り直せて、板の URL などは画面のキーがバックスタックと一緒に戻るためです。
- `SavedStateHandle` に書いた値は、Compose では、ホストの `Activity` が stop したとき (アプリを裏に回したときなど) にだけ保存されます。
- 単体テストは Hilt を使わず、値を入れた `SavedStateHandle` を ViewModel のコンストラクタに渡します。

(確かめた記録: `docs/verification/saved-state.md` の「ダイアログの状態が戻ること」と「処理の途中の印を保存しない理由」の節)

### UI state の公開

- ViewModel は `StateFlow<XxxUiState>` で UI state を公開します。
  - データ層から `Flow` で来るデータを UI state に含めるときは、`stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), <初期値>)` で `StateFlow` にして公開します。データ層の `Flow` がないときは、`MutableStateFlow` を読み取り専用の `StateFlow` として公開してかまいません。公式の Architecture recommendations のページに沿う形です。ただし、画面を開いたときに読み込みを始める ViewModel は、データ層の `Flow` がなくても、下の読み込みを始める場所の決まりのために `stateIn` にします。
  - `WhileSubscribed(5_000)` の 5000 ミリ秒は、公式の例に合わせた値です。変える理由が出るまで変えません。
  - `ThreadListViewModel` の `uiState` が、中の状態とデータ層の `Flow` を `combine` して `stateIn` する例です。
  - `SavedStateHandle` から戻した状態があるときは、`stateIn` の初期値に、中の状態 (`MutableStateFlow`) の値を渡します。集める前の値にも出すためです (例は `BoardListViewModel`)。
  - ViewModel の `init` とコンストラクタでは、非同期の処理を始めません。作り終える前のオブジェクトを、非同期の処理が読み書きするおそれがあるためです。
  - 画面を開いたときに 1 回だけ行う読み込みは、`stateIn` の上流が集め始められたときに、始めた印を付けて `viewModelScope.launch` で始めます。上流の子にすると、集める側がいなくなって 5 秒を超えたときに取り消され、印がないと、戻ったときに読み直すためです。例は `ThreadListViewModel` と `ThreadViewModel` です。
  - 操作を断る確かめは、`uiState.value` でなく中の状態を見ます。集める側がいないと、`uiState.value` が古いことがあるためです。
  - 集める側がいなくなって 5 秒を超えたあとに読み直すときは、`Loading` に戻さず、前の状態を出したまま置き換えます。画面に戻るたびに、出ていたものが消えないようにするためです。
  - この形のテストの書き方は、`.claude/rules/architecture-test.md` の「テスト」の節の `StateFlow` の項と、`/tdd` スキルの「ViewModel のテスト」の節に従います。

(確かめた記録: `docs/verification/screen-design.md` の「UI state の公開の形」の節)

### 画面からの操作

- ビジネスロジックが要らない画面の切り替えと、Activity の仕組み (ファイルの選択画面など) を開く操作は、ViewModel を持つ画面でも持たない画面でも、ラムダで呼び出し元に知らせます (今の `BoardListScreen` の `onOpenDat` など)。ViewModel を持つ画面では、`XxxScreen` がこのラムダを呼び出し元から受け取り、ViewModel を経由せずに `XxxContent` へそのまま渡します。Activity の仕組みを開く操作は、ViewModel に `Activity` や `Context` を渡さない決まりがあるので、UI で扱います。
- 画面を切り替える前にビジネスロジック (確かめごとなど) が要るときは、操作を ViewModel のメソッドで受け、結果を UI state に反映します。画面はその UI state を見て、切り替えます (呼び出し元のラムダを呼びます)。ViewModel は画面を切り替えず、UI にイベントも送りません。
  - 切り替え (呼び出し元のラムダを呼ぶこと) は、Composable の本体で直接呼ばず、`LaunchedEffect` の中で呼びます。本体で呼ぶと、組み直すたびに呼ばれて、同じ画面が何度もバックスタックに積まれるためです。呼び出し元のラムダは、`rememberUpdatedState` で持ちます。
  - 切り替えたあとに、戻ってきたときにまた切り替わらないようにします。ViewModel は画面のエントリーにスコープしていて、次の画面にいる間も残るので、ViewModel の UI state だけで切り替えを決めると、戻ってきたときにまた切り替わるためです。操作を受けたときに `rememberSaveable` のフラグを true にし、フラグが true の間だけ UI state を見て切り替え、切り替える直前にフラグを false に戻します。このフラグと上の `LaunchedEffect` は、UI state を集める `XxxScreen` に置き、状態を持たない `XxxContent` には置きません。
- それ以外の操作 (状態を変える操作、データ層とやり取りする操作) は、ViewModel のメソッドで受けます。ただし、UI 要素の状態だけを変える操作 (開け閉めの切り替えなど) は、Composable の中で扱ってかまいません。ただし、ビジネスロジックが読んだり書いたりする UI 要素の状態を変える操作は除きます (「ViewModel と状態の置き場所」の節の、ViewModel に上げる項目。その下のスクロールの位置の項目に当たるものは、除かずに Composable の中で扱います)。
- ViewModel は、今の状態で受けてはいけない操作を、自分で断ります。画面がボタンを隠したり押せなくしたりするだけにしません。画面の作りが変わったときや、組み直しの間の操作で、ViewModel に届くおそれがあるためです。
  - 受けてはいけない操作は、受けると、次のようになるものです。
    - 同じ処理が重なって動く。
    - 利用者にまだ要る状態や失敗の理由が、意図せず失われる。利用者がやり直すときに、前の失敗の理由を消すのは、これに当たりません。
    - ViewModel が持つ状態や受け取った値から、操作の対象がないと分かる (ダイアログを開いていないのに確定する、端末の dat を更新するなど)。データ層で初めて分かるときは、データ層で扱います。
  - メソッドの先頭で今の状態を見て、何もせずに返ります。入力の誤りのように、利用者が直せるものは、理由を UI state に入れて知らせます。
  - 処理の途中であることは、コルーチンを起こす前に UI state に反映します。続けて呼ばれたときに、2 回目を断るためです。
  - 画面でも、受けない操作のボタンやメニューの項目は、押せなくするか隠します。利用者に、今はできないと分かるようにするためです。
  - 断ることを、ViewModel の単体テストで確かめます。

(確かめた記録: `docs/verification/screen-design.md` の「画面の切り替え」と「受けてはいけない操作を ViewModel で断る」の節)

### 知らせ

- 知らせ (取り直しの失敗、保存できなかったことなど) は、UI state に持たせます。画面 (`XxxScreen`) の `LaunchedEffect` で Snackbar に出し、出し終えたら ViewModel のメソッドを呼んで、UI state から消してもらいます (例は `ThreadListScreen` と `ThreadScreen` の `NoticeEffects`)。「画面の設計」の節の「ViewModel から UI にイベントを送りません」の項に沿う形です。
- 出している途中にほかの画面へ移ると、出し終えたことが ViewModel に届かず、戻ったときに同じ知らせがもう一度出ることがあります。どの知らせも同じ仕組みなので、受け入れます。知らせは、出し終えるまで残るものとして扱います。

(確かめた記録: `docs/verification/notices.md` の「出している途中にほかの画面へ移ったとき」の節)

### 画面の Composable

- ViewModel を持つ画面は、2 つの Composable に分けます。ViewModel を受け取る画面 (例: `XxxScreen(viewModel)`) と、UI state と操作のラムダだけを受け取る、状態を持たない Composable (例: `XxxContent(uiState, onXxx)`) です。プレビューは、状態を持たない Composable で行います。
- Compose の UI テストは、今は書きません (テストは JVM の JUnit 4 で動かしていて、エミュレータを使う計装テスト (`androidTest`) は使わない前提のためです)。UI テストが要るときは、ユーザーに相談します。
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

### 公式の推奨のうち、特に守るもの

- ViewModel に `Activity`、`Context`、`Resources` を渡しません。ViewModel で `Context` が要りそうなときは、置き場所の層が正しいかを見直します。
- ViewModel から UI にイベントを送りません。イベントは ViewModel で処理し、結果を UI state の更新として反映します。
- ViewModel は、データ層とのやり取りに Kotlin の Flow と、`viewModelScope` で呼ぶ suspend 関数を使います。
- 処理を動かす scope の選び方は、`.claude/rules/architecture-data.md` の「画面より長く続ける処理」の節にあります (自動では読み込まれないときは、Read で読みます)。

## スレッドの読んだ位置

板のスレッドの、最後に見ていた位置と読んだところと dat のレス数の扱いです。端末の dat では、記録を読み書きせず、線も出しません。

- 保存の時期は、`ThreadScreen` と `ThreadViewModel.savePosition` のとおりです。保存にタイマーは使いません (`.claude/rules/architecture-data.md` の「画面より長く続ける処理」の節)。
- 区切り線は、独立した項目にせず、レスの項目の上の余白の中に出し、余白は線の有無によらず、すべてのレスの項目に取ります。項目の数や高さが変わると、更新やプロセスの作り直しで、見ている位置がずれるためです。

(確かめた記録: `docs/verification/thread-reading-position.md` の「戻る操作の時点の保存」と「更新、作り直し、回転で見ている位置が保たれること」の節)

## 画面の切り替え

この節と、`.claude/rules/build-upgrades.md` の「Navigation 3 と Lifecycle の注意」の節 (足すライブラリと時期) が、画面の切り替えの決まりの正です。

- 画面の切り替えには Navigation 3 を使います (`docs/adr/0001-navigation-3.md`)。Navigation Compose は使いません。
- ViewModel を持つ画面があるときは、`NavDisplay` の `entryDecorators` (`NavDisplay` 全体で 1 つのリスト) に、`rememberSaveableStateHolderNavEntryDecorator()` と `rememberViewModelStoreNavEntryDecorator()` を、この順で並べます。`entryDecorators` を指定すると既定のリストが置き換わるので、指定するときは `rememberSaveableStateHolderNavEntryDecorator()` を省きません。並べないと、エントリーごとの `rememberSaveable` の状態が保たれないおそれがあります。

### ViewModel のスコープ

- `NavDisplay` を使うときは、ViewModel を画面のエントリーにスコープします (同じ画面がバックスタックに複数あるときは、エントリーごとに別の ViewModel になります)。
- 画面をまたいで ViewModel を共有したいとき (Activity にスコープして複数の画面で使うものや、複数の画面のエントリーで共有するものを作るとき) は、必ずユーザーに相談します。画面のエントリーにスコープする今の形から外れるためです。

## ViewModel の DI

- ViewModel には `@HiltViewModel` を付けます。
- Fake に差し替えられるよう、ViewModel は Repository の interface に依存します。
- ViewModel には、ディスパッチャーを注入しません。`viewModelScope` は Main に決まっているためです。テストでは `Dispatchers.setMain` で差し替えます (`/tdd` スキルの「ViewModel のテスト」の節)。
- 画面のキーの値 (Uri など) を受け取る ViewModel は、assisted injection にします (例は `ThreadViewModel` と、`AatvNavDisplay` のエントリー)。受け取らない ViewModel は、`@Inject constructor` のままにします (例は `BoardListViewModel`)。
- `@Inject constructor` の ViewModel は、`SavedStateHandle` を引数に足すだけで受け取れます。assisted injection の ViewModel で受け取れるかは、確かめていません。
- `hiltViewModel` は、`androidx.hilt.lifecycle.viewmodel.compose` のものを使います。`androidx.hilt.navigation.compose` のものは、非推奨なので使いません。

## ViewModel での例外の受け方

例外の分け方は、`.claude/rules/architecture.md` の「例外の扱い」の節にあります。約束の例外で終わる `Flow` を Repository が作る決まりは、`.claude/rules/architecture-data.md` の「Repository とデータ源の例外の扱い」の節にあります。

- ViewModel の処理の入口 (`launch` の中の全体) と、`stateIn` の上流の、例外を投げうる処理ごとに受けます。
  - `viewModelScope.launch` で起こす処理は、`launch` の中の全体を囲みます。Repository の呼び出しだけでなく、結果を状態に直す処理も囲みます。`launch` で Flow を集めるときは、Flow の `catch` 演算子が下流の例外を受けないので、集める処理の全体を囲みます。
  - `stateIn` の上流 (その中で起こす `launch` を含みます) では、集める Flow は、もとの Flow に `catch` を付けて、もとの側の例外だけを受け、`catch` の中で `recoverUnknownError` を使います (`ThreadListViewModel` の `auxiliary`)。Flow の値を受けて行う処理は、1 回分ごとに `recoverUnknownError` で囲みます (`ThreadListViewModel` の過去ログの集め直し)。
- 約束の例外で終わる `Flow` (`BoardRepository.observeBoards()`) を集める ViewModel は、その型 (`BoardListLoadException`) だけを失敗の理由にします。
- 受けたら、ログに残し、途中の状態 (追加中、更新中など) を戻して、「不明な問題が発生しました。」を、想定した失敗と同じ場所に出します。受けたあとの状態は、今の状態から作ります。
- 画面に出すものがないときは、不明な問題を画面の中に出します。Snackbar は数秒で消えるので、何も出ていない画面が残るためです。
- 主な情報 (スレッドの一覧、スレッドの本文) を読めているときは、補助の情報 (保存済みのスレッドのキー、板の記録、過去ログ、読んだ位置) の失敗で、画面全体を失敗にしません。補助の処理ごとに受け、主な情報を出して、「不明な問題が発生しました。」を知らせます。
  - 1 つの補助の情報が失敗しても、ほかの補助の情報は出し、出ている過去ログは消しません。
  - 知らせないのは、スレッド一覧で、一覧を取れず、出す過去ログもなく、取れなかった理由だけを出すときです (ログには残します)。
  - スレッドが 0 件の一覧を取れて、過去ログを読めなかったときは、0 件の表示のまま Snackbar で知らせます。
  - 読み直す時期などの詳細は、`ThreadListViewModel` の KDoc とコメントにあります。
