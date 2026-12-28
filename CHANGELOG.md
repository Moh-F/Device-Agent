# Changelog

## 0.23.0
- The live view has sound (Moh's wish): button "Sound" above the picture, off until it is pressed. It carries what other apps on the device play (`core/ScreenAudio.kt`), never the microphone. Needs Android 10 or newer; Fire OS 6 has no such way. Android asks once for the permission "record audio"; the one-time setup gives it too
- Sound goes along at home, over Tailscale, through the relay and on the direct way, and into a recording that is started while it is on. Apps that forbid it (protected films) stay silent. The device itself keeps playing

## 0.22.0
- The video of FA IPTV (1.28.0 or newer) shows in the live view. On TV sticks it was black: the video is on a hardware layer of its own that a captured screen does not contain. The agent now tells FA IPTV on the same device when the screen is watched, and FA IPTV draws the video into its normal window during that time (`core/WatchLink.kt`). Only yes or no is sent, and only to that app. Protected films (Netflix and others) stay black, Android does not allow anything else

## 0.21.1
- A crash at every start now reaches the dashboard: after a crash within 30 seconds of the start the waiting reports are sent at once at the next start, and from the second one in a row the start waits for that (at most 3.5 seconds). A single crash changes nothing (only with the anonymous statistics on)
- Every error report carries the version it happened in, also when it is sent after an update
- The build keeps a small names file in the private repository, so the dashboard shows real class and method names in the reports of this version and later ones

## 0.21.0
- Hidden admin menu (Moh's idea; this is the first app with it). Seven quick presses on the version row in the settings only send a request. The owner allows it in the dashboard, and the app gets a signed permission that ends by itself: 30 days on the owner's devices, one hour on a customer's device and only after that person agreed on the screen. A badge is visible all that time and the customer can end it.
- In the menu: details of the device, sending the cleaned log, feature switches for this device only, a preview of the developer message, and two expert settings that used to be in the normal settings (the trial option against the picture delay on Fire TV and the address of the help server). Values that were changed before stay in force.
- No passwords or keys in the menu, no control of the device from outside, no licences.
- Encrypted settings backup that stays after uninstalling: one file per day in Download/MohApps, opened with a 16-character code. Settings, Tools, Backup; the control page has the same for the owner. PIN, password, link and licence are not in it, and whatever opens the device to others is never switched on by a restore.
- The app reports how an earlier run ended when the crash handler could not see it: a freeze, a crash in native code, a kill by the system (Android 11 and newer, only with the anonymous statistics on).

## 0.20.0
- Updates install by themselves (Moh's choice): downloaded in the background and installed while the app is not open and nobody watches, controls or helps. The next start shows a small notice "Updated" with "What's new". The agent looks every 6 hours, so a device whose app is never opened stays current too. Android allows this from version 12 on, when "Install unknown apps" is allowed for the agent.
- Everywhere else (Fire TV, Android 11 and older) a small notice at the bottom replaces the old dialog. It never takes the focus of the remote and goes away by itself.
- New update window: version, download size and the changes as short points (new, better, fixed) of all versions since the installed one. The download goes on while the window is closed. Only a required update opens it by itself.
- Trial builds: the owner's test devices, marked in the dashboard, are also offered builds that are not released yet, labelled "Trial version". No other device ever gets one.
- Setting "Update mode": "Silent, then what's new" (default) or "Ask me". Whoever had chosen "Ask me" keeps it; "Auto-download, then ask" becomes silent.
- The update code is shared by all apps now (source: App-Template, `scripts/sync-updater.py`). `scripts/test-updater.sh` tries a real update on two emulators.

## 0.19.6
- Fire TV: a new trial setting against the picture delay, off by default and at full resolution (Live view, "Trial: less picture delay through short pauses"). About 20 pictures wait in the encoder of the stick, and because pictures come out as fast as new ones go in, that queue never gets shorter. With the setting on, the screen pauses for a moment (at most 1.2 s) when the moving picture is more than 250 ms old, and goes on with a fresh picture once the encoder is empty. It stops by itself when three pauses did not help, and after a restart of the device. The log says how long each pause took and the delay before and after. Not tried on a stick yet.
- The trial setting from 0.19.5 is gone together with its OpenGL step: the stick restarted itself with it in 0.19.4.

## 0.19.5
- Fire TV: 0.19.4 showed one flat color instead of the screen (Moh's screenshot). The live view goes straight into the encoder again, as before 0.19.4. The delay from then is back with it.
- The new way from 0.19.4 is now a setting (Live view, "Trial: live view without waiting pictures"), off by default. Its fault is fixed: OpenGL read the corner points from memory that had already been freed. If the device restarts while somebody watches, the setting switches itself off.
- The emulator test looks at the colors of the picture now, not only at the number of pictures.

## 0.19.4
- Fire TV: Moh's log from 0.19.3 shows that no encoder setup helps: each of the five was 350 to 740 ms behind, with 11 to 22 pictures waiting inside. The queue itself is the problem, so the screen no longer fills it. A new step (`ScreenFeeder`, Android 7 only) keeps just the latest picture and gives it to the encoder when there is room, normally two at a time (`EncoderGate`). An encoder that needs more to work gets more room by itself.
- The last picture of a movement is pushed out of the encoder, and somebody who joins while nothing moves gets a picture at once (Android 7).
- The search for the best setup from 0.19.3 is gone.

## 0.19.3
- Fire TV: 0.19.2 made the picture delay worse (Moh measured 606 ms in the encoder instead of 182 ms, 19 pictures waiting inside). Its low-delay settings and the faster repeat of the last picture are gone.
- Android 7 sticks now find the best encoder setup themselves: while the picture moves, five setups are measured for a few seconds each, starting with the one from before 0.19.2, and the one with the least delay stays (`EncoderTuner`). The result is kept for later; a setup that gets much slower is replaced. The log names every setup with its delay. Still 720p and at most 30 pictures per second, so no extra load from more frames.

## 0.19.2
- Fire TV: a small delay was left (Moh). His log and page show that input takes 7 ms, but the picture stays about 180 ms in the video encoder of the stick. Two changes, neither tried on a stick yet: Android 7 refused all low-delay hints because the H.264 level was missing, so it is given now; and when the screen stops moving the last picture is repeated after 50 instead of 200 ms, which pushes the final picture out of the encoder sooner (all devices).
- The log says at the end of a live view how long pictures stay in the encoder and how many it holds.

## 0.19.1
- Phone turned off with the power button: the page showed only a black picture and a small text (Moh, S24+). "Wake the screen" is now a large button in the middle of the picture and says so when the screen did not turn on.
- New button "Darken the device's screen" under the live view (phones, owner only, not remote helpers): the screen goes to its lowest brightness while the picture and the control go on. Where the agent has ADB on the device itself (Android 15 QPR2 and newer) the panel is switched off completely. It ends with the button, ten seconds after the picture stops, or with the power button.
- With the screen really off Android draws no picture; no app can change that. After the one-time setup from a computer the picture survives the lock, so waking the phone shows its lock screen in the browser.

## 0.19.0
- Fire TV: control was still a bit slow (Moh). Every key and every mouse move went from the Fire TV to the relay device (Google TV) and back over network ADB, one at a time. The relay now only starts the helper process; after that the agent on the Fire TV talks to it directly on the device (`core/LocalInput.kt`). If the link is missing the relay carries the input as before. Both devices need 0.19.0.
- Fire TV: mouse clicks worked only sometimes. Most TV items only take the focus on the first touch and open on a second one. A click now focuses the item under the pointer and presses OK, like the remote (`core/TvClick.kt`). Video, games, web pages and text fields still get a normal touch.
- All devices: a click with a slightly shaking hand is no longer taken for a drag.
- New emulator test on Android 7.1 (`scripts/test-tv-input.sh`).

## 0.18.6
- Fire TV became very slow and restarted while its screen was watched (Moh). Since 0.17.0 the live view asked old sticks for 1080p at 8 Mbit/s instead of 720p at 3 Mbit/s, and their encoder rejected all hints, among them the limit of 30 frames per second, so it could be fed up to 60. Now "maximum" means 720p on Android 7 devices (1080p can still be picked) and the frame limit is kept on its own when the other hints are rejected. Not yet proven on the device as the only cause.
- When a device restarts while it is watched, an open browser page no longer starts the picture again by itself: it says so and waits for "Request screen", then starts in low quality until another quality is picked.
- The page waits longer before each new connection when a device stays silent several times in a row.
- The log says once a minute during a live view (every 10 minutes otherwise) how busy processor and memory are.
- "End session" sometimes closed the connection before the browser was told (found by the emulator test).
- The licence signature is checked once per answer instead of on every request and every 5 seconds on the home screen.

## 0.18.5
- Phone with the screen off: the picture stopped and the page only said "denied" (Moh, S24+). Newer Android versions end screen capture when the phone locks, and the question to start it again is refused behind the lock screen. The page now says so in plain words, and the picture starts again by itself after unlocking.
- While somebody watches, a phone's screen only gets dark after its timeout instead of going off and locking (setting "Keep the phone's screen on, dimmed, while watched", on; not on TVs). The power button still turns it off.
- "Request screen" on a dark or locked phone turns the screen on and shows the unlock prompt first. New button "Wake the screen" under the live view while the screen is off; Power > Sleep / Wake also work on phones without ADB.
- After the one-time setup (`appops set com.mohdev.deviceagent PROJECT_MEDIA allow`) Android keeps the capture through the lock and asks nothing.
- Stopping the capture on the device itself is respected: no new question until "Request screen" is pressed.
- New emulator test `ScreenLockTest` (Android 16).

## 0.18.4
- "End session" left the browser hanging, and after stopping and resuming sharing the link no longer opened (Moh, Google TV). The buttons used the network on Android's main thread, which Android forbids: the browser was not told and an https connection could stay half open. This now happens in the background.
- "Stop sharing" no longer forgets the browsers. With a page password they only have to enter it again; before, the address in the browser just said "Forbidden".
- The "sharing is stopped" page comes back by itself after "Resume sharing", the live view shows the right page instead of "Connecting…" when it is turned away, and an address without its key explains where to get the full link.
- A single failed connection can no longer end the control server.
- New emulator test `EndSessionTest`.

## 0.18.3
- Remote help over the internet failed on Android 9 and newer with "Cleartext HTTP traffic to 127.0.0.1 not permitted" (Moh). Android blocks plain http by default, also to the app's own control server. It is now allowed for the home network and this device (`res/xml/network_security.xml`); the app's internet servers stay https only.
- The same block stopped the Samsung TV details and app start (port 8001), and control through a relay device from an agent on Android 9 or newer.
- New emulator test of remote help from end to end through the live relay (`RelayHelpTest`).

## 0.18.2
- Fire TV: control worked for a moment, then everything stopped (Moh). Keys and touches of the live view now run on their own thread (`InputLane`): while the relay or ADB does not answer, the picture goes on; presses that waited longer than 1.5 s are dropped instead of arriving late.
- Relay: after the first command that worked, an answer is awaited for 12 s instead of 45 s, a command without an answer is not sent twice, dead ADB connections are noticed after seconds, and fast input is tried again after 10 s instead of a minute.
- The processor and Wi-Fi stay awake while somebody watches or this device controls another one (`KeepAwake`).
- The page notices a dead connection after 8 s of silence, says so and connects again by itself. With a relay it no longer says "Control off" while control works.
- The log now says why a relayed command failed and how the previous run of the app ended (device restart, or app closed / updated, free memory), and which package was installed.

## 0.18.1
- Control page, live tab tidied up (Moh's screenshot): one set of line icons instead of mixed emoji, a grouped toolbar above the picture (control / draw, keyboard and clipboard, zoom, then record, save picture, fullscreen), and a cleaner remote with a round direction pad.
- Toolbar, picture and status fit in the window without scrolling. Quick tools moved from the narrow remote column to their own card under the picture, each button with its name; quick help has its own card too.
- The status is short chips instead of one long line, the name field has a label, the pen colour only shows while drawing, "Request screen" only while there is no stream, and control / ADB states are words in the page's language.
- The result of an action is a floating message, so the page no longer jumps. The Samsung TV tab uses the same remote.

## 0.18.0
- Direct connection for remote help over the internet (Moh): picture and input go straight between the helper's browser and the device (WebRTC data channels, `core/DirectLink.kt`) instead of through the relay server. If both networks block that, a TURN server is used; if nothing works, or the direct way breaks, the relay carries on as before. The status line shows which way is used.
- Same picture, quality and tools as before: the same H.264 stream and the same messages, only another way. Login, permission level and ending a session still go through the relay connection; closing it closes the direct one.
- New setting "Direct connection to the helper" (Security, Remote helpers; on). A direct connection lets both sides see each other's internet address.
- The app is about 10 MB bigger (WebRTC library).

## 0.17.8
- Fire TV control failed with "relay -> this device (network ADB): HTTP 403" (Moh). The 403 was not ADB: the relay agent (Google TV) refused the link saved on the Fire TV. The message now says so, and the control page opens a box to paste the relay's current link; it is tested first and saved only when the relay accepts it.
- "Copy this device's link" under Agent & log; renewing the token warns that devices controlled through this one need the new link.

## 0.17.7
- Fire TV home screen (Moh's screenshot): English texts were mixed with the Arabic name and right-to-left layout. Before Android 13 the language chosen in the app was reset to "system" at every start, while the layout kept the chosen language. The choice is now kept (and restored for devices that already lost it), and texts, name and direction always use the same language.
- The status tiles fit a TV without scrolling (they were cut off under the header) and leave no empty space: two large and three small tiles; going up to the header also scrolls back to the top.
- The version number fits inside its corner ribbon, the focus ring sits evenly around the buttons on TVs, and the ADB state is translated.

## 0.17.6
- Live view: leaving the live tab and coming back quickly showed "Connecting…" for two seconds and then left two connections running (every frame sent and decoded twice). The late close event of the old connection no longer touches the new one.
- A dropped connection is restored after 0.2 s instead of 2 s (then every 2 s), one failing key or gesture no longer ends the connection, and the log says why a viewer left.
- New quality "Smoothest motion: 720p at 60 fps" for devices whose encoder cannot do 1080p60 (Moh's Google TV went back to 30).

## 0.17.5
- 0.17.3 still left the control service off after an update (Moh, Google TV). The watchdog stopped whenever Android reported the app as "restricted" — and that reading can stay wrong — so it never wrote the setting. Now each try does every step on its own, off the main thread: lifts the restriction and grants WRITE_SECURE_SETTINGS over self-ADB where possible, then writes the setting anyway (if Android still drops it, the next try repeats). Each failed try logs the restriction mode, the permission, ADB state and the result.

## 0.17.4
- Smoother live view on TV sticks (Moh): Google TV ran at 30 fps because its encoder declares no more for 1080p, although such hardware often does 60. The agent now tries 60 and measures the encoder (`EncoderPace`): when frames get older than 50 ms, or the encoder refuses or fails, it goes back to the declared rate by itself.
- Fewer delay peaks: a full key frame every 10 s instead of every 3 s (a viewer that needs one still gets it at once).
- The status line under the picture shows shown/target fps and the encoder's delay in ms.

## 0.17.3
- After every app update the control service was off again and had to be switched on by hand (Moh, Google TV). The agent's watchdog (every 30 s, also without the screen open) now switches it back on by itself: 30 s, 1, 2, 4, 8 min apart, then every 10 min, lifting the Android 13+ restricted setting over ADB first when needed. A stale entry (listed but not running) is removed and re-added so the system binds the service again; the "Enable control" buttons do the same. Not on Fire OS.
- The control page showed "Control ✗" while control worked over ADB; it now shows "✓ ADB" and that the accessibility service is off.

## 0.17.2
- "⚡ Faster mode" answered "Forbidden" when the control page has a password (Moh): the page no longer had the link token, and browsers do not send the session cookie from an http page to https. The page now passes its session over with a one-time ticket (`POST /api/handoff`, valid for one minute).

## 0.17.1
- "⚡ Faster mode" was missing on Google TV (Moh): the likely cause is port 8443, which Google's Cast receiver uses there. The https page now uses 8768 (then 8769, 8770). The button always shows on http pages and says why when https could not start; the status line shows "⚡ faster mode on" when the fast decoder is in use.
- Sharper picture on encoders that need multiples of 16 (Google TV): 1088 lines with the screen shown 1:1 instead of scaling it down to 1072.

## 0.17.0
Remote control that feels like sitting in front of the device, and a sharper picture (Moh):
- Mouse: the arrow is drawn by the page while it moves, so it is never behind the picture. When the mouse rests or taps, the device shows it with the name and the page's arrow steps aside (still one arrow only). Setting `pointerFollow` brings back the old way.
- Dragging and the wheel move a real finger on the device while you move (`{"touch":"d|m|u"}`), instead of one swipe after you let go. Ways, fastest first: injector over ADB, control service (Android 8+, continued strokes), relay; where none can do it live the gesture is sent whole at the end. Holding still for 0.45 s is a long press.
- Remote buttons act on press instead of release; arrows, volume and delete repeat while held. On Android 13+ the control service sends real D-pad events. Fire TV through the relay: one open connection (`/api/relay-ws`) instead of a new HTTP request per key.
- Picture: new quality "Maximum" (default) = the device's own resolution, up to 60 fps (`streamFps`), 15 Mbit/s for 1080p60 and up to 40 for larger screens, High profile on Android 10+, exact 1080 lines (1072 before, which blurred text). The picture follows when a phone is turned.
- Delay: the stream header says "no reordering" (`LowDelaySps`), so browsers show every frame at once; the page acknowledges frames and the bit rate drops at once on a slow network and climbs back (`RateControl`, `FrameQueue`). The status line shows Mbit/s and the response time in ms.
- "⚡ Faster mode": the same page over https on port 8443 with the agent's own certificate (`SelfCert`; the browser warns once). Browsers allow their fast decoder only on https pages.

## 0.16.0
New look for the device screen and the control page (Moh: simple, beautiful, professional, for phones, tablets and TVs):
- Device screen: a header with the icon, name, this device (model · Android version), a state chip (ready / screen shared now / sharing stopped) and the settings button (no more floating button over the content). A card "Open the control page" with the QR, an "At home | Anywhere" switch, the address and Open / Copy. Status tiles for live screen, control, ADB, Tailscale and licence: green when fine, amber when a step is missing, and that tile carries its own button (Enable control, Allow screen sharing, Licence). "Get remote help" as one wide button, "End session" / "Stop sharing" always last in the same place. Two columns from 640 dp (tablets; a TV at 960x540 dp fits without scrolling, QR next to the tiles), one scrolling column on phones (status first, then the code). The remote starts on the most useful next step.
- Control page: side menu with icons on wide screens (laptop, TV browser), a row of pills on tablets, a bottom bar with icons and short names on phones. Sticky header, softer cards with thin borders, a clear yellow focus ring for keyboard and TV remotes, apps and device info in a grid on wide screens, larger text on very large screens.

## 0.15.0
- Whole-app lock: with an app PIN set, the app opens on a lock screen and shows nothing else until the PIN (number pad for the remote, number keys type directly) or, on phones, fingerprint / face. The PIN pad opens by itself; locks again after `lockMinutes` or when the app goes to the background. Setting `lockAtOpen` (Security, on by default); turned off, only the settings, link and "always" steps ask as in 0.10.0.
- Remote help still works from the lock screen: "Get remote help" and the support code are shown there, and the consent dialog appears on top ("always allow" still needs the PIN).

## 0.14.3
- 0.14.2 did not detect the restricted setting on Google TV (the switch stayed grey and no hint appeared). The check now follows the Settings app (anything but "allowed" counts as restricted, also when the mode cannot be read), the mode is logged at start and returned in the status (`control.restrictedMode`), and on Android 13+ the device screen always shows the computer command while control is off.

## 0.14.2
- Google TV / Android 13+: the control service switched itself off right after being turned on and the switch went grey ("control service is off"). Android marks apps installed outside a store as "restricted" and drops their accessibility service ("disallowed by device admin policy"). The agent now detects this (`Provision.restricted()`), lifts it over its own ADB (`appops set … ACCESS_RESTRICTED_SETTINGS allow`) and then enables the service itself; the one-time setup is no longer "done" while it is restricted. Where self-ADB is not available, the device screen, the status page and the error message show the one computer command.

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
