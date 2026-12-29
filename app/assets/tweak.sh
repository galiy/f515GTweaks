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
COVER_JS=$DIR/cover.js
COVER_ON=$DIR/cover.on
COVER_HB=$DIR/cover.hb
COVER_LOG=$DIR/cover.log
COVER_ERR=$DIR/cover.err
COVER_STATE=$DIR/cover.state
FRIDA_INJECT64=/data/local/tmp/ispace/bin/frida-inject
FRIDA_INJECT32=/data/local/tmp/ispace/bin/frida-inject32
ENGINE_DEX=$DIR/engine.dex
ENGINE_TXT=$DIR/engine.txt
ENGINE_PIDFILE=$DIR/engine.pid
ENGINE_STATE=$DIR/engine.state
ENGINE_ERR=$DIR/engine.err
COVER_SO64=$DIR/gt-coverhook64.so
COVER_SO32=$DIR/gt-coverhook32.so
EVO_INJECT64=/data/local/tmp/evodeck/bin/evo-inject64
EVO_INJECT32=/data/local/tmp/evodeck/bin/evo-inject32
APP_PACKAGE=su.dsr.f515gtweaks

if [ "$(stat -c '%u:%a' "$0" 2>/dev/null)" != "0:755" ]; then
    echo ERR_BAD_HELPER
    exit 2
fi
if [ "$(stat -c '%u:%a' "$DIR" 2>/dev/null)" != "0:755" ]; then
    echo ERR_BAD_HELPER
    exit 2
fi
for f in "$DEX" "$PIDFILE" "$LOGFILE" "$ERRFILE" "$STATEFILE" "$TMP" "$COVER_JS" "$COVER_ON" "$COVER_HB" "$COVER_LOG" "$COVER_ERR" "$COVER_STATE" "$COVER_SO64" "$COVER_SO32" "$ENGINE_DEX" "$ENGINE_TXT" "$ENGINE_PIDFILE" "$ENGINE_STATE" "$ENGINE_ERR"; do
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
    cb509_state || return 1
    return 0
}

cover_pid() {
    first_pid "$(pidof com.seres.media.listen)"
}

provider_detect() {
    if [ -x "$FRIDA_INJECT64" ] || [ -x "$FRIDA_INJECT32" ]; then
        echo toolbox
        return 0
    fi
    if [ -x "$EVO_INJECT64" ] || [ -x "$EVO_INJECT32" ]; then
        echo evodesk
        return 0
    fi
    echo none
    return 0
}

cover_state_field() {
    sed -n "s/^$1=//p" "$COVER_STATE" 2>/dev/null | head -1
}

cover_agent_alive() {
    p=$(cover_pid)
    [ -n "$p" ] || return 1
    st=$(cover_state_field PID)
    [ "$st" = "$p" ] || return 1
    hb=$(cat "$COVER_HB" 2>/dev/null)
    case "$hb" in ''|*[!0-9]*) return 1 ;; esac
    nowms=$(( $(date +%s) * 1000 ))
    age=$(( nowms - hb ))
    [ "$age" -ge -60000 ] && [ "$age" -le 25000 ] || return 1
    return 0
}

cover_asset_hash() {
    prov="$1"
    if [ "$prov" = "toolbox" ]; then
        [ -s "$COVER_JS" ] || return 1
        h=$(sha256sum "$COVER_JS" 2>/dev/null | cut -d' ' -f1)
        [ -n "$h" ] || return 1
        echo "$h"
        return 0
    fi
    if [ "$prov" = "evodesk" ]; then
        p=$(cover_pid)
        case "$(readlink "/proc/$p/exe" 2>/dev/null)" in
            *64) so="$COVER_SO64" ;;
            *) so="$COVER_SO32" ;;
        esac
        [ -s "$so" ] || return 1
        h=$(sha256sum "$so" 2>/dev/null | cut -d' ' -f1)
        [ -n "$h" ] || return 1
        echo "$h"
        return 0
    fi
    return 1
}

cover_hb_fresh() {
    cover_agent_alive || return 1
    [ -r "$COVER_ON" ] || return 1
    prov=$(provider_detect)
    [ "$(cover_state_field PROVIDER)" = "$prov" ] || return 1
    h=$(cover_asset_hash "$prov") || return 1
    [ "$(cover_state_field HASH)" = "$h" ] || return 1
    return 0
}

