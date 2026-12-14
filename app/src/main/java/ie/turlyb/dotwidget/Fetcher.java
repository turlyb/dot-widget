package ie.turlyb.dotwidget;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * GET {url}  with  Authorization: Bearer {token}
 * 200 => text/plain, one open task per line (empty body = nothing open).
 * Call off the main thread.
 */
final class Fetcher {

    static final class Result {
        final boolean ok;
        final String body;   // when ok
        final String error;  // when not ok
        Result(boolean ok, String body, String error) { this.ok = ok; this.body = body; this.error = error; }
    }

    static Result fetch(String url, String token) {
        if (url == null || url.trim().isEmpty()) return new Result(false, null, "No URL set");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url.trim()).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept", "text/plain");
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token.trim());
            }
            int code = conn.getResponseCode();
            if (code == 401 || code == 403) return new Result(false, null, "Bad token");
            if (code != 200) return new Result(false, null, "HTTP " + code);
            return new Result(true, read(conn.getInputStream()), null);
        } catch (java.net.UnknownHostException e) {
            return new Result(false, null, "Offline");
        } catch (java.net.SocketTimeoutException e) {
            return new Result(false, null, "Timed out");
        } catch (Exception e) {
            return new Result(false, null, e.getClass().getSimpleName());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** Fetch with saved settings, record the outcome and redraw every widget. */
    static void refreshAndRender(Context c) {
        Store s = new Store(c);
        if (s.configured()) {
            Result r = fetch(s.url(), s.token());
            if (r.ok) {
                // Same list as before: keep the old success time so nothing looks changed.
                if (r.body.equals(s.cachedBody()) && s.lastError().isEmpty()) return;
                s.recordSuccess(r.body);
            } else {
                if (r.error.equals(s.lastError())) return; // same failure as last time
                s.recordError(r.error);
            }
        }
        DotWidgetProvider.renderIfChanged(c);
    }

    private static String read(InputStream in) throws java.io.IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > 256 * 1024) break; // a todo list, not a download
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
