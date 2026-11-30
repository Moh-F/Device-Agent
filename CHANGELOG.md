# Changelog

## 0.1.0
- First version of the device agent: token-protected LAN control page and JSON API (device info, apps with install/uninstall/stop/clear/disable, remote keys and text, screenshot with tap, Android settings get/put, power, optional shell, live log).
- Self-ADB client (protocol v1, works with Fire OS 6) with streaming APK install; fallbacks without ADB.
- Foreground service keeps the agent running; starts after reboot; fixed port 8765 and a persistent, renewable token.
- Android settings work without ADB (read directly; write after a one-time permission grant from a computer), for Fire TV where self-ADB is blocked.
- QR code of the control link on the agent screen (scan with a phone).
- Built from App-Template (app-standards baseline).
