<#
.SYNOPSIS
  The background search test (D-081 step 3; Async Locator with divine_patches' fixes, docs/mods/async-locator.md):
  map searches run off the server thread, and nothing breaks for it.
.DESCRIPTION
  Vanilla with our shipping mods, the test kit and Async Locator (or an instance's mods with -Instance), seed divine,
  the design docs\progression\test-design-search.yaml (the mansion at 0 until a stage, the desert pyramid rare: a far
  map search), the datapack tests\background-search\divinetest (a stick named by its loot table; a chest map to a
  desert pyramid, named; one to a Nether fortress). Chest loot is made as when a player opens the chest: a hopper or a
  comparator reads it. The game is started with the structure tables' witness on
  (-Ddivine.patches.structureTablesWitness=true). The test player is kept alive (resistance, water breathing).
  World A, the fixes on (divine_patches' six search switches on; Async Locator's settings as the pack sets them,
  pack\defaultconfigs\asynclocator-server.toml):
    1. names: a loot table's name stays on the item (asynclocator_loot_names);
    2. an eye of ender used in the Nether is kept, as in vanilla (the pack's setting eyeOfEnderEnabled = false);
    3. a level-3 cartographer while the mansion can't exist offers no map trade (removeMerchantInvalidMapOffer = true);
       a level-2 one gets its monument map, filled (Async Locator's own path still works);
    4. a chest map pulled into a hopper while its search runs (a copy): filled when a player opens the hopper;
    5. a chest map given by /loot (a copy): filled in the player's inventory;
    6. new land generated while far map searches run on Async Locator's thread: the witness, read when the server
       stops, must count table operations and no overlap (minecraft_search_tables_lock);
    7. the server stopped while map searches run and wait: a far search (mid-way at the stop where searches are slow),
       then a chest's map and a cartographer's trade waiting behind the test kit's hold on Async Locator's thread
       (testkit holdsearches stopping: so they wait however fast a search is). It stops in time, and says the searches
       stopped (minecraft_search_stops_with_server);
    8. after a restart (the world kept): that chest's map and that cartographer's trade, still waiting, are filled when
       a player opens the chest and trades (asynclocator_stand_ins).
  Every chunk is forced to stay loaded once only: a repeated forceload clears the game's mark that its list of forced
  chunks changed, and the list isn't saved (ServerLevel.setChunkForced).
  World B, the negative control (T-15): the six switches off and Async Locator's own settings; the same steps must
  show each fault: the name dropped, the eye lost, a crossed-out map trade, the copies left waiting, overlaps in the
  tables (when the timing shows them: else "not judged"), the server killed at stop, the maps waiting after the restart.
  World C, steps 7 and 8 only: every fix on but minecraft_search_stops_with_server. A chest's map to a structure that
  can't be in the overworld (the Nether's fortress), held until the server has stopped (testkit holdsearches stopped):
  its search then answers "nothing" at once, before any spot, and the stopped game hands the answer back on Async
  Locator's own thread. It must be left alone
  (said in the log), the chest's map saved whole (still waiting, no map made into it), and answered after the restart
  when the chest is opened (the loot's empty map, as the game gives).
  Report: analysis\worldgen\background-<Name>.md. Exit 0 = PASS.
.EXAMPLE
  tools\background-search-test.ps1
.EXAMPLE
  tools\background-search-test.ps1 -Name old -Instance "..\Eyes of Divine (Copy)" -Memory 5G -OnOnly
#>
param(
  [string]$Name = 'background',
  [string]$Jars,          # our mods' jars (and divine_tools) from this folder instead of building them
  [string]$AsyncLocator,  # Async Locator's jar
  [string]$Instance,      # an instance folder: its mods (client-only jars left out) and settings, instead of vanilla
  [string]$Memory = '4G',
  [switch]$OnOnly,        # world A only (no negative control)
  [int]$Searches = 16,    # far map searches started while new land is made (step 6), at most 16
  [int]$Land = 14         # the radius in chunks of the land made then (14: 841 chunks)
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$runDir = Join-Path $ws ".cache\background-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
$design = Join-Path $ws 'docs\progression\test-design-search.yaml'
$datapack = Join-Path $ws 'tests\background-search\divinetest'
$alSettings = Join-Path $ws 'pack\defaultconfigs\asynclocator-server.toml'   # the pack's own file: what ships is what is tested
if (-not $AsyncLocator) { $AsyncLocator = Join-Path $ws '.cache\eval\search-mods\instance\mods\async-locator-forge-1.20-1.3.0.jar' }
$AsyncLocator = (Resolve-Path -LiteralPath $AsyncLocator).Path
# every fix that touches a search off the server thread: world A has them all on, world B all off (the game and Async Locator as they are)
$switches = @('asynclocator_loot_names', 'asynclocator_stand_ins', 'minecraft_search_tables_lock', 'minecraft_search_stops_with_server', 'minecraft_search_land_without_waiting', 'minecraft_map_picture_off_thread')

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

# ---------------------------------------------------------------- one RCON connection per server start
$script:client = $null; $script:stream = $null; $script:srv = $null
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
  $password = (Get-Content -LiteralPath (Join-Path $ws ".cache\servers\$script:srv\rcon.secret") -Raw).Trim()
  $script:client = New-Object Net.Sockets.TcpClient('127.0.0.1', 25576)
  $script:stream = $script:client.GetStream(); $script:stream.ReadTimeout = 600000
  Rcon-Send 1 3 $password; if ((Rcon-Recv).Id -eq -1) { throw 'RCON authentication failed' }
}
# A command's whole answer: the server cuts one longer than 4096 bytes into several packets, and a reader that takes
# one packet per command then reads every later answer one command late (T-46). Once the first packet is in, a request
# of a kind the server doesn't know is sent, and every packet before the answer to that one belongs to the command.
# (Only then: the server takes one request per read, and two arriving together end the connection.)
function Rcon-Ask([string]$cmd) {
  Rcon-Send 2 2 $cmd
  $p = Rcon-Recv
  $all = New-Object Text.StringBuilder; [void]$all.Append($p.Body)
  try {
    Rcon-Send 3 100 ''
    while ($true) { $p = Rcon-Recv; if ($p.Id -ne 2) { break }; [void]$all.Append($p.Body) }
  } catch { try { $script:client.Close() } catch { } }   # the command has run and its answer's start is in: it is not sent a second time
  $all.ToString()
}
function Rcon([string]$cmd) {
  try { Rcon-Ask $cmd }
  catch { try { $script:client.Close() } catch { }; Rcon-Open; Rcon-Ask $cmd }
}
function Short([string]$s, [int]$max = 160) { $s = ($s -replace '\s+', ' ').Trim(); if ($s.Length -gt $max) { $s.Substring(0, $max) + '...' } else { $s } }
function Log-Text { $f = Join-Path $ws ".cache\servers\$script:srv\logs\latest.log"; if (-not (Test-Path -LiteralPath $f)) { return '' }; $fs = [IO.File]::Open($f, 'Open', 'Read', 'ReadWrite'); try { (New-Object IO.StreamReader($fs)).ReadToEnd() } finally { $fs.Close() } }
function Log-Count([string]$pattern) { ([regex]::Matches((Log-Text), $pattern)).Count }
# Async Locator's own log: a search begins ("Trying to locate") and ends ("Found ... (took" / "No ... found (took")
function Searches-Begun { Log-Count 'Async Locator -> Trying to locate' }
function Searches-Ended { Log-Count 'Async Locator -> (Found .* \(took|No .* found \(took)' }
function Wait-Until([scriptblock]$cond, [int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec)
  while ((Get-Date) -lt $deadline) { if (& $cond) { return $true }; Start-Sleep -Milliseconds 500 }
  return [bool](& $cond)
}
# Async Locator searches one at a time: idle when every search begun has ended, for 3 s on end (a search just asked
# for starts within milliseconds). With many mods a search takes a minute, and steps must not read each other's.
function Wait-Idle([int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec); $since = $null
  while ((Get-Date) -lt $deadline) {
    if ((Searches-Begun) -eq (Searches-Ended)) { if (-not $since) { $since = Get-Date } elseif (((Get-Date) - $since).TotalSeconds -ge 3) { return $true } }
    else { $since = $null }
    Start-Sleep -Milliseconds 500
  }
  $false
}
# How Async Locator's search for this structure tag from around x z went: 'none' (never begun), 'running', 'found' or
# 'nothing'. Its one thread logs each search's start and then its own answer, so the answer is the next one logged.
function Search-Result([string]$tag, [int]$x, [int]$z) {
  $ms = [regex]::Matches((Log-Text), 'Async Locator -> (?:Trying to locate TagKey\[[^\]]*/ ([^\]]+)\] in [^\r\n]* around BlockPos\{x=(-?\d+), y=-?\d+, z=(-?\d+)\}|(Found) TagKey\[|No TagKey\[[^\]]*\] found)')
  for ($i = 0; $i -lt $ms.Count; $i++) {
    $m = $ms[$i]
    if ($m.Groups[1].Value -eq $tag -and [int]$m.Groups[2].Value -eq $x -and [int]$m.Groups[3].Value -eq $z) {
      for ($j = $i + 1; $j -lt $ms.Count; $j++) {
        if ($ms[$j].Groups[1].Success) { return 'unanswered' }   # the next search began: this one ended with no answer (stopped)
        if ($ms[$j].Groups[4].Success) { return 'found' } else { return 'nothing' }
      }
      return 'running'
    }
  }
  'none'
}
function Save-Log([string]$label) { $f = Join-Path $ws ".cache\servers\$script:srv\logs\latest.log"; if (Test-Path -LiteralPath $f) { Copy-Item -LiteralPath $f -Destination (Join-Path $runDir "$script:srv-$label.log") -Force } }

$checks = New-Object System.Collections.Generic.List[object]
function Check([string]$world, [string]$what, $ok, [string]$detail) {
  # $ok: $true, $false, or $null (not judged, T-18)
  $checks.Add([pscustomobject]@{ World = $world; What = $what; Ok = $ok; Detail = $detail })
  $word = if ($null -eq $ok) { 'NOT JUDGED' } elseif ($ok) { 'PASS' } else { 'FAIL' }
  Write-Output ("   {0} {1}: {2}" -f $word, $what, $detail) | Out-Host
}

# ---------------------------------------------------------------- what an item holds, from the game's own SNBT
function Is-StandIn([string]$snbt) { $snbt -match 'asynclocator\.locating' }
function Is-Filled([string]$snbt) { ($snbt -match 'filled_map') -and ($snbt -match '\bmap: \d+') -and -not (Is-StandIn $snbt) }

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

if ($Jars) {
  $ours = @(Get-ChildItem -LiteralPath $Jars -Filter *.jar -File | Where-Object { $_.Name -match '^divine_(stage|unlocks|worldgen|patches|tools)-' } | ForEach-Object { $_.FullName })
  if ($ours.Count -ne 5) { throw "-Jars: expected our four shipping mods' jars and divine_tools' in $Jars, found $($ours.Count)" }
  $built = "from $(Split-Path -Leaf $Jars)"
} else {
  Write-Output '== our mods (divine_stage first: the others compile against it) and the test kit'
  $ours = @((Build 'divine_stage'), (Build 'divine_unlocks'), (Build 'divine_worldgen'), (Build 'divine_patches'), (Build 'divine_tools'))
  $built = 'this build'
}
$gen = Join-Path $runDir 'generated'
if ($Instance) {
  # YUNG's Better Desert Temples switches vanilla's desert pyramid off in code: the far map's tag points at its temple
  # there too (tests\background-search), made as rare as the pyramid by a copy of the design
  $text = [IO.File]::ReadAllText($design, $utf8)
  $design = Join-Path $runDir 'design-instance.yaml'
  [IO.File]::WriteAllText($design, ($text -replace '(?m)^structures:\r?\n', "structures:`n  betterdeserttemples:desert_temple: 0.02`n"), $utf8)
}
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $design $gen }
if ($r.Code -ne 0) { throw "the design has errors:`n$($r.Out)" }
$cfg = @((Join-Path $gen 'config\divine_stage.json'), (Join-Path $gen 'config\divine_worldgen.json'))
$patchesOn = Join-Path $runDir 'on\divine_patches.json'; $patchesOff = Join-Path $runDir 'off\divine_patches.json'; $patchesLate = Join-Path $runDir 'late\divine_patches.json'
New-Item -ItemType Directory -Force -Path (Split-Path $patchesOn), (Split-Path $patchesOff), (Split-Path $patchesLate) | Out-Null
[IO.File]::WriteAllText($patchesOn, '{ "fixes": { ' + (($switches | ForEach-Object { "`"$_`": true" }) -join ', ') + ' } }', $utf8)
[IO.File]::WriteAllText($patchesOff, '{ "fixes": { ' + (($switches | ForEach-Object { "`"$_`": false" }) -join ', ') + ' } }', $utf8)
# world C: every fix on but the one that stops a search with its server, so a search runs on after the server stops
# and Async Locator's answer comes back then, off the server thread (what asynclocator_stand_ins leaves alone)
[IO.File]::WriteAllText($patchesLate, '{ "fixes": { ' + (($switches | ForEach-Object { "`"$_`": $(if ($_ -eq 'minecraft_search_stops_with_server') { 'false' } else { 'true' })" }) -join ', ') + ' } }', $utf8)

if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $sidesDir = Join-Path $runDir 'sides'
  $sr = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesDir }
  if ($sr.Code -ne 0) { throw "Sides.java failed:`n$($sr.Out)" }
  $clientJars = @((Get-Content -LiteralPath (Join-Path $sidesDir 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json) | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $modsFrom = Join-Path $inst 'mods'
  $setting = "the old instance's mods and settings ($(Split-Path -Leaf $inst), client-only jars left out)"
} else {
  $modsFrom = Join-Path $runDir 'no-mods'; New-Item -ItemType Directory -Force -Path $modsFrom | Out-Null
  $clientJars = @()
  $setting = 'vanilla 1.20.1'
}

function Boot([string]$world, [switch]$Keep) {
  $extraCfg = @($cfg) + @($(switch ($world) { 'A' { $patchesOn; $alSettings } 'C' { $patchesLate; $alSettings } default { $patchesOff } }))
  $boot = @{ Name = $script:srv; ModsFrom = $modsFrom; ExtraMods = @($ours + $AsyncLocator); ExtraConfig = $extraCfg; KeepRunning = $true; Memory = $Memory
             JvmArgs = @('-Ddivine.patches.structureTablesWitness=true', '-Dmixin.debug.export=true'); TimeoutSec = 1800 }
  if ($clientJars.Count) { $boot.ExcludeJars = $clientJars }
  if ($Instance) { $boot.ConfigFrom = $inst }
  if ($Keep) { $boot.KeepWorld = $true }
  $r = Invoke-Native { & $server @boot }
  ($r.Out -split "`n" | Where-Object { $_ -match 'hook check|RESULT|ERROR/FATAL' }) | ForEach-Object { "   boot> $_" } | Out-Host
  if ($r.Code -ne 0) { & $server -Name $script:srv -Stop | Out-Null; throw "the server $script:srv did not boot" }
  $script:forced = @{}   # this start's own forceloads (Force); a kept world's come back by themselves
  # whether Mixin's injection count was on for this start (server.ps1 starts again without it when another mod's own
  # hook fails it, T-23: the old instance's ModernFix)
  $script:hookCheck = if ($r.Out -match 'hook check: on') { 'on' } else { 'off' }
  Rcon-Open
}
function Stop-Timed {
  # server.ps1 stops the server and waits 90 s, then kills it and says so (Write-Host: every stream is taken here)
  try { $script:client.Close() } catch { }
  $t = Get-Date
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = (& $server -Name $script:srv -Stop *>&1 | ForEach-Object { "$_" }) -join ' ' } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Sec = ((Get-Date) - $t).TotalSeconds; Killed = ($o -match 'did not stop in time') }
}
# A chunk forced to stay loaded, once per start. The game marks its list of forced chunks as changed only when a forceload
# adds or removes one: adding a chunk already forced clears that mark (ServerLevel.setChunkForced: setDirty(flag)), and
# the chunks forced since the last save are then not saved with the world (seen 2026-12-21: after the restart the step's
# chest and villager weren't loaded, their chunks gone from the list).
$script:forced = @{}
function Force([int]$x, [int]$z) {
  $key = '{0} {1}' -f [Math]::Floor($x / 16), [Math]::Floor($z / 16)
  if ($script:forced.ContainsKey($key)) { return }
  $script:forced[$key] = $true
  Rcon "forceload add $x $z" | Out-Null
}
# The test player kept alive (a fall into water, lava in the Nether): a dead player isn't ticked, so what it carries is no
# longer met (seen 2026-12-21 in the old instance: it drowned before the /loot step)
function Protect-Tester {
  foreach ($e in @('resistance infinite 4', 'water_breathing infinite 0', 'fire_resistance infinite 0', 'saturation infinite 0')) { Rcon "effect give Tester minecraft:$e true" | Out-Null }
}
# A chest with a map's loot table (the far map's unless said), its loot made at once by a comparator reading it (the land
# forced to stay loaded)
function Far-Chest([int]$x, [int]$z, [string]$table = 'divinetest:far_map') {
  Force $x $z
  Rcon "setblock $x 300 $z chest{LootTable:`"$table`"}" | Out-Null
  Rcon "setblock $($x+1) 299 $z stone" | Out-Null
  Rcon "setblock $($x+1) 300 $z comparator[facing=west]" | Out-Null
  Rcon "setblock $($x+1) 300 $($z+1) stone" | Out-Null
}
function Block-Items([int]$x, [int]$y, [int]$z) { Rcon "data get block $x $y $z Items" }
# A spot ready for the test: its chunk forced to stay loaded, and its entities there too. With many mods the entities
# of a chunk just loaded show up seconds after the chunk: a villager summoned before is not found when read, and its
# offers are made only at a later read. A marker summoned there must be found first.
function Ready-Spot([int]$x, [int]$y, [int]$z) {
  Force $x $z
  $null = Wait-Until { (Rcon "execute if loaded $x $y $z") -match 'passed' } 300
  Rcon "summon marker $x $y $z {Tags:[`"divine_ready`"]}" | Out-Null
  $ok = Wait-Until { (Rcon 'data get entity @e[type=marker,tag=divine_ready,limit=1] Pos') -notmatch 'No entity' } 300
  Rcon 'kill @e[type=marker,tag=divine_ready]' | Out-Null
  if (-not $ok) { Write-Output "   (the spot $x $y $z never showed its entities)" | Out-Host }
}
function Platform([int]$x, [int]$y, [int]$z) { Rcon "fill $($x-1) $($y-1) $($z+2) $($x+1) $($y-1) $($z+4) stone" | Out-Null; Rcon "testkit tp Tester $x $y $($z+3)" | Out-Null }
function Map-Trade([string]$offers, [string]$named) {
  # a map trade among a villager's offers, as SNBT ({...sell: {id: "minecraft:filled_map", ...}...}): the first, or the
  # first that mentions -named (its map's name, or a stand-in's record of it); '' if none
  foreach ($m in [regex]::Matches($offers, 'sell: \{[^{}]*id: "minecraft:filled_map"(?:[^{}]|\{(?:[^{}]|\{(?:[^{}]|\{[^{}]*\})*\})*\})*\}')) {
    if (-not $named -or $m.Value.Contains($named)) { return $m.Value }
  }
  ''
}
function Villager-Offers([int]$x, [int]$y, [int]$z) { Rcon "data get entity @e[type=villager,limit=1,sort=nearest,x=$x,y=$y,z=$z,distance=..4] Offers.Recipes" }

# ---------------------------------------------------------------- one world: the fixes on (A), off (B), all but the stop (C)
# Each check reads as the fix's claim in worlds A and C; in world B the same check passes when the fault shows (T-15).
function Expect([string]$world, [string]$what, [bool]$fixed, [string]$detail) {
  if ($world -ne 'B') { Check $world $what $fixed $detail } else { Check $world "without the fixes, the fault shows: $what" (-not $fixed) $detail }
}

function Run-World([string]$world) {
  $on = $world -eq 'A'
  $late = $world -eq 'C'   # only steps 7 and 8: Async Locator's answer comes back while the server stops
  $script:srv = "bg-$Name-$($world.ToLower())"
  $script:tablesSearches = 0; $witness = 'not counted'; $waits = 'not counted'
  Write-Output "== world $world ($(switch ($world) { 'A' { 'the fixes on' } 'B' { 'the fixes off: the negative control' } default { 'every fix on but minecraft_search_stops_with_server' } }))"
  $exported = Join-Path $ws ".cache\servers\$script:srv\.mixin.out"
  if (Test-Path -LiteralPath $exported) { Remove-Item -LiteralPath $exported -Recurse -Force }   # T-30: an earlier run's classes
  Boot $world
  Copy-Item -Recurse -Force $datapack (Join-Path $ws ".cache\servers\$script:srv\world\datapacks\divinetest")
  Rcon 'reload' | Out-Null   # a reload runs alongside the server: seconds on vanilla, longer with many mods
  if (-not (Wait-Until { (Rcon 'datapack list enabled') -match 'divinetest' } 300)) { throw 'the test datapack did not load' }
  Rcon 'testkit player spawn Tester' | Out-Null
  Protect-Tester
  Rcon 'gamerule doMobSpawning false' | Out-Null
  if (-not $late) {
  # the steps' spots around 0 0, loaded wherever the world's spawn is
  Ready-Spot 0 200 0; Ready-Spot 6 200 6; Ready-Spot -6 200 -6
  # 1. names
  Rcon 'kill @e[type=item]' | Out-Null
  Rcon 'loot spawn 0 200 0 loot divinetest:named' | Out-Null
  $null = Wait-Until { (Rcon 'data get entity @e[type=item,limit=1,sort=nearest,x=0,y=200,z=0] Item') -notmatch 'No entity' } 30
  $stick = Rcon 'data get entity @e[type=item,limit=1,sort=nearest,x=0,y=200,z=0] Item'
  $named = $stick -match 'Named by loot'
  Expect $world 'a loot table names an item' $named ("the stick {0}: {1}" -f $(if ($named) { 'named' } else { 'unnamed' }), (Short $stick 120))

  # 2. an eye of ender used in the Nether (no stronghold there): vanilla neither throws nor spends it
  Rcon 'testkit tp Tester 0 100 0 minecraft:the_nether' | Out-Null
  Rcon 'clear Tester' | Out-Null
  Rcon 'testkit give Tester minecraft:ender_eye 1' | Out-Null
  $used = Rcon 'testkit use Tester'
  Start-Sleep -Seconds 3
  $inv = Rcon 'testkit inventory Tester'
  Expect $world 'an eye of ender used in the Nether is kept, as in vanilla' ($inv -match 'minecraft:ender_eye=1') ("{0}; then {1}" -f (Short $used 80), (Short $inv 80))
  Rcon 'clear Tester' | Out-Null
  Rcon 'fill -2 199 -2 2 199 2 stone' | Out-Null   # the floor first: a player falls from the moment it arrives
  Rcon 'testkit tp Tester 0 200 0 minecraft:overworld' | Out-Null

  # 3. cartographers at the spawn: level 3 (its mansion map: the mansion can't exist yet), and level 2 (monuments).
  # Which trades a villager picks, and what a map tag holds, depend on the mods: each check is judged only when its map
  # trade was picked and its search answered as the check needs (the mansion's tag can hold other mods' structures)
  Rcon 'kill @e[type=villager]' | Out-Null
  $null = Wait-Idle 900
  Rcon 'summon villager 6 200 6 {VillagerData:{profession:"minecraft:cartographer",level:3,type:"minecraft:plains"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}' | Out-Null
  Rcon 'summon villager -6 200 -6 {VillagerData:{profession:"minecraft:cartographer",level:2,type:"minecraft:plains"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}' | Out-Null
  # reading a villager's data makes its offers, and their searches start: read each once it is found
  $null = Wait-Until { (Villager-Offers 6 200 6) -match 'Recipes|sell|\[\]' } 60
  $null = Wait-Until { (Villager-Offers -6 200 -6) -match 'Recipes|sell|\[\]' } 60
  Start-Sleep -Seconds 2
  $null = Wait-Idle 1200
  Start-Sleep -Seconds 1
  $o3 = Villager-Offers 6 200 6
  $r3 = Search-Result 'minecraft:on_woodland_explorer_maps' 6 6
  if ($r3 -ne 'nothing') { Check $world 'a level-3 cartographer while the mansion can''t exist offers no map trade, as in vanilla' $null $(if ($r3 -eq 'none') { 'its mansion map trade was not picked' } else { "its mansion map's search answered '$r3' (the tag holds other structures in this set of mods)" }) }
  elseif ($on) { Check $world 'a level-3 cartographer while the mansion can''t exist offers no map trade, as in vanilla' (-not $o3.Contains('filled_map.mansion') -and -not (Is-StandIn $o3)) $(if ($o3.Contains('filled_map.mansion') -or (Is-StandIn $o3)) { 'a map trade: ' + (Short (Map-Trade $o3) 110) } else { 'no mansion map trade' }) }
  else { Check $world 'without the fixes, the fault shows: a level-3 cartographer while the mansion can''t exist offers no map trade, as in vanilla' (Is-StandIn $o3) $(if (Is-StandIn $o3) { 'a crossed-out trade holding a stand-in: ' + (Short (Map-Trade $o3) 100) } else { 'no stand-in trade' }) }
  $r2 = Search-Result 'minecraft:on_ocean_explorer_maps' -6 -6
  $t2 = Map-Trade (Villager-Offers -6 200 -6) 'filled_map.monument'
  if ($r2 -ne 'found') { Check $world 'a level-2 cartographer gets its monument map, filled (Async Locator''s own path)' $null $(if ($r2 -eq 'none') { 'its monument map trade was not picked' } else { "its search answered '$r2'" }) }
  else { Check $world 'a level-2 cartographer gets its monument map, filled (Async Locator''s own path)' (Is-Filled $t2) $(if ($t2) { Short $t2 120 } else { 'no monument map trade' }) }

  # 4. a chest map pulled into a hopper while its search runs: the hopper holds a copy
  $hx = -24000; $hz = 24000
  Force $hx $hz
  $null = Wait-Idle 900
  Rcon "setblock $hx 300 $hz hopper" | Out-Null
  Rcon "setblock $hx 301 $hz chest{LootTable:`"divinetest:far_map`"}" | Out-Null
  $null = Wait-Until { (Block-Items $hx 300 $hz) -match 'filled_map' } 30
  $null = Wait-Until { (Search-Result 'divinetest:pyramid' $hx $hz) -notin @('none', 'running') } 900   # the original's answer came back
  Start-Sleep -Seconds 2
  $inHopper = Block-Items $hx 300 $hz
  Platform $hx 300 $hz
  Rcon "testkit open Tester $hx 300 $hz" | Out-Null
  $null = Wait-Until { Is-Filled (Block-Items $hx 300 $hz) } 60
  $after = Block-Items $hx 300 $hz
  if (-not (Is-StandIn $inHopper)) { Check $world 'a chest map copied into a hopper while it searched' $null ("the hopper's map was not left waiting (no copy made): " + (Short $inHopper 100)) }
  else { Expect $world 'a chest map copied into a hopper while it searched is filled when the hopper is opened' ((Is-Filled $after) -and ($after -match 'Pyramid map')) (Short $after 140) }
  Rcon 'testkit close Tester' | Out-Null

  # 5. a chest map given by /loot: the inventory gets a copy
  Rcon 'testkit tp Tester 0 200 0' | Out-Null
  Rcon 'clear Tester' | Out-Null
  $null = Wait-Idle 900
  $e0 = Searches-Ended
  Rcon 'loot give Tester loot divinetest:far_map' | Out-Null
  $null = Wait-Until { (Searches-Ended) -ge $e0 + 1 } 900   # Async Locator was idle: the next answer is this map's
  # the inventory is met every second; making the map's picture can hold the server several seconds with many mods
  $null = Wait-Until { Is-Filled (Rcon 'data get entity Tester Inventory') } 120
  $carried = Rcon 'data get entity Tester Inventory'
  $health = Rcon 'data get entity Tester Health'
  if ($health -match ': 0(\.0)?f') { Check $world 'a chest map given by /loot (a copy) is filled in the inventory' $null ('the test player is dead, so what it carries is not met: ' + (Short $health 60)) }
  else { Expect $world 'a chest map given by /loot (a copy) is filled in the inventory' ((Is-Filled $carried) -and ($carried -match 'Pyramid map')) (Short $carried 140) }
  Rcon 'clear Tester' | Out-Null

  # 6. new land made on the server thread while far map searches run on Async Locator's thread (the witness counts)
  $places = @(@(24000, -24000), @(-24000, -24000), @(28000, 12000), @(-12000, 28000), @(12000, -28000), @(-28000, -12000), @(20000, 20000), @(-20000, 4000),
              @(4000, -20000), @(-4000, 20000), @(16000, -12000), @(-16000, 12000), @(30000, 2000), @(-30000, -2000), @(2000, 30000), @(-2000, -30000))
  $e0 = Searches-Ended
  $surveyFile = Join-Path $ws ".cache\servers\$script:srv\divine_worldgen\survey-wit.json"
  if (Test-Path -LiteralPath $surveyFile) { Remove-Item -LiteralPath $surveyFile }   # T-30
  # half the searches queued first, the land begun, the other half asked for while it is made: Async Locator's thread
  # keeps searching (one search at a time) through much of the time the server thread makes land
  $count = [Math]::Min([Math]::Max($Searches, 1), $places.Count)
  $half = [int][Math]::Ceiling($count / 2)
  for ($i = 0; $i -lt $half; $i++) { Far-Chest $places[$i][0] $places[$i][1] }
  Rcon "divineworldgen survey wit 6000 -6000 $Land" | Out-Null
  for ($i = $half; $i -lt $count; $i++) { Far-Chest $places[$i][0] $places[$i][1] }
  $null = Wait-Until { (Searches-Ended) -ge $e0 + $count } 1800
  $null = Wait-Until { Test-Path -LiteralPath $surveyFile } 1800
  $script:tablesSearches = (Searches-Ended) - $e0
  }   # steps 1 to 6

  # 7. the server stopped while map searches run and wait. Async Locator searches one at a time, on one thread: the test
  # kit holds that thread (testkit holdsearches), so this step's maps, a chest's and a cartographer's trade, wait behind
  # the hold however fast a search is (on vanilla a few hundred ms: over before the stop arrived, seen 2026-12-21), and
  # the stop finds them waiting; the hold ends as the server begins to stop, and they run while it stops. A far search
  # asked for before the hold is still running at the stop where searches are slow (an instance's mods: a minute each).
  # World C: a chest whose map points at a structure that can't be in the overworld (the Nether's fortress), held until
  # the server has stopped. Its search then answers "nothing" at once, before any spot (the game keeps no placement for
  # it there), and the stopped game hands the answer back on Async Locator's thread: the moment asynclocator_stand_ins
  # leaves alone. Not a structure our design rules out: once the server has stopped our mods no longer hold its rules
  # (C-08), so such a search walks its spots and waits for land the stopped server never gives (seen 2026-12-21).
  $sx = 32000; $sz = -8000; $vx = 8000; $vz = 32000; $mx = 32000; $mz = 8000
  Ready-Spot $sx 300 $sz
  if (-not $late) { Ready-Spot $vx 200 $vz }
  $null = Wait-Idle 1800
  if (-not $late) { Far-Chest $mx $mz; $null = Wait-Until { (Search-Result 'divinetest:pyramid' $mx $mz) -ne 'none' } 30 }
  $held = Rcon "testkit holdsearches $(if ($late) { 'stopped' } else { 'stopping' })"
  if ($held -notmatch 'held until') { throw "the test kit did not hold Async Locator's search thread: $held" }
  if ($late) { Far-Chest $sx $sz 'divinetest:never_map' } else { Far-Chest $sx $sz }
  $null = Wait-Until { Is-StandIn (Block-Items $sx 300 $sz) } 30
  $chest0 = Block-Items $sx 300 $sz
  $trade0 = ''
  if (-not $late) {
    Rcon "summon villager $vx 200 $vz {VillagerData:{profession:`"minecraft:cartographer`",level:2,type:`"minecraft:plains`"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}" | Out-Null
    $null = Wait-Until { (Villager-Offers $vx 200 $vz) -match 'Recipes|sell|\[\]' } 60   # read once found: its offers are made, its search asked for
    $trade0 = Map-Trade (Villager-Offers $vx 200 $vz)
  }
  $midway = Search-Result 'divinetest:pyramid' $mx $mz   # 'running': the far search is mid-way as the server stops
  $stop = Stop-Timed
  Save-Log 'first'
  $log = [IO.File]::ReadAllText((Join-Path $runDir "$script:srv-first.log"))
  $said = $log -match 'stopped with the server'
  $what = if ($late) { 'an answer of Async Locator''s that comes back once the server has stopped is left alone' } else { 'the server stopped while map searches ran and waited stops in time' }
  if (-not (Is-StandIn $chest0)) { Check $world $what $null ("the chest's map wasn't waiting before the stop: " + (Short $chest0 100)) }
  elseif ($late) {
    $left = $log -match 'came back while the server stops'
    Check $world $what $left ("{0}; the server {1} in {2:N1} s" -f $(if ($left) { 'left alone, said in the log' } else { 'no line in the log says so' }), $(if ($stop.Killed) { 'was killed' } else { 'stopped' }), $stop.Sec)
  }
  else {
    $waiting = "the chest's map and {0} waiting" -f $(if (Is-StandIn $trade0) { 'the trade' } elseif ($trade0) { 'not the trade (filled)' } else { 'no map trade (not picked)' })
    Expect $world $what ((-not $stop.Killed) -and $stop.Sec -lt 45 -and ($said -or -not $on)) ("{0} in {1:N1} s; the log says the searches stopped: {2}; {3}; the far search {4} at the stop" -f $(if ($stop.Killed) { 'did not stop, killed' } else { 'stopped' }), $stop.Sec, $said, $waiting, $(if ($midway -eq 'running') { 'mid-way' } else { "had ended ($midway)" }))
  }

  # our hooks into Async Locator applied: only ours change its classes, and Mixin exports each class it changed; under
  # the injection count a hook that expected to apply and didn't would have stopped the class loading (D-053)
  if ($on) {
    $exp = Join-Path $ws ".cache\servers\$script:srv\.mixin.out\class\brightspark\asynclocator"
    $changed = @('AsyncLocator.class', 'logic\ExplorationMapFunctionLogic.class', 'logic\MerchantLogic.class') | Where-Object { Test-Path -LiteralPath (Join-Path $exp $_) }
    Check $world 'our hooks into Async Locator applied (its three classes changed by them)' ($changed.Count -eq 3) ("changed: {0}; Mixin's injection count {1} for this start{2}" -f $(if ($changed) { ($changed -join ', ') } else { 'none' }), $script:hookCheck, $(if ($script:hookCheck -eq 'off') { ' (another mod''s hook fails it, T-23: a hook of ours that didn''t apply is not proven by this start)' } else { '' }))
  }

  # the witness, from that start's log (said when the server stops)
  if (-not $late) {
  $w = [regex]::Match($log, 'witness: (\d+) table operation\(s\), (\d+) overlap\(s\)')
  $wt = [regex]::Match($log, '(\d+) wait\(s\) for the lock of the structure tables, ([\d.]+) ms in all, the longest ([\d.]+) ms')
  $witness = if ($w.Success) { "$($w.Groups[1].Value) table operations, $($w.Groups[2].Value) overlaps" } else { 'no witness line' }
  $waits = if ($wt.Success) { "$($wt.Groups[1].Value) waits for the lock, $($wt.Groups[2].Value) ms in all, the longest $($wt.Groups[3].Value) ms" } else { 'no wait counted' }
  $what = 'the structure tables shared by the server thread and a search (no two threads inside them at once)'
  if (-not $w.Success) { Check $world $what $false 'the witness line is missing from the log' }
  elseif (-not $on -and [long]$w.Groups[2].Value -eq 0) { Check $world "without the fixes, the fault shows: $what" $null "${witness}: the timing showed no overlap this time" }
  else { Expect $world $what ([long]$w.Groups[1].Value -gt 0 -and [long]$w.Groups[2].Value -eq 0) "$witness ($script:tablesSearches far searches while new land was made); $waits" }
  }

  # 8. after a restart: the chest's map and the cartographer's trade left waiting are answered when a player meets them
  Write-Output "== world $world again, after a restart (the world kept)"
  Boot $world -Keep
  Rcon 'testkit player spawn Tester' | Out-Null
  Protect-Tester
  $null = Wait-Until { (Rcon "execute if loaded $sx 300 $sz") -match 'passed' } 300   # forced chunks come back over the first seconds
  $chest = Block-Items $sx 300 $sz
  if ($late -and (Is-StandIn $chest)) {
    # Async Locator's answer was left alone: the stand-in was saved whole (no map made from it, its search still in it)
    Check $world 'the map whose answer was left alone is whole after the restart (still waiting, no map made into it)' ($chest -notmatch '\bmap: \d+') (Short $chest 140)
  }
  Platform $sx 300 $sz
  Rcon "testkit open Tester $sx 300 $sz" | Out-Null
  $null = Wait-Until { $c = Block-Items $sx 300 $sz; (Is-Filled $c) -or ($c -match 'id: "minecraft:map"') } 120
  $chest2 = Block-Items $sx 300 $sz
  if (-not (Is-StandIn $chest)) { Check $world 'a chest map left waiting by the stop' $null ("the chest's map wasn't waiting after the restart: " + (Short $chest 100)) }
  elseif ($late) { Check $world 'that map is answered when the chest is opened after the restart (the loot''s empty map, as the game gives when its structure can''t be found)' (($chest2 -match 'id: "minecraft:map"') -and -not (Is-StandIn $chest2)) (Short $chest2 140) }
  else { Expect $world 'a chest map left waiting by the stop is filled when the chest is opened after the restart' ((Is-Filled $chest2) -and ($chest2 -match 'Pyramid map')) (Short $chest2 140) }
  Rcon 'testkit close Tester' | Out-Null
  if (-not $late) {
  $null = Wait-Until { (Villager-Offers $vx 200 $vz) -match 'sell' } 180   # its chunk's entities show up after the start
  $v1 = Map-Trade (Villager-Offers $vx 200 $vz)
  Rcon "fill $($vx-1) 199 $($vz+1) $($vx+1) 199 $($vz+3) stone" | Out-Null
  Rcon "testkit tp Tester $vx 200 $($vz + 2)" | Out-Null
  Rcon "testkit trade Tester $vx 200 $vz" | Out-Null
  $null = Wait-Until { Is-Filled (Map-Trade (Villager-Offers $vx 200 $vz)) } 120
  $v2 = Map-Trade (Villager-Offers $vx 200 $vz)
  if (-not (Is-StandIn $v1)) { Check $world 'a cartographer''s trade left waiting by the stop' $null ("its map trade wasn't waiting after the restart: " + $(if ($v1) { Short $v1 100 } else { 'no map trade' })) }
  else { Expect $world 'a cartographer''s trade left waiting by the stop is filled when a player trades after the restart' (Is-Filled $v2) $(if ($v2) { Short $v2 140 } else { 'no map trade' }) }
  Rcon 'testkit close Tester' | Out-Null
  }   # the cartographer (not in world C)
  $null = Stop-Timed
  Save-Log 'restart'
  if ($on) {
    $errors = @(Select-String -LiteralPath (Join-Path $runDir "$script:srv-first.log"), (Join-Path $runDir "$script:srv-restart.log") -Pattern '/ERROR\]' |
      Where-Object { $_.Line -cmatch '\[divine\.|\bdivine_(stage|unlocks|worldgen|patches|tools): ' } | ForEach-Object { $_.Line })   # written by our mods (a path naming the project folder is not)
    Check $world 'no error lines from our mods' ($errors.Count -eq 0) $(if ($errors.Count) { Short ($errors -join ' / ') 200 } else { 'none' })
  }
  # Async Locator's own time for each search it ended in the first start (its log): the cost of the lock shows here
  # (whole milliseconds, grouped as the system writes numbers: with pt-PT a no-break space, read back as a replacement
  # character; only the digits count)
  $took = @([regex]::Matches($log, 'Async Locator -> (?:Found .*|No .* found) \(took ([^)]*?)ms\)') | ForEach-Object { [double]($_.Groups[1].Value -replace '\D', '') })
  [pscustomobject]@{ Witness = $witness; Waits = $waits; Stop = $stop; Searches = $script:tablesSearches; Took = $took }
}

$resultB = $null; $resultC = $null
try {
  $resultA = Run-World 'A'
  if (-not $OnOnly) { $resultB = Run-World 'B'; $resultC = Run-World 'C' }
} catch {
  # no test server left behind (T-19), whatever stopped the run
  if ($script:srv) { $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'; & $server -Name $script:srv -Stop *>&1 | Out-Null; $ErrorActionPreference = $old }
  throw
}

# ---------------------------------------------------------------- report
$fails = @($checks | Where-Object { $_.Ok -eq $false }).Count
$unjudged = @($checks | Where-Object { $null -eq $_.Ok }).Count
function Took-Text($r) { if (-not $r -or -not $r.Took.Count) { return 'none' }; $t = @($r.Took | Sort-Object); '{0} searches, median {1:N0} ms, longest {2:N0} ms' -f $t.Count, $t[[int][Math]::Floor($t.Count / 2)], $t[-1] }
$L = New-Object System.Collections.Generic.List[string]
$L.Add("# Background search test: $Name"); $L.Add('')
$L.Add("Generated by ``tools\background-search-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). $setting with our shipping mods ($built), the test kit and ``$(Split-Path -Leaf $AsyncLocator)``, seed ``divine``, design ``docs/progression/test-design-search.yaml``$(if ($Instance) { ' with the temple of Better Desert Temples made as rare as the desert pyramid' }), datapack ``tests/background-search/divinetest``. World A: divine_patches' fixes on and Async Locator's settings as the pack sets them (``pack/defaultconfigs/asynclocator-server.toml``); world B, the negative control: the six switches that touch a search off the server thread off and Async Locator's own settings; world C: every fix on but ``minecraft_search_stops_with_server``, a Nether fortress map's search (no such structure in the overworld: nothing found, at once) held by the test kit until the server has stopped, so its answer comes back on Async Locator's thread (steps 7 and 8 only). Step 7's searches wait behind the test kit's hold on Async Locator's thread when the server stops. The structure tables' witness was on in all.")
$L.Add('')
$L.Add($(if ($fails -eq 0) { "**PASS: $($checks.Count - $unjudged) checks held$(if ($unjudged) { "; $unjudged not judged (said in the table)" }).**" } else { "**FAIL: $fails of $($checks.Count) checks failed.**" }))
$L.Add('')
$L.Add('| world | check | result | detail |'); $L.Add('|---|---|---|---|')
foreach ($c in $checks) { $L.Add("| $($c.World) | $($c.What) | $(if ($null -eq $c.Ok) { 'not judged' } elseif ($c.Ok) { 'PASS' } else { '**FAIL**' }) | $($c.Detail -replace '\|', '/') |") }
$L.Add('')
$L.Add("- World A: $($resultA.Witness); $($resultA.Waits); stopped during a search in $('{0:N1}' -f $resultA.Stop.Sec) s; Async Locator's search times: $(Took-Text $resultA).")
if ($resultB) { $L.Add("- World B: $($resultB.Witness); stopped during a search: $(if ($resultB.Stop.Killed) { 'did not stop, killed after {0:N0} s' -f $resultB.Stop.Sec } else { 'in {0:N1} s' -f $resultB.Stop.Sec }); Async Locator's search times: $(Took-Text $resultB).") }
if ($resultC) { $L.Add("- World C: stopped with its search held: $(if ($resultC.Stop.Killed) { 'did not stop, killed after {0:N0} s' -f $resultC.Stop.Sec } else { 'in {0:N1} s' -f $resultC.Stop.Sec }).") }
$L.Add('')
$L.Add("Logs: ``.cache\background-test\$Name\``.")
$report = Join-Path $ws "analysis\worldgen\background-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Write-Output "== $(if ($fails -eq 0) { 'PASS' } else { 'FAIL' }): $report"
exit $(if ($fails -eq 0) { 0 } else { 1 })
