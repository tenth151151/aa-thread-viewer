#!/usr/bin/env bash
# =============================================================
# emulator-settings.sh
#   エミュレータの画面の向き、文字の大きさ、ナビゲーションの方式を、控えて、変えて、戻すスクリプト。
#   /emulator-check で使う。
#
# 使い方 (作業ツリーの中で実行する):
#   bash bin/emulator-settings.sh check
#   bash bin/emulator-settings.sh change <設定>=<値> [<設定>=<値> …]
#   bash bin/emulator-settings.sh restore '<控えのパス>'
#   端末が複数あるときは、環境変数 ANDROID_SERIAL で指定する。
#
# 設定と許す値 (今の値、変える値、控えた値のどれにも当てはめる):
#   rotation    0 (縦) か 1 (横)。変えるときは、accelerometer_rotation を 0 にし、user_rotation を
#               この値にする。控える値は、accelerometer_rotation と user_rotation で、それぞれ 0 か 1。
#   font        0.85 から 2.0 まで (両端を含む)。控える値は font_scale。控えた値や変える値と比べる
#               ときは、数として比べる (2 と 2.0 は同じ)。許す値でないものは、違う値とする。
#   navigation  0 (3 ボタン) か 2 (ジェスチャー)。控える値は navigation_mode で、有効な overlay が
#               その方式の 1 つだけであること。
#
# check:
#   メインの作業ツリーの .tmp/ の全体から、戻した印のない控えを探し、今の値と比べる。読むだけで、
#   何も書かない。別のブランチの控えも対象になる。
#   今の値と同じ控えは、パスを出して通す。今の値と違う控え、読めない控え、中身が想定外の控えが
#   あるときは、当たった控えごとに、パス、控えた値、今の値を出して失敗する。控えを探せないときも
#   失敗する。
#
# change:
#   指定する設定は、1 つから 3 つ。同じ設定は 1 回だけ指定する。次の順に行う。
#   1. check と同じ確かめをする。
#   2. 引数、今の値、変える値がすべて許す値かを確かめる。
#   3. 今の値と同じ控えに、戻した印を付ける。
#   4. 指定した設定の今の値を 1 つの控えに書き、読み直して同じことを確かめる。書くのは、控えに
#      当たらない一時の名前 (.settings-record.*) で、確かめてから ln で控えの名前を作り、一時の
#      名前を消す。ln が使えないファイルシステムでは、ここで失敗する。
#   5. 指定した順に変え、読み直して、すべてが変える値になったことを確かめる。
#   5 で失敗したときは、控えた値にすべて戻し、読んで確かめられたら、戻した印を付ける。
#   1 から 4 で失敗したときは、設定を変えない。2 までで失敗したときは、印も控えも作らない。
#   4 で失敗したときは、今回の控えも一時のファイルも残さない (消せなかったときは、そのパスを出す)。
#
# restore:
#   控えにあるすべての設定を、控えた値に戻す。1 つの操作が失敗しても残りを続け、最後に全部を
#   読み直す。すべてが控えと同じだと確かめたときだけ、戻した印を付ける。
#   戻した印がある控えでは、何も変えずに失敗する。
#
# 控えのファイル:
#   置き場所は、メインの作業ツリー (git rev-parse --path-format=absolute --git-common-dir が返す
#   パスの 1 つ上のディレクトリ) の .tmp/<今いるブランチ>/。名前は settings-before-<名前>.txt で、
#   <名前> は指定した設定の名前を - でつないだもの。控えか、その名前に .restored を付けたものが
#   既にあれば、-2、-3 を付けた名前にする。前の控えと印は上書きしない。
#   中身は「キー=値」の行で、キーは accelerometer_rotation、user_rotation、font_scale、
#   navigation_mode。どの設定の控えかは、ファイル名ではなくキーから読む。navigation を控えるときは、
#   末尾に、ナビゲーションの overlay の一覧の行を添える。
#   次のものは、中身が想定外とする。知らないキー、同じキーの重複、rotation の片方だけのキー、
#   許す値でない値、設定が 1 つもないもの、「キー=値」と空行と navigation の overlay の行の
#   ほかの行。
#   戻した印は、<控えのパス>.restored。戻し終えたか、ユーザーが今の値のままでよいとしたことを表す。
#   控えは端末を区別しないので、2 台以上の端末で使うと、別の端末の控えに印が付くことがある。
#
# 出力:
#   change は、控えを作り終えてから、設定を変える前に、「控えのファイル: <絶対パス>」と
#   「変え始めます。」の行を出す。成功したときは、変えた値と、控えのファイルの行も出す。
#   失敗の理由は、標準エラー出力に出す。
#
# 終了コード:
#   0  成功した。
#   1  失敗した。このスクリプトは、エミュレータの設定を変えていない (change は、今の値と同じ控えに
#      戻した印を付けたあとに失敗することがある)。
#   2  失敗したが、変え始めたあとで、控えた値に戻っていることを読んで確かめた。change の自動の
#      戻しのときと、restore で値は戻ったが戻した印を作れなかったとき。
#   3  失敗し、控えた値に戻ったことを確かめられていない。控えた値と今の値を出す。
#   シグナルで止まったときは、0 から 3 のほかの値になる。
#
# 何も変えずに失敗するもの (終了コード 1):
#   - 引数が使い方に合わないとき。
#   - adb か git がないとき、adb の端末が 1 台に決まらないとき。
#   - change で、HEAD が切り離されているときと、ブランチ名が retro-log か retro-log/ で始まるとき。
#   - change で、今の値を読めないか、空や null などの許す値でないとき。
#
# ※ シグナルを受けて止まったときは、戻さない。change が ln で控えの名前を作ったあとに止まったときは、
#   戻した印のない控えが残るので、次の check で気づく。ln より前に止まったときは、今回の控えは残らず、
#   設定も変わっていない (一時の名前 .settings-record.* のファイルが残ることはある)。restore が
#   戻した印を作る前に止まったときも、控えは印のないまま残る。
# =============================================================

