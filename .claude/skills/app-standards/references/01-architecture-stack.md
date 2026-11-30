# Architecture and stack

## Default: Flutter (one codebase: Android, Android TV, iOS, Windows, macOS, Linux, Web)
Use native Kotlin/Compose instead only when the app is Android/TV-only and needs deep system APIs (launchers, accessibility services, overlays).

## Structure (feature-first)
```
lib/
  main.dart            # bootstrap: logger -> init steps -> runApp
  app.dart             # MaterialApp.router, themes, locale
  core/                # logger, updater, theme, l10n, settings, version
  features/<name>/     # data/ domain/ presentation/
  shared/widgets/
test/
```
## Packages (pin exact versions in pubspec when starting; check pub.dev for current)
flutter_riverpod, go_router, shared_preferences (settings), package_info_plus, path_provider, http, crypto (sha256), open_filex or android_package_installer (Android install), url_launcher, flutter_localizations + intl, flutter_launcher_icons, flutter_native_splash, freezed/json_serializable only if needed.

## Principles
- Separation: UI -> state (Riverpod) -> repository -> data source. No business logic in widgets.
- Null safety, strict lints (`flutter_lints` or `very_good_analysis`), `analysis_options.yaml` with `strict-casts/inference/raw-types`.
- Everything async uses typed results; never swallow exceptions: log them via `AppLog`.
- Single version source: pubspec `version: 1.2.3+45` (name+build). Build number must strictly increase every release.
- Android: minSdk 24+ (TV: leanback feature optional), targetSdk = latest required by Play. Enable R8 shrink for release, keep rules for reflection if used.
- Performance: const widgets, lazy lists, avoid rebuild storms, profile on a low-end device before release. Cold start target < 2 s on mid devices.

## Native Android/TV template
`templates/android-kotlin/` contains the verified Kotlin + Compose baseline (builds green on GitHub Actions, updater tested on Fire TV). Use it instead of Flutter for Android/TV-only apps.
