---
name: emulator-check
description: 起動済みのエミュレータにアプリを入れて、dat を読み込む画面などを実機に近い形で確かめる手順です。ユーザーが「エミュレータで確かめて」「実機で動かして」と言ったときや、画面の動き、文字コード、プロセスが作り直されたあとの復元をエミュレータで確かめたいときに使います。エミュレータの起動と停止はしません。変える設定は、依頼があるときの、ネットワーク (機内モード、Wi-Fi、モバイルデータ)、画面の向き、ナビゲーションの方式、文字の大きさと、ユーザーが許可したと依頼に書かれた設定 (日時を除きます) だけで、終わったら元に戻します。
---

# エミュレータでアプリを確かめる

起動済みのエミュレータに debug ビルドを入れ、dat を置いて、画面を操作して確かめます。JVM の単体テストでは確かめられないもの (Activity の仕組み、ファイルの選択画面、文字コード、プロセスが作り直されたあとの復元) が対象です。

## 守ること

- エミュレータの起動と停止はしません。つながらないときは、手順 1 のとおり止めて伝えます。
- エミュレータの設定で変えてよいのは、次の 4 つです (ほかの設定は、下の項目のとおりです)。手順は、手順 5 の、それぞれを切り替えるときの節にあります。
  - ネットワーク (機内モード、Wi-Fi、モバイルデータ)
  - 画面の向き
  - ナビゲーションの方式
  - 文字の大きさ
- 上の 4 つにない設定 (言語、画面の大きさや密度など) は、ユーザーが許可したと依頼に書かれているときだけ、その 1 回に限って変えてかまいません。下の条件は同じです。許可が書かれていなければ、変えずに止めて伝えます (supervisor がユーザーに聞きます)。
- 日時は、許可が書かれていても、この手順では変えません。日時は進むので、控えた値に戻すと遅れ、控えた値との一致も確かめられないためです。日時を変えた確かめが要るときは、変えずに止めて伝え、進め方をユーザーに決めてもらいます。
- 設定を変えるときの条件は、次のとおりです。
  - 変えるのは worker だけで、依頼に、その設定を変えての確かめ (ネットワークは、オフラインのときやネットワークの状態の確かめ) が書かれているときだけです。reviewer と supervisor は変えません。
  - 始める前の値を控えます。空や想定外の値のときは、変えずに止めて、読んだ値を伝えます。
  - 文字の大きさは、控える値も変える値も、0.85 から 2.0 まで (両端を含みます) にします。範囲の外なら、変えずに止めます。この範囲は本プロジェクトの決まりで、端末の設定画面で選べる範囲と同じかは確かめていません。
  - 依頼に、変える設定と値が書いてあれば、画面の向き、文字の大きさ、ナビゲーションの方式は、組み合わせて変えてかまいません。ネットワークと、上の 4 つにない設定は、組み合わせません。1 つを戻し、読み直して控えた値と同じことを確かめてから、次を変えます。これらを含む組み合わせた確かめが要るときは、変えずに止めて伝えます。
  - ネットワーク以外は、変える前に、戻したと確かめていない前の控えがないかを見ます (手順 1 の「前の控えを確かめる」の節です。画面の向き、ナビゲーションの方式、文字の大きさは、`bin/emulator-settings.sh change` も変える前に見ます)。ネットワークは、値をファイルに残さないので、対象外です。
  - 変える操作を始めたあとは、途中で失敗しても、控えた値に戻し、読んで確かめて報告します。戻せないときは、止めて、今の値と控えた値を伝えます。
- 設定を変えない確かめでも、はじめに、手順 1 の「前の控えを確かめる」の節を行います。
- 元に戻せない操作 (アプリのアンインストール、端末のデータの削除やリセット、端末のログの消去 (`adb logcat -c`) など) は、依頼がなければしません。ただし、手順 7 で、自分が置いたファイル (控えたパス) を消すことは除きます。要ると思ったときは、止めて伝えます (`.claude/agents/worker.md` の決まりと同じです)。
- 途中で止めるとき (手順 1、2、5、6 などでユーザーに伝えて止めるとき) も、それまでに端末に置いたファイルを、手順 7 のとおり消してから報告します。置いたものがなければ、消すものはありません。設定を変えていたときは、控えた値に戻し、読んで確かめてから報告します。
- 控えた値に戻すという上の決まり (変える操作の途中で失敗したときと、途中で止めるとき) は、`change` の終了コードが 0 から 3 のどれでもないか、分からないときは例外です。このときは、手順 5 の「画面の向き、ナビゲーションの方式、文字の大きさを切り替えるとき」の節の、この場合の項に従います。
- 確認の証拠 (スクリーンショット、`uiautomator dump` の出力、端末のログ、端末に置く dat) は、メインの作業ツリーの `.tmp/<ブランチ名>/` に置きます。どの worktree で作業しても、同じ場所です。ユーザーが見るためのファイルで、`.gitignore` されています。置き場所の決まりは `CLAUDE.md` の「開発環境」の節にあります。下書きの UTF-8 の dat などの途中のファイルは、スクラッチパッドに置きます。
- 出力先は、相対パスではなく、メインの作業ツリーから作った絶対パスで書きます。
  - メインの作業ツリーは、`git rev-parse --path-format=absolute --git-common-dir` が返すパスの 1 つ上のディレクトリです (`/post-merge-cleanup` と同じです)。
  - 今いる作業ツリーの `--show-toplevel` から作ると、手で `git worktree add` した worktree では、証拠が worktree の中に分かれ、後片付けの一覧に出ません。
  - 相対パスだと、カレントディレクトリによっては別の場所にファイルができます。
  - ブランチ名は、今いる作業ツリーのものです。
  - Bash ツールではシェルの変数が呼び出しをまたいで残らないので、`<証拠のディレクトリ>` を使う Bash の呼び出しごとに、次のコマンドをその呼び出しの中で設定し直し、`<証拠のディレクトリ>` は `"$evidence"` として使います。
  - `git branch --show-current` が空 (HEAD が切り離されている) のときと、ブランチ名が `retro-log` か `retro-log/` で始まるときは、コマンドが止まるので、ファイルを置かず、止めて伝えます (`.tmp/retro-log/` はふりかえりの記録の場所です)。
