---
paths:
  - "app/src/**"
---

# アーキテクチャの詳細

`.claude/rules/architecture.md` の決まりのうち、画面ごとの詳細、確かめた事実、資料から分かったことを置くファイルです。これから足す確かめた記録と資料の引用は、`docs/verification/` に置きます。見出しは、`architecture.md` の節に対応します。アプリのコードを追加、変更、レビューするときは、`architecture.md` とあわせて読みます。

## 画面の設計

### プロセスが作り直されたあとに戻す状態

`.claude/rules/architecture.md` の「画面の設計」の節の、プロセスが作り直されたあとに戻す決まりの詳細です。

- 何を保存するかは、画面ごとに決めます。`BoardListViewModel` は、次のものだけを `SavedStateHandle` に保存します (どちらも、`.claude/rules/architecture.md` の「画面の設計」の節の、ビジネスロジックが読み書きする UI 要素の状態の例です)。
  - 板を足すダイアログが開いているか。
  - 開いている、表示名を変えるダイアログか板を消すダイアログの、種類と対象の板 (URL と、開いたときの表示名)。ダイアログは同時に 1 つだけ開くので、組を 1 つだけ持ちます。次のときに、この組を消します。ダイアログを閉じたとき、表示名を変えられたとき、板を消せたとき、板を消したあとで「取得済みのデータを消せなかった」ことを知らせる状態に入ったときです。表示名を変えられなかったときと、板を消せなかったときは、もう一度操作できるように、組を残します。名前を変えたあとや板が消えたあとにも組を残すと、プロセスが作り直されたときに、終わった操作のダイアログが開き直されるためです。板を消すときに想定していない例外が出たときは、ダイアログは開いたままにしてもう一度消せるようにしますが、組を消します。行を消したあとの例外だと、プロセスが作り直されたときに、もうない板の確認が開くためです。そのダイアログで消し直して消せなかったときも、組は戻りません。

  次のものは保存しません。
  - 板の一覧は、データ層から読み直せるためです。
  - 足している途中か (`isAdding`)、変えている途中か (`isRenaming`)、消している途中か (`isDeleting`) は、その処理が `viewModelScope` のコルーチンで動いています (`addBoard`、`renameBoard`、`deleteBoard`)。プロセスが作り直されると、このコルーチンは残らない (推論です。資料では確かめていません) ので、戻すと終わらない「足している途中」になります。戻した状態では、閉じる操作と実行する操作が、途中のときは何もせずに戻る (`BoardListViewModel.kt`) ので、ダイアログを閉じることも、もう一度実行することもできなくなります。
  - 足せなかった理由、変えられなかった理由、消せなかった理由は、もう一度操作すれば出し直せるためです。
- 入れかけの URL と、入れかけの表示名と、板を消すダイアログの「取得済みのデータも削除する」のチェックは、ダイアログの中の `rememberSaveable` で保存します。チェックの初期値は、外した状態です。
- `ThreadListViewModel` (スレッド一覧) は、`SavedStateHandle` に何も保存せず、受け取りません。一覧は、保存した `subject.txt` から作り直せるためです。板の URL は、画面のキー (`ThreadListKey`) がバックスタックと一緒に戻るためです。
- `ThreadViewModel` (スレッド) が何を保存するかは、「スレッドの読んだ位置」の節にあります。
- 確かめた事実: Android 17 のエミュレータで確かめました。板を足すダイアログを開いて URL を入れかけ、ホームで裏に回してから `am kill` し、最近使ったアプリから戻すと、ダイアログが開いた状態で、入れかけの URL が 1 回分だけ入って戻りました。板を足すダイアログで、開け閉めを保存しないと、ダイアログが閉じて戻り、次に開くと前の文字の後ろに入れた文字がつながりました。同じ手順で、表示名を変えるダイアログに名前を入れかけて戻すと、ダイアログが開いた状態で、入れかけの名前が 1 回分だけ入って戻りました。板を消すダイアログで「取得済みのデータも削除する」のチェックを入れて戻すと、ダイアログが開いた状態で、チェックが入ったまま戻りました。表示名を変えるダイアログと板を消すダイアログで確かめたのは、画面の部品の一覧 (`uiautomator dump`) の文字とチェックの状態です。戻したあとの見た目は、スクリーンショットでは確かめていません。
- `.claude/rules/architecture.md` の「画面の設計」の節の、プロセスが作り直されたあとに戻す決まりの理由です。公式の ViewModel と `SavedStateHandle` のページが、ビジネスロジックで使う状態は ViewModel に持たせて `SavedStateHandle` で保存し、UI のロジックで使う状態は Compose の `rememberSaveable` で保存するとしているためです。同じページが、`SavedStateHandle` を受け取る ViewModel のテストは、必要な値を入れた `SavedStateHandle` を作って渡すとしています。公式の Hilt と Jetpack のページは、`@HiltViewModel` を付け、ViewModel のコンストラクタに `@Inject` を付けるとしています (例のコンストラクタが `SavedStateHandle` を受け取っています)。
- 公式の ViewModel と `SavedStateHandle` のページには、Compose では、ホストの `Activity` が stop したとき (アプリを裏に回したときなど) にだけ、書き込んだデータが保存されるとあります。

