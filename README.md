# dot widget (Android)

Home-screen widget that cycles through your open tasks from **dot** one at a time, each sliding in from the right, using the same `/ticker` endpoint as DotTicker on Windows. Works best as a small 1-row widget.

## Install
Every push to `main` builds a debug APK and publishes it to the **latest** release
(Releases → Latest build → `dot-widget.apk`). Open it on the phone to install (allow "install unknown apps" for your browser once).
Builds are signed with the committed `app/debug.keystore`, so a new APK installs over the old one.

## Set up
1. Long-press the home screen → Widgets → **dot** → drag it out.
2. The settings screen opens: enter the **Ticker URL**, **Token**, and the **Open URL** (what a tap opens). Tap **Test**, then **Save**.
3. **Battery settings…** → Battery → **Unrestricted**, or Samsung will hold back background refreshes.

Opening the **dot** app icon later brings the same settings screen back.

## How it refreshes
- Every 15 minutes in the background (Android's minimum), when there's a network connection.
- Straight away when you tap ⟳, save settings, or place the widget.
- The last good list is cached, so after a reboot or a failed fetch the widget still shows it, prefixed with ⚠ and the time of the last good update.
- Each task shows for about 3.5 s, then slides out to the left as the next one slides in. It pauses while the widget isn't on screen.

## Endpoint contract
`GET <url>` with `Authorization: Bearer <token>` → `200 text/plain`, one open task per line; an empty body means nothing is open. `401`/`403` shows "Bad token".

## Code
Plain Java, Android framework only, no dependencies (same approach as fist-counter):
- `DotWidgetProvider` draws the widget (RemoteViews + ViewFlipper) and handles the ⟳ tap
- `OpenActivity` is the invisible hop that opens dot's URL when the widget is tapped
- `RefreshJobService` runs the 15-minute background job (JobScheduler)
- `Fetcher` makes the HTTP call; `Store` keeps the settings and the cached list
- `SettingsActivity` is both the app screen and the widget's configure screen