cover_injector() {
    pid="$1"
    exe=$(readlink "/proc/$pid/exe" 2>/dev/null)
    case "$exe" in
        *64) inj="$FRIDA_INJECT64" ;;
        *) inj="$FRIDA_INJECT32" ;;
    esac
    [ -x "$inj" ] || return 1
    echo "$inj"
    return 0
}

evo_injector() {
    pid="$1"
    exe=$(readlink "/proc/$pid/exe" 2>/dev/null)
    case "$exe" in
        *64) inj="$EVO_INJECT64"; so="$COVER_SO64" ;;
        *) inj="$EVO_INJECT32"; so="$COVER_SO32" ;;
    esac
    [ -x "$inj" ] || return 1
    [ -s "$so" ] || return 1
    echo "$inj $so"
    return 0
}

cover_status_mode() {
    P=$(cover_pid)
    echo "M=$P"
    PR=$(provider_detect)
    SP=$(cover_state_field PROVIDER)
    if cover_agent_alive && [ -n "$SP" ]; then
        PR="$SP"
    fi
    echo "COVER_PROVIDER=$PR"
    if cover_hb_fresh; then
        echo "COVER_APPLIED=1"
    else
        echo "COVER_APPLIED=0"
    fi
    exit 0
}

restore_enforcing() {
    i=0
    while [ $i -lt 5 ]; do
        setenforce 1 >/dev/null 2>&1
        if [ "$(getenforce 2>/dev/null)" = "Enforcing" ]; then
            return 0
        fi
        sleep 1
        i=$((i+1))
    done
    return 1
}

