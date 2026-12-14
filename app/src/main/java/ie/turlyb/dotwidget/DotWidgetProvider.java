package ie.turlyb.dotwidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Build;
import android.util.ArrayMap;
import android.util.SizeF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.RemoteViews;

import java.text.DateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

    private static final int MAX_ITEMS = 20;

    /**
     * What the ticker cycles through, one at a time. The first (most important) task is bold.
     * In the compact layout (no label) a failed refresh adds an amber "⚠ 14:05" slide first.
     */
    static List<CharSequence> tickerItems(Context c, Store s, boolean statusItem) {
        List<CharSequence> items = new ArrayList<>();
        if (!s.configured()) { items.add("Tap to set up"); return items; }
        String err = s.lastError();
        if (s.cachedBody() == null) { items.add(err.isEmpty() ? "Loading…" : "⚠ " + err); return items; }

        int accent = c.getColor(R.color.widget_accent);
        if (statusItem && !err.isEmpty()) {
            String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.lastSuccessMs()));
            SpannableStringBuilder w = new SpannableStringBuilder();
            append(w, "⚠ " + err + " · " + time, new ForegroundColorSpan(accent));
            items.add(w);
        }

        List<String> tasks = s.tasks();
        if (tasks.isEmpty()) { items.add(c.getString(R.string.all_clear)); return items; }
        for (int i = 0; i < Math.min(MAX_ITEMS, tasks.size()); i++) {
            if (i == 0) {
                SpannableStringBuilder first = new SpannableStringBuilder();
                append(first, tasks.get(0), new StyleSpan(Typeface.BOLD));
                items.add(first);
            } else {
                items.add(tasks.get(i));
            }
        }
        return items;
    }

    private static void append(SpannableStringBuilder sb, String text, Object... spans) {
        int start = sb.length();
        sb.append(text);
        for (Object span : spans) sb.setSpan(span, start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Label above the ticker in the tall layout: "Next up", or what's wrong. */
    static String labelText(Context c, Store s) {
        if (!s.configured()) return c.getString(R.string.app_name);
        String err = s.lastError();
        if (err.isEmpty()) return c.getString(R.string.next_up);
        if (s.lastSuccessMs() == 0) return "⚠ " + err;
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(s.lastSuccessMs()));
        return "⚠ " + err + " · last updated " + time;
    }

    /**
     * Android 12+: the launcher picks the layout that fits — label + big line when there's
     * room (most 1-row cells), a single line when it's squashed. Older Android: the tall one.
     */
    private static RemoteViews build(Context c, int widgetId, boolean refreshing) {
        Store s = new Store(c);
        RemoteViews tall = fill(c, s, widgetId, refreshing, new RemoteViews(c.getPackageName(), R.layout.widget), true);
        if (Build.VERSION.SDK_INT < 31) return tall;
        RemoteViews compact = fill(c, s, widgetId, refreshing, new RemoteViews(c.getPackageName(), R.layout.widget_compact), false);
        Map<SizeF, RemoteViews> bySize = new ArrayMap<>();
        bySize.put(new SizeF(110f, 40f), compact);
        bySize.put(new SizeF(110f, 64f), tall);
        return new RemoteViews(bySize);
    }

    private static RemoteViews fill(Context c, Store s, int widgetId, boolean refreshing, RemoteViews v, boolean tall) {
        v.removeAllViews(R.id.ticker);
        int itemLayout = tall ? R.layout.ticker_item : R.layout.ticker_item_compact;
        for (CharSequence text : tickerItems(c, s, !tall)) {
            RemoteViews item = new RemoteViews(c.getPackageName(), itemLayout);
            item.setTextViewText(R.id.item, text);
            v.addView(R.id.ticker, item);
        }
        if (tall) v.setTextViewText(R.id.label, labelText(c, s));

        // Tapping the text (or anywhere but ⟳) opens dot, or settings until it's set up.
        PendingIntent open = openIntent(c, s, widgetId);
        v.setOnClickPendingIntent(R.id.root, open);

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
