#!/usr/bin/env bash
# =============================================================
# check-section-refs.sh
#   見出しや項目を名前で指す参照が、切れていないかを調べるスクリプト。
#   書き方の決まりは、.claude/rules/writing-style.md の「見出しと項目を指す書き方」の節にある。
#   名前は、どれも 1 行の中の「<名前>」の形で書かれたものを指す。
#   - 後ろが「の節」か「節」: 指す先の Markdown ファイルの見出しと照らす。
#     行頭の # (段は問わない) とその後ろの空白を除いた文字列が、名前と完全に同じなら一致とする。
#     フェンスの中の行は、見出しに数えない。フェンスは、バッククォートか ~ の 3 つ以上の並びで開く。
#     閉じるのは、開いたときと同じ文字で、同じ数以上の並びだけの行。バッククォートの囲みの開く行には、バッククォートを書けない。
#   - 後ろが「の項」か「の項目」: 指す先のファイルのどこかの行に、名前の文字列があれば一致とする。
#     指す先が参照を書いたファイルと同じときは、参照を書いた行は数えない。
#   - 入れ子 (「A」の節の「B」の項、「A」の「B」の項): A を見出しと照らし、B は、A の見出しから、
#     同じ段か上の段の次の見出しまでの範囲に、あるかを見る。
#   - 並べた参照 (「A」と「B」の節): A と B を、同じ指す先で照らす。
#   指す先は、「<名前>」の直前から決める。
#   - 直前が、バッククォートで囲んだものと、間の空白と「の」だけのとき: 囲んだ中身が .md で終わるなら、
#     ファイルのパスとして扱う。探す順は、リポジトリの根元からのパス、参照を書いたファイルと同じディレクトリ。
#     パスの . と .. は整えてから探す。どちらにもなければ、切れた参照とする。.md で終わらないときは、検査しない。
#   - 直前が「/<名前> スキルの」(間に ( パス ) が入る形も含む): .claude/skills/<名前>/SKILL.md を指す。
#     そのファイルがなければ、切れた参照とする。
#   - どちらでもなければ、参照を書いたファイルと同じファイルを指す。参照を書いたファイルが .md でないときは、検査しない。
#   指す先として認めるのは、下の ※ の対象の一覧にあるファイルだけ。ディスクにあっても、一覧にない
#   ファイル (.gitignore されたもの、リポジトリの外のもの、app/src/*/res/ などの下のもの) は、切れた参照とする。
#   検査しないもの: 後ろに何も付かない「<名前>」、行をまたぐ参照、インラインコードの中の参照、
#   フェンスの中の参照 (フェンスは、.md のファイルだけで数える)。
#
# 使い方:
#   bin/check-section-refs.sh
#   引数は取らない。どこから実行しても、スクリプトのあるリポジトリ全体を調べる。
#
# 終了コード:
#   0  切れた参照は見つからなかった。
#   1  切れた参照が見つかった。参照を書いたファイル:行、指す先、名前を標準エラー出力に出す。
#   2 以上  git が失敗した、git のリポジトリの外で実行した、ファイルを読めなかった、
#           またはスクリプトが予期しない理由で止まった。結果は分からないので、問題なしとは扱わない。
#
# ※ 対象は、git で管理しているファイルと、まだ追跡していないファイル (.gitignore されたファイルは除く)のうち、
#    app/src/*/res/ と app/src/*/resources/ の下を除いたもの。存在しないファイルは飛ばす。
# ※ バイナリのファイルは、grep -I が text と見なさないものを飛ばす (空のファイルも飛ばす)。
# ※ 「の項」の照合は弱い。名前の文字列が、指す先のほかの場所にあれば通る。
# ※ 名前は、バイト列として切り出して比べる (LC_ALL=C)。正規表現のブラケット式に、「」を入れない。
# ※ パスに改行を含むファイルが、対象にあるときは、終了コード 2 で止まる。
# ※ ファイルは書き換えない。
# ※ CI と、git の pre-push のフック (.githooks/pre-push) から呼ばれる。
# =============================================================

set -euo pipefail

