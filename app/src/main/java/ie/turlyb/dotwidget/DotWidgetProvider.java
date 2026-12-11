package ie.turlyb.dotwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.RemoteViews;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

public class DotWidgetProvider extends AppWidgetProvider {

    static final String ACTION_REFRESH = "ie.turlyb.dotwidget.REFRESH";

    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        renderAll(c);
        RefreshJobService.ensurePeriodic(c);
        RefreshJobService.runSoon(c);
    }

    @Override
    public void onEnabled(Context c) {
        RefreshJobService.ensurePeriodic(c);
    }

    @Override
    public void onDisabled(Context c) {
        RefreshJobService.cancelAll(c); // last widget removed
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION_REFRESH.equals(intent.getAction())) {
            // Refresh tapped: show it's happening, then fetch right away (not via the job queue).
            renderAll(c, true);
            PendingResult pr = goAsync();
            Context app = c.getApplicationContext();
            new Thread(() -> {
                try { Fetcher.refreshAndRender(app); } finally { pr.finish(); }
            }, "dot-refresh").start();
            return;
        }
        super.onReceive(c, intent);
    }

    static void renderAll(Context c) { renderAll(c, false); }

    static void renderAll(Context c, boolean refreshing) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(c);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(c, DotWidgetProvider.class));
        for (int id : ids) mgr.updateAppWidget(id, build(c, id, refreshing));
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.list);
    }

    private static RemoteViews build(Context c, int widgetId, boolean refreshing) {
        Store s = new Store(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        List<String> tasks = s.tasks();
        boolean everLoaded = s.cachedBody() != null;

        // Header: "dot · 4 open"
        v.setTextViewText(R.id.title, everLoaded
                ? c.getString(R.string.app_name) + " · " + tasks.size() + " open"
                : c.getString(R.string.app_name));

        // Status: time of last good fetch; ⚠ when the latest attempt failed.
        String status;
        String err = s.lastError();
        String time = s.lastSuccessMs() > 0
                ? DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.lastSuccessMs()))
                : "";
        if (refreshing) status = "…";
        else if (!s.configured()) status = "";
        else if (!err.isEmpty()) status = everLoaded ? "⚠ " + time : "⚠ " + err;
        else status = time;
        v.setTextViewText(R.id.status, status);

        // The list, fed by TaskListService. Unique data URI per widget so each gets its own adapter.
        Intent svc = new Intent(c, TaskListService.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
        svc.setData(Uri.parse("dotwidget://list/" + widgetId));
        v.setRemoteAdapter(R.id.list, svc);
        v.setEmptyView(R.id.list, R.id.empty);
        v.setTextViewText(R.id.empty, !s.configured() ? "Tap to set up"
                : everLoaded ? c.getString(R.string.all_clear)
                : (err.isEmpty() ? "Loading…" : "⚠ " + err));

        // Taps: header, empty text and every row open dot (or settings until it's set up).
        PendingIntent open = openIntent(c, s, widgetId);
        v.setOnClickPendingIntent(R.id.title, open);
        v.setOnClickPendingIntent(R.id.status, open);
        v.setOnClickPendingIntent(R.id.empty, open);
        v.setPendingIntentTemplate(R.id.list, openTemplate(c, s, widgetId));

        Intent refresh = new Intent(c, DotWidgetProvider.class).setAction(ACTION_REFRESH);
        v.setOnClickPendingIntent(R.id.refresh,
                PendingIntent.getBroadcast(c, 0, refresh, immutable(PendingIntent.FLAG_UPDATE_CURRENT)));
        v.setViewVisibility(R.id.refresh, s.configured() ? View.VISIBLE : View.GONE);
        return v;
    }

    /**
     * Every tap goes to OpenActivity (explicit, inside this app), which then opens dot's URL.
     * Android 14 refuses a mutable PendingIntent wrapping an implicit intent (ACTION_VIEW + URL),
     * and list-row templates have to be mutable, so the URL can't go in the PendingIntent itself.
     */
    private static Intent openTarget(Context c) {
        return new Intent(c, OpenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private static PendingIntent openIntent(Context c, Store s, int widgetId) {
        return PendingIntent.getActivity(c, 1000 + widgetId, openTarget(c),
                immutable(PendingIntent.FLAG_UPDATE_CURRENT));
    }

    /** List rows need a mutable template so each row's fill-in intent can be merged in. */
    private static PendingIntent openTemplate(Context c, Store s, int widgetId) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        return PendingIntent.getActivity(c, 2000 + widgetId, openTarget(c), flags);
    }

    private static int immutable(int flags) {
        return flags | PendingIntent.FLAG_IMMUTABLE;
    }
}
