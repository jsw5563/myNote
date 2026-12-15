package com.jsw5563.mynote;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.Set;

public final class AlarmScheduler {

    public static final String CHANNEL_ID = "mynote_alarms_v1";
    public static final String EXTRA_ALARM_ID = "com.jsw5563.mynote.EXTRA_ALARM_ID";
    public static final String EXTRA_ALARM_TITLE = "com.jsw5563.mynote.EXTRA_ALARM_TITLE";
    public static final String EXTRA_ALARM_CONTENT = "com.jsw5563.mynote.EXTRA_ALARM_CONTENT";
    public static final String EXTRA_ALARM_TIME = "com.jsw5563.mynote.EXTRA_ALARM_TIME";

    private static final String PREFS_NAME = "mynote_alarm_prefs";
    private static final String KEY_ALARMS_JSON = "scheduled_alarms_json";

    private AlarmScheduler() {}

    public static void ensureNotificationChannel(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return;

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "마이노트 할 일 알림",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("설정한 일정 및 알림 시간에 맞춰 푸시 알림을 보내드려요");
        channel.enableVibration(true);
        channel.setVibrationPattern(new long[]{0, 260, 140, 260});
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

        Uri soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        channel.setSound(soundUri, attrs);
        manager.createNotificationChannel(channel);
    }

    public static int requestCodeForId(String memoId) {
        if (memoId == null || memoId.isEmpty()) return 1;
        int hash = memoId.hashCode() & 0x7fffffff;
        return hash == 0 ? 1 : hash;
    }

    public static void syncAlarms(Context context, String alarmsJson) {
        if (context == null) return;
        ensureNotificationChannel(context);

        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String oldJson = prefs.getString(KEY_ALARMS_JSON, "[]");

        Set<String> oldIds = extractIds(oldJson);
        JSONArray validFutureAlarms = new JSONArray();
        Set<String> newIds = new HashSet<>();
        long now = System.currentTimeMillis();

        try {
            JSONArray incoming = new JSONArray(alarmsJson != null ? alarmsJson : "[]");
            for (int i = 0; i < incoming.length(); i++) {
                JSONObject item = incoming.optJSONObject(i);
                if (item == null) continue;
                String id = item.optString("id", "").trim();
                long triggerAt = item.optLong("triggerAtMillis", 0L);
                if (id.isEmpty() || triggerAt <= now - 5_000L) continue;

                validFutureAlarms.put(item);
                newIds.add(id);
                scheduleSingle(
                        context,
                        id,
                        item.optString("title", "할 일 알림"),
                        item.optString("content", ""),
                        item.optString("alarmTime", ""),
                        Math.max(triggerAt, now + 1_000L)
                );
            }
        } catch (Exception ignored) {}

        for (String oldId : oldIds) {
            if (!newIds.contains(oldId)) {
                cancelSingle(context, oldId);
            }
        }

        prefs.edit().putString(KEY_ALARMS_JSON, validFutureAlarms.toString()).commit();
    }

    public static void rescheduleAllFromStorage(Context context) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_ALARMS_JSON, "[]");
        syncAlarms(context, saved);
    }

    public static void markAlarmFired(Context context, String memoId) {
        if (context == null || memoId == null || memoId.isEmpty()) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_ALARMS_JSON, "[]");
        JSONArray remaining = new JSONArray();
        try {
            JSONArray arr = new JSONArray(saved);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item == null) continue;
                if (!memoId.equals(item.optString("id", ""))) {
                    remaining.put(item);
                }
            }
        } catch (Exception ignored) {}
        prefs.edit().putString(KEY_ALARMS_JSON, remaining.toString()).commit();
    }

    private static Set<String> extractIds(String json) {
        Set<String> ids = new HashSet<>();
        try {
            JSONArray arr = new JSONArray(json != null ? json : "[]");
            for (int i = 0; i < arr.length(); i++) {
                JSONObject item = arr.optJSONObject(i);
                if (item != null) {
                    String id = item.optString("id", "").trim();
                    if (!id.isEmpty()) ids.add(id);
                }
            }
        } catch (Exception ignored) {}
        return ids;
    }

    private static void scheduleSingle(
            Context context,
            String memoId,
            String title,
            String content,
            String alarmTime,
            long triggerAtMillis) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        Intent intent = new Intent(context, AlarmReceiver.class);
        intent.putExtra(EXTRA_ALARM_ID, memoId);
        intent.putExtra(EXTRA_ALARM_TITLE, title);
        intent.putExtra(EXTRA_ALARM_CONTENT, content);
        intent.putExtra(EXTRA_ALARM_TIME, alarmTime);

        PendingIntent pending = PendingIntent.getBroadcast(
                context,
                requestCodeForId(memoId),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (alarmManager.canScheduleExactAlarms()) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
                } else {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
                }
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
            }
        } catch (SecurityException e) {
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending);
            } catch (Exception ignored) {}
        } catch (Exception ignored) {}
    }

    private static void cancelSingle(Context context, String memoId) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;
        Intent intent = new Intent(context, AlarmReceiver.class);
        PendingIntent pending = PendingIntent.getBroadcast(
                context,
                requestCodeForId(memoId),
                intent,
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE
        );
        if (pending != null) {
            alarmManager.cancel(pending);
            pending.cancel();
        }
    }
}