### UI state の公開

- `BoardListViewModel` は、データ層の `Flow` (`BoardRepository.observeBoards()`) を `stateIn` の上流で集めて中の状態 (`MutableStateFlow`) に書き、`stateIn` の初期値には中の状態を渡します。`SavedStateHandle` から戻したダイアログを、集める前の値にも出すためです。操作を断る確かめは、`uiState.value` でなく中の状態を見ます。集める側がいないと、`uiState.value` が古いことがあるためです。集める側がいなくなって 5 秒を超えたあと、集め始めて一覧を読み直すときは、`Loading` に戻さず、前の状態 (一覧か、読めなかった理由) を出したまま置き換えます。画面に戻るたびに、出ていたものが消えないようにするためです。
- 例は `ThreadListViewModel` です。読み込みと取り直しの結果を持つ中の状態 (`MutableStateFlow`) と、保存済みのスレッドのキーの集合の `Flow` と、板の記録の `Flow` (`ReadingPositionRepository.observeByBoard`) を `combine` でまとめ、`stateIn` で公開します。一覧を読めても、キーと記録が届くまでは読み込み中のままです。不明な問題の知らせの印 (`MutableStateFlow`) も、一緒にまとめます。読み込みと取り直しの処理は、中の状態を読み書きします。一覧を取れたときは、過去ログ (保存済みの dat のうち、その一覧にないもの) が分かってから、一覧と過去ログを 1 回で中の状態に書き、分かるまでは、読み込み中か、前の一覧と過去ログを取り直しの途中のまま出します。中の状態と `combine` でまとめる形は、公式のページ (UI layer、State holders and UI state、Architecture recommendations、Flow のテスト、StateFlow と SharedFlow のページ) には見つかりませんでした。
- 板の記録: 記録が変わっても、過去ログは集め直しません。行に出すレス数と未読の数は、`ThreadListUiState.Loaded` の `countsOf` と `unreadCountOf` で、記録から計算します。記録をデータベースの失敗で読めなかったときは、Repository が空の Map を 1 回出して `Flow` を終わらせるので、一覧は `subject.txt` のレス数で、未読の数を出さずに出ます。集める側がいなくなって 5 秒 (`WhileSubscribed(5_000)`) を超えたあと、UI state を集め始めたときに、読み直します。想定していない例外で読めなかったときは、「例外の扱い」の節のとおりです。
- 過去ログの集め直し: 集めている間は、保存済みのキーが変わるたびと、一覧を中の状態に書くたびに、過去ログを集め直すかを見直します。見直しは `stateIn` の上流の中で動くので、集める側がいない間は止まり、集め始めたときに今の保存済みのキーで見直します。見直しでは、今の過去ログを作る前に見えていた保存済みのキーの集合と、今の集合を比べ、現行の一覧のキーを除いた差が同じなら、dat を読み直しません (現行の一覧にあるスレッドの dat を保存しただけのとき)。違うときは、最後に読めた一覧のキーで集め直し、結果を今の値の過去ログだけに重ねます。出ている一覧と過去ログは消さず、取り直しの途中か、失敗の理由か、保存できなかった知らせかも変えません。集めている間に一覧が書き換わったときは、結果を捨て、書き換えのあとの見直しに任せます。

### 知らせ

- 出している途中にほかの画面へ移ると、出し終えたことが ViewModel に届かず、戻ったときに同じ知らせがもう一度出ることがあります。移ると `LaunchedEffect` が取り消され、`showSnackbar` のあとに出し終えたことを知らせる作りでは、そこに届かないためと考えられます (取り消しの経路は、確かめていません)。ViewModel は画面のエントリーにスコープしていて残ります。どの知らせも同じ仕組みなので、同じことが起きうるものとして受け入れます。知らせは、出し終えるまで残るものとして扱います。
- 確かめた事実: Android 17 のエミュレータで、スレッド一覧で取り直しに失敗した Snackbar が出たあと、約 1 秒でスレッドの画面へ移って戻ると、戻って約 1 秒後に同じ Snackbar がもう一度出ました。3 回試して 3 回とも出ました (そのうち 1 回は、スレッドの画面に 15 秒いてから戻りました)。取り直しをせずにスレッドを開いて戻ったときは、1 回試して、Snackbar は出ませんでした。保存できなかったことの Snackbar (スレッド一覧とスレッドの画面) では、確かめていません。画面を回したときにも同じことが起きるかは、確かめていません。