cover_apply_mode() {
    PROV=$(provider_detect)
    if [ "$PROV" = "none" ]; then echo ERR_NO_PROVIDER; exit 46; fi
    P=$(cover_pid)
    if [ -z "$P" ]; then echo ERR_NO_MEDIA; exit 41; fi
    if cover_hb_fresh; then echo "OK $P"; exit 0; fi
    if [ "$PROV" = "toolbox" ]; then
        [ -s "$COVER_JS" ] || { echo ERR_NO_COVER_JS; exit 40; }
        INJ=$(cover_injector "$P") || { echo ERR_NO_FRIDA; exit 42; }
    else
        case "$(readlink "/proc/$P/exe" 2>/dev/null)" in
            *64) EVO_INJ="$EVO_INJECT64"; EVO_SO="$COVER_SO64" ;;
            *) EVO_INJ="$EVO_INJECT32"; EVO_SO="$COVER_SO32" ;;
        esac
        [ -x "$EVO_INJ" ] || { echo ERR_EVO_INJECT; exit 47; }
        [ -s "$EVO_SO" ] || { echo ERR_NO_HOOK_SO; exit 47; }
    fi
    HASH=$(cover_asset_hash "$PROV") || { if [ "$PROV" = "evodesk" ]; then echo ERR_NO_HOOK_SO; exit 47; else echo ERR_NO_COVER_JS; exit 40; fi; }
    if cover_agent_alive && [ "$(cover_state_field PROVIDER)" = "$PROV" ] && [ "$(cover_state_field HASH)" = "$HASH" ]; then
        : > "$COVER_ON" 2>/dev/null || { echo ERR_COVER_IO; exit 43; }
        chmod 644 "$COVER_ON" 2>/dev/null
        sleep 2
        if cover_hb_fresh; then echo "OK $P"; exit 0; fi
        echo ERR_COVER_STATE
        exit 45
    fi
    COVER_OWNER=$(stat -c '%u:%g' "/proc/$P" 2>/dev/null)
    [ -n "$COVER_OWNER" ] || COVER_OWNER=1000:1000
    rm -f "$COVER_ON"
    : > "$COVER_ON" 2>/dev/null || { echo ERR_COVER_IO; exit 43; }
    : > "$COVER_HB" 2>/dev/null
    : > "$COVER_LOG" 2>/dev/null
    : > "$COVER_ERR" 2>/dev/null
    chmod 644 "$COVER_ON" "$COVER_HB" "$COVER_LOG" "$COVER_ERR" 2>/dev/null
    chown "$COVER_OWNER" "$COVER_HB" "$COVER_LOG" "$COVER_ERR" 2>/dev/null
    rm -f "$COVER_STATE"
    if [ "$PROV" = "toolbox" ]; then
        timeout -s KILL 20 "$INJ" -e -p "$P" -s "$COVER_JS" </dev/null >"$COVER_ERR" 2>&1
    else
        OLDSE=$(getenforce 2>/dev/null)
        if [ "$OLDSE" = "Enforcing" ]; then
            SE_RESTORE=1
            setenforce 0 >/dev/null 2>&1
            if [ "$(getenforce 2>/dev/null)" != "Permissive" ]; then
                restore_enforcing >/dev/null 2>&1 || true
                if [ "$(getenforce 2>/dev/null)" = "Enforcing" ]; then SE_RESTORE=0; fi
                rm -f "$COVER_ON" "$COVER_STATE"
                echo ERR_SELINUX_OPEN
                exit 49
            fi
        fi
        timeout -s KILL 20 "$EVO_INJ" "$P" "$EVO_SO" </dev/null >>"$COVER_LOG" 2>>"$COVER_ERR"
        IRC=$?
        if [ "$SE_RESTORE" = "1" ]; then
            if ! restore_enforcing; then
                rm -f "$COVER_ON" "$COVER_STATE"
                echo ERR_SELINUX_RESTORE
                exit 49
            fi
            SE_RESTORE=0
        fi
        if [ $IRC -ne 0 ] || ! grep -q "INJECT_OK" "$COVER_ERR" "$COVER_LOG" 2>/dev/null; then
            R=$(tail -2 "$COVER_ERR" 2>/dev/null | tr '\n' ' ')
            rm -f "$COVER_ON" "$COVER_STATE"
            echo "ERR_EVO_INJECT_FAIL rc=$IRC $R"
            exit 48
        fi
    fi
    OK=0
    i=0
    while [ $i -lt 15 ]; do
        sleep 1
        if ! grep -Eq "cover agent start|hook start" "$COVER_LOG" 2>/dev/null; then
            i=$((i+1))
            continue
        fi
        hb=$(cat "$COVER_HB" 2>/dev/null)
        case "$hb" in
            ''|*[!0-9]*) i=$((i+1)); continue ;;
        esac
        nowms=$(( $(date +%s) * 1000 ))
        age=$(( nowms - hb ))
        if [ "$age" -ge -60000 ] && [ "$age" -le 5000 ]; then
            OK=1
            break
        fi
        i=$((i+1))
    done
    if [ $OK -ne 1 ]; then
        R=$(tail -2 "$COVER_ERR" 2>/dev/null | tr '\n' ' ')
        R2=$(tail -2 "$COVER_LOG" 2>/dev/null | tr '\n' ' ')
        rm -f "$COVER_ON" "$COVER_STATE"
        echo "ERR_COVER_AGENT $R $R2"
        exit 44
    fi
    printf 'PID=%s\nPROVIDER=%s\nHASH=%s\n' "$P" "$PROV" "$HASH" > "$COVER_STATE" 2>/dev/null
    chmod 644 "$COVER_STATE" 2>/dev/null
    if ! cover_hb_fresh; then
        rm -f "$COVER_ON" "$COVER_STATE"
        echo ERR_COVER_STATE
        exit 45
    fi
    echo "OK $P"
    exit 0
}

cover_disable_mode() {
    rm -f "$COVER_ON"
    sleep 2
    echo OK
    exit 0
}

engine_pid() {
    p=$(cat "$ENGINE_PIDFILE" 2>/dev/null)
    [ -n "$p" ] || return 1
    [ -r "/proc/$p/cmdline" ] || return 1
    cmd=$(tr '\0' ' ' < "/proc/$p/cmdline" 2>/dev/null)
    case "$cmd" in
        *"app_process"*"GtEngine"*) ;;
        *) return 1 ;;
    esac
    echo "$p"
}

engine_line_ok() {
    line=$(head -1 "$ENGINE_TXT" 2>/dev/null | tr -d '\r')
    [ -n "$line" ] || return 1
    set -- $line
    [ $# -ge 3 ] || return 1
    case "$1" in ''|*[!0-9]*) return 1 ;; esac
    nowms=$(( $(date +%s) * 1000 ))
    age=$(( nowms - $1 ))
    [ "$age" -ge -60000 ] && [ "$age" -le 5000 ] || return 1
    return 0
}

engine_alive() {
    p=$(engine_pid) || return 1
    st=$(sed -n 's/^PID=//p' "$ENGINE_STATE" 2>/dev/null | head -1)
    [ "$st" = "$p" ] || return 1
    sh=$(sed -n 's/^DEX=//p' "$ENGINE_STATE" 2>/dev/null | head -1)
    cur=$(sha256sum "$ENGINE_DEX" 2>/dev/null | cut -d' ' -f1)
    [ -n "$sh" ] && [ "$sh" = "$cur" ] || return 1
    engine_line_ok
}

