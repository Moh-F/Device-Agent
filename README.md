# Device Agent / وكيل الأجهزة / Geräte-Agent

A small agent app for **Android TV, Fire TV and Android phones**. Once installed and started it serves a
token-protected control page on the home network, so the device can be fully controlled from **any web browser**:

- Device info (model, Android version, screen, RAM, storage, battery, uptime)
- Apps: list with icons, search, open, stop, clear data, enable/disable, uninstall, **install an APK from the browser**
- Remote: D-pad, Back/Home/Menu, volume, media keys, typing text, sleep/wake/reboot
- Screen: live screenshot, click on the picture = tap on the device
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
1. Turn on developer options and **ADB debugging** (Fire TV: Settings > My Fire TV > Developer options > ADB debugging;
   Android TV: Network debugging / USB debugging; phones: see below).
2. Install the APK and open **Device Agent**. Accept **"Allow debugging?"** on the screen and tick **Always allow**.
3. The screen shows `http://<ip>:8765/?token=...`. Open it in a browser on the same Wi-Fi.

**Fire TV:** Amazon blocks the agent's own ADB connection (`EOFException`). Without ADB the agent still shows info,
lists apps, installs/uninstalls with a confirmation on the TV and reads settings. To let it change settings, run once from a computer:
`adb shell pm grant com.mohdev.deviceagent android.permission.WRITE_SECURE_SETTINGS` and
`adb shell appops set com.mohdev.deviceagent WRITE_SETTINGS allow`. Full control (keys, screenshot) on Fire TV comes from the network ADB hub.

**Phones (Android 11+):** port 5555 is only open after `adb tcpip 5555` from a computer (again after every reboot).
Wireless-debugging pairing (TLS) is not supported yet.

## Security
- Reachable only from private (LAN) addresses and only with the 24-character token; renew it in the agent settings.
- Plain HTTP on the home network: never forward the port to the internet.
- Free shell commands are off by default.

Build: open in Android Studio, or `gradle assembleDebug` (Gradle 8.10+, JDK 17).

## License / Rights
Copyright (c) 2026 Moh-F. All rights reserved. See [LICENSE](LICENSE), [SECURITY.md](SECURITY.md), [docs/REPO-PROTECTION.md](docs/REPO-PROTECTION.md).
