#!/system/bin/sh

set -u

APP="${CONSOLE_NAME:-__CONSOLE_NAME__}"
export CONSOLE_NAME="$APP"

say() { echo "[$APP] $*"; }
die() { echo "[$APP] ERROR: $*" >&2; exit 1; }

[ -f "$0" ] || die "run it as a file: sh console.sh"

banner() {
    w=${COLUMNS:-0}
    case "$w" in ''|*[!0-9]*) w=0 ;; esac
    [ "$w" -gt 0 ] || w=$(stty size 2>/dev/null | awk '{print $2}')
    case "$w" in ''|*[!0-9]*) w=0 ;; esac
    if [ "$w" -ge 44 ]; then
        printf '%s\n' '__BANNER_ART__'
        printf '%b' '\033[38;5;245m'"$APP"' - arm64 ELF + pty terminal\033[0m\n\n'
    else
        printf '%b' '\033[38;5;245m'
        printf '%s\n' '+------------------------------+' \
                      '+  arm64 ELF + pty terminal    +' \
                      '+------------------------------+'
        printf '%b' '\033[38;5;51m'"$APP"'\033[38;5;245m (narrow term)\033[0m\n\n'
    fi
    printf '%b' '\033[0m'
}

CONSOLE_SECURE=""
CONSOLE_LOG=""
CONSOLE_VOLKEY=""
NOUI=0
for a in "$@"; do
    case "$a" in
        --debug-vis)  CONSOLE_DEBUGVIS=1 ;;   # 安全层已常开, 这两个参数保留但无效
        --log)        CONSOLE_LOG=1 ;;
        --no-log)     CONSOLE_LOG=0 ;;
        --volkeys)    CONSOLE_VOLKEY=1 ;;
        --no-volkeys) CONSOLE_VOLKEY=0 ;;
        --no-ui)      NOUI=1 ;;
        --hidden)     CONSOLE_HIDDEN=1 ;;
        --stop)       DO_STOP=1 ;;
        --help|-h)
            banner
            echo "usage: sh $APP.sh [options]"
            echo "  窗口安全层常开: 任何 app 截图/录屏都拍不到本窗口"
            echo "  --debug-vis            仅调试用: 关掉 secure 层, 让截图能拍到窗口"
            echo "  --log / --no-log       是否写日志 (默认不写; 写了也是 0600 私有文件)"
            echo "  --volkeys / --no-volkeys"
            echo "                         音量+ 显示 / 音量- 隐藏 (默认关, 用悬浮球)"
            echo "  --no-ui                不开窗口, 直接在当前终端起一个 sh"
            echo "  --hidden               启动后窗口保持隐藏(只留悬浮球/不弹窗)"
            echo "  --stop                 结束正在运行的实例"
            echo "  (默认: 悬浮球模式 + 不记录任何日志 + 配置在私有目录)"
            exit 0 ;;
    esac
done

[ "${CONSOLE_REEXEC:-0}" = "1" ] || banner
EB=$(grep -n '^__CONSOLE_ELF_B64__$' "$0" | head -1 | cut -d: -f1)
DB=$(grep -n '^__CONSOLE_DEX_B64__$' "$0" | head -1 | cut -d: -f1)
RB=$(grep -n '^__CONSOLE_RISH_B64__$' "$0" | head -1 | cut -d: -f1)
NB=$(grep -n '^__CONSOLE_RISHDEX_B64__$' "$0" | head -1 | cut -d: -f1)
FB=$(grep -n '^__CONSOLE_FONT_B64__$' "$0" | head -1 | cut -d: -f1)
unpack_rish() {
    d=$1
    [ -n "$RB" ] && [ -n "$NB" ] || return 1
    mkdir -p "$d" 2>/dev/null || return 1
    sed -n "$((RB + 1)),$((NB - 1))p" "$0" | base64 -d > "$d/rish" 2>/dev/null
    if [ -n "$FB" ]; then DXE=$((FB - 1)); else DXE=$(wc -l < "$0"); fi
    sed -n "$((NB + 1)),${DXE}p" "$0" | sed '/__CONSOLE_END__/,$d' \
        | base64 -d > "$d/rish_shizuku.dex" 2>/dev/null
    if [ ! -s "$d/rish" ] || [ ! -s "$d/rish_shizuku.dex" ]; then
        rm -rf "$d"
        return 1
    fi
    chmod 755 "$d/rish" 2>/dev/null
    chmod 400 "$d/rish_shizuku.dex" 2>/dev/null
    [ -s "$d/rish" ] && [ -s "$d/rish_shizuku.dex" ] || return 1
    return 0
}
app_id_of_uid() {
    pm list packages -U 2>/dev/null | grep -F "uid:$1" | head -1 \
        | sed 's/^package://; s/ uid:.*$//'
}
find_rish() {
    for p in rish /system/bin/rish /system/xbin/rish \
             /data/local/tmp/rish /data/adb/rish \
             /sdcard/Android/data/moe.shizuku.privileged.api/files/rish \
             /storage/emulated/0/Android/data/moe.shizuku.privileged.api/files/rish; do
        if [ "$p" = "rish" ]; then
            command -v rish >/dev/null 2>&1 && { command -v rish; return 0; }
        elif [ -f "$p" ]; then
            echo "$p"; return 0
        fi
    done
    return 1
}

