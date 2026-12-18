package com.jsw5563.mynote;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

public class MyNoteWidgetService extends RemoteViewsService {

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
                row.setTextViewText(R.id.widget_item_sub, sub.toString());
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