# 失敗したあとも戻す操作を続けるので、set -e は使わず、コマンドごとに失敗を見る。

usage() {
  {
    echo "使い方: bash bin/emulator-settings.sh check"
    echo "        bash bin/emulator-settings.sh change <設定>=<値> […]  (rotation=0|1、font=0.85〜2.0、navigation=0|2)"
    echo "        bash bin/emulator-settings.sh restore '<控えのパス>'"
  } >&2
  exit 1
}

die() {
  echo "$1" >&2
  echo "エミュレータの設定は変えていません。" >&2
  exit 1
}

# adb shell が呼び出し元の標準入力を読まないように、/dev/null を渡す。
adb_shell() {
  adb shell "$@" </dev/null
}

require_tools() {
  local state
  command -v git >/dev/null 2>&1 || die "git がありません。"
  command -v adb >/dev/null 2>&1 || die "adb がありません。"
  state="$(adb get-state </dev/null)" || die "adb の端末につながっていないか、端末が 1 台に決まりません (複数あるときは ANDROID_SERIAL で指定します)。"
  [ "${state%$'\r'}" = device ] || die "adb の端末が使える状態ではありません: $state"
}

# --- 設定とキー ---

# 設定の名前を受け取り、控えのキーを空白区切りで出す。
keys_of() {
  case "$1" in
    rotation) echo "accelerometer_rotation user_rotation" ;;
    font) echo "font_scale" ;;
    navigation) echo "navigation_mode" ;;
  esac
}

# 控えのキーと値を受け取り、許す値かを調べる。
valid_value() {
  case "$1" in
    accelerometer_rotation | user_rotation) [[ "$2" =~ ^[01]$ ]] ;;
    navigation_mode) [[ "$2" =~ ^[02]$ ]] ;;
    font_scale) [[ "$2" =~ ^[0-9]+([.][0-9]+)?$ ]] && awk -v v="$2" 'BEGIN { exit !(v + 0 >= 0.85 && v + 0 <= 2.0) }' ;;
    *) return 1 ;;
  esac
}

