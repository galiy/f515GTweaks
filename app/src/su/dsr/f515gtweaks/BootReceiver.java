package su.dsr.f515gtweaks;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            return;
        }
        if (UpdateManager.isAutoUpdateEnabled(context)) {
            UpdateJobService.scheduleAutoUpdate(context);
            UpdateJobService.scheduleImmediateCheck(context);
        } else {
            UpdateJobService.cancelAutoUpdate(context);
        }
        if (!TweakManager.hasEnabledTweaks(context)) {
            WatchdogJobService.cancelWatchdog(context);
            return;
        }
        WatchdogJobService.scheduleWatchdog(context);
        WatchdogJobService.scheduleKick(context);
    }
}
