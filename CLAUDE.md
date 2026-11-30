# Instructions for Claude (Device-Agent)

Owner: Moh (Moh-F). Reply in Arabic. Follow the skill in `.claude/skills/app-standards/` (read `SKILL.md`, then `references/07-working-agreement.md`).

Quick rules
- This is a native Kotlin + Compose baseline for Android / Android TV / Fire TV (minSdk 24). Keep every item of the baseline checklist: splash with real progress, version ribbon, ar/en/de + RTL, signed in-app updates via GitHub Releases, redacted log + LAN control page, settings schema, tests, CI.
- New app from this template: run `python3 scripts/init_app.py --name ... --name-ar ... --package ... --repo Owner/Name` once, then add features. Configurable options go into `Schema.fields` in `core/Settings.kt` (one definition feeds the TV panel and the phone page).
- Never ask for or see keys/passwords. Steps you cannot do (create repo, keystore, secrets, GitHub settings) -> give the owner exact PowerShell commands.
- Release is automatic: raise `VERSION_NAME` + release notes in the PR, merge once CI is green, and confirm the Release run published `vX.Y.Z`. Never stop at a PR or hand the owner build/sign/publish steps.
- No Android SDK in the sandbox: CI is the compiler. Push, read the CI log, fix. Say plainly what was tested and what was not.
- Public repo: keep LICENSE (all rights reserved), SECURITY.md, CODEOWNERS and the rulesets in `docs/`. Changes to `main` go through a pull request once rulesets are active.
