#!/usr/bin/env bash
# =============================================================
# remove-tmp-evidence.sh
#   メインの作業ツリーの .tmp/ の下のディレクトリを、確かめたうえで、中身ごと消すスクリプト。
#   消したあとで、空になった親のディレクトリも、.tmp の手前まで消す。
#   /post-merge-cleanup の手順 3 で使う。
#
# 使い方:
#   bin/remove-tmp-evidence.sh <PR の番号> <.tmp からの相対パス>
#   <PR の番号> は、数字だけ。ブランチ名 (headRefName) は、gh pr view で自分で取る。
#   呼び出す側が、ドルの記号、バッククォート、二重引用符を含みうるブランチ名を書き込まずに済むようにするため。
#   <.tmp からの相対パス> は、例えば feature/fetch-dat。絶対パスは受け付けない。
#   メインの作業ツリーは、git rev-parse --path-format=absolute --git-common-dir が返す
#   パスの 1 つ上のディレクトリ (どの worktree から実行しても同じ場所を指す)。
#   消すのは <メインの作業ツリー>/.tmp/<相対パス> だけ。
#
# 出力:
#   消したものを、1 行ずつ出す。
#   消しました: <絶対パス>
#   空の親を消しました: <絶対パス>
#   止めたときは、理由を標準エラー出力に出す。
#
# 終了コード:
#   0  消した。空でない親に着いて、そこで止まったときを含む。
#   1  引数が違う、確かめに当たった、消せなかった、またはコマンドが失敗した。
#      git のコマンド (rev-parse と、ブランチの一覧を取る for-each-ref) と gh pr view が失敗したとき、
#      または rev-parse の結果が空のときも、理由を標準エラー出力に出して、何も消さずに止まる。
#      gh issue view の失敗は、その番号を「状態の分からない番号」として、下の確かめで止まる。
#      対象の確かめ (下の「消す前の確かめ」) に当たったときは、何も消さない。
#      対象を消したあとの、空の親の確かめに当たったときと、空の親を消せなかったときは、
#      対象と、そこまでに消した空の親は、もう消してある。そのときも終了コードは 1 で、
#      消したものの行は標準出力に出たままで、止まった理由は標準エラー出力に出る。
#
# 消す前の確かめ (対象についての確かめ。1 つでも当たれば、何も消さずに止まる):
#   - 相対パスが空のとき、/ で始まるとき、改行などの制御文字を含むとき。
#     組み立てたパスや出力が、制御文字で壊れるのを避けるため。
#   - パスの末尾の / を、いくつあってもすべて外す。末尾に / があると、リンクが辿られて、
#     -L の確かめをすり抜けるため。外したあと、パス自身がリンクではないこと。
#     リンクは、辿らず、消さない。
#   - パスの途中にリンクがないこと。realpath -s で .. を畳んだ見かけのパスが .tmp/ の下にあり、
#     realpath -e で解決した実体のパスが、.tmp を realpath -e で解決したものに、その見かけの
#     相対パスを足したものと同じであること。食い違うときは、途中にリンクがある。
#     最後の要素だけを -L で調べると、途中のリンクを通った別の場所を消してしまうため。
#   - 実体のパスが、メインの作業ツリーの .tmp/ (これも realpath で解決したもの) の下にあること。
#     文字列で比べると、.. やリンクを通った別の場所を見逃すので、実体で比べる。
#   - .tmp 自身と .tmp/retro-log と、その下のものではないこと。ふりかえりの記録の置き場所のため。
#   - ディレクトリであること。
#   - 消す先の下に、ほかのブランチの証拠になるディレクトリがないこと。証拠になるのは、相対パスが、
#     ローカルのブランチ、origin のブランチ、マージした PR のブランチ名と完全に一致するもの
#     (list-tmp-evidence.sh の照合と同じ)。たとえば .tmp/feature を消すと、
#     その下の .tmp/feature/x (ブランチ feature/x の証拠) まで消えるため。
#     下のディレクトリを探す find が失敗したときも、何も消さずに止まる。
#   - 消す先の下 (下の階層も含む) に、戻した印のないエミュレータの設定の控えがないこと。控えは、
#     名前が settings-before-*.txt に当たるふつうのファイル。戻した印は、<控えのパス>.restored。
#     意味は .claude/skills/emulator-check/SKILL.md の「前の控えを確かめる」の節が正。
#     控えを消すと、エミュレータの設定の元の値が分からなくなるため。/post-merge-cleanup の
#     手順 2 の確かめを飛ばして呼ばれたときも、止めるため。当たった控えは、すべてのパスを出し、
#     中身は出さない。控えを探す find が失敗したときも、何も消さずに止まる。
#   - 対象が、どのブランチの証拠でもないとき (対象の相対パスも、その上の階層も、上のブランチ名の
#     どれとも完全に一致しないとき) は、開いている Issue と、状態の分からない番号の証拠でないこと。
#     番号は、対象のパスの各段の名前と、下の全階層の名前から読み取る (読み取り方と状態の
#     分け方は list-tmp-evidence.sh と同じ)。当たったときは、当たった番号と相対パスを
#     すべて出し、何も消さない。終わっていない作業の証拠を消さないため。
#     ブランチの証拠は、Issue が開いていても消せる。ただし、ここでは main はブランチに数えない。
#     main はいつもローカルのブランチにあり、.tmp/main の下の番号の証拠を確かめられなくなるため。
#     origin/HEAD を表す HEAD という名前も、ブランチに数えない。
#
# 消し方:
#   実体のディレクトリを、中身ごと rm -r で消す。-f とワイルドカードは使わない。
#   rm -r が失敗したときは、止める。
#
# 空の親の消し方:
#   消したあと、親のディレクトリが、.tmp でなく、空であるあいだ、1 段ずつ rmdir で消す。
#   .tmp 自身は消さない。rmdir -p は、.tmp まで消すので使わない。
#   親ごとに、上の確かめのうち、リンク、途中のリンク、.tmp の外、.tmp 自身と retro-log とその下、
#   ディレクトリであること、に加えて、空であることを確かめる。
#   親の確かめに当たったときは、対象と、そこまでに消した空の親はもう消してあるので、「何も消さずに
#   止まる」にはならない。それまでに消したものの行 (消しました: と 空の親を消しました:) は、
#   標準出力に出したまま、止まった理由を標準エラー出力に出して、終了コード 1 で止まる。
#   空でない親に着いたら、そこで止める (エラーにしない)。
#   親のパスが制御文字を含むときは、消さずに、そのことを標準出力に出して止める。
#   rmdir に渡す変数が空でないことも、毎回確かめる (空のままだと、意図しない場所を消すおそれがある)。
#
# ※ 相対パスで受けるのは、呼び出す側が絶対パスを組み立てずに、list-tmp-evidence.sh の出力の
#    相対パスをそのまま渡せるようにするため。
# =============================================================

