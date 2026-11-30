# Device Agent / وكيل الأجهزة / Geräte-Agent

A small agent app for **Android TV, Fire TV and Android phones**. Once installed and started it serves a
token-protected control page on the home network, so the device can be fully controlled from **any web browser**:

- Device info (model, Android version, screen, RAM, storage, battery, uptime)
- Apps: list with icons, search, open, stop, clear data, enable/disable, uninstall, **install an APK from the browser**
- **Live screen** in the browser (H.264, low delay) with a full remote beside it: D-pad, OK, Back/Home/Recents,
  volume, media keys, typing (any language), click/drag on the picture = tap/swipe on the device
- Works at home and, through Tailscale, from anywhere
- Android settings: browse and change `global` / `secure` / `system` settings
- Optional free shell (off by default), agent settings (same schema as the on-screen panel) and live log

Built from `Moh-F/App-Template` (app-standards baseline: splash with progress, version ribbon, ar/en/de + RTL,
signed in-app updates, redacted log, tests, CI). The on-device part of the project's hybrid design: a network
ADB hub can do the same over ADB, and calls this agent's JSON API (see [docs/API.md](docs/API.md)) for in-device work.

## How it works
The agent connects to the device's **own** adb daemon (`127.0.0.1:5555`, `core/MiniAdb.kt`, ported from Mawaqit-Home)
and runs shell-user commands (`pm`, `cmd package`, `settings`, `input`, `screencap`). A normal app is not allowed to do these.
Without ADB it falls back to what a normal app may do (install/uninstall with a confirmation on the screen, open apps).

## Setup on a device (once)
1. Install the APK (`adb install -r app-debug.apk`) and open **Device Agent**.
2. **Control (keys, taps, typing):** on Fire TV run once from a computer
   ```
   adb shell pm grant com.mohdev.deviceagent android.permission.WRITE_SECURE_SETTINGS
   adb shell appops set com.mohdev.deviceagent WRITE_SETTINGS allow
   ```
   The agent then switches its own accessibility service on (also after updates). On phones / Google TV you can
   instead press **Enable control** on the agent screen and switch "Device Agent" on in the accessibility settings.
3. **Live screen:** the first time, press **Start now** on the device (Android 7-9: tick "don't show again").
   With control enabled the agent presses it itself. Android 14+ asks again after each restart of the agent (system rule).
4. Scan the QR code on the screen with your phone, or open the address in any browser on the same network.

### From outside the home (Tailscale)
Install Tailscale on the device (Google Play on Google TV/phones; on Fire TV sideload the Tailscale Android TV APK)
and on your phone/laptop, sign in to the same account. The agent screen then shows a second QR code
"from anywhere via Tailscale" (`http://100.x.y.z:8765/...`). Traffic is end-to-end encrypted by Tailscale.

### Limits
- Protected video (Netflix, Prime, Disney+) appears black in the live picture (Android blocks capturing it).
- D-pad without ADB moves the focus between on-screen elements; a few apps (games, some players) may ignore it.
- Fire TV blocks the agent's own ADB connection (`EOFException`): everything above works without it.
- Phones (Android 11+): self-ADB on port 5555 only after `adb tcpip 5555` from a computer (optional now).

## Fire TV: remote control through a relay

Fire OS 6 starts no third-party accessibility service and refuses self-ADB, so the Fire TV agent can show its
screen but cannot press keys itself. Install Device Agent on another Android device that stays on in the same
home (Google TV, old phone) (no debugging needs to be switched on there). On the Fire TV agent,
open the Agent tab of its browser page and paste the other agent's link into "Control relay". The Fire TV then
asks "Allow debugging?" once (tick "always"). Keys, taps, swipes and text then go: browser -> Fire TV agent ->
relay agent -> network ADB -> Fire TV.

## Releases (automatic)

Every merge into `main` whose `VERSION_NAME` in `gradle.properties` has no release yet is built, signed and
published as `vX.Y.Z` (`Device-Agent-vX.Y.Z.apk` + `latest.json`); the installed app then offers the update.
To ship a new version: raise `VERSION_NAME`/`VERSION_CODE`, update `CHANGELOG.md` and `release_notes/`, merge.

Signing needs 4 repository secrets, added once by the owner: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD` (create the key with `scripts/create_keystore.ps1 -App Device-Agent`). Without them the release
job stops with a clear error; CI still builds and tests.

## Security
- Reachable only from private (LAN) addresses and only with the 24-character token; renew it in the agent settings.
- Plain HTTP on the home network: never forward the port to the internet.
- Free shell commands are off by default.

Build: open in Android Studio, or `gradle assembleDebug` (Gradle 8.10+, JDK 17).

## License / Rights
Copyright (c) 2026 Moh-F. All rights reserved. See [LICENSE](LICENSE), [SECURITY.md](SECURITY.md), [docs/REPO-PROTECTION.md](docs/REPO-PROTECTION.md).
