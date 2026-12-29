package su.dsr.f515gtweaks;

import android.content.Context;
import android.content.SharedPreferences;

final class TweakManager {
    static final String KEY_WHEEL_MEDIA = "wheel_media_enabled";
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
                    WatchdogJobService.scheduleWatchdog(context);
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
                    WatchdogJobService.cancelWatchdog(context);
                } else if (result.output != null && result.output.contains("ERR_UNREGISTER")) {
                    setWheelMediaEnabled(context, false);
                    prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                    WatchdogJobService.scheduleKickDelayed(context, 10000L);
                }
                return result;
            } catch (Exception e) {
                return new Privilege.Result(false, -1, message(e));
            }
        }
    }

    static void repairIfNeeded(Context context) {
        synchronized (LOCK) {
            boolean enabled = isWheelMediaEnabled(context);
            Status status = readStatus(context);
            if (!status.rootOk) {
                scheduleRetryIfAllowed(context);
                return;
            }
            if (enabled && !status.applied()) {
                Privilege.Result result = applyWheelMedia(context);
                if (!result.ok) {
                    scheduleRetryIfAllowed(context);
                }
            } else if (!enabled && !status.clean()) {
                Privilege.Result result = disableWheelMedia(context);
                if (!result.ok) {
                    scheduleRetryIfAllowed(context);
                }
            } else {
                prefs(context).edit().putInt(KEY_RETRY, 0).apply();
                if (enabled) {
                    WatchdogJobService.scheduleWatchdog(context);
                } else {
                    WatchdogJobService.cancelWatchdog(context);
                }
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
