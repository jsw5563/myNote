package com.jsw5563.mynote;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MyNoteWidgetService extends RemoteViewsService {
    private static final Pattern DDAY_PATTERN =
            Pattern.compile("(?<![A-Za-z0-9])(D-DAY|D-\\d+|D\\+\\d+)(?![A-Za-z0-9])");

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new MemoRemoteViewsFactory(getApplicationContext());
    }

    private static final class MemoRemoteViewsFactory implements RemoteViewsFactory {
        private final Context context;
        private boolean isDark = false;
        private List<WidgetStore.MemoItem> items = new ArrayList<>();

        MemoRemoteViewsFactory(Context context) {
            this.context = context;
        }

        @Override
        public void onCreate() {
            reload();
        }

        @Override
        public void onDataSetChanged() {
            reload();
        }

        private void reload() {
            WidgetStore.WidgetState state = WidgetStore.loadState(context);
            this.isDark = state.resolvedWidgetIsDark();
            this.items = state.items;
        }

        @Override
        public void onDestroy() {
            items.clear();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        private CharSequence formatSubWithDDayColors(String text) {
            Matcher matcher = DDAY_PATTERN.matcher(text);
            if (!matcher.find()) {
                return text;
            }
            SpannableString span = new SpannableString(text);
            int todayColor = isDark ? Color.parseColor("#FF5A67") : Color.parseColor("#F04452");
            int otherColor = isDark ? Color.parseColor("#38BDF8") : Color.parseColor("#0EA5E9");
            do {
                String token = matcher.group(1);
                int color = "D-DAY".equals(token) ? todayColor : otherColor;
                int start = matcher.start(1);
                int end = matcher.end(1);
                span.setSpan(new ForegroundColorSpan(color), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } while (matcher.find());
            return span;
        }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= items.size()) {
                return null;
            }
            WidgetStore.MemoItem item = items.get(position);
            int layoutId = isDark ? R.layout.widget_memo_item_dark : R.layout.widget_memo_item_light;
            RemoteViews row = new RemoteViews(context.getPackageName(), layoutId);

            row.setViewVisibility(R.id.widget_item_pin, item.isPinned ? View.VISIBLE : View.GONE);
            row.setTextViewText(R.id.widget_item_title, item.title);

            StringBuilder sub = new StringBuilder();
            if (item.scheduleText != null && !item.scheduleText.isEmpty()) {
                sub.append(item.hasTime ? "⏰ " : "📅 ").append(item.scheduleText);
            }
            if (item.content != null && !item.content.isEmpty()) {
                if (sub.length() > 0) sub.append(" · ");
                sub.append(item.content);
            }
            if (sub.length() > 0) {
                row.setViewVisibility(R.id.widget_item_sub, View.VISIBLE);
                row.setTextViewText(R.id.widget_item_sub, formatSubWithDDayColors(sub.toString()));
            } else {
                row.setViewVisibility(R.id.widget_item_sub, View.GONE);
            }

            if (item.photoCount > 0) {
                row.setViewVisibility(R.id.widget_item_photo, View.VISIBLE);
                row.setTextViewText(R.id.widget_item_photo, "📷 " + item.photoCount);
            } else {
                row.setViewVisibility(R.id.widget_item_photo, View.GONE);
            }

            // Clicking the row opens the memo in the editor
            Intent editFill = new Intent();
            editFill.putExtra(MyNoteWidgetProvider.EXTRA_WIDGET_ACTION, "edit");
            editFill.putExtra(MyNoteWidgetProvider.EXTRA_MEMO_ID, item.id);
            row.setOnClickFillInIntent(R.id.widget_item_root, editFill);

            // Clicking the circle check toggles completion
            Intent toggleFill = new Intent();
            toggleFill.putExtra(MyNoteWidgetProvider.EXTRA_WIDGET_ACTION, "toggle");
            toggleFill.putExtra(MyNoteWidgetProvider.EXTRA_MEMO_ID, item.id);
            row.setOnClickFillInIntent(R.id.widget_item_check, toggleFill);

            return row;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 2;
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public boolean hasStableIds() {
            return false;
        }
    }
}
