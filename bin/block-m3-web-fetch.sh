#!/usr/bin/env bash
# =============================================================
# block-m3-web-fetch.sh
#   m3.material.io を WebFetch で読む前に止め、代わりの資料を理由として返すスクリプト。
#   Claude Code の PreToolUse (WebFetch) のフックで使う。
#   m3.material.io は、WebFetch で読むと本文が取れないためである (docs/architecture-sources.md)。
#
# 使い方:
#   bin/block-m3-web-fetch.sh
#   フックの入力 (JSON) を標準入力で受け取り、tool_input.url のホストを調べる。
#
# 終了コード:
#   0  止めない。
#   2  止める。ホストが m3.material.io のときだけで、理由を標準エラー出力に出す。
#
# ※ ほかの URL のほか、入力が読めないときと jq がないときも、止めない。
#    止め漏れても、タイトルだけが返るだけなので、読めないときは通す側に倒す。
# =============================================================

input=$(cat)
command -v jq >/dev/null 2>&1 || exit 0
url=$(printf '%s' "$input" | jq -r '.tool_input.url | strings' 2>/dev/null) || exit 0

host=${url,,}
case $host in
  http://* | https://*) host=${host#*://} ;;
  *) host= ;;
esac
# パス、クエリ、フラグメント、ユーザー情報、ポート、末尾のドットを落とす。
host=${host%%[/?#\\]*}
host=${host##*@}
host=${host%%:*}
host=${host%.}

if [ "$host" = m3.material.io ]; then
  echo "m3.material.io は WebFetch で本文が取れず、タイトルだけになります。代わりに https://raw.githubusercontent.com/material-components/material-components-android/master/docs/components/<ファイル名>.md を読んでください。ファイル名はコンポーネント名と違うことがあります (例: バッジは BadgeDrawable.md、リストは List.md、Snackbar は Snackbar.md)。詳しくは docs/architecture-sources.md にあります。" >&2
  exit 2
fi
exit 0