- 証拠のファイルは、上書きしません。撮り直すたびに前の証拠が消えないよう、書く前に、同じ名前のファイルがないかを確かめ、あれば `-2`、`-3` を付けた名前にします。次のコマンドの関数 `evidence_path` が、空いているパスを返します。呼び出しごとに設定し直すコマンドに含めます。
- ファイル名の幹には、順番と何の画面かが分かる区別を付けます (例: `screen-01-home`、`window_dump-02-thread`)。
- 書いたパスは、次の呼び出しで使うので、文章で控えます (シェルの変数は、呼び出しをまたいで残らないためです)。

  ```bash
  branch="$(git branch --show-current)"
  [ -n "$branch" ] || { echo "HEAD が切り離されているので、証拠のディレクトリを決められません。" >&2; exit 1; }
  case "$branch" in
    retro-log | retro-log/*) echo "ブランチ名が retro-log か retro-log/ で始まるので、証拠のディレクトリを決められません。" >&2; exit 1 ;;
  esac
  common="$(git rev-parse --path-format=absolute --git-common-dir)" || { echo "メインの作業ツリーを調べられないので、証拠のディレクトリを決められません。" >&2; exit 1; }
  evidence="$(dirname "$common")/.tmp/$branch"
  mkdir -p "$evidence"
  # 呼ぶ前に、変数 stem (名前の幹) と ext (拡張子) を設定する。
  # 同じ名前のファイルがあれば、-2、-3 を付けた空きのパスを返す。
  # 位置の引数は使わない (理由は下の説明を見る)。
  evidence_path() {
    local n=1 p="$evidence/$stem.$ext"
    while [ -e "$p" ]; do n=$((n + 1)); p="$evidence/$stem-$n.$ext"; done
    printf '%s\n' "$p"
  }
  ```

  - `evidence_path` は、変数 `stem` と `ext` を読みます (例: `stem=sample ext=dat; evidence_path`)。位置の引数を使わないのは、スキルを引数つきで呼んだときに、本文のドルの記号に数字や引数の全体を表す語が続く書き方が、渡した引数の語に置き換わるためです。公式の Skills のページ (https://code.claude.com/docs/en/skills) の「Available string substitutions」の見出しの下には、引数の置き換えの書き方が載っています。コードブロックの中でも置き換わるとは、そのページに直接は書かれていません。このスキルを引数つきで呼んだとき、コードブロックの中の書き方が置き換わって表示されたのを観察しました (Claude Code 2.1.330)。コードを足すときも、シェルの位置の引数や、awk のフィールドの指定のように、ドルの記号に数字が続く書き方を、スキルの本文に書きません。この書き方は、`bin/check-skill-arg-placeholders.sh` が見つけます。

## 1. つながるかを確かめる

まず、`adb` があるかと、`ADB_SERVER_SOCKET` を確かめます。

```bash
command -v adb
echo "ADB_SERVER_SOCKET=${ADB_SERVER_SOCKET:-}"
```

- `adb` がないときは、設定を変えずに止め、つながらなかったと伝えます。つなぎ方は `README.md` を案内します。`ADB_SERVER_SOCKET` などの環境や、`.devcontainer/` の設定は触りません。
- `ADB_SERVER_SOCKET` が空のときは、`adb` を実行せず、設定を変えずに止め、つながらなかったと伝えます。`ADB_SERVER_SOCKET` などの環境や、`.devcontainer/` の設定は触りません。空のまま `adb` を実行すると、ホストの adb server を使わずに、コンテナの中で adb の daemon が起動するためです。つなぎ方は、`README.md` の `.devcontainer/.env` の手順を案内します。

`adb` があり、`ADB_SERVER_SOCKET` が空でないときだけ、次を実行します。

```bash
adb devices
```

- `adb devices` の一覧に `device` の行が 1 つもないときは、設定を変えずに止め、つながらなかったと伝えます。`ADB_SERVER_SOCKET` などの環境や、`.devcontainer/` の設定は触りません。つなぎ方は `README.md` を案内します。
  - ホストでエミュレータを起動し直してもらうときは、ホストの Windows で `bin\windows\setup-emulator.bat` を実行するよう伝えます。このバッチが呼ぶ `setup-emulator.ps1` も含め、2 つのファイルは、`bin/windows/` を管理していないブランチに切り替えると、作業ツリーから消えます。その 2 つのファイルにコミットしていない変更があるときは、git が切り替えを断ります。ファイルが見つからないときは、`main` など、ファイルがあるブランチに切り替えてから実行するよう伝えます。
    - ブランチを切り替えるのは、ユーザーか、supervisor の指示を受けた helper です。helper が切り替えるのは、ユーザーの確認を取ってからです。このスキルを使うエージェントは、自分では切り替えません。
    - 切り替えたときは、手順 2 に進む前に、`git branch --show-current` で、確かめるブランチに戻ったことを確かめます。戻っていないまま進むと、別のブランチのコードをビルドして入れ、確かめるブランチの結果として報告してしまうためです。戻っていないときは、先に進まずに止めて伝えます。
- 一覧に `offline` や `unauthorized` の行があるときも、同じように止めて伝えます。
- 端末が複数あるときは、`-s <シリアル>` を以降のすべての `adb` に付けます。`bin/emulator-settings.sh` には、`-s` の代わりに、環境変数 `ANDROID_SERIAL` で渡します (例: `ANDROID_SERIAL=<シリアル> bash bin/emulator-settings.sh check`)。

確かめた環境として、`adb version` と、エミュレータの Android の版 (`adb shell getprop ro.build.version.release`) を控え、報告に書きます。つながらなかったときは、つながらなかったと報告し、版は書かなくてかまいません。

### 前の控えを確かめる

設定を変えない確かめでも、毎回、つながったことを確かめたあと、アプリを入れたり画面を撮ったりする前に行います。前の作業が途中で止まり、設定が変わったままになっていることに気づくためです。作業ツリーの根元で実行します。

```bash
bash bin/emulator-settings.sh check
```

- 控えは、`bin/emulator-settings.sh` の `change` などが、変える前の値を書くファイル (`.tmp/<ブランチ名>/settings-before-<名前>.txt`。あれば `-2` などが付きます) です。
- 戻した印は、控えの隣の `<控えのファイル>.restored` です。戻し終えたか、ユーザーが今の値のままでよいとしたことを表します。
- 何を探して何で止まるか、出力、終了コード、控えのファイルの形は、`bin/emulator-settings.sh` の先頭のコメントが正です。
- 作業ツリーに `bin/emulator-settings.sh` がないときは、確かめに進まず、止めて伝えます。
- 終了コードが 0 でないときは、確かめに進まず、止めます。
  - 設定を戻さず、印のファイルも作りません。出力の控えのファイルのパス、控えた値、今の値 (控えに当たらない失敗のときは、出力の理由) を伝えます。
  - ユーザーが値を控えた値に戻すと、次から通ります。今の値のままでよいときは、ユーザーが印のファイルを作ります。
  - 控えが読めないか壊れているときは、控えた値が分からないことがあるので、パス、出力の中身、今の値を伝え、どうするか (印を作って進めるなど) をユーザーに決めてもらいます。
- 「今の値と同じで、戻した印のない控えがあります」が出ても、そのまま進みます。`check` は読むだけで、印を作りません。印は、`change` が作ります。
- 控えを手で消したときや、別の clone で確かめたときは、戻し忘れに気づけません。`/post-merge-cleanup` は、戻した印のない控えがあるディレクトリを消さない決まりです。

## 2. ビルドして入れる

パッケージ名は、`app/build.gradle.kts` の `applicationId` で確かめます (以降 `<パッケージ>` と書きます)。

アプリを入れて起動する前に、端末の時刻を控えます。あとでログを読むときに (途中でアプリが落ちて、調べたくなったときも)、起動したときからのログを、端末のログを消さずに絞って読むためです。

```bash
adb shell "date '+%Y-%m-%d %H:%M:%S.000'"
```

- 出た時刻を文章で控えます。
- 引用符は、上の形のままにします。全体を二重引用符で囲まないと、端末の側で空白で分かれて失敗します。

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

- `Success` が出ることを確かめます。
- `INSTALL_FAILED_UPDATE_INCOMPATIBLE` (署名の不一致) で失敗したときは、**アンインストールせずに止めて伝えます**。アンインストールすると、端末のアプリのデータが消えるためです。原因でよくあるのは、debug の署名鍵 (`~/.android/debug.keystore`) が、端末に入っているアプリを入れたときと違うことです。debug の署名鍵は、`~/.android/debug.keystore` がない状態で debug をビルドする (`./gradlew :app:assembleDebug`) と、そこに作られます。`~/.android` は、コンテナを作り直しても鍵が残るように、名前付きボリュームにしています。ボリュームを消すと、鍵も消えて、次のビルドで新しい鍵が作られます。別のフォルダでコンテナを開いたときや、ホストの Android Studio で入れたアプリは、鍵が違うことがあります。アンインストールするかは、ユーザーが決めます。
- 入った版は、`adb shell dumpsys package <パッケージ> | grep versionName` で確かめられます。
- `install` はアプリを起動しません。入れ直したあとにアプリが動いていないまま操作を送ると、ランチャーに操作が届き、結果が無効になるので、明示的に起動します。起動する Activity は、ランチャーの Activity を `cmd package resolve-activity` で求めて `am start -n` に渡します。

  ```bash
  act="$(adb shell cmd package resolve-activity --brief -c android.intent.category.LAUNCHER <パッケージ> | tail -n 1 | tr -d '\r')"
  echo "$act"
  adb shell am start -n "$act"
  ```

  `echo` が `<パッケージ>/<Activity のクラス>` の形で出ることを確かめます。確かめた版 (adb 37.0.1、Android 17 のエミュレータ) では、`echo` は `<パッケージ>/.MainActivity` の形で、`am start` は `Starting: Intent { cmp=<パッケージ>/.MainActivity }` の形を出しました。起動できたかは、手順 5 の、dump で目的の画面があるかの確かめで見ます。

## 3. dat を作る

dat は `windows-31j` (CP932) の文字コードで、1 行が 1 件のレスです。形は次のとおりです。

```text
名前<>メール<>日付と ID<>本文<>タイトル
```

- 5 番目のタイトルは、1 行目にだけ書きます。2 行目以降は、5 番目を空にします (`名前<>メール<>日付と ID<>本文<>`)。
- 本文の改行は `<br>` で書きます。
- 拡張文字の確認用に、本文に `①` (CP932 で `87 40`) と `髙` (CP932 で `fb fc`) を入れます。

手順は次のとおりです。

1. スクラッチパッドに、UTF-8 の dat を Write ツールで作ります。
2. CP932 に変換します。変換後の dat は、端末に置く確かめの dat なので、`<証拠のディレクトリ>` に出します。出力先は `evidence_path` で決め (例: `sample.dat`。あれば `sample-2.dat`)、使ったパスを控えます。以降の `<証拠の dat>` は、控えたパスです。

   ```bash
   stem=sample ext=dat
   dat="$(evidence_path)"
   iconv -f UTF-8 -t CP932 <スクラッチパッド>/sample-utf8.dat > "$dat"
   echo "$dat"
   ```

3. 拡張文字のバイト列を確かめます。変換前のファイルの `①` と `髙` が、変換後に `87 40` と `fb fc` になっていれば、正しく変換できています。

   ```bash
   printf '①髙' | iconv -f UTF-8 -t CP932 | od -An -t x1
   for b in '87 40' 'fb fc'; do
     od -An -v -t x1 <証拠の dat> | tr '\n' ' ' | tr -s ' ' | grep -q " $b " && echo "$b あり" || echo "$b なし"
   done
   ```

   上のコードブロックの 1 つ目のコマンド (`iconv` と `od`) は `87 40 fb fc` を出します。`od` は 16 バイトごとに折り返すので、ファイル全体を 1 行につなげてから探します。2 つ目のコマンド (`for` の繰り返し) は、2 つのバイト列のどちらもが `あり` になれば正しく変換できています。

   `iconv` が `cannot convert` で失敗したときは、変換できない文字が入っています。その文字を dat から外します。

## 4. 端末に置く

端末に置く名前は、毎回ちがう名前にします (日時を入れます)。そのうえで、置く前に、同じパスにファイルがないかを確かめ、ないとはっきり分かったときだけ進みます。置いたパスは、手順 7 で消すために控えます。

`adb shell` の終了コードでは、「ファイルがない」と「端末につながっていない」や「`adb shell` がほかの理由で失敗した」を区別できません。そのため、端末の側で `exists` か `missing` を出させ、その文字列を受け取ります。`missing` と出たときだけ進み、それ以外 (`exists`、空、エラー) は止めます。`adb shell` の出力の末尾に `\r` が付くことがあるので、外してから比べます。先に `adb get-state` で、出力が `device` であることも確かめます。

```bash
[ "$(adb get-state 2>/dev/null)" = device ] || { echo "端末につながっていません。" >&2; exit 1; }
remote="/sdcard/Download/aatv-check-$(date +%Y%m%d-%H%M%S).dat"
r="$(adb shell "[ -e '$remote' ] && echo exists || echo missing")"
[ "${r%$'\r'}" = missing ] || { echo "端末に $remote があるか、あるかどうかを確かめられなかったので、先に進みません。" >&2; exit 1; }
echo "$remote"
adb push <証拠の dat> "$remote"
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$remote"
```

- 端末に置く名前は、証拠のディレクトリの側の名前 (手順 3 の `sample.dat` など) とは別です。確かめで止めたときは、何も置かずに、ユーザーに伝えます。
- 名前は秒単位なので、同じ秒のうちにこの手順をやり直すと、確かめで止まります。止まったときは、1 秒以上待ってから、名前を決め直します。
- 次の呼び出しで使うので、`echo` で出した `$remote` のパスを文章で控えます (シェルの変数は呼び出しをまたいで残らないためです)。控えるのは、確かめを通って `push` を実行したときです。`push` が途中で失敗したときも、ファイルが一部できていることがあるので、成否にかかわらず控えて、手順 7 の消す対象に入れます。確かめで止めたとき (ファイルがもうあったとき、確かめられなかったとき) は、置いていないので、控えません。
- 複数の端末があるときは、`adb get-state`、`adb shell`、`adb push` のすべてに `-s <シリアル>` を付けます。
- コードブロックの最後の行のスキャンのブロードキャストは、必須ではありません。Android 17 のエミュレータでは、送らなくても、ファイルの選択画面にファイルが出ました。まず、ブロードキャストの行を除いた `push` までを実行し、選択画面にファイルが出なかったときにブロードキャストを送ります。あとから送る呼び出しではシェルの変数 `remote` が残っていないので、行をそのまま写さず、控えた dat のパスを書き込んで送ります (例: `adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://<控えた dat のパス>`)。
- 新しい Android では、このブロードキャストが非推奨のことがあり、効かないときがあります。送っても出ないときは、選択画面を開き直してから、ユーザーに伝えます。
- 選択画面にファイルが出たかどうか (ブロードキャストを送ったかどうかも) を、エミュレータの版と一緒に報告に書きます。

## 5. 画面を操作して確かめる

画面の部品は、`uiautomator dump` で位置を調べて、`input tap` で押します。

dump は端末にファイルを書くので、最初の dump の前に、次のコードブロックを実行します。手順 4 と同じ形で、手で書き換えずにそのまま実行できます。

```bash
[ "$(adb get-state 2>/dev/null)" = device ] || { echo "端末につながっていません。" >&2; exit 1; }
remote_dump="/sdcard/aatv-window-dump-$(date +%Y%m%d-%H%M%S).xml"
r="$(adb shell "[ -e '$remote_dump' ] && echo exists || echo missing")"
[ "${r%$'\r'}" = missing ] || { echo "端末に $remote_dump があるか、あるかどうかを確かめられなかったので、先に進みません。" >&2; exit 1; }
echo "$remote_dump"
```

- 決めたパスを、以降のすべての dump の出力先にし (手順 6 の dump も同じです)、手順 7 で消すために控えます。控えるのは、最初の dump を実行したときです。dump が途中で失敗したときも、成否にかかわらず控えます。確かめで止めたとき (ファイルがもうあったとき、確かめられなかったとき) は、控えません。同じ秒のうちにやり直して止まったときの扱いも、手順 4 と同じです。

控えた `$remote_dump` のパスを使って、dump を取ります。次のコードの `<端末の dump>` は、控えたパスです。

```bash
adb shell uiautomator dump <端末の dump>
stem=window_dump-01-home ext=xml   # 証拠のファイルは、evidence_path で上書きを避ける。
dump="$(evidence_path)"
adb exec-out cat <端末の dump> > "$dump"
echo "$dump"
adb shell input tap <x> <y>
stem=screen-01-home ext=png
shot="$(evidence_path)"
adb exec-out screencap -p > "$shot"
echo "$shot"
```

- 端末の dump の出力先 (`$remote_dump`) は、dump のたびに同じパスへ上書きしてかまいません (自分が決めた名前で、手順 7 で消します)。上書きを避けるのは、`<証拠のディレクトリ>` の側のファイルです。dump と画面ごとに、順番と画面が分かる名前 (`window_dump-02-thread`、`screen-02-thread` など) を付けます。
- 押す場所は、控えた dump のファイル (`<証拠の dump>`) の該当する `node` の `bounds="[左,上][右,下]"` から、中心の座標を計算します。画面の表示が変わるたびに、dump を取り直します。
- 座標は、dump から次のように探せます。`bounds` の真ん中を `input tap` に渡します。部品は、`text` か `content-desc` で見つかります。次の例は、起動画面の「dat を開く」で、上のバーのメニューの中にあるので、最初の画面の dump には出ません。先にメニューのボタン (`content-desc` が `メニュー`) を押し、dump を取り直してから探します。

  ```bash
  grep -o 'content-desc="メニュー"[^>]*bounds="\[[0-9,]*\]\[[0-9,]*\]"' <証拠の dump>
  # 例: bounds="[258,36][316,76]" なら、中心は x=(258+316)/2=287、y=(36+76)/2=56
  adb shell input tap 287 56
  # メニューが開いたら、dump を取り直して、メニューの項目を探す。
  grep -o 'text="dat を開く"[^>]*bounds="\[[0-9,]*\]\[[0-9,]*\]"' <証拠の dump>
  # 例: bounds="[216,102][284,122]" なら、中心は x=250、y=112
  adb shell input tap 250 112
  ```

- 1 画面に収まらない長いスレッドは、`input swipe` でスクロールします。画面の大きさは `adb shell wm size` で確かめ、画面の幅の真ん中で、下から上へ動かします (指を上へ動かすと、内容が下へ進みます)。
  - 板のスレッドでは、最初から、1 振りを 150dp 以下にします (密度 160 の画面では 150px)。末尾を超えて長く引くと、指を離したときに更新が始まり、サーバーへ要求が送られるためです。引いた量は、指を離すたびに 0 に戻ります (確かめた記録: `docs/verification/emulator-swipe.md` の「板のスレッドの末尾で更新が始まる引く量」の節)。
  - 振るたびに dump を取って、最後のレスが出たかを見て、出たらそれより先へ振りません。
  - 回数が多くなる長いスレッドと、末尾を見るだけのときは、手順 3 で作った端末の dat を使います。端末の dat のときは、スクロールしても dump の内容が変わらなくなったことで、末尾だと分かります。
  - px は、dp の値に、`adb shell wm density` の値 ÷ 160 を掛けて求めます。`Override density` の行があるときは、その値を使います。

  端末の dat を開いているときの例です。

  ```bash
  adb shell wm size   # 例: Physical size: 320x640
  # x=160 で、y=500 から y=150 へ (350px)、300 ミリ秒かけて動かす。
  adb shell input swipe 160 500 160 150 300
  ```

  板のスレッドを開いているときの例です。

  ```bash
  adb shell wm density   # 例: Physical density: 160
  # x=160 で、y=400 から y=250 へ (150px。密度 160 の画面で 150dp)、300 ミリ秒かけて動かす。
  adb shell input swipe 160 400 160 250 300
  ```

  上の座標は、縦向きの例です。横向きのときは、取り直した dump のルートの `bounds` から座標を決めます。確かめた版 (Android 17 のエミュレータ) で横向きにしたとき (1 回)、ルートは `[0,0][640,320]` で、`wm size` は `Physical size: 320x640` のままでした。
- スクリーンショットは Read ツールで見られます。ファイル名には、何の画面かが分かる名前を付けます。
- 文字は、スクリーンショットの見た目と、dump の `text` の両方で確かめます。dump の文字は、`①` や `髙` が化けていないかの確認にも使えます。
- ファイルの選択画面は、アプリの Activity ではなくシステムの画面です。dump の対象は同じですが、部品の名前は Android の版で違います。
- ログを読むときは、端末のログを消さず、控えた時刻と、アプリの pid で絞ります。端末のログには、ほかのアプリやシステムの分も含まれ、消すと戻せないためです。時刻は、「2. ビルドして入れる」の節で控えたものです。証拠に残すときは、`evidence_path` で置きます。

  ```bash
  since='<控えた時刻>'
  stem=logcat-01-thread ext=txt   # 証拠のファイルは、evidence_path で上書きを避ける。
  [ "$(adb get-state 2>/dev/null)" = device ] || { echo "端末につながっていません。" >&2; exit 1; }
  pid="$(adb shell pidof -s '<パッケージ>' | tr -d '\r')"
  log="$(evidence_path)"
  if [ -n "$pid" ]; then
    adb logcat -d -T "$since" --pid="$pid" > "$log" || { echo "ログを読めませんでした。" >&2; exit 1; }
  else
    echo "アプリの pid が取れないので、時刻だけで絞ります。" >&2
    adb logcat -d -T "$since" > "$log" || { echo "ログを読めませんでした。" >&2; exit 1; }
  fi
  echo "pid=$pid"
  echo "$log"
  ```

  - 時刻は、`since=` の行のとおり、単一引用符で 1 回だけ囲みます (二重に囲むと、書式の誤りになります)。
  - アプリが動いていないときは、時刻だけで絞るので、ほかのアプリやシステムの行も入ります。
  - アプリが落ちて起動し直すと pid が変わり、今の pid だけでは、落ちたときのログを見落とします。そのときは、上の `else` の側の形で時刻だけで絞り、`Start proc <pid>:<パッケージ>/` の形の行などから、自分のアプリの行を見ます。
  - 端末のログには、確かめに使う板の URL などが出ることがあります (DEBUG のログは値を絞りません)。報告にログを貼るときは、手順 8 の「リポジトリに書かない確かめ用の値」の項に従います。

### 操作を送る前に、目的の画面があるかを確かめる

`input tap` などを送る前に、取った dump に、期待する画面の印があるかを確かめます。起動した直後やプロセスを作り直した直後は、画面が黒く、dump が `null root node` などで失敗することがあります (確かめた版 (adb 37.0.1、Android 17 のエミュレータ) では、アプリを `am start` で前に出した直後の 1 回目の dump が `ERROR: null root node returned by UiTestAutomationBridge.` で失敗し、取り直した 2 回目で取れました)。取り直す回数の上限は 5 回にします (決めごとです)。

期待する画面の印は、`pattern` に書く、dump に含まれる文字列です。

- アプリの画面を期待するときは、`package="<パッケージ>"` にします。
- システムの画面 (ファイルの選択画面、権限のダイアログなど) を期待するときは、その画面の `package` (`package="<システムの画面のパッケージ>"`) か、目的の `text` (`text="<画面の文字>"`) にします。アプリの `package` にすると、システムの画面では見つからず、5 回取り直して失敗になります。
- 最近使ったアプリの画面 (手順 6 で `KEYCODE_APP_SWITCH` で開くもの) は、ランチャーの画面です。確かめた版 (adb 37.0.1、Android 17 のエミュレータ) の dump は、`package="com.google.android.apps.nexuslauncher"` で、アプリのカードは `resource-id="com.google.android.apps.nexuslauncher:id/snapshot"` の node でした (`content-desc` はアプリの表示名)。印は `com.google.android.apps.nexuslauncher:id/snapshot` にします。ランチャーのパッケージ名と `snapshot` の resource-id は、この 1 つの版でしか確かめていません。ほかの版や端末では確かめていません。この印は、最近使ったアプリの一覧のほかのアプリのカードにも当たるので、目的のアプリのカードは `content-desc` (アプリの名前) で見分けます。

次のコードは、dump の出力先 (`<端末の dump>`) を、手順 5 の最初のコードブロックで決めて控えたパスにして、取り直します。取り直す前に端末の dump を消すので、失敗した dump の前のファイルを読むことはありません (消すのは、自分が決めて控えたパスです)。

```bash
pattern='package="<パッケージ>"'
ok=no
for try in 1 2 3 4 5; do
  adb shell rm -f <端末の dump>
  out="$(adb shell uiautomator dump <端末の dump> 2>&1 | tr -d '\r')"
  if adb exec-out cat <端末の dump> | grep -qF -- "$pattern"; then ok=yes; break; fi
  echo "取り直します ($try 回目): $out"
  adb shell input keyevent KEYCODE_WAKEUP
  sleep 2
done
echo "ok=$ok"
```

- `ok=yes` のときだけ、操作に進みます。
- `ok=no` で、アプリの画面を期待していたときは、手順 2 の起動のコマンドでアプリを起動し直してから、もう一度このコードを実行します。それでも `ok=no` なら、止めて伝えます。ただし、手順 6 の最中 (ホームで裏に回してから、戻した画面を確かめ終えるまで) は、アプリを起動し直さず、止めて伝えます。ランチャーからの起動は新しい起動になり、保存した状態を使わないので、確かめの結果が誤りになるためです。
- `ok=no` で、システムの画面 (最近使ったアプリの画面を含みます) を期待していたときは、アプリを起動し直しません (確かめの途中の画面が壊れるためです)。開いている画面を dump で確かめ、止めて伝えます。
- 目的の `text` があるかは、取れた dump を手順 5 の `grep` で探して確かめます。

### ネットワークを切り替えるとき

依頼に、オフラインのときやネットワークの状態の確かめが書かれているときだけ、worker が切り替えます (条件は「守ること」の節のとおりです)。この節で切り替えるのは、機内モード、Wi-Fi、モバイルデータです。公式のページ (adb、エミュレータのコンソール、コマンドラインのページ) には、ここで使う `cmd connectivity`、`svc`、`settings` のコマンドは載っていません。端末の `adb shell cmd connectivity help` と `adb shell svc wifi` などの説明と、動かした結果で確かめました (adb 37.0.1、Android 17 のエミュレータ)。`adb emu <コマンド>` (エミュレータのコンソール) は、コンテナから `Connection refused` で使えませんでした。

| 目的 | 切り替え | 読み方 |
|---|---|---|
| 機内モード | `adb shell cmd connectivity airplane-mode enable` / `disable` | `adb shell cmd connectivity airplane-mode` (`enabled` か `disabled`) |
| Wi-Fi | `adb shell svc wifi disable` / `enable` | `adb shell settings get global wifi_on` (1、0、2、3 を読みました。下の注意) |
| モバイルデータ | `adb shell svc data disable` / `enable` | `adb shell settings get global mobile_data` (1 か 0) |

`wifi_on` の注意です。確かめた版では、機内モードがオンのときの `wifi_on` に、次の値を読みました。機内モードがオンのときの `wifi_on` は、決めつけません。

- Wi-Fi が 1 の状態から機内モードにしたとき、2 を読んだ回と、3 を読んだ回がありました。3 の回は、機内モードをオフにすると 1 に戻りました。
- 2 を読んだ回は、機内モードにした直後に 1 の回と、直後から 2 の回がありました。直後に 1 の回は 5 秒後に 2 になり、どちらも 30 秒たっても 2 のままでした。その間、`ping` はどちらの回も通りました。直後から 2 の回では、`cmd wifi status` が `Wifi is enabled` で `Wifi is connected to` を出したので、機内モードをオンにしても Wi-Fi が切れませんでした。直後に 1 の回では、`cmd wifi status` の出力を `Wifi is enabled` の行しか記録しておらず、`Wifi is connected to` は読んでいません。直後から 2 の回で機内モードのまま `svc wifi enable` をしても、`wifi_on` は 2 のまま、`Wifi is connected to` を出し、`ping` も通りました。機内モードをオフにすると 1 になりました。
- 機内モードのまま `svc wifi disable` をすると、直後に 0 になり、`cmd wifi status` は `Wifi is disabled` になりました。`ping` は、直後は通り、5 秒後から `Network is unreachable` になりました。そこから `svc wifi enable` をすると 2 になり、6 秒後に Wi-Fi がつながって `ping` が通りました。
- Wi-Fi を切った (0 の) 状態から機内モードにすると、0 のままで、直後から `ping` は `Network is unreachable` でした。
- 始める前から機内モードがオンだった状態では、0 を読んだこともありました。

2 は、機内モード中に Wi-Fi をオンにした状態を覚えた値、3 は、機内モードで Wi-Fi が切れた状態の値と、どちらも推測しますが、資料では確かめていません。機内モードをオンにしただけでは Wi-Fi が切れないことがあるので、オフラインにするときは、機内モードをオンにしたあとに `svc wifi disable` も実行し、Wi-Fi が切れたことを確かめるまで、オフラインとは見なしません (下のリストの 4)。

どの切り替えのあとも、確かめた版では、`adb devices` は `device` のままで、`adb shell` は使えました。

1. 始める前の状態を控えます。3 つの値を、文章で控えます (シェルの変数は呼び出しをまたいで残らないためです)。

   ```bash
   echo "airplane=$(adb shell cmd connectivity airplane-mode | tr -d '\r')"
   echo "wifi_on=$(adb shell settings get global wifi_on | tr -d '\r')"
   echo "mobile_data=$(adb shell settings get global mobile_data | tr -d '\r')"
   ```

2. 控えた値が、許す値のどれかであることを確かめます。許す値は、機内モードが `enabled` か `disabled`、`wifi_on` が 0、1、3 のどれか、`mobile_data` が 0 か 1 です (確かめた版で読んだ値です)。空の値や想定外の値 (adb の失敗など) のとき、また、機内モードがオフで `wifi_on` が 3 のとき (戻すコードに、機内モードがオフで 3 に戻す分岐がなく、戻せないため) は、**切り替えずに止めて、読んだ値を伝えます。** `wifi_on` が 2 のときも、許す値に入れず、止めて伝えます (2 は、機内モードのまま Wi-Fi がつながっている間、30 秒たっても 2 のままでした。上の注意を見ます)。次のコードの 1 行目に、このリストの 1 で控えた値を書きます。

   ```bash
   before_airplane=<enabled か disabled> before_wifi=<1 か 0 か 3> before_data=<1 か 0>
   bad=
   case "$before_airplane" in enabled|disabled) ;; *) bad="$bad airplane" ;; esac
   case "$before_wifi" in 0|1|3) ;; *) bad="$bad wifi_on" ;; esac
   case "$before_data" in 0|1) ;; *) bad="$bad mobile_data" ;; esac
   if [ "$before_airplane" = disabled ] && [ "$before_wifi" = 3 ]; then bad="$bad wifi_on(機内モードがオフで 3)"; fi
   if [ -n "$bad" ]; then echo "控えた値が許す値ではないので、切り替えずに止めます:$bad" >&2; exit 1; fi
   echo "控えた値は許す値です。"
   ```

3. 始める前から機内モードがオンのとき (ユーザーが手で入れたままなど) は、Wi-Fi とモバイルデータは切り替えません。機内モードも、控えたとおりオンのまま戻します。リストの 4 は使いません。報告に、始める前から機内モードがオンだったことを書きます。始める前から機内モードがオンのときは、機内モードだけでは Wi-Fi が切れないことがあったので、オフラインだと決めつけず、`adb shell cmd wifi status` の 1 行目と `adb shell ping -c 1 -W 3 8.8.8.8` を読んで、読んだ結果を報告に書きます。
4. オフラインにします。始める前から機内モードがオフのときだけ行います。機内モードをオンにし、`svc wifi disable` も実行して、`cmd wifi status` の 1 行目が `Wifi is disabled` になり、`ping` が `Network is unreachable` になるまで待ちます。待つ上限は約 30 秒にします (決めごとです。待つたびに `ping` を 1 回打ち、最大 3 秒かかるので、上限の判定は待つたびにしか行われず、その分だけ延びることがあります。確かめた範囲では、4 秒から 17 秒で `Network is unreachable` になりました)。上限に達したら、オフラインにできなかったので、このリストの 5 から 7 で控えた状態に戻し、止めて伝えます。コードは、上限に達したときに終了コード 1 で終わります。機内モードをオンにできなかったときと、`svc wifi disable` が失敗したときも、コードは `exit 1` で止まります。この 2 つで止まったときも、守ることのとおり、控えた状態に戻し (このリストの 5 から 7)、止めて伝えます。

   ```bash
   before_airplane=<enabled か disabled>
   [ "$before_airplane" = disabled ] || { echo "始める前から機内モードがオンなので、このコードは使いません。" >&2; exit 1; }
   adb shell cmd connectivity airplane-mode enable || { echo "機内モードをオンにできませんでした。" >&2; exit 1; }
   adb shell svc wifi disable || { echo "Wi-Fi を切れませんでした。" >&2; exit 1; }
   limit=30
   start=$SECONDS
   offline=no
   while :; do
     wifi_line="$(adb shell cmd wifi status | head -n 1 | tr -d '\r')"
     ping_out="$(adb shell ping -c 1 -W 3 8.8.8.8 2>&1 | tr -d '\r')"
     if [ "$wifi_line" = "Wifi is disabled" ] && printf '%s\n' "$ping_out" | grep -q 'Network is unreachable'; then offline=yes; break; fi
     if [ $((SECONDS - start)) -ge "$limit" ]; then break; fi
     sleep 1
   done
   echo "待った秒数: $((SECONDS - start)) offline=$offline wifi_line=$wifi_line"
   [ "$offline" = yes ] || { echo "$limit 秒待ってもオフラインになりません。控えた状態に戻して止めます。" >&2; exit 1; }
   ```
5. 確かめが終わったら、必ず戻します。次のコードの 1 行目に、このリストの 1 で控えた値を書きます。コードは、先に控えた値を確かめ、許す値でなければ何も切り替えずに止まります。機内モードが `disabled` のときと `enabled` のときを別々に判定し、どちらでもなければ何もしません。

   ```bash
   before_airplane=<enabled か disabled> before_wifi=<1 か 0 か 3> before_data=<1 か 0>
   fail() { echo "戻せませんでした ($reason)。始める前の値: airplane=$before_airplane wifi_on=$before_wifi mobile_data=$before_data" >&2; exit 1; }
   case "$before_airplane" in enabled|disabled) ;; *) reason="控えた airplane が許す値ではありません"; fail ;; esac
   case "$before_wifi" in 0|1|3) ;; *) reason="控えた wifi_on が許す値ではありません"; fail ;; esac
   case "$before_data" in 0|1) ;; *) reason="控えた mobile_data が許す値ではありません"; fail ;; esac
   if [ "$before_airplane" = disabled ] && [ "$before_wifi" = 3 ]; then reason="機内モードがオフで wifi_on が 3 です"; fail; fi
   if [ "$before_airplane" = disabled ]; then
     adb shell cmd connectivity airplane-mode disable || { reason="adb が使えません"; fail; }
     if [ "$before_wifi" = 1 ]; then adb shell svc wifi enable || { reason="adb が使えません"; fail; }
     elif [ "$before_wifi" = 0 ]; then adb shell svc wifi disable || { reason="adb が使えません"; fail; }
     else reason="wifi_on の分岐に当たりません"; fail; fi
     if [ "$before_data" = 1 ]; then adb shell svc data enable || { reason="adb が使えません"; fail; }
     elif [ "$before_data" = 0 ]; then adb shell svc data disable || { reason="adb が使えません"; fail; }
     else reason="mobile_data の分岐に当たりません"; fail; fi
   elif [ "$before_airplane" = enabled ]; then
     adb shell cmd connectivity airplane-mode enable || { reason="adb が使えません"; fail; }
   else
     reason="airplane の分岐に当たりません"; fail
   fi
   echo "戻す操作を実行しました。"
   ```

   戻す途中で adb が使えなくなったとき (`fail` が出たとき) は、戻せなかったものとして止め、ユーザーに手で戻してもらうよう伝えます。始める前の値 (控えた値) を、報告に書きます。
6. 戻したあと、外に出られるようになるまで待ちます。固定の秒数は待たず、`ping` が通るまで繰り返します。上限は約 60 秒にします (決めごとです。`ping` が最大 3 秒かかるので、その分だけ延びることがあります。確かめた範囲では、戻してから 10〜22 秒で通りましたが、30 秒では通らず、そのあとの 10 秒以内に通った回がありました)。待たないのは、始める前に、機内モードがオンだったとき、または Wi-Fi がオフだったとき (モバイルデータの状態は問いません) です。Wi-Fi がオフのときは、モバイルデータがオンでも `ping` が通らないことがあるためです (下の、`ping` の失敗を使うときの注意を見ます)。待たないときは、戻ったかを、このリストの 7 の、控えた値との比較だけで見ます。次のコードの 1 行目に、このリストの 1 で控えた値を書きます。

   ```bash
   before_airplane=<enabled か disabled> before_wifi=<1 か 0 か 3>
   if [ "$before_airplane" = enabled ] || [ "$before_wifi" = 0 ]; then
     echo "ping の待ちを省きます (始める前に、機内モードがオンか Wi-Fi がオフでした)。"
   else
     limit=60
     start=$SECONDS
     ping_ok=yes
     until adb shell ping -c 1 -W 3 8.8.8.8 > /dev/null 2>&1; do
       if [ $((SECONDS - start)) -ge "$limit" ]; then ping_ok=no; echo "$limit 秒待っても ping が通りません。" >&2; break; fi
       sleep 1
     done
     echo "待った秒数: $((SECONDS - start)) ping_ok=$ping_ok"
   fi
   ```

   `ping_ok=no` (上限に達した) ときは、そのことを報告に書きます。
7. 戻ったかを、読んで確かめます。戻ったかの判定は、控えた 3 つの値と、戻したあとに読んだ値が同じかです。戻した直後は Wi-Fi がまだ戻っていないおそれがあるので (用心であり、確かめた版で起きたことではありません)、待ったあとに読みます。リストの 6 で ping の待ちを省いたときは、待っていないので、戻す操作のあと 3 秒置いてから読みます (3 秒は決めごとです)。

   ```bash
   before_airplane=<enabled か disabled> before_wifi=<1 か 0 か 3> before_data=<1 か 0>
   if [ "$before_airplane" = enabled ] || [ "$before_wifi" = 0 ]; then sleep 3; fi
   now_airplane="$(adb shell cmd connectivity airplane-mode | tr -d '\r')"
   now_wifi="$(adb shell settings get global wifi_on | tr -d '\r')"
   now_data="$(adb shell settings get global mobile_data | tr -d '\r')"
   echo "airplane=$now_airplane wifi_on=$now_wifi mobile_data=$now_data"
   [ "$now_airplane" = "$before_airplane" ] && [ "$now_wifi" = "$before_wifi" ] && [ "$now_data" = "$before_data" ] && echo "元の状態に戻りました。" \
     || { echo "元の状態に戻っていません。" >&2; exit 1; }
   ```

   同じでないときは、このリストの 5 と 6 をもう一度行い、それでも同じでないときは、止めて、読んだ値を伝えます。

オフラインの確かめに、`ping` の失敗を使うときの注意です。

- 機内モードをオンにしただけの状態では、Wi-Fi がつながったままで `ping` が通ることがありました (上の `wifi_on` の注意の 2)。機内モードをオンにして Wi-Fi が切れた状態 (`cmd wifi status` が `Wifi is disabled`) と、Wi-Fi とモバイルデータの両方を切った状態では、`adb shell ping -c 1 -W 3 8.8.8.8` が `Network is unreachable` (機内モードのときの終了コードは 2) になることを確かめました。
- Wi-Fi だけを切った (モバイルデータはオンの) 状態では、`Active default network` が Wi-Fi からモバイルになったのに、`ping` は `100% packet loss` (終了コード 1) でした (理由は確かめていません)。`ping` が通らないことを、オフラインの一般の判定には使いません。
- 機内モードをオンにした直後は、`dumpsys connectivity` の `Active default network` が、確かめた版では古い WIFI のままでした。判定に使いません。
- adb は、確かめた版では、ネットワークを切ってもつながったままでした。

### 画面の向き、ナビゲーションの方式、文字の大きさを切り替えるとき

切り替えてよい条件は、「守ること」の節のとおりです。控える、変える、戻すは、`bin/emulator-settings.sh` で行い、`adb` で直接は変えません。何を確かめて止まるか、出力、終了コードは、スクリプトの先頭のコメントが正です。

| 指定 | 許す値 |
|---|---|
| `rotation=<値>` (画面の向き) | 0 (縦) か 1 (横)。変えるときは、自動回転を切ります |
| `font=<値>` (文字の大きさ) | 0.85 から 2.0 まで (両端を含みます) |
| `navigation=<値>` (ナビゲーションの方式) | 0 (3 ボタン) か 2 (ジェスチャー) |

依頼の設定を 1 回の `change` にまとめて渡し (1 つから 3 つ)、確かめが終わったら、出力の「控えのファイル:」のパスを `restore` に渡します。`change` と `restore` は、別々の Bash の呼び出しにします。

```bash
bash bin/emulator-settings.sh change rotation=1 font=2.0
```

```bash
bash bin/emulator-settings.sh restore '<控えのパス>'
```

同じ確かめの中で別の値にしたいときは、戻してから、もう一度 `change` を実行します。

`change` が失敗したときは、終了コードで次のようにします。どの場合も、出力を伝え、変えた状態の確かめには進みません。

| 終了コード | 状態 | すること |
|---|---|---|
| 1 | スクリプトは設定を変えていません | `restore` は実行せず、出力の理由を伝えます |
| 2 | 変え始めましたが、控えた値に戻っていることを確かめました | `restore` は実行せず、何に失敗したかを伝えます |
| 3 | 控えた値に戻ったことを確かめられていません | 出力の控えのパスで `restore` を実行します。失敗したときは、下の、`restore` が終了コード 1 か 3 で失敗したときの項のとおりです |

- `change` の終了コードが 0 から 3 のどれでもないか、分からないときは、次のようにします。
  - 切れた呼び出しの出力に「控えのファイル: <パス>」と「変え始めます。」の両方があるときだけ、そのパスで `restore` を実行します。
  - どちらかがないときと、出力が取れないときは、戻さずに止めて、`check` の出力と一緒に伝えます。ブランチや設定の名前から、今回の控えを推測しません。前の作業の控えと取り違えて、ユーザーが変えた値を上書きするおそれがあるためです。
- `restore` が途中で切れたときは、同じパスで、もう一度実行します。戻した印があると出たときは、下の、戻した印がある控えの項のとおりです。
- `restore` が終了コード 1 か 3 で失敗したときは (下の、戻した印がある控えの項の場合を除きます)、もう 1 回だけ実行します (`change` が終了コード 3 のあとに実行した `restore` も同じです)。それでも失敗するときは、止めて、今の値と控えた値を伝え、ユーザーに手で戻してもらいます。
- `restore` が終了コード 2 のときは、控えた値には戻っていて、戻した印を作れていません。そのことと控えのパスを伝えます。
- 戻した印がある控えでは、`restore` は何も変えずに失敗します (戻して印を作った直後に呼び出しが切れた場合など)。失敗と扱わず、今の値を読んで、控えた値と同じかを伝えます。読むコマンドは、`accelerometer_rotation`、`user_rotation`、`font_scale` が `adb shell settings get system <キー>`、`navigation_mode` が `adb shell settings get secure navigation_mode` です。

効いたかは、次のように確かめます。

- 画面の向きは、取り直した dump の `<hierarchy rotation="…">` と `bounds` で確かめます。
- 文字の大きさは、取り直した dump の文字の `bounds` か、スクリーンショットで確かめます。

端末について、確かめた版 (adb 37.0.1、Android 17 のエミュレータ、画面は 320x640) で、`adb` のコマンドで設定を変えて、次のことを観察しました。

- 画面の向きは、`user_rotation` の 1 が横、0 が縦でした。`accelerometer_rotation` が 1、`user_rotation` が 0 の状態から、横 (1) と縦 (0) に 1 回ずつ変え、そのつど戻しました。横にしたときは、dump が `rotation="1"` になりました。
- ナビゲーションの方式は、ジェスチャー (2) から 3 ボタン (0) に 1 回変え、戻しました。3 ボタンから始めてジェスチャーに変えることは、実行していません。
- 文字の大きさは、1.0 から 2.0 に 1 回変え、戻しました。2.0 にすると、アプリの板一覧の画面の文字が大きくなりました。ほかの値は、エミュレータでは変えていません。
- `user_rotation` の 2 と 3、`navigation_mode` の 1 (2 ボタン)、値が `null` のときの戻し方は、確かめていないので、許す値に入れていません。

一覧にない設定を、「守ること」の節の条件で変えるときは、次のとおりにします。

- 先に、`bash bin/emulator-settings.sh check` を実行し、終了コードが 0 のときだけ進みます。
- 控えのファイルは、`stem=settings-before-<設定の名前> ext=txt` として `evidence_path` で決めます (「守ること」の節の、`evidence` と `evidence_path` を設定するコマンドを、同じ呼び出しの先頭に含めます)。そのファイルには、控えた値と、その設定を読むコマンドを書きます。そのパスに `.restored` を付けた名前のファイルが既にあれば、使わずに、変えずに止めます。
- 戻して読み直し、控えた値と同じだと確かめたら、印のファイルを作ります。
- 印のないこの控えが残っていると、`check` と `change` は、値を戻したあとでも、中身が想定外として止まります。出力の「今の値:」はスクリプトが扱う 3 つの設定の値なので、控えのファイルに書いたコマンドで今の値を読んで伝えます。ユーザーが値を確かめて、印のファイルを作ります。

### システムバーの分の余白を確かめるとき

最後の項目がナビゲーションバーに重ならないかを確かめるときは、先に、ナビゲーションバーの inset があるかを見ます。

```bash
adb shell dumpsys window | grep -n 'type=navigationBars'
```

- ジェスチャーのナビゲーションでは、`navigationBars` の inset が出ないか、0 のことがあり、重なりを確かめられないことがあります (方式は `adb shell settings get secure navigation_mode` で分かります。2 がジェスチャーです)。そのときは、確かめられなかったと報告します。方式を変えて確かめてよいのは、「守ること」の節の条件に当たるときだけで、手順は、上の「画面の向き、ナビゲーションの方式、文字の大きさを切り替えるとき」の節です。
- 確かめた版 (Android 17 のエミュレータ、画面は 320x640) では、ジェスチャーから 3 ボタンに変えた状態で 1 回、`dumpsys window` に `type=navigationBars` の行がなく、スクリーンショットにもバーがありませんでした。原因は確かめていません。このときも、確かめられなかったと報告します。
- 下端を確かめるには、1 画面に収まらない長い dat が要ります。手順 3 の形で、レスを十分な数まで増やして作り、上の `input swipe` で最後までスクロールします。

## 6. プロセスが作り直されたあとに戻るかを確かめる

画面の状態 (`rememberSaveable` や ViewModel の状態) が、プロセスが殺されたあとに戻るかを確かめます。

1. アプリで確かめたい画面 (例: dat を読んだスレッドの画面) を開きます。
2. ホームボタンで裏に回します。

   ```bash
   adb shell input keyevent KEYCODE_HOME
   ```

3. 5 秒待ちます。すぐに `am kill` すると、プロセスが残ることがあります。
4. プロセスを殺し、消えたことを確かめます。

   ```bash
   adb shell am kill <パッケージ>
   adb shell pidof <パッケージ>
   ```

   `pidof` が何も出さなければ、消えています。出たときは、3 から繰り返します。
5. ランチャーのアイコンからではなく、最近使ったアプリから戻します。ランチャーから起動すると、新しい起動になり、保存した状態を使わないためです。

   ```bash
   adb shell input keyevent KEYCODE_APP_SWITCH
   ```

   最近使ったアプリの一覧が出たら、`uiautomator dump` (出力先は手順 5 で決めて控えたパスです) で、アプリのカード (`snapshot` を含む node) の `bounds` を探し、その真ん中を `input tap` で押すと、アプリに戻ります。一覧が出たかは、手順 5 の「操作を送る前に、目的の画面があるかを確かめる」のコードで、印を `com.google.android.apps.nexuslauncher:id/snapshot` にして確かめます。
6. 3 秒待ってから、戻した画面を `uiautomator dump` の `text` で確かめます。

この手順 (ホームで裏に回してから、戻した画面を確かめ終えるまで) の最中に、手順 5 の画面の確かめが `ok=no` になったときは、アプリを起動し直さず、止めて伝えます (理由は手順 5 の `ok=no` の項目です)。

戻したあとのスクリーンショットは、黒一色になることがあり、Android 17 のエミュレータ (手順 8 の確かめた環境) で試したときは 2 回とも、5 秒空けても黒一色でした。戻したあとは、スクリーンショットではなく `uiautomator dump` の `text` で内容を確かめ、見た目は確かめていないと報告します。

## 7. 置いたファイルを消す

設定を変えていたときは、先に、控えた値に戻っていることを読んで確かめます (「守ること」の節の、`change` の終了コードの例外の項で、戻さずに止める場合は除きます)。確かめ終わったとき、または途中で止めるときは、確かめるために端末に置いたファイル (`/sdcard/Download/` に置いた dat、`uiautomator dump` の出力先など) を消します。

- 置くたびに、置いたパスを控えておきます。
- 消すのは、控えたパスだけです。1 つずつ `adb shell rm -f <パス>` で消します。ワイルドカードと `-r` は使いません。`push` が失敗してファイルができなかったときや、手順 5 の取り直しで消したあとに最後の dump が失敗したときは、ファイルがないことがあるので、`rm -f` で消します (`-f` は、ないファイルの `No such file` を失敗にしないためで、消す対象は控えたパスのままです)。

  ```bash
  adb shell rm -f <控えた dat のパス>
  adb shell rm -f <控えた dump のパス>
  ```

- 自分で置いていないファイルは消しません。手順 4 の dat と手順 5 の dump の出力先は、どちらも、毎回ちがう名前 (日時入り) にし、置く前に同じパスのファイルがないことを確かめ、ないとはっきり分かったときだけ進むので、控えたパスは自分が置いたものだけです。確かめで止めたパス (ファイルがもうあったとき、確かめられなかったとき) は、控えません (置いていないので、消しません)。`push` や dump を実行したあとは、途中で失敗しても控えて、消す対象に入れます。
- 入れた debug のアプリは、消さずに残します。アンインストールは、守ることのとおり、依頼がなければしません。
- 手順 8 の報告に、消したファイルと、消さずに残したファイル (入れた debug のアプリなど) を書きます。

## 8. 報告する

- 確かめた版: `adb version` と、Android の版。つながらなかったときは、つながらなかったこと。このスキルの手順を確かめた版は、adb 37.0.1 と Android 17 のエミュレータ (画面は 320x640、密度 160、ジェスチャーのナビゲーション) です。手順 4 の存在の確かめは、adb 37.0.1 と Android 17 のエミュレータで、存在するパス (`/sdcard/Download`) が `exists`、存在しないパスが `missing` を出すことを確かめました (出力の末尾に `\r` は付きませんでした)。
- 入れた APK と、確かめたパッケージ。
- 確かめた操作と、見たもの (スクリーンショットの場所、dump の `text`)。
- ネットワークを切り替えたときは、始める前の状態 (機内モード、`wifi_on`、`mobile_data` の 3 つの値)、戻したあとに読んだ値、同じだったか。`ping` を待つ上限に達したか (`ping_ok`)。戻せなかったときは、始める前の値と、ユーザーに手で戻してもらう必要があること。始める前から機内モードがオンだったときは、そのこと。ネットワークの切り替えを確かめた版は、adb 37.0.1 と Android 17 のエミュレータです。
- 画面の向き、ナビゲーションの方式、文字の大きさを変えたときは、設定ごとに、控えた値、変えた値、戻したあとに読んだ値、同じだったか。戻せなかったときは、今の値と控えた値と、ユーザーに手で戻してもらう必要があること。
- 「今の値と同じで、戻した印のない控えがあります」が出た控えのうち、戻した印がないままのものがあれば、控えのパス。印を付けるかは、ユーザーが決めます。
- 確かめていないこと (戻したあとの見た目、システムバーの分の余白、スキャンのブロードキャストの効き目など)。
- 端末に置いたファイルのうち、消したものと、消さずに残したもの (あれば)。消し方は、前の「7. 置いたファイルを消す」のとおりです。
- 証拠を置いた `.tmp/<ブランチ名>/` の絶対パス (`<証拠のディレクトリ>` の中身) と、置いたファイルの名前。ユーザーが見るためのファイルです。
- リポジトリに書かない確かめ用の値 (あれば。`CLAUDE.local.md` の、確かめに使う板の URL など) を使ったときは、報告に、その URL と、そこから取れるホストと板の名前、それらを含む値 (板のディレクトリ名 `<ホスト>~<板>`、ファイル名など) を書かず、「確かめに使った板」のような呼び名で書きます。その板の表示名 (板一覧に出る、`SETTING.TXT` の板のタイトルなど) と、その板のスレッドのタイトルとレスの本文も書きません。板の名前や表示名、スレッドのタイトルとレスの本文だけでも、板を特定できるためです。報告に貼る `uiautomator dump` の `text` やコマンドの出力にも、これらを含めません。報告に書く操作とコマンドそのもの (例: 板を足すときに URL を入れる `adb shell input text` のコマンド) にも含めません。証拠のファイルそのもの (スクリーンショット、`uiautomator dump` の出力、端末のログ) に写るのはかまいません (`.tmp/` に置き、git に入らないためです)。報告の中身は、監督が PR の本文などの GitHub に書く文章に写すことがあるためです。`CLAUDE.local.md` は git に入らない、端末ごとのファイルで、ない環境もあります。