if [ "$#" -ne 2 ]; then
  echo "使い方: bin/remove-tmp-evidence.sh <PR の番号> <.tmp からの相対パス>" >&2
  exit 1
fi

pr="$1"
rel="$2"
case "$pr" in '' | *[!0-9]*) echo "PR の番号が数字ではありません。" >&2; exit 1 ;; esac
case "$rel" in
  '') echo "相対パスが空です。" >&2; exit 1 ;;
  /*) echo "相対パスが / で始まっています。" >&2; exit 1 ;;
  *[[:cntrl:]]*) echo "相対パスに制御文字を含むので消しません。" >&2; exit 1 ;;
esac

# git rev-parse が失敗したときに、dirname が空の文字列から . を返して、今いるディレクトリの
# .tmp を相手に進まないよう、代入だけで失敗を見て、空のときも止める。
git_common_dir="$(git rev-parse --path-format=absolute --git-common-dir)" || { echo "git のディレクトリを取れませんでした。" >&2; exit 1; }
[ -n "$git_common_dir" ] || { echo "git のディレクトリが空でした。" >&2; exit 1; }
main="$(dirname "$git_common_dir")"
base="$(realpath -e -- "$main/.tmp")" || { echo ".tmp がありません。" >&2; exit 1; }
base_s="$(realpath -s -- "$main/.tmp")"

# 変数 arg のパスを確かめ、実体のパスを変数 target に入れる関数 (引数を取らない)。
# 確かめに当たったときは、理由を標準エラー出力に出して、1 を返す。
check_path() {
  # 末尾の / を、いくつあってもすべて外す。
  while [ "$arg" != "${arg%/}" ]; do arg="${arg%/}"; done
  if [ -L "$arg" ]; then echo "リンクなので消しません: $arg" >&2; return 1; fi
  # 見かけのパス (.. は畳むが、リンクは辿らない) が .tmp の下にあること。
  local arg_s
  arg_s="$(realpath -s -- "$arg")" || return 1
  case "$arg_s" in "$base_s/"?*) ;; *) echo ".tmp の外のパスです: $arg" >&2; return 1 ;; esac
  local arg_rel="${arg_s#"$base_s/"}"
  target="$(realpath -e -- "$arg")" || { echo "パスがありません: $arg" >&2; return 1; }
  # 実体のパスが、見かけのパスと同じであること。食い違えば、途中にリンクがある。
  [ "$target" = "$base/$arg_rel" ] || { echo "途中にリンクがあるので消しません: $arg" >&2; return 1; }
  case "$target" in
    "$base" | "$base/retro-log" | "$base/retro-log/"*) echo "消してはいけないパスです: $target" >&2; return 1 ;;
    "$base/"?*) ;;
    *) echo ".tmp の外のパスです: $target" >&2; return 1 ;;
  esac
  [ -d "$target" ] || { echo "ディレクトリではありません: $target" >&2; return 1; }
}

arg="$main/.tmp/$rel"
check_path || exit 1

merged="$(gh pr view "$pr" --json headRefName -q .headRefName)" || exit 1
[ -n "$merged" ] || { echo "ブランチ名を取れませんでした。" >&2; exit 1; }

# 消す先の下に、ほかのブランチの証拠がないかを調べる。
# 複数のコマンドをまとめた $( ) は、最後のコマンドの終了コードしか返さないので、1 つずつ代入して失敗を見る。
local_branches="$(git for-each-ref --format='%(refname:lstrip=2)' refs/heads)" || { echo "ローカルのブランチの一覧を取れませんでした。" >&2; exit 1; }
remote_branches="$(git for-each-ref --format='%(refname:lstrip=3)' refs/remotes/origin)" || { echo "origin のブランチの一覧を取れませんでした。" >&2; exit 1; }
all_branches="$(printf '%s\n%s\n%s\n' "$local_branches" "$remote_branches" "$merged")"
# find が途中で失敗したときに、途中まで見つかった結果で進まないよう、代入で終了コードを見る。
subdirs="$(find "$target" -mindepth 1 -type d)" || { echo "下のディレクトリを探せなかったので、何も消しません: $target" >&2; exit 1; }
nested=""
while IFS= read -r s; do
  # 結果が空でも <<< は空行を 1 行渡す。ブランチの一覧の空行と当たらないよう、飛ばす。
  [ -n "$s" ] || continue
  s_rel="${s#"$base/"}"
  if printf '%s\n' "$all_branches" | grep -Fxq -- "$s_rel"; then nested="$nested $s_rel"; fi
done <<<"$subdirs"
if [ -n "$nested" ]; then echo "下にほかのブランチの証拠があるので消しません:$nested" >&2; exit 1; fi

# 消す先の下に、戻した印のないエミュレータの設定の控えがないかを調べる。
# find が途中で失敗したときに、途中まで見つかった結果で進まないよう、代入で終了コードを見る。
records="$(find "$target/" -type f -name 'settings-before-*.txt')" || { echo "控えを探せなかったので、何も消しません: $target" >&2; exit 1; }
unrestored=""
while IFS= read -r file; do
  [ -n "$file" ] && [ ! -e "$file.restored" ] || continue
  unrestored="$unrestored$file"$'\n'
done <<<"$records"
if [ -n "$unrestored" ]; then
  echo "戻した印のない控えがあるので、何も消しません。" >&2
  printf '%s' "$unrestored" >&2
  exit 1
fi

# どのブランチの証拠でもないときは、開いている Issue か状態の分からない番号の証拠でないかを調べる。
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
target_rel="${target#"$base/"}"
# 対象自身と上の階層のパスを paths に集めながら、ブランチ名と完全に一致するものを探す。
p="$target_rel"; paths=""; branch_hit=""
while :; do
  paths="$p"$'\n'"$paths"
  # origin/HEAD はブランチではないので、HEAD という名前は一致とみなさない。
  # main はいつもあるので、一致とみなすと .tmp/main の下の番号を確かめられない。
  if [ "$p" != HEAD ] && [ "$p" != main ] && printf '%s\n' "$all_branches" | grep -Fxq -- "$p"; then branch_hit=1; fi
  case "$p" in */*) p="${p%/*}" ;; *) break ;; esac