# 控えのキーの今の値を出す。読めないときは失敗する。
read_key() {
  local namespace=system out
  [ "$1" != navigation_mode ] || namespace=secure
  out="$(adb_shell settings get "$namespace" "$1")" || return 1
  printf '%s' "${out//$'\r'/}"
}

# ナビゲーションの overlay の一覧の行を出す。読めないか、1 行もないときは失敗する。
overlay_lines() {
  local out
  out="$(adb_shell cmd overlay list --user current)" || return 1
  printf '%s\n' "${out//$'\r'/}" | grep -F 'com.android.internal.systemui.navbar.'
}

navbar_package() {
  if [ "$1" = 0 ]; then
    echo com.android.internal.systemui.navbar.threebutton
  else
    echo com.android.internal.systemui.navbar.gestural
  fi
}

# 有効なナビゲーションの overlay が、引数の方式の 1 つだけかを調べる。
overlay_is() {
  local lines
  lines="$(overlay_lines)" || return 1
  [ "$(printf '%s\n' "$lines" | grep -F '[x]')" = "[x] $(navbar_package "$1")" ]
}

# 引数の設定の今の値を、連想配列 NOW に入れる。読めないキーがあれば失敗する。
read_current() {
  local kind key rc=0
  NOW=()
  for kind in "$@"; do
    for key in $(keys_of "$kind"); do
      NOW[$key]="$(read_key "$key")" || { NOW[$key]="(読めません)"; rc=1; }
    done
  done
  return "$rc"
}

# 引数の連想配列の名前と設定の名前から、「キー=値」を空白区切りで出す。
show_values() {
  local -n map="$1"
  shift
  local kind key out=""
  for kind in "$@"; do
    for key in $(keys_of "$kind"); do
      out+=" $key=${map[$key]}"
    done
  done
  printf '%s\n' "${out# }"
}

# 控えのキーと 2 つの値を受け取り、同じ値かを調べる。font_scale は、書き方の違いを同じ値にするため、
# 数として比べる。許す値でないものは、awk で 0 などの数にならないように、違う値とする。
same_value() {
  if [ "$1" = font_scale ]; then
    valid_value "$1" "$2" && valid_value "$1" "$3" && awk -v a="$2" -v b="$3" 'BEGIN { exit !(a + 0 == b + 0) }'
  else
    [ "$2" = "$3" ]
  fi
}

# NOW が、引数の連想配列の値と同じかを調べる。navigation があれば、overlay も調べる。
# 2 つ目以降の引数は、設定の名前。
same_as() {
  local -n want="$1"
  shift
  local kind key
  for kind in "$@"; do
    for key in $(keys_of "$kind"); do
      same_value "$key" "${NOW[$key]}" "${want[$key]}" || return 1
    done
    [ "$kind" != navigation ] || overlay_is "${want[navigation_mode]}" || return 1
  done
}

# 引数に navigation があれば、overlay の一覧を標準エラー出力に出す。
show_overlays() {
  local kind
  for kind in "$@"; do
    [ "$kind" != navigation ] || { echo "overlay の一覧:" >&2; overlay_lines >&2 || echo "(読めません)" >&2; }
  done
}

# --- 控え ---

