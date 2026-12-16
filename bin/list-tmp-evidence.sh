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
#   ファイル (報告のみ): <パス>
#   .tmp がないときは、「.tmp がありません。」を出して終わる (終了コード 0)。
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
#   0  一覧を出した (.tmp がないときを含む)。
#   1  引数が違う、PR の番号が数字でない、ブランチ名を取れない、またはコマンドが失敗した。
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
[ -d "$main/.tmp" ] || { echo ".tmp がありません。"; exit 0; }
cd "$main/.tmp" || exit 1
# .tmp 直下のファイルは、報告のみとして出す。
find . -mindepth 1 -maxdepth 1 -type f | sed 's|^\./||; s|^|ファイル (報告のみ): |'
# retro-log は、先頭の 1 つだけを外す。
find . -mindepth 1 -type d | sed 's|^\./||' | grep -v -e '^retro-log$' -e '^retro-log/' | sort | while IFS= read -r d; do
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
  fi
done