### スレッドの読んだ位置

板のスレッドの、最後に見ていた位置と読んだところと dat のレス数の扱いです。端末の dat では、記録を読み書きせず、線も出しません。

- 何を保存するか: 記録には、最後に見ていた位置、読んだところ、保存するときの dat のレス数 (読めなかったレスも含む) を保存します。レス数は、画面から受け取らず、`ThreadViewModel` が出しているレスの数を入れます。レス数の列がない版で保存した記録は、レス数が null です。`ThreadViewModel` は、`SavedStateHandle` に何も保存せず、受け取りません。位置は記録から読み直せて、レス数は読み込んだ dat から分かるためです。読んだ位置の読み込みで想定していない例外が出たときも、記録を読めなかった画面として扱います (「例外の扱い」の節)。記録を読めなかったことの印も保存しません。作り直された `ViewModel` が、記録を読み直せるようにするためです。一覧の見ている位置は、`rememberLazyListState` が保存します。
- UI state との関係: 一覧のスクロールの位置は `LazyListState` に置いたまま、`ViewModel` は見えている位置の番号だけを受け取ります。受け取った番号は保存し (記録を読めなかった画面では、前の記録があれば上書きするおそれがあるので、保存しません)、そのうち読んだところは、更新が成功したときに区切り線の場所 (`unreadFrom`) を決め直すのにも使います。受け取るたびには表示を変えないので、番号は UI state に含めません。決まりは、`.claude/rules/architecture.md` の「画面の設計」の節の、スクロールの位置の項目にあります。
- 保存の時期: 画面は、出ている位置が変わるたびに `ViewModel` に伝え、次のときに保存を頼みます。`ViewModel` は、位置もレス数も前と同じ記録は書きません。更新でレスが増えたあとは、新しい位置を受けていなくても、新しいレス数で書きます。タイマーは使いません。画面より長く生きる場所で保存を遅らせると、板を消したあとに記録が書かれるおそれがあるためです。
  - スクロールしていないときに、位置が伝わったとき。画面のライフサイクルが `STARTED` より前のときは、頼みません。
  - 画面の `ON_STOP`、または画面が組み立てから外れたとき (`LifecycleStartEffect`)。Navigation 3 1.2.0 の `rememberSceneState` は、バックスタックから外れたエントリーのライフサイクルの上限を `CREATED` にするデコレーターを足しています (クラスの逆アセンブルで確かめました)。このため、戻る操作をした時点で、画面の切り替えの動きの終わりや `onCleared` を待たずに `ON_STOP` になると考えられます (推論で、動かして確かめていません)。
  - 確かめた事実: Android 17 のエミュレータ (ジェスチャーのナビゲーション) で、一覧をドラッグしている途中に戻る操作をして開き直すと、戻ったころの位置から出ました (1 回)。戻る操作の時点で `ON_STOP` になることそのものは、確かめていません。
