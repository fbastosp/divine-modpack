<#
.SYNOPSIS
  The finders test (D-083; docs/guides/test-tools.md): every finder searches off the server's main thread, lists and
  searches only what can exist, and follows the design's reach. Exit 0 = every check held.
.DESCRIPTION
  Vanilla with our shipping mods, the test kit, Async Locator, Explorer's Compass and Nature's Compass (or an
  instance's mods and settings with them, -Instance), the datapacks tests\finders\divinefinders (maps to a near, a
  middling and a far structure) and tests\finders\divinefinderstest (a structure the game never places, a dimension
  whose biome map lists a biome it never gives, three more map tables), both in the world before its first start, and
  the design docs\progression\test-design-finders-reach.yaml: the desert pyramid rare, the mansion at 0 until the stage
  "woodland", a reach for some of them. Nature's Compass is set to give up after 600 points (its own: 50,000), so a
  biome a short walk away is beyond its own limit.

  World A, the fixes on:
    setup     both datapacks loaded, the test's structure known to the compass, the watch's own control (a /locate on
              the server thread on purpose must show as one long tick, named: T-15, T-43);
    lists     Explorer's Compass and Nature's Compass in the overworld, the Nether and the test's dimension: only what
              that dimension can hold right now (no mansion while it is at 0);
    nothing   a search for what can't exist (the mansion; the Nether's wastes in the overworld) answers at once;
    threads   a chest's treasure map (Async Locator's thread) and a compass's search: the same answer as in world B, with
              no long tick, and next to none of the server thread's time in the land a search asks for, in the map's
              picture, in a compass's own search; the maps' pictures the same as world B's, colour for colour;
    reach     with the design's "reach:" part taken out, the far structure is out of the compass's reach, the far biome
              out of Nature's Compass's, the short map finds nothing; with it (divineworldgen reload), all three are
              found; a search on the server thread opens no reach of its own;
    time      a search that can never succeed (the test's structure, by compass and by map; the test's dimension's
              biome) ends after the design's time as "not found", said in the log;
    stage     "woodland" opens: the compass's list is sent again to who holds one, the mansion is in it and is found;
    compass   "search for next" finds another one; a second search ends the first; the player's own stop, and the
              compass taken away, end the search on its thread (the test kit's "threads": none left at work);
    stop      the server stops while a compass searches and a map's picture is still being worked out (the test kit
              holds the game's worker threads for 8 s: T-42); it stops in time, and after the restart the map has its
              picture, the same as world B's. Once more with the worker threads held for 25 s: the picture isn't in
              within the 15 s the stop gives it, and the map is drawn the game's own way.
  World B, the negative control (T-15): divine_patches' four switches for this work off (the compasses' searches, the
  land a search asks for, a map's picture). The same steps must show each fault (the server thread's time, the long
  ticks), a compass on the server thread must keep its own limit whatever the design's reach, and its maps and answers
  are what world A's are compared with.
  -Jars <folder>: our mods' jars from a folder (an older build: the negative control of divine_worldgen's part; every
  check of the lists, of what can't exist and of the reach must then fail).
  -Setup <commands>: commands sent in each new world once the test player is in it, for what an instance's own mods ask
  before a player may go where the test sends it. After every move the test checks which dimension the player is in
  (T-43), and stops if it was sent back. The old instance's own script (kubejs\server_scripts\gated_nether.js) sends
  players out of the Nether until an Undergarden Forgotten Guardian has died, so there one is summoned and killed.
  Report: analysis\worldgen\finders-test-<Name>.md; records: .cache\finders-test\<Name>\. One server at a time (T-19).
.EXAMPLE
  tools\finders-test.ps1
.EXAMPLE
  tools\finders-test.ps1 -Name old -Instance "..\Eyes of Divine (Copy)" -With <Structure Layout Optimizer's jar> -StopAfter 180 -Memory 5G -Setup 'execute at Tester run summon undergarden:forgotten_guardian ~ ~5 ~ {NoAI:1b}', 'kill @e[type=undergarden:forgotten_guardian]'
.EXAMPLE
  tools\finders-test.ps1 -Name before -Jars .cache\finders\jars-before   # the negative control: an older build
#>
param(
  [string]$Name = 'vanilla',
  [string]$Instance,                 # an instance folder: its mods and settings instead of vanilla
  [string[]]$With = @(),             # jars added to the server
  [string]$Jars,                     # our mods' jars (and divine_tools) from this folder instead of building them
  [string]$Memory,
  [string]$AsyncLocator,
  [string[]]$Compasses,
  [int]$StopAfter = 20,              # the design's stop_after, in seconds (longer where searches are slow)
  [int]$SearchMinutes = 20,          # a search still running after this long is given up
  [string[]]$Setup = @(),            # commands sent in each new world once the test player is in it: what an instance needs before a player can go where the test sends it
  [switch]$OnOnly                    # world A only (no negative control)
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$runDir = Join-Path $ws ".cache\finders-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
if (-not $Memory) { $Memory = if ($Instance) { '6G' } else { '3G' } }
$switches = @('explorerscompass_search_off_thread', 'naturescompass_search_off_thread', 'minecraft_search_land_without_waiting', 'minecraft_map_picture_off_thread')
$script:srv = $null; $script:srvDir = $null

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}
# The run's own log, written with retries: a watch may hold the file open at that instant (T-33)
function Say([string]$text) {
  $line = "[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $text
  Write-Output $line | Out-Host
  for ($i = 0; $i -lt 20; $i++) {
    try { [IO.File]::AppendAllText((Join-Path $runDir 'run.log'), $line + "`n", $utf8); break } catch { Start-Sleep -Milliseconds 200 }
  }
}
function Short([string]$s, [int]$max = 160) { $s = ($s -replace '\s+', ' ').Trim(); if ($s.Length -gt $max) { $s.Substring(0, $max) + '...' } else { $s } }

# ---------------------------------------------------------------- the checks
$checks = New-Object System.Collections.Generic.List[object]
function Check([string]$world, [string]$what, [bool]$ok, [string]$detail) {
  $checks.Add([pscustomobject]@{ World = $world; What = $what; Verdict = $(if ($ok) { 'PASS' } else { 'FAIL' }); Detail = $detail })
  Say ("{0} [{1}] {2}: {3}" -f $(if ($ok) { 'PASS' } else { 'FAIL' }), $world, $what, $detail)
}
# What could not be judged, and why: said, never passed over (T-18)
function Not-Judged([string]$world, [string]$what, [string]$why) {
  $checks.Add([pscustomobject]@{ World = $world; What = $what; Verdict = 'not judged'; Detail = $why })
  Say ("NOT JUDGED [{0}] {1}: {2}" -f $world, $what, $why)
}

# ---------------------------------------------------------------- one RCON connection per server start
$script:client = $null; $script:stream = $null
function Rcon-Send([int]$id, [int]$type, [string]$body) {
  $payload = [Text.Encoding]::UTF8.GetBytes($body); $len = 10 + $payload.Length
  $buf = New-Object byte[] (4 + $len)
  [BitConverter]::GetBytes($len).CopyTo($buf, 0); [BitConverter]::GetBytes($id).CopyTo($buf, 4); [BitConverter]::GetBytes($type).CopyTo($buf, 8)
  $payload.CopyTo($buf, 12); $script:stream.Write($buf, 0, $buf.Length)
}
function Rcon-Recv {
  $hdr = New-Object byte[] 4; $k = 0
  while ($k -lt 4) { $r = $script:stream.Read($hdr, $k, 4 - $k); if ($r -le 0) { throw 'RCON connection closed' }; $k += $r }
  $len = [BitConverter]::ToInt32($hdr, 0); $data = New-Object byte[] $len; $k = 0
  while ($k -lt $len) { $r = $script:stream.Read($data, $k, $len - $k); if ($r -le 0) { throw 'RCON connection closed' }; $k += $r }
  [pscustomobject]@{ Id = [BitConverter]::ToInt32($data, 0); Body = [Text.Encoding]::UTF8.GetString($data, 8, [Math]::Max(0, $len - 10)) }
}
function Rcon-Open {
  $password = (Get-Content -LiteralPath (Join-Path $script:srvDir 'rcon.secret') -Raw).Trim()
  $script:client = New-Object Net.Sockets.TcpClient('127.0.0.1', 25576)
  $script:stream = $script:client.GetStream(); $script:stream.ReadTimeout = 3600000   # a search on the server thread answers when it ends
  Rcon-Send 1 3 $password; if ((Rcon-Recv).Id -eq -1) { throw 'RCON authentication failed' }
}
function Rcon-Close { try { $script:client.Close() } catch { }; $script:client = $null }
# A command's whole answer. The server cuts an answer longer than 4096 bytes into several packets (the names of an
# instance's 244 datapacks), and a reader that takes one packet per command then reads every later answer one command
# late. So once the first packet is in, a request of a kind the server doesn't know is sent, and every packet before
# the answer to that one belongs to the command. (Only then: the server takes one request per read, and two arriving
# together end the connection.)
function Rcon-Ask([string]$cmd) {
  Rcon-Send 2 2 $cmd
  $p = Rcon-Recv
  $all = New-Object Text.StringBuilder; [void]$all.Append($p.Body)
  try {
    Rcon-Send 3 100 ''
    while ($true) { $p = Rcon-Recv; if ($p.Id -ne 2) { break }; [void]$all.Append($p.Body) }
  } catch { Rcon-Close }   # the command has run and its answer's start is in: it is not sent a second time
  $all.ToString()
}
function Rcon([string]$cmd) {
  # an answer ends with a line break when the command says several things: left out, so it reads well in a report
  try { (Rcon-Ask $cmd).TrimEnd() }
  catch { try { $script:client.Close() } catch { }; Rcon-Open; (Rcon-Ask $cmd).TrimEnd() }
}
function Server-Alive { [bool](Get-Process -Id ([int](Get-Content -LiteralPath (Join-Path $script:srvDir 'server.pid') -ErrorAction SilentlyContinue)) -ErrorAction SilentlyContinue) }
function Wait-Until([scriptblock]$cond, [int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec)
  while ((Get-Date) -lt $deadline) { if (& $cond) { return $true }; Start-Sleep -Milliseconds 500 }
  return [bool](& $cond)
}
function Log-Text { $f = Join-Path $script:srvDir 'logs\latest.log'; if (-not (Test-Path -LiteralPath $f)) { return '' }; $fs = [IO.File]::Open($f, 'Open', 'Read', 'ReadWrite'); try { (New-Object IO.StreamReader($fs)).ReadToEnd() } finally { $fs.Close() } }
function Log-Count([string]$pattern) { ([regex]::Matches((Log-Text), $pattern)).Count }

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

