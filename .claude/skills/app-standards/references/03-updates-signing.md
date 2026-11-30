# Updates and signing

## Why updates install over the old version without data loss (Android)
Android installs an APK over an existing app only if (1) same package name, (2) signed with the SAME key, (3) versionCode is higher. User data stays. So: ONE keystore per app (or one for all apps, owner choice: recommended one per app), never lost, never changed.

## Keystore (owner machine only, never in chat/cloud/repo)
Simplest proven way (Windows PowerShell; Linux/macOS: same command with `keytool` from any JDK):
```
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -storetype PKCS12 -keystore "$HOME\<App>.p12" -alias <App>-release -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=<App>, O=<Owner>, C=DE"
```
- The owner types the password (12+ chars); press Enter at the key-password prompt (PKCS12 uses the same one). The AI never sees it.
- A `.p12` is already password-protected, so no extra encryption is needed: copy the file to TWO places (USB + cloud), keep the password in a password manager.
- Optional: `scripts/create_keystore.sh|.ps1` does the same plus an openssl-encrypted backup and key.properties (needs openssl).
- The Gradle signing config must use `storeType = "pkcs12"` (see templates/android-kotlin/app/build.gradle.kts).
- CI secrets (GitHub > Settings > Secrets > Actions): `KEYSTORE_B64` (PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\<App>.p12")) | Set-Clipboard`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (= `<App>-release`), `KEY_PASSWORD` (= same password).
- Play Store: enroll in Play App Signing; this key becomes the upload key.
- `.gitignore`: `*.jks`, `*.keystore`, `*.p12`, `*.enc`, `*.b64`, `key.properties`.
- The sandbox/AI environment usually CANNOT create repos, push tags or read secrets. Tell the owner these steps are theirs and give exact commands.

## Release channel: GitHub Releases
Each release (tag `vX.Y.Z`) holds: the signed artifacts per platform and `latest.json` (template in `templates/ci/latest.json`):
```
{ "version":"1.2.3", "build":45, "minBuild":40, "mandatory":false,
  "notes":{"ar":"...","en":"...","de":"..."},
  "assets":{"android":{"url":"...apk","sha256":"..."},"windows":{...},"linux":{...},"macos":{...}} }
```
App fetches `https://github.com/<owner>/<repo>/releases/latest/download/latest.json` (works for public repos; private repos need a token, avoid shipping tokens: use a public releases repo instead).

## Client flow (template `updater.dart`)
1. On start (non-blocking, with timeout 5 s) and then at most every 6 h: GET latest.json.
2. Compare `build` with installed build number (not the version string).
3. If newer: mode silent -> download in background and prompt install; prompt -> dialog with notes and Update/Later (Later snoozes 24 h, skip-this-version option); forced (`mandatory` or installed build < `minBuild`) -> blocking dialog.
4. Download to app cache with progress, verify SHA-256, then install.
5. Never send identifying data in the request (plain GET, no custom headers beyond User-Agent app/version).

## Per platform
- Android/TV: APK download + system package installer (permission REQUEST_INSTALL_PACKAGES; user must allow "install unknown apps" once). Fully silent install is impossible without root/device-owner; Fire TV same. Optionally also open the GitHub link.
- Windows: download signed installer (Inno Setup/MSIX) or zip, run installer then exit. Sign with a code-signing cert when available (SmartScreen).
- macOS: notarized dmg/zip; for in-place update consider Sparkle; otherwise open download.
- Linux: AppImage replace-in-place or open release page; Flatpak/deb users update via their package manager.
- iOS: no sideloading updates; check version and link to App Store/TestFlight only.
- Web/PWA: service worker auto-updates; show "new version, reload" snackbar.

## Versioning
SemVer in pubspec, build number monotonic (CI can use `github.run_number` offset). Tag = `v` + version. Changelog per release in ar/en/de.

## Release flow (verified end to end)
Fully automatic: the owner does not push tags or press "Publish release".
1. Owner creates the key and the 4 secrets once (the only manual step).
2. Claude raises `VERSION_NAME` (gradle.properties / pubspec) and the release notes in the PR, and merges it once CI is green.
3. The merge into `main` runs `release.yml`: tests, signed APK verified with apksigner, `latest.json` (build = `github.run_number`), and a PUBLISHED release `vX.Y.Z` marked latest. A version that already has a release is skipped.
4. The tag ruleset must NOT block tag creation (`docs/ruleset-tags.json` protects update/deletion only), otherwise the workflow cannot create `vX.Y.Z`.
5. Fallbacks: a tag pushed by hand still builds (draft), and `gh workflow run release.yml -f tag=vX.Y.Z` rebuilds an existing release. Drafts are invisible to the updater (`releases/latest/download/latest.json` returns 404 until published).
6. Before testing the updater, open that URL in a browser; it must download JSON with the new `build`.
7. To test an update: merge a PR that raises the version, wait for the Release run, then restart the app. Version name comes from the tag, versionCode from `run_number` (per workflow, starts at 1). If an app was previously released by another scheme, start `run_number` offset (e.g. `run_number + 100`) so versionCode never goes down.
8. Android needs "install unknown apps" allowed once for the app (Fire TV: Settings > My Fire TV > Developer options).
9. Repo must be PUBLIC for tokenless updates.
