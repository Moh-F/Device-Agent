# Copyright (c) 2026 Moh-F. All rights reserved.
# One-time hands-free setup of Device Agent on a device, from a computer with adb (platform-tools).
# After this the agent starts by itself after reboots and updates, shares the screen without the
# "Start now" dialog and switches its control service on by itself. Nobody has to press anything on the device.
#
#   .\scripts\provision-device.ps1 -Device 192.168.178.175            # network ADB (port 5555)
#   .\scripts\provision-device.ps1 -Device 192.168.178.175 -Install   # also installs the latest release first
#
# The device asks "Allow debugging?" once for this computer. The script disconnects at the end, because
# Fire OS accepts only one ADB client at a time (a relay device needs the slot).
param(
    [Parameter(Mandatory = $true)][string]$Device,
    [string]$Adb = "$env:USERPROFILE\platform-tools\adb.exe",
    [switch]$Install
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path $Adb)) { $Adb = (Get-Command adb -ErrorAction Stop).Source }
$pkg = 'com.mohdev.deviceagent'
$target = if ($Device -match ':') { $Device } else { "${Device}:5555" }

& $Adb connect $target | Out-Host
$state = (& $Adb -s $target get-state 2>&1) -join ' '
if ($state -notmatch 'device') { throw "Device $target not ready ($state). Accept 'Allow debugging?' on the screen and run again." }

if ($Install) {
    $rel = Invoke-RestMethod 'https://api.github.com/repos/Moh-F/Device-Agent/releases/latest'
    $asset = $rel.assets | Where-Object { $_.name -like '*.apk' } | Select-Object -First 1
    $apk = Join-Path $env:TEMP $asset.name
    Invoke-WebRequest $asset.browser_download_url -OutFile $apk
    & $Adb -s $target install -r $apk | Out-Host
}

$sdk = [int]((& $Adb -s $target shell getprop ro.build.version.sdk) -join '').Trim()
$cmds = @(
    "appops set $pkg PROJECT_MEDIA allow",
    "appops set $pkg SYSTEM_ALERT_WINDOW allow",
    "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS",
    "appops set $pkg WRITE_SETTINGS allow"
)
if ($sdk -ge 33) { $cmds += "appops set $pkg ACCESS_RESTRICTED_SETTINGS allow" }
$cmds += "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow"
$cmds += "dumpsys deviceidle whitelist +$pkg"
foreach ($c in $cmds) {
    $out = (& $Adb -s $target shell $c 2>&1) -join ' '
    Write-Host ("{0,-60} {1}" -f $c, $(if ($out) { $out } else { 'ok' }))
}
# start the agent (its service then switches the control service on and keeps running)
& $Adb -s $target shell am start -n "$pkg/.MainActivity" | Out-Null
Start-Sleep -Seconds 3
& $Adb -s $target shell input keyevent KEYCODE_HOME | Out-Null
& $Adb disconnect $target | Out-Host
Write-Host "Done. Device Agent on $target is set up for hands-free use."
