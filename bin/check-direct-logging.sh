#!/usr/bin/env bash
# =============================================================
# check-direct-logging.sh
#   アプリのコードが、ログを直接出していないかを調べるスクリプト。
#   ログは logcat { } で書き、debuggable でないビルドでは WARN 以上だけを出すようにしている。直接の出力は、
#   この絞り込みを通らないため。決まりは .claude/rules/architecture.md の「ログ」の節にある。
#   app/src/ の下の .kt と .java から、次のものを探す。
#   - android.util.Log (完全な名前。直後が英数字と _ のものは除く)。
#   - android.util.* (まとめての import)。
#   - print、println、System.out、System.err、printStackTrace (前後が英数字と _ でないもの)。
#
# 使い方:
#   bin/check-direct-logging.sh
#   引数は取らない。どこから実行しても、スクリプトのあるリポジトリを調べる。
#
# 終了コード:
#   0  直接の出力は見つからなかった。
#   1  直接の出力が見つかった。場所と直し方を標準エラー出力に出す。
#   2 以上  git か grep が失敗した、git のリポジトリの外で実行した、調べるファイルが 1 つもない、
#           例外のファイルがない、またはスクリプトが予期しない理由で止まった。
#           結果は分からないので、問題なしとは扱わない。
#
# ※ テストのソースセット (app/src/ の下の test、androidTest と、その後ろに大文字で始まる語が続く名前の
#    ディレクトリ。testDebug や testFixtures など) は調べない。
# ※ 例外は、下の allowed のファイルだけで、パスが完全に一致するものだけを外す。そのファイルがないとき
#    (消した、移動した、名前を変えた) は、終了コード 2 で止める。例外の指定が古いまま残らないようにするため。
# ※ git で管理しているファイルと、まだ追跡していないファイルを調べる (.gitignore されたファイルは除く)。
#    存在しないファイルは飛ばす。
# ※ 行ごとの文字の検査なので、見つけすぎることがある。コメントや文字列の中に書いた語 (英単語の print など) も当たる。
#    同じ名前の自分の関数や変数 (print、println など) と、import java.lang.System.out のような import の行も当たる。
# ※ 次のものは見つけられない。
#    - 名前を行に分けて書いたもの、バッククォートで囲んで書いたもの (android.util.`Log` など)。
#    - 上の語を使わない出力 (参照の System::out、Thread.dumpStack()、
#      java.io.FileOutputStream(java.io.FileDescriptor.out) などへの書き込み、
#      Throwable.stackTraceToString の結果を別の形で出すもの、ほかのログのライブラリなど)。
#    - app/src/ の外のコードと、ライブラリが出すログ。
# ※ ファイルは書き換えない。
# ※ CI と、git の pre-push のフック (.githooks/pre-push) から呼ばれる。
# =============================================================

set -euo pipefail

# 予期しない失敗で止まるときも、終了コードを 2 以上にそろえる。
# 1 は「見つかった」専用なので、失敗と区別できなくなるのを防ぐ。
# メッセージは標準エラー出力に出す。リダイレクトは左から順に効くので、先に >&2 で
# 標準出力を標準エラー出力へ向けてから、2>/dev/null で echo 自身のエラーだけを捨てる。
trap 'rc=$?; echo "[check-direct-logging] 予期しないエラーで終了しました (終了コード: $rc)。" >&2 2>/dev/null || true; if [ "$rc" -ge 2 ]; then exit "$rc"; fi; exit 2' ERR

# バイト列で調べるので、locale に左右されないようにする。
export LC_ALL=C

# cd が CDPATH に左右されないようにする。
unset CDPATH

# 標準エラー出力が端末のときだけ色を付ける。
if [ -t 2 ]; then
  prefix=$'\033[1;31m[check-direct-logging]\033[0m'
else
  prefix='[check-direct-logging]'
fi

# どこから実行しても、スクリプトのあるリポジトリ全体を同じ範囲で調べる。
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"

# 直接の出力を許すファイル。想定していない例外は、debuggable でないビルドでも残すため。
allowed='app/src/main/kotlin/io/github/tenth151151/aathreadviewer/log/AndroidUnknownErrorLog.kt'

# 対象のファイルの一覧を、いったんファイルに受ける。
# パイプやプロセス置換にすると、git の失敗が握りつぶされるため。
list_file="$(mktemp)"
trap 'rm -f "$list_file"' EXIT

rc=0
# マージの衝突中は、--cached が同じパスをステージごとに出すので、--deduplicate で 1 回にする。
git -C "$root" ls-files -z --deduplicate --cached --others --exclude-standard -- ':(glob)app/src/**/*.kt' ':(glob)app/src/**/*.java' >"$list_file" || rc=$?
if [ "$rc" -ne 0 ]; then
  echo "$prefix git ls-files が失敗しました (終了コード: $rc)。" >&2
  # 1 は「見つかった」専用なので、2 未満なら 2 にする。
  if [ "$rc" -lt 2 ]; then
    rc=2
  fi
  exit "$rc"
fi

pattern='(^|[^A-Za-z0-9_])(android\.util\.Log|print|println|System\.out|System\.err|printStackTrace)([^A-Za-z0-9_]|$)|android\.util\.\*'

found=0
checked=0
allowed_seen=0
while IFS= read -r -d '' rel; do
  case "$rel" in
    app/src/test/* | app/src/test[A-Z]*/* | app/src/androidTest/* | app/src/androidTest[A-Z]*/*) continue ;;
  esac
  path="$root/$rel"
  # 削除済みでまだ index に残るファイルなどは、調べない。
  [ -f "$path" ] || continue
  checked=$((checked + 1))
  if [ "$rel" = "$allowed" ]; then
    allowed_seen=1
    continue
  fi
  # grep は、見つからないと 1、失敗すると 2 以上を返す。-a は、NUL を含むファイルも行で調べるため。
  rc=0
  hits="$(grep -a -n -E -e "$pattern" -- "$path")" || rc=$?
  if [ "$rc" -eq 1 ]; then
    continue
  elif [ "$rc" -ne 0 ]; then
    echo "$prefix grep が失敗しました (終了コード: $rc)。" >&2
    exit 2
  fi
  if [ "$found" -eq 0 ]; then
    echo "$prefix ログを直接出す書き方が見つかりました。" >&2
    found=1
  fi
  while IFS= read -r line; do
    echo "  $rel:$line" >&2
  done <<<"$hits"
done <"$list_file"

# 調べる相手がないまま、問題なしにしない。
if [ "$checked" -eq 0 ]; then
  echo "$prefix app/src/ の下に、調べる .kt と .java が 1 つもありません。" >&2
  exit 2
fi
if [ "$allowed_seen" -eq 0 ]; then
  echo "$prefix 例外のファイルがありません: $allowed" >&2
  echo "$prefix 移動したか名前を変えたときは、このスクリプトの allowed を直してください。" >&2
  exit 2
fi

if [ "$found" -ne 0 ]; then
  echo "$prefix 直し方: ログは logcat { \"…\" } で書きます。想定していない例外は UnknownErrorLog に渡します。" >&2
  echo "$prefix 決まりは、.claude/rules/architecture.md の「ログ」の節にあります。" >&2
  exit 1
fi
exit 0
