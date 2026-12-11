package ie.turlyb.dotwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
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
    }

    static final String SEPARATOR = "     •     ";

    /** The ticker line: every open task, joined, prefixed with ⚠ when the last refresh failed. */
    static String tickerText(Context c, Store s) {
        if (!s.configured()) return "Tap to set up dot";
        List<String> tasks = s.tasks();
        String err = s.lastError();
        if (s.cachedBody() == null) return err.isEmpty() ? "Loading…" : "⚠ " + err;

        String body = tasks.isEmpty() ? c.getString(R.string.all_clear) : String.join(SEPARATOR, tasks);
        if (err.isEmpty()) return body;
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.lastSuccessMs()));
        return "⚠ " + time + SEPARATOR + body;
    }

    private static RemoteViews build(Context c, int widgetId, boolean refreshing) {
        Store s = new Store(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setTextViewText(R.id.ticker, tickerText(c, s));

        // Tapping the text (or anywhere but ⟳) opens dot, or settings until it's set up.
        PendingIntent open = openIntent(c, s, widgetId);
        v.setOnClickPendingIntent(R.id.root, open);
        v.setOnClickPendingIntent(R.id.ticker, open);

        Intent refresh = new Intent(c, DotWidgetProvider.class).setAction(ACTION_REFRESH);
        v.setOnClickPendingIntent(R.id.refresh,
                PendingIntent.getBroadcast(c, 0, refresh, immutable(PendingIntent.FLAG_UPDATE_CURRENT)));
        v.setViewVisibility(R.id.refresh, s.configured() ? View.VISIBLE : View.GONE);
        // Dim the ⟳ while a manual refresh is running (the text stays put so the scroll isn't reset).
        v.setInt(R.id.refresh, "setImageAlpha", refreshing ? 90 : 255);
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

    private static int immutable(int flags) {
        return flags | PendingIntent.FLAG_IMMUTABLE;
    }
}
