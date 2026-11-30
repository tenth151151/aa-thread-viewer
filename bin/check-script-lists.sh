#!/usr/bin/env bash
# =============================================================
# check-script-lists.sh
#   bin/ の検査のスクリプトを名前で並べている場所が、CI の並びとそろっているかを調べるスクリプト。
#   正とする並びは、.github/workflows/ci.yml の「run: bash bin/<名前>.sh」の行を、出てくる順に
#   取り出したもの (このスクリプト自身の名前は除く。名前は check- で始まるものに限らない)。
#   ci.yml の、YAML のコメントでない行のうち、bin/ のあとに英数字と _ と - だけの <名前> と .sh が続き、その直後が行末か、英数字と _ と - 以外の文字であるものを含む行は、
#   すべて「run: bash bin/<名前>.sh」だけの 1 行 (行頭の字下げと行末の空白は許す) でなければならない。
#   その形でない行があるときは、黙って捨てずに、行番号つきで出して終了コード 2 で止める。
#   次の 7 つの場所から取り出した名前の並びが、正の並びと順番まで同じかを比べる。
#   - .githooks/pre-push の「for script in」の行 (コマンドの並び)。
#   - .githooks/pre-push の、検査を飛ばすことを知らせる log の行 (文の中の並び)。
#   - README.md の「CI と同じ確認をする」のコードブロック (コマンドの並び)。
#   - .claude/skills/pre-pr-check/SKILL.md の手順 1 の最初のコードブロック (コマンドの並び)。
#   - .claude/skills/tdd/SKILL.md の「コミットの前に」の最初のコードブロック (コマンドの並び)。
#   - .claude/skills/tdd/SKILL.md の「- コミットの前:」の行 (文の中の並び)。
#   - .claude/rules/writing-style.md の「- pre-push のフックは、」の行 (文の中の並び)。
#   比べる単位は、ブロックか行である。ファイル全体に名前があるかどうかでは比べない。
#   目印は、行の書き出しの文字列で探す。行番号では探さない。
#   コマンドの並び (コードブロック) では、「bash bin/」で始まる行を、すべて名前として取り出す。
#   その行は「bash bin/<名前>.sh」のあとに、空白と # で始まる行末のコメントだけが続く形でなければならない。
#   その形でない行 (&& でつないだ行、引数つきの行など) があるときは、終了コード 2 で止める。
#   文の中の並びでは、行の中の <名前>.sh (.sh の直後が英数字か _ のものは除く) のうち、名前が check- で始まるものか、正の並びに入っているものを、
#   出てくる順に取り出す (検査でない .devcontainer/bin/post-create.sh などを拾わないため)。
#   check- で始まらず、ci.yml から外した名前が文の中に残っていても、見つけられない。
#
# 使い方:
#   bin/check-script-lists.sh
#   引数は取らない。どこから実行しても、スクリプトのあるリポジトリを調べる。
#
# 終了コード:
#   0  すべての場所が、正の並びと同じだった。
#   1  正の並びと違う場所があった。場所と、正の並びと取り出した並びを標準エラー出力に出す。
#   2 以上  ファイルがない、目印の行が見つからないか複数ある、コードブロックが閉じていないか、その前に見出しが来て見つからない、
#           ci.yml かコードブロックに、決まった形でない行がある、
#           またはスクリプトが予期しない理由で止まった。結果は分からないので、問題なしとは扱わない。
#
# ※ 新しい検査を足したり外したりするときは、ci.yml の並びを直し、比べる場所の並びもそろえる。
# ※ 並べる場所を増やすときは、このスクリプトの比べる場所の一覧も足す。
# ※ 名前の並びだけを比べる。並べた名前のスクリプトが bin/ にあるかは調べない。
# ※ 日本語の説明だけで並べた行 (README の説明の文など) は比べない。
# ※ ファイルは書き換えない。
# ※ CI から呼ばれる。git の pre-push のフック (.githooks/pre-push) からは呼ばれない。
# =============================================================

set -euo pipefail
# 関数の中で失敗したときも、ERR の trap を動かす。
set -E

# 予期しない失敗で止まるときも、終了コードを 2 以上にそろえる。
# 1 は「そろっていない」専用なので、失敗と区別できなくなるのを防ぐ。
# メッセージは標準エラー出力に出す。リダイレクトは左から順に効くので、先に >&2 で
# 標準出力を標準エラー出力へ向けてから、2>/dev/null で echo 自身のエラーだけを捨てる。
trap 'rc=$?; echo "[check-script-lists] 予期しないエラーで終了しました (終了コード: $rc)。" >&2 2>/dev/null || true; if [ "$rc" -ge 2 ]; then exit "$rc"; fi; exit 2' ERR

