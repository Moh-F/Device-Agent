# Device Agent LAN API (v1)

Base: `http://<device-ip>:8765`. Every request needs the token: `?token=...` or header `X-Token: ...`.
Only private-network and Tailscale (100.64.0.0/10, fd7a::/48) clients are accepted. Responses are JSON (`{"ok":true,...}` / `{"ok":false,"error":"..."}`) unless noted.
CORS is open (`*`) so a central control page can call it; the token is still required.

## Session ended on the device (0.12.0)

"End this session" disconnects every live view WebSocket: before closing, the agent sends `{"type":"ended"}` and the page
stops reconnecting. Helpers let in over the relay are revoked. Nothing else changes (token, password, later access).

## Sharing stopped on the device (0.11.0)

"Stop all sharing" (button on the agent's home screen and in its notification) closes every live view / log
stream, releases screen capture, ends remote help on the relay (and turns "always available" off), signs out
every browser session and closes the Tailscale gateway port. Until "Resume sharing" is pressed on the device
(behind the app PIN), **every** request answers `423` (`{"error":"paused"}`, or an explanation page for `GET /`),
from the home network, Tailscale and the relay alike. The state survives a restart.

## Password and sessions (0.10.0)
Once the owner sets a password (control page → Agent → Security), the token alone no longer opens anything except
`POST /api/relay` and `GET /api/license` (device-to-device). Browsers log in and get the cookie `das`
(HttpOnly, SameSite=Strict); other clients send the session as header `X-Session`.

| Method | Path | Body | Notes |
|---|---|---|---|
| POST | `/api/login` | `{"password"}` | Needs the token (link) or an expired session of the same browser. `200 {ok,session}` + cookie, `401 wrong`, `403 link` (no token), `429 {waitMs}` (5 wrong tries: 30 s, doubling up to 1 h per address) |
| POST | `/api/logout` | | Ends this session |
| GET | `/api/me` | | `{auth: token\|session\|helper, level: owner\|view\|control\|apps, passSet, pinSet}` |
| GET | `/api/security` | | Status, signed-in browsers, trusted helpers (owner only) |
| POST | `/api/security` | `{"action":"password","current","new"}` / `clearPassword {current}` / `clearPin {current}` / `logout {id}` / `logoutAll` / `untrust {hid}` | Owner only. `current` = current password when one is set |

Without a session: `GET /` shows the login page (401), API calls answer `401 {"error":"login"}`.
Sessions: password again after 7 days unused or 30 days after the login; forgotten after a year.

Remote helpers (internet relay, `core/Support.kt`) do not log in: the owner allowed them on the device with a level
(`view` = see and read, `control` = + remote / messages / quick buttons, `apps` = + install / remove apps / Android settings).
Helpers never reach token, security, settings changes, shell, ADB, setup or relay (403).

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
| POST | `/api/input` | `{"key":"HOME"\|26,"long"}` / `{"text"}` / `{"tap":[x,y]}` / `{"tapN":[0..1,0..1]}` / `{"swipe":[x1,y1,x2,y2,ms]}` / `{"swipeN":[...]}` | ADB if available, else accessibility service |
| GET | `/api/screenshot` | | PNG |
| POST | `/api/power` | `{"action":"sleep\|wake\|toggle\|reboot"}` | |
| WS | `/ws` | | Live view + control. Out: binary `[1 key / 2 delta][u32 duration ms][H.264 Annex-B]`, JSON `{"type":"status",...}`. In: JSON input as `/api/input`, `{"quality":"low\|medium\|high"}`, `{"type":"keyframe"}`, `{"type":"consent"}`, `{"type":"hello","name":"Moh · Chrome"}` (answer `{"type":"hello","canInput":true,"color":"#22D3EE"}`), `{"type":"ptr","x":0..1,"y":0..1,"down":false}` / `{"type":"ptr","hide":true}` (pointer with name over the device screen, allowed for view-only too), `{"type":"draw","pts":[[x,y],...],"c":"#F43F5E","start":true}` / `{"type":"drawClear"}` (drawing over the device screen, fades after 6 s) |
| GET | `/api/tools` | | `{volume:{cur,max},brightness:{cur,auto},rotation:{auto,user},can:{system,service,adb,sdk}}` |
| POST | `/api/tools` | `{"action":"volume\|brightness","value":n}`, `{"action":"autoBrightness","on":true}`, `{"action":"rotate","value":"auto\|0\|1\|2\|3"}`, `{"action":"notifications\|quickSettings\|collapse\|splitScreen\|lock\|wake\|screenshot\|powerMenu"}` | Quick tools (409 when this device cannot) |
| GET | `/api/clipboard` | | `{ok,text,from:"clipboard\|field"}` (Android 10+ hides the clipboard: falls back to the focused field) |
| POST | `/api/clipboard` | `{"text":"...","paste":true}` | Device clipboard, optionally paste into the focused field |
| POST | `/api/control` | `{"action":"enable\|screen-consent\|screen-stop"}` | Control service / screen capture |
| GET | `/jmuxer.js` | | MSE muxer used by the page (MIT, see docs/third-party) |
| POST | `/api/shell` | `{"cmd"}` | Only when the agent setting "allowShell" is on |
| POST | `/api/adb` | `{"action":"test\|reset-key"}` | |
| POST | `/api/token` | | New token (old links stop working) |
| GET/POST | `/api/schema`, `/api/settings` | | Agent's own settings (schema-driven) |
| GET | `/api/log`, `/stream`, `/download` | | Log (JSON, SSE, file) |

## Relay (`POST /api/relay`)
Runs one input command on another device in the home over network ADB (used by Fire TV agents whose setting
"relay" points at this agent). Body `{"target":"192.168.178.25","cmd":"input keyevent KEYCODE_HOME"}` or
`{"target":"…","action":"test"}`. Only `input keyevent|tap|swipe|text '…'` and only private or Tailscale IPv4 targets
(port 5555 unless given). The target shows "Allow debugging?" once for this agent's key.

## Samsung TV (`GET /api/samsung`, `POST /api/samsung`)
Bridge to a Samsung Smart TV (Tizen 2016+) on the home network, set by the agent setting `samsungTv` (IP).
`GET` returns `{configured, ip, online, name, model, power, connected, canWake, error}`. `POST` bodies:
`{"action":"key","key":"KEY_HDMI1","hold":false}`, `{"action":"text","text":"…"}`, `{"action":"apps"}` -> `{apps:[{appId,name}]}`,
`{"action":"launch","appId":"…"}`, `{"action":"wake"}` (Wake-on-LAN), `{"action":"disconnect"}`.
The TV asks "Allow Device Agent?" once; the token (port 8002) is kept per TV.

## Setup (`GET /api/setup`, `POST /api/setup`)

One-time hands-free setup. `GET` returns `{done, screenWithoutDialog, backgroundStart, secureSettings, commands[]}`.
`POST` runs the commands over the agent's own ADB (accept "Allow debugging?" once; not on Fire OS) and returns
`{result, status}`. From a computer: `.\scripts\provision-device.ps1 -Device <ip>`.

## Quick help (`POST /api/message`, `POST /api/quick`, `GET /api/access`)

- `POST /api/message {text, seconds}`: shows the text on the device screen over any app (overlay when "display over
  other apps" is granted by the one-time setup, else a toast). `seconds` 3–120, default 15.
- `POST /api/quick {action}`: `home`, `open` (with `pkg`, launched by intent, no ADB needed), `restart-agent`.
- `GET /api/access`: last 200 uses of the control page (page opens, live view, every POST) with time and client IP.

## Remote help over the internet (relay)
The agent does not open a port for this. With "Get remote help" (or setting `supportAlways`) it connects OUT to the relay
(`relayUrl`, source in `relay/`, deployed by `.github/workflows/relay.yml`) and gets a 9-digit code.

- Helper: open the relay page, enter the code (and a name). The device asks its owner; after "allow" the helper is sent to
  `https://<relay>/s/{code}/{link}/`, which is this control page served through the relay.
- The relay forwards each request of that link to the device over the device's WebSocket; the agent replays it on
  `127.0.0.1:8765` with its own token (header `X-Token`) and the helper's name (`X-Helper`, URL-encoded, shown in the access log).
  `/api/token` is refused through the relay. Uploads and downloads are streamed in chunks; live view frames over 1 MiB are dropped.
- Protocol between device and relay: see the header comment of `relay/src/worker.js`.