engine_apply_mode() {
    if [ ! -s "$ENGINE_DEX" ]; then echo ERR_NO_ENGINE_DEX; exit 50; fi
    if engine_alive; then echo "OK $(engine_pid)"; exit 0; fi
    p=$(engine_pid) || true
    if [ -n "$p" ]; then kill -9 "$p" 2>/dev/null; sleep 1; fi
    rm -f "$ENGINE_PIDFILE" "$ENGINE_STATE"
    : > "$ENGINE_TXT" 2>/dev/null || { echo ERR_ENGINE_IO; exit 51; }
    : > "$ENGINE_ERR" 2>/dev/null
    chmod 644 "$ENGINE_TXT" "$ENGINE_ERR" 2>/dev/null
    (setsid sh -c "echo \$\$ > '$ENGINE_PIDFILE'; export CLASSPATH='$ENGINE_DEX'; exec /system/bin/app_process /system/bin su.dsr.f515gtweaks.GtEngine '$ENGINE_TXT' 100" </dev/null >"$ENGINE_ERR" 2>&1 &)
    OK=0
    i=0
    while [ $i -lt 12 ]; do
        sleep 1
        P=$(engine_pid) || { i=$((i+1)); continue; }
        if ! engine_line_ok; then
            i=$((i+1))
            continue
        fi
        line=$(head -1 "$ENGINE_TXT" 2>/dev/null)
        set -- $line
        if [ "$2" != "ERR" ] && [ "$3" != "ERR" ]; then
            OK=1
            break
        fi
        i=$((i+1))
    done
    if [ $OK -ne 1 ]; then
        R=$(head -1 "$ENGINE_TXT" 2>/dev/null)
        if [ -n "$P" ]; then kill -9 "$P" 2>/dev/null; fi
        rm -f "$ENGINE_PIDFILE" "$ENGINE_STATE"
        echo "ERR_ENGINE_DATA $R"
        exit 52
    fi
    EDEX=$(sha256sum "$ENGINE_DEX" 2>/dev/null | cut -d' ' -f1)
    printf 'PID=%s\nDEX=%s\n' "$P" "$EDEX" > "$ENGINE_STATE" 2>/dev/null
    chmod 644 "$ENGINE_STATE" 2>/dev/null
    if ! engine_alive; then
        rm -f "$ENGINE_STATE"
        echo ERR_ENGINE_STATE
        exit 53
    fi
    echo "OK $P"
    exit 0
}

engine_disable_mode() {
    p=$(engine_pid) || true
    if [ -n "$p" ]; then
        kill -9 "$p" 2>/dev/null
        i=0
        while [ $i -lt 30 ] && [ -d "/proc/$p" ]; do
            sleep 0.1 2>/dev/null || sleep 1
            i=$((i+1))
        done
    fi
    rm -f "$ENGINE_PIDFILE" "$ENGINE_STATE"
    echo OK
    exit 0
}

engine_status_mode() {
    P=$(engine_pid) || true
    echo "E=$P"
    if engine_alive; then
        echo "ENGINE_APPLIED=1"
    else
        echo "ENGINE_APPLIED=0"
    fi
    echo "ENGINE_DEX=$(sha256sum "$ENGINE_DEX" 2>/dev/null | cut -d' ' -f1)"
    exit 0
}

SE_RESTORE=0
cleanup_se() {
    if [ "$SE_RESTORE" = "1" ]; then
        restore_enforcing >/dev/null 2>&1 || true
    fi
}
trap cleanup_se EXIT

acquire_update_lock() {
    rm_ok=0
    i=0
    while [ $i -lt 4 ]; do
        if mkdir "$DIR/update.lock" 2>/dev/null; then
            echo $$ > "$DIR/update.lock/pid"
            return 0
        fi
        lp=$(cat "$DIR/update.lock/pid" 2>/dev/null)
        case "$lp" in
            ''|*[!0-9]*) ;;
            *) if [ -d "/proc/$lp" ]; then return 1; fi ;;
        esac
        sleep 1
        lp=$(cat "$DIR/update.lock/pid" 2>/dev/null)
        case "$lp" in
            ''|*[!0-9]*) ;;
            *) if [ -d "/proc/$lp" ]; then return 1; fi ;;
        esac
        mv "$DIR/update.lock" "$DIR/update.stale.$$" 2>/dev/null && rm -rf "$DIR/update.stale.$$"
        i=$((i+1))
    done
    return 1
}

