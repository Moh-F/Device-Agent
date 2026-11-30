# Repository protection and rights (every public repo)

Owner decision (2026-11-27): every app repo is public (needed for tokenless updates) but must be protected and keep all rights. Apply this to EVERY new repo before the first release.

## In the repo (the AI does this; copy `templates/repo-protection/`)
- `LICENSE`: proprietary "all rights reserved, source-available" text (fill OWNER, app name, third-party name). Never use MIT/GPL unless the owner asks.
- Copyright header in every source file: `python3 templates/repo-protection/add-headers.py "<OWNER>"`.
- `SECURITY.md` (private vulnerability reporting, how to verify downloads), `.github/CODEOWNERS`, `.github/PULL_REQUEST_TEMPLATE.md`.
- `PRIVACY.md` and a README "License / Rights" section.
- Release workflow guarded with `if: github.repository == '<OWNER>/<REPO>'` so forks can never build or release; workflows use minimal `permissions`; secrets only in the release job.
- Rulesets as importable JSON: `ruleset-main.json` (no deletion, no force push, linear history, PR + status check `check` required, admin may bypass only through a PR) and `ruleset-tags.json` (release tags `v*` can only be created by the admin, never moved or deleted).
- `docs/REPO-PROTECTION.md` with the owner checklist below.

## Automation (v1.4)
- **Template repository `Moh-F/App-Template`**: new app = "Use this template" (files, workflows, rulesets JSON, skill and CLAUDE.md come with it). Then the AI runs `python3 scripts/init_app.py --name ... --package ... --repo Owner/Name` once.
- **`scripts/protect-repo.ps1 -Repo Owner/Name`** (owner, PowerShell, `gh auth login` once) applies all GitHub settings below with one command (`-DryRun` previews). Copy: `templates/repo-protection/protect-repo.ps1` (needs the two ruleset JSONs in `docs/`).
- Account-wide, once: GitHub Settings > Code security > enable the defaults for new repositories; 2FA.
- Only an Organization can force rulesets onto every new repo automatically; for a personal account the template + script is the realistic automation.

## In GitHub settings (owner steps; the AI environment cannot change settings, give exact clicks)
1. Settings > Rules > Rulesets > New ruleset > Import a ruleset: both JSON files. (If import complains, send the message to the AI to fix the JSON.)
2. Settings > Code security: Dependabot alerts, Secret scanning + Push protection, Private vulnerability reporting ON.
3. Settings > Actions > General: allow GitHub and verified-creator actions only; require approval for all outside collaborators; workflow permissions = read-only.
4. Settings > General: disable Wiki / Projects / Discussions if unused.
5. Account: 2FA (passkey/authenticator), review authorized apps and tokens.
6. Keystore + password: two offline backups; never in the repo.
After rulesets are active, changes to `main` go through a pull request (the AI opens it; the owner merges).

## Honest limits (tell the owner)
- Anyone can view and fork a public repo (GitHub terms) and the public APK can be decompiled (R8 only makes it harder). The license + protections stop unauthorized changes to the owner's repository and make copying a rights violation; they cannot technically prevent copying of public files.
- Optional extra hardening the AI could not do from its sandbox: pin every GitHub Action to a commit SHA (Dependabot keeps them updated).
- Not legal advice: trademark/Impressum questions need a lawyer before commercial use.
