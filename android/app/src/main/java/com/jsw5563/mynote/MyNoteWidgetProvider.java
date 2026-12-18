package com.jsw5563.mynote;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.RemoteViews;

public class MyNoteWidgetProvider extends AppWidgetProvider {

    public static final String EXTRA_WIDGET_ACTION = "com.jsw5563.mynote.EXTRA_WIDGET_ACTION";
    public static final String EXTRA_MEMO_ID = "com.jsw5563.mynote.EXTRA_MEMO_ID";

    public static void updateAllWidgets(Context context) {
        if (context == null) return;
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName component = new ComponentName(context, MyNoteWidgetProvider.class);
        int[] appWidgetIds = manager.getAppWidgetIds(component);
        if (appWidgetIds == null || appWidgetIds.length == 0) return;

        for (int appWidgetId : appWidgetIds) {
            updateSingleWidget(context, manager, appWidgetId);
        }
        manager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list);
    }

    static void updateSingleWidget(Context context, AppWidgetManager manager, int appWidgetId) {
        WidgetStore.WidgetState state = WidgetStore.loadState(context);
        boolean widgetDark = state.resolvedWidgetIsDark();
        int layoutId = widgetDark ? R.layout.widget_mynote_dark : R.layout.widget_mynote;
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutId);

        if (state.bgOpacity <= 0) {
            views.setViewVisibility(R.id.widget_bg_image, android.view.View.GONE);
        } else {
            views.setViewVisibility(R.id.widget_bg_image, android.view.View.VISIBLE);
            int alpha255 = Math.max(0, Math.min(255, Math.round(state.bgOpacity * 2.55f)));
            views.setInt(R.id.widget_bg_image, "setImageAlpha", alpha255);
        }

        views.setTextViewText(R.id.widget_count, String.valueOf(state.totalCount));

        // Open app when tapping header or empty view
        Intent openAppIntent = new Intent(context, MainActivity.class);
        openAppIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openAppPending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 1,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_header, openAppPending);
        views.setOnClickPendingIntent(R.id.widget_empty, openAppPending);

        // Quick-add (+) button opens new memo editor directly
        Intent addIntent = new Intent(context, MainActivity.class);
        addIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        addIntent.putExtra(EXTRA_WIDGET_ACTION, "new");
        PendingIntent addPending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 2,
                addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        views.setOnClickPendingIntent(R.id.widget_add_btn, addPending);

        // Bind scrollable memo list service
        Intent serviceIntent = new Intent(context, MyNoteWidgetService.class);
        serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
        serviceIntent.setData(Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME)));
        views.setRemoteAdapter(R.id.widget_list, serviceIntent);
        views.setEmptyView(R.id.widget_list, R.id.widget_empty);

        // Template PendingIntent for tapping individual memo rows
        Intent itemTemplateIntent = new Intent(context, MainActivity.class);
        itemTemplateIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int templateFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            templateFlags |= PendingIntent.FLAG_MUTABLE;
        }
        PendingIntent itemTemplatePending = PendingIntent.getActivity(
                context,
                appWidgetId * 10 + 3,
                itemTemplateIntent,
                templateFlags
        );
        views.setPendingIntentTemplate(R.id.widget_list, itemTemplatePending);

        manager.updateAppWidget(appWidgetId, views);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        if (appWidgetIds == null) return;
        for (int appWidgetId : appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId);
        }
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetIds, R.id.widget_list);
    }
}