# 控えのファイルを読み、値を連想配列 REC に、設定の名前を配列 REC_KINDS に入れる。
# 読めないときと、中身が想定外のときは、失敗にする。
load_record() {
  local content line key value overlay="" kind count
  REC=()
  REC_KINDS=()
  [ -f "$1" ] || return 1
  content="$(cat -- "$1")" || return 1
  while IFS= read -r line; do
    if [[ "$line" =~ ^(accelerometer_rotation|user_rotation|font_scale|navigation_mode)=(.*)$ ]]; then
      key="${BASH_REMATCH[1]}"
      value="${BASH_REMATCH[2]}"
      [ -z "${REC[$key]+set}" ] || return 1
      valid_value "$key" "$value" || return 1
      REC[$key]="$value"
    elif [[ "$line" =~ ^(\[[x\ ]\]|---)\ +com\.android\.internal\.systemui\.navbar\. ]]; then
      overlay=1
    elif [ -n "$line" ]; then
      return 1
    fi
  done <<<"$content"
  for kind in rotation font navigation; do
    count=0
    for key in $(keys_of "$kind"); do
      [ -z "${REC[$key]+set}" ] || count=$((count + 1))
    done
    [ "$count" -ne 0 ] || continue
    # rotation の片方だけのキーは、想定外にする。
    [ "$count" -eq "$(keys_of "$kind" | wc -w)" ] || return 1
    REC_KINDS+=("$kind")
  done
  [ "${#REC_KINDS[@]}" -gt 0 ] || return 1
  [ -z "$overlay" ] || [ -n "${REC[navigation_mode]+set}" ]
}

# git の共通のディレクトリから、メインの作業ツリーのパスを変数 main_tree に入れる。
find_main_tree() {
  local common
  common="$(git rev-parse --path-format=absolute --git-common-dir)" && [ -n "$common" ] || return 1
  main_tree="$(dirname "$common")"
}

# 戻した印のない控えをすべて調べる。読むだけで、何も書かない。
# 今の値と同じ控えは、配列 MATCHED に入れる。当たる控えがあるときと、探せないときは、失敗にする。
check_records() {
  local tmp file records=() bad=0
  MATCHED=()
  find_main_tree || { echo "メインの作業ツリーを調べられないので、前の控えを探せません。" >&2; return 1; }
  tmp="$main_tree/.tmp"
  [ -e "$tmp" ] || [ -L "$tmp" ] || return 0
  # mapfile はコマンドの失敗を返さないので、wait で終了コードを見る。
  mapfile -d '' -t records < <(find "$tmp/" -type f -name 'settings-before-*.txt' -print0)
  wait "$!" || { echo "前の控えを探せません: $tmp" >&2; return 1; }
  for file in "${records[@]}"; do
    [ ! -e "$file.restored" ] || continue
    if ! load_record "$file"; then
      bad=1
      echo "戻した印のない控えが、読めないか、中身が想定外です: $file" >&2
      echo "控えのファイルの中身:" >&2
      cat -- "$file" >&2 || echo "(読めません)" >&2
      read_current rotation font navigation
      echo "今の値: $(show_values NOW rotation font navigation)" >&2
      continue
    fi
    if read_current "${REC_KINDS[@]}" && same_as REC "${REC_KINDS[@]}"; then
      echo "今の値と同じで、戻した印のない控えがあります: $file"
      MATCHED+=("$file")
    else
      bad=1
      echo "戻したと確かめていない控えがあり、今の状態と違います: $file" >&2
      echo "控えた値: $(show_values REC "${REC_KINDS[@]}")" >&2
      echo "今の値: $(show_values NOW "${REC_KINDS[@]}")" >&2
      show_overlays "${REC_KINDS[@]}"
    fi
  done
  [ "$bad" -eq 0 ]
}

# 1 つ目の引数の理由を出して、終わる。2 つ目以降の引数は、今の呼び出しで作ったファイルで、消してから終わる。
discard_and_die() {
  local reason="$1" path
  shift
  for path in "$@"; do
    rm -f -- "$path" || echo "作ったファイルを消せません: $path" >&2
  done
  die "$reason"
}

# --- 戻す ---

