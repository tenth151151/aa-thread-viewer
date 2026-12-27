#!/usr/bin/env bash
# =============================================================
# commit-files.sh
#   指定したファイルを、確かめたうえでステージしてコミットするスクリプト。
#   確かめは、すべてステージより前に行う。
#   helper のコミットで使う。
#
# 使い方:
#   bin/commit-files.sh '<パス>' '<パス>' <<'AATV_COMMIT_MESSAGE_END'
#   <コミットメッセージの全文>
#   AATV_COMMIT_MESSAGE_END
#   コミットメッセージは標準入力から、パスは引数で渡す。
#   区切りの語は、文面に同じ行が出ないようにする。同じ行があると、そこでヒアドキュメントが終わり、
#   残りの行がコマンドとして実行されるため。
#   終わりの行の AATV_COMMIT_MESSAGE_END は、行頭から書き、後ろに何も付けない (上の例の先頭の
#   「#   」は、コメントの記号と字下げ)。字下げすると、bash 5.2.21 は、警告を出すだけで続け、
#   その行を文面に含める。
#   作業ツリーの根元で実行する。パスは、根元からの相対パス。
#   名前の変更は、古いパスと新しいパスの両方を渡す。作業ツリーから消した追跡中のファイルも渡せる。
#   パスは、git の pathspec の記号 (*、[、:( など) を解釈させず、文字どおりに扱う。
#
# 出力:
#   成功したときは、コミットの SHA、コミットに入ったファイルの件数と一覧、コミットメッセージの全文、
#   残りの git status --porcelain を出す。
#   一覧の見出しは「コミットに入ったファイル (<件数> 件):」。件数は、一覧の行数。名前の変更は、
#   古いパスと新しいパスの 2 行になるので、2 件と数える。
#   止めたときは、理由を標準エラー出力に出す。
#
# 終了コード:
#   0  コミットした。
#   1  引数か、文面か、git の状態が、下の「ステージの前の確かめ」に当たった。何もステージしていない。
#   2  確かめに使うコマンドが失敗して、結果が分からない。jq がないときと、attribution.commit を
#      読めないときを含む。何もステージしていない。
#   3  ステージかコミットが失敗した。実行中に index に載った分は index から戻す。作業ツリーは、
#      このスクリプトでは変えない。戻せなかったときは、残った状態を出す。
#      git add のあとに、渡していないパスがステージされたときと、渡したパスがステージされて
#      いないときも、同じように戻して 3 で終わる。
#   4  コミットはできているが、そのあとの出力などに失敗した。index は戻さない。
#   5  git commit が 0 以外で終わり、HEAD も読めないので、コミットの有無が分からない。
#      index は戻さない。
#
# ステージの前の確かめ (1 つでも当たれば、何もステージせずに止まる):
#   - パスが 1 つもないとき。
#   - 作業ツリーの根元で実行していないとき。
#   - マージ、cherry-pick、revert、rebase (git am を含む) の途中のとき。git rev-parse --git-path
#     で得た場所に、MERGE_HEAD、CHERRY_PICK_HEAD、REVERT_HEAD、rebase-merge、rebase-apply、
#     sequencer のどれかがある。index が HEAD と同じでも、マージの途中でコミットすると、
#     マージコミットができるため。
#   - 今いるブランチが main (git symbolic-ref -q HEAD の出力が refs/heads/main) のときと、どのブランチ
#     にもいない (detached HEAD。同じコマンドが終了コード 1) とき。ブランチの切り忘れに気づかずに、
#     コミットが載るのを防ぐため。rebase の途中の detached HEAD は、上の途中の確かめに先に当たる。
#   - index が空でないとき。当たった行をそのまま出す。次のどちらかで見つける。
#     - git diff --cached --name-only に、ファイルが 1 つでもある。
#     - git status --porcelain --no-renames の出力に、grep -E '^[^ ?!]|^.A' に当たる行がある。
#       git 2.52.0 では、git add -N で載せたファイルは、git diff --cached --name-only に出ないため。
#       --no-renames を付けないと、git 2.52.0 では、mv のあとに新しいパスを git add -N すると
#       「 R」と出て、当たらないため。
#       git 2.52.0 では、git add -N で載せたファイルを作業ツリーから消すと「 D」と出るので、
#       追跡しているファイルを消したときと区別できず、ここでは当たらない。
#   - 文面に、前後の空白 (全角空白を含む) を除くと AATV_COMMIT_MESSAGE_END だけになる行があるとき。
#     ヒアドキュメントの終わりの行が、字下げなどで文面に残ったものと見なす。行の途中にこの語がある
#     行は当たらない。
#   - 文面が次のどれかのとき。
#     - 空 (空白と全角空白だけのときを含む)。
#     - 1 行目 (件名) が空 (空白と全角空白だけのときを含む)。
#     - 件名が句点 (。) で終わる。句点のあとに空白や全角空白があるときも含む。
#     - 本文があるのに、件名との間 (2 行目) が空行でない。空行と見なすのは、何もない行と、
#       半角の空白とタブと CR だけの行。
#     - Co-Authored-By の行が、.claude/settings.json の attribution.commit と同じ 1 行でない
#       (ない、違う、余分にある)。行末の半角の空白とタブと CR は外して比べる。大文字と小文字が
#       違う行や、行頭に空白や全角空白がある行も数える。
#     - Co-Authored-By の行が、末尾の空行を除いた最後の行でないか、直前の行が空行でない。空行と
#       見なすのは、上の 2 行目と同じ。git 2.52.0 では、隣の本文の行が「キー: 値」の形でないとき、
#       本文のすぐ次の行に帰属の行がある形や、帰属の行のすぐ次の行に本文がある形だと、
#       git log --format='%(trailers)' に帰属の行が出なかった。
#   - パスが次のどれかのとき。
#     - 空、絶対パス、または要素に . か .. か空 (// や末尾の /) を含む。
#     - ディレクトリ。ディレクトリを指すシンボリックリンクそのものは、ファイルとして扱う。
#     - 作業ツリーになく、追跡中のファイルのどれとも完全に一致しない。
#       消したディレクトリの名前は、ここで止まる。途中にシンボリックリンクがあるパスは、
#       作業ツリーにないものとして扱う。
#     - 追跡していないファイルで、ignore されている。
#     - 変更がない。
#     ワイルドカードは展開しないので、同じ名前のファイルがなければ、上の確かめで止まる。
#   - 確かめに使うコマンドが失敗したとき。
#
# ※ 件名が「〜した」調かは確かめない。文面を書く側が守る。
# ※ git 2.52.0 では、追跡中でも ignore の対象のディレクトリにあるファイルを渡すと、git add が、
#    ステージをしたうえで終了コード 1 で終わる。そのときは、戻して 3 で終わる。
# ※ 追跡中のファイルをディレクトリに置き換えた変更は、このスクリプトではコミットできない。古いパスは
#    ディレクトリとして止まり、中のファイルだけを渡すと、渡していないパスが変わるので 3 で終わる。
# ※ text=auto の対象で改行を CRLF にしただけのファイルは、git 2.52.0 では「 M」と出るが、ステージ
#    されないので、戻して 3 で終わる。そのあとの git status --porcelain には、変更として出なかった。
# ※ 追跡中のファイルのあるディレクトリをシンボリックリンクに置き換えた変更は、git 2.52.0 では、次の
#    どの渡し方でも、戻して 3 で終わる。中のファイルの削除だけか、リンクと両方を渡すと、git add が
#    beyond a symbolic link で失敗する。リンクだけを渡すと、渡していないパスがステージされる。
# ※ pre-commit フックがコミットの途中で別のファイルをステージすると、渡していないファイルもコミットに
#    入り、0 で終わる (git 2.52.0 で確かめた)。止める仕組みはない。出力の「コミットに入ったファイル」で
#    分かる。
# ※ prepare-commit-msg、commit-msg、post-commit のフックがステージしたファイルは、コミットには
#    入らず、0 で終わり、index に残る (git 2.52.0 で確かめた)。出力の残りの git status --porcelain に、
#    新しいファイルなら「A  <パス>」と出る。
# ※ 途中でシグナルを受けて止まったときは、index を戻さない。
# =============================================================

