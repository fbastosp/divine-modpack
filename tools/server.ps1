<#
.SYNOPSIS
  Headless Forge test server: assemble from the base install + content, boot, run commands, stop, report.
.DESCRIPTION
  Builds .cache\servers\<Name>\ from the Forge base install, fills it with mods and pack content, boots it
  without a window, waits for "Done", optionally runs console commands over RCON, stops it, and prints a
  short report (pass/fail, boot time, error summary). The full report is saved under <server>\reports\.
  Exit code 0 = booted cleanly, 1 = failed.
.EXAMPLE
  tools\server.ps1                                     # boot test (fresh world), then stop
  tools\server.ps1 -ModsFrom .cache\eval\batch1\mods   # use jars from a folder (mod intake)
  tools\server.ps1 -Commands 'forge tps','locate structure minecraft:village_plains'
  tools\server.ps1 -KeepRunning                        # leave it up; then use -Rcon / -Stop
  tools\server.ps1 -Rcon 'list'                        # command against the running server
  tools\server.ps1 -Stop
#>
param(
  [string]$Name = 'test',
  [string]$ModsFrom,
  [string[]]$Commands = @(),
  [switch]$KeepWorld,
  [switch]$KeepRunning,
  [string]$Rcon,
  [switch]$Stop,
  [int]$TimeoutSec = 900,
  [string]$Memory = '6G'
)
$ErrorActionPreference = 'Stop'
$ForgeVersion = '1.20.1-47.4.28'
$ws   = Split-Path -Parent $PSScriptRoot
$base = Join-Path $ws ".cache\servers\base-forge-$ForgeVersion"
$dir  = Join-Path $ws ".cache\servers\$Name"
$pidFile  = Join-Path $dir 'server.pid'
$rconFile = Join-Path $dir 'rcon.secret'
$RconPort = 25576

# ---------------------------------------------------------------- RCON client
function Invoke-Rcon([string]$Command) {
  $password = (Get-Content -LiteralPath $rconFile -Raw).Trim()
  $client = New-Object Net.Sockets.TcpClient('127.0.0.1', $RconPort)
  try {
    $stream = $client.GetStream()
    $stream.ReadTimeout = 120000
    $send = {
      param([int]$id, [int]$type, [string]$body)
      $payload = [Text.Encoding]::UTF8.GetBytes($body)
      $len = 10 + $payload.Length
      $buf = New-Object byte[] (4 + $len)
      [BitConverter]::GetBytes($len).CopyTo($buf, 0)
      [BitConverter]::GetBytes($id).CopyTo($buf, 4)
      [BitConverter]::GetBytes($type).CopyTo($buf, 8)
      $payload.CopyTo($buf, 12)
      $stream.Write($buf, 0, $buf.Length)
    }
    $recv = {
      $hdr = New-Object byte[] 4; $n = 0
      while ($n -lt 4) { $r = $stream.Read($hdr, $n, 4 - $n); if ($r -le 0) { throw 'RCON connection closed' }; $n += $r }
      $len = [BitConverter]::ToInt32($hdr, 0)
      $data = New-Object byte[] $len; $n = 0
      while ($n -lt $len) { $r = $stream.Read($data, $n, $len - $n); if ($r -le 0) { throw 'RCON connection closed' }; $n += $r }
      [pscustomobject]@{ Id = [BitConverter]::ToInt32($data, 0); Body = [Text.Encoding]::UTF8.GetString($data, 8, [Math]::Max(0, $len - 10)) }
    }
    & $send 1 3 $password
    if ((& $recv).Id -eq -1) { throw 'RCON authentication failed' }
    & $send 2 2 $Command
    (& $recv).Body
  } finally { $client.Close() }
}

function Get-ServerProcess {
  if (-not (Test-Path -LiteralPath $pidFile)) { return $null }
  $p = Get-Process -Id ([int](Get-Content -LiteralPath $pidFile)) -ErrorAction SilentlyContinue
  if ($p -and $p.ProcessName -like 'java*') { return $p }
  return $null
}

