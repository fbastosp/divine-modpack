<#
.SYNOPSIS
  Run the real game client by itself, drive it with a script, and report what it saw (the automated client test).
.DESCRIPTION
  Starts the installed Forge client (the same one the launcher starts) directly with Java, as an offline player
  "DivineTest", in a game folder of its own: .cache\client\<Name>\. It never touches the owner's dev client
  (..\Divine Dev) or the launcher's profiles; from %APPDATA%\.minecraft it only reads (the Forge install, the
  libraries, the assets).

  The dev-only mod divine_tools (its test kit) drives the game from a script (-Script, JSON; format in docs\guides\test-tools.md): it
  makes a new world, runs the steps (commands, waiting, looking at JEI, screenshots, frame timing), writes
  <game folder>\divine_testkit\result.json and closes the game. This tool then prints a summary. A game window
  opens on this PC while it runs.

  Mods: -ModsFrom <dir> (every jar in it) and/or -ExtraMods <jar>...; our own mods are built and added
  (divine_stage, divine_unlocks, divine_worldgen, divine_scaling, divine_patches, divine_tools) unless -NoOwnMods. -ExtraConfig <file>... go to config\
  (a mod's per-world NAME-server.toml to defaultconfigs\, which Forge copies into the new world).
  -Timeout: seconds before the game is killed (default 600). -Keep: don't empty the game folder first (worlds,
  options); -NewWorld with it: remove its saved worlds all the same. Exit code 0 = the script finished and every "expect" in it held.
.EXAMPLE
  tools\client-test.ps1 -Name jei -ModsFrom .cache\client-mods\jei -ExtraConfig .cache\progression\dev\divine_stage.json -Script tests\client\jei-stage.json
#>
param(
  [string]$Name = 'test',
  [string]$ModsFrom,
  [string[]]$ExtraMods = @(),
  [string[]]$ExtraConfig = @(),
  [string]$Script,
  [int]$Timeout = 600,
  [string]$Memory = '4G',
  [switch]$NoOwnMods,
  [switch]$Keep,
  [switch]$NewWorld,             # with -Keep: remove the kept folder's saved worlds first (a test that expects a fresh world)
  [string[]]$JvmArgs = @(),      # extra Java options (Mixin's debugging switches: -Dmixin.debug.export=true ...)
  [switch]$NoHookCheck,          # start without -Dmixin.debug.countInjections=true (D-053: on by default, see below)
  [switch]$LaunchOnly,           # no script: start the game, wait for the title screen, close it (checks the launch itself)
  [switch]$NoClouds              # clouds off in a fresh game folder: screenshots of land seen from high up (the clouds sit at y 192)
)
$ErrorActionPreference = 'Stop'
# The PC is kept awake while this runs, and while the PowerShell that started it goes on (a chain of runs): a sleep froze
# a run for ten hours on 2026-12-14 (T-35). ES_CONTINUOUS | ES_SYSTEM_REQUIRED; the screen may still turn off.
try { Add-Type -Namespace DivineTools -Name Power -MemberDefinition '[DllImport("kernel32.dll")] public static extern uint SetThreadExecutionState(uint esFlags);' -ErrorAction Stop } catch { }
try { [void][DivineTools.Power]::SetThreadExecutionState([uint32]2147483649) } catch { }
$ws = Split-Path -Parent $PSScriptRoot
$mc = Join-Path $env:APPDATA '.minecraft'
$versionId = '1.20.1-forge-47.4.28'
$gameDir = Join-Path $ws ".cache\client\$Name"
$natives = Join-Path $ws '.cache\client\natives'
$utf8 = New-Object Text.UTF8Encoding($false)

function Read-Json([string]$path) { return (Get-Content -LiteralPath $path -Raw -Encoding UTF8 | ConvertFrom-Json) }

# ---------------------------------------------------------------- the launch command, from the launcher's own files
$forge = Read-Json (Join-Path $mc "versions\$versionId\$versionId.json")
$vanilla = Read-Json (Join-Path $mc "versions\$($forge.inheritsFrom)\$($forge.inheritsFrom).json")
if (-not $forge -or -not $vanilla) { throw "the Forge client $versionId isn't installed in the launcher (tools\setup.ps1 installs it)" }