# 失敗の扱いが段階ごとに違う (特に、コミットのあとは index を戻さない) ので、set -e は使わず、
# コマンドごとに失敗を見る。

stop_check() {
  echo "$1" >&2
  echo "何もステージしていません。" >&2
  exit 1
}

stop_unknown() {
  echo "$1 結果が分からないので、止めます。" >&2
  echo "何もステージしていません。" >&2
  exit 2
}

# 1 つ目の引数が、2 つ目以降のどれかと完全に一致するかを調べる。
contains() {
  local needle="$1" item
  shift
  for item in "$@"; do
    [ "$item" != "$needle" ] || return 0
  done
  return 1
}

[ "$#" -ge 1 ] || stop_check "パスがありません。使い方: bin/commit-files.sh '<パス>' … (コミットメッセージは標準入力)"

prefix="$(git rev-parse --show-prefix)" || stop_unknown "git rev-parse が失敗しました。"
top="$(git rev-parse --show-toplevel)" || stop_unknown "git rev-parse が失敗しました。"
[ -z "$prefix" ] && [ -n "$top" ] || stop_check "作業ツリーの根元で実行してください。"
head_before="$(git rev-parse --verify HEAD)" || stop_unknown "HEAD を読めませんでした。"

# --- マージなどの途中でないか ---

