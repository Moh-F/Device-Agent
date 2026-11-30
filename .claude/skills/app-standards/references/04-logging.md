# Error logging

## Capture everything (template `templates/dart/app_log.dart`)
- `FlutterError.onError` (framework), `PlatformDispatcher.instance.onError` (async/platform), `runZonedGuarded` (zone), `Isolate.current.addErrorListener` (isolate), plus explicit `AppLog.e(...)` for caught errors.
- Include: timestamp (UTC), level, tag, message, stack trace, app version/build, platform, OS version, device model (no unique IDs), locale, memory hint.
- Local file `logs/app.log` in app support dir, rotating (e.g. 5 files x 1 MB), written async with a queue so logging never blocks the UI.
- Redact: emails, tokens, IPs, anything matching secret patterns before writing.

## Browser viewer (LAN)
- `LogServer` (template) is OFF by default; user toggles "Remote log viewer" in settings. When on: serves a small HTML page on a random-but-shown port (e.g. http://192.168.1.20:8734) over the local network only, requires a one-time token shown in the app (query param, constant-time compare), shows live tail (SSE), filter by level, search, download .log, copy report. Auto-off after 30 min or when the app goes to background.
- Not supported on web/iOS background; there use in-app log screen + "Share log" button.
- Bind to the private interface; refuse non-private source IPs. Use HTTP on LAN only; warn the user not to expose via port forwarding.
- Optional remote error reporting to internet: only opt-in, self-hosted (e.g. GlitchTip/Sentry self-hosted in EU), user can see exactly what is sent. Default: none.

## In-app
Settings -> Diagnostics: view log, share/export (with redaction), clear, toggle viewer, "report a problem" building a text with version and last 200 lines.
