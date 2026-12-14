package ie.turlyb.dotwidget;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Settings plus the last good response, so the widget draws instantly (also after a reboot). */
final class Store {
    private final SharedPreferences p;

    Store(Context c) {
        p = c.getApplicationContext().getSharedPreferences("dot", Context.MODE_PRIVATE);
    }

    String url()     { return p.getString("url", ""); }
    String token()   { return p.getString("token", ""); }
    String openUrl() { return p.getString("open_url", ""); }
    boolean configured() { return !url().isEmpty(); }

    void saveSettings(String url, String token, String openUrl) {
        p.edit().putString("url", url).putString("token", token).putString("open_url", openUrl).apply();
    }

    /** Raw body of the last successful fetch, or null if there's never been one. */
    String cachedBody()   { return p.getString("body", null); }
    long lastSuccessMs()  { return p.getLong("ok_at", 0); }
    String lastError()    { return p.getString("error", ""); }

    void recordSuccess(String body) {
        p.edit().putString("body", body).putLong("ok_at", System.currentTimeMillis())
                .putString("error", "").commit();
    }

    void recordError(String error) {
        p.edit().putString("error", error).commit();
    }

    /** Flips each call: which of the two identical widget layouts to use next. */
    boolean nextLayoutIsB() {
        boolean b = !p.getBoolean("layout_b", false);
        p.edit().putBoolean("layout_b", b).commit();
        return b;
    }

    /** What the widget last drew, so a refresh with nothing new doesn't restart the ticker. */
    String renderedSignature() { return p.getString("rendered", ""); }
    void setRenderedSignature(String sig) { p.edit().putString("rendered", sig).commit(); }

    String currentSignature() {
        return url() + "\n" + cachedBody() + "\n" + lastError() + "\n" + lastSuccessMs();
    }

    List<String> tasks() {
        return parse(cachedBody());
    }

    /** One task per line; blank lines ignored. */
    static List<String> parse(String body) {
        List<String> out = new ArrayList<>();
        if (body == null) return out;
        for (String line : body.split("\n")) {
            String t = line.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }
}
