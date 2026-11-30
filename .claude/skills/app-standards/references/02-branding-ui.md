# Branding and UI standards

## Unified identity (shared across all apps)
- Same design language: Material 3, rounded 16 px cards, 8-pt spacing grid, consistent settings screen, consistent splash and about page.
- Each app has its own `seedColor` and icon, but shares typography scale, spacing, motion (200-300 ms, easeOutCubic) and component styles. Define in `core/theme.dart` (template provided).
- Fonts: Arabic = Cairo or IBM Plex Sans Arabic; Latin = Inter. Bundle fonts as assets (no runtime Google Fonts download: privacy + offline).

## Icon
- Provide 1024x1024 source PNG (no transparency for iOS), plus adaptive foreground/background and monochrome for Android 13 themed icons. Generate with `flutter_launcher_icons`.
- Android TV: banner 320x180 px (`android:banner`), safe margins, no tiny text.
- Icon must be simple, readable at 48 px, work on light and dark. Propose 3 concepts to the owner first.

## Version ribbon (diagonal corner banner at the bottom)
- Use `templates/dart/version_ribbon.dart`: a diagonal strip in the bottom corner (bottom-end, flips under RTL) showing `v1.2.3 (45)`; ignores pointer events; low-opacity; setting to hide it in release; always shown in beta/debug.

## Splash with progress
- Native splash (flutter_native_splash) shows icon only; then Flutter `AppSplash` (template) shows the icon, a LinearProgressIndicator and a numeric percent. Progress must be REAL: derived from actual init steps (load settings, open DB, check update, warm caches), not a fake timer. Minimum display 600 ms to avoid flicker; max wait for update check 3 s then continue.

## Themes
- Light, dark, system (default). Dark uses true dark surfaces, not pure black on TV (avoid burn-in). Check contrast >= 4.5:1.

## Localization (ar primary, en, de)
- ARB files in `lib/l10n`, `flutter gen-l10n`. Never hardcode strings. Use `EdgeInsetsDirectional`, `AlignmentDirectional`, `TextDirection`-aware icons (mirror arrows). Use `intl` for numbers/dates; for Arabic let user choose Western (0-9) or Arabic-Indic digits.
- Android per-app language (13+): add `res/xml/locales_config.xml` (template) and `android:localeConfig` in the manifest, plus `resourceConfigurations` in Gradle. Also provide an in-app picker that syncs the same setting.
- Test every screen in ar (RTL) and de (long words) for overflow.

## Android TV
- D-pad focus on every interactive widget, visible focus highlight, `FocusTraversalGroup`, 10-foot sizing (min 24 sp body), intent category LEANBACK_LAUNCHER, banner, no touch-only gestures.

## Accessibility
- Semantics labels, text scale up to 2.0 without overflow, touch targets >= 48 dp, reduced-motion respect.