if [ "${CONSOLE_REEXEC:-0}" = "1" ] && [ -n "${CONSOLE_RISHDIR:-}" ]; then
    RISHB_TMP="$CONSOLE_RISHDIR"
    CONSOLE_RISHDIR=""
fi
UID_NOW=$(id -u 2>/dev/null || echo 1)

if [ "$UID_NOW" != "0" ] && [ "$UID_NOW" != "2000" ]; then

    if [ "${CONSOLE_REEXEC:-0}" = "1" ]; then
        say "rish elevation failed: uid=$UID_NOW (need 0 or 2000). exit"
        exit 1
    fi
    PRE="CONSOLE_REEXEC=1"
    [ -n "${CONSOLE_LOG:-}" ] && PRE="$PRE CONSOLE_LOG=$CONSOLE_LOG"
    say "uid=$UID_NOW (not root) - using rish (Shizuku) ..."
    RISHB=""
    APPID=$(app_id_of_uid "$UID_NOW")
    for b in /dev /data/local/tmp "${TMPDIR:-/tmp}" \
             ${APPID:+/data/data/$APPID/cache} \
             ${APPID:+/data/user/0/$APPID/cache}; do
        [ -d "$b" ] || continue
        (: > "$b/.w_$$") 2>/dev/null || continue
        rm -f "$b/.w_$$" 2>/dev/null
        RISHB="$b/console.rish.$$"
        break
    done
    RISH=""
    if [ -n "$RISHB" ] && unpack_rish "$RISHB"; then
        RISH="$RISHB/rish"
        say "rish: embedded (unpacked: $RISHB)"
    else
        RISHB=""
        RISH=$(find_rish) || RISH=""
        if [ -n "$RISH" ]; then
            say "rish: system ($RISH)"
        fi
    fi
    if [ -z "$RISH" ]; then
        say "rish not found (no embedded rish, Shizuku not installed?). exit"
        exit 1
    fi
    if [ -z "${RISH_APPLICATION_ID:-}" ]; then
        RISH_APPLICATION_ID=$(app_id_of_uid "$UID_NOW")
        [ -n "$RISH_APPLICATION_ID" ] || RISH_APPLICATION_ID="com.android.shell"
    fi
    export RISH_APPLICATION_ID
    say "rish app id: $RISH_APPLICATION_ID"
    sh "$RISH" -c "$PRE CONSOLE_RISHDIR=$RISHB sh '$0' $*"
    RC=$?
    [ -n "$RISHB" ] && rm -rf "$RISHB" 2>/dev/null
    exit $RC
fi

if [ "$UID_NOW" = "0" ]; then
    say "uid=0 (root)"
else
    say "uid=$UID_NOW (shell via rish)"
fi

if [ "$NOUI" = "1" ]; then
    say "no-ui mode: starting interactive shell here"
    exec /system/bin/sh -i
fi

PRIV="/data/local/tmp/.${APP}-$UID_NOW"
mkdir -p "$PRIV" 2>/dev/null
chmod 700 "$PRIV" 2>/dev/null
CONF_FILE="${CONSOLE_CONF:-$PRIV/console.conf}"

# ---------- 实例管理 (进程已伪装成内核线程, 不能用 pidof 了) ----------
PIDF="$PRIV/.pid"
CPIDF="$PRIV/.cpid"

alive() {
    [ -f "$PIDF" ] || return 1
    P=$(cat "$PIDF" 2>/dev/null)
    [ -n "$P" ] || return 1
    kill -0 "$P" 2>/dev/null
}

stop_instance() {
    for f in "$CPIDF" "$PIDF"; do
        [ -f "$f" ] || continue
        P=$(cat "$f" 2>/dev/null)
        [ -n "$P" ] || continue
        if kill -0 "$P" 2>/dev/null; then
            kill -TERM "$P" 2>/dev/null
        fi
    done
    sleep 1
    for f in "$CPIDF" "$PIDF"; do
        [ -f "$f" ] || continue
        P=$(cat "$f" 2>/dev/null)
        [ -n "$P" ] || continue
        if kill -0 "$P" 2>/dev/null; then
            kill -KILL "$P" 2>/dev/null
        fi
    done
    rm -f "$PIDF" "$CPIDF"
}

if [ "${DO_STOP:-0}" = "1" ]; then
    if alive; then
        stop_instance
        say "stopped."
    else
        stop_instance
        say "not running."
    fi
    exit 0
fi
for old in "/data/local/tmp/.${APP}/console.conf" "/data/local/tmp/${APP}.conf"; do
    [ -f "$CONF_FILE" ] && break
    [ -f "$old" ] || continue
    cp "$old" "$CONF_FILE" 2>/dev/null && say "conf    : migrated from $old"
