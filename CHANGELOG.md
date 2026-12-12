# Changelog

## 0.14.1
- One pointer only: the arrow drawn over the device screen is also captured in the live stream, so the page showed two arrows close together. Now the page hides its own arrow while the device draws it and the picture is live (status `ptrDevice`); the page's arrow comes back by itself when the device cannot draw it (no overlay grant, `showPointer` off, or no picture yet). Taps still use the exact mouse position.

## 0.14.0
Much stronger control tools in the live view (Moh's choice "full package"):
- Gestures: mouse wheel scrolls the device (Shift = sideways), right click = Back, middle click = Home, a curved drag is sent as a free-hand path (patterns, drawing apps), hold 0.6 s = long press, Ctrl+wheel or Shift+drag = two-finger pinch zoom on the device (needs the control service).
- Direct typing (⌨, key K): everything typed on the computer keyboard goes to the device, including Arabic (control service; without it, through the clipboard + paste key over ADB). Backspace, Delete, Enter, Tab, arrows, Home/End work. Leave with Shift+Esc.
- Clipboard: Ctrl+V on the picture pastes the computer's text into the focused field on the device (works on plain http). 📋→ sends any text to the device clipboard or pastes it; 📋← brings the device clipboard (or, where Android hides it, the selected text of the focused field) to the computer.
- Quick tools: notifications, quick settings, split screen, screenshot on the device, lock, wake, power menu, close shade; volume slider; brightness slider + auto; rotation auto / 0° / 90° / 180° / 270°. Brightness and rotation use the WRITE_SETTINGS grant (now part of the one-time setup) or ADB. New API `/api/tools`, `/api/clipboard` (helpers: control level).
- Draw on the device screen (✏️, key D): strokes in your colour appear over any app on the device to guide the person there and fade after 6 s; 🧹 clears. Allowed for view-only helpers too.
- Record the live view to a video file on the computer (⏺, key V; WebM/MP4 from the browser). Zoom the view up to 400 % (＋/－, Alt+wheel), the zoomed picture follows the pointer.
- Shortcut list under the picture (key ?): N notifications, Q quick settings, L lock, W wake, R recents, S picture, F fullscreen, C clear drawing.

## 0.13.0
- New pointer in the live view: instead of the plain "+", a coloured arrow with the name of the browser that controls ("Chrome · Windows" by default, or your own name: field next to the quality selector, kept in the browser). It shows a ring while the button is held.
- The same arrow and name appear over the device's own screen (overlay window, never takes touches), so the person in front of the device sees who controls and where. Every browser gets its own colour (from the name). Taps and swipes show a short ripple. It hides after 4 s without movement and when the mouse leaves the picture. View-only helpers can point too ("look here"); it changes nothing on the device. Setting `showPointer` (on). Needs the overlay grant of the one-time setup.
- The red "Screen shared" badge now shows the browser's name instead of its address.

## 0.12.0
- "⏹ End this session" (red button on the home screen, shown only while someone is connected, plus "End session" in the notification): ends only the current session. Everyone watching or controlling right now is disconnected, their page says "the device owner ended this session" and stops reconnecting by itself; helpers let in over the internet lose their link (one-off help ends; with "always available" the code stays and new requests are asked again). The link, the password and later access stay as they are. No PIN needed. Written to the security log.
- "Stop all sharing" stays as the stronger option, now labelled "(until resumed)".

## 0.11.1
- Fix: the live view showed only a small part of the screen (mostly with phones in portrait). The picture grew to its full pixel size inside the frame and the rest was cut off. Now the whole screen is always shown, and the frame takes the device's own shape (portrait for phones, wide for TVs), at most 80 % of the window high. Fullscreen fills the window.

## 0.11.0
- "⛔ Stop all sharing" button on the agent's home screen (red, reachable with the TV remote) and "Stop sharing" in the agent's notification (works without opening the app). One press ends everything at once: live view and remote control (open connections are closed, screen capture is released), remote help over the internet (session ended, every helper link dies, "always available" off), signed-in browsers of the control page, and the Tailscale gateway port.
- While stopped, the control server answers every request with "sharing stopped" (HTTP 423), at home, over Tailscale and through the relay; the browser shows a page that explains it. The state survives a restart. "Resume sharing" is only on the device and asks for the app PIN when one is set. Stopping needs no PIN.
- Both are written to the security log.

## 0.10.1
- Fix: the settings menu is now fully opaque. At 95 % the main screen (title, QR text) showed through as a faint ghost behind the menu, on the device and in the live view of the control page.

## 0.10.0
- App PIN on the device (Settings → 🔒 Security): 4–8 digits, stored as a PBKDF2 hash, waiting time after 5 wrong tries (30 s doubling up to 1 h). Asked before the settings, before the control link / QR is shown, before "always available" help and before "always allow this person". Number pad for the TV remote (number keys type directly). Phones: fingerprint or face (BiometricPrompt, setting `useBiometric`), the PIN stays as fallback. Stays open `lockMinutes` (5 min), locks again when the app goes to the background.
- Control page password (set on the page: Agent → Security). Then the link alone no longer opens the page: the browser logs in once and keeps a session cookie (HttpOnly, SameSite=Strict); password again after 7 days unused or 30 days. Login needs the link (or a browser that was signed in before), 5 wrong tries lock that address (30 s doubling). The token is removed from the address bar after login. Signed-in browsers are listed and can be signed out one by one or all at once (also from the device). Device-to-device calls (`/api/relay`, `/api/license`) keep working with the token.
- Remote helpers get a level chosen in the consent dialog: view only / view and control / control and apps (default in setting `helperLevel`). Helpers never reach the token, security, settings changes, shell, ADB or setup. "Always allow" now runs out after `trustDays` (30) days; trusted people are listed on the page and can be removed. Old 0.8.x entries keep working for 30 days.
- Red "● Screen shared: <name>" badge on the device while anyone watches the live view (setting `shareBadge`, needs the overlay grant of the one-time setup).
- Security log: logins, wrong passwords and PINs, password / PIN changes, helper decisions. The access log is now kept on the device across restarts and updates (last 200 entries). On-screen message for every new login and after 5 wrong passwords (setting `loginNotify`).
- Forgot something: the device PIN can be removed from the control page (with the password), the password from the device settings (after the PIN).

## 0.9.0
- Per-device licence, the same system as FA IPTV on the shared dashboard (app id `device-agent`, card "Licences" in the Device Agent tab). The device is known by a hash of its Widevine id (fallback ANDROID_ID), so the trial cannot be restarted and a licence comes back after a reinstall. The server's answer is Ed25519-signed and checked with the dashboard's public key (`LIC_PUB` in `gradle.properties`, same key as FA IPTV).
- Without a licence the agent keeps running and shows its state, but the control page, the API, the live view and remote help (all through the agent's own server) answer "licence needed" (HTTP 402) and the browser gets a page that explains it. `GET /api/license` always answers.
- On the device: licence line on the main screen, "🔑 Licence" in the settings (state, device number FA-XXXX-XXXX, licence key, activation code, move a licence, ask for a longer trial, check now).
- Nothing is locked while the licence system is off for Device Agent in the dashboard (as now).

## 0.8.1
- Clear focus for the TV remote: the button, row or dialog option the D-pad is on now gets a thick bright ring (yellow by default), a tinted fill and a small zoom. Before, Material buttons showed almost no focus, so it was hard to see where you were.
- Covers every button: main screen, remote help, settings rows, update dialog (focus now starts on "Update"), consent dialog, message and log dialogs, settings button.
- New color setting `focusColor` ("Selection ring", Appearance → Colors), set by each preset (light theme uses orange).
- The tiny ‹ › arrows and the address text no longer take remote focus (they stay tappable on touch screens), so focus never lands on something invisible.

## 0.8.0
- Remote help over the internet for ANY device (home or far away), without Tailscale or open ports. "Get remote help" on the main screen connects the device out to the relay (`relay/`, Cloudflare Workers) and shows a 9-digit support code plus a QR code. The helper opens the relay page, enters the code, and the device asks: allow this time / always allow this person / decline (declined automatically after 2 minutes). Only then the helper gets a private link to the full control page: live view, remote, apps, APK install, settings.
- The relay replays the helper's requests on the device against the agent's own server; the home-network token never leaves the device and token renewal is blocked through the relay. Allowed helpers are listed on the device and can be removed one by one; "Stop help" ends the session and every link.
- "Always available" (setting `supportAlways`): same code after restarts, trusted people get in without asking again. Server address in the expert setting `relayUrl`.
- Control page works under a path prefix (needed for the relay link); the access log names relay helpers.

## 0.7.0
- Quick help in the live view: send a message that appears on the device screen over any app, and one-tap buttons (Home, YouTube, restart the agent). Apps open by intent, so this works without ADB.
- Access log: the agent tab lists who opened the control page, used the live view or changed something (time and address, last 200).
- Watchdog: every 30 s the agent service checks the control server and the Tailscale gateway and starts them again if they stopped.

## 0.6.3
- Live view on Android 14+: the agent asks for the entire screen (MediaProjectionConfig for the default display). Samsung phones offered only "a single app" without it, so settings and other apps were not visible.

## 0.6.2
- Phone layout: the "☰ Settings" button covered the title and the top was cut off under the status bar. The screen now keeps clear of system bars and cut-outs, reserves a top row for the button, and caps the title size on narrow screens.

## 0.6.1
- Main screen: the control page link opens in this device's browser when tapped, and "Open link" / "Copy link" buttons sit under the QR code. Without a browser (many TVs) the agent says so.

## 0.6.0
- Fast remote input: instead of a new `input` process per key (300-800 ms on a Fire TV stick), the agent starts one small injector on the device over ADB (`app_process`, class `core.Injector`) and sends each key, tap, swipe or text as one line. Used by the Fire TV relay and by self-ADB on Google TV and phones; falls back to `input` when the injector cannot start.
- Samsung TV (Tizen 2016+): new "Samsung TV" tab in the panel. The agent (e.g. on the Google TV) talks to the TV's network remote (WebSocket 8001/8002): all remote keys, sources/HDMI, volume, app list and launch, text, Wake-on-LAN. With Anynet+ (HDMI-CEC) the keys also reach the device on the active HDMI input. New setting "Samsung TV" (IP), API `GET/POST /api/samsung`.

## 0.5.0
- Live view with much less delay: the browser decodes every frame at once with WebCodecs where the page allows it (HTTPS), otherwise MediaSource now keeps at most ~0.15 s behind (was up to 1 s). The agent encodes in real-time mode (no B-frames, low-latency hints, key frame every second) and drops to the next key frame instead of queueing more than ~0.2 s per viewer.
- Tailscale gateway: a device with Tailscale (e.g. Google TV) forwards port 8766 to another agent in the home (setting "Tailscale gateway"), for devices that cannot run Tailscale (Fire TV Stick on Fire OS 6). Only Tailscale peers may connect; the other agent still checks its own token. The settings show the outside link.
- Settings: the remote no longer gets stuck in a text field (relay, gateway); up/down move on.

## 0.4.0
- Settings button on the main screen, so phones, tablets and laptops (no remote, no menu key) open the settings by touch. On narrow screens the menu covers the whole screen.
- Settings menu in main sections (Control & access, Appearance, System, Tools) with sub-headers; every row and the ‹ › arrows work by touch, Back goes up one level. The browser page shows the same sections.
- One-time automatic setup (Tools, or `scripts/provision-device.ps1` from a computer): screen capture without the "Start now" dialog (appop PROJECT_MEDIA), start from the background, control service switched on by the agent (WRITE_SECURE_SETTINGS, and ACCESS_RESTRICTED_SETTINGS on Android 13+), no battery limits. The agent runs it by itself over its own ADB where the device allows it (not Fire OS). New API `GET/POST /api/setup`.

## 0.3.3
- Relay: the target waits up to 45 s for the relay (was 15 s), long enough for the first command that waits for "Allow debugging?" and for a busy device right after a restart. Before, such a press ended with "SocketTimeoutException: timeout" although the key arrived.
- The agent switches its control service on by itself only once per start. On Google TV a device policy removes it again, and the agent repeated the attempt every 5 s, filling the log.
- Live panel: an old error disappears from the status line as soon as the next input works.

## 0.3.2
- The agent starts again by itself after an update of the app (with "Start automatically" on). Before, an in-app update left it stopped until someone opened it, so a relay device refused connections ("Connection refused").

## 0.3.1
- Fire TV: the agent no longer tries ADB to itself. On Fire OS 6 such an attempt (no "Allow debugging?" appears) left adbd refusing every client, the computer too, until ADB debugging was switched off and on.
- The agent no longer re-writes the accessibility settings every 5 s when the system does not start its service.
- Relay errors say which hop failed (this device -> relay agent, or relay -> this device over network ADB).

## 0.3.0
- Control relay for Fire TV: Fire OS 6 starts no third-party accessibility service and blocks self-ADB, so remote input now goes through another Device Agent in the home (Google TV, phone). Set "Control relay" on the Fire TV to that agent's link; it sends the keys, taps, swipes and text over network ADB. The Fire TV asks "Allow debugging?" once for the relay.
- New API `POST /api/relay` (only the agent's own `input` commands, only private or Tailscale addresses).

## 0.2.1
- Fire TV: remote control can now be switched on. Fire OS 6 ignored the control service because it was not exported, and removed it from the list of accessibility services.

## 0.2.0
- New identity: own icon, TV banner and midnight/cyan colours (no longer the Mawaqit look).
- Live screen in the browser: MediaProjection -> H.264 -> WebSocket -> MSE (jMuxer), quality low/720p/1080p, about 0.1-0.3 s delay on the home network.
- Full remote control without ADB through an accessibility service: D-pad (focus navigation), OK, back, home, recents, power menu, volume, media keys, tap and swipe on the picture, typing in any language. Real key events over self-ADB where available.
- The agent switches its control service on by itself after a one-time `pm grant ... WRITE_SECURE_SETTINGS` from a computer, and confirms the screen-capture dialog itself when it asked for it.
- Works from outside the home through Tailscale (100.64.0.0/10 accepted, separate QR code shown).
- New agent screen: QR code beside the status (fits TV screens), buttons to enable control and screen sharing; phones get a stacked layout.

## 0.1.0
- First version of the device agent: token-protected LAN control page and JSON API (device info, apps with install/uninstall/stop/clear/disable, remote keys and text, screenshot with tap, Android settings get/put, power, optional shell, live log).
- Self-ADB client (protocol v1, works with Fire OS 6) with streaming APK install; fallbacks without ADB.
- Foreground service keeps the agent running; starts after reboot; fixed port 8765 and a persistent, renewable token.
- Android settings work without ADB (read directly; write after a one-time permission grant from a computer), for Fire TV where self-ADB is blocked.
- QR code of the control link on the agent screen (scan with a phone).
- Built from App-Template (app-standards baseline).