# ---------------------------------------------------------------- the server's jars and settings
if ($Jars) {
  $ours = @(Get-ChildItem -LiteralPath $Jars -Filter *.jar -File | Where-Object { $_.Name -match '^divine_(stage|unlocks|worldgen|patches|tools)-' } | ForEach-Object { $_.FullName })
  if ($ours.Count -ne 5) { throw "-Jars: expected our four shipping mods' jars and divine_tools' in $Jars, found $($ours.Count)" }
  $built = "from $(Split-Path -Leaf $Jars)"
} else {
  Say 'building our mods (divine_stage first: the others compile against it) and the test kit'
  $ours = @((Build 'divine_stage'), (Build 'divine_unlocks'), (Build 'divine_worldgen'), (Build 'divine_patches'), (Build 'divine_tools'))
  $built = 'this build'
}
if (-not $AsyncLocator) { $AsyncLocator = Join-Path $ws '.cache\eval\search-mods\instance\mods\async-locator-forge-1.20-1.3.0.jar' }
if (-not $Compasses) { $Compasses = @((Join-Path $ws '.cache\eval\finders\new-jars\ExplorersCompass-1.20.1-1.4.0-forge.jar'), (Join-Path $ws '.cache\eval\finders\new-jars\NaturesCompass-1.20.1-1.12.0-forge.jar')) }
$withJars = @($With | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$withJars += @((Resolve-Path -LiteralPath $AsyncLocator).Path) + @($Compasses | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$datapacks = @((Join-Path $ws 'tests\finders\divinefinders'), (Join-Path $ws 'tests\finders\divinefinderstest'))

# The design, twice: with its "reach:" part (stop_after as asked) and without it (every finder's own limit: the
# control). Where YUNG's Better Desert Temples is installed it switches vanilla's desert pyramid off in code, and its
# own temple is the far structure, as rare and with the same reach. (With the old instance's mods, measured by
# tools\finders-measure.ps1 with the same rate: none within the compass's own 20,000 blocks of the test's spot, one
# 21,113 blocks from the short map's chest. Where a world has it nearer, or none in reach of the safety stop, the checks
# below say "not judged".)
$farStructure = 'minecraft:desert_pyramid'
$text = [IO.File]::ReadAllText((Join-Path $ws 'docs\progression\test-design-finders-reach.yaml'), $utf8)
if ($Instance -and @(Get-ChildItem -LiteralPath (Join-Path (Resolve-Path -LiteralPath $Instance).Path 'mods') -Filter 'YungsBetterDesertTemples*.jar' -File).Count) {
  $farStructure = 'betterdeserttemples:desert_temple'
  $text = $text -replace '(?m)^structures:\r?\n', "structures:`n  betterdeserttemples:desert_temple: 0.02`n"
  $text = $text -replace '(?m)^(  structures:\r?\n)(    minecraft:desert_pyramid: unlimited)', "`$1    betterdeserttemples:desert_temple: unlimited`n`$2"
  if (($text -notmatch '(?m)^  betterdeserttemples:desert_temple: 0\.02\s*$') -or ($text -notmatch '(?m)^    betterdeserttemples:desert_temple: unlimited\s*$')) { throw 'the far structure''s rate and reach could not be written into the design' }
}
$text = $text -replace '(?m)^  stop_after: \d+', "  stop_after: $StopAfter"
if ($text -notmatch "(?m)^  stop_after: $StopAfter\s*$") { throw 'the design has no stop_after line to set' }
$designReach = Join-Path $runDir 'design-reach.yaml'; $designPlain = Join-Path $runDir 'design-plain.yaml'
[IO.File]::WriteAllText($designReach, $text, $utf8)
$plain = [regex]::Replace($text, '(?ms)^reach:\r?\n(?:[ \t]+[^\r\n]*\r?\n|\r?\n)*', '')
if ($plain -match '(?m)^reach:') { throw 'the reach part could not be taken out of the design' }
[IO.File]::WriteAllText($designPlain, $plain, $utf8)
$genReach = Join-Path $runDir 'generated-reach'; $genPlain = Join-Path $runDir 'generated-plain'
foreach ($pair in @(@($designReach, $genReach), @($designPlain, $genPlain))) {
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $pair[0] $pair[1] }
  if ($r.Code -ne 0) { throw "the design has errors:`n$($r.Out)" }
}
if ((Get-Content -LiteralPath (Join-Path $genReach 'config\divine_worldgen.json') -Raw) -notmatch '"reach"') { throw 'the generated settings hold no reach' }
if ((Get-Content -LiteralPath (Join-Path $genPlain 'config\divine_worldgen.json') -Raw) -match '"reach"') { throw 'the control''s settings still hold a reach' }
$cfgOn = Join-Path $runDir 'on\divine_patches.json'; $cfgOff = Join-Path $runDir 'off\divine_patches.json'
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $cfgOn), (Split-Path -Parent $cfgOff) | Out-Null
[IO.File]::WriteAllText($cfgOn, '{ "fixes": { ' + (($switches | ForEach-Object { "`"$_`": true" }) -join ', ') + ' } }', $utf8)
[IO.File]::WriteAllText($cfgOff, '{ "fixes": { ' + (($switches | ForEach-Object { "`"$_`": false" }) -join ', ') + ' } }', $utf8)
$baseConfig = @((Join-Path $genPlain 'config\divine_stage.json'), (Join-Path $genPlain 'config\divine_worldgen.json'),
                (Join-Path $ws 'pack\defaultconfigs\asynclocator-server.toml'), (Join-Path $ws 'tests\finders\naturescompass-common.toml'))

$exclude = @(); $setting = 'vanilla 1.20.1'; $inst = $null
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $sidesDir = Join-Path $runDir 'sides'
  $sr = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesDir }
  if ($sr.Code -ne 0) { throw "Sides.java failed:`n$($sr.Out)" }
  $exclude = @((Get-Content -LiteralPath (Join-Path $sidesDir 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json) | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $left = @(Get-ChildItem -LiteralPath (Join-Path $inst 'mods') -Filter *.jar -File | Where-Object { $_.Name -like 'ExplorersCompass-*' -or $_.Name -like 'NaturesCompass-*' -or $_.Name -like 'async-locator-*' } | ForEach-Object { $_.Name })
  $exclude += $left
  $setting = "the mods and settings of $(Split-Path -Leaf $inst) (client-only jars left out$(if ($left.Count) { '; left out too, for the ones given: ' + ($left -join ', ') }))"
}
$setting += '; added: ' + (($withJars | ForEach-Object { Split-Path -Leaf $_ }) -join ', ')
$noMods = Join-Path $runDir 'no-mods'; New-Item -ItemType Directory -Force -Path $noMods | Out-Null

function Boot([string]$world, [switch]$Keep) {
  $script:srv = "ft-$Name-$($world.ToLower())"; $script:srvDir = Join-Path $ws ".cache\servers\$($script:srv)"
  $boot = @{ Name = $script:srv; ExtraMods = @($ours + $withJars); KeepRunning = $true; Memory = $Memory; TimeoutSec = 1800
             ExtraConfig = @($baseConfig + $(if ($world -eq 'A') { $cfgOn } else { $cfgOff })); Datapacks = $datapacks }
  if ($inst) { $boot.ModsFrom = Join-Path $inst 'mods'; $boot.ConfigFrom = $inst; $boot.ExcludeJars = $exclude } else { $boot.ModsFrom = $noMods }
  if ($Keep) { $boot.KeepWorld = $true }
  # Mixin writes out every class it changed: the proof that our hooks into the compasses applied (below)
  $boot.JvmArgs = @('-Dmixin.debug.export=true')
  if (-not $Keep) {
    $exported = Join-Path $script:srvDir '.mixin.out'
    if (Test-Path -LiteralPath $exported) { Remove-Item -LiteralPath $exported -Recurse -Force }   # T-30: an earlier run's classes
  }
  Say "booting $($script:srv)$(if ($Keep) { ' (the same world again)' })"
  $r = Invoke-Native { & $server @boot }
  ($r.Out -split "`n" | Where-Object { $_ -match 'hook check|RESULT|ERROR/FATAL' }) | ForEach-Object { Say "boot> $(Short $_ 220)" }
  if ($r.Code -ne 0) { throw "the server $($script:srv) did not boot:`n$($r.Out)" }
  $script:hookCheck = if ($r.Out -match 'hook check: on') { 'on' } else { 'off' }
  Rcon-Open
  Rcon 'gamerule doMobSpawning false' | Out-Null
  if (-not $Keep) { $script:forced = @{} }   # a kept world keeps its forced chunks: none is forced a second time (T-43)
}
# The server stopped: how long it took, and whether it ended by itself
function Stop-Server {
  Rcon-Close
  $t0 = Get-Date
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $out = (& $server -Name $script:srv -Stop *>&1 | ForEach-Object { "$_" }) -join "`n" } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Seconds = ((Get-Date) - $t0).TotalSeconds; Out = $out }
}
function Keep-Log([string]$as) {
  $log = Join-Path $script:srvDir 'logs\latest.log'
  if (Test-Path -LiteralPath $log) { Copy-Item -LiteralPath $log -Destination (Join-Path $runDir "server-$as.log") -Force }
}

# ---------------------------------------------------------------- helpers for the steps
function In-Dim([string]$dim, [string]$cmd) { if ($dim -eq 'minecraft:overworld') { $cmd } else { "execute in $dim run $cmd" } }
# A spot ready: its chunk forced to stay loaded (once: a second forceload of a chunk clears the game's mark that its
# list changed, T-43), and a marker summoned there found (with many mods a chunk's entities show up seconds later, T-40)
function Ready-Spot([int]$x, [int]$y, [int]$z, [string]$dim = 'minecraft:overworld') {
  $key = '{0} {1} {2}' -f $dim, [Math]::Floor($x / 16), [Math]::Floor($z / 16)
  if (-not $script:forced.ContainsKey($key)) { $script:forced[$key] = $true; Rcon (In-Dim $dim "forceload add $x $z") | Out-Null }
  $null = Wait-Until { (Rcon (In-Dim $dim "execute if loaded $x $y $z")) -match 'passed' } 300
  Rcon (In-Dim $dim "summon marker $x $y $z {Tags:[`"divine_ready`"]}") | Out-Null
  $ok = Wait-Until { (Rcon 'data get entity @e[type=marker,tag=divine_ready,limit=1] Pos') -notmatch 'No entity' } 300
  Rcon 'kill @e[type=marker,tag=divine_ready]' | Out-Null
  if (-not $ok) { Say "(the spot $x $y $z in $dim never showed its entities)" }
}
# The test player on a floor of its own at a spot
function Place-Tester([int]$x, [int]$z, [string]$dim = 'minecraft:overworld') {
  Ready-Spot $x 200 $z $dim
  Rcon (In-Dim $dim "fill $($x - 1) 199 $($z - 1) $($x + 1) 199 $($z + 1) stone") | Out-Null   # the floor first: a player falls from the moment it arrives
  $a = Rcon "testkit tp Tester $x 200 $z $dim"
  if ($a -notmatch 'is at') { throw "the test player could not be moved: $a" }
  Start-Sleep -Seconds 2
  # Its own setup (T-43): the player is where it was sent, a moment later too. A set of mods can send a player back
  # out of a dimension (the old instance's own script does, out of the Nether, until an Undergarden guardian has
  # died): the steps that follow would then be judged in the wrong dimension without a word. -Setup opens such a gate.
  $there = Wait-Until { $script:whereIs = Rcon 'data get entity Tester Dimension'; $script:whereIs -match [regex]::Escape('"' + $dim + '"') } 10
  if (-not $there) { throw "the test player is not in $dim two seconds after it was sent there ($(Short $script:whereIs 80)): something in this set of mods sent it back. -Setup takes the commands that open such a gate" }
}
# Async Locator's own log: a search begins ("Trying to locate") and ends ("Found ... (took" / "No ... found (took")
function Searches-Begun { Log-Count 'Async Locator -> Trying to locate' }
function Searches-Ended { Log-Count 'Async Locator -> (Found .* \(took|No .* found \(took)' }
function Wait-Idle([int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec); $since = $null
  while ((Get-Date) -lt $deadline) {
    if ((Searches-Begun) -eq (Searches-Ended)) { if (-not $since) { $since = Get-Date } elseif (((Get-Date) - $since).TotalSeconds -ge 3) { return $true } } else { $since = $null }
    Start-Sleep -Milliseconds 500
  }
  $false
}
function Answers-Since([int]$n) {
  $ms = [regex]::Matches((Log-Text), 'Async Locator -> (?:Found (?<what>.*?) at BlockPos\{x=(?<x>-?\d+), y=-?\d+, z=(?<z>-?\d+)\} \(took (?<t>[^)]*?)ms\)|No (?<none>.*?) found \(took (?<t2>[^)]*?)ms\))')
  $out = @()
  for ($i = $n; $i -lt $ms.Count; $i++) {
    $m = $ms[$i]
    if ($m.Groups['x'].Success) { $out += [pscustomobject]@{ Found = $true; X = [int]$m.Groups['x'].Value; Z = [int]$m.Groups['z'].Value; Ms = [double]($m.Groups['t'].Value -replace '\D', '') } }
    else { $out += [pscustomobject]@{ Found = $false; X = 0; Z = 0; Ms = [double]($m.Groups['t2'].Value -replace '\D', '') } }
  }
  , $out
}
function Is-StandIn([string]$snbt) { $snbt -match 'asynclocator\.locating' }
function Is-Filled([string]$snbt) { ($snbt -match 'filled_map') -and ($snbt -match '\bmap: \d+') -and -not (Is-StandIn $snbt) }
function Dist([int]$x0, [int]$z0, [int]$x, [int]$z) { [int][Math]::Sqrt([double]($x - $x0) * ($x - $x0) + [double]($z - $z0) * ($z - $z0)) }

# The tick watch around a step (the test kit's "ticks"): its record read
function Watch-Start([string]$id) {
  $f = Join-Path $script:srvDir "divine_testkit\ticks-$id.json"; if (Test-Path -LiteralPath $f) { Remove-Item -LiteralPath $f }   # T-30
  $a = Rcon "testkit ticks start $id"
  if ($a -notmatch 'watching') { throw "the tick watch did not start: $a" }
}
function Watch-Stop([string]$id) {
  Rcon 'testkit ticks stop' | Out-Null
  $f = Join-Path $script:srvDir "divine_testkit\ticks-$id.json"
  if (-not (Wait-Until { Test-Path -LiteralPath $f } 30)) { throw "the tick record $id was not written" }
  Copy-Item -LiteralPath $f -Destination (Join-Path $runDir "ticks-$($script:srv)-$id.json") -Force
  Get-Content -LiteralPath $f -Raw -Encoding UTF8 | ConvertFrom-Json
}
# All the time the server thread spent in the kinds of work whose name fits, long tick or not
function Work-Ms($t, [string]$like) {
  $sum = 0.0
  if ($t -and $t.msByKind) { foreach ($p in $t.msByKind.PSObject.Properties) { if ($p.Name -like $like) { $sum += [double]$p.Value } } }
  $sum
}
function Ticks-Text($t) { 'longest tick {0:N0} ms, {1} over 55 ms' -f $t.longestMs, $t.over55 }

# A map's picture, as the test kit reads it: its fingerprint, how much of it is coloured, where its middle is
function Map-Print([int]$id) {
  $a = Rcon "testkit map $id"
  if ($a -match 'map (\d+): scale (\d+), middle (-?\d+) (-?\d+) in (\S+), picture ([0-9a-f]{8}), (\d+) of (\d+) coloured') {
    [pscustomobject]@{ Id = [int]$Matches[1]; Scale = [int]$Matches[2]; X = [int]$Matches[3]; Z = [int]$Matches[4]; Picture = $Matches[6]; Coloured = [int]$Matches[7]; Text = ($a -replace '^testkit: ', '') }
  } else { [pscustomobject]@{ Id = $id; Scale = -1; X = 0; Z = 0; Picture = ''; Coloured = -1; Text = ($a -replace '^testkit: ', '') } }
}
function Chest-Map-Id([int]$x, [int]$z) {
  $a = Rcon "data get block $x 300 $z Items[0].tag.map"
  if ($a -match 'block data: (-?\d+)') { [int]$Matches[1] } else { -1 }
}
# A chest whose loot is a treasure map, made by a comparator reading it; the search is Async Locator's (or the game's
# own way where it isn't taken). Returns the answer, the map and the ticks while it ran.
function Chest-Map([string]$id, [string]$table, [int]$x, [int]$z, [switch]$NoWait) {
  Ready-Spot $x 300 $z
  $null = Wait-Idle 1800
  $e0 = Searches-Ended
  Watch-Start $id
  Rcon "setblock $x 300 $z chest{LootTable:`"divinefinders:$table`"}" | Out-Null
  Rcon "setblock $($x + 1) 299 $z stone" | Out-Null
  Rcon "setblock $($x + 1) 300 $z comparator[facing=west]" | Out-Null
  Rcon "setblock $($x + 1) 300 $($z + 1) stone" | Out-Null
  if ($NoWait) { return [pscustomobject]@{ E0 = $e0; X0 = $x; Z0 = $z } }
  $answered = Wait-Until { (Searches-Ended) -ge $e0 + 1 } ($SearchMinutes * 60)
  $a = @(Answers-Since $e0) | Select-Object -First 1
  $filled = $false
  if ($answered -and $a.Found) { $filled = Wait-Until { Is-Filled (Rcon "data get block $x 300 $z Items") } 300 }
  Start-Sleep -Seconds 2
  $t = Watch-Stop $id
  $mapId = if ($filled) { Chest-Map-Id $x $z } else { -1 }
  $print = if ($mapId -ge 0) { Map-Print $mapId } else { $null }
  $o = [pscustomobject]@{ Answered = $answered; Found = [bool]($answered -and $a.Found); X = $(if ($a) { $a.X } else { 0 }); Z = $(if ($a) { $a.Z } else { 0 })
                          Ms = $(if ($a) { $a.Ms } else { -1 }); Filled = $filled; MapId = $mapId; Print = $print; T = $t; X0 = $x; Z0 = $z }
  Say ("  chest {0} at {1} {2}: {3}; {4}; {5}" -f $table, $x, $z, $(if (-not $answered) { "no answer in $SearchMinutes min" } elseif ($o.Found) { "found at $($o.X) $($o.Z) ($(Dist $x $z $o.X $o.Z) blocks) in $('{0:N1}' -f ($o.Ms / 1000)) s" } else { "nothing found in $('{0:N1}' -f ($o.Ms / 1000)) s" }),
        $(if ($print) { $print.Text } else { 'no map' }), (Ticks-Text $t))
  $o
}

# The compasses, through the test kit: the test player searches from where it stands
function Parse-Compass([string]$res) {
  $raw = ($res -replace '^testkit: ', '')
  $o = [pscustomobject]@{ State = 'OTHER'; X = 0; Z = 0; Dist = -1; Samples = -1; Radius = -1; Ms = -1.0; Raw = $raw }
  if ($res -match 'NOT_FOUND after ([\d\.]+) ms.*radius (\d+), samples (\d+)') { $o.State = 'NOT_FOUND'; $o.Ms = [double]$Matches[1]; $o.Radius = [int]$Matches[2]; $o.Samples = [int]$Matches[3] }
  elseif ($res -match 'FOUND at (-?\d+) (-?\d+) \((\d+) blocks\) after ([\d\.]+) ms.*samples (\d+)') { $o.State = 'FOUND'; $o.X = [int]$Matches[1]; $o.Z = [int]$Matches[2]; $o.Dist = [int]$Matches[3]; $o.Ms = [double]$Matches[4]; $o.Samples = [int]$Matches[5] }
  elseif ($res -match 'STOPPED after ([\d\.]+) ms') { $o.State = 'STOPPED'; $o.Ms = [double]$Matches[1] }
  elseif ($res -match 'SEARCHING for ([\d\.]+) ms') { $o.State = 'SEARCHING'; $o.Ms = [double]$Matches[1] }
  $o
}
function Compass-Start([string]$kind, [string]$target) {
  $a = Rcon "testkit compass search Tester $kind $target"
  if ($a -notmatch 'searches with') { throw "the compass search did not start: $a" }
}
function Compass-Wait([string]$kind, [int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec); $res = ''
  while ((Get-Date) -lt $deadline) { $res = Rcon "testkit compass result Tester $kind"; if ($res -notmatch 'SEARCHING') { break }; Start-Sleep -Milliseconds 500 }
  Parse-Compass $res
}
# A whole search, watched: the answer and the ticks while it ran
function Compass([string]$kind, [string]$target, [string]$watchId, [int]$sec = 0) {
  if ($sec -le 0) { $sec = $SearchMinutes * 60 }
  $null = Wait-Idle 600
  Watch-Start $watchId
  Compass-Start $kind $target
  $o = Compass-Wait $kind $sec
  if ($o.State -eq 'SEARCHING') { Rcon "testkit compass stop Tester $kind" | Out-Null }
  Start-Sleep -Seconds 1
  $t = Watch-Stop $watchId
  $o | Add-Member -NotePropertyName T -NotePropertyValue $t
  Say ("  {0} for {1}: {2}; {3}" -f $kind, $target, $o.Raw, (Ticks-Text $t))
  $o
}
function Compass-List([string]$kind, [string]$label) {
  $mod = if ($kind -eq 'explorer') { 'explorerscompass' } else { 'naturescompass' }
  $f = Join-Path $script:srvDir "divine_testkit\compass-$mod-$label.json"
  if (Test-Path -LiteralPath $f) { Remove-Item -LiteralPath $f }   # T-30
  $a = Rcon "testkit compass list Tester $kind $label"
  if (-not (Wait-Until { Test-Path -LiteralPath $f } 20)) { throw "the list of $kind was not written: $a" }
  Copy-Item -LiteralPath $f -Destination (Join-Path $runDir "list-$($script:srv)-$mod-$label.json") -Force
  $j = Get-Content -LiteralPath $f -Raw -Encoding UTF8 | ConvertFrom-Json
  , @($j.ids)
}
# How many threads of that name are at work (the test kit's "threads")
function Threads-At-Work([string]$prefix) {
  $a = Rcon "testkit threads $prefix"
  if ($a -match '(\d+) thread\(s\) named .*?: (\d+) at work') { [pscustomobject]@{ All = [int]$Matches[1]; AtWork = [int]$Matches[2]; Text = ($a -replace '^testkit: ', '') } }
  else { [pscustomobject]@{ All = -1; AtWork = -1; Text = ($a -replace '^testkit: ', '') } }
}
function Reach-Pairs {
  $a = Rcon 'divineworldgen pairs'
  if ($a -match 'search whose reach is set \(findNearestMapStructure\) (\d+)/(\d+)') { [pscustomobject]@{ Started = [int]$Matches[1]; Ended = [int]$Matches[2] } } else { [pscustomobject]@{ Started = 0; Ended = 0 } }
}
function List-Asked {
  $a = Rcon 'divineworldgen cost'
  if ($a -match '"explorerscompass\|list":.*?"minecraft:overworld":\{"asked":(\d+)') { [int]$Matches[1] } else { 0 }
}
# The design's settings swapped under the running server (divine_worldgen reads them again on its reload command)
function Use-Design([string]$gen) {
  Copy-Item -LiteralPath (Join-Path $gen 'config\divine_worldgen.json') -Destination (Join-Path $script:srvDir 'config\divine_worldgen.json') -Force
  Rcon 'divineworldgen reload'
}

# The spots, each in land of its own (the same in both worlds)
$spot = @{
  ChestNear = @(10000, 10000); ChestMid = @(10000, -10000); ChestShort = @(-10000, 10000); ChestNever = @(12000, 12000)
  Village = @(20000, 20000); Far = @(-20000, 20000); Mansion = @(-20000, -20000); Forest = @(30000, 0); Mushroom = @(-30000, 0)
  Never = @(25000, 25000); Nether = @(64, 64); Plain = @(64, 64)
}

# ---------------------------------------------------------------- the steps both worlds run
function Run-Common([string]$w) {
  $o = @{}
  Rcon 'testkit player spawn Tester' | Out-Null
  foreach ($e in @('resistance infinite 4', 'water_breathing infinite 0', 'fire_resistance infinite 0', 'saturation infinite 0')) { Rcon "effect give Tester minecraft:$e true" | Out-Null }   # a dead player isn't ticked (T-43)
  # what the instance needs before a player can go where the test sends it (-Setup), each answer said
  foreach ($c in $Setup) { Say ("  setup> {0}: {1}" -f $c, (Short (Rcon $c) 120)) }

  # --- its own setup (T-43): both datapacks, both compasses, the reload's answer
  $packs = Rcon 'datapack list enabled'
  Check $w 'setup: both test datapacks are loaded' (($packs -match 'file/divinefinders \(') -and ($packs -match 'file/divinefinderstest \(')) (Short $packs 200)
  $loaded = Rcon 'divineworldgen reload'
  Check $w 'setup: the design without a reach is in force' ($loaded -match 'no reach set for searches') (Short $loaded 220)

  # --- the watch's own control (T-15): a search run on the server thread on purpose must show as a long tick, named
  Start-Sleep -Seconds 10
  Watch-Start 'control'
  $c0 = Get-Date
  $ca = Rcon "execute positioned -15000 64 -15000 run locate structure $farStructure"
  $csec = ((Get-Date) - $c0).TotalSeconds
  $control = Watch-Stop 'control'
  $named = Work-Ms $control 'a search on the server thread*'
  Check $w 'setup: the tick watch sees a search on the server thread (its control)' (($control.longestMs -ge [Math]::Min(300, $csec * 1000 * 0.5)) -and ($named -ge 0.5 * $control.longestMs)) `
        ("a /locate of {0:N1} s: {1}, {2:N0} ms named as a search on the server thread" -f $csec, (Ticks-Text $control), $named)

  # --- the threads: a chest's map (the land a search asks for, the map's picture), a compass's search
  $o.Near = Chest-Map 'chest-near' 'near_map' $spot.ChestNear[0] $spot.ChestNear[1]
  $o.Mid = Chest-Map 'chest-mid' 'mid_map' $spot.ChestMid[0] $spot.ChestMid[1]
  Place-Tester $spot.Village[0] $spot.Village[1]
  $o.Village = Compass 'explorer' 'minecraft:village_plains' 'explorer-village'
  if ($w -eq 'A' -and $o.Village.State -eq 'FOUND') {
    # "search for next", with the same compass still in hand
    $n = Rcon 'testkit compass next Tester explorer'
    $next = Compass-Wait 'explorer' ($SearchMinutes * 60)
    Check $w 'Explorer''s Compass: "search for next" finds another one' (($next.State -eq 'FOUND') -and ($next.X -ne $o.Village.X -or $next.Z -ne $o.Village.Z)) ("first at $($o.Village.X) $($o.Village.Z); next: $($next.Raw)")
  }
  Place-Tester $spot.Forest[0] $spot.Forest[1]
  $o.Forest = Compass 'nature' 'minecraft:forest' 'nature-forest'

  # --- the reach, first without it: every finder's own limit
  Place-Tester $spot.Far[0] $spot.Far[1]
  $o.Far0 = Compass 'explorer' $farStructure 'explorer-far-own'
  Place-Tester $spot.Mushroom[0] $spot.Mushroom[1]
  $o.Mushroom0 = Compass 'nature' 'minecraft:mushroom_fields' 'nature-mushroom-own'
  $o.Short0 = Chest-Map 'chest-short-own' 'far_short_map' $spot.ChestShort[0] $spot.ChestShort[1]

  # --- then with it
  $loaded = Use-Design $genReach
  Check $w 'setup: the design with its reach is in force after the reload' ($loaded -match 'reach of searches set for \d+ structure rule\(s\) and 1 biome rule\(s\), a search whose reach is set ends after ' + $StopAfter + ' s') (Short $loaded 260)
  $p0 = Reach-Pairs
  Place-Tester $spot.Far[0] $spot.Far[1]
  $o.Far1 = Compass 'explorer' $farStructure 'explorer-far-reach'
  Place-Tester $spot.Mushroom[0] $spot.Mushroom[1]
  $o.Mushroom1 = Compass 'nature' 'minecraft:mushroom_fields' 'nature-mushroom-reach'
  $o.Short1 = Chest-Map 'chest-short-reach' 'far_short_map' ($spot.ChestShort[0] + 4) $spot.ChestShort[1]
  $o.PairsBefore = $p0; $o.PairsAfter = Reach-Pairs
  $o
}

$L = New-Object System.Collections.Generic.List[string]
$A = $null; $B = $null
try {
  # ================================================================ world A: the fixes on
  Say "== world A (the fixes on): $setting"
  Boot 'A'
  $A = Run-Common 'A'

  # --- the reach (judged against this world's own run without it)
  # A search the safety stop ended after walking on: the reach was followed, and this world has nothing that near
  # (said as "not judged", T-18: nothing was found, so "found with the reach" is neither shown nor refuted)
  $byStop = $StopAfter * 900
  if ($A.Far0.State -ne 'NOT_FOUND') {
    Not-Judged 'A' 'reach: the far structure found only with the design''s reach (Explorer''s Compass)' "it was within the compass's own radius from this spot ($($A.Far0.Raw)); with the reach: $($A.Far1.Raw)"
  } elseif (($A.Far1.State -eq 'NOT_FOUND') -and ($A.Far1.Radius -gt $A.Far0.Radius) -and ($A.Far1.Ms -ge $byStop)) {
    Not-Judged 'A' 'reach: the far structure is beyond the compass''s own limit, and found with the design''s reach' "with the reach the compass walked on past its own limit, to $($A.Far1.Radius) blocks, until the safety stop ($StopAfter s): this world has none that near. Without: $($A.Far0.Raw); with: $($A.Far1.Raw)"
  } else {
    # "Beyond its own limit" is judged by the spots looked at, never by distance: the compass walks the same spots in
    # the same order with and without the reach, so a find at a later spot than the one where it gave up is beyond its
    # own limit. (Its own limit is a square of spots, and the radius it reports is that square's corner: a find can
    # be nearer than that in a straight line and still outside the square. The old instance's temple was, at 18,925
    # blocks against a reported 20,500.)
    Check 'A' 'reach: the far structure is beyond the compass''s own limit, and found with the design''s reach' (($A.Far1.State -eq 'FOUND') -and ($A.Far1.Samples -gt $A.Far0.Samples)) ("without: $($A.Far0.Raw); with: $($A.Far1.Raw)")
  }
  # the compass walks the same spots in the same order as the game's own search: from the same place both point at the same one
  if ($A.Far1.State -eq 'FOUND') {
    $own = Rcon "execute positioned $($spot.Far[0]) 200 $($spot.Far[1]) run locate structure $farStructure"
    if ($own -match '\[(-?\d+), ~, (-?\d+)\]') {
      Check 'A' 'reach: the compass''s far find is where the game''s own search from there points' (([int]$Matches[1] -eq $A.Far1.X) -and ([int]$Matches[2] -eq $A.Far1.Z)) "the compass: $($A.Far1.X) $($A.Far1.Z); /locate from the same place: $($Matches[1]) $($Matches[2])"
    } else { Not-Judged 'A' 'reach: the compass''s far find is where the game''s own search from there points' "the game's own search from there found none within its own 100 rings ($(Short $own 90)); the compass: $($A.Far1.Raw)" }
  }
  if ($A.Mushroom0.State -eq 'NOT_FOUND') {
    Check 'A' 'reach: the far biome is beyond Nature''s Compass''s own limit, and found with the design''s reach' ($A.Mushroom1.State -eq 'FOUND') ("without: $($A.Mushroom0.Raw); with: $($A.Mushroom1.Raw)")
  } else { Not-Judged 'A' 'reach: the far biome found only with the design''s reach (Nature''s Compass)' "it was within the compass's own limit from this spot ($($A.Mushroom0.Raw)); with the reach: $($A.Mushroom1.Raw)" }
  if ($A.Short0.Answered -and (-not $A.Short0.Found) -and $A.Short1.Answered -and (-not $A.Short1.Found) -and ($A.Short1.Ms -ge $byStop)) {
    Not-Judged 'A' 'reach: a map that searches two rings finds the far structure only with the design''s reach' ("with the reach the map's search went on for {0:N1} s, until the safety stop ($StopAfter s): this world has none that near. Without: nothing in {1:N1} s" -f ($A.Short1.Ms / 1000), ($A.Short0.Ms / 1000))
  } elseif ($A.Short0.Answered -and -not $A.Short0.Found) {
    Check 'A' 'reach: a map that searches two rings finds the far structure only with the design''s reach' ($A.Short1.Found -and $A.Short1.Filled) `
          ("without: nothing in {0:N1} s; with: {1}" -f ($A.Short0.Ms / 1000), $(if ($A.Short1.Found) { "found at $($A.Short1.X) $($A.Short1.Z) ($(Dist $A.Short1.X0 $A.Short1.Z0 $A.Short1.X $A.Short1.Z) blocks) in $('{0:N1}' -f ($A.Short1.Ms / 1000)) s" } else { 'nothing' }))
  } else { Not-Judged 'A' 'reach: a map that searches two rings finds the far structure only with the design''s reach' "without the reach it $(if ($A.Short0.Found) { 'already found one (within two rings)' } else { 'gave no answer' })" }
  Check 'A' 'reach: a map''s search off the server thread opens and closes its reach (paired hook)' (($A.PairsAfter.Started -gt $A.PairsBefore.Started) -and ($A.PairsAfter.Started -eq $A.PairsAfter.Ended)) "starts/ends $($A.PairsBefore.Started)/$($A.PairsBefore.Ended) before, $($A.PairsAfter.Started)/$($A.PairsAfter.Ended) after"
  $p1 = Reach-Pairs
  $null = Rcon "execute positioned $($spot.ChestShort[0]) 64 $($spot.ChestShort[1]) run locate structure $farStructure"
  $p2 = Reach-Pairs
  Check 'A' 'reach: a search on the server thread (/locate from the console) opens no reach' ($p2.Started -eq $p1.Started) "starts $($p1.Started) before, $($p2.Started) after"

  # --- the lists: what the player's dimension can hold right now
  Place-Tester $spot.Mansion[0] $spot.Mansion[1]
  $ec = Compass-List 'explorer' 'overworld'; $nc = Compass-List 'nature' 'overworld'
  Check 'A' 'list: Explorer''s Compass in the overworld (no mansion while at 0, nothing of the Nether; a village, the test''s structure)' `
        (($ec -notcontains 'minecraft:mansion') -and ($ec -notcontains 'minecraft:bastion_remnant') -and ($ec -contains 'minecraft:village_plains') -and ($ec -contains 'divinefinders:never')) `
        ("$($ec.Count) structures; mansion: $($ec -contains 'minecraft:mansion'), bastion_remnant: $($ec -contains 'minecraft:bastion_remnant'), village_plains: $($ec -contains 'minecraft:village_plains'), divinefinders:never: $($ec -contains 'divinefinders:never')")
  Check 'A' 'list: Nature''s Compass in the overworld (nothing of the Nether; the forest)' (($nc -notcontains 'minecraft:nether_wastes') -and ($nc -contains 'minecraft:forest')) `
        ("$($nc.Count) biomes; nether_wastes: $($nc -contains 'minecraft:nether_wastes'), forest: $($nc -contains 'minecraft:forest')")

  # --- what can't exist: answered at once
  $m0 = Compass 'explorer' 'minecraft:mansion' 'explorer-mansion-none' 120
  Check 'A' 'nothing: Explorer''s Compass for the mansion while it is at 0 answers at once' (($m0.State -eq 'NOT_FOUND') -and ($m0.Samples -eq 0) -and ($m0.Ms -lt 3000)) $m0.Raw
  $n0 = Compass 'nature' 'minecraft:nether_wastes' 'nature-nether-none' 120
  Check 'A' 'nothing: Nature''s Compass for a biome of the Nether, in the overworld, answers at once' (($n0.State -eq 'NOT_FOUND') -and ($n0.Samples -eq 0) -and ($n0.Ms -lt 3000)) $n0.Raw

  # --- the stage: the list sent again to who holds a compass, the mansion in it, and found
  Rcon 'item replace entity Tester weapon.mainhand with explorerscompass:explorerscompass' | Out-Null
  Start-Sleep -Seconds 1
  $asked0 = List-Asked
  $un = Rcon 'divine stage unlock woodland'
  Start-Sleep -Seconds 2
  $asked1 = List-Asked
  Check 'A' 'stage: "woodland" opens and the compass''s list is sent again to the player holding one' ($asked1 -gt $asked0) "the list was gathered $asked0 time(s) before, $asked1 after ($(Short $un 80))"
  $ec2 = Compass-List 'explorer' 'overworld-woodland'
  Check 'A' 'stage: the mansion is in the list once "woodland" is open' ($ec2 -contains 'minecraft:mansion') "$($ec2.Count) structures; mansion: $($ec2 -contains 'minecraft:mansion')"
  $m1 = Compass 'explorer' 'minecraft:mansion' 'explorer-mansion-stage'
  if (($m1.State -eq 'NOT_FOUND') -and ($m1.Samples -gt 0) -and ($m1.Ms -ge $byStop)) {
    Not-Judged 'A' 'stage: the mansion is found once "woodland" is open (its reach unlimited)' "the compass now walks for it (before the stage it looked at no spot), and the safety stop ($StopAfter s) ended the walk $($m1.Radius) blocks out: this world has no mansion that near. $($m1.Raw)"
  } else {
    Check 'A' 'stage: the mansion is found once "woodland" is open (its reach unlimited)' ($m1.State -eq 'FOUND') $m1.Raw
  }

  # --- other dimensions' lists
  Place-Tester $spot.Nether[0] $spot.Nether[1] 'minecraft:the_nether'
  $ecN = Compass-List 'explorer' 'nether'; $ncN = Compass-List 'nature' 'nether'
  Check 'A' 'list: in the Nether, its structures and biomes and none of the overworld''s' `
        (($ecN -contains 'minecraft:bastion_remnant') -and ($ecN -notcontains 'minecraft:village_plains') -and ($ncN -contains 'minecraft:nether_wastes') -and ($ncN -notcontains 'minecraft:forest')) `
        ("$($ecN.Count) structures (bastion_remnant: $($ecN -contains 'minecraft:bastion_remnant'), village_plains: $($ecN -contains 'minecraft:village_plains')); $($ncN.Count) biomes (nether_wastes: $($ncN -contains 'minecraft:nether_wastes'), forest: $($ncN -contains 'minecraft:forest'))")
  Place-Tester $spot.Plain[0] $spot.Plain[1] 'divinefinders:plain'
  $ncP = Compass-List 'nature' 'plain'
  Check 'A' 'list: in the test''s dimension, the two biomes its biome map lists' (($ncP -contains 'minecraft:plains') -and ($ncP -contains 'minecraft:mushroom_fields') -and ($ncP -notcontains 'minecraft:forest')) ("$($ncP.Count) biomes: $(($ncP | Select-Object -First 6) -join ', ')")

  # --- the safety stop: searches that can never succeed end after the design's time
  $lo = $StopAfter * 1000 * 0.9; $hi = ($StopAfter + 15) * 1000
  $t0 = Log-Count 'Nature''s Compass''s search for .* ended after .* safety stop'
  $np = Compass 'nature' 'minecraft:mushroom_fields' 'nature-never'
  Check 'A' 'time: Nature''s Compass for a biome the dimension lists but never gives ends at the safety stop, said in the log' `
        (($np.State -eq 'NOT_FOUND') -and ($np.Ms -ge $lo) -and ($np.Ms -le $hi) -and ((Log-Count 'Nature''s Compass''s search for .* ended after .* safety stop') -gt $t0)) "$($np.Raw) (the design: $StopAfter s)"
  # the player's own stop, on Nature's Compass's thread
  Compass-Start 'nature' 'minecraft:mushroom_fields'
  Start-Sleep -Seconds 3
  $busy = Threads-At-Work 'divine_patches-search'
  $st = Parse-Compass (Rcon 'testkit compass stop Tester nature')
  $idle = Wait-Until { (Threads-At-Work 'divine_patches-search').AtWork -eq 0 } 10
  Check 'A' 'compass: the player''s own stop ends Nature''s Compass''s search on its thread' (($busy.AtWork -ge 1) -and ($st.State -eq 'STOPPED') -and $idle) "while it searched: $($busy.Text); the stop: $($st.Raw); after: $((Threads-At-Work 'divine_patches-search').Text)"

  Place-Tester $spot.Never[0] $spot.Never[1]
  $t0 = Log-Count 'Explorer''s Compass''s search for .* ended after .* safety stop'
  $en = Compass 'explorer' 'divinefinders:never' 'explorer-never'
  Check 'A' 'time: Explorer''s Compass for a structure that is never placed ends at the safety stop, said in the log' `
        (($en.State -eq 'NOT_FOUND') -and ($en.Ms -ge $lo) -and ($en.Ms -le $hi) -and ((Log-Count 'Explorer''s Compass''s search for .* ended after .* safety stop') -gt $t0)) "$($en.Raw) (the design: $StopAfter s)"
  $t0 = Log-Count 'divine_worldgen: the search for .* ended after .* safety stop'
  $cn = Chest-Map 'chest-never' 'never_map' $spot.ChestNever[0] $spot.ChestNever[1]
  Check 'A' 'time: a map to a structure that is never placed ends at the safety stop, said in the log' `
        ($cn.Answered -and (-not $cn.Found) -and ($cn.Ms -ge $lo) -and ($cn.Ms -le $hi) -and ((Log-Count 'divine_worldgen: the search for .* ended after .* safety stop') -gt $t0)) `
        ("{0} (the design: $StopAfter s)" -f $(if (-not $cn.Answered) { 'no answer' } elseif ($cn.Found) { "found at $($cn.X) $($cn.Z)" } else { 'nothing found in {0:N1} s' -f ($cn.Ms / 1000) }))

  # --- a compass's search ended by another search, by the player's own stop, by the compass taken away
  Compass-Start 'explorer' 'divinefinders:never'
  Start-Sleep -Seconds 3
  $busy = Threads-At-Work 'divine_patches-search'
  $v2 = Compass 'explorer' 'minecraft:village_plains' 'explorer-second'
  $idle = Wait-Until { (Threads-At-Work 'divine_patches-search').AtWork -eq 0 } 10
  Check 'A' 'compass: a second search ends the first, and answers' (($busy.AtWork -ge 1) -and ($v2.State -eq 'FOUND') -and $idle) "the first at work: $($busy.Text); the second: $($v2.Raw); after: $((Threads-At-Work 'divine_patches-search').Text)"
  Compass-Start 'explorer' 'divinefinders:never'
  Start-Sleep -Seconds 3
  $busy = Threads-At-Work 'divine_patches-search'
  $st = Parse-Compass (Rcon 'testkit compass stop Tester explorer')
  $idle = Wait-Until { (Threads-At-Work 'divine_patches-search').AtWork -eq 0 } 10
  Check 'A' 'compass: the player''s own stop ends Explorer''s Compass''s search on its thread' (($busy.AtWork -ge 1) -and ($st.State -eq 'STOPPED') -and $idle) "while it searched: $($busy.Text); the stop: $($st.Raw); after: $((Threads-At-Work 'divine_patches-search').Text)"
  Compass-Start 'explorer' 'divinefinders:never'
  Start-Sleep -Seconds 3
  $busy = Threads-At-Work 'divine_patches-search'
  $gone0 = Log-Count 'the search ends, what it searched for is no longer wanted'
  Rcon 'clear Tester' | Out-Null
  $said = Wait-Until { (Log-Count 'the search ends, what it searched for is no longer wanted') -gt $gone0 } 10
  $idle = Wait-Until { (Threads-At-Work 'divine_patches-search').AtWork -eq 0 } 10
  Check 'A' 'compass: the compass taken away ends its search on its thread, said in the log' (($busy.AtWork -ge 1) -and $said -and $idle) "while it searched: $($busy.Text); said: $said; after: $((Threads-At-Work 'divine_patches-search').Text)"

  # --- our hooks into the two compasses and into Async Locator's map hand-over applied: only our mods change those
  # classes, Mixin exports each class it changed, and under the injection count a hook that expected to apply and
  # didn't would have stopped its class loading (D-053). These classes load only when a compass or a map is used, so
  # tools\hooked-boot.ps1 can't see them: this run uses them.
  $out = Join-Path $script:srvDir '.mixin.out\class'
  $hooked = @('com\chaosthedude\explorerscompass\items\ExplorersCompassItem.class', 'com\chaosthedude\explorerscompass\worker\StructureSearchWorker.class',
              'com\chaosthedude\explorerscompass\worker\SearchWorkerManager.class', 'com\chaosthedude\explorerscompass\util\StructureUtils.class',
              'com\chaosthedude\naturescompass\items\NaturesCompassItem.class', 'com\chaosthedude\naturescompass\util\BiomeSearchWorker.class',
              'com\chaosthedude\naturescompass\util\BiomeUtils.class', 'brightspark\asynclocator\logic\ExplorationMapFunctionLogic.class')
  $changed = @($hooked | Where-Object { Test-Path -LiteralPath (Join-Path $out $_) })
  $missing = @($hooked | Where-Object { $changed -notcontains $_ } | ForEach-Object { [IO.Path]::GetFileNameWithoutExtension($_) })
  if ($script:hookCheck -eq 'on') {
    Check 'A' 'hooks: ours into the compasses and Async Locator''s map hand-over applied, each counted (the eight classes they change)' ($changed.Count -eq $hooked.Count) ("{0} of {1} classes changed by our hooks, under Mixin's injection count{2}" -f $changed.Count, $hooked.Count, $(if ($missing.Count) { '; not changed: ' + ($missing -join ', ') } else { '' }))
  } else {
    Not-Judged 'A' 'hooks: ours into the compasses and Async Locator''s map hand-over applied, each counted' ("Mixin's injection count is off for this set of mods (another mod's hook fails it, T-23); {0} of {1} classes were changed by our hooks{2}, and each hook's own log line and the checks above show them at work" -f $changed.Count, $hooked.Count, $(if ($missing.Count) { ' (not changed: ' + ($missing -join ', ') + ')' } else { '' }))
  }

  # --- the server stops while a compass searches and a map's picture is still being worked out (T-42: the worker
  # threads held, so the picture certainly waits; the map's search itself reads land already made, and needs none)
  function Stop-With-Picture([string]$label, [int]$holdSec, [int]$dx, [string]$expect) {
    $x = $spot.ChestNear[0] + $dx; $z = $spot.ChestNear[1]
    Ready-Spot $x 300 $z
    Place-Tester $spot.Never[0] $spot.Never[1]
    Compass-Start 'explorer' 'divinefinders:never'
    Start-Sleep -Seconds 3
    $busy = Threads-At-Work 'divine_patches-search'
    $null = Wait-Idle 600
    $held = Rcon "testkit holdworkers $holdSec"
    $c = Chest-Map "chest-$label" 'near_zoom3_map' $x $z -NoWait
    $answered = Wait-Until { (Searches-Ended) -ge $c.E0 + 1 } 60
    $before = Rcon "data get block $x 300 $z Items"
    Rcon 'testkit ticks stop' | Out-Null
    $stop = Stop-Server
    Keep-Log "A-$label"
    $log = [IO.File]::ReadAllText((Join-Path $runDir "server-A-$label.log"))
    $waited = $log -match 'map picture\(s\) still waited as the server began to stop'
    $how = if ($log -match 'map picture\(s\) still waited as the server began to stop; their maps were drawn before the world is saved, (\d+) of them the game''s own way') { 'the game''s own way' } elseif ($waited) { 'from its picture' } else { 'no picture waited' }
    # every compass search that began on our threads in this start had ended when the server stopped (the compasses' own
    # log says each one that begins; our search threads' line at the stop counts the ones that ended), none was left
    # running, and the server ended by itself
    $begun = ([regex]::Matches($log, 'SearchWorker starting with')).Count + ([regex]::Matches($log, 'BiomeSearchWorker \w+: Starting search')).Count
    $ended = if ($log -match 'divine_patches: (\d+) search\(es\) of other mods ran off the server thread') { [int]$Matches[1] } else { 0 }
    $searchEnded = ($begun -ge 1) -and ($ended -eq $begun) -and ($log -notmatch 'still running \d+ ms after the server began to stop') -and ($stop.Out -notmatch 'killed')
    Check 'A' "stop ($label): the moment was made (a compass searching, the worker threads held, the map answered and still a stand-in)" (($busy.AtWork -ge 1) -and ($held -match 'holding') -and $answered -and -not (Is-Filled $before)) "$($busy.Text); $(Short ($held -replace '^testkit: ', '') 70); the map's search answered: $answered; the chest before the stop: $(Short $before 90)"
    Check 'A' "stop ($label): the server stops in time, its searches ended, the waiting map drawn $expect" (($stop.Seconds -le ($holdSec + 90)) -and $searchEnded -and ($how -eq $expect)) ("stopped in {0:N0} s{1}; the compasses' searches of this start: {2} begun, {3} ended on their threads; the waiting map: {4}" -f $stop.Seconds, $(if ($stop.Out -match 'killed') { ' (KILLED: it did not end by itself)' } else { ' by itself' }), $begun, $ended, $how)
    Boot 'A' -Keep
    Rcon 'testkit player spawn Tester' | Out-Null
    foreach ($e in @('resistance infinite 4', 'water_breathing infinite 0', 'fire_resistance infinite 0', 'saturation infinite 0')) { Rcon "effect give Tester minecraft:$e true" | Out-Null }
    $null = Wait-Until { (Rcon "execute if loaded $x 300 $z") -match 'passed' } 300
    $after = Rcon "data get block $x 300 $z Items"
    # The map is whole in the saved chest, or the chest was saved with the stand-in: Async Locator finishes a map inside
    # a chest without telling the game the chest changed, so a chunk the game had already saved while the stand-in lay
    # in it isn't saved again at the stop (which of the two is a matter of ticks). A stand-in left so is finished when
    # a player opens the chest (asynclocator_stand_ins): the test player opens it, and the map is read then.
    $saved = 'whole in the saved chest'
    if (Is-StandIn $after) {
      $saved = 'a stand-in in the saved chest, finished when the chest was opened'
      Rcon "testkit open Tester $x 300 $z" | Out-Null
      $null = Wait-Until { Is-Filled (Rcon "data get block $x 300 $z Items") } 300
      Rcon 'testkit close Tester' | Out-Null
      $after = Rcon "data get block $x 300 $z Items"
    }
    $id = Chest-Map-Id $x $z
    $print = if ($id -ge 0) { Map-Print $id } else { $null }
    Say "  after the restart ($saved): $(if ($print) { $print.Text } else { Short $after 120 })"
    [pscustomobject]@{ Filled = (Is-Filled $after); Print = $print; After = $after; How = $saved }
  }
  $A.Stop1 = Stop-With-Picture 'picture' 8 8 'from its picture'
  $null = Use-Design $genReach   # a kept world starts with the design's files as the boot placed them: the reach again
  $A.Stop2 = Stop-With-Picture 'late' 25 12 'the game''s own way'
  $end = Stop-Server
  Keep-Log 'A-end'

  # ================================================================ world B: the negative control
  if (-not $OnOnly) {
    Say '== world B (divine_patches'' four switches off: the negative control)'
    Boot 'B'
    $B = Run-Common 'B'
    $B.Zoom3 = Chest-Map 'chest-zoom3' 'near_zoom3_map' ($spot.ChestNear[0] + 8) $spot.ChestNear[1]
    $end = Stop-Server
    Keep-Log 'B-end'

    # --- the same answers in both worlds
    Check 'A+B' 'threads: a chest''s near map points at the same place in both worlds' ($A.Near.Found -and $B.Near.Found -and $A.Near.X -eq $B.Near.X -and $A.Near.Z -eq $B.Near.Z -and $A.Near.Filled -and $B.Near.Filled) "A: $($A.Near.X) $($A.Near.Z) (filled: $($A.Near.Filled)); B: $($B.Near.X) $($B.Near.Z) (filled: $($B.Near.Filled))"
    Check 'A+B' 'threads: Explorer''s Compass finds the village at the same place in both worlds' (($A.Village.State -eq 'FOUND') -and ($B.Village.State -eq 'FOUND') -and $A.Village.X -eq $B.Village.X -and $A.Village.Z -eq $B.Village.Z) "A: $($A.Village.Raw); B: $($B.Village.Raw)"
    Check 'A+B' 'threads: Nature''s Compass finds the forest at the same place in both worlds' (($A.Forest.State -eq 'FOUND') -and ($B.Forest.State -eq 'FOUND') -and $A.Forest.X -eq $B.Forest.X -and $A.Forest.Z -eq $B.Forest.Z) "A: $($A.Forest.Raw); B: $($B.Forest.Raw)"
    # --- the maps' pictures, colour for colour
    foreach ($m in @(@('near', $A.Near.Print, $B.Near.Print), @('middling', $A.Mid.Print, $B.Mid.Print), @('near, zoomed out, drawn as the server stopped', $A.Stop1.Print, $B.Zoom3.Print), @('near, zoomed out, drawn the game''s own way as the server stopped', $A.Stop2.Print, $B.Zoom3.Print))) {
      $pa = $m[1]; $pb = $m[2]
      $same = $pa -and $pb -and ($pa.Picture -eq $pb.Picture) -and ($pa.Picture -ne '') -and ($pa.Coloured -eq $pb.Coloured) -and ($pa.X -eq $pb.X) -and ($pa.Z -eq $pb.Z) -and ($pa.Scale -eq $pb.Scale)
      $seen = "A: $(if ($pa) { $pa.Text } else { 'no map' }); B: $(if ($pb) { $pb.Text } else { 'no map' })"
      if ($same -and ($pa.Coloured -eq 0)) {
        # The game draws water's outline and leaves land blank: a map of land alone is empty in both worlds, and two
        # empty pictures can't tell a picture drawn from none drawn (said, not passed: T-18)
        Not-Judged 'A+B' "picture: the $($m[0]) map's picture is the same in both worlds" "both are empty: no water around this target in this world, so there was nothing to draw. $seen"
      } else {
        Check 'A+B' "picture: the $($m[0]) map's picture is the same in both worlds" ([bool]$same) $seen
      }
    }
    Check 'A' 'stop: after the restart both maps left waiting are whole maps' ($A.Stop1.Filled -and $A.Stop2.Filled) "drawn from its picture: $($A.Stop1.Filled) ($($A.Stop1.How)); drawn the game's own way: $($A.Stop2.Filled) ($($A.Stop2.How))"

    # --- the server thread's time: next to none with the fixes, plain without (the fault each fix removes)
    $landA = Work-Ms $A.Near.T 'land for a search off the server thread'; $landB = Work-Ms $B.Near.T 'land for a search off the server thread'
    if ($landB -ge 100) { Check 'A+B' 'land: the server thread no longer waits for the land a map''s search asks for' (($landA -le [Math]::Max(40, 0.15 * $landB)) -and ($A.Near.T.longestMs -lt [Math]::Max(120, 0.5 * $B.Near.T.longestMs))) ("server thread's time in it: A {0:N0} ms, B {1:N0} ms; A: {2}; B: {3}" -f $landA, $landB, (Ticks-Text $A.Near.T), (Ticks-Text $B.Near.T)) }
    else { Not-Judged 'A+B' 'land: the server thread no longer waits for the land a map''s search asks for' ("in world B the server thread spent only {0:N0} ms in it for this map: the fault did not show here" -f $landB) }
    $picA = (Work-Ms $A.Near.T 'a map''s picture') + (Work-Ms $A.Mid.T 'a map''s picture'); $picB = (Work-Ms $B.Near.T 'a map''s picture') + (Work-Ms $B.Mid.T 'a map''s picture')
    if ($picB -ge 100) { Check 'A+B' 'picture: the server thread no longer works a map''s picture out' ($picA -le [Math]::Max(40, 0.15 * $picB)) ("server thread's time in two maps' pictures: A {0:N0} ms, B {1:N0} ms" -f $picA, $picB) }
    else { Not-Judged 'A+B' 'picture: the server thread no longer works a map''s picture out' ("in world B the server thread spent only {0:N0} ms in two maps' pictures: the fault did not show here" -f $picB) }
    $ecA = (Work-Ms $A.Village.T 'Explorer''s Compass: land*') + (Work-Ms $A.Village.T 'Explorer''s Compass: checking*') + (Work-Ms $A.Village.T 'Explorer''s Compass: its loop')
    $ecB = (Work-Ms $B.Village.T 'Explorer''s Compass: land*') + (Work-Ms $B.Village.T 'Explorer''s Compass: checking*') + (Work-Ms $B.Village.T 'Explorer''s Compass: its loop')
    if ($ecB -ge 100) { Check 'A+B' 'compass: Explorer''s Compass no longer searches on the server thread' (($ecA -le [Math]::Max(20, 0.05 * $ecB)) -and ($A.Village.T.longestMs -lt [Math]::Max(120, 0.5 * $B.Village.T.longestMs))) ("server thread's time in its search: A {0:N0} ms, B {1:N0} ms; A: {2}; B: {3}" -f $ecA, $ecB, (Ticks-Text $A.Village.T), (Ticks-Text $B.Village.T)) }
    else { Not-Judged 'A+B' 'compass: Explorer''s Compass no longer searches on the server thread' ("in world B the server thread spent only {0:N0} ms in this search: the fault did not show here" -f $ecB) }
    $ncA = (Work-Ms $A.Mushroom0.T 'Nature''s Compass: sampling*') + (Work-Ms $A.Mushroom0.T 'Nature''s Compass: its loop')
    $ncB = (Work-Ms $B.Mushroom0.T 'Nature''s Compass: sampling*') + (Work-Ms $B.Mushroom0.T 'Nature''s Compass: its loop')
    if ($ncB -ge 15) { Check 'A+B' 'compass: Nature''s Compass no longer searches on the server thread' ($ncA -le [Math]::Max(4, 0.1 * $ncB)) ("server thread's time in its search (600 points): A {0:N0} ms, B {1:N0} ms" -f $ncA, $ncB) }
    else { Not-Judged 'A+B' 'compass: Nature''s Compass no longer searches on the server thread' ("in world B the server thread spent only {0:N0} ms in this search: the fault did not show here" -f $ncB) }
    # --- on the server thread every finder keeps its own limit, whatever the design says
    Check 'B' 'reach: a compass searching on the server thread keeps its own limit (the far structure, the far biome)' (($B.Far1.State -eq 'NOT_FOUND') -and ($B.Mushroom1.State -eq 'NOT_FOUND')) "with the design's reach: Explorer's Compass $($B.Far1.Raw); Nature's Compass $($B.Mushroom1.Raw)"
  }
} finally {
  # no test server left behind (T-19), whatever ended the run
  Rcon-Close
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  foreach ($w in @('a', 'b')) { try { & $server -Name "ft-$Name-$w" -Stop *>&1 | Out-Null } catch { } }
  $ErrorActionPreference = $old
}

# ---------------------------------------------------------------- the report
$fails = @($checks | Where-Object { $_.Verdict -eq 'FAIL' }).Count
$notJudged = @($checks | Where-Object { $_.Verdict -eq 'not judged' }).Count
$L.Add("# The finders test: $Name"); $L.Add('')
$L.Add("Generated by ``tools\finders-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). $setting, with our shipping mods and the test kit ($built), seed ``divine``, the server given $Memory; the design ``docs/progression/test-design-finders-reach.yaml`` (the far structure: ``$farStructure``; a search whose reach is set ends after $StopAfter s), the datapacks ``tests/finders/divinefinders`` and ``tests/finders/divinefinderstest``, Nature's Compass set to give up after 600 points.")
$L.Add('')
$L.Add("**Result: $(if ($fails) { "FAIL ($fails of $($checks.Count))" } else { 'PASS' })**$(if ($notJudged) { ", $notJudged not judged" }). World A: the fixes on. World B: ``divine_patches``' four switches for this work off ($($switches -join ', ')): the negative control.")
$L.Add('')
$L.Add('| world | check | verdict | what was seen |'); $L.Add('|---|---|---|---|')
foreach ($c in $checks) { $L.Add(("| {0} | {1} | {2} | {3} |" -f $c.World, ($c.What -replace '\|', '/'), $(if ($c.Verdict -eq 'PASS') { 'PASS' } elseif ($c.Verdict -eq 'FAIL') { '**FAIL**' } else { 'not judged' }), ((Short $c.Detail 600) -replace '\|', '/'))) }
$L.Add('')
$L.Add('The tick records, the compasses'' lists and the servers'' logs: `.cache\finders-test\' + $Name + '\`.')
$report = Join-Path $ws "analysis\worldgen\finders-test-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Say "report: $report"
Say "RESULT: $(if ($fails) { "FAIL ($fails of $($checks.Count) checks)" } else { "PASS ($($checks.Count) checks$(if ($notJudged) { ", $notJudged not judged" }))" })"
exit $(if ($fails) { 1 } else { 0 })
