# Live check of the built helper on a Windows runner: origin rules, handshake, and that a move really moves the cursor.
# pwsh pc-helper/test/live.ps1 <path to DeviceAgent-PcHelper.exe>
param([string]$Exe)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Windows.Forms
$fail = 0
function Ok($c, $what) { if ($c) { "ok - $what" } else { "FAILED - $what"; $script:fail++ } }
$p = Start-Process $Exe -ArgumentList '--origin=https://ci.test', '--quiet' -PassThru
Start-Sleep -Seconds 3
function Connect($origin) {
  $ws = [System.Net.WebSockets.ClientWebSocket]::new()
  if ($origin) { $ws.Options.SetRequestHeader('Origin', $origin) }
  try { $ws.ConnectAsync([Uri]'ws://127.0.0.1:8767/ctl', [Threading.CancellationToken]::None).Wait(5000) | Out-Null } catch {}
  return $ws
}
function Send($ws, $text) {
  $b = [Text.Encoding]::UTF8.GetBytes($text)
  $ws.SendAsync([ArraySegment[byte]]::new($b), 'Text', $true, [Threading.CancellationToken]::None).Wait(5000) | Out-Null
}
function Recv($ws) {
  $buf = [byte[]]::new(4096)
  $t = $ws.ReceiveAsync([ArraySegment[byte]]::new($buf), [Threading.CancellationToken]::None)
  if (-not $t.Wait(5000)) { return '' }
  return [Text.Encoding]::UTF8.GetString($buf, 0, $t.Result.Count)
}
try {
  $evil = Connect 'https://evil.example'
  Ok ($evil.State -ne 'Open') 'other web sites are refused'
  $none = Connect $null
  Ok ($none.State -ne 'Open') 'a client without Origin is refused'

  $ws = Connect 'https://ci.test'
  Ok ($ws.State -eq 'Open') 'allowed origin connects'
  Send $ws '{"t":"hello"}'
  $r = Recv $ws
  Ok ($r -match '"ready"') "hello answered ($r)"

  $b = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
  Send $ws ('{"t":"screen","w":' + $b.Width + ',"h":' + $b.Height + '}')
  [System.Windows.Forms.Cursor]::Position = [System.Drawing.Point]::new($b.Left + 5, $b.Top + 5)
  Send $ws '{"k":"move","x":0.5,"y":0.5}'
  Start-Sleep -Milliseconds 400
  $c = [System.Windows.Forms.Cursor]::Position
  Ok ([Math]::Abs($c.X - $b.Left - 5) -le 1) "no movement before control is allowed ($c)"

  Send $ws '{"t":"ptr","x":0.9,"y":0.9,"name":"CI","color":"#F472B6"}'
  Start-Sleep -Milliseconds 400
  $c = [System.Windows.Forms.Cursor]::Position
  Ok ([Math]::Abs($c.X - $b.Left - 5) -le 1) "pointing draws only, it never moves the mouse ($c)"
  Send $ws '{"t":"ptr","hide":true,"x":0,"y":0}'

  Send $ws '{"t":"ctl","on":true,"name":"CI","color":"#F472B6"}'
  Send $ws '{"k":"move","x":0.25,"y":0.75}'
  Start-Sleep -Milliseconds 400
  $c = [System.Windows.Forms.Cursor]::Position
  $ex = $b.Left + [Math]::Round(0.25 * ($b.Width - 1)); $ey = $b.Top + [Math]::Round(0.75 * ($b.Height - 1))
  Ok (([Math]::Abs($c.X - $ex) -le 2) -and ([Math]::Abs($c.Y - $ey) -le 2)) "move lands on the right pixel (got $c, want $ex,$ey)"

  Send $ws '{"t":"clipset","text":"hello from CI ✓"}'
  Start-Sleep -Milliseconds 300
  Send $ws '{"t":"clipget"}'
  $r = Recv $ws
  $sys = try { Get-Clipboard -Raw } catch { "Get-Clipboard: $_" }
  Ok ($r -match 'hello from CI') "clipboard set and read back while in control ($r; system clipboard: $sys)"

  Send $ws '{"t":"ctl","on":false}'
  Send $ws '{"k":"move","x":0.9,"y":0.1}'
  Start-Sleep -Milliseconds 400
  $c2 = [System.Windows.Forms.Cursor]::Position
  Ok ($c2 -eq $c) 'no movement after control is stopped'
} finally {
  Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue
}
if ($fail) { "$fail FAILED"; exit 1 } else { 'ALL OK' }
