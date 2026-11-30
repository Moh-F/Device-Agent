# New app from this template (owner steps)

1. GitHub: open **App-Template** -> **Use this template** -> **Create a new repository** (Owner: Moh-F, Public, name e.g. `My-App`).
2. Protect it (one command, PowerShell, needs `gh auth login` once):
   ```powershell
   git clone https://github.com/Moh-F/My-App; cd My-App
   powershell -ExecutionPolicy Bypass -File .\scripts\protect-repo.ps1 -Repo Moh-F/My-App
   ```
   Expect a list of `[ok]` lines. Account-wide (once): GitHub Settings -> Code security -> enable the defaults for new repositories, and 2FA.
3. Tell Claude the repo name, app name (ar/en/de), package id and what the app should do. Claude runs `scripts/init_app.py`, builds the features, and CI verifies.
4. Before the first release: create the keystore and the 4 secrets (see `.claude/skills/app-standards/references/03-updates-signing.md`), then nothing else: every merge into `main` that raises `VERSION_NAME` is built, signed and published by `release.yml`.