done
[ -f "$CONF_FILE" ] || ( : > "$CONF_FILE" ) 2>/dev/null
chmod 600 "$CONF_FILE" 2>/dev/null
CONSOLE_CONF="$CONF_FILE"
export CONSOLE_CONF
say "conf    : $CONF_FILE"
[ -z "${CONSOLE_LOG:-}" ] && CONSOLE_LOG=0
[ -n "${CONSOLE_VOLKEY:-}" ] && export CONSOLE_VOLKEY
[ -n "${CONSOLE_LOG:-}" ] && export CONSOLE_LOG
[ -n "${CONSOLE_HIDDEN:-}" ] && export CONSOLE_STARTHIDDEN=1
[ -n "${CONSOLE_DEBUGVIS:-}" ] && export CONSOLE_DEBUGVIS
export CONSOLE_LOG
TMPBASE=/dev
if [ ! -d "$TMPBASE" ] || ! (: > "$TMPBASE/.w_$$") 2>/dev/null; then
    TMPBASE=/data/local/tmp
fi
rm -f "$TMPBASE/.w_$$" 2>/dev/null
[ -d "$TMPBASE" ] || TMPBASE="${TMPDIR:-/tmp}"
RND=$(cut -c1-8 /proc/sys/kernel/random/uuid 2>/dev/null)
case "$RND" in ''|*[!0-9a-zA-Z-]*) RND="$$" ;; esac
TMP="$TMPBASE/.m.$RND"

mkdir -p "$TMP" 2>/dev/null || die "cannot create $TMP"
chmod 700 "$TMP" 2>/dev/null

LOGF="/dev/null"
if [ "$CONSOLE_LOG" = "1" ]; then
    LOGF="$PRIV/${APP}.log"
    # 注意: `: > file` 是特殊内建, 重定向失败会让 mksh 直接退出, 所以套子 shell
    if ! ( : > "$LOGF" ) 2>/dev/null; then
        LOGF="$TMP/${APP}.log"
        ( : > "$LOGF" ) 2>/dev/null || LOGF="/dev/null"
    fi
    chmod 600 "$LOGF" 2>/dev/null
    say "log     : $LOGF"
else
    say "log     : off (不落盘)"
fi

cleanup() {
    trap - EXIT INT TERM HUP
    rm -rf "$TMP" 2>/dev/null
}
trap cleanup EXIT INT TERM HUP

[ -n "$EB" ] && [ -n "$DB" ] || die "payload markers not found"

sed -n "$((EB + 1)),$((DB - 1))p" "$0" | base64 -d > "$TMP/.k" 2>/dev/null \
    || die "decode ELF failed"
if [ -n "$RB" ]; then DEXEND=$((RB - 1)); else DEXEND=$(wc -l < "$0"); fi
sed -n "$((DB + 1)),${DEXEND}p" "$0" | base64 -d > "$TMP/.d" 2>/dev/null \
    || die "decode dex failed"
if [ -n "$FB" ]; then
    sed -n "$((FB + 1)),\$p" "$0" | sed '/__CONSOLE_END__/,$d' \
        | base64 -d > "$TMP/font.ttf" 2>/dev/null
    if [ -s "$TMP/font.ttf" ]; then
        chmod 644 "$TMP/font.ttf" 2>/dev/null
        CONSOLE_FONT="$TMP/font.ttf"
        export CONSOLE_FONT
        say "font     : embedded ($(wc -c < "$TMP/font.ttf") bytes)"
    else
        rm -f "$TMP/font.ttf" 2>/dev/null
        say "font     : embedded unpack failed, using system"
    fi
fi
[ -s "$TMP/.k" ] || die "ELF is empty"
[ -s "$TMP/.d" ] || die "dex is empty"
chmod 755 "$TMP/.k"
chmod 644 "$TMP/.d"
[ -n "${RISHB_TMP:-}" ] && rm -rf "$RISHB_TMP" 2>/dev/null
RISHB_TMP=""
say "unpacked: $TMP"
say "tmp      : uid=$(id -u) $(ls -ld "$TMP" 2>/dev/null | awk '{print $1, $3":"$4}')"

if command -v setsid >/dev/null 2>&1; then
    setsid sh -c '"$0"; r=$?; echo "[$2] window closed (rc=$r), temp dir removed"; rm -rf "$1"' \
        "$TMP/.k" "$TMP" "$APP" < /dev/null >> "$LOGF" 2>&1 &
else
    (
        "$TMP/.k"
        r=$?
        rm -rf "$TMP"
        echo "[$APP] window closed (rc=$r), temp dir removed"
    ) < /dev/null >> "$LOGF" 2>&1 &
fi

trap - EXIT INT TERM HUP
sleep 3

if alive; then
    say "window is up (background, detached)."
    if [ "$LOGF" != "/dev/null" ]; then say "tail: tail -f $LOGF"; fi
else
    say "warning: window did not stay up."
    say "---- last lines of $LOGF ----"
    tail -20 "$LOGF" 2>/dev/null | sed 's/^/  /'
    say "-----------------------------"
fi
exit 0
