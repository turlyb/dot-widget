package ie.turlyb.dotwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import java.text.DateFormat;
import java.util.ArrayList;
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
            // Refresh tapped: fetch right away (not via the job queue). No "refreshing" redraw:
            // touching the widget mid-scroll is what scrambled the ticker.
            PendingResult pr = goAsync();
            Context app = c.getApplicationContext();
            new Thread(() -> {
                try { Fetcher.refreshAndRender(app); } finally { pr.finish(); }
            }, "dot-refresh").start();
            return;
        }
        super.onReceive(c, intent);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager mgr, int id, Bundle options) {
        renderAll(c); // resized: re-cut the ticker pages to the new width
    }

    /** Redraw every widget from scratch (alternating layouts forces a fresh inflate). */
    static void renderAll(Context c) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(c);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(c, DotWidgetProvider.class));
        Store s = new Store(c);
        int layout = s.nextLayoutIsB() ? R.layout.widget_b : R.layout.widget;
        for (int id : ids) mgr.updateAppWidget(id, build(c, mgr, id, layout));
        s.setRenderedSignature(s.currentSignature());
    }

    /** Redraw only if the tasks/status differ from what's on screen, so the ticker isn't restarted. */
    static void renderIfChanged(Context c) {
        Store s = new Store(c);
        if (!s.currentSignature().equals(s.renderedSignature())) renderAll(c);
    }

    private static final int MAX_ITEMS = 20;

    /** What scrolls past: every open task (the first, most important, in bold). */
    static List<Ticker.Item> tickerItems(Context c, Store s) {
        int text = c.getColor(R.color.widget_text);
        int dim = c.getColor(R.color.widget_text_dim);
        List<Ticker.Item> items = new ArrayList<>();
        if (!s.configured()) { items.add(new Ticker.Item("Tap to set up", false, text)); return items; }
        if (s.cachedBody() == null) {
            String err = s.lastError();
            items.add(new Ticker.Item(err.isEmpty() ? "Loading…" : "Can't reach dot", false, dim));
            return items;
        }
        List<String> tasks = s.tasks();
        if (tasks.isEmpty()) { items.add(new Ticker.Item(c.getString(R.string.all_clear), false, text)); return items; }
        for (int i = 0; i < Math.min(MAX_ITEMS, tasks.size()); i++) {
            items.add(new Ticker.Item(tasks.get(i), i == 0, text));
        }
        return items;
    }

    /** Label above the ticker: "Next up", or what's wrong. */
    static String labelText(Context c, Store s) {
        if (!s.configured()) return c.getString(R.string.app_name);
        String err = s.lastError();
        if (err.isEmpty()) return c.getString(R.string.next_up);
        if (s.lastSuccessMs() == 0) return "⚠ " + err;
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.lastSuccessMs()));
        return "⚠ " + err + " · last updated " + time;
    }

    // Horizontal space in widget.xml that isn't ticker: padding 18 + 8, refresh 36 + margin 4.
    private static final int NON_TICKER_DP = 66;

    private static RemoteViews build(Context c, AppWidgetManager mgr, int widgetId, int layout) {
        Store s = new Store(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        float density = c.getResources().getDisplayMetrics().density;

        // Width of the ticker area. The launcher reports widget size in dp (portrait width = MIN_WIDTH).
        // It's approximate on some launchers; the pages use fitXY, so they still tile seamlessly.
        Bundle o = mgr.getAppWidgetOptions(widgetId);
        int widgetDp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
        if (widgetDp <= 0) widgetDp = 250;
        int pageW = Math.round(Math.max(80, widgetDp - NON_TICKER_DP) * density);
        int pageH = c.getResources().getDimensionPixelSize(R.dimen.ticker_height);

        v.removeAllViews(R.id.ticker);
        for (Bitmap page : Ticker.pages(c, tickerItems(c, s), pageW, pageH)) {
            RemoteViews pv = new RemoteViews(c.getPackageName(), R.layout.ticker_page);
            pv.setImageViewBitmap(R.id.page, page);
            v.addView(R.id.ticker, pv);
        }
        v.setTextViewText(R.id.label, labelText(c, s));

        // Tapping anywhere but ⟳ opens dot, or settings until it's set up.
        v.setOnClickPendingIntent(R.id.root, openIntent(c, s, widgetId));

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

    private static int immutable(int flags) {
        return flags | PendingIntent.FLAG_IMMUTABLE;
    }
}