- 開いたときの位置: 記録を読み終えてから `Success` にし、位置は一覧の状態の初期値にします。出したあとで動かすと、先頭が見えてから動くためです。
- 区切り線の置き方: 線は、独立した項目にせず、レスの項目の上の余白の中に出します。余白は、線の有無によらず同じ高さで、すべてのレスの項目に取ります。項目の数と高さが線の場所で変わらないようにして、更新で線が変わっても見ているレスがずれず、プロセスの作り直しで一覧が添字とずれから戻る位置もずれないようにするためです。最初に出すレスのすぐ前に線があるときは、項目の上の端から出すと線も見えます。
  - 余白の高さは、板のスレッドでは 16dp と線の文字の高さの大きいほうです。端末の dat は線を出さないので、文字の大きさによらず 16dp にします (`separatorSpace`)。
  - 線の文字の高さは、線を出すことがあるスレッドでだけ、表示に使う文字列と書式を `rememberTextMeasurer` で 1 行に並べて測ります (`ThreadScreen.kt` の `unreadLabelHeight`)。最初の組み立てで高さが分かるので、開いたときの位置の計算にも同じ値を使えます。`labelMedium` の `lineHeight` は使いません。文字の大きさ 2.0 倍で、測った高さが `lineHeight` より大きかったためです (次の項の確かめた事実)。
  - 確かめた事実: Android 17 のエミュレータ (320x640、密度 160、Compose BOM 2026.12.00) で、文字の大きさを 1.0、1.5、2.0 倍にすると、線の文字の高さ (`uiautomator dump` の座標) はそれぞれ 17px、26px、36px でした (`lineHeight` は 16px、23px、28px)。3 つの大きさのどれでも、スクリーンショットで、線の文字は切れず、前後のレスと重なりませんでした。閉じて開き直すと、前に見ていたレスの先頭から出て、そのレスのすぐ前に線がある場合は線から出ました。2.0 倍で、読み進めてから裏に回して `am kill` し、最近使ったアプリから戻すと、線が 1 つ後ろのレスの前に移り、見えていたレスは同じ座標に戻りました (1 回)。2.0 倍で更新して線の場所が変わる場合と、ほかの大きさと密度では、確かめていません。
  - 確かめた事実: Android 17 のエミュレータ (ジェスチャーのナビゲーション) で、更新で線が出る、動く、消えるを各 1 回行うと、どれも、更新の前後で、見えているレスの `uiautomator dump` の座標が一致しました。裏に回してから `am kill` し、最近使ったアプリから戻すと、見ていたレスが同じ座標に戻りました (1 回)。このとき、開いたときにはなかった線が、読んだところの次に出ました。画面を縦から横にして縦に戻す操作を、いちばん上が文章のレスのときと AA のレスのときに各 1 回行うと、どちらも、横でも縦に戻しても、いちばん上のレスと線のあるレスは変わらず、開いたときの位置へは戻りませんでした。縦に戻したときの `uiautomator dump` の座標は、回す前と一致しました。ナビゲーションバーが出る状態で、下端がバーの裏に隠れたレスが読んだことにならないかは、確かめていません (使ったエミュレータでは、3 ボタンのナビゲーションに切り替えても、バーが出ませんでした)。
- AA のレスの高さは、`AaBody` が `BoxWithConstraints` の中で文字の大きさを決めてから本文を出すので、最初の配置で決まると考えられます (コードを読んだだけで、動かして確かめていません)。下端まで出たかは、配置の結果で判断します。

## 画面の切り替え

### デコレーター

`NavDisplay` の `entryDecorators` は、`NavDisplay` 全体で 1 つのリストです。ViewModel を持つ画面があるときは、このリストに `rememberSaveableStateHolderNavEntryDecorator()` と `rememberViewModelStoreNavEntryDecorator()` を、この順で並べます。`entryDecorators` を指定すると既定のリストが置き換わるので、`rememberSaveableStateHolderNavEntryDecorator()` も必ず並べます。並べないと、エントリーごとの `rememberSaveable` の状態が保たれないおそれがあります。出典は `docs/architecture-sources.md` の「出典」の節の Navigation 3 のレシピです。

## 層

### スレッドの切り替え

- データ源と、それを使う Repository が、どちらもブロッキングの処理を含むときは、両方が自分で切り替えます (`ContentResolverDatSource` と `DefaultThreadRepository`)。両方に、同じ `@Dispatcher(AatvDispatchers.IO)` の `Dispatchers.IO` を渡します。解析は、データ源の `read` に渡すブロックの中で動き、データ源のディスパッチャーで動くので、Repository に別のディスパッチャーを渡しても、解析のスレッドは変わらないためです。Repository の切り替えは、データ源の実装が切り替えるかどうかに頼らず、自分の関数を main-safe にするためのものです。二重の `withContext` は、`.claude/rules/architecture.md` の「スレッドの切り替え」の節の、処理をするクラス自身が切り替える決まりのとおりです。

### 例外の扱い

`.claude/rules/architecture.md` の「例外の扱い」の節の、根拠と確かめた事実です。資料の URL は、`docs/architecture-sources.md` の「出典」の節にあります。

- 公式の資料の向きは、分かれています。
  - Coroutines のベストプラクティスのページ: "Prefer catching specific exception types like `IOException` over generic types like `Exception` or `Throwable`."
  - Kotlin の例外のページは、`check()` について "it indicates a logic error that needs to be addressed." としています。
  - Kotlin のコルーチンの例外のページ: "You cannot recover from the exception in the `CoroutineExceptionHandler`."
  - Android の Flow のページは、外部のライブラリの producer は "it can throw unexpected exceptions" とし、`catch` を使うとしています。
  - architecture-samples の `TasksViewModel` は、一覧の Flow の例外を型を分けずに `catch` し、失敗の状態にします。Now in Android の `SyncUtilities.kt` の `suspendRunCatching` は、`CancellationException` を投げ直し、ほかの `Exception` をログに残して失敗の結果にします。
  - 読んだ範囲の公式のページでは、コードの誤りの例外を捕まえるべきかを書いた文は見つかりませんでした。本プロジェクトは、想定した失敗では具体的な型を捕まえる推奨に合わせますが、処理の入口で `Exception` を広く受ける点は、この推奨と違います。
