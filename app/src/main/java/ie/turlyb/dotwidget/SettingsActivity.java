package ie.turlyb.dotwidget;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.util.List;

/**
 * URL / token / open-URL settings. Also the widget's configure screen: when Android opens it
 * to place a widget, saving finishes the placement; backing out cancels it.
 */
public class SettingsActivity extends Activity {

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private EditText url, token, openUrl;
    private TextView result;
    private Button test, save;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_settings);

        if (getIntent().getExtras() != null) {
            widgetId = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        }
        // Configure flow: backing out must cancel the placement.
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
        }

        url = findViewById(R.id.url);
        token = findViewById(R.id.token);
        openUrl = findViewById(R.id.open_url);
        result = findViewById(R.id.result);
        test = findViewById(R.id.test);
        save = findViewById(R.id.save);

        Store s = new Store(this);
        url.setText(s.url());
        token.setText(s.token());
        openUrl.setText(s.openUrl());

        test.setOnClickListener(v -> runTest());
        save.setOnClickListener(v -> save());
        findViewById(R.id.battery).setOnClickListener(v -> {
            // App info page: Battery → Unrestricted. (Samsung otherwise defers the 15-min job.)
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivity(i);
        });
    }

    private void runTest() {
        String u = text(url), t = text(token);
        result.setText("Testing…");
        test.setEnabled(false);
        new Thread(() -> {
            Fetcher.Result r = Fetcher.fetch(u, t);
            String msg;
            if (r.ok) {
                List<String> tasks = Store.parse(r.body);
                StringBuilder sb = new StringBuilder("✓ ").append(tasks.size()).append(" open");
                for (int i = 0; i < Math.min(5, tasks.size()); i++) sb.append("\n•  ").append(tasks.get(i));
                if (tasks.size() > 5) sb.append("\n…");
                msg = sb.toString();
            } else {
                msg = "✗ " + r.error;
            }
            runOnUiThread(() -> { result.setText(msg); test.setEnabled(true); });
        }, "dot-test").start();
    }

    private void save() {
        Store s = new Store(this);
        boolean changed = !text(url).equals(s.url()) || !text(token).equals(s.token());
        s.saveSettings(text(url), text(token), text(openUrl));
        if (changed) s.recordError(""); // don't keep showing an error from the old settings

        DotWidgetProvider.renderAll(this);
        RefreshJobService.ensurePeriodic(this);
        RefreshJobService.runSoon(this);

        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId));
            finish();
        } else {
            result.setText("Saved. The widget will refresh shortly.");
        }
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }
}
