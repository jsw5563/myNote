package com.jsw5563.mynote;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class WidgetStore {
    private static final String PREFS_NAME = "mynote_widget_prefs";
    private static final String KEY_STATE_JSON = "widget_state_json";

    public static final class MemoItem {
        public final String id;
        public final String title;
        public final String content;
        public final boolean isPinned;
        public final String scheduleText;
        public final boolean hasTime;
        public final int photoCount;

        public MemoItem(
                String id,
                String title,
                String content,
                boolean isPinned,
                String scheduleText,
                boolean hasTime,
                int photoCount) {
            this.id = id;
            this.title = title;
            this.content = content;
            this.isPinned = isPinned;
            this.scheduleText = scheduleText;
            this.hasTime = hasTime;
            this.photoCount = photoCount;
        }
    }

    public static final class WidgetState {
        public final boolean isDark;
        public final String widgetThemeMode;
        public final int bgOpacity;
        public final int totalCount;
        public final List<MemoItem> items;

        public WidgetState(
                boolean isDark,
                String widgetThemeMode,
                int bgOpacity,
                int totalCount,
                List<MemoItem> items) {
            this.isDark = isDark;
            this.widgetThemeMode = widgetThemeMode != null ? widgetThemeMode : "auto";
            this.bgOpacity = Math.max(0, Math.min(100, bgOpacity));
            this.totalCount = totalCount;
            this.items = items;
        }

        public boolean resolvedWidgetIsDark() {
            if ("dark".equals(widgetThemeMode)) return true;
            if ("light".equals(widgetThemeMode)) return false;
            return isDark;
        }
    }

    private WidgetStore() {}

    public static void saveState(Context context, String json) {
        if (context == null || json == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_STATE_JSON, json).commit();
    }

    public static WidgetState loadState(Context context) {
        List<MemoItem> items = new ArrayList<>();
        if (context == null) {
            return new WidgetState(false, "auto", 100, 0, items);
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_STATE_JSON, null);
        if (raw == null || raw.isEmpty()) {
            return new WidgetState(false, "auto", 100, 0, items);
        }

        try {
            JSONObject obj = new JSONObject(raw);
            boolean isDark = "dark".equals(obj.optString("theme", "light"));
            String widgetThemeMode = obj.optString("widgetThemeMode", "auto");
            if (!"light".equals(widgetThemeMode) && !"dark".equals(widgetThemeMode)) {
                widgetThemeMode = "auto";
            }
            int bgOpacity = obj.optInt("widgetBgOpacity", 100);
            JSONArray arr = obj.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject itemObj = arr.optJSONObject(i);
                    if (itemObj == null) continue;
                    items.add(new MemoItem(
                            itemObj.optString("id", ""),
                            itemObj.optString("title", "제목 없음"),
                            itemObj.optString("content", ""),
                            itemObj.optBoolean("isPinned", false),
                            itemObj.optString("scheduleText", ""),
                            itemObj.optBoolean("hasTime", false),
                            itemObj.optInt("photoCount", 0)
                    ));
                }
            }
            int totalCount = obj.optInt("totalCount", items.size());
            return new WidgetState(isDark, widgetThemeMode, bgOpacity, totalCount, items);
        } catch (Exception e) {
            return new WidgetState(false, "auto", 100, 0, items);
        }
    }
}