# 予期しない失敗で止まるときも、終了コードを 2 以上にそろえる。
# 1 は「見つかった」専用なので、失敗と区別できなくなるのを防ぐ。
# メッセージは標準エラー出力に出す。リダイレクトは左から順に効くので、先に >&2 で
# 標準出力を標準エラー出力へ向けてから、2>/dev/null で echo 自身のエラーだけを捨てる。
trap 'rc=$?; echo "[check-section-refs] 予期しないエラーで終了しました (終了コード: $rc)。" >&2 2>/dev/null || true; if [ "$rc" -ge 2 ]; then exit "$rc"; fi; exit 2' ERR

# バイト列で調べるので、locale に左右されないようにする。
export LC_ALL=C

# cd が CDPATH に左右されないようにする。
unset CDPATH

# 標準エラー出力が端末のときだけ色を付ける。
if [ -t 2 ]; then
  prefix=$'\033[1;31m[check-section-refs]\033[0m'
else
  prefix='[check-section-refs]'
fi

# どこから実行しても、スクリプトのあるリポジトリ全体を同じ範囲で調べる。
root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd -P)"

# 対象のファイルの一覧を、いったんファイルに受ける。
# パイプやプロセス置換にすると、git の失敗が握りつぶされるため。
list_file="$(mktemp)"
files_file="$(mktemp)"
out_file="$(mktemp)"
trap 'rm -f "$list_file" "$files_file" "$out_file"' EXIT

rc=0
# マージの衝突中は、--cached が同じパスをステージごとに出すので、--deduplicate で 1 回にする。
git -C "$root" ls-files -z --deduplicate --cached --others --exclude-standard -- . ':(exclude,glob)app/src/*/res/**' ':(exclude,glob)app/src/*/resources/**' >"$list_file" || rc=$?
if [ "$rc" -ne 0 ]; then
  echo "$prefix git ls-files が失敗しました (終了コード: $rc)。" >&2
  # 1 は「見つかった」専用なので、2 未満なら 2 にする。
  if [ "$rc" -lt 2 ]; then
    rc=2
  fi
  exit "$rc"
fi

# 以降の相対パスは、リポジトリの根元からのパスとして扱う。
cd -- "$root"

while IFS= read -r -d '' rel; do
  case "$rel" in
    *$'\n'*)
      echo "$prefix 改行を含むパスは扱えません。" >&2
      exit 2
      ;;
  esac
  # 削除済みでまだ index に残るファイルなどは、調べない。
  [ -f "$rel" ] || continue
  # テキストのファイルだけを調べる。grep は、行が見つかると 0、見つからない (バイナリか空) と 1、失敗すると 2 以上を返す。
  rc=0
  grep -Iq -e . -- "./$rel" || rc=$?
  if [ "$rc" -eq 1 ]; then
    continue
  elif [ "$rc" -ne 0 ]; then
    echo "$prefix grep が失敗しました (ファイル: $rel、終了コード: $rc)。" >&2
    exit 2
  fi
  printf '%s\n' "$rel" >>"$files_file"
done <"$list_file"

rc=0
FILES="$files_file" awk '
function sw(s, t) { return substr(s, 1, length(t)) == t }

function fail(msg) {
  print "[check-section-refs] " msg > "/dev/stderr"
  exit 2
}

# 行の先頭 (空白は除く) が、3 つ以上の同じ文字 (バッククォートか ~) の並びなら、その文字を FCH、
# 並びの長さを FLEN、並びより後ろを FREST に入れる。そうでなければ FCH を空にする。
function fence_run(t,   c, k) {
  FCH = ""
  FLEN = 0
  FREST = ""
  c = substr(t, 1, 1)
  if (c != "`" && c != "~") { return }
  k = 1
  while (substr(t, k, 1) == c) { k++ }
  if (k - 1 < 3) { return }
  FCH = c
  FLEN = k - 1
  FREST = substr(t, k)
}

# ファイルを開くときの名前。名前が - のファイルを標準入力として読まないよう、./ を付ける。
function open_name(f) { return "./" f }

