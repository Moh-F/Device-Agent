# Device Agent LAN API (v1)

Base: `http://<device-ip>:8765`. Every request needs the token: `?token=...` or header `X-Token: ...`.
Only private-network clients are accepted. Responses are JSON (`{"ok":true,...}` / `{"ok":false,"error":"..."}`) unless noted.
CORS is open (`*`) so a central control page can call it; the token is still required.

| Method | Path | Body / query | Notes |
|---|---|---|---|
| GET | `/` | | Browser control page |
| GET | `/api/info` | | Device info + `adb.state` (`ok`, `needs_allow`, `off`, `blocked`, `unknown`) |
| GET | `/api/apps` | `?system=1` | Installed apps (`pkg,label,version,code,system,enabled,launchable,updated`) |
| GET | `/api/app/icon` | `?pkg=` | PNG 96x96 |
| POST | `/api/app` | `{"pkg","action"}` | `launch, stop, clear, enable, disable, uninstall (keepData), restore` |
| POST | `/api/install` | raw APK bytes, `Content-Length` | Via ADB (`cmd package install -S`); fallback: on-screen confirmation |
| GET | `/api/android-settings` | `?ns=global\|secure\|system` | All keys |
| POST | `/api/android-settings` | `{"ns","key","value"}` | No `value` = delete. Returns the new value |
| POST | `/api/input` | `{"key":"HOME"\|26,"long"}` / `{"text"}` / `{"tap":[x,y]}` / `{"swipe":[x1,y1,x2,y2,ms]}` | |
| GET | `/api/screenshot` | | PNG |
| POST | `/api/power` | `{"action":"sleep\|wake\|toggle\|reboot"}` | |
| POST | `/api/shell` | `{"cmd"}` | Only when the agent setting "allowShell" is on |
| POST | `/api/adb` | `{"action":"test\|reset-key"}` | |
| POST | `/api/token` | | New token (old links stop working) |
| GET/POST | `/api/schema`, `/api/settings` | | Agent's own settings (schema-driven) |
| GET | `/api/log`, `/stream`, `/download` | | Log (JSON, SSE, file) |
