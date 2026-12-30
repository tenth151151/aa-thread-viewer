#!/usr/bin/env bash
# =============================================================
# list-tmp-evidence.sh
#   メインの作業ツリーの .tmp/ の下にある、一時ファイル (確認の証拠) のディレクトリを、
#   ブランチ名と照らして一覧にするスクリプト。/post-merge-cleanup の手順 1 で使う。
#   何も消さず、何も書き換えない (読むだけ)。
#
# 使い方:
#   bin/list-tmp-evidence.sh <PR の番号>
#   <PR の番号> は、数字だけ。マージした PR の番号で、ブランチ名 (headRefName) を
#   gh pr view で自分で取る。ブランチ名を引数にしないのは、git がドルの記号、バッククォート、
#   二重引用符を含む名前を許すので、呼び出す側が値を書き込まずに済むようにするため。
#   メインの作業ツリーは、git rev-parse --path-format=absolute --git-common-dir が返す
#   パスの 1 つ上のディレクトリ (どの worktree から実行しても同じ場所を指す)。
#
# 出力 (1 行に 1 つ):
#   証拠 (<照合>): <.tmp からの相対パス>[ [注意: …]]
#   対応するブランチなし: <.tmp からの相対パス>
#     開いている Issue: #<番号> (<.tmp からの相対パス>)
#     閉じた Issue: #<番号> (<相対パス>)
#     状態の分からない番号: #<番号> (<相対パス>)
#     番号なし: <相対パス>
#   ファイル (報告のみ): <パス>
#   .tmp がないときは、「.tmp がありません。」を出して終わる (終了コード 0)。
#
# Issue の番号の行 (字下げ 2 つ。「対応するブランチなし」の行のすぐ下に出す):
#   番号は、ディレクトリの名前 (パスの 1 段ごと) が、<数字>- で始まるか、名前の全体が
#   issue-<数字> のときの、その数字。ほかの形 (pr234-x、font-1.0 など) は番号とみなさない。
#   「対応するブランチなし」のディレクトリ自身と下の全階層に加えて、上の階層 (.tmp の下) の
#   番号も出す。上の階層の番号の相対パスは、そのディレクトリのもの。
#   「番号なし」は、自分にも上の階層にも番号がないディレクトリのうち、次のどちらかのもの。
#   - 下の階層にも番号がない。
#   - 直下に、ディレクトリ以外のもの (ファイル、リンクなど) がある。下の階層に番号があっても出す。
#     番号のないファイルが、下の番号の証拠と一緒に扱われないようにするため。
#   状態は gh issue view <番号> --json state で取る (同じ番号は 1 回だけ)。
#   OPEN は「開いている」、CLOSED と MERGED (番号が PR のとき) は「閉じた」、
#   それ以外 (gh の失敗、空、想定外の値、ない番号) は「状態の分からない」。
#
# 照合の仕方:
#   証拠のディレクトリは、.tmp/ からの相対パスが、ブランチ名と完全に一致するディレクトリ。
#   ブランチ名は、ローカルのブランチ、origin のブランチ、マージした PR の headRefName。
#   ブランチ名に / があるので、一致するのは、相対パスの先頭側 (自分か祖先)。
#   その下のサブディレクトリは、一致した親にまとめ、出さない。
#   <照合> は、どの照合で当たったか。次の組み合わせで出る。
#   - ローカル
#   - ローカル (リモートが消えた)  (git branch -vv で gone のブランチ)
#   - リモート
#   - マージ済み PR
#   [注意: …] は、マージ済み PR で当たったディレクトリで、ローカルか origin の同じ名前のブランチの
#   先頭が origin/main に入っていないときに付く。マージした PR のブランチ名を、
#   新しい作業に使い回しているおそれがあるため。
#   ファイルのない空のディレクトリも出す。外すのは、.tmp/retro-log とその下だけ
#   (feature/retro-log/x のようなブランチの下は外さない)。
#   どのブランチとも一致せず、ブランチ名の途中 (chore/ など) でもないディレクトリは、
#   いちばん上の 1 つだけを「対応するブランチなし」として出す。
#   .tmp/ の直下と、ブランチ名の途中のディレクトリの直下にあるファイルは、
#   「ファイル (報告のみ)」として出す。消す対象ではなく、ユーザーに報告するもの。
#
# 終了コード:
#   0  一覧を出した (.tmp がないときを含む)。Issue の状態を取れなかったときも、最後まで出して 0。
#   1  引数が違う、PR の番号が数字でない、ブランチ名を取れない、またはコマンドが失敗した。
#      .tmp の下のディレクトリを探す find が失敗したとき (読めないディレクトリがあるなど) も、
#      下の階層の番号を見落とすので、理由を出して、一覧を出さずに止まる。
#      「番号なし」のために直下を調べる find が失敗したときも、行を見落とさないよう、理由を出して
#      止まる。そのときは、途中までの行が出たあとのことがある。
#      git のコマンド (rev-parse と、ブランチの一覧を取る for-each-ref) が失敗したとき、
#      または rev-parse の結果が空のときも、理由を標準エラー出力に出して、一覧を出さずに止まる。
#      リモートのブランチがない (origin のブランチの一覧が空か HEAD だけ) のは、失敗ではない。
# =============================================================