function Stop-TestServer([int]$WaitSec = 90) {
  $p = Get-ServerProcess
  if (-not $p) { Remove-Item -LiteralPath $pidFile -ErrorAction SilentlyContinue; return }
  try { Invoke-Rcon 'stop' | Out-Null } catch { }
  if (-not $p.WaitForExit($WaitSec * 1000)) { $p.Kill(); Write-Host 'server did not stop in time - killed' }
  Remove-Item -LiteralPath $pidFile -ErrorAction SilentlyContinue
}

function Read-Shared([string]$path) {
  if (-not (Test-Path -LiteralPath $path)) { return '' }
  $fs = [IO.File]::Open($path, 'Open', 'Read', 'ReadWrite')
  try { (New-Object IO.StreamReader($fs)).ReadToEnd() } finally { $fs.Close() }
}

# ---------------------------------------------------------------- ad-hoc actions
if ($Stop) { Stop-TestServer; Write-Host "stopped $Name"; exit 0 }
if ($Rcon) {
  if (-not (Get-ServerProcess)) { throw "server '$Name' is not running" }
  Invoke-Rcon $Rcon; exit 0
}

# ---------------------------------------------------------------- assemble
if (-not (Test-Path -LiteralPath (Join-Path $base 'libraries'))) { throw "Forge base missing - run tools\setup.ps1" }
Stop-TestServer
if (-not (Test-Path -LiteralPath (Join-Path $dir 'libraries'))) {
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  & robocopy $base $dir /E /NFL /NDL /NJH /NJS /NP | Out-Null
}
foreach ($d in 'mods', 'config', 'kubejs', 'defaultconfigs', 'crash-reports') {
  $p = Join-Path $dir $d
  if (Test-Path -LiteralPath $p) { Remove-Item -LiteralPath $p -Recurse -Force }
}
if (-not $KeepWorld -and (Test-Path -LiteralPath (Join-Path $dir 'world'))) { Remove-Item -LiteralPath (Join-Path $dir 'world') -Recurse -Force }
New-Item -ItemType Directory -Force -Path (Join-Path $dir 'mods'), (Join-Path $dir 'reports') | Out-Null

$modCount = 0
if ($ModsFrom) {
  foreach ($j in Get-ChildItem -LiteralPath (Resolve-Path -LiteralPath $ModsFrom).Path -Filter *.jar -File) {
    Copy-Item -LiteralPath $j.FullName -Destination (Join-Path $dir 'mods'); $modCount++
  }
}
# TODO (D-003): when pack/pack.toml exists, install server-side mods with packwiz-installer (-s server).
foreach ($d in 'config', 'defaultconfigs', 'kubejs') {
  $src = Join-Path $ws "pack\$d"
  if (Test-Path -LiteralPath $src) { & robocopy $src (Join-Path $dir $d) /E /NFL /NDL /NJH /NJS /NP | Out-Null }
}

