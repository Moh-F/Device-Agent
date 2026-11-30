# Quality, tests, CI

## Tests
- Unit tests for logic (updater version compare, log redaction, settings), widget tests for splash/ribbon/settings, golden tests for ar RTL and de long text, integration test for first launch.
- Coverage target >= 70% on core/.

## Static checks
`dart format --set-exit-if-changed .`, `flutter analyze --fatal-infos`, dependency audit (`dart pub outdated`, `dart pub deps`), license check.

## CI (GitHub Actions) - `templates/ci/release.yml`
- On PR: format, analyze, test.
- On merge into `main` with a new version (and on tag `v*`): build signed Android APK (+AAB), Windows/Linux/macOS artifacts (matrix), compute sha256, generate `latest.json`, publish the GitHub Release (marked latest) with notes from `CHANGELOG.md`.
- Pin action versions by commit/tag, minimal permissions (`contents: write` only on release job). Secrets only via GitHub Secrets.

## Release checklist
1. Bump version+build, update CHANGELOG (ar/en/de)
2. Merge the PR once CI is green; the Release workflow publishes it
3. Install previous release on a device, update to the new one via in-app updater, confirm data kept
4. Check RTL/LTR, dark/light, TV focus
5. Confirm the Release run is green and the release has the APK + latest.json
