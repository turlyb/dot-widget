package ie.turlyb.dotwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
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

    /** What rolls past, one at a time: every open task (the first, most important, in bold). */
    static List<CharSequence> tickerItems(Context c, Store s) {
        List<CharSequence> items = new ArrayList<>();
        if (!s.configured()) { items.add("Tap to set up"); return items; }
        if (s.cachedBody() == null) {
            items.add(s.lastError().isEmpty() ? "Loading…" : "Can't reach dot");
            return items;
        }
        List<String> tasks = s.tasks();
        if (tasks.isEmpty()) { items.add(c.getString(R.string.all_clear)); return items; }
        for (int i = 0; i < Math.min(MAX_ITEMS, tasks.size()); i++) {
            if (i == 0) {
                SpannableString first = new SpannableString(tasks.get(0));
                first.setSpan(new StyleSpan(Typeface.BOLD), 0, first.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                items.add(first);
            } else {
                items.add(tasks.get(i));
            }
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

    private static RemoteViews build(Context c, AppWidgetManager mgr, int widgetId, int layout) {
        Store s = new Store(c);
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);

        v.removeAllViews(R.id.ticker);
        for (CharSequence text : tickerItems(c, s)) {
            RemoteViews item = new RemoteViews(c.getPackageName(), R.layout.ticker_item);
            item.setTextViewText(R.id.item, text);
            v.addView(R.id.ticker, item);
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