function Test-Rules($rules) {
  if (-not $rules) { return $true }
  $allowed = $false
  foreach ($r in $rules) {
    $match = $true
    if ($r.PSObject.Properties['features']) { $match = $false }               # demo, custom resolution, quick play: none apply
    if ($match -and $r.PSObject.Properties['os']) {
      if ($r.os.PSObject.Properties['name'] -and $r.os.name -ne 'windows') { $match = $false }
      if ($r.os.PSObject.Properties['arch'] -and $r.os.arch -ne 'x86_64' -and $r.os.arch -ne 'x64') { $match = $false }
    }
    if ($match) { $allowed = ($r.action -eq 'allow') }
  }
  return $allowed
}

$libDir = Join-Path $mc 'libraries'
$cp = New-Object Collections.Generic.List[string]
$seen = @{}
foreach ($lib in @($forge.libraries) + @($vanilla.libraries)) {
  if (-not (Test-Rules $lib.rules)) { continue }
  if (-not $lib.downloads -or -not $lib.downloads.artifact) { continue }
  $p = Join-Path $libDir ($lib.downloads.artifact.path -replace '/', '\')
  # the same library in two versions (Forge's and vanilla's): the first one listed wins, as in the launcher
  $key = ($lib.name -split ':')[0..1] -join ':'; if ($lib.name -match ':natives-') { $key = $lib.name }
  if ($seen.ContainsKey($key)) { continue }
  $seen[$key] = $true
  if (-not (Test-Path -LiteralPath $p)) { throw "library missing: $p (start the game once from the launcher to download it)" }
  $cp.Add($p)
}
$cp.Add((Join-Path $mc "versions\$versionId\$versionId.jar"))

$vars = @{
  natives_directory = $natives; launcher_name = 'divine-client-test'; launcher_version = '1'
  classpath = ($cp -join ';'); library_directory = $libDir; classpath_separator = ';'; version_name = $versionId
  auth_player_name = 'DivineTest'; game_directory = $gameDir; assets_root = (Join-Path $mc 'assets')
  assets_index_name = $vanilla.assetIndex.id; auth_uuid = '00000000000040008000000000000001'; auth_access_token = '0'
  clientid = '0'; auth_xuid = '0'; user_type = 'legacy'; version_type = 'release'
}
function Expand-Arg([string]$a) { foreach ($k in $vars.Keys) { $a = $a.Replace('${' + $k + '}', [string]$vars[$k]) }; return $a }
function Get-Args($list) {
  $out = @()
  foreach ($a in $list) {
    if ($a -is [string]) { $out += (Expand-Arg $a) }
    elseif (Test-Rules $a.rules) { foreach ($v in @($a.value)) { $out += (Expand-Arg $v) } }
  }
  return $out
}
# The hook check (D-053) is added to these where the game is started, below.
$jvm = @("-Xmx$Memory", '-Xms1G') + $JvmArgs + (Get-Args $vanilla.arguments.jvm) + (Get-Args $forge.arguments.jvm)
$game = (Get-Args $vanilla.arguments.game) + (Get-Args $forge.arguments.game) + @('--width', '1280', '--height', '720')

# What could spoil or stop the run is said first; it goes on (D-087)
& (Join-Path $PSScriptRoot 'run-warnings.ps1') -Memory $Memory -KeptFolder $(if ($Keep -and -not $NewWorld) { $gameDir })
# ---------------------------------------------------------------- the game folder
if (-not $Keep -and (Test-Path -LiteralPath $gameDir)) { Remove-Item -LiteralPath $gameDir -Recurse -Force }
# A kept folder keeps its world, with the stages an earlier run opened in it: a script that expects them closed fails.
if ($Keep -and $NewWorld -and (Test-Path -LiteralPath (Join-Path $gameDir 'saves'))) { Remove-Item -LiteralPath (Join-Path $gameDir 'saves') -Recurse -Force }
foreach ($d in $gameDir, (Join-Path $gameDir 'mods'), (Join-Path $gameDir 'config'), $natives) { New-Item -ItemType Directory -Force -Path $d | Out-Null }
# a first start without questions, and a game that keeps running when its window isn't in front
$options = Join-Path $gameDir 'options.txt'
if (-not (Test-Path -LiteralPath $options)) {
  [IO.File]::WriteAllLines($options, @('pauseOnLostFocus:false', 'onboardAccessibility:false', 'tutorialStep:none', 'skipMultiplayerWarning:true',
    'narrator:0', 'soundCategory_master:0.0', 'renderDistance:8', 'simulationDistance:8', 'maxFps:120', 'enableVsync:false', 'fullscreen:false',
    'joinedFirstServer:true', 'autoJump:false') + @(if ($NoClouds) { 'renderClouds:"false"' }), $utf8)
}
Get-ChildItem -LiteralPath (Join-Path $gameDir 'mods') -Filter *.jar | Remove-Item -Force
$modJars = @()
if ($ModsFrom) { $modJars += Get-ChildItem -LiteralPath $ModsFrom -Filter *.jar | ForEach-Object { $_.FullName } }
$modJars += $ExtraMods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path }
if (-not $NoOwnMods) {
  foreach ($m in 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches', 'divine_tools') { # divine_stage first: the others compile against it
    $built = & (Join-Path $PSScriptRoot 'build-mod.ps1') $m | Select-Object -Last 1
    if (-not $built -or -not (Test-Path -LiteralPath $built)) { throw "could not build $m" }
    $modJars += $built
  }
}
foreach ($j in $modJars) { Copy-Item -LiteralPath $j -Destination (Join-Path $gameDir 'mods') -Force }
foreach ($c in $ExtraConfig) {
  # as tools\server.ps1: a mod's per-world settings (NAME-server.toml, Forge's server config) go to defaultconfigs\,
  # which Forge copies into the new world's serverconfig\; everything else to config\
  $sub = if ((Split-Path -Leaf $c) -like '*-server.toml') { 'defaultconfigs' } else { 'config' }
  New-Item -ItemType Directory -Force -Path (Join-Path $gameDir $sub) | Out-Null
  Copy-Item -LiteralPath $c -Destination (Join-Path $gameDir $sub) -Force
}
$kit = Join-Path $gameDir 'divine_testkit'
New-Item -ItemType Directory -Force -Path $kit | Out-Null
Remove-Item -LiteralPath (Join-Path $kit 'result.json') -Force -ErrorAction SilentlyContinue
if ($Script) { Copy-Item -LiteralPath $Script -Destination (Join-Path $kit 'script.json') -Force }
elseif ($LaunchOnly) { [IO.File]::WriteAllText((Join-Path $kit 'script.json'), '{"world": false, "steps": [{"wait": 40}]}', $utf8) }
else { throw 'give -Script <file> or -LaunchOnly' }

