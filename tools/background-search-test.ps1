<#
.SYNOPSIS
  The background search test (D-081 step 3; Async Locator with divine_patches' fixes, docs/mods/async-locator.md):
  map searches run off the server thread, and nothing breaks for it.
.DESCRIPTION
  Vanilla with our shipping mods, the test kit and Async Locator (or an instance's mods with -Instance), seed divine,
  the design docs\progression\test-design-search.yaml (the mansion at 0 until a stage, the desert pyramid rare: a far
  map search), the datapack tests\background-search\divinetest (a stick named by its loot table; a chest map to a
  desert pyramid, named). Chest loot is made as when a player opens the chest: a hopper or a comparator reads it.
  The game is started with the structure tables' witness on (-Ddivine.patches.structureTablesWitness=true).
  World A, the fixes on (divine_patches' four switches on; Async Locator's settings as the pack sets them,
  tests\background-search\asynclocator-server.toml):
    1. names: a loot table's name stays on the item (asynclocator_loot_names);
    2. an eye of ender used in the Nether is kept, as in vanilla (the pack's setting eyeOfEnderEnabled = false);
    3. a level-3 cartographer while the mansion can't exist offers no map trade (removeMerchantInvalidMapOffer = true);
       a level-2 one gets its monument map, filled (Async Locator's own path still works);
    4. a chest map pulled into a hopper while its search runs (a copy): filled when a player opens the hopper;
    5. a chest map given by /loot (a copy): filled in the player's inventory;
    6. new land generated while far map searches run on Async Locator's thread: the witness, read when the server
       stops, must count table operations and no overlap (minecraft_search_tables_lock);
    7. the server stopped while a chest map's search and a cartographer's run: it stops in time, and says the searches
       stopped (minecraft_search_stops_with_server);
    8. after a restart (the world kept): that chest's map and that cartographer's trade, still waiting, are filled when
       a player opens the chest and trades (asynclocator_stand_ins).
  World B, the negative control (T-15): the four switches off and Async Locator's own settings; the same steps must
  show each fault: the name dropped, the eye lost, a crossed-out map trade, the copies left waiting, overlaps in the
  tables (when the timing shows them: else "not judged"), the server killed at stop, the maps waiting after the restart.
  World C, steps 7 and 8 only: every fix on but minecraft_search_stops_with_server, so the search goes on while the
  server stops and Async Locator's answer comes back then, on its own thread: it must be left alone (said in the log),
  the chest's map saved whole (still waiting, no map made into it), and filled after the restart when met.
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
$alSettings = Join-Path $ws 'tests\background-search\asynclocator-server.toml'
if (-not $AsyncLocator) { $AsyncLocator = Join-Path $ws '.cache\eval\search-mods\instance\mods\async-locator-forge-1.20-1.3.0.jar' }
$AsyncLocator = (Resolve-Path -LiteralPath $AsyncLocator).Path
$switches = @('asynclocator_loot_names', 'asynclocator_stand_ins', 'minecraft_search_tables_lock', 'minecraft_search_stops_with_server')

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
function Rcon([string]$cmd) {
  try { Rcon-Send 2 2 $cmd; (Rcon-Recv).Body }
  catch { try { $script:client.Close() } catch { }; Rcon-Open; Rcon-Send 2 2 $cmd; (Rcon-Recv).Body }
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
# world C: every fix on but the one that stops a search with its server, so a search goes on while the server stops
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
# A chest with the far map's loot table, its loot made at once by a comparator reading it (the land forced to stay loaded)
function Far-Chest([int]$x, [int]$z) {
  Rcon "forceload add $x $z" | Out-Null
  Rcon "setblock $x 300 $z chest{LootTable:`"divinetest:far_map`"}" | Out-Null
  Rcon "setblock $($x+1) 299 $z stone" | Out-Null
  Rcon "setblock $($x+1) 300 $z comparator[facing=west]" | Out-Null
  Rcon "setblock $($x+1) 300 $($z+1) stone" | Out-Null
}
function Block-Items([int]$x, [int]$y, [int]$z) { Rcon "data get block $x $y $z Items" }
function Platform([int]$x, [int]$y, [int]$z) { Rcon "fill $($x-1) $($y-1) $($z+2) $($x+1) $($y-1) $($z+4) stone" | Out-Null; Rcon "testkit tp Tester $x $y $($z+3)" | Out-Null }
function Map-Trade([string]$offers) {
  # the map trade among a villager's offers, as SNBT ({...sell: {id: "minecraft:filled_map", ...}...}); '' if none
  $m = [regex]::Match($offers, 'sell: \{[^{}]*id: "minecraft:filled_map"(?:[^{}]|\{(?:[^{}]|\{(?:[^{}]|\{[^{}]*\})*\})*\})*\}')
  if ($m.Success) { $m.Value } else { '' }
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
  Rcon 'reload' | Out-Null; Start-Sleep -Seconds 3
  if ((Rcon 'datapack list enabled') -notmatch 'divinetest') { throw 'the test datapack did not load' }
  Rcon 'testkit player spawn Tester' | Out-Null
  Rcon 'gamerule doMobSpawning false' | Out-Null

  if (-not $late) {
  # 1. names
  Rcon 'kill @e[type=item]' | Out-Null
  Rcon 'loot spawn 0 200 0 loot divinetest:named' | Out-Null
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
  Rcon 'testkit tp Tester 0 200 0 minecraft:overworld' | Out-Null
  Rcon 'fill -2 199 -2 2 199 2 stone' | Out-Null

  # 3. cartographers at the spawn: level 3 while the mansion can't exist, and level 2 (monuments)
  Rcon 'kill @e[type=villager]' | Out-Null
  $e0 = Searches-Ended
  Rcon 'summon villager 6 200 6 {VillagerData:{profession:"minecraft:cartographer",level:3,type:"minecraft:plains"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}' | Out-Null
  Rcon 'summon villager -6 200 -6 {VillagerData:{profession:"minecraft:cartographer",level:2,type:"minecraft:plains"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}' | Out-Null
  Villager-Offers 6 200 6 | Out-Null; Villager-Offers -6 200 -6 | Out-Null   # reading a villager's data makes its offers: the searches start
  $null = Wait-Until { (Searches-Ended) -ge $e0 + 2 } 180
  Start-Sleep -Seconds 1
  $t3 = Map-Trade (Villager-Offers 6 200 6)
  Expect $world 'a level-3 cartographer while the mansion can''t exist offers no map trade, as in vanilla' ($t3 -eq '') $(if ($t3) { 'a map trade: ' + (Short $t3 110) } else { 'no map trade' })
  $t2 = Map-Trade (Villager-Offers -6 200 -6)
  Check $world 'a level-2 cartographer gets its monument map, filled (Async Locator''s own path)' (Is-Filled $t2) $(if ($t2) { Short $t2 120 } else { 'no map trade' })

  # 4. a chest map pulled into a hopper while its search runs: the hopper holds a copy
  $hx = -24000; $hz = 24000
  Rcon "forceload add $hx $hz" | Out-Null
  $e0 = Searches-Ended
  Rcon "setblock $hx 300 $hz hopper" | Out-Null
  Rcon "setblock $hx 301 $hz chest{LootTable:`"divinetest:far_map`"}" | Out-Null
  $null = Wait-Until { (Block-Items $hx 300 $hz) -match 'filled_map' } 30
  $null = Wait-Until { (Searches-Ended) -ge $e0 + 1 } 300
  Start-Sleep -Seconds 1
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
  $e0 = Searches-Ended
  Rcon 'loot give Tester loot divinetest:far_map' | Out-Null
  $null = Wait-Until { (Searches-Ended) -ge $e0 + 1 } 300
  $null = Wait-Until { Is-Filled (Rcon 'data get entity Tester Inventory') } 15
  $carried = Rcon 'data get entity Tester Inventory'
  Expect $world 'a chest map given by /loot (a copy) is filled in the inventory' ((Is-Filled $carried) -and ($carried -match 'Pyramid map')) (Short $carried 140)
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

  # 7. the server stopped while a chest map's search runs and a cartographer's waits behind it
  $sx = 32000; $sz = -8000; $vx = 8000; $vz = 32000
  Rcon "forceload add $vx $vz" | Out-Null
  $b0 = Searches-Begun; $e0 = Searches-Ended
  Far-Chest $sx $sz
  Rcon "summon villager $vx 200 $vz {VillagerData:{profession:`"minecraft:cartographer`",level:2,type:`"minecraft:plains`"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}" | Out-Null
  Villager-Offers $vx 200 $vz | Out-Null
  $null = Wait-Until { (Searches-Begun) -ge $b0 + 1 } 20
  $runningNow = ((Searches-Begun) - $b0) -gt ((Searches-Ended) - $e0)
  $stop = Stop-Timed
  Save-Log 'first'
  $log = [IO.File]::ReadAllText((Join-Path $runDir "$script:srv-first.log"))
  $said = $log -match 'stopped with the server'
  if (-not $runningNow) { Check $world 'the server stopped while a search ran' $null ("the searches had ended before the stop; stopped in {0:N1} s" -f $stop.Sec) }
  elseif ($late) {
    # the search goes on while the server stops; its answer comes back on Async Locator's thread (the moment may not come)
    $left = $log -match 'came back while the server stops'
    Check $world 'an answer of Async Locator''s that comes back while the server stops is left alone' $(if ($left) { $true } else { $null }) ("{0}; the server {1} in {2:N1} s (this world keeps the search going: the stop fix is off)" -f $(if ($left) { 'left alone, said in the log' } else { 'no answer came back during the stop this time' }), $(if ($stop.Killed) { 'was killed' } else { 'stopped' }), $stop.Sec)
  }
  else { Expect $world 'the server stopped while a search ran stops in time' ((-not $stop.Killed) -and $stop.Sec -lt 45 -and ($said -or -not $on)) ("{0} in {1:N1} s; the log says the searches stopped: {2}" -f $(if ($stop.Killed) { 'did not stop, killed' } else { 'stopped' }), $stop.Sec, $said) }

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

  # 8. after a restart: the chest's map and the cartographer's trade left waiting are filled when a player meets them
  Write-Output "== world $world again, after a restart (the world kept)"
  Boot $world -Keep
  Rcon 'testkit player spawn Tester' | Out-Null
  $chest = Block-Items $sx 300 $sz
  if ($late -and (Is-StandIn $chest)) {
    # Async Locator's answer was left alone: the stand-in was saved whole (no map made from it, its search still in it)
    Check $world 'the map whose answer was left alone is whole after the restart (still waiting, no map made into it)' ($chest -notmatch '\bmap: \d+') (Short $chest 140)
  }
  Platform $sx 300 $sz
  Rcon "testkit open Tester $sx 300 $sz" | Out-Null
  $null = Wait-Until { Is-Filled (Block-Items $sx 300 $sz) } 120
  $chest2 = Block-Items $sx 300 $sz
  if (-not (Is-StandIn $chest)) { Check $world 'a chest map left waiting by the stop' $null ("the chest's map wasn't waiting after the restart: " + (Short $chest 100)) }
  else { Expect $world 'a chest map left waiting by the stop is filled when the chest is opened after the restart' ((Is-Filled $chest2) -and ($chest2 -match 'Pyramid map')) (Short $chest2 140) }
  Rcon 'testkit close Tester' | Out-Null
  $null = Wait-Until { (Villager-Offers $vx 200 $vz) -match 'sell' } 30
  $v1 = Map-Trade (Villager-Offers $vx 200 $vz)
  Rcon "fill $($vx-1) 199 $($vz+1) $($vx+1) 199 $($vz+3) stone" | Out-Null
  Rcon "testkit tp Tester $vx 200 $($vz + 2)" | Out-Null
  Rcon "testkit trade Tester $vx 200 $vz" | Out-Null
  $null = Wait-Until { Is-Filled (Map-Trade (Villager-Offers $vx 200 $vz)) } 120
  $v2 = Map-Trade (Villager-Offers $vx 200 $vz)
  if (-not (Is-StandIn $v1)) { Check $world 'a cartographer''s trade left waiting by the stop' $null ("its map trade wasn't waiting after the restart: " + $(if ($v1) { Short $v1 100 } else { 'no map trade' })) }
  else { Expect $world 'a cartographer''s trade left waiting by the stop is filled when a player trades after the restart' (Is-Filled $v2) $(if ($v2) { Short $v2 140 } else { 'no map trade' }) }
  Rcon 'testkit close Tester' | Out-Null
  $null = Stop-Timed
  Save-Log 'restart'
  if ($on) {
    $errors = @(Select-String -LiteralPath (Join-Path $runDir "$script:srv-first.log"), (Join-Path $runDir "$script:srv-restart.log") -Pattern '/ERROR\]' |
      Where-Object { $_.Line -match 'divine' } | ForEach-Object { $_.Line })
    Check $world 'no error lines from our mods' ($errors.Count -eq 0) $(if ($errors.Count) { Short ($errors -join ' / ') 200 } else { 'none' })
  }
  # Async Locator's own time for each search it ended in the first start (its log): the cost of the lock shows here
  $took = @([regex]::Matches($log, 'Async Locator -> (?:Found .*|No .* found) \(took ([\d,.]+)ms\)') | ForEach-Object { [double]($_.Groups[1].Value -replace '[,.]', '') })
  [pscustomobject]@{ Witness = $witness; Waits = $waits; Stop = $stop; Searches = $script:tablesSearches; Took = $took }
}

$resultA = Run-World 'A'
$resultB = $null; $resultC = $null
if (-not $OnOnly) { $resultB = Run-World 'B'; $resultC = Run-World 'C' }

# ---------------------------------------------------------------- report
$fails = @($checks | Where-Object { $_.Ok -eq $false }).Count
$unjudged = @($checks | Where-Object { $null -eq $_.Ok }).Count
function Took-Text($r) { if (-not $r -or -not $r.Took.Count) { return 'none' }; $t = @($r.Took | Sort-Object); '{0} searches, median {1:N0} ms, longest {2:N0} ms' -f $t.Count, $t[[int][Math]::Floor($t.Count / 2)], $t[-1] }
$L = New-Object System.Collections.Generic.List[string]
$L.Add("# Background search test: $Name"); $L.Add('')
$L.Add("Generated by ``tools\background-search-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). $setting with our shipping mods ($built), the test kit and ``$(Split-Path -Leaf $AsyncLocator)``, seed ``divine``, design ``docs/progression/test-design-search.yaml``$(if ($Instance) { ' with the temple of Better Desert Temples made as rare as the desert pyramid' }), datapack ``tests/background-search/divinetest``. World A: divine_patches' fixes on and Async Locator's settings as the pack sets them (``tests/background-search/asynclocator-server.toml``); world B, the negative control: the four switches off and Async Locator's own settings; world C: every fix on but ``minecraft_search_stops_with_server``, so a search goes on while the server stops (steps 7 and 8 only). The structure tables' witness was on in all.")
$L.Add('')
$L.Add($(if ($fails -eq 0) { "**PASS: $($checks.Count - $unjudged) checks held$(if ($unjudged) { "; $unjudged not judged (said in the table)" }).**" } else { "**FAIL: $fails of $($checks.Count) checks failed.**" }))
$L.Add('')
$L.Add('| world | check | result | detail |'); $L.Add('|---|---|---|---|')
foreach ($c in $checks) { $L.Add("| $($c.World) | $($c.What) | $(if ($null -eq $c.Ok) { 'not judged' } elseif ($c.Ok) { 'PASS' } else { '**FAIL**' }) | $($c.Detail -replace '\|', '/') |") }
$L.Add('')
$L.Add("- World A: $($resultA.Witness); $($resultA.Waits); stopped during a search in $('{0:N1}' -f $resultA.Stop.Sec) s; Async Locator's search times: $(Took-Text $resultA).")
if ($resultB) { $L.Add("- World B: $($resultB.Witness); stopped during a search: $(if ($resultB.Stop.Killed) { 'did not stop, killed after {0:N0} s' -f $resultB.Stop.Sec } else { 'in {0:N1} s' -f $resultB.Stop.Sec }); Async Locator's search times: $(Took-Text $resultB).") }
if ($resultC) { $L.Add("- World C: stopped during a search: $(if ($resultC.Stop.Killed) { 'did not stop, killed after {0:N0} s (the stop fix is off there)' -f $resultC.Stop.Sec } else { 'in {0:N1} s' -f $resultC.Stop.Sec }).") }
$L.Add('')
$L.Add("Logs: ``.cache\background-test\$Name\``.")
$report = Join-Path $ws "analysis\worldgen\background-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Write-Output "== $(if ($fails -eq 0) { 'PASS' } else { 'FAIL' }): $report"
exit $(if ($fails -eq 0) { 0 } else { 1 })
