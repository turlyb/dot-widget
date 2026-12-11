package ie.turlyb.dotwidget;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

/** No UI: a widget tap lands here and is forwarded to dot's URL, or to settings if it isn't set. */
public class OpenActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Store s = new Store(this);
        Intent settings = new Intent(this, SettingsActivity.class);
        try {
            if (s.configured() && !s.openUrl().isEmpty()) {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(s.openUrl())));
            } else {
                startActivity(settings);
            }
        } catch (ActivityNotFoundException e) {
            startActivity(settings); // e.g. a malformed URL with no app to open it
        }
        finish();
    }
}
