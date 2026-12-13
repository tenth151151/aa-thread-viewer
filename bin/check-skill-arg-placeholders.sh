#!/usr/bin/env bash
# =============================================================
# check-skill-arg-placeholders.sh
#   スキルの本文に、引数の置き換えの対象になる書き方が入っていないかを調べるスクリプト。
#   Claude Code は、スキルを引数つきで呼ぶと、SKILL.md の本文の次の書き方を、渡した引数の語に
#   置き換える (公式の Skills のページの「Available string substitutions」の見出しの下)。
#   シェルや awk のコマンドがこの書き方を含むと、引数つきで呼んだときに壊れる。
#   - ドルの記号のあとに数字が続くもの (シェルの位置の引数、awk のフィールドの指定など)。
#   - ドルの記号のあとに ARGUMENTS が続くもの ($ARGUMENTS[0] の形を含む)。
#   引数つきで呼んだとき、コードブロックの中の書き方が置き換わるのを観察している
#   (Claude Code 2.1.332)。公式のページには、コードブロックの中のことは直接書かれていない。
#
# 使い方:
#   bin/check-skill-arg-placeholders.sh
#   引数は取らない。どこから実行しても、スクリプトのあるリポジトリ全体を調べる。
#
# 終了コード:
#   0  対象の書き方は見つからなかった。
#   1  対象の書き方が見つかった。場所と直し方を標準エラー出力に出す。
#   2 以上  git が失敗した、git のリポジトリの外で実行した、またはスクリプトが
#           予期しない理由で止まった。結果は分からないので、問題なしとは扱わない。
#
# ※ .claude/commands/ の下のファイルは調べない。そこにファイルを置くときは、検査の対象を見直す (コマンドのファイルも置き換わるかは確かめていない)。
# ※ 対象は .claude/skills/ の下のすべての SKILL.md。git で管理しているファイルと、
#    まだ追跡していないファイルを調べる (.gitignore されたファイルは除く)。
#    存在しないファイルは飛ばす。
# ※ 前にバックスラッシュがあっても見つける。バックスラッシュで逃がすと、引数なしで呼んだときに
#    バックスラッシュが残るかを確かめていないため、逃がす書き方は使わない。
# ※ frontmatter の arguments で宣言した名前 (ドルの記号のあとに名前が続く書き方) は調べない。
#    今は、どの SKILL.md にも arguments がない。
# ※ ドルの記号、波括弧、数字の形 (${1} など) は調べない。公式の Skills のページの「Available string
#    substitutions」の見出しの下に、その形が載っていないため。置き換わるかは確かめていない。
# ※ わざと引数を使うスキルを作るときは、この検査を直す前に、ユーザーに相談する。
# ※ ファイルは書き換えない。
# ※ CI と、git の pre-push のフック (.githooks/pre-push) から呼ばれる。
# =============================================================

set -euo pipefail

# 予期しない失敗で止まるときも、終了コードを 2 以上にそろえる。
# 1 は「見つかった」専用なので、失敗と区別できなくなるのを防ぐ。
# メッセージは標準エラー出力に出す。リダイレクトは左から順に効くので、先に >&2 で
# 標準出力を標準エラー出力へ向けてから、2>/dev/null で echo 自身のエラーだけを捨てる。
trap 'rc=$?; echo "[check-skill-arg-placeholders] 予期しないエラーで終了しました (終了コード: $rc)。" >&2 2>/dev/null || true; if [ "$rc" -ge 2 ]; then exit "$rc"; fi; exit 2' ERR

# バイト列で調べるので、locale に左右されないようにする。
export LC_ALL=C

# cd が CDPATH に左右されないようにする。
unset CDPATH

# 標準エラー出力が端末のときだけ色を付ける。
if [ -t 2 ]; then
  prefix=$'\033[1;31m[check-skill-arg-placeholders]\033[0m'
else
  prefix='[check-skill-arg-placeholders]'
fi

# どこから実行しても、スクリプトのあるリポジトリ全体を同じ範囲で調べる。
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"

# 対象のファイルの一覧を、いったんファイルに受ける。
# パイプやプロセス置換にすると、git の失敗が握りつぶされるため。
list_file="$(mktemp)"
trap 'rm -f "$list_file"' EXIT

rc=0
# マージの衝突中は、--cached が同じパスをステージごとに出すので、--deduplicate で 1 回にする。
git -C "$root" ls-files -z --deduplicate --cached --others --exclude-standard -- ':(glob).claude/skills/**/SKILL.md' >"$list_file" || rc=$?
if [ "$rc" -ne 0 ]; then
  echo "$prefix git ls-files が失敗しました (終了コード: $rc)。" >&2
  # 1 は「見つかった」専用なので、2 未満なら 2 にする。
  if [ "$rc" -lt 2 ]; then
    rc=2
  fi
  exit "$rc"
fi

# ドルの記号のあとに、数字か ARGUMENTS が続くもの。
pattern='[$]([0-9]|ARGUMENTS)'

found=0
while IFS= read -r -d '' rel; do
  path="$root/$rel"
  # 削除済みでまだ index に残るファイルなどは、調べない。
  [ -f "$path" ] || continue
  # grep は、見つからないと 1、失敗すると 2 以上を返す。
  rc=0
  hits="$(grep -n -E -e "$pattern" -- "$path")" || rc=$?
  if [ "$rc" -eq 1 ]; then
    continue
  elif [ "$rc" -ne 0 ]; then
    echo "$prefix grep が失敗しました (終了コード: $rc)。" >&2
    exit 2
  fi
  if [ "$found" -eq 0 ]; then
    echo "$prefix 引数の置き換えの対象になる書き方が、スキルの本文に見つかりました。" >&2
    found=1
  fi
  while IFS= read -r line; do
    echo "  $rel:$line" >&2
  done <<<"$hits"
done <"$list_file"

if [ "$found" -ne 0 ]; then
  echo "$prefix スキルを引数つきで呼ぶと、この書き方は渡した引数の語に置き換わり、コマンドが壊れます。" >&2
  echo "$prefix 直し方: シェルの位置の引数を使わず、変数を読む形にします。awk はフィールドの指定を使わない形にします。" >&2
  echo "$prefix 例は、.claude/skills/emulator-check/SKILL.md の evidence_path と、.claude/skills/post-merge-cleanup/SKILL.md の手順 1 です。" >&2
  echo "$prefix わざと引数を使うスキルを作るときは、この検査を直す前に、ユーザーに相談してください。" >&2
  exit 1
fi
exit 0