# worktree ごとに場所が違うので、git rev-parse --git-path で得る。
for name in MERGE_HEAD CHERRY_PICK_HEAD REVERT_HEAD rebase-merge rebase-apply sequencer; do
  state_path="$(git rev-parse --git-path "$name")" || stop_unknown "git rev-parse --git-path が失敗しました。"
  [ ! -e "$state_path" ] \
    || stop_check "マージ、cherry-pick、revert、rebase のどれかの途中です ($name があります)。"
done

# --- main にも detached HEAD にもいないか ---

# git symbolic-ref -q は、HEAD がブランチを指していないとき、何も出さずに終了コード 1 で終わる。
branch="$(git symbolic-ref -q HEAD)"
rc=$?
case "$rc" in
  0) [ "$branch" != refs/heads/main ] || stop_check "main にいます。main にはコミットしません。" ;;
  1) stop_check "どのブランチにもいません (detached HEAD)。detached HEAD にはコミットしません。" ;;
  *) stop_unknown "git symbolic-ref が失敗しました。" ;;
esac

# --- index が空か ---

cached="$(git -c core.quotePath=false diff --cached --name-only)" || stop_unknown "git diff --cached が失敗しました。"
status="$(git -c core.quotePath=false status --porcelain --no-renames)" || stop_unknown "git status が失敗しました。"
hits="$(printf '%s\n' "$status" | grep -E '^[^ ?!]|^.A')"
rc=$?
[ "$rc" -le 1 ] || stop_unknown "git status の出力を調べる grep が失敗しました。"
if [ -n "$cached" ] || [ -n "$hits" ]; then
  echo "index が空ではありません。" >&2
  [ -z "$cached" ] || printf 'git diff --cached --name-only:\n%s\n' "$cached" >&2
  [ -z "$hits" ] || printf 'git status --porcelain --no-renames の当たった行:\n%s\n' "$hits" >&2
  echo "何もステージしていません。" >&2
  exit 1
fi

# --- コミットメッセージ ---

[ ! -t 0 ] || stop_check "コミットメッセージを標準入力から渡してください。"
message="$(cat)" || stop_unknown "標準入力を読めませんでした。"
# git は行末の半角の空白とタブと CR を落とし、全角空白は残す (git 2.52.0 で確かめた)。空行かと、
# Co-Authored-By の行の行末は、この 3 つ (blank) だけを外して調べる。
# 文面や件名が空かと、件名の句点と、区切りの語の行は、全角空白も空白として調べる。
# [[:space:]] は、bash 5.2.21 の C.UTF-8 では全角空白に当たり、C では当たらなかったので、全角空白は
# バイト列で指定して置き換える。[...] の中には入れない。C ロケールでは、バイトごとの指定になるため。
blank=$' \t\r'
wide=$'\xe3\x80\x80'

rest="${message//"$wide"/}"
[[ "$rest" == *[![:space:]]* ]] || stop_check "コミットメッセージが空です。"
mapfile -t lines <<<"$message"