release_update_lock() {
    own=$(cat "$DIR/update.lock/pid" 2>/dev/null)
    if [ "$own" = "$$" ]; then
        rm -rf "$DIR/update.lock"
    fi
}

update_install_mode() {
    trap '' HUP
    APK="$2"
    CACHE_DIR="$3"
    [ -n "$CACHE_DIR" ] || CACHE_DIR="$DIR"
    RESULT="$CACHE_DIR/update.result"
    LOGF="$CACHE_DIR/update.log"
    REMOTE="$DIR/update.apk"
    if ! acquire_update_lock; then
        exit 99
    fi
    trap 'release_update_lock' EXIT
    rm -f "$RESULT" "$LOGF"
    if cp -f "$APK" "$REMOTE" && chmod 644 "$REMOTE"; then
        cmd package install-incremental -r "$REMOTE" > "$LOGF" 2>&1
        RC=$?
    else
        echo "cp failed" > "$LOGF" 2>/dev/null
        RC=1
    fi
    rm -f "$APK" "$REMOTE" "$REMOTE.idsig"
    printf '%s\n' "$RC" > "$RESULT.tmp" 2>/dev/null
    chmod 644 "$RESULT.tmp" "$LOGF" 2>/dev/null
    mv -f "$RESULT.tmp" "$RESULT" 2>/dev/null
    release_update_lock
    if [ "$RC" -eq 0 ]; then
        am start -n 'su.dsr.f515gtweaks/.MainActivity' >/dev/null 2>&1
    fi
    exit $RC
}

lock_owner_alive() {
    lp=$(cat "$DIR/update.lock/pid" 2>/dev/null)
    case "$lp" in
        ''|*[!0-9]*) return 1 ;;
    esac
    [ -d "/proc/$lp" ] || return 1
    cmd=$(tr '\0' ' ' < "/proc/$lp/cmdline" 2>/dev/null)
    case "$cmd" in
        *"tweak.sh"*"update_install"*) return 0 ;;
        *) return 1 ;;
    esac
}

update_cleanup_mode() {
    if [ -d "$DIR/update.lock" ]; then
        if lock_owner_alive; then echo BUSY; exit 0; fi
        sleep 1
        if lock_owner_alive; then echo BUSY; exit 0; fi
        mv "$DIR/update.lock" "$DIR/update.stale.$$" 2>/dev/null && rm -rf "$DIR/update.stale.$$"
    fi
    rm -f "$DIR/update.apk" "$DIR/update.apk.idsig" "$DIR/update.result" "$DIR/update.log"
    echo OK
    exit 0
}

grant_mode() {
    cmd appops set "$APP_PACKAGE" RUN_ANY_IN_BACKGROUND allow >/dev/null 2>&1 || true
    cmd appops set "$APP_PACKAGE" POST_NOTIFICATION ignore >/dev/null 2>&1 || true
    dumpsys deviceidle whitelist +"$APP_PACKAGE" >/dev/null 2>&1 || true
    echo OK
    exit 0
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
    chmod 644 "$LOGFILE" "$ERRFILE" 2>/dev/null
    chown 1000:1000 "$LOGFILE" "$ERRFILE" 2>/dev/null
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
    if [ $CB -ne 0 ]; then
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
        if [ $CONFIRMED -ne 1 ]; then
            echo ERR_UNREGISTER
            exit 32
        fi
    fi
    echo "OK ${C:-none}"
    exit 0
    ;;
cover)
    case "$2" in
        status) cover_status_mode ;;
        apply) cover_apply_mode ;;
        disable) cover_disable_mode ;;
        *) echo ERR_BAD_MODE; exit 2 ;;
    esac
    ;;
grant)
    grant_mode
    ;;
update_install)
    update_install_mode "$@"
    ;;
update_cleanup)
    update_cleanup_mode
    ;;
engine)
    case "$2" in
        status) engine_status_mode ;;
        apply) engine_apply_mode ;;
        disable) engine_disable_mode ;;
        *) echo ERR_BAD_MODE; exit 2 ;;
    esac
    ;;
*)
    echo ERR_BAD_MODE
    exit 2
    ;;
esac