# バイト列で調べるので、locale に左右されないようにする。
export LC_ALL=C

# cd が CDPATH に左右されないようにする。
unset CDPATH

# 標準エラー出力が端末のときだけ色を付ける。
if [ -t 2 ]; then
  prefix=$'\033[1;31m[check-script-lists]\033[0m'
else
  prefix='[check-script-lists]'
fi

# どこから実行しても、スクリプトのあるリポジトリを同じ範囲で調べる。
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"

# ファイルから、名前の並びを 1 行に 1 つずつ取り出す。
# 引数は、ファイル、種類 (line、block-in、block-after)、目印の文字列、メッセージに出すファイルの名前。
#   line         目印で始まる行 1 つから、<名前>.sh (.sh の直後が英数字か _ のものは除く) のうち、名前が check- で始まるものか、正の並びに入っているものを、
#                出てくる順に取り出す。
#   block-in     目印の行の次から、次のコードブロックの区切りまでの、bash bin/<名前>.sh の行を取り出す。
#                目印の行は、コードブロックの中にある。
#   block-after  目印の行のあとの最初のコードブロックの中の、bash bin/<名前>.sh の行を取り出す。コードブロックの前に見出しの行 (# で始まる行) が来たときは、見つからないものとして扱う。
# 目印は、行頭の空白を除いた行の書き出しと一致する、固定の文字列で探す。
# 目印の行がちょうど 1 つでないときは終了コード 3、コードブロックが閉じていないか見つからないときは 4 で終わる。
# コードブロックの中の「bash bin/」で始まる行が、決まった形でないときは、その行を標準エラー出力に出して 6 で終わる。
extract() {
  MARKER="$3" LISTED="$expected" REL="$4" PREFIX="$prefix" awk -v kind="$2" '
    function strip(s) { sub(/^[ \t]+/, "", s); return s }
    function listed(n) { return index(" " listed_names " ", " " n " ") > 0 }
    BEGIN {
      marker = ENVIRON["MARKER"]; listed_names = ENVIRON["LISTED"]
      hits = 0; state = 0; bad = 0
    }
    {
      line = strip($0)
      if (state == 0) {
        if (index(line, marker) == 1) {
          hits++
          if (hits == 1) {
            if (kind == "line") {
              rest = line
              while (match(rest, /[A-Za-z0-9_-]+\.sh/)) {
                n = substr(rest, RSTART, RLENGTH)
                c = substr(rest, RSTART + RLENGTH, 1)
                if (c !~ /[A-Za-z0-9_]/ && (index(n, "check-") == 1 || listed(n))) { print n }
                rest = substr(rest, RSTART + RLENGTH)
              }
              state = 9
            } else if (kind == "block-in") {
              state = 2
            } else {
              state = 1
            }
          }
        }
        next
      }
      if (state == 9) {
        if (index(line, marker) == 1) { hits++ }
        next
      }
      if (index(line, marker) == 1) { hits++; next }
      if (state == 1) {
        if (index(line, "```") == 1) { state = 2 }
        else if (index(line, "#") == 1) { state = 8 }
        next
      }
      if (state == 2) {
        if (index(line, "```") == 1) { state = 3; next }
        if (index(line, "bash bin/") == 1) {
          if (match(line, /^bash bin\/[A-Za-z0-9_-]+\.sh([ \t]+#.*)?[ \t]*$/)) {
            match(line, /^bash bin\/[A-Za-z0-9_-]+\.sh/)
            print substr(line, 10, RLENGTH - 9)
          } else {
            print ENVIRON["PREFIX"] " " ENVIRON["REL"] ":" NR ": コードブロックの bash bin/ の行が、bash bin/<名前>.sh のあとにコメントだけが続く形ではありません: " $0 > "/dev/stderr"
            bad = 1
          }
        }
        next
      }
    }
    END {
      if (bad) { exit 6 }
      if (hits != 1) { exit 3 }
      if (kind != "line" && state != 3) { exit 4 }
    }
  ' "$1"
}

# 場所ごとの結果を入れる。
mismatch=0

# 1 つの場所を調べる。引数は、ファイル (リポジトリのルートからの相対)、種類、目印、場所の説明。
check_place() {
  local rel="$1" kind="$2" marker="$3" desc="$4" path rc=0 out got
  path="$root/$rel"
  if [ ! -f "$path" ]; then
    echo "$prefix ファイルが見つかりません: $rel" >&2
    exit 2
  fi
  out="$(extract "$path" "$kind" "$marker" "$rel")" || rc=$?
  if [ "$rc" -eq 3 ]; then
    echo "$prefix $rel で、目印の行がちょうど 1 つ見つかりませんでした (目印: $marker)。" >&2
    exit 2
  elif [ "$rc" -eq 4 ]; then
    echo "$prefix $rel で、目印のあとのコードブロックが見つからないか、閉じていません (目印: $marker)。" >&2
    exit 2
  elif [ "$rc" -eq 6 ]; then
    exit 2
  elif [ "$rc" -ne 0 ]; then
    echo "$prefix $rel の名前の取り出しが失敗しました (終了コード: $rc)。" >&2
    exit 2
  fi
  got="$(printf '%s\n' "$out" | tr '\n' ' ')"
  got="${got% }"
  if [ "$got" != "$expected" ]; then
    mismatch=1
    echo "$prefix $rel の${desc}が、CI の並びと違います。" >&2
    echo "  CI の並び: $expected" >&2
    echo "  取り出した並び: $got" >&2
  fi
}

ci_rel=".github/workflows/ci.yml"
ci_path="$root/$ci_rel"
if [ ! -f "$ci_path" ]; then
  echo "$prefix ファイルが見つかりません: $ci_rel" >&2
  exit 2
fi

# 正の並び。run の行から名前を取り出す。自分自身の名前は除く。
# YAML のコメントでない行のうち、bin/ のあとに英数字と _ と - だけの <名前> と .sh が続き、その直後が行末か、英数字と _ と - 以外の文字であるものを含む行は、
# 「run: bash bin/<名前>.sh」だけの行でなければならない。そうでない行は、行番号つきで出して 5 で終わる。
rc=0
expected="$(PREFIX="$prefix" REL="$ci_rel" awk '
  BEGIN { bad = 0 }
  {
    line = $0
    sub(/^[ \t]+/, "", line)
    if (index(line, "#") == 1) { next }
    if (line !~ /bin\/[A-Za-z0-9_-]+\.sh$/ && line !~ /bin\/[A-Za-z0-9_-]+\.sh[^A-Za-z0-9_-]/) { next }
    if (match(line, /^run: bash bin\/[A-Za-z0-9_-]+\.sh[ \t]*$/)) {
      n = line
      sub(/^run: bash bin\//, "", n)
      sub(/[ \t]+$/, "", n)
      if (n != "check-script-lists.sh") { print n }
    } else {
      print ENVIRON["PREFIX"] " " ENVIRON["REL"] ":" NR ": bin/ のスクリプトを含む行が、run: bash bin/<名前>.sh だけの 1 行ではありません: " $0 > "/dev/stderr"
      bad = 1
    }
  }
  END { if (bad) { exit 5 } }
' "$ci_path" | tr '\n' ' ')" || rc=$?
if [ "$rc" -ne 0 ]; then
  if [ "$rc" -ne 5 ]; then
    echo "$prefix $ci_rel の名前の取り出しが失敗しました (終了コード: $rc)。" >&2
  fi
  exit 2
fi
expected="${expected% }"
if [ -z "$expected" ]; then
  echo "$prefix $ci_rel から、検査の並びを取り出せませんでした。" >&2
  exit 2
fi

check_place ".githooks/pre-push" line "for script in " "「for script in」の行"
check_place ".githooks/pre-push" line 'log "全角の丸括弧の検査' "検査を飛ばすことを知らせる log の行"
check_place "README.md" block-in "# CI と同じ確認をする" "「CI と同じ確認」のコードブロック"
check_place ".claude/skills/pre-pr-check/SKILL.md" block-after "## 1. 状態を確認する" "手順 1 のコードブロック"
check_place ".claude/skills/tdd/SKILL.md" block-after "## コミットの前に" "「コミットの前に」のコードブロック"
check_place ".claude/skills/tdd/SKILL.md" line "- コミットの前:" "「コミットの前:」の行"
check_place ".claude/rules/writing-style.md" line '- pre-push のフックは、`core.hooksPath` が' "「pre-push のフックは、」の行"

if [ "$mismatch" -ne 0 ]; then
  echo "$prefix 検査の並びは、$ci_rel の run の行を正として、順番までそろえます。" >&2
  exit 1
fi
exit 0
