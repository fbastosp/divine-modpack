<#
.SYNOPSIS
  Balance toolkit, one command: stats dump on the headless server, then the balance reports.
.DESCRIPTION
  1. Server mod set. -Instance: tools\Sides.java decides which jars are client-only and leaves them out.
     -Pack: packwiz's side markings decide (server sync).
  2. Boot on the test server with the instance's configs (config\, defaultconfigs\, kubejs\ and its world's
     serverconfig\) plus the dev-only tools mod with its probe (mods-src\divine_tools), then /divineprobe dump.
     The boot test is the final judge of sides: a mod that crashes the server by loading client classes is
     dropped and the boot retried; a dependency that was dropped wrongly is put back. If a mod crashes the
     server during the dump, the entity it was handling is skipped and the dump resumes where it stopped.
  3. tools\Balance.java turns the raw dump (.cache\balance\<Name>\raw\, never committed) into the reports in
     analysis\balance\<Name>\: mob and gear stats, boss loot and what it crafts into, and the difficulty
     curve for a stage file.
.EXAMPLE
  tools\balance.ps1 -Instance "..\Eyes of Divine (Copy)" -Name eyes-of-divine -Stages analysis\balance\eyes-of-divine\stages.yaml
  tools\balance.ps1 -Name divine                                     # our pack (pack\)
  tools\balance.ps1 -Name eyes-of-divine -AnalyzeOnly -Stages ...    # re-run only the reports
#>
param(
  [Parameter(Mandatory)][string]$Name,
  [string]$Instance,
  [string]$Pack,
  [string]$Stages,
  [switch]$AnalyzeOnly,
  [switch]$Resume,                # keep the probe's finished outputs: delete one (e.g. recipes.json) to redo just that phase
  [switch]$NoKills,
  [string[]]$KillExtra = @(),
  [string[]]$Skip = @(),          # entity ids never to spawn (known to crash or hang the server)
  [int]$MaxRestarts = 8,
  [int]$DumpTimeoutMin = 90,
  [int]$HangSec = 180,
  [string]$Memory = '6G'
)
$ErrorActionPreference = 'Stop'
$ws      = Split-Path -Parent $PSScriptRoot
$work    = Join-Path $ws ".cache\balance\$Name"
$raw     = Join-Path $work 'raw'
$outDir  = Join-Path $ws "analysis\balance\$Name"
$server  = 'balance'
$srvDir  = Join-Path $ws ".cache\servers\$server"
$probeDir = Join-Path $srvDir 'divine_probe'
$utf8    = New-Object Text.UTF8Encoding($false)
New-Item -ItemType Directory -Force -Path $work, $outDir | Out-Null

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Read-Shared([string]$path) {
  # the probe replaces its files atomically; a read can race the swap, so a failed open just means "try later"
  if (-not (Test-Path -LiteralPath $path)) { return '' }
  try { $fs = [IO.File]::Open($path, 'Open', 'Read', 'ReadWrite') } catch { return '' }
  try { (New-Object IO.StreamReader($fs)).ReadToEnd() } finally { $fs.Close() }
}
function Get-Status {
  $t = Read-Shared (Join-Path $probeDir 'status.json')
  if (-not $t) { return $null }
  try { return ($t | ConvertFrom-Json) } catch { return $null }
}
function Test-ServerUp {
  $pidFile = Join-Path $srvDir 'server.pid'
  if (-not (Test-Path -LiteralPath $pidFile)) { return $false }
  $p = Get-Process -Id ([int](Get-Content -LiteralPath $pidFile)) -ErrorAction SilentlyContinue
  return [bool]($p -and $p.ProcessName -like 'java*')
}

