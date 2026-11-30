# Applies the repository protection settings to a GitHub repo with ONE command.
# Needs: GitHub CLI (gh), logged in as the repo OWNER:  gh auth login
# Usage (PowerShell, from the repo folder):
#   powershell -ExecutionPolicy Bypass -File .\scripts\protect-repo.ps1 -Repo Moh-F/My-App
#   add -DryRun to only print what would be done.
param(
    [Parameter(Mandatory = $true)][string]$Repo,
    [string]$StatusCheck = "check",
    [switch]$DryRun
)
$ErrorActionPreference = "Continue"
$results = New-Object System.Collections.ArrayList

function Step([string]$Name, [scriptblock]$Action) {
    if ($DryRun) { Write-Host "[dry-run] $Name"; [void]$results.Add("DRY   $Name"); return }
    try {
        $out = (& $Action 2>&1 | Out-String)
        if ($LASTEXITCODE -ne 0) { throw $out.Trim() }
        Write-Host "[ok]    $Name" -ForegroundColor Green
        [void]$results.Add("OK    $Name")
    } catch {
        Write-Host "[FAIL]  $Name  ($_)" -ForegroundColor Red
        [void]$results.Add("FAIL  $Name")
    }
}

if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw "GitHub CLI (gh) not found. Install it from https://cli.github.com and run: gh auth login" }
if (-not $DryRun) {
    gh auth status 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Not logged in. Run: gh auth login" }
    $info = gh api "repos/$Repo" --jq '.private' 2>&1
    if ($LASTEXITCODE -ne 0) { throw "Cannot read repo $Repo : $info" }
    if ($info -eq "false") { Write-Host "Repo is PUBLIC: applying full protection." } else { Write-Host "Repo is private: applying protection anyway." }
}

# 1) general repo settings
Step "Disable wiki, projects, discussions; squash/rebase only; delete merged branches" {
    gh api -X PATCH "repos/$Repo" -F has_wiki=false -F has_projects=false -F has_discussions=false `
        -F allow_merge_commit=false -F allow_squash_merge=true -F allow_rebase_merge=true -F delete_branch_on_merge=true
}
# 2) security features
Step "Secret scanning + push protection" {
    gh api -X PATCH "repos/$Repo" -f "security_and_analysis[secret_scanning][status]=enabled" `
        -f "security_and_analysis[secret_scanning_push_protection][status]=enabled"
}
Step "Dependabot alerts" { gh api -X PUT "repos/$Repo/vulnerability-alerts" }
Step "Dependabot security updates" { gh api -X PUT "repos/$Repo/automated-security-fixes" }
Step "Private vulnerability reporting" { gh api -X PUT "repos/$Repo/private-vulnerability-reporting" }
# 3) Actions hardening
Step "Actions: only GitHub-owned and verified actions" {
    gh api -X PUT "repos/$Repo/actions/permissions" -F enabled=true -f allowed_actions=selected
    if ($LASTEXITCODE -ne 0) { throw "permissions" }
    gh api -X PUT "repos/$Repo/actions/permissions/selected-actions" -F github_owned_allowed=true -F verified_allowed=true
}
Step "Actions: default token read-only, workflows cannot approve PRs" {
    gh api -X PUT "repos/$Repo/actions/permissions/workflow" -f default_workflow_permissions=read -F can_approve_pull_request_reviews=false
}
Step "Actions: approval required for all outside contributors" {
    gh api -X PUT "repos/$Repo/actions/permissions/fork-pr-contributor-approval" -f approval_policy=all_external_contributors
}

# 4) rulesets (main branch + release tags)
$docs = Join-Path $PSScriptRoot "..\docs"
$existing = @()
if (-not $DryRun) { $existing = @(gh api "repos/$Repo/rulesets" --jq '.[].name' 2>$null) }
foreach ($f in @("ruleset-tags.json", "ruleset-main.json")) {
    $path = Join-Path $docs $f
    if (-not (Test-Path $path)) { Write-Host "[FAIL]  missing $path" -ForegroundColor Red; [void]$results.Add("FAIL  $f missing"); continue }
    $json = Get-Content $path -Raw | ConvertFrom-Json
    if ($existing -contains $json.name) { Write-Host "[skip]  ruleset '$($json.name)' already exists"; [void]$results.Add("SKIP  ruleset $($json.name)"); continue }
    foreach ($r in $json.rules) {
        if ($r.type -eq "required_status_checks") { $r.parameters.required_status_checks[0].context = $StatusCheck }
    }
    $tmp = Join-Path ([IO.Path]::GetTempPath()) ("ruleset-" + [guid]::NewGuid().ToString("N") + ".json")
    [IO.File]::WriteAllText($tmp, ($json | ConvertTo-Json -Depth 20), (New-Object Text.UTF8Encoding($false)))
    $name = $json.name
    Step "Ruleset: $name" { gh api -X POST "repos/$Repo/rulesets" --input $tmp }
    Remove-Item $tmp -ErrorAction SilentlyContinue
}

Write-Host ""
Write-Host "=== Summary for $Repo ==="
$results | ForEach-Object { Write-Host $_ }
Write-Host ""
Write-Host "Manual steps left (cannot be done by script): 2FA on your account, backup of the signing key, the 4 Actions secrets."
if (($results | Where-Object { $_ -like "FAIL*" }).Count -gt 0) {
    Write-Host "Some steps failed: copy the lines above to Claude, or finish them in Settings (see docs/REPO-PROTECTION.md)." -ForegroundColor Yellow
}