$utf8 = New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $dir 'eula.txt'), "# Minecraft EULA accepted by the owner on 2026-11-28 (docs/decisions.md D-007)`neula=true`n", $utf8)
$secret = -join ((48..57) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
[IO.File]::WriteAllText($rconFile, $secret, $utf8)
$props = [ordered]@{
  'motd' = 'Divine test server'; 'server-port' = '25566'; 'online-mode' = 'true'
  'enable-rcon' = 'true'; 'rcon.port' = "$RconPort"; 'rcon.password' = $secret; 'broadcast-rcon-to-ops' = 'false'
  'level-seed' = 'divine'; 'view-distance' = '6'; 'simulation-distance' = '4'; 'spawn-protection' = '0'
  'max-tick-time' = '-1'; 'sync-chunk-writes' = 'false'; 'allow-flight' = 'true'; 'enable-command-block' = 'true'
}
[IO.File]::WriteAllText((Join-Path $dir 'server.properties'), (($props.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join "`n") + "`n", $utf8)

# ---------------------------------------------------------------- boot
$stdout = Join-Path $dir 'stdout.log'; $stderr = Join-Path $dir 'stderr.log'
Remove-Item -LiteralPath $stdout, $stderr -ErrorAction SilentlyContinue
$argsLine = @("-Xms1G", "-Xmx$Memory", "@libraries/net/minecraftforge/forge/$ForgeVersion/win_args.txt", 'nogui')
$sw = [Diagnostics.Stopwatch]::StartNew()
$proc = Start-Process -FilePath 'java' -ArgumentList $argsLine -WorkingDirectory $dir -RedirectStandardOutput $stdout -RedirectStandardError $stderr -NoNewWindow -PassThru
Set-Content -LiteralPath $pidFile -Value $proc.Id
Write-Host "booting '$Name' (pid $($proc.Id), $modCount jars)..."

$state = 'timeout'
while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
  Start-Sleep -Seconds 3
  if ((Read-Shared $stdout) -match 'Done \((\d+[\.,]\d+)s\)!') { $state = 'done'; break }
  if ($proc.HasExited) { $state = 'exited'; break }
}
$bootSec = [int]$sw.Elapsed.TotalSeconds

$cmdOut = @()
if ($state -eq 'done') {
  foreach ($c in $Commands) {
    try { $cmdOut += "> $c`n" + (Invoke-Rcon $c) } catch { $cmdOut += "> $c`nRCON error: $($_.Exception.Message)" }
  }
  if (-not $KeepRunning) { Stop-TestServer }
} elseif (-not $proc.HasExited) { $proc.Kill() }

# ---------------------------------------------------------------- report
$log = Read-Shared (Join-Path $dir 'logs\latest.log')
if (-not $log) { $log = Read-Shared $stdout }
$lines = $log -split "`r?`n"
$errors = $lines | Where-Object { $_ -match '/(ERROR|FATAL)\]' }
$groups = $errors | ForEach-Object { ($_ -replace '^\[[^\]]*\] ', '' -replace '\d+', '#') } | Group-Object | Sort-Object Count -Descending
$crash = Get-ChildItem -LiteralPath (Join-Path $dir 'crash-reports') -File -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
$debugLog = Read-Shared (Join-Path $dir 'logs\debug.log')
$jarCount = @(Get-ChildItem -LiteralPath (Join-Path $dir 'mods') -Filter *.jar -File -ErrorAction SilentlyContinue).Count
$missing = if ($debugLog -match 'Found (\d+) mod requirements missing \((\d+) mandatory, (\d+) optional\)') { "$($Matches[2]) mandatory / $($Matches[3]) optional missing" } else { 'n/a' }
$doneTime = if ($log -match 'Done \((\d+[\.,]\d+)s\)!') { $Matches[1] + 's (server-reported)' } else { '-' }

$report = New-Object Collections.Generic.List[string]
$report.Add("RESULT: $(if ($state -eq 'done' -and -not $crash) { 'PASS' } else { 'FAIL' }) ($state)")
$report.Add("server: $Name | jars in mods/: $jarCount | dependencies: $missing | wall time to Done: ${bootSec}s | Done: $doneTime")
$report.Add("ERROR/FATAL lines: $($errors.Count) | WARN lines: $(($lines | Where-Object { $_ -match '/WARN\]' }).Count)")
if ($crash) { $report.Add("crash report: $($crash.FullName)") }
if ($groups) { $report.Add('top error patterns:'); $groups | Select-Object -First 15 | ForEach-Object { $report.Add(('  {0,4}x {1}' -f $_.Count, ($_.Name.Substring(0, [Math]::Min(180, $_.Name.Length))))) } }
if ($cmdOut) { $report.Add('commands:'); $cmdOut | ForEach-Object { $report.Add($_) } }
if ($KeepRunning -and $state -eq 'done') { $report.Add("still running (pid $($proc.Id)); use -Rcon '<cmd>' or -Stop") }

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
[IO.File]::WriteAllText((Join-Path $dir "reports\$stamp.txt"), ($report -join "`n") + "`n`n---- full log ----`n" + $log, $utf8)
$report | ForEach-Object { Write-Output $_ }
Write-Output "full report: $(Join-Path $dir "reports\$stamp.txt")"
if ($state -eq 'done' -and -not $crash) { exit 0 } else { exit 1 }