# ファイルを読み、行と見出しを覚える。読めたら 1、読めなければ 0 を返す。
# フェンスは、開いた文字と同じ文字で、開いたときと同じ長さ以上の並びだけが閉じる。
# バッククォートのフェンスの開く行には、バッククォートを含められない。
function load(f,   n, line, fence, t, rc, md, lvl, ofch, oflen) {
  if (f in state) { return state[f] }
  state[f] = 0
  md = (f ~ /\.md$/)
  n = 0
  fence = 0
  while ((rc = (getline line < open_name(f))) > 0) {
    n++
    sub(/\r$/, "", line)
    L[f, n] = line
    t = line
    sub(/^[ \t]+/, "", t)
    if (md) {
      fence_run(t)
      if (fence) {
        F[f, n] = 1
        if (FCH == ofch && FLEN >= oflen && FREST ~ /^[ \t]*$/) { fence = 0 }
        continue
      }
      if (FCH != "" && !(FCH == "`" && index(FREST, "`") > 0)) {
        fence = 1
        ofch = FCH
        oflen = FLEN
        F[f, n] = 1
        continue
      }
    }
    F[f, n] = 0
    if (line ~ /^#+[ \t]+/) {
      match(line, /^#+/)
      lvl = RLENGTH
      t = line
      sub(/^#+[ \t]+/, "", t)
      sub(/[ \t]+$/, "", t)
      HL[f, n] = lvl
      HT[f, n] = t
    }
  }
  close(open_name(f))
  if (rc < 0) { return 0 }
  N[f] = n
  state[f] = 1
  return 1
}

# 指す先として認めるのは、検査の対象の一覧 (LISTED) にあるファイルだけにする。
# ディスクにあっても、一覧にない (.gitignore されたものなど) ファイルは、手元と CI で結果が変わるので認めない。
# 一覧にあるのに読めないときは、検査の失敗とする。
function readable(f) {
  if (!(f in LISTED)) { return 0 }
  if (load(f)) { return 1 }
  fail("読めないファイルがあります: " f)
}

# パスの . と .. と重なった / を整える。リポジトリの根元より上に出るパスと、/ で始まるパスは、そのまま返す。
function norm(p,   n, parts, i, out, m) {
  if (p ~ /^\//) { return p }
  n = split(p, parts, "/")
  m = 0
  for (i = 1; i <= n; i++) {
    if (parts[i] == "" || parts[i] == ".") { continue }
    if (parts[i] == "..") {
      if (m == 0) { return p }
      m--
      continue
    }
    m++
    out[m] = parts[i]
  }
  p = ""
  for (i = 1; i <= m; i++) { p = p (i > 1 ? "/" : "") out[i] }
  return p
}

# 名前に一致する見出しの行番号を、HIT[1..] に入れ、個数を返す。
function find_heads(f, name,   i, c) {
  c = 0
  for (i = 1; i <= N[f]; i++) {
    if ((f SUBSEP i) in HT && HT[f, i] == name) { c++; HIT[c] = i }
  }
  return c
}

# f の from 行から to 行までに、名前の文字列がある行があるか。skip の行は数えない。
function find_item(f, name, from, to, skip,   i) {
  for (i = from; i <= to; i++) {
    if (i == skip) { continue }
    if (index(L[f, i], name) > 0) { return 1 }
  }
  return 0
}

# 見出し h の範囲の最後の行を返す。同じ段か上の段の、次の見出しの 1 つ前まで。
function range_end(f, h,   j, lvl) {
  lvl = HL[f, h]
  for (j = h + 1; j <= N[f]; j++) {
    if ((f SUBSEP j) in HL && HL[f, j] <= lvl) { return j - 1 }
  }
  return N[f]
}

function report(src, ln, what) {
  print "  " src ":" ln ": " what
  found = 1
}

# 行の中のインラインコードを、SS[1..nspan] (開始)、SE[] (終了)、SC[] (中身) に入れる。
# 同じ長さのバッククォートの並びで開き、閉じる。閉じるものがない並びは、ただの文字として扱う。
function find_spans(line,   n, i, j, k, k2, run, rel) {
  nspan = 0
  n = length(line)
  i = 1
  while (i <= n) {
    rel = index(substr(line, i), "`")
    if (!rel) { break }
    i = i + rel - 1
    j = i
    while (substr(line, j, 1) == "`") { j++ }
    run = j - i
    k = j
    while (k <= n) {
      rel = index(substr(line, k), "`")
      if (!rel) { k = n + 1; break }
      k = k + rel - 1
      k2 = k
      while (substr(line, k2, 1) == "`") { k2++ }
      if (k2 - k == run) { break }
      k = k2
    }
    if (k > n) { i = j; continue }
    nspan++
    SS[nspan] = i
    SE[nspan] = k2 - 1
    SC[nspan] = substr(line, j, k - j)
    i = k2
  }
}

function in_span(pos,   s) {
  for (s = 1; s <= nspan; s++) {
    if (pos >= SS[s] && pos <= SE[s]) { return 1 }
  }
  return 0
}

# 指す先を決める。結果は TKIND ("path"、"skill"、"same"、"none") と TARG に入れる。
function find_target(src, line, p,   s, prev, btw, ctx, c, cont, pre) {
  TKIND = "none"
  TARG = ""
  prev = 0
  for (s = 1; s <= nspan; s++) {
    if (SE[s] < p) { prev = s }
  }
  if (prev) {
    btw = substr(line, SE[prev] + 1, p - SE[prev] - 1)
    gsub(/[ \t]+/, "", btw)
    if (btw == "" || btw == "の") {
      cont = SC[prev]
      gsub(/^[ \t]+|[ \t]+$/, "", cont)
      if (cont ~ /\.md$/) { TKIND = "path"; TARG = cont }
      return
    }
  }
  ctx = substr(line, 1, p - 1)
  if (match(ctx, /\/[a-z][a-z0-9-]*`? *スキル *(\(`[^`]*`\) *)?の *$/)) {
    pre = (RSTART > 1) ? substr(ctx, RSTART - 1, 1) : " "
    if (pre !~ /[A-Za-z0-9_./-]/) {
      c = substr(ctx, RSTART + 1)
      match(c, /^[a-z][a-z0-9-]*/)
      TKIND = "skill"
      TARG = ".claude/skills/" substr(c, 1, RLENGTH) "/SKILL.md"
      return
    }
  }
  if (src ~ /\.md$/) { TKIND = "same"; TARG = src }
}

# 指す先のファイルを決める。見つからなければ空を返す。
function resolve(src,   d, c) {
  if (TKIND == "same" || TKIND == "skill") {
    if (readable(TARG)) { return TARG }
    return ""
  }
  c = norm(TARG)
  if (readable(c)) { return c }
  d = src
  if (sub(/\/[^\/]*$/, "", d)) {
    c = norm(d "/" TARG)
    if (readable(c)) { return c }
  }
  return ""
}

function check(src, ln, nname, kind, nest,   tf, i, nh, h, e, ok, what, desc) {
  tf = resolve(src)
  desc = "「" NM[1] "」"
  for (i = 2; i <= nname; i++) { desc = desc "と「" NM[i] "」" }
  if (kind == "s") { desc = desc "の節" }
  else if (kind == "i") { desc = desc "の項" }
  if (nest != "") { desc = desc "の「" nest "」の項" }
  if (tf == "") {
    report(src, ln, desc ": 指す先のファイル " TARG " が、検査の対象の一覧にありません。")
    return
  }
  for (i = 1; i <= nname; i++) {
    if (kind == "i") {
      if (!find_item(tf, NM[i], 1, N[tf], (tf == src) ? ln : 0)) {
        report(src, ln, "「" NM[i] "」の項: " tf " に、この文字列がありません。")
      }
    } else {
      nh = find_heads(tf, NM[i])
      if (nh == 0) {
        report(src, ln, "「" NM[i] "」: " tf " に、この見出しがありません。")
      } else if (nest != "" && nname == 1) {
        ok = 0
        for (h = 1; h <= nh; h++) {
          e = range_end(tf, HIT[h])
          if (find_item(tf, nest, HIT[h] + 1, e, (tf == src) ? ln : 0)) { ok = 1; break }
        }
        if (!ok) {
          report(src, ln, "「" nest "」の項: " tf " の見出し「" NM[i] "」の範囲に、この文字列がありません。")
        }
      }
    }
  }
}

function scan(src, ln, line,   from, rel, p, q, s, n, pos, r, kind, nest, e2, r2, b, firstend) {
  find_spans(line)
  from = 1
  while (1) {
    rel = index(substr(line, from), "「")
    if (!rel) { break }
    p = from + rel - 1
    from = p + length("「")
    if (in_span(p)) { continue }
    s = p + length("「")
    q = index(substr(line, s), "」")
    if (!q) { continue }
    n = 1
    NM[1] = substr(line, s, q - 1)
    pos = s + q - 1 + length("」")
    firstend = pos
    while (sw(substr(line, pos), "と「")) {
      s = pos + length("と「")
      q = index(substr(line, s), "」")
      if (!q) { break }
      n++
      NM[n] = substr(line, s, q - 1)
      pos = s + q - 1 + length("」")
    }
    r = substr(line, pos)
    kind = ""
    if (sw(r, "の節")) { kind = "s"; pos += length("の節") }
    else if (sw(r, "節")) { kind = "s"; pos += length("節") }
    else if (sw(r, "の項目")) { kind = "i"; pos += length("の項目") }
    else if (sw(r, "の項")) { kind = "i"; pos += length("の項") }
    # 「A」の節と「B」の節 の形。後ろの名前も、同じ指す先と同じ種類で照らす。
    while (kind != "" && sw(substr(line, pos), "と「")) {
      s = pos + length("と「")
      q = index(substr(line, s), "」")
      if (!q) { break }
      e2 = s + q - 1 + length("」")
      r2 = substr(line, e2)
      if (kind == "s" && sw(r2, "の節")) { b = length("の節") }
      else if (kind == "s" && sw(r2, "節")) { b = length("節") }
      else if (kind == "i" && sw(r2, "の項目")) { b = length("の項目") }
      else if (kind == "i" && sw(r2, "の項")) { b = length("の項") }
      else { break }
      n++
      NM[n] = substr(line, s, q - 1)
      pos = e2 + b
    }
    nest = ""
    r = substr(line, pos)
    if (kind != "i" && sw(r, "の「")) {
      s = pos + length("の「")
      q = index(substr(line, s), "」")
      if (q) {
        b = substr(line, s, q - 1)
        e2 = s + q - 1 + length("」")
        r2 = substr(line, e2)
        if (sw(r2, "の項目")) { nest = b; pos = e2 + length("の項目") }
        else if (sw(r2, "の項")) { nest = b; pos = e2 + length("の項") }
      }
    }
    if (kind == "" && nest == "") {
      from = firstend
      continue
    }
    find_target(src, line, p)
    if (TKIND != "none") { check(src, ln, n, kind, nest) }
    from = pos
  }
}

BEGIN {
  nfiles = 0
  while ((rc = (getline f < ENVIRON["FILES"])) > 0) { files[++nfiles] = f; LISTED[f] = 1 }
  if (rc < 0) { fail("ファイルの一覧を読めませんでした。") }
  close(ENVIRON["FILES"])
  found = 0
  for (k = 1; k <= nfiles; k++) {
    src = files[k]
    if (!load(src)) { fail("ファイルを読めませんでした: " src) }
    for (i = 1; i <= N[src]; i++) {
      if (F[src, i]) { continue }
      if (index(L[src, i], "「") == 0) { continue }
      scan(src, i, L[src, i])
    }
  }
  exit found
}
' >"$out_file" || rc=$?

if [ "$rc" -eq 0 ]; then
  exit 0
elif [ "$rc" -eq 1 ]; then
  echo "$prefix 切れた参照が見つかりました。" >&2
  while IFS= read -r line; do
    echo "$line" >&2
  done <"$out_file"
  echo "$prefix 直し方: 参照を、今ある見出しや項目に合わせます。書き方の決まりは、.claude/rules/writing-style.md の「見出しと項目を指す書き方」の節にあります。" >&2
  exit 1
fi
echo "$prefix 検査が失敗しました (終了コード: $rc)。" >&2
if [ "$rc" -lt 2 ]; then
  rc=2
fi
exit "$rc"
