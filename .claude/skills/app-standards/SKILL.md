---
name: app-standards
description: Use at the start of EVERY new app project (Flutter or native) by Moh. Applies a fixed professional baseline - brand identity, version ribbon, splash with progress, dark/light themes, AR/EN/DE with RTL, signed in-app updates via GitHub Releases, remote error log, GDPR-friendly privacy, tests and CI. Also use when auditing or upgrading an existing app to this standard.
---

# App Standards (Moh) - v1.5

Goal: every app ships with the same professional, world-class baseline, so all apps look, update and behave identically. Read this file first, then the referenced files only as needed.

Also read `references/07-working-agreement.md` first: it defines who does what and how to report progress.

## Workflow (follow in order)

1. **Intake.** Ask the owner the questions in `references/00-intake-questions.md` (app name, package id, platforms, brand colors, features). Do not assume answers; reuse answers already given in the conversation.
2. **Scaffold.** Create the project per `references/01-architecture-stack.md`. Default stack: Flutter (Dart) with Riverpod + go_router. For Android/Android TV-only apps use native Kotlin + Compose and start from `templates/android-kotlin/` (a proven, CI-verified implementation of the whole baseline: splash, ribbon, updater, log + LAN control page, settings schema, ar/en/de, tests, CI, release workflow).
3. **Copy templates** from `templates/` into the project and adapt names. Never rewrite them from scratch unless a platform needs it.
4. **Implement the baseline** (checklist below), each item following its reference file.
5. **Protect the repo.** Prefer the owner's template repo `Moh-F/App-Template` (files + rulesets come with it) and give the owner the one-line `scripts/protect-repo.ps1` command; otherwise apply `references/08-repo-protection.md` by copying `templates/repo-protection/`.
6. **Signing and release.** Never generate or ask for the private key or passwords in chat. Give the owner the exact keytool command and the release flow from `references/03-updates-signing.md` (creating the key and adding the secrets are the owner's only steps; release is automatic on merge).
7. **Verify.** Run analysis, tests and a release build. Walk the Definition of Done below and report each item as done / not applicable / blocked.

## Mandatory baseline checklist

- [ ] App icon: adaptive (Android), monochrome/themed icon, all sizes; Android TV banner 320x180 (`references/02-branding-ui.md`)
- [ ] Diagonal corner ribbon at the bottom showing version number (toggleable in settings, always on in beta builds)
- [ ] Splash screen: app icon + progress bar + numeric percent while real init steps run
- [ ] Responsive/adaptive on ALL screens (smallest phone to largest TV, tablets, foldables, desktop windows, split-screen): window size classes, design tokens, max content widths, safe areas, device-matrix verification (`references/09-responsive-adaptive.md`, `templates/responsive/`)
- [ ] Light and dark themes, follow system by default, user override in settings
- [ ] Languages: Arabic (primary, full RTL), English, German. In-app language picker AND Android per-app language (`locales_config.xml`)
- [ ] Update check at every start (and at most every 6 h while running); modes: silent / prompt / forced, per platform support
- [ ] Updates signed with the same key as the installed version so they install over the old one with no data loss; SHA-256 verified before install
- [ ] Error log: captures all Flutter, platform and zone errors; local file with rotation; optional on-demand LAN web viewer protected by a token
- [ ] Privacy by default (GDPR): no analytics, no tracking, no data leaves the device unless the user opts in; privacy screen in settings
- [ ] Settings screen: language, theme, ribbon toggle, update mode, log viewer, about (version, build, licenses, privacy)
- [ ] Repo protection and rights (`references/08-repo-protection.md`): proprietary LICENSE, copyright headers, SECURITY.md, CODEOWNERS, owner-only release workflow, importable rulesets for main and `v*` tags
- [ ] Unit + widget tests, lint clean, CI builds, signs and publishes the release on merge into main
- [ ] Accessibility: font scaling, contrast, screen reader labels, D-pad/focus navigation on TV

## Definition of Done

`flutter analyze` has zero issues, tests pass, release build starts cleanly, the app updates over a previous signed build without data loss (test this), RTL and LTR layouts were checked visually, and `CHANGELOG.md` plus `latest.json` are produced by CI.

## Lessons from the first real app (Mawaqit Alathan, verified on Fire TV)
- One settings SCHEMA (key, type, range, labels in ar/en/de) can drive both the on-TV panel and a phone/browser control page: do this for every configurable app.
- Fire TV (Fire OS 6) is Android 7.1 / API 25: minSdk 24, no java.time without desugaring (use Calendar / android.icu).
- Keep dependabot to minor/patch only (`templates/ci/dependabot.yml`); major bumps (AGP, Kotlin) open failing PRs.
- Tell the AI environment's limits to the owner early: no repo creation, no secrets, no device access unless the desktop app is linked.
- First CI run is the real compiler when no Android SDK is available locally: push and read the logs.

## Rules

- Prefer the shipped templates and proven packages; pin versions.
- Never hardcode secrets. Keystore, passwords and tokens only via env vars or CI secrets.
- Keep one source of truth for version: `pubspec.yaml` (`version: x.y.z+build`).
- Ask the owner when a decision is not covered here; do not guess on signing, privacy or paid services.

> **In this repo:** the Kotlin baseline is the repository itself (`app/`), created from App-Template. Do not copy `templates/android-kotlin/`. Use `scripts/init_app.py` once, then build the app's own features. Repo protection files and rulesets are already in the repo (`docs/`); run `scripts/protect-repo.ps1` (owner) after creating a new repo from this template. Adaptive tokens are already in `app/.../core/Adaptive.kt`.
