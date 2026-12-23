<#
.SYNOPSIS
  Headless Forge test server: assemble from the base install + the pack, boot, run commands, stop, report.
.DESCRIPTION
  Builds .cache\servers\<Name>\ from the Forge base install and syncs it from a packwiz pack with
  packwiz-installer (server-side files only; incremental, so only changed mods are downloaded). Then it boots
  the server without a window, waits for "Done", optionally runs console commands over RCON, stops it, and
  prints a short report (pass/fail, boot time, error summary). The full report is saved under <server>\reports\.
  Exit code 0 = booted cleanly, 1 = failed.
.EXAMPLE
  tools\server.ps1                                     # boot test of pack\ (fresh world), then stop
  tools\server.ps1 -Pack .cache\eval\batch1\pack       # boot test of another pack (mod intake)
  tools\server.ps1 -ModsFrom <dir>                     # raw jars instead of a pack (no configs)
  tools\server.ps1 -ModsFrom <dir> -ExcludeJars a.jar,b.jar # ...minus some of them (e.g. client-only)
                                                       #    (Structurify and Sparse Structures are left out of raw jars
                                                       #    by default, T-20; -KeepStructureTuning keeps them)
  tools\server.ps1 -ModsFrom <dir> -ConfigFrom <instance>   # ...plus that instance's config, defaultconfigs, kubejs
                                                       #    and its newest world's serverconfig (as defaultconfigs)
  tools\server.ps1 -ExtraMods .cache\mods-build\divine_tools-1.1.0.jar   # dev-only jars on top of the set
  tools\server.ps1 -ExtraConfig my\divine_worldgen.json  # test config files into config\, in place before the world generates
                                                       #    (a mod's per-world NAME-server.toml into defaultconfigs\)
  tools\server.ps1 -Datapacks tests\finders\divinefinders  # test datapacks in the world before its first start (their
                                                       #    structures and other world-generation entries exist from then)
  tools\server.ps1 -Commands 'forge tps','locate structure minecraft:village_plains'
  tools\server.ps1 -KeepRunning                        # leave it up; then use -Rcon / -Stop
  tools\server.ps1 -Rcon 'list'                        # command against the running server
  tools\server.ps1 -Stop
#>
param(
  [string]$Name = 'test',
  [string]$Pack,
  [string]$ModsFrom,
  [string[]]$ExcludeJars = @(),
  [switch]$KeepStructureTuning,   # keep an instance's Structurify and Sparse Structures (left out by default: T-20)
  [string]$ConfigFrom,
  [string[]]$ExtraMods = @(),
  [string[]]$ExtraConfig = @(),
  [string[]]$Datapacks = @(),     # test datapack folders, in the world's datapacks\ before the server starts
  [string[]]$Commands = @(),
  [switch]$KeepWorld,
  [string]$Seed = 'divine',   # the world's seed (a new world only): a playtest's own seed, to look at the same land
  [switch]$KeepRunning,
  [string]$Rcon,
  [int]$RconTimeoutSec = 120,   # how long -Rcon waits for an answer (long test commands)
  [switch]$Stop,
  [int]$TimeoutSec = 900,
  [string]$Memory = '6G',
  [string[]]$JvmArgs = @(),      # extra Java options for this boot (Mixin's debugging switches: -Dmixin.debug.export=true ...)
  [switch]$NoHookCheck,          # boot without -Dmixin.debug.countInjections=true (D-053: on by default, see below)
  [ValidateSet('peaceful', 'easy', 'normal', 'hard')][string]$Difficulty = 'normal'
)
$ErrorActionPreference = 'Stop'
# The PC is kept awake while this runs, and while the PowerShell that started it goes on (a chain of runs): a sleep froze
# a run for ten hours on 2026-12-14 (T-35). ES_CONTINUOUS | ES_SYSTEM_REQUIRED; the screen may still turn off.
try { Add-Type -Namespace DivineTools -Name Power -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint esFlags);' -ErrorAction Stop } catch { }
try { [void][DivineTools.Power]::SetThreadExecutionState([uint32]2147483649) } catch { }
$ForgeVersion = '1.20.1-47.4.28'
$ws   = Split-Path -Parent $PSScriptRoot
$tc   = Join-Path $ws '.cache\toolchain'
$base = Join-Path $ws ".cache\servers\base-forge-$ForgeVersion"
$dir  = Join-Path $ws ".cache\servers\$Name"
$pidFile  = Join-Path $dir 'server.pid'
$rconFile = Join-Path $dir 'rcon.secret'
$RconPort = 25576
$utf8 = New-Object Text.UTF8Encoding($false)