done
if [ -z "$branch_hit" ]; then
  while IFS= read -r s; do
    [ -n "$s" ] || continue
    paths="$paths${s#"$base/"}"$'\n'
  done <<<"$subdirs"
  blocking=""
  while IFS= read -r path; do
    name="${path##*/}"
    read_number
    [ -n "$number" ] || continue
    issue_state
    case "$state" in
      open) blocking="$blocking開いている Issue: #$number ($path)"$'\n' ;;
      unknown) blocking="$blocking状態の分からない番号: #$number ($path)"$'\n' ;;
    esac
  done <<<"$paths"
  if [ -n "$blocking" ]; then
    echo "開いている Issue か、状態の分からない番号の証拠があるので、何も消しません。" >&2
    printf '%s' "$blocking" >&2
    exit 1
  fi
fi

rm -r -- "$target" || { echo "消せませんでした: $target" >&2; exit 1; }
echo "消しました: $target"

# 空になった親を、.tmp の手前まで、1 段ずつ消す。
while :; do
  parent="$(dirname "$target")"
  [ -n "$parent" ] || break
  # 親が .tmp になったら終わる。
  [ "$parent" != "$base" ] || break
  # 空でない親は、そこで止める。
  [ -z "$(find "$parent" -mindepth 1 -maxdepth 1 -print -quit)" ] || break
  case "$parent" in
    *[[:cntrl:]]*) echo "空の親のパスに制御文字を含むので、消しません。手で確かめてください。"; break ;;
  esac
  arg="$parent"
  check_path || exit 1
  [ "$target" = "$parent" ] || { echo "親のパスが実体と食い違うので消しません: $parent" >&2; exit 1; }
  [ -n "$target" ] || exit 1
  rmdir -- "$target" || { echo "消せませんでした: $target" >&2; exit 1; }
  echo "空の親を消しました: $target"
done