- Flow の `catch` 演算子の資料は、"This operator is transparent to exceptions that occur in downstream flow" としています。
- ログの資料は、"Ensure all logging to `logcat` is sanitized in non-debug versions of your application." としています。`AndroidUnknownErrorLog` は、`loggedThrowable` の `includeMessage` (メッセージを残すか) に、debuggable かどうかを渡します。release ビルドでは、`loggedThrowable` が、メッセージを除いた写しの例外を返し、それを `Log.e` に渡します。写しは、同じ例外を 2 回写さないので、原因が輪になっていても、写しは輪になりません。debug ビルドでは、例外をそのまま渡します。
  - Android 17 のエミュレータで、`isDebuggable = false` にしたビルド (R8 なし) の使い捨てのアプリに、使い捨てのコードからメッセージ付きの例外を投げさせると、ログには例外の型の名前とスタックトレースが出て、例外のメッセージは出ませんでした (1 回)。R8 を有効にしたビルドでは確かめていません。
  - debug ビルドかどうかは、`BuildConfig` をビルドの設定で作っていないので、`ApplicationInfo.FLAG_DEBUGGABLE` で判定します (`di/LogModule`)。
  - `Log` のリファレンスは "if any of the throwables in the cause chain is an `UnknownHostException`, then the stack trace is not logged." としています。この記述からは、debug ビルドで、原因の連なりに `UnknownHostException` があると、`Log.e` はスタックトレースを出しません。動かして確かめてはいません。