if (-not $AnalyzeOnly) {
  # ---------------------------------------------------------------- 1. build the probe
  Write-Output '== build the probe (mods-src\divine_tools)'
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') divine_tools }
  if ($r.Code -ne 0) { throw "probe build failed:`n$($r.Out)" }
  $probeJar = ($r.Out -split "`n" | Where-Object { $_ -match 'divine_tools-.*\.jar$' } | Select-Object -Last 1).Trim()

  # ---------------------------------------------------------------- 2. server mod set
  $exclude = [ordered]@{}   # jar -> reason (client-only)
  $sides = @()
  if ($Instance) {
    $inst = (Resolve-Path -LiteralPath $Instance).Path
    Write-Output "== sides: which mods are client-only ($inst\mods)"
    $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') (Join-Path $work 'sides') }
    if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
    ($r.Out -split "`n") | ForEach-Object { "   $_" }
    # no @(...) here: PowerShell 5.1 would wrap the parsed array in another array
    $sides = Get-Content -LiteralPath (Join-Path $work 'sides\sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($s in $sides) { if ($s.side -eq 'client') { $exclude[$s.file] = $s.reason } }
  }

  # ---------------------------------------------------------------- 3. boot + dump, with crash recovery
  $skip = New-Object Collections.Generic.List[string]
  $skipReasons = [ordered]@{}
  foreach ($s in $Skip) { $skip.Add($s); $skipReasons[$s] = 'skipped on request (-Skip)' }
  $bootFixes = New-Object Collections.Generic.List[string]
  if ((Test-Path -LiteralPath $probeDir) -and -not $Resume) { Remove-Item -LiteralPath $probeDir -Recurse -Force }
  if ($Resume) { Remove-Item -LiteralPath (Join-Path $probeDir 'status.json') -ErrorAction SilentlyContinue }
  $attempt = 0; $finished = $false
  while (-not $finished) {
    $attempt++
    if ($attempt -gt $MaxRestarts) { throw "gave up after $MaxRestarts attempts; see $srvDir\logs\latest.log" }
    New-Item -ItemType Directory -Force -Path $probeDir | Out-Null
    $opts = @("lootRolls=100", "bossLootRolls=400", "kills=$(if ($NoKills) { 'false' } else { 'true' })", "killMinHealth=100",
              "killWindowTicks=400", "killBatch=8", "arenaTicks=$(if ($NoKills) { 0 } else { 300 })", "spawnType=COMMAND", "resume=true",
              "killExtra=$($KillExtra -join ',')", "skip=$($skip -join ',')")
    [IO.File]::WriteAllText((Join-Path $probeDir 'options.properties'), ($opts -join "`n") + "`n", $utf8)

    $srvArgs = @{ Name = $server; ExtraMods = @($probeJar); KeepRunning = $true; Commands = @('divineprobe dump'); Memory = $Memory }
    if ($Instance) {
      # the instance folder is only read: server.ps1 copies the jars it keeps
      $srvArgs.ModsFrom = Join-Path $inst 'mods'; $srvArgs.ExcludeJars = @($exclude.Keys); $srvArgs.ConfigFrom = $inst
    } else {
      $srvArgs.Pack = $(if ($Pack) { $Pack } else { Join-Path $ws 'pack' })
    }
    Write-Output "== boot attempt $attempt ($($exclude.Count) client-only jars left out$(if ($skip.Count) { "; skipping $($skip -join ', ')" }))"
    $r = Invoke-Native { & (Join-Path $PSScriptRoot 'server.ps1') @srvArgs }
    ($r.Out -split "`n") | Select-Object -First 3 | ForEach-Object { "   $_" }

    if ($r.Code -ne 0) {
      # boot failed: a client-only mod that loads client classes, or a dependency we dropped
      $log = (Read-Shared (Join-Path $srvDir 'logs\latest.log')) + "`n" + (Read-Shared (Join-Path $srvDir 'logs\debug.log'))
      $crash = Get-ChildItem -LiteralPath (Join-Path $srvDir 'crash-reports') -File -ErrorAction SilentlyContinue | Sort-Object LastWriteTime -Descending | Select-Object -First 1
      if ($crash) { $log += "`n" + (Get-Content -LiteralPath $crash.FullName -Raw) }
      $fixed = $false
      foreach ($m in [regex]::Matches($log, "Mod ID: '([^']+)', Requested by: '([^']+)'")) {
        $need = $m.Groups[1].Value
        $jar = ($sides | Where-Object { $_.modIds -contains $need } | Select-Object -First 1)
        if ($jar -and $exclude.Contains($jar.file)) { $exclude.Remove($jar.file); $bootFixes.Add("$($jar.file): put back, required by $($m.Groups[2].Value)"); $fixed = $true }
      }
      if (-not $fixed -and $log -match 'for invalid dist DEDICATED_SERVER') {
        $idx = $log.IndexOf('for invalid dist DEDICATED_SERVER')
        $tail = $log.Substring($idx, [Math]::Min(20000, $log.Length - $idx))
        $culprit = $null
        foreach ($m in [regex]::Matches($tail, 'TRANSFORMER/([a-z0-9_\-]+)@')) {
          if ($m.Groups[1].Value -notin @('minecraft', 'forge', 'divine_tools')) { $culprit = $m.Groups[1].Value; break }
        }
        if (-not $culprit -and $tail -match '\(([a-z0-9_]+)\) has failed to load correctly') { $culprit = $Matches[1] }
        $jar = if ($culprit) { $sides | Where-Object { $_.modIds -contains $culprit } | Select-Object -First 1 }
        if ($jar -and -not $exclude.Contains($jar.file)) {
          $cls = if ($log -match 'Attempted to load class (\S+) for invalid dist') { $Matches[1] } else { 'a client class' }
          $exclude[$jar.file] = "crashed the server at boot: loads $cls"; $bootFixes.Add("$($jar.file): left out, boot crash loading $cls"); $fixed = $true
        }
      }
      if (-not $fixed) { throw "server boot failed and no known fix applies; see $srvDir\logs\latest.log`n$($r.Out)" }
      continue
    }

    # booted: follow the dump
    $deadline = (Get-Date).AddMinutes($DumpTimeoutMin); $lastPhase = ''; $lastStatus = ''; $lastChange = Get-Date
    while ($true) {
      Start-Sleep -Seconds 5
      $statusText = Read-Shared (Join-Path $probeDir 'status.json')
      if ($statusText -and $statusText -ne $lastStatus) { $lastStatus = $statusText; $lastChange = Get-Date }
      $st = Get-Status
      if ($st -and $st.phase -ne $lastPhase) { Write-Output ("   dump: {0} ({1}s)" -f $st.phase, $st.elapsedSec); $lastPhase = $st.phase }
      if ((Test-ServerUp) -and ((Get-Date) - $lastChange).TotalSeconds -gt $HangSec) {
        # hung (a mod looping on the server thread): a thread dump names the mod; skip its bosses and resume
        $serverPid = [int](Get-Content -LiteralPath (Join-Path $srvDir 'server.pid'))
        $dump = (& jstack $serverPid 2>$null) -join "`n"
        [IO.File]::WriteAllText((Join-Path $work "hang-$attempt.txt"), $dump, $utf8)
        $block = if ($dump -match '(?s)"Server thread".*?(?:\r?\n\r?\n|$)') { $Matches[0] } else { '' }
        $culprit = [regex]::Matches($block, '\(([a-z0-9_.\-]+)@[^/)]*/') | ForEach-Object { $_.Groups[1].Value } |
          Where-Object { $_ -notin @('minecraft', 'forge', 'java.base', 'divine_tools', 'eventbus', 'fmlcore', 'javafmllanguage') } | Select-Object -First 1
        $batch = @($(if ($st) { $st.batch } else { @() }) | Where-Object { $_ })
        $hit = @($batch | Where-Object { $culprit -and (($_ -replace '^datapack:', '') -like "${culprit}:*") })
        if ($hit.Count -eq 0) { $hit = $batch } # culprit unknown: skip the whole batch
        if ($hit.Count -eq 0 -and $st -and $st.phase -eq 'ENTITIES' -and $st.current) { $hit = @($st.current) }
        foreach ($h in $hit) { $skip.Add($h); $skipReasons[$h] = "hung the server$(if ($culprit) { " (stuck in $culprit code)" })" }
        Write-Output "   server hung for $HangSec s$(if ($culprit) { " in $culprit code" }) - skipping $($hit -join ', ') and resuming (thread dump: hang-$attempt.txt)"
        Stop-Process -Id $serverPid -Force -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath (Join-Path $srvDir 'server.pid') -ErrorAction SilentlyContinue
        if ($hit.Count -eq 0) { throw 'server hung outside the kill test; see the thread dump' }
        break
      }
      if ($st -and $st.done) {
        if ($st.failure) { Write-Output "   dump finished with a failure: $($st.failure)" }
        $finished = $true; break
      }
      if (-not (Test-ServerUp)) {
        $cur = if ($st) { $st.current } else { '' }
        if ($cur -and $st.phase -in @('ENTITIES', 'KILLS')) { $skip.Add($cur); $skipReasons[$cur] = "crashed the server during $($st.phase)"; Write-Output "   server died during $($st.phase) at $cur - skipping it and resuming" }
        else { throw "server died during the dump (phase $($st.phase), at '$cur'); see $srvDir\logs\latest.log" }
        break
      }
      if ((Get-Date) -gt $deadline) { & (Join-Path $PSScriptRoot 'server.ps1') -Name $server -Stop | Out-Null; throw "dump timed out after $DumpTimeoutMin min" }
    }
  }
  & (Join-Path $PSScriptRoot 'server.ps1') -Name $server -Stop | Out-Null

  # ---------------------------------------------------------------- 4. collect the raw dump
  if (Test-Path -LiteralPath $raw) { Remove-Item -LiteralPath $raw -Recurse -Force }
  New-Item -ItemType Directory -Force -Path $raw | Out-Null
  Get-ChildItem -LiteralPath $probeDir -Filter *.json -File | Where-Object { $_.Name -ne 'status.json' } | ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $raw }
  if ($Instance) { Copy-Item -LiteralPath (Join-Path $work 'sides\sides.json') -Destination $raw }
  $runInfo = [ordered]@{
    name = $Name; source = $(if ($Instance) { "instance: $Instance" } else { "pack: $(if ($Pack) { $Pack } else { 'pack' })" }).Replace("$ws\", '') # public: no folder of this PC
    attempts = $attempt; clientOnly = $exclude; bootFixes = $bootFixes; skippedEntities = @($skip | ForEach-Object { "${_}: $($skipReasons[$_])" }); date = (Get-Date -Format 'yyyy-MM-dd HH:mm')
  }
  [IO.File]::WriteAllText((Join-Path $raw 'run.json'), ($runInfo | ConvertTo-Json -Depth 5), $utf8)
  Write-Output "== raw dump: $raw"
}

# ---------------------------------------------------------------- 5. reports
Write-Output "== reports -> $outDir"
$javaArgs = @('-Xmx3g', (Join-Path $PSScriptRoot 'Balance.java'), 'report', $raw, $outDir)
if ($Stages) { $javaArgs += @('--stages', (Resolve-Path -LiteralPath $Stages).Path) }
$r = Invoke-Native { & java @javaArgs }
($r.Out -split "`n") | ForEach-Object { "   $_" }
if ($r.Code -ne 0) { throw 'Balance.java failed' }
