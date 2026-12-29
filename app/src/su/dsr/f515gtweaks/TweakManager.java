package su.dsr.f515gtweaks;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

final class TweakManager {
    static final String KEY_WHEEL_MEDIA = "wheel_media_enabled";
    static final String KEY_CLUSTER_COVER = "cluster_cover_enabled";
    static final String KEY_CLUSTER_ENGINE = "cluster_engine_enabled";
    private static final String PREFS = "gtweaks_prefs";
    private static final String KEY_RETRY = "boot_retry_count";
    private static final int MAX_RETRIES = 18;
    private static final long RETRY_DELAY_MS = 10000L;
    private static final Object LOCK = new Object();

    private TweakManager() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isWheelMediaEnabled(Context context) {
        return prefs(context).getBoolean(KEY_WHEEL_MEDIA, false);
    }

    static void setWheelMediaEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_WHEEL_MEDIA, enabled).apply();
    }

    static boolean isClusterCoverEnabled(Context context) {
        return prefs(context).getBoolean(KEY_CLUSTER_COVER, false);
    }

    static void setClusterCoverEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_CLUSTER_COVER, enabled).apply();
    }

    static boolean isClusterEngineEnabled(Context context) {
        return prefs(context).getBoolean(KEY_CLUSTER_ENGINE, false);
    }

    static void setClusterEngineEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_CLUSTER_ENGINE, enabled).apply();
    }

    static boolean hasEnabledTweaks(Context context) {
        return isWheelMediaEnabled(context) || isClusterCoverEnabled(context) || isClusterEngineEnabled(context);
    }

    private static void updateWatchdog(Context context) {
        if (hasEnabledTweaks(context)) {
            WatchdogJobService.scheduleWatchdog(context);
        } else {
            WatchdogJobService.cancelWatchdog(context);
        }
    }

    static final class CoverStatus {
        boolean rootOk;
        boolean applied;
        String provider = "";
        String error;

        boolean applied() {
            return this.applied;
        }
    }

    static CoverStatus readCoverStatus(Context context) {
        synchronized (LOCK) {
            CoverStatus status = new CoverStatus();
            Privilege privilege = new Privilege(context);
            Privilege.Result helper;
            try {
                helper = WheelMediaTweak.installHelper(context, privilege);
            } catch (Exception e) {
                status.error = message(e);
                return status;
            }
            if (!helper.ok) {
                status.error = describeError(helper);
                return status;
            }
            Privilege.Result result = ClusterCoverTweak.runHelper(privilege, "status");
            if (!result.ok) {
                status.error = describeError(result);
                return status;
            }
            status.rootOk = true;
            for (String line : result.output.split("\n")) {
                String t = line.trim();
                if (t.equals("COVER_APPLIED=1")) {
                    status.applied = true;
                } else if (t.startsWith("COVER_PROVIDER=")) {
                    status.provider = t.substring("COVER_PROVIDER=".length()).trim();
                }
            }
            return status;
        }
    }

    static Privilege.Result applyClusterCover(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result js = ClusterCoverTweak.writeJs(context, privilege);
                if (!js.ok) {
                    return js;
                }
                Privilege.Result hooks = ClusterCoverTweak.writeHooks(context, privilege);
                if (!hooks.ok) {
                    return hooks;
                }
                Privilege.Result result = ClusterCoverTweak.runHelper(privilege, "apply");
                if (result.ok) {
                    setClusterCoverEnabled(context, true);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static Privilege.Result disableClusterCover(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result result = ClusterCoverTweak.runHelper(privilege, "disable");
                if (result.ok) {
                    setClusterCoverEnabled(context, false);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static final class Status {
        boolean rootOk;
        boolean applied;
        String error;

        boolean applied() {
            return this.applied;
        }

        boolean clean() {
            return !this.applied;
        }
    }

    static Status readStatus(Context context) {
        synchronized (LOCK) {
            Status status = new Status();
            Privilege privilege = new Privilege(context);
            Privilege.Result helper;
            try {
                helper = WheelMediaTweak.installHelper(context, privilege);
            } catch (Exception e) {
                status.error = message(e);
                return status;
            }
            if (!helper.ok) {
                status.error = describeError(helper);
                return status;
            }
            Privilege.Result result = WheelMediaTweak.runHelper(privilege, "status");
            if (!result.ok) {
                status.error = describeError(result);
                return status;
            }
            status.rootOk = true;
            for (String line : result.output.split("\n")) {
                line = line.trim();
                if (line.equals("APPLIED=1")) {
                    status.applied = true;
                }
            }
            return status;
        }
    }

    static Privilege.Result applyWheelMedia(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result dex = WheelMediaTweak.writeListenerDex(context, privilege);
                if (!dex.ok) {
                    return dex;
                }
                Privilege.Result result = WheelMediaTweak.runHelper(privilege, "apply");
                if (result.ok) {
                    setWheelMediaEnabled(context, true);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static Privilege.Result disableWheelMedia(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result result = WheelMediaTweak.runHelper(privilege, "disable");
                if (result.ok) {
                    setWheelMediaEnabled(context, false);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                } else if (result.output != null && result.output.contains("ERR_UNREGISTER")) {
                    setWheelMediaEnabled(context, false);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                    WatchdogJobService.scheduleKickDelayed(context, 10000L);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static final class EngineStatus {
        boolean rootOk;
        boolean daemonOk;
        String error;

        boolean applied() {
            return this.daemonOk;
        }

        boolean clean() {
            return !this.daemonOk;
        }
    }

    static EngineStatus readEngineStatus(Context context) {
        synchronized (LOCK) {
            EngineStatus status = new EngineStatus();
            Privilege privilege = new Privilege(context);
            Privilege.Result helper;
            try {
                helper = WheelMediaTweak.installHelper(context, privilege);
            } catch (Exception e) {
                status.error = message(e);
                return status;
            }
            if (!helper.ok) {
                status.error = describeError(helper);
                return status;
            }
            Privilege.Result result = EngineTweak.runHelper(privilege, "status");
            if (!result.ok) {
                status.error = describeError(result);
                return status;
            }
            status.rootOk = true;
            String fileDex = null;
            for (String line : result.output.split("\n")) {
                String t = line.trim();
                if (t.equals("ENGINE_APPLIED=1")) {
                    status.daemonOk = true;
                } else if (t.startsWith("ENGINE_DEX=")) {
                    fileDex = t.substring("ENGINE_DEX=".length()).trim();
                }
            }
            String assetDex = EngineTweak.assetDexSha256(context);
            if (status.daemonOk && assetDex != null && fileDex != null && !assetDex.equals(fileDex)) {
                status.daemonOk = false;
            }
            return status;
        }
    }

    static Privilege.Result applyClusterEngine(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result dex = EngineTweak.writeDex(context, privilege);
                if (!dex.ok) {
                    return dex;
                }
                Privilege.Result result = EngineTweak.runHelper(privilege, "apply");
                if (result.ok) {
                    setClusterEngineEnabled(context, true);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static Privilege.Result disableClusterEngine(Context context) {
        synchronized (LOCK) {
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (!helper.ok) {
                    return helper;
                }
                Privilege.Result result = EngineTweak.runHelper(privilege, "disable");
                if (result.ok) {
                    setClusterEngineEnabled(context, false);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    updateWatchdog(context);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    private static boolean permissionsApplied = false;

    static void ensurePermissions(Context context) {
        synchronized (LOCK) {
            if (permissionsApplied) return;
            try {
                Privilege privilege = new Privilege(context);
                Privilege.Result helper = WheelMediaTweak.installHelper(context, privilege);
                if (helper.ok) {
                    Privilege.Result r = privilege.exec("sh '" + WheelMediaTweak.HELPER + "' grant");
                    if (r.ok) permissionsApplied = true;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    static void repairIfNeeded(Context context) {
        synchronized (LOCK) {
            ensurePermissions(context);
            boolean anyError = false;
            boolean wheelEnabled = isWheelMediaEnabled(context);
            Status wheel = readStatus(context);
            if (!wheel.rootOk) {
                anyError = wheelEnabled;
            } else if (wheelEnabled && !wheel.applied()) {
                if (!applyWheelMedia(context).ok) {
                    anyError = true;
                }
            } else if (!wheelEnabled && !wheel.clean()) {
                if (!disableWheelMedia(context).ok) {
                    anyError = true;
                }
            }

            boolean coverEnabled = isClusterCoverEnabled(context);
            CoverStatus cover = readCoverStatus(context);
            if (!cover.rootOk) {
                anyError = anyError || coverEnabled;
            } else if (coverEnabled && !cover.applied()) {
                if (!applyClusterCover(context).ok) {
                    anyError = true;
                }
            } else if (!coverEnabled && cover.applied()) {
                if (!disableClusterCover(context).ok) {
                    anyError = true;
                }
            }

            boolean engineEnabled = isClusterEngineEnabled(context);
            EngineStatus engine = readEngineStatus(context);
            if (!engine.rootOk) {
                anyError = anyError || engineEnabled;
            } else if (engineEnabled && !engine.applied()) {
                if (!applyClusterEngine(context).ok) {
                    anyError = true;
                }
            } else if (!engineEnabled && !engine.clean()) {
                if (!disableClusterEngine(context).ok) {
                    anyError = true;
                }
            }

            if (anyError) {
                scheduleRetryIfAllowed(context);
            } else {
                prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                updateWatchdog(context);
            }
        }
    }

    private static void scheduleRetryIfAllowed(Context context) {
        int attempts = prefs(context).getInt(KEY_RETRY, 0);
        if (attempts < MAX_RETRIES) {
            prefs(context).edit().putInt(KEY_RETRY, attempts + 1).apply();
            WatchdogJobService.scheduleKickDelayed(context, RETRY_DELAY_MS);
        }
    }

    static String describeError(Privilege.Result result) {
        String out = result.output == null ? "" : result.output.trim();
        if (out.contains("ERR_NO_CORE")) {
            return "не найден процесс com.core.system.service";
        }
        if (out.contains("ERR_NO_MEDIA")) {
            return "не найден процесс com.seres.media.listen";
        }
        if (out.contains("ERR_NO_FRIDA")) {
            return "не найден frida-inject (iSpace) для инъекции";
        }
        if (out.contains("ERR_NO_COVER_JS")) {
            return "не найден cover.js";
        }
        if (out.contains("ERR_COVER_IO")) {
            return "не удалось подготовить файлы cover в /data/local/tmp/f515gtweaks";
        }
        if (out.contains("ERR_COVER_AGENT")) {
            return "агент скрытия обложки не запустился: " + out;
        }
        if (out.contains("ERR_COVER_STATE")) {
            return "агент скрытия обложки не подтвердил работу";
        }
        if (out.contains("ERR_NO_PROVIDER")) {
            return "для этого твика нужен iSpace Toolbox или EvoDesk — установите один из них";
        }
        if (out.contains("ERR_NO_HOOK_SO")) {
            return "не найден gt-coverhook.so для EvoDesk-варианта";
        }
        if (out.contains("ERR_EVO_INJECT_FAIL")) {
            return "инъекция хука через EvoDesk не удалась: " + out;
        }
        if (out.contains("ERR_EVO_INJECT")) {
            return "не найден рабочий evo-inject (EvoDesk)";
        }
        if (out.contains("ERR_SELINUX_OPEN") || out.contains("ERR_SELINUX_RESTORE")) {
            return "не удалось безопасно переключить/вернуть режим SELinux для инъекции EvoDesk";
        }
        if (out.contains("ERR_NO_ENGINE_DEX")) {
            return "не найден engine.dex";
        }
        if (out.contains("ERR_ENGINE_IO")) {
            return "не удалось подготовить engine.txt";
        }
        if (out.contains("ERR_ENGINE_DATA")) {
            return "нет данных телеметрии от CarService: " + out;
        }
        if (out.contains("ERR_ENGINE_STATE")) {
            return "мост телеметрии не подтвердил работу";
        }
        if (out.contains("ERR_OVERLAY_START")) {
            return "не удалось показать окно на приборке (проверьте разрешение оверлея)";
        }
        if (out.contains("ERR_NO_DEX")) {
            return "не найден listener.dex";
        }
        if (out.contains("ERR_CORE_CHANGED")) {
            return "процесс com.core.system.service перезапустился во время применения";
        }
        if (out.contains("ERR_LISTENER_STOP")) {
            return "не удалось остановить слушатель клавиш";
        }
        if (out.contains("ERR_UNREGISTER")) {
            return "callback слушателя не снялся в политике клавиш";
        }
        if (out.contains("ERR_LISTENER_START")) {
            return "не удалось запустить слушатель клавиш: " + out;
        }
        if (out.contains("ERR_LISTENER_STATE")) {
            return "слушатель не зарегистрировался в политике клавиш";
        }
        if (out.contains("ERR_BAD_HELPER")) {
            return "helper-скрипт или каталог имеет неверного владельца";
        }
        if (out.contains("ERR_BAD_DIR")) {
            return "не удалось подготовить каталог /data/local/tmp/f515gtweaks";
        }
        if (out.contains("ERR_WRITE")) {
            return "не удалось записать файл на устройстве";
        }
        if (out.isEmpty()) {
            return "код " + result.rc;
        }
        return out;
    }

    private static String message(Exception e) {
        String message = e.getMessage();
        if (message == null || message.isEmpty()) {
            message = e.getClass().getSimpleName();
        }
        return message;
    }
}