# 終わりの行が文面に残ると、ほかの確かめにも当たることがあるので、原因が分かるように先に調べる。
for line in "${lines[@]}"; do
  trimmed="${line//"$wide"/ }"
  trimmed="${trimmed#"${trimmed%%[![:space:]]*}"}"
  trimmed="${trimmed%"${trimmed##*[![:space:]]}"}"
  [ "$trimmed" != AATV_COMMIT_MESSAGE_END ] \
    || stop_check "文面に AATV_COMMIT_MESSAGE_END だけの行があります。ヒアドキュメントの終わりの行は、字下げせず行頭から書き、後ろに空白も付けないでください。"
done

subject="${lines[0]//"$wide"/ }"
subject="${subject%"${subject##*[![:space:]]}"}"
[ -n "$subject" ] || stop_check "件名 (1 行目) が空です。"
[[ "$subject" != *。 ]] || stop_check "件名が句点で終わっています。"
if [[ "${lines[1]-}" == *[!$blank]* ]]; then
  stop_check "件名と本文の間に空行がありません。"
fi

command -v jq >/dev/null 2>&1 || stop_unknown "jq がありません。"
attribution="$(jq -er '.attribution.commit | select(type == "string" and . != "")' .claude/settings.json)" \
  || stop_unknown ".claude/settings.json の attribution.commit を読めませんでした。"
[[ "$attribution" != *$'\n'* ]] || stop_unknown "attribution.commit が 1 行ではありません。"

co_authors=()
for line in "${lines[@]}"; do
  # 余分な行を見逃さないよう、行頭の全角空白も飛ばして数える。比べる行の行頭は、削らない。
  trimmed="${line//"$wide"/ }"
  trimmed="${trimmed#"${trimmed%%[![:space:]]*}"}"
  if [[ "${trimmed,,}" == co-authored-by:* ]]; then
    co_authors+=("${line%"${line##*[!$blank]}"}")
  fi
done
if [ "${#co_authors[@]}" -ne 1 ] || [ "${co_authors[0]}" != "$attribution" ]; then
  echo "Co-Authored-By の行が、attribution.commit と同じ 1 行ではありません。" >&2
  echo "attribution.commit: $attribution" >&2
  echo "文面の行 (${#co_authors[@]} 行):" >&2
  [ "${#co_authors[@]}" -eq 0 ] || printf '%s\n' "${co_authors[@]}" >&2
  echo "何もステージしていません。" >&2
  exit 1
fi

# 帰属の行が trailer になるよう、位置も調べる。添字が 0 だと、直前の行の添字は -1 になり、
# 配列の最後の要素を指すので、先に添字を確かめる。
last=$((${#lines[@]} - 1))
while [ "$last" -gt 0 ] && [[ "${lines[last]}" != *[!$blank]* ]]; do
  last=$((last - 1))
done
if [ "$last" -lt 2 ] \
  || [ "${lines[last]%"${lines[last]##*[!$blank]}"}" != "$attribution" ] \
  || [[ "${lines[last - 1]}" == *[!$blank]* ]]; then
  echo "Co-Authored-By の行は、文面の最後の行に書き、直前に空行を置いてください。" >&2
  echo "attribution.commit: $attribution" >&2
  echo "何もステージしていません。" >&2
  exit 1
fi

# --- パス ---

# mapfile はコマンドの失敗を返さないので、wait で終了コードを見る。
mapfile -d '' -t index_files < <(git ls-files -z)
wait "$!" || stop_unknown "git ls-files が失敗しました。"
mapfile -d '' -t head_files < <(git ls-tree -r -z --name-only HEAD)
wait "$!" || stop_unknown "git ls-tree が失敗しました。"

for path in "$@"; do
  case "$path" in
    '') stop_check "空のパスがあります。" ;;
    /*) stop_check "絶対パスは渡せません: $path" ;;
  esac
  case "/$path/" in
    *//* | */./* | */../*) stop_check "パスに . か .. か空の要素があります (末尾の / を含む): $path" ;;
  esac

  # 途中にシンボリックリンクがあるパスは、作業ツリーにないものとして扱う。
  through_link=""
  parent="$path"
  while [[ "$parent" == */* ]]; do
    parent="${parent%/*}"
    [ ! -L "$parent" ] || through_link=1
  done

  present=""
  if [ -z "$through_link" ]; then
    if [ -L "$path" ]; then
      present=1
    elif [ -d "$path" ]; then
      stop_check "ディレクトリは渡せません: $path"
    elif [ -e "$path" ]; then
      present=1
    fi
  fi

  if [ -z "$present" ]; then
    # git add -N で載せて消したファイルは index にだけあるので、HEAD にもあることを確かめる。
    contains "$path" "${index_files[@]}" && contains "$path" "${head_files[@]}" \
      || stop_check "作業ツリーになく、追跡中のファイルでもありません: $path"
  elif ! contains "$path" "${index_files[@]}"; then
    # git 2.52.0 の check-ignore は GIT_LITERAL_PATHSPECS を受け付けないので、./ を付けて、
    # 先頭の : を pathspec の記号にしない。
    git check-ignore -q --no-index -- "./$path"
    rc=$?
    case "$rc" in
      0) stop_check "ignore されています: $path" ;;
      1) ;;
      *) stop_unknown "git check-ignore が失敗しました: $path" ;;
    esac
  fi

  # GIT_LITERAL_PATHSPECS は、コミットのフックに引き継がないよう、export せずに呼び出しごとに付ける。
  changed="$(GIT_LITERAL_PATHSPECS=1 git status --porcelain --untracked-files=all -- "$path")" \
    || stop_unknown "git status が失敗しました: $path"
  [ -n "$changed" ] || stop_check "変更がありません: $path"
done

index_before="$(git ls-files -s)" || stop_unknown "git ls-files が失敗しました。"

# --- ステージとコミット ---

# 実行の前に index が空だと確かめてあるので、今ステージされているものは、実行中に載った分である。
# それを index から戻して、終了コード 3 で終わる。作業ツリーは変えない。
fail_and_restore() {
  local staged index_after failed=""
  echo "$1" >&2
  mapfile -d '' -t staged < <(git diff --cached --name-only -z --no-renames)
  wait "$!" || failed=1
  if [ -z "$failed" ] && [ "${#staged[@]}" -gt 0 ]; then
    # git 2.52.0 の git restore --staged は、ファイルがディレクトリに変わったときに戻せないので、git reset を使う。
    GIT_LITERAL_PATHSPECS=1 git reset -q -- "${staged[@]}" || failed=1
  fi
  index_after="$(git ls-files -s)" || failed=1
  if [ -z "$failed" ] && [ "$index_after" = "$index_before" ]; then
    echo "index は実行の前の状態に戻しました。" >&2
  else
    echo "index を戻せませんでした。残っている状態 (git status --porcelain):" >&2
    git -c core.quotePath=false status --porcelain >&2 || echo "git status も失敗しました。" >&2
  fi
  exit 3
}

GIT_LITERAL_PATHSPECS=1 git add -- "$@" || fail_and_restore "git add が失敗しました。"

# ファイルとディレクトリが入れ替わったときなどに、渡していないパスが index で変わらないかを確かめる。
# --no-renames を付けないと、名前の変更の古いパスが出ない。
mapfile -d '' -t staged_files < <(git diff --cached --name-only -z --no-renames)
wait "$!" || fail_and_restore "git diff --cached が失敗しました。"
for path in "${staged_files[@]}"; do
  contains "$path" "$@" || fail_and_restore "渡していないパスがステージされました: $path"
done
# 改行の変換などで、変更があると出たファイルがステージされないことがあるので、逆向きも確かめる。
for path in "$@"; do
  contains "$path" "${staged_files[@]}" || fail_and_restore "渡したパスがステージされていません: $path"
done

# commit.cleanup の設定で # の行が消えないよう、--cleanup を指定する。
git commit -q --cleanup=whitespace -F - <<<"$message"
rc=$?
if [ "$rc" -ne 0 ]; then
  if ! head_after="$(git rev-parse --verify HEAD)"; then
    # コミットの有無が分からないまま index を戻すと、できたコミットと食い違うので、何も変えない。
    echo "git commit が終了コード $rc で終わり、HEAD も読めないので、コミットの有無が分かりません。" >&2
    echo "index は戻していません。git log と git status で確かめてください。" >&2
    exit 5
  fi
  [ "$head_after" != "$head_before" ] || fail_and_restore "git commit が失敗しました (終了コード $rc)。"
  echo "git commit は終了コード $rc で終わりましたが、HEAD は進んでいて、コミットはできています。" >&2
  echo "コミットの SHA: $head_after" >&2
  exit 4
fi

# --- 結果 ---

stop_after_commit() {
  echo "コミットはできていますが、$1" >&2
  exit 4
}

sha="$(git rev-parse --verify HEAD)" || stop_after_commit "SHA を読めませんでした。"
echo "コミットの SHA: $sha"
# 件数と一覧が食い違わないよう、一覧を 1 回だけ取り、同じ結果から数える。
files="$(git -c core.quotePath=false diff-tree --no-commit-id --name-status --no-renames -r "$sha")" \
  || stop_after_commit "ファイルの一覧を出せませんでした。"
file_lines=()
# 空の文字列を <<< で渡すと、空行 1 行になるので、数えない。
if [ -n "$files" ]; then
  mapfile -t file_lines <<<"$files" || stop_after_commit "ファイルの件数を数えられませんでした。"
fi
echo "コミットに入ったファイル (${#file_lines[@]} 件):"
[ -z "$files" ] || printf '%s\n' "$files" || stop_after_commit "ファイルの一覧を出せませんでした。"
echo "コミットメッセージ:"
git log -1 --format=%B "$sha" || stop_after_commit "コミットメッセージを出せませんでした。"
echo "残りの git status --porcelain:"
git -c core.quotePath=false status --porcelain || stop_after_commit "git status --porcelain が失敗しました。"
exit 0