- ログを interface にしているのは、JVM の単体テストで `android.util.Log` を呼ぶと、今の設定では `RuntimeException: Method e in android.util.Log not mocked.` になるためです。ローカルテストの資料は "The Mockable Android library throws an exception if you try to access any of its methods with the `Error: "Method ... not mocked` message." としています。
- 画面に出すものがないときは、不明な問題を画面の中に出します。Snackbar の資料が "Snackbars disappear after a few seconds." としていて、Snackbar だけでは、何も出ていない画面が残るためです。
- スレッド一覧の補助の情報 (保存済みのキー、板の記録、過去ログ) は、処理ごとに受けます。1 つが失敗しても、一覧とほかの補助の情報は出します。
  - 保存済みのキーを読めないときは、画面の印は空の集合として扱い、この空の集合は過去ログの集め直しに使いません。出ている過去ログが消えないようにするためです。板の記録を読めないときは、空の Map として扱います。
  - 過去ログの集め直しに失敗したときは、出ている過去ログを残します。
  - 一覧の取り直しに成功して、過去ログを読めなかったときは、前に出していた過去ログから、新しい一覧にあるキーを除いたものを残します。前の過去ログは、中の状態に書く時点のものを使い、取り直しの途中に集め直した結果を失わないようにします。前の過去ログがないとき (最初の読み込みや、読み込みに失敗した状態からの取り直しなど) は、過去ログなしで一覧を出します。前の一覧にあって新しい一覧から消えた保存済みのスレッドは、読めないので出ず、次に読めたときに出ます。
  - 過去ログを読めなかったすぐあとには、読み直しません。一覧を書くときに、保存済みのキーの読み出しだけが失敗した場合も同じです。このために、`ThreadListViewModel` は、集める側が最後に読めた保存済みのキーを覚えておきます。集める側がまだキーを読めていないときは、キーが届いたときに過去ログを読みます。
  - 補助の情報の失敗を知らせないのは、一覧を取れず、出す過去ログもなく、画面に取れなかった理由だけを出すとき (`LoadFailed`) です。このとき、過去ログを読めなかったことはログに残し、次に読むのは取り直したときです。過去ログだけを出しているときと、一覧の取り直しに失敗したときは、取得の失敗と別に知らせます。
  - スレッドが 0 件の一覧を取れて、過去ログを読めず、出す過去ログもないときは、0 件の表示のまま、Snackbar で知らせます。一覧は取れているので、上の、画面に出すものがないときは画面の中に出す項目には当たりません。取り直せば読み直します。
  - 知らせは、一覧がまだないうちの失敗でも、一覧が出たときに出します。取り直しを始めるときに消します。
  - 失敗した補助の情報は、取り直したときと、集める側がいなくなって 5 秒 (`WhileSubscribed(5_000)`) を超えたあとに集め始めたときに、読み直します。過去ログは、保存済みのキーのうち、今の一覧にないものが変わったときも集め直します。ただし、`LoadFailed` のときの過去ログは、取り直したときにだけ読みます。
- スレッドの読んだ位置の読み込みで想定していない例外が出たときは、記録を読めなかったとき (`ReadingPositionResult.Unreadable`) と同じく、先頭から出して、位置を保存せず、不明な問題を知らせます。更新で開けたスレッドでも同じです。位置を読み直すのは、開き直したときです。
- 板一覧の Flow は、例外が出ると終わるので、「再試行」で集め直します。
  - 使い捨ての JVM のテスト (Room 3.0.3。リポジトリには残していません) で、ロックのファイルを開けずに `IllegalStateException` で終わったあと、原因を取り除くと、同じ `BoardDatabase` のままで一覧が出ました (3 回)。原因が残っている間は、5 回続けて集め直しても、毎回 `IllegalStateException` で終わりました (3 回)。identity hash が違うときも、5 回とも同じ例外でした (3 回)。
  - Android 17 のエミュレータ、debug ビルドの使い捨てのアプリで、ロックのファイルの場所をディレクトリにして新しいプロセスで起動すると、落ちずに不明な問題の画面が出ました (3 回)。ディレクトリを残して再試行すると同じ画面に戻り (2 回)、ディレクトリを消してから再試行すると、同じプロセスのまま板の一覧が出ました (1 回)。
- データベースを開く段階の失敗: JVM の `RoomBoardStoreReadFailureTest` で、Room 3.0.3 では、ロックのファイルを開けないとき (ロックのファイルの場所がディレクトリ)、identity hash が違うとき、version が今より新しいときに、板の一覧の Flow が `IllegalStateException` で終わることを確かめました。
- 受けないと落ちることの確かめた事実: Android 17 のエミュレータ、debug ビルド、Room 3.0.3、kotlinx.coroutines 1.11.0、lifecycle 2.11.0 の使い捨てのアプリで確かめました。
  - `viewModelScope.launch` と `@ApplicationScope` の `launch` の中から `IllegalStateException` が出ると、アプリが落ちました (各 2 回)。同じ場所の `CancellationException` では落ちませんでした (各 2 回)。例外を投げたのは使い捨てのコードで、どちらも `launch` の最初の実行 (中断する前) でした。
  - ロックのファイル (`boards.db.lck`) の場所をディレクトリにすると、新しいプロセスで起動するたびに、`IllegalStateException` で落ちました (4 回)。ディレクトリを消すと起動しました (1 回)。落ちたときは、Room の処理が別のスレッドで投げた例外が、板の一覧の Flow を集めている画面のコルーチンに届いていました。
  - 確かめていないこと: release ビルド、`stateIn` の中や `async` で出た例外、`@ApplicationScope` の `launch` で中断したあとに出た例外、`boards.db.lck` 以外の原因で開けないとき。
- この節に書いた、エミュレータで確かめた事実は、どれも実機とほかの Android の版では確かめていません。

## ログ

`.claude/rules/architecture.md` の「ログ」の節の、確かめた事実とテストの書き方です。

- square/logcat 0.4 のソースを読んで分かったこと:
  - `AndroidLogcatLogger.installOnDebuggableApp` は、`ApplicationInfo.FLAG_DEBUGGABLE` が立っていないと、何もしません。debuggable でないビルドでも WARN 以上を出すので、`AatvApplication` は、`LogcatLogger.install()` をして、`AndroidLogcatLogger(minPriority)` を `LogcatLogger.loggers` に足します。最小のレベルと debuggable の判定は、`log/LogSetup.kt` にあります。
  - `AndroidLogcatLogger` の `isLoggable` は、`minPriority` 以上のレベルで true を返します。
  - `logcat` は、install していないときと、出すレベルの出力先がないときは、文を作るラムダを呼びません。そのため、install しない単体テストでは、`android.util.Log` は呼ばれません。
  - タグを指定しないと、`this` のクラス名 (パッケージと、`$` から後ろを除いたもの) になります。
- タグの確かめた事実: logcat 0.4、kotlinx.coroutines 1.11.0 の JVM の単体テストで、`OkHttpSource` のコルーチンのブロックの中に一時的に呼び出しを足して 1 回ずつ動かすと、タグは、`async` の中では `DeferredCoroutine`、`coroutineScope` の中では `ScopeCoroutine`、`withContext` の中では `DispatchedCoroutine` でした。`OkHttpSource` の private の関数から呼ぶと、`OkHttpSource` でした。
- Android 17 のエミュレータの使い捨てのアプリで、`OkHttpSource` のログを、次の場面ごとに 1 回ずつ見ました。
  - debuggable でないビルド (R8 なし): 3 回の取得が成功した場面では、ログは出ませんでした。404 では、ステータスと時間の WARN だけが出ました。名前解決の失敗 (`UnknownHostException`) では、例外の型の名前、スタックトレース、原因の型 (`GaiException`) を書いた WARN だけが出て、URL、ホスト名、例外のメッセージは出ませんでした。
  - debuggable なビルド: 成功は DEBUG に出ました。404 と名前解決の失敗では、WARN と、URL を書いた DEBUG が出ました。
  - `Range` を付けた取得、取り消し、URL を読めないときの端末でのログと、R8 を有効にしたビルドは、確かめていません。
- テストの書き方: `app/src/test/kotlin/` の `log/FakeLogcatLogger` を `LogcatLogger.loggers` に足し、`LogcatLogger.install()` をします。出力先の最小のレベルは、`FakeLogcatLogger` のコンストラクタで渡せます。install と `loggers` はプロセス全体の状態なので、`@After` で `uninstall()` をして、`loggers` を元に戻します。例は `OkHttpSourceLogTest` です。

## DI

### Room のデータベース

- Room のデータベース (`BoardDatabase`) は、アプリで 1 つにし、`di/DatabaseModule` の `@Singleton` の `@Provides` で渡します。公式の Room のページが、アプリが単一のプロセスで動くときは、シングルトンのパターンでデータベースのインスタンスを作るよう勧めているためです。今のアプリは単一のプロセスです (`AndroidManifest.xml` に `android:process` の指定がありません)。
  - ドライバーは `BundledSQLiteDriver` を `setDriver` で渡します。Room 3 では、データベースを作るのにドライバーの指定が必須です。
  - 問い合わせを動かすディスパッチャーは、注入した `@Dispatcher(AatvDispatchers.IO)` を `setQueryCoroutineContext` で渡します。

### 画面より長く続ける処理

`.claude/rules/architecture.md` の「DI」の節の、画面より長く続ける処理の項の詳細です。

- アプリの scope は、`SupervisorJob` と、注入した `@Dispatcher(AatvDispatchers.IO)` のディスパッチャーで作ります (`di/CoroutineScopeModule`)。
- 記録の保存 (`DefaultReadingPositionRepository.save`) は、suspend でない関数にして、アプリの scope でコルーチンを起こします。呼び出し側の `viewModelScope` が取り消されても、受けた保存が残るようにするためです。
  - 保存と、スレッド 1 つの記録の読み出し (`load`) は、1 つの `Mutex` で、呼んだ順に行います。kotlinx.coroutines の `Mutex.lock` の資料は、待つ側を先入れ先出しで再開するとしています。板の記録の `Flow` (`observeByBoard`) は、`Mutex` を使いません。
  - コルーチンは `CoroutineStart.UNDISPATCHED` で起こし、`save` が戻る前にロックの順番を取ります。順番が、ディスパッチャーが動かす順で入れ替わらないようにするためです。
  - `Mutex` は Repository のインスタンスごとなので、`di/DataModule` の束縛に `@Singleton` を付けます。インスタンスが分かれると、開き直した画面の読み出しが、前の画面の保存を待ちません。

### dat の取得のタイムアウト

`.claude/rules/architecture.md` の「DI」の節の、`OkHttpClient` の項の続きです。

- dat の取得だけ、呼び出しごとのタイムアウトを 120 秒にします (`DefaultThreadRepository` の `FETCH_TIMEOUT`。`HttpSource.read` と `HttpSource.readFrom` の `timeout` に渡します)。`SETTING.TXT` と `subject.txt` は `null` を渡し、クライアントの 30 秒のままです。
- 呼び出しごとのタイムアウトは、OkHttp 5.5.1 で、クライアントの呼び出し全体のタイムアウトより長くても短くても、こちらが使われました (`MockWebServer` のテストで確かめました。`OkHttpSourceTest` と `OkHttpSource` の KDoc)。呼び出しごとのタイムアウトは 1 ミリ秒以上で、それより短い値は、呼び出しを作る前に `IllegalArgumentException` にします。
- 120 秒の理由: dat の上限の 32 MiB を 120 秒で取り切るのに要る速さは、計算で約 2.2 Mbps です (32 × 1024 × 1024 × 8 ÷ 120 ≒ 2,236,962 bps)。開発用のコンテナのネットワークで、16,771,173 バイトの dat を 3 回取ったところ、2.1 から 3.0 秒でした。これは端末の回線の速さではありません。
- 120 秒にした判断: 約 2.2 Mbps より遅い回線では、上限の大きさの dat を取り切れないことがあります。また、本文を少しずつ返す相手には、dat の取得で 120 秒まで待つことになります (`.claude/rules/architecture.md` の「DI」の節の、`OkHttpClient` の項で書いている 30 秒のおそれが、dat の取得では 120 秒まで広がります)。

### assisted injection

- 画面のキーの値 (Uri など) を受け取る ViewModel は、assisted injection にします。コンストラクタに `@AssistedInject` を付け、キーの値の引数に `@Assisted` を付けます。ViewModel の中に `@AssistedFactory` の interface (`Factory`) を置き、`@HiltViewModel(assistedFactory = ThreadViewModel.Factory::class)` で結び付けます。
- 画面 (`XxxScreen` を呼ぶ側。`AatvNavDisplay` のエントリー) は、`hiltViewModel<XxxViewModel, XxxViewModel.Factory>(creationCallback = { it.create(key.uri) })` で ViewModel を受け取ります。公式の Navigation 3 のレシピは、この形 (assisted injection と `creationCallback`) で、画面のキーを ViewModel に渡しています。
  - キーの値をそのまま渡す形のほかに、キーから作った型を渡す形もあります。`ThreadViewModel` は、2 つの画面のキー (`LocalDatKey` (端末で選んだ dat) と `BoardThreadKey` (板のスレッド)) のエントリーから、読む元 (`ThreadSource`) を作って `Factory.create` に渡します (`AatvNavDisplay`)。
- 画面のキーの値を受け取らない ViewModel (`BoardListViewModel`) は、`@Inject constructor` のままにし、`AatvNavDisplay` のエントリーで `hiltViewModel<BoardListViewModel>()` で受け取ります。

## テスト

- `OkHttpSource` は、`HttpSource` の Fake を作らず、`MockWebServer` (`mockwebserver3`) を相手に、本物の OkHttp で確かめます。`NetworkModule` のクライアントの、転送を追わない設定も、同じ `MockWebServer` で確かめます。呼び出し全体のタイムアウトは、設定の値と、本文をゆっくり返す応答で全体のタイムアウトに掛かることを確かめます。コルーチンを取り消すと、応答のヘッダーを待つ間も本文を読む間も、呼び出しが止まることを、本文をゆっくり返す応答と、ヘッダーを遅らせた応答で確かめます。呼び出しごとのタイムアウトが、クライアントの値より長くても短くても使われることも確かめます。
- `FileBoardFileStore` は、JUnit の `TemporaryFolder` に本物のファイルを書いて確かめます。
- `BoardDao` と `RoomBoardStore` と `RoomReadingPositionStore` は、メモリ上の本物の Room のデータベースで確かめます。`RoomReadingPositionStore` のディスパッチャーの切り替えだけは、Room を使わない DAO を渡して確かめます。Room の問い合わせは Room のディスパッチャーで中断するので、呼び出しが未完了かどうかでは、切り替えの有無を区別できないためです。ただし、`RoomBoardStore` の読み取りの失敗だけは、`RoomBoardStoreReadFailureTest` で、`TemporaryFolder` のファイルのデータベースを使って確かめます。
  - DAO のテスト: `testImplementation` の `androidx.sqlite:sqlite-bundled-jvm` と、`Context` を使わない `Room.inMemoryDatabaseBuilder<T>()` に `setDriver(BundledSQLiteDriver())` を渡して、JVM で動かします。Room 3.0.3、`androidx.sqlite` 2.7.1 では、`sqlite-bundled` のままだと、Android 向けのものが選ばれ、`UnsatisfiedLinkError` になりました。`sqlite-bundled-jvm` を使う形が公式のページに書かれているかは、確かめていません。
- Room の移行は、`BoardDatabaseMigrationTest` で確かめます。`app/schemas/` の古い版の JSON の SQL でファイルのデータベースを作り、`Context` を使わない `Room.databaseBuilder<BoardDatabase>(パス)` で開きます。Room 3.0.3、`androidx.sqlite` 2.7.1、AGP 9.5.3、Kotlin 2.5.0 の JVM の単体テストで、version 1 から 3 と、version 2 から 3 への自動の移行が、この形で動きました。`androidx.room3:room3-testing` は足していません (JVM で使えるかは確かめていません)。端末での移行は、このテストでは確かめられません。
- JVM の単体テストでは、`SQLiteException` (`android.database.SQLException`) のメッセージに頼る処理が、そのままは動きません。上の版で 1 回確かめると、`SQLiteException("UNIQUE constraint failed")` の `message` は null でした。Room 3.0.3 の `@Upsert` は、例外のメッセージで主キーの重なりを見分けて更新に回すので (`room3-runtime-android` の `EntityUpsertAdapter` のバイトコードを見ました)、主キーが重なる書き込みが、JVM のテストでは例外で失敗しました。そのため、`ReadingPositionDao` は `@Insert(onConflict = OnConflictStrategy.REPLACE)` を使います。端末で `@Upsert` が動くかは、確かめていません。
- `MockWebServer` は、HTTP の実物に近い相手で、モックのライブラリ (`.claude/rules/architecture.md` の「テスト」の節の項目) とは別のものとして使います。
