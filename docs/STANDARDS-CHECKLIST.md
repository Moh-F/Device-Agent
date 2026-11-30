# app-standards checklist (fill in per app)

| Item | Status |
|---|---|
| Stack: native Kotlin + Compose (Android / Android TV) | from template |
| App icon + TV banner | PLACEHOLDER crescent: replace |
| Version ribbon, splash with real progress | done in template |
| ar (RTL) / en / de + per-app language | done in template |
| Responsive/adaptive tokens (`core/Adaptive.kt`, window size classes, TV overscan, max widths) | done in template; screenshot matrix in CI NOT yet |
| Light/dark presets + custom colors | done in template (extend `Schema.fields`) |
| Signed in-app update via GitHub Releases | done; needs keystore + 4 secrets |
| Redacted rotating log + LAN control page | done in template (off by default) |
| Repo protection (LICENSE, SECURITY, CODEOWNERS, rulesets) | files done; run `scripts/protect-repo.ps1` |
| Tests + CI + release workflow | done in template |
| Bundled fonts | NOT yet |
| UI/golden tests | NOT yet |