if [ "$#" -ne 1 ]; then
  echo "使い方: bin/list-tmp-evidence.sh <PR の番号>" >&2
  exit 1
fi

# git rev-parse が失敗したときに、dirname が空の文字列から . を返して、今いるディレクトリの
# .tmp を相手に進まないよう、代入だけで失敗を見て、空のときも止める。
git_common_dir="$(git rev-parse --path-format=absolute --git-common-dir)" || { echo "git のディレクトリを取れませんでした。" >&2; exit 1; }
[ -n "$git_common_dir" ] || { echo "git のディレクトリが空でした。" >&2; exit 1; }
main="$(dirname "$git_common_dir")"
pr="$1"
case "$pr" in '' | *[!0-9]*) echo "PR の番号が数字ではありません。" >&2; exit 1 ;; esac
merged="$(gh pr view "$pr" --json headRefName -q .headRefName)" || exit 1
[ -n "$merged" ] || { echo "ブランチ名を取れませんでした。" >&2; exit 1; }
# パイプの前の git for-each-ref の失敗は、パイプの最後のコマンドの終了コードに隠れるので、
# 出力を先に変数に取って失敗を見てから、sed や grep に渡す。
local_branches="$(git for-each-ref --format='%(refname:lstrip=2)' refs/heads)" || { echo "ローカルのブランチの一覧を取れませんでした。" >&2; exit 1; }
gone_raw="$(git for-each-ref --format='%(upstream:track) %(refname:lstrip=2)' refs/heads)" || { echo "ローカルのブランチの追跡の状態を取れませんでした。" >&2; exit 1; }
gone_branches="$(printf '%s\n' "$gone_raw" | sed -n 's/^\[gone\] //p')"
remote_raw="$(git for-each-ref --format='%(refname:lstrip=3)' refs/remotes/origin)" || { echo "origin のブランチの一覧を取れませんでした。" >&2; exit 1; }
# grep -vx HEAD は、残る行がないと終了コード 1 を返す。リモートのブランチがないのはふつうの結果なので、失敗にしない。
remote_branches="$(printf '%s\n' "$remote_raw" | grep -vx HEAD)" || true
all_branches="$(printf '%s\n%s\n%s\n' "$local_branches" "$remote_branches" "$merged")"
# 変数 p のパスが、各一覧のブランチ名と完全に一致するかを調べる関数 (引数を取らない)。
is_gone() { printf '%s\n' "$gone_branches" | grep -Fxq -- "$p"; }
is_local() { printf '%s\n' "$local_branches" | grep -Fxq -- "$p"; }
is_remote() { printf '%s\n' "$remote_branches" | grep -Fxq -- "$p"; }
# 変数 all_branches のブランチ名のどれかが、変数 prefix で始まるかを調べる関数。
has_branch_under() { local x; while IFS= read -r x; do case "$x" in "$prefix"*) return 0 ;; esac; done <<< "$all_branches"; return 1; }
# 変数 name のディレクトリ名から Issue の番号を読み取り、変数 number に入れる関数。番号がなければ空にする。
read_number() {
  number=""
  if [[ "$name" =~ ^([0-9]+)- ]]; then number="${BASH_REMATCH[1]}"
  elif [[ "$name" =~ ^issue-([0-9]+)$ ]]; then number="${BASH_REMATCH[1]}"; fi
}
# 変数 number の Issue の状態を、変数 state (open、closed、unknown) に入れる関数。
# 問い合わせた結果は state_cache に残すので、$( ) の中では呼ばない。
# gh は、呼び出し元のループの標準入力を読まないようにする。
state_cache=" "
issue_state() {
  case "$state_cache" in
    *" $number:open "*) state=open; return ;;
    *" $number:closed "*) state=closed; return ;;
    *" $number:unknown "*) state=unknown; return ;;
  esac
  local raw
  raw="$(gh issue view "$number" --json state -q .state < /dev/null)" || raw=""
  case "$raw" in
    OPEN) state=open ;;
    CLOSED | MERGED) state=closed ;;
    *) state=unknown ;;
  esac
  state_cache="$state_cache$number:$state "
}
# パスのどこかの段に番号があるときに当たる正規表現。
number_in_path='(^|/)([0-9]+-|issue-[0-9]+(/|$))'
# 変数 path のディレクトリ自身、上の階層、下の階層のどれかに、番号があるかを調べる関数。
has_number_around() {
  local x
  while IFS= read -r x; do
    case "$x" in "$path" | "$path/"*) [[ "$x" =~ $number_in_path ]] && return 0 ;; esac
  done <<< "$dirs"
  return 1
}
# 変数 d のディレクトリと、その上と下の階層について、番号の行を出す関数。
print_issues() {
  local q x paths="$d" name
  q="$d"
  while [ "$q" != "${q%/*}" ]; do q="${q%/*}"; paths="$q"$'\n'"$paths"; done
  while IFS= read -r x; do case "$x" in "$d/"*) paths="$paths"$'\n'"$x" ;; esac; done <<< "$dirs"
  while IFS= read -r path; do
    name="${path##*/}"
    read_number
    if [ -n "$number" ]; then
      issue_state
      case "$state" in
        open) echo "  開いている Issue: #$number ($path)" ;;
        closed) echo "  閉じた Issue: #$number ($path)" ;;
        *) echo "  状態の分からない番号: #$number ($path)" ;;
      esac
    else
      # 上の階層は、番号なしの行の対象にしない。
      case "$path" in
        "$d" | "$d/"*)
          if ! has_number_around; then
            echo "  番号なし: $path"
          elif ! [[ "$path" =~ $number_in_path ]]; then
            # 下の階層にだけ番号があるときは、直下にディレクトリ以外のものがあれば出す。
            direct="$(find "./$path" -mindepth 1 -maxdepth 1 ! -type d -print -quit)" || { echo "直下のファイルを調べられませんでした: $path" >&2; exit 1; }
            [ -z "$direct" ] || echo "  番号なし: $path"
          fi
          ;;
      esac
    fi
  done <<< "$paths"
}
[ -d "$main/.tmp" ] || { echo ".tmp がありません。"; exit 0; }
cd "$main/.tmp" || exit 1
# find の失敗がパイプに隠れないよう、何かを出す前に、代入で終了コードを見る。
found="$(find . -mindepth 1 -type d)" || { echo ".tmp の下のディレクトリを探せませんでした。" >&2; exit 1; }
# retro-log は、先頭の 1 つだけを外す。grep は、残る行がないと終了コード 1 を返すので、失敗にしない。
dirs="$(printf '%s\n' "$found" | sed 's|^\./||' | { grep -v -e '^retro-log$' -e '^retro-log/' || true; } | sort)" || { echo "ディレクトリの一覧を整えられませんでした。" >&2; exit 1; }
# .tmp 直下のファイルは、報告のみとして出す。
find . -mindepth 1 -maxdepth 1 -type f | sed 's|^\./||; s|^|ファイル (報告のみ): |'
while IFS= read -r d; do
  # 結果が空でも <<< は空行を 1 行渡すので、飛ばす。
  [ -n "$d" ] || continue
  # 自分か祖先のパスが、ブランチ名と完全に一致するかを調べる。
  p="$d"; hit=""
  while :; do
    label=""
    if is_gone; then label="ローカル (リモートが消えた)"
    elif is_local; then label="ローカル"; fi
    is_remote && label="$label${label:+ と }リモート"
    [ "$p" = "$merged" ] && label="$label${label:+ と }マージ済み PR"
    if [ -n "$label" ]; then hit="$p"; break; fi
    case "$p" in */*) p="${p%/*}" ;; *) break ;; esac
  done
  if [ -n "$hit" ]; then
    # 祖先が一致したものは、親にまとめて出さない。
    if [ "$hit" = "$d" ]; then
      note=""
      if [ "$d" = "$merged" ]; then
        # 名前を使い回した新しい作業は、先頭が origin/main に入っていない。
        for ref in "refs/heads/$d" "refs/remotes/origin/$d"; do
          if git rev-parse -q --verify "$ref" > /dev/null && ! git merge-base --is-ancestor "$ref" origin/main; then
            note="$note [注意: $ref の先頭が origin/main に入っていません。名前を使い回した新しい作業のおそれがあります]"
          fi
        done
      fi
      echo "証拠 ($label): $d$note"
    fi
    continue
  fi
  # ブランチ名の途中のディレクトリは、直下のファイルだけを出す。
  prefix="$d/"
  if has_branch_under; then
    find "$d" -mindepth 1 -maxdepth 1 -type f | sed 's|^|ファイル (報告のみ): |'
    continue
  fi
  # 一致せず、途中でもないものは、いちばん上の 1 つだけを出す。
  parent="${d%/*}"
  prefix="$parent/"
  if [ "$parent" = "$d" ] || has_branch_under; then
    echo "対応するブランチなし: $d"
    print_issues
  fi
done <<< "$dirs"
exit 0
