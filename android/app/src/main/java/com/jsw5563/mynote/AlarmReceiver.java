package com.jsw5563.mynote;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;

public class AlarmReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;

        AlarmScheduler.ensureNotificationChannel(context);

        String memoId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID);
        String title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE);
        String content = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_CONTENT);
        String alarmTime = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TIME);

        if (title == null || title.trim().isEmpty()) {
            title = "마이노트 알림";
        }
        String body = (content != null && !content.trim().isEmpty())
                ? content.trim()
                : ((alarmTime != null && !alarmTime.isEmpty())
                        ? alarmTime + " 예정된 할 일을 확인해 주세요"
                        : "예정된 할 일을 확인해 주세요");

        Intent openIntent = new Intent(context, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (memoId != null && !memoId.isEmpty()) {
            openIntent.putExtra(MyNoteWidgetProvider.EXTRA_WIDGET_ACTION, "edit");
            openIntent.putExtra(MyNoteWidgetProvider.EXTRA_MEMO_ID, memoId);
        }

        int notifId = AlarmScheduler.requestCodeForId(memoId);
        PendingIntent contentPending = PendingIntent.getActivity(
                context,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder builder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(context, AlarmScheduler.CHANNEL_ID)
                : new Notification.Builder(context);

        Bitmap largeIcon = BitmapFactory.decodeResource(context.getResources(), R.mipmap.ic_launcher);

        builder.setSmallIcon(R.drawable.ic_stat_mynote)
                .setLargeIcon(largeIcon)
                .setContentTitle("⏰ " + title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_REMINDER)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(contentPending);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @SuppressWarnings("deprecation")
            int highPriority = Notification.PRIORITY_HIGH;
            @SuppressWarnings("deprecation")
            int defaultsAll = Notification.DEFAULT_ALL;
            builder.setPriority(highPriority).setDefaults(defaultsAll);
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            try {
                manager.notify(notifId, builder.build());
            } catch (SecurityException ignored) {}
        }

        AlarmScheduler.markAlarmFired(context, memoId);
    }
}
