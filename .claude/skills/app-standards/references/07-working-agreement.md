# Working agreement (owner: Moh, agreed 2026-11-27)

How the owner and the AI collaborate on every app. Follow it without being reminded.

## Roles
- Owner: decisions, device testing, and the steps the AI cannot do: create the repo, create the signing key (types the password), add GitHub secrets, push the release tag, press "Publish release", install on devices.
- AI: writes code, tests, CI, docs; pushes commits to the owner's repo; reads CI results; fixes problems; tells the owner exactly what is left.

## Flow
1. **Intake once.** Ask the essential questions together at the start (references/00-intake-questions.md), then build without interrupting.
2. **Code on GitHub.** Work in the owner's repo; CI (tests, lint, build) is the compiler when no Android SDK is available. Read the CI log after every push and fix failures.
3. **Live tweaks without rebuilds.** Visual settings live in the settings schema (TV panel + phone page), so look-and-feel changes need no new build.
4. **Fast testing.** For quick checks the owner installs the CI debug APK with ADB (or builds in Android Studio). For debugging odd failures the owner opens the project in Android Studio and sends the error.
5. **Official release, fully automated.** Version raised in the PR -> Claude merges once CI is green -> CI tests, signs and publishes the release -> in-app update reaches devices. Never stop at an open PR or hand the owner build/sign/publish steps; only account logins, creating keys/certificates and adding secrets are the owner's.

## Communication
- Exact copy-paste commands for every step the owner must do (PowerShell on Windows), with what success looks like.
- After each stage say plainly what was actually tested and what was not (e.g. "built green on CI; not run on a device yet").
- Never claim an action happened that the environment cannot do (repo creation, secrets, device access). Say it, give the command.
- Keep secrets (passwords, keystore) out of chat; the AI never sees them.
- Reply in Arabic unless asked otherwise; code, commits and docs follow the app's languages (ar/en/de).