# ---------------------------------------------------------------- run
$stdout = Join-Path $gameDir 'client-stdout.log'
$argFile = Join-Path $gameDir 'launch-args.txt'   # for looking at afterwards; the game is started with the same list
$result = Join-Path $kit 'result.json'
# Every hook proves it is in place (D-053, C-19): with Mixin's injection count on, a hook that expected to apply and
# didn't stops the game here, in our test, where a player's game would carry on without it. The count is Mixin's own
# and concerns every mod's hooks: a pack can hold a mod with a hook of its own that fails it (the old instance's
# ModernFix has one). When the start stops on such a hook (never on one of ours: those fail the test), it is said,
# remembered for this set of jars (.cache\hookcheck-off\) and the game starts again without the count.
$otherJars = @($modJars | ForEach-Object { Split-Path -Leaf $_ } | Where-Object { $_ -notlike 'divine_*' } | Sort-Object)
$sha = [Security.Cryptography.SHA1]::Create()
$setKey = ([BitConverter]::ToString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes('client|' + ($otherJars -join '|')))) -replace '-', '').Substring(0, 16).ToLower()
$offFile = Join-Path $ws ".cache\hookcheck-off\$setKey.txt"
$useCheck = -not $NoHookCheck
$hookNote = if ($NoHookCheck) { 'off (-NoHookCheck)' } else { 'on' }
if ($useCheck -and (Test-Path -LiteralPath $offFile)) {
  $useCheck = $false
  $hookNote = "off: another mod's hook fails Mixin's count in this set of jars ($((Get-Content -LiteralPath $offFile -TotalCount 1)))"
}
while ($true) {
  $hookCheck = if ($useCheck) { @('-Dmixin.debug.countInjections=true') } else { @() }
  $launch = @($hookCheck) + $jvm + @($forge.mainClass) + $game   # @(): an if that gives one string gives a string, not a list
  [IO.File]::WriteAllLines($argFile, $launch, $utf8)
  $quoted = $launch | ForEach-Object { if ($_ -match '[\s"]') { '"' + ($_ -replace '"', '\"') + '"' } else { $_ } }
  $psi = New-Object Diagnostics.ProcessStartInfo
  $psi.FileName = 'java'
  $psi.Arguments = $quoted -join ' '
  $psi.WorkingDirectory = $gameDir
  $psi.UseShellExecute = $false
  $psi.RedirectStandardOutput = $true
  $psi.RedirectStandardError = $true
  $started = Get-Date
  $p = New-Object Diagnostics.Process
  $p.StartInfo = $psi
  $sb = New-Object Text.StringBuilder
  $handler = { if ($EventArgs.Data) { [void]$Event.MessageData.AppendLine($EventArgs.Data) } }
  $e1 = Register-ObjectEvent -InputObject $p -EventName OutputDataReceived -Action $handler -MessageData $sb
  $e2 = Register-ObjectEvent -InputObject $p -EventName ErrorDataReceived -Action $handler -MessageData $sb
  [void]$p.Start()
  $p.BeginOutputReadLine(); $p.BeginErrorReadLine()
  Write-Output "client '$Name' started (pid $($p.Id); $($modJars.Count) mod jars; hook check $hookNote; game folder $gameDir)"
  $killed = $false
  while (-not $p.HasExited) {
    Start-Sleep -Milliseconds 500
    if (((Get-Date) - $started).TotalSeconds -gt $Timeout) { $killed = $true; try { $p.Kill() } catch { }; break }
  }
  try { $p.WaitForExit(15000) | Out-Null } catch { }
  Unregister-Event -SourceIdentifier $e1.Name; Unregister-Event -SourceIdentifier $e2.Name
  [IO.File]::WriteAllText($stdout, $sb.ToString(), $utf8)
  if ($useCheck -and -not $killed -and -not (Test-Path -LiteralPath $result)) {
    $logText = $sb.ToString()
    $logFile = Join-Path $gameDir 'logs\latest.log'
    if (Test-Path -LiteralPath $logFile) { $logText += [IO.File]::ReadAllText($logFile) }
    $failed = [regex]::Match($logText, 'Mixin apply (?:for mod \S+ )?failed (\S+?\.json):(\S+)[^\r\n]*Injection validation failed')
    if ($failed.Success -and $failed.Groups[1].Value -notlike 'divine*') {
      $hook = "$($failed.Groups[1].Value):$($failed.Groups[2].Value)"
      New-Item -ItemType Directory -Force -Path (Split-Path -Parent $offFile) | Out-Null
      [IO.File]::WriteAllText($offFile, "$hook`n$($otherJars -join "`n")`n", $utf8)
      Write-Output "the hook check stopped the start on another mod's hook ($hook): starting again without it"
      $useCheck = $false
      $hookNote = "off: another mod's hook fails Mixin's count in this set of jars ($hook)"
      continue
    }
  }
  break
}
$secs = [int]((Get-Date) - $started).TotalSeconds

# ---------------------------------------------------------------- report
$log = Join-Path $gameDir 'logs\latest.log'
$errors = 0; $crash = $null
if (Test-Path -LiteralPath $log) { $errors = @(Select-String -LiteralPath $log -Pattern '/ERROR\]|/FATAL\]').Count }
$crashDir = Join-Path $gameDir 'crash-reports'
if (Test-Path -LiteralPath $crashDir) { $crash = Get-ChildItem -LiteralPath $crashDir -File | Sort-Object LastWriteTime | Select-Object -Last 1 }
$ok = $false
if (Test-Path -LiteralPath $result) {
  $r = Read-Json $result
  $ok = [bool]$r.ok
  Write-Output "RESULT: $(if ($ok) { 'PASS' } else { 'FAIL' }) ($($r.status)) in $secs s; log errors: $errors"
  foreach ($line in @($r.report)) { Write-Output "  $line" }
  foreach ($f in @($r.failures)) { Write-Output "  FAILED: $f" }
  foreach ($s in @($r.screenshots)) { Write-Output "  screenshot: $(Join-Path $gameDir $s)" }
} else {
  Write-Output "RESULT: FAIL ($(if ($killed) { "killed after $Timeout s" } else { "the game closed (exit $($p.ExitCode)) without a result" })) in $secs s; log errors: $errors"
}
if ($crash) { Write-Output "  crash report: $($crash.FullName)" }
Write-Output "  log: $log"
if ($ok) { exit 0 } else { exit 1 }
