# プロセスが作り直されたあとに戻す状態

`.claude/rules/architecture-ui.md` の「プロセスが作り直されたあとに戻す状態」の節の根拠と、確かめた記録です。

## ダイアログの状態が戻ること

対象の決まりは、板一覧のダイアログの状態を、`SavedStateHandle` と `rememberSaveable` で保存して、プロセスが作り直されたあとに戻すことです。

Android 17 のエミュレータで確かめました。板を足すダイアログを開いて URL を入れかけ、ホームで裏に回してから `am kill` し、最近使ったアプリから戻すと、ダイアログが開いた状態で、入れかけの URL が 1 回分だけ入って戻りました。板を足すダイアログで、開け閉めを保存しないと、ダイアログが閉じて戻り、次に開くと前の文字の後ろに入れた文字がつながりました。同じ手順で、表示名を変えるダイアログに名前を入れかけて戻すと、ダイアログが開いた状態で、入れかけの名前が 1 回分だけ入って戻りました。板を消すダイアログで「取得済みのデータも削除する」のチェックを入れて戻すと、ダイアログが開いた状態で、チェックが入ったまま戻りました。表示名を変えるダイアログと板を消すダイアログで確かめたのは、画面の部品の一覧 (`uiautomator dump`) の文字とチェックの状態です。戻したあとの見た目は、スクリーンショットでは確かめていません。

## 処理の途中の印を保存しない理由

対象の決まりは、処理の途中の印を `SavedStateHandle` に保存しないことです。

足している途中か (`isAdding`)、変えている途中か (`isRenaming`)、消している途中か (`isDeleting`) は、その処理が `viewModelScope` のコルーチンで動いています (`addBoard`、`renameBoard`、`deleteBoard`)。プロセスが作り直されると、このコルーチンは残らない (推論です。資料では確かめていません) ので、戻すと終わらない「足している途中」になります。戻した状態では、閉じる操作と実行する操作が、途中のときは何もせずに戻る (`BoardListViewModel.kt`) ので、ダイアログを閉じることも、もう一度実行することもできなくなります。

## 公式の資料の記述

対象の決まりは、ViewModel が持つ状態は `SavedStateHandle` で、UI 要素の状態は `rememberSaveable` で保存し、単体テストでは値を入れた `SavedStateHandle` を ViewModel に渡すことです。

- ViewModel と `SavedStateHandle` (https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate) と、Hilt と Jetpack (https://developer.android.com/training/dependency-injection/hilt-jetpack): 公式の ViewModel と `SavedStateHandle` のページが、ビジネスロジックで使う状態は ViewModel に持たせて `SavedStateHandle` で保存し、UI のロジックで使う状態は Compose の `rememberSaveable` で保存するとしているためです。同じページが、`SavedStateHandle` を受け取る ViewModel のテストは、必要な値を入れた `SavedStateHandle` を作って渡すとしています。公式の Hilt と Jetpack のページは、`@HiltViewModel` を付け、ViewModel のコンストラクタに `@Inject` を付けるとしています (例のコンストラクタが `SavedStateHandle` を受け取っています)。
- 公式の ViewModel と `SavedStateHandle` のページには、Compose では、ホストの `Activity` が stop したとき (アプリを裏に回したときなど) にだけ、書き込んだデータが保存されるとあります。
