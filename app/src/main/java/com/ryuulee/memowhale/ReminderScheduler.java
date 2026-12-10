package com.ryuulee.memowhale;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * 提醒的排程（B3）。用 `setAndAllowWhileIdle`（非精确）而不是精确闹钟：
 * 精确闹钟在 Android 12+ 要 `SCHEDULE_EXACT_ALARM` 权限，用户可能拒；
 * 提醒这个东西差几分钟没关系，**能保证送达更重要**。
 */
public final class ReminderScheduler {

    private ReminderScheduler() { }

    public static void schedule(Context ctx, ReminderStore.Item it) {
        if (it == null || it.at <= System.currentTimeMillis()) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(ctx, it.id);
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.at, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, it.at, pi);
            }
        } catch (Throwable ignored) { }
    }

    public static void cancel(Context ctx, long id) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        try { am.cancel(pending(ctx, id)); } catch (Throwable ignored) { }
    }

    /** 开机/重装后重新排：只排还没到点、还没完成的。 */
    public static int rescheduleAll(Context ctx) {
        int n = 0;
        long now = System.currentTimeMillis();
        List<ReminderStore.Item> all = ReminderStore.list(ctx);
        for (ReminderStore.Item it : all) {
            if (it.done) continue;
            if (it.at <= now) continue;
            schedule(ctx, it);
            n++;
        }
        return n;
    }

    private static PendingIntent pending(Context ctx, long id) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction("com.ryuulee.memowhale.REMIND");
        i.putExtra("reminder_id", id);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        // 每条提醒一个独立 requestCode，否则会互相顶掉
        return PendingIntent.getBroadcast(ctx, (int) (id % Integer.MAX_VALUE), i, flags);
    }
}
