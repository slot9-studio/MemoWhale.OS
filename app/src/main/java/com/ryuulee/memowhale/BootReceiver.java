package com.ryuulee.memowhale;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后把还没到点的提醒重新排上（闹钟不跨重启）。 */
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        try {
            if (intent != null && Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
                int n = ReminderScheduler.rescheduleAll(ctx);
                android.util.Log.i("AI", "boot: rescheduled " + n + " reminders");
            }
        } catch (Throwable ignored) { }
    }
}