# REC の値にすべて戻し、読んで確かめる。1 つの操作が失敗しても、残りを続ける。
# 戻ったと確かめられないときは、失敗にする。戻した印は、呼び出し側が付ける。
restore_values() {
  local kind
  for kind in "${REC_KINDS[@]}"; do
    case "$kind" in
      rotation)
        adb_shell settings put system user_rotation "${REC[user_rotation]}" || echo "user_rotation を戻す操作が失敗しました。" >&2
        adb_shell settings put system accelerometer_rotation "${REC[accelerometer_rotation]}" || echo "accelerometer_rotation を戻す操作が失敗しました。" >&2 ;;
      font)
        adb_shell settings put system font_scale "${REC[font_scale]}" || echo "font_scale を戻す操作が失敗しました。" >&2 ;;
      navigation)
        adb_shell cmd overlay enable-exclusive --category "$(navbar_package "${REC[navigation_mode]}")" || echo "ナビゲーションの方式を戻す操作が失敗しました。" >&2 ;;
    esac
  done
  sleep 2
  if read_current "${REC_KINDS[@]}" && same_as REC "${REC_KINDS[@]}"; then
    return 0
  fi
  echo "戻せていません。" >&2
  echo "控えた値: $(show_values REC "${REC_KINDS[@]}")" >&2
  echo "今の値: $(show_values NOW "${REC_KINDS[@]}")" >&2
  show_overlays "${REC_KINDS[@]}"
  return 1
}

# --- 操作 ---

do_check() {
  [ "$#" -eq 0 ] || usage
  require_tools
  check_records || die "前の控えの確かめで止めました。"
  echo "前の控えの確かめを通りました。"
}