# ---------------------------------------------------------------- RCON client
function Invoke-Rcon([string]$Command) {
  $password = (Get-Content -LiteralPath $rconFile -Raw).Trim()
  $client = New-Object Net.Sockets.TcpClient('127.0.0.1', $RconPort)
  try {
    $stream = $client.GetStream()
    $stream.ReadTimeout = $RconTimeoutSec * 1000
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
    # The whole answer: the server cuts one longer than 4096 bytes into several packets (T-46). Once the first is in,
    # a request of a kind the server doesn't know is sent, and every packet before the answer to that one belongs to
    # the command. (Only then: the server takes one request per read, and two arriving together end the connection.)
    $p = & $recv
    $all = New-Object Text.StringBuilder; [void]$all.Append($p.Body)
    try {
      & $send 3 100 ''
      while ($true) { $p = & $recv; if ($p.Id -ne 2) { break }; [void]$all.Append($p.Body) }
    } catch { }   # the server went away once it had answered (a "stop"): what came is the answer
    $all.ToString()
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

function Remove-Dirs([string[]]$names) {
  foreach ($d in $names) {
    $p = Join-Path $dir $d
    if (Test-Path -LiteralPath $p) { Remove-Item -LiteralPath $p -Recurse -Force }
  }
}

# ---------------------------------------------------------------- ad-hoc actions
if ($Stop) { Stop-TestServer; Write-Host "stopped $Name"; exit 0 }
if ($Rcon) {
  if (-not (Get-ServerProcess)) { throw "server '$Name' is not running" }
  Invoke-Rcon $Rcon; exit 0
}

# ---------------------------------------------------------------- assemble
& (Join-Path $PSScriptRoot 'run-warnings.ps1') -Memory $Memory   # what could spoil or stop the run; it goes on (D-087)
if (-not (Test-Path -LiteralPath (Join-Path $base 'libraries'))) { throw "Forge base missing - run tools\setup.ps1" }
Stop-TestServer
if (-not (Test-Path -LiteralPath (Join-Path $dir 'libraries'))) {
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  & robocopy $base $dir /E /NFL /NDL /NJH /NJS /NP | Out-Null
}
Remove-Dirs @('crash-reports')
if (-not $KeepWorld) { Remove-Dirs @('world') }
New-Item -ItemType Directory -Force -Path (Join-Path $dir 'reports') | Out-Null

if ($ModsFrom) {
  # explicit jar set, no pack sync: mirror exactly that folder's jars (incremental, so mod caches such as
  # Sinytra Connector's mods\.connector survive), and start configs from a clean slate
  Remove-Dirs @('config', 'kubejs', 'defaultconfigs')
  Remove-Item -LiteralPath (Join-Path $dir 'packwiz.json') -ErrorAction SilentlyContinue
  $modsDir = Join-Path $dir 'mods'
  New-Item -ItemType Directory -Force -Path $modsDir | Out-Null
  $want = @{}
  $tuning = @()
  foreach ($j in Get-ChildItem -LiteralPath (Resolve-Path -LiteralPath $ModsFrom).Path -Filter *.jar -File) {
    if ($ExcludeJars -contains $j.Name) { continue }   # e.g. client-only jars (tools\balance.ps1)
    # mods that spread structures out leave too few in the land a test surveys to judge them (T-20, the owner 2026-12-08)
    if (-not $KeepStructureTuning -and $j.Name -match '^(structurify|sparse[-_ ]?structures)') { $tuning += $j.Name; continue }
    $want[$j.Name] = $j
  }
  foreach ($have in Get-ChildItem -LiteralPath $modsDir -Filter *.jar -File) {
    $src = $want[$have.Name]
    if (-not $src -or $src.Length -ne $have.Length) { Remove-Item -LiteralPath $have.FullName }
  }
  foreach ($j in $want.Values) {
    $dst = Join-Path $modsDir $j.Name
    if (-not (Test-Path -LiteralPath $dst)) { Copy-Item -LiteralPath $j.FullName -Destination $dst }
  }
  $source = "jars from $ModsFrom"
  if ($tuning.Count) { $source += " (structure spacing left out, T-20: $($tuning -join ', '))" }
  Set-Content -LiteralPath (Join-Path $dir 'source.txt') -Value "jars:$ModsFrom"
} else {
  # sync from a packwiz pack: server-side files only, incremental while the source stays the same
  if (-not $Pack) { $Pack = Join-Path $ws 'pack' }
  $packToml = Join-Path (Resolve-Path -LiteralPath $Pack).Path 'pack.toml'
  if (-not (Test-Path -LiteralPath $packToml)) { throw "no pack.toml in $Pack" }
  $marker = Join-Path $dir 'source.txt'
  $prev = if (Test-Path -LiteralPath $marker) { (Get-Content -LiteralPath $marker -Raw).Trim() } else { '' }
  if ($prev -ne "pack:$packToml") {
    # different source than last run: start clean so nothing stale survives
    Remove-Dirs @('mods', 'config', 'kubejs', 'defaultconfigs')
    Remove-Item -LiteralPath (Join-Path $dir 'packwiz.json') -ErrorAction SilentlyContinue
  }
  $out = Join-Path $dir 'packwiz-install.out.log'; $err = Join-Path $dir 'packwiz-install.err.log'
  $piArgs = @('-jar', "`"$(Join-Path $tc 'packwiz-installer-bootstrap.jar')`"", '--bootstrap-no-update',
              '--bootstrap-main-jar', "`"$(Join-Path $tc 'packwiz-installer.jar')`"", '-g', '-s', 'server', ([Uri]$packToml).AbsoluteUri)
  $pi = Start-Process -FilePath 'java' -ArgumentList $piArgs -WorkingDirectory $dir -RedirectStandardOutput $out -RedirectStandardError $err -NoNewWindow -Wait -PassThru
  if ($pi.ExitCode -ne 0) { throw "packwiz-installer failed (exit $($pi.ExitCode)) - see $out" }
  # drop any jar the installer does not own (stray files would make the test untrustworthy)
  $owned = @()
  $manifestFile = Join-Path $dir 'packwiz.json'
  if (Test-Path -LiteralPath $manifestFile) {
    $manifest = Get-Content -LiteralPath $manifestFile -Raw | ConvertFrom-Json
    $owned = @($manifest.cachedFiles.PSObject.Properties | ForEach-Object { $_.Value.cachedLocation -replace '/', '\' })
  }
  New-Item -ItemType Directory -Force -Path (Join-Path $dir 'mods') | Out-Null
  foreach ($jar in Get-ChildItem -LiteralPath (Join-Path $dir 'mods') -Filter *.jar -File) {
    if ($owned -notcontains "mods\$($jar.Name)") { Remove-Item -LiteralPath $jar.FullName; Write-Host "removed stray jar: $($jar.Name)" }
  }
  Set-Content -LiteralPath $marker -Value "pack:$packToml"
  $source = "pack $Pack"
}

if ($ConfigFrom) {
  # configs from an instance folder: config\, defaultconfigs\, the server half of kubejs\, and the newest
  # world's serverconfig\ (copied into defaultconfigs\ so Forge applies it to the fresh test world)
  $inst = (Resolve-Path -LiteralPath $ConfigFrom).Path
  foreach ($d in 'config', 'defaultconfigs') {
    if (Test-Path -LiteralPath (Join-Path $inst $d)) { & robocopy (Join-Path $inst $d) (Join-Path $dir $d) /E /NFL /NDL /NJH /NJS /NP | Out-Null }
  }
  foreach ($d in 'server_scripts', 'startup_scripts', 'data', 'config') {
    if (Test-Path -LiteralPath (Join-Path $inst "kubejs\$d")) { & robocopy (Join-Path $inst "kubejs\$d") (Join-Path $dir "kubejs\$d") /E /NFL /NDL /NJH /NJS /NP | Out-Null }
  }
  $world = Get-ChildItem -LiteralPath (Join-Path $inst 'saves') -Directory -ErrorAction SilentlyContinue |
    Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'serverconfig') } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
  if ($world) {
    New-Item -ItemType Directory -Force -Path (Join-Path $dir 'defaultconfigs') | Out-Null
    foreach ($f in Get-ChildItem -LiteralPath (Join-Path $world.FullName 'serverconfig') -Filter *.toml -File) {
      $dst = Join-Path $dir "defaultconfigs\$($f.Name)"
      if (-not (Test-Path -LiteralPath $dst)) { Copy-Item -LiteralPath $f.FullName -Destination $dst }
    }
  }
  $source += " + configs from $ConfigFrom$(if ($world) { " (serverconfig of world '$($world.Name)')" })"
}

foreach ($x in $ExtraMods) {
  # dev-only jars (e.g. the balance probe): added after the sync, never part of the pack. A jar of the same mod with
  # another version, left by an earlier run, goes first: two versions of one mod stop the boot.
  $leaf = Split-Path -Leaf $x
  if ($leaf -match '^(.+)-\d[^-]*\.jar$') {
    Get-ChildItem -LiteralPath (Join-Path $dir 'mods') -Filter "$($Matches[1])-*.jar" -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -ne $leaf } | Remove-Item -Force
  }
  Copy-Item -LiteralPath (Resolve-Path -LiteralPath $x).Path -Destination (Join-Path $dir 'mods') -Force
  $source += " + $(Split-Path -Leaf $x)"
}
foreach ($x in $ExtraConfig) {
  # test config files placed in config\ after the sync, so they exist before the world first generates; a mod's
  # per-world settings (NAME-server.toml, Forge's server config) go to defaultconfigs\, which Forge copies into a new
  # world's serverconfig\ (a kept world keeps its own)
  $sub = if ((Split-Path -Leaf $x) -like '*-server.toml') { 'defaultconfigs' } else { 'config' }
  New-Item -ItemType Directory -Force -Path (Join-Path $dir $sub) | Out-Null
  Copy-Item -LiteralPath (Resolve-Path -LiteralPath $x).Path -Destination (Join-Path $dir $sub) -Force
  $source += " + $sub\$(Split-Path -Leaf $x)"
}
foreach ($x in $Datapacks) {
  # test datapacks placed in the world's datapacks\ before the server starts: a new world has them from its first
  # start, structures and other world-generation entries included (a /reload adds loot tables and tags, never those);
  # a kept world gets them at this start (the game takes a new datapack in by itself)
  $from = (Resolve-Path -LiteralPath $x).Path
  $packs = Join-Path $dir 'world\datapacks'
  $to = Join-Path $packs (Split-Path -Leaf $from)
  New-Item -ItemType Directory -Force -Path $packs | Out-Null
  if (Test-Path -LiteralPath $to) { Remove-Item -LiteralPath $to -Recurse -Force }
  Copy-Item -LiteralPath $from -Destination $to -Recurse -Force
  $source += " + datapack $(Split-Path -Leaf $from)"
}

[IO.File]::WriteAllText((Join-Path $dir 'eula.txt'), "# Minecraft EULA accepted by the owner on 2026-11-28 (docs/decisions.md D-007)`neula=true`n", $utf8)
$secret = -join ((48..57) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
[IO.File]::WriteAllText($rconFile, $secret, $utf8)
$props = [ordered]@{
  'motd' = 'Divine test server'; 'server-port' = '25566'; 'online-mode' = 'true'
  'enable-rcon' = 'true'; 'rcon.port' = "$RconPort"; 'rcon.password' = $secret; 'broadcast-rcon-to-ops' = 'false'
  'level-seed' = $Seed; 'difficulty' = $Difficulty; 'view-distance' = '6'; 'simulation-distance' = '4'; 'spawn-protection' = '0'
  'max-tick-time' = '-1'; 'sync-chunk-writes' = 'false'; 'allow-flight' = 'true'; 'enable-command-block' = 'true'
}
[IO.File]::WriteAllText((Join-Path $dir 'server.properties'), (($props.GetEnumerator() | ForEach-Object { "$($_.Key)=$($_.Value)" }) -join "`n") + "`n", $utf8)

# ---------------------------------------------------------------- boot
# Every test server uses the same two ports. One left running (a hung one, say) keeps them, and a new server then
# boots without its remote console: it never hears "stop" and looks hung itself (2026-12-07).
$holders = @(Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue | Where-Object { $_.LocalPort -in 25566, $RconPort } | Select-Object -ExpandProperty OwningProcess -Unique)
if ($holders.Count) { throw "ports 25566/$RconPort are taken by process $($holders -join ', ') (another test server still running?): stop it first" }
$stdout = Join-Path $dir 'stdout.log'; $stderr = Join-Path $dir 'stderr.log'
Remove-Item -LiteralPath $stdout, $stderr -ErrorAction SilentlyContinue
$jarsBefore = @(Get-ChildItem -LiteralPath (Join-Path $dir 'mods') -Filter *.jar -File -ErrorAction SilentlyContinue).Count
# Every hook proves it is in place (D-053, C-19): with Mixin's injection count on, a hook that expected to apply and
# didn't stops the game here, in our test, where a player's game would carry on without it. The count is Mixin's own
# and concerns every mod's hooks: a pack can hold a mod with a hook of its own that fails it (the old instance's
# ModernFix has one). When the boot stops on such a hook (never on one of ours: those fail the boot), it is said,
# remembered for this set of jars (.cache\hookcheck-off\) and the server boots again without the count.
$otherJars = @(Get-ChildItem -LiteralPath (Join-Path $dir 'mods') -Filter *.jar -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -notlike 'divine_*' } | Sort-Object Name | ForEach-Object { $_.Name })
$sha = [Security.Cryptography.SHA1]::Create()
$setKey = ([BitConverter]::ToString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($otherJars -join '|'))) -replace '-', '').Substring(0, 16).ToLower()
$offFile = Join-Path $ws ".cache\hookcheck-off\$setKey.txt"
$useCheck = -not $NoHookCheck
$hookNote = if ($NoHookCheck) { 'off (-NoHookCheck)' } else { 'on' }
if ($useCheck -and (Test-Path -LiteralPath $offFile)) {
  $useCheck = $false
  $hookNote = "off: another mod's hook fails Mixin's count in this set of jars ($((Get-Content -LiteralPath $offFile -TotalCount 1)))"
}
while ($true) {
  $hookCheck = if ($useCheck) { @('-Dmixin.debug.countInjections=true') } else { @() }
  $argsLine = @("-Xms1G", "-Xmx$Memory") + $hookCheck + $JvmArgs + @("@libraries/net/minecraftforge/forge/$ForgeVersion/win_args.txt", 'nogui')
  $sw = [Diagnostics.Stopwatch]::StartNew()
  $proc = Start-Process -FilePath 'java' -ArgumentList $argsLine -WorkingDirectory $dir -RedirectStandardOutput $stdout -RedirectStandardError $stderr -NoNewWindow -PassThru
  Set-Content -LiteralPath $pidFile -Value $proc.Id
  Write-Host "booting '$Name' (pid $($proc.Id); $source; $jarsBefore jars; hook check $hookNote)..."

  $state = 'timeout'
  while ($sw.Elapsed.TotalSeconds -lt $TimeoutSec) {
    Start-Sleep -Seconds 3
    if ((Read-Shared $stdout) -match 'Done \((\d+[\.,]\d+)s\)!') { $state = 'done'; break }
    if ($proc.HasExited) { $state = 'exited'; break }
  }
  if ($state -eq 'exited' -and $useCheck) {
    $failed = [regex]::Match((Read-Shared (Join-Path $dir 'logs\latest.log')) + (Read-Shared $stdout), 'Mixin apply (?:for mod \S+ )?failed (\S+?\.json):(\S+)[^\r\n]*Injection validation failed')
    if ($failed.Success -and $failed.Groups[1].Value -notlike 'divine*') {
      $hook = "$($failed.Groups[1].Value):$($failed.Groups[2].Value)"
      New-Item -ItemType Directory -Force -Path (Split-Path -Parent $offFile) | Out-Null
      [IO.File]::WriteAllText($offFile, "$hook`n$($otherJars -join "`n")`n", $utf8)
      Write-Host "the hook check stopped the boot on another mod's hook ($hook): booting again without it"
      $useCheck = $false
      $hookNote = "off: another mod's hook fails Mixin's count in this set of jars ($hook)"
      Remove-Item -LiteralPath $stdout, $stderr -ErrorAction SilentlyContinue
      continue
    }
  }
  break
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
$missing = if ($debugLog -match 'Found (\d+) mod requirements missing \((\d+) mandatory, (\d+) optional\)') { "$($Matches[2]) mandatory / $($Matches[3]) optional missing" } else { 'n/a' }
$doneTime = if ($log -match 'Done \((\d+[\.,]\d+)s\)!') { $Matches[1] + 's (server-reported)' } else { '-' }

$report = New-Object Collections.Generic.List[string]
$report.Add("RESULT: $(if ($state -eq 'done' -and -not $crash) { 'PASS' } else { 'FAIL' }) ($state)")
$report.Add("server: $Name | source: $source | jars in mods/: $jarsBefore | dependencies: $missing | wall time to Done: ${bootSec}s | Done: $doneTime")
$report.Add("ERROR/FATAL lines: $($errors.Count) | WARN lines: $(($lines | Where-Object { $_ -match '/WARN\]' }).Count) | hook check: $hookNote")
if ($crash) { $report.Add("crash report: $($crash.FullName)") }
if ($groups) { $report.Add('top error patterns:'); $groups | Select-Object -First 15 | ForEach-Object { $report.Add(('  {0,4}x {1}' -f $_.Count, ($_.Name.Substring(0, [Math]::Min(180, $_.Name.Length))))) } }
if ($cmdOut) { $report.Add('commands:'); $cmdOut | ForEach-Object { $report.Add($_) } }
if ($KeepRunning -and $state -eq 'done') { $report.Add("still running (pid $($proc.Id)); use -Rcon '<cmd>' or -Stop") }

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
[IO.File]::WriteAllText((Join-Path $dir "reports\$stamp.txt"), ($report -join "`n") + "`n`n---- full log ----`n" + $log, $utf8)
$report | ForEach-Object { Write-Output $_ }
Write-Output "full report: $(Join-Path $dir "reports\$stamp.txt")"
if ($state -eq 'done' -and -not $crash) { exit 0 } else { exit 1 }
