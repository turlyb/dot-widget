package ie.turlyb.dotwidget;

import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Supplies the widget's list rows from the cached response. */
public class TaskListService extends RemoteViewsService {

    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    static final class Factory implements RemoteViewsFactory {
        private final Context c;
        private List<String> tasks = new ArrayList<>();

        Factory(Context c) { this.c = c; }

        @Override public void onCreate() { }
        @Override public void onDataSetChanged() { tasks = new Store(c).tasks(); }
        @Override public void onDestroy() { tasks.clear(); }
        @Override public int getCount() { return tasks.size(); }
        @Override public RemoteViews getLoadingView() { return null; }
        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews row = new RemoteViews(c.getPackageName(), R.layout.widget_item);
            if (position < tasks.size()) row.setTextViewText(R.id.item, "•  " + tasks.get(position));
            row.setOnClickFillInIntent(R.id.item, new Intent()); // uses the list's open-dot template
            return row;
        }
    }
}
