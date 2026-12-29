#!/system/bin/sh
# F515 G-Tweaks helper: manages root media-key listener daemon
# usage: tweak.sh status|apply|disable

DIR=/data/local/tmp/f515gtweaks
DEX=$DIR/listener.dex
PIDFILE=$DIR/listener.pid
LOGFILE=$DIR/listener.log
ERRFILE=$DIR/listener.err
STATEFILE=$DIR/state
TMP="$STATEFILE.tmp"

if [ "$(stat -c '%u:%a' "$0" 2>/dev/null)" != "0:755" ]; then
    echo ERR_BAD_HELPER
    exit 2
fi
if [ "$(stat -c '%u:%a' "$DIR" 2>/dev/null)" != "0:755" ]; then
    echo ERR_BAD_HELPER
    exit 2
fi
for f in "$PIDFILE" "$LOGFILE" "$ERRFILE" "$STATEFILE" "$TMP"; do
    if [ -L "$f" ]; then
        rm -f "$f"
    fi
done

first_pid() {
    set -- $1
    echo "$1"
}

core_pid() {
    first_pid "$(pidof com.core.system.service)"
}

read_listener_pid() {
    p=$(cat "$PIDFILE" 2>/dev/null)
    [ -n "$p" ] || return 1
    [ -r "/proc/$p/cmdline" ] || return 1
    cmd=$(tr '\0' ' ' < "/proc/$p/cmdline" 2>/dev/null)
    case "$cmd" in
        *"app_process"*"GtListener"*) ;;
        *) return 1 ;;
    esac
    echo "$p"
}

stop_listener() {
    p=$(read_listener_pid)
    if [ -n "$p" ]; then
        kill -9 "$p" 2>/dev/null
        i=0
        while [ $i -lt 40 ] && [ -d "/proc/$p" ]; do
            sleep 0.1 2>/dev/null || sleep 1
            i=$((i+1))
        done
        if [ -d "/proc/$p" ]; then
            echo ERR_LISTENER_STOP
            return 1
        fi
    fi
    rm -f "$PIDFILE" "$STATEFILE"
    return 0
}

dex_sum() {
    sha256sum "$DEX" 2>/dev/null | cut -d' ' -f1
}

cb509_state() {
    local_out=$(dumpsys activity service com.core.system.service/.CoreSystemServer 2>/dev/null)
    if [ -z "$local_out" ]; then
        return 2
    fi
    if echo "$local_out" | grep -q "list.sceneType: 525"; then
        return 0
    fi
    return 1
}

state_ok() {
    [ -r "$STATEFILE" ] || return 1
    sc=$(sed -n 's/^CORE=//p' "$STATEFILE" 2>/dev/null)
    sp=$(sed -n 's/^PID=//p' "$STATEFILE" 2>/dev/null)
    sd=$(sed -n 's/^DEX=//p' "$STATEFILE" 2>/dev/null)
    [ -n "$sc" ] && [ -n "$sp" ] && [ -n "$sd" ] || return 1
    c=$(core_pid)
    [ -n "$c" ] && [ "$c" = "$sc" ] || return 1
    lp=$(read_listener_pid)
    [ -n "$lp" ] && [ "$lp" = "$sp" ] || return 1
    [ "$(dex_sum)" = "$sd" ] || return 1
    cb509_state
    if [ $? -eq 1 ]; then
        return 1
    fi
    return 0
}

case "$1" in
status)
    C=$(core_pid)
    L=$(read_listener_pid)
    echo "S=$C"
    echo "L=$L"
    if state_ok; then
        echo "APPLIED=1"
    else
        echo "APPLIED=0"
    fi
    exit 0
    ;;
apply)
    if [ ! -s "$DEX" ]; then echo ERR_NO_DEX; exit 22; fi
    if state_ok; then echo "OK $(read_listener_pid)"; exit 0; fi
    if ! stop_listener; then echo ERR_LISTENER_STOP; exit 27; fi
    C=$(core_pid)
    if [ -z "$C" ]; then echo ERR_NO_CORE; exit 21; fi
    : > "$LOGFILE" 2>/dev/null
    : > "$ERRFILE" 2>/dev/null
    chmod 666 "$LOGFILE" "$ERRFILE" 2>/dev/null
    (setsid runcon u:r:shell:s0 sh -c "echo \$\$ > '$PIDFILE'; export CLASSPATH='$DEX'; exec /system/bin/app_process /system/bin GtListener" </dev/null >"$ERRFILE" 2>&1 &)
    READY=0
    i=0
    while [ $i -lt 20 ]; do
        sleep 1
        if grep -q "READY pid=" "$LOGFILE" 2>/dev/null; then
            READY=1
            break
        fi
        if ! read_listener_pid >/dev/null 2>&1; then
            if [ $i -ge 2 ]; then
                break
            fi
        fi
        i=$((i+1))
    done
    if [ $READY -ne 1 ]; then
        R=$(tail -2 "$LOGFILE" 2>/dev/null | tr '\n' ' ')
        stop_listener
        echo "ERR_LISTENER_START $R"
        exit 23
    fi
    L=$(read_listener_pid)
    C2=$(core_pid)
    if [ -z "$L" ] || [ -z "$C2" ] || [ "$C2" != "$C" ]; then
        stop_listener
        echo ERR_CORE_CHANGED
        exit 24
    fi
    i=0
    CB=2
    while [ $i -lt 5 ]; do
        cb509_state
        CB=$?
        [ $CB -eq 0 ] && break
        [ $CB -eq 1 ] && break
        sleep 1
        i=$((i+1))
    done
    if [ $CB -eq 1 ]; then
        stop_listener
        echo ERR_LISTENER_STATE
        exit 25
    fi
    D=$(dex_sum)
    printf 'CORE=%s\nPID=%s\nDEX=%s\n' "$C2" "$L" "$D" > "$TMP" 2>/dev/null
    chmod 644 "$TMP" 2>/dev/null
    mv -f "$TMP" "$STATEFILE" 2>/dev/null
    if ! state_ok; then
        stop_listener
        echo ERR_LISTENER_STATE
        exit 26
    fi
    echo "OK $L"
    exit 0
    ;;
disable)
    if ! stop_listener; then echo ERR_LISTENER_STOP; exit 31; fi
    C=$(core_pid)
    if [ -n "$C" ]; then
        i=0
        CONFIRMED=0
        LAST=2
        while [ $i -lt 10 ]; do
            cb509_state
            LAST=$?
            if [ $LAST -eq 1 ]; then
                CONFIRMED=1
                break
            fi
            sleep 1
            i=$((i+1))
        done
        if [ $CONFIRMED -ne 1 ] && [ $LAST -eq 0 ]; then
            echo ERR_UNREGISTER
            exit 32
        fi
    fi
    echo "OK ${C:-none}"
    exit 0
    ;;
*)
    echo ERR_BAD_MODE
    exit 2
    ;;
esac
