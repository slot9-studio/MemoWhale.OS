package com.ryuulee.memowhale;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 提醒到点：弹一条通知（点它进那条备忘）。 */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "memo_reminder";

    @Override public void onReceive(Context ctx, Intent intent) {
        long id = intent == null ? 0 : intent.getLongExtra("reminder_id", 0);
        if (id == 0) return;
        ReminderStore.Item it = ReminderStore.findById(ctx, id);
        if (it == null || it.done) return;

        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "备忘提醒", NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("备忘到了你设的时间点");
            nm.createNotificationChannel(ch);
        }

        Intent open = new Intent(ctx, DetailActivity.class);
        open.putExtra("id", it.memoId);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(ctx, (int) (id % Integer.MAX_VALUE), open, flags);

        String title = (it.title == null || it.title.isEmpty()) ? "备忘提醒" : it.title;
        Notification n;
        if (Build.VERSION.SDK_INT >= 26) {
            n = new Notification.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(title)
                    .setContentText("你给这条备忘设了提醒")
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
        } else {
            n = new Notification.Builder(ctx)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle(title)
                    .setContentText("你给这条备忘设了提醒")
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
        }
        try { nm.notify((int) (id % Integer.MAX_VALUE), n); } catch (Throwable ignored) { }
        ReminderStore.markDone(ctx, id);
    }
}