do_change() {
  local arg name value kind key branch dir names file part n content overlays="" kinds=()
  declare -A target=() before=()

  [ "$#" -ge 1 ] || usage
  for arg in "$@"; do
    [[ "$arg" == *=* ]] || die "<設定>=<値> の形ではありません: $arg"
    name="${arg%%=*}"
    value="${arg#*=}"
    case "$name" in
      rotation)
        key=user_rotation
        [ -z "${target[$key]+set}" ] || die "同じ設定が 2 回指定されています: $name"
        target[accelerometer_rotation]=0 ;;
      font) key=font_scale ;;
      navigation) key=navigation_mode ;;
      *) die "知らない設定です: $arg" ;;
    esac
    [ "$name" = rotation ] || [ -z "${target[$key]+set}" ] || die "同じ設定が 2 回指定されています: $name"
    valid_value "$key" "$value" || die "許す値ではありません: $arg"
    target[$key]="$value"
    kinds+=("$name")
  done

  require_tools
  branch="$(git branch --show-current)" || die "今いるブランチを調べられません。"
  [ -n "$branch" ] || die "HEAD が切り離されているので、控えを置くディレクトリを決められません。"
  case "$branch" in
    retro-log | retro-log/*) die "ブランチ名が retro-log か retro-log/ で始まるので、控えを置くディレクトリを決められません。" ;;
  esac

  check_records || die "前の控えの確かめで止めました。"

  read_current "${kinds[@]}" || die "今の値を読めません: $(show_values NOW "${kinds[@]}")"
  for kind in "${kinds[@]}"; do
    for key in $(keys_of "$kind"); do
      valid_value "$key" "${NOW[$key]}" || die "今の値が許す値ではありません: $key=${NOW[$key]}"
      before[$key]="${NOW[$key]}"
    done
    if [ "$kind" = navigation ]; then
      overlays="$(overlay_lines)" || die "overlay の一覧を読めません。"
      overlay_is "${before[navigation_mode]}" || { show_overlays navigation; die "有効な overlay が、今の方式の 1 つだけではありません。"; }
    fi
  done

  for file in "${MATCHED[@]}"; do
    date > "$file.restored" || die "戻した印を作れません: $file"
    echo "今の値と同じ控えに、戻した印を付けました: $file"
  done

  dir="$main_tree/.tmp/$branch"
  mkdir -p -- "$dir" || die "控えを置くディレクトリを作れません: $dir"
  names="$(IFS=-; echo "${kinds[*]}")"
  file="$dir/settings-before-$names.txt"
  n=1
  while [ -e "$file" ] || [ -L "$file" ] || [ -e "$file.restored" ] || [ -L "$file.restored" ]; do
    n=$((n + 1))
    file="$dir/settings-before-$names-$n.txt"
  done
  content=""
  for kind in "${kinds[@]}"; do
    for key in $(keys_of "$kind"); do
      content+="$key=${before[$key]}"$'\n'
    done
  done
  [ -z "$overlays" ] || content+="$overlays"$'\n'
  # 途中まで書けた控えを本来の名前で残さないように、控えに当たらない一時の名前に書き、読み直して
  # 確かめてから、ln で本来の名前を作る。ln は、既にある名前を上書きしない。
  part="$dir/.settings-record.$$.$RANDOM"
  while [ -e "$part" ] || [ -L "$part" ]; do
    part="$dir/.settings-record.$$.$RANDOM"
  done
  # ファイルの大きさの上限などで、書き込みがシグナルで止まっても後片付けに進めるように、
  # サブシェルで書く。
  (set -C; printf '%s' "$content" > "$part") || discard_and_die "控えを書けません: $file" "$part"
  load_record "$part" && [ "${#REC[@]}" -eq "${#before[@]}" ] && record_is before ||
    discard_and_die "控えを読み直すと、控えた値と違います。" "$part"
  ln -- "$part" "$file" || discard_and_die "控えのファイルを作れません: $file" "$part"
  rm -f -- "$part" || discard_and_die "控えを書いた一時のファイルを消せません: $part" "$part" "$file"

  echo "控えのファイル: $file"
  echo "変え始めます。"
  if apply_values target "${kinds[@]}"; then
    echo "変えました: $(show_values target "${kinds[@]}")"
    echo "控えのファイル: $file"
    return 0
  fi

  echo "変えられなかったので、控えた値に戻します。" >&2
  if ! restore_values; then
    echo "次を実行して戻してください: bash bin/emulator-settings.sh restore '$file'" >&2
    exit 3
  fi
  date > "$file.restored" || echo "戻した印を作れません: $file" >&2
  echo "控えた値に戻したことを確かめました: $(show_values REC "${REC_KINDS[@]}")" >&2
  exit 2
}

# REC の値が、引数の連想配列の値と同じかを調べる。
record_is() {
  local -n expected="$1"
  local key
  for key in "${!expected[@]}"; do
    [ "${REC[$key]-}" = "${expected[$key]}" ] || return 1
  done
}

# 1 つ目の引数の連想配列の値に、2 つ目以降の引数の設定を順に変え、読んで確かめる。
apply_values() {
  local -n goal="$1"
  local map_name="$1" kind
  shift
  for kind in "$@"; do
    case "$kind" in
      rotation)
        adb_shell settings put system accelerometer_rotation 0 && adb_shell settings put system user_rotation "${goal[user_rotation]}" ;;
      font) adb_shell settings put system font_scale "${goal[font_scale]}" ;;
      navigation) adb_shell cmd overlay enable-exclusive --category "$(navbar_package "${goal[navigation_mode]}")" ;;
    esac || { echo "$kind を変える操作が失敗しました。" >&2; return 1; }
  done
  sleep 2
  if read_current "$@" && same_as "$map_name" "$@"; then
    return 0
  fi
  echo "読み直した値が、変える値と違います。今の値: $(show_values NOW "$@")" >&2
  show_overlays "$@"
  return 1
}

do_restore() {
  local file
  [ "$#" -eq 1 ] || usage
  file="$1"
  case "${file##*/}" in
    settings-before-*.txt) ;;
    *) die "控えのファイルの名前ではありません: $file" ;;
  esac
  [ -f "$file" ] || die "控えのファイルがありません: $file"
  [ ! -e "$file.restored" ] || die "戻した印がある控えです: $file"
  require_tools
  load_record "$file" || die "控えが読めないか、中身が想定外です: $file"
  restore_values || exit 3
  date > "$file.restored" || { echo "控えた値に戻りましたが、戻した印を作れません: $file" >&2; exit 2; }
  echo "控えた値に戻しました: $(show_values REC "${REC_KINDS[@]}")"
}

declare -A NOW=() REC=()
REC_KINDS=()
MATCHED=()
main_tree=""

[ "$#" -ge 1 ] || usage
operation="$1"
shift
case "$operation" in
  check) do_check "$@" ;;
  change) do_change "$@" ;;
  restore) do_restore "$@" ;;
  *) usage ;;
esac
