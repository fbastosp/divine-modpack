<#
.SYNOPSIS
  What an overworld copy has in common with the overworld beyond its land (D-094): do the mobs that come by themselves,
  a night slept through and a lit nether portal work in a copy as they do in the overworld, and not where they are off?
.DESCRIPTION
  Boots a test server with two copies (tests\client\copy-life\divine_worldgen.json): "copy", which says nothing and so
  has it all, and "quiet", with all of it off. In the overworld (the yardstick), in "copy" and in "quiet" (the control)
  a test player goes through the same moments, on a floor and in a village of the test's own, the same in each:
    in the village at night, long without sleep   phantoms, village cats, a zombie siege, the wandering trader
    the village gone, by day, on day 6            a pillager patrol
    in a bed, in a thunderstorm                   the night is over and the rain with it
    a click with flint and steel on obsidian      a nether portal
  Only the waiting is cut (testkit spawners hurry): the chances and the places are the game's own.
  Then: the settings changed and read again while the world runs, what the spawners cost a tick, and the copy's trader's
  clock after a restart.
  Report: analysis\worldgen\copy-life-<Name>.md. Exit 0 = PASS: all of it in the overworld and in "copy", none in "quiet".
.EXAMPLE
  tools\copy-life-test.ps1                                          # our mods alone, about 3 minutes
  tools\copy-life-test.ps1 -Name old -Instance "..\Eyes of Divine (Copy)"   # an instance's mods and settings, 8 minutes
  tools\copy-life-test.ps1 -Name before -Worldgen <an older jar>    # seen failing: a build without the feature
#>
param(
  [string]$Name = 'vanilla',
  [string]$Mods,
  [string]$Instance,
  [string]$Worldgen,          # another build of divine_worldgen to judge
  [string]$Memory,
  [switch]$NoBuild            # our mods as last built, not built again
)
$ErrorActionPreference = 'Stop'
if (-not $Memory) { $Memory = if ($Instance) { '5G' } else { '3G' } }
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "life-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$settings = Join-Path $ws 'tests\client\copy-life\divine_worldgen.json'
$utf8 = New-Object Text.UTF8Encoding($false)
$failures = New-Object Collections.Generic.List[string]
$notes = New-Object Collections.Generic.List[string]

function Send-Test([string]$cmd, [int]$t = 600) { ((& $server -Name $srvName -Rcon $cmd -RconTimeoutSec $t) -join ' ').Trim() }
function Get-Jar([string]$project) {
  if (-not $NoBuild) {
    $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    try { $o = & (Join-Path $PSScriptRoot 'build-mod.ps1') $project 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
    if ($code -ne 0) { throw "build of $project failed:`n$($o -join "`n")" }
  }
  $v = (Select-String -LiteralPath (Join-Path $ws "mods-src\$project\gradle.properties") -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value.Trim()
  $jar = Join-Path $ws ".cache\mods-build\$project-$v.jar"
  if (-not (Test-Path -LiteralPath $jar)) { throw "no built jar of $project ($jar)" }
  $jar
}
function Start-Server([switch]$Keep) {
  $a = @{ Name = $srvName; ExtraMods = $script:jars; ExtraConfig = @($settings); Memory = $Memory; KeepRunning = $true; Difficulty = 'normal' }
  if ($Instance) { $a.ModsFrom = Join-Path $Instance 'mods'; $a.ConfigFrom = $Instance; $a.NoHookCheck = $true }
  elseif ($Mods) { $a.ModsFrom = $Mods }
  else { $none = Join-Path $ws '.cache\no-mods'; New-Item -ItemType Directory -Force -Path $none | Out-Null; $a.ModsFrom = $none }
  if ($Keep) { $a.KeepWorld = $true } else { $a.Datapacks = @($script:pack) }
  $o = (& $server @a) -join "`n"
  $line = ($o -split "`n" | Where-Object { $_ -match 'RESULT' } | Select-Object -First 1)
  Write-Output "   $line"
  if ($o -notmatch 'RESULT: PASS') { throw "the server didn't start:`n$o" }
}
# waits until a command's answer says so; the answer, or $null when it never did
function Wait-Answer([string]$cmd, [string]$pattern, [int]$seconds) {
  $until = (Get-Date).AddSeconds($seconds)
  do { $r = Send-Test $cmd; if ($r -match $pattern) { return $r }; Start-Sleep -Milliseconds 700 } while ((Get-Date) -lt $until)
  $null
}
function Get-Came([string]$counts, [string]$dim, [string]$kind, [string]$reason) {
  if ($counts -match ([regex]::Escape("$dim $kind $reason") + ' (\d+)')) { [int]$Matches[1] } else { 0 }
}

$worlds = [ordered]@{ 'minecraft:overworld' = 'Olive'; 'divine_worldgen:copy' = 'Carl'; 'divine_worldgen:quiet' = 'Quinn' }
# One command in each world; stops when the answer isn't what the setup needs: a test that wasn't set up judges nothing (T-43).
function Send-Each([string]$cmd, [string]$need) {
  foreach ($d in $worlds.Keys) {
    $r = Send-Test ("execute in $d run " + $cmd.Replace('PLAYER', $worlds[$d]).Replace('WORLD', $d))
    if ($need -and $r -notmatch $need) { throw "setting up ${d}: '$cmd' answered '$r'" }
  }
}
function Wait-Each([string]$cmd, [string]$pattern, [int]$seconds) {
  foreach ($d in $worlds.Keys) {
    $c = "execute in $d $cmd"
    if (-not (Wait-Answer $c $pattern $seconds)) { throw "setting up ${d}: '$cmd' never answered like '$pattern', last: $(Send-Test $c)" }
  }
}

# The floor and the village, as functions of a datapack: the same spot in every world (T-14), one command each.
function Write-Pack {
  $pack = Join-Path $ws ".cache\copy-life\$Name"
  $fn = Join-Path $pack 'data\life\functions'
  New-Item -ItemType Directory -Force -Path $fn | Out-Null
  [IO.File]::WriteAllText((Join-Path $pack 'pack.mcmeta'), '{"pack": {"pack_format": 15, "description": "copy-life-test"}}', $utf8)
  $village = @('fill -48 200 -48 47 204 47 minecraft:air', 'fill -48 199 -48 47 199 47 minecraft:grass_block', 'setblock 0 200 0 minecraft:bell')
  foreach ($i in 0..7) {
    $bx = -14 + 4 * $i
    $village += "setblock $bx 200 10 minecraft:red_bed[facing=north,part=foot]", "setblock $bx 200 9 minecraft:red_bed[facing=north,part=head]", "summon minecraft:villager $bx.5 200 7.5"
  }
  # the bed and the frame for the player, off to the side
  $village += 'setblock 30 200 -20 minecraft:red_bed[facing=north,part=foot]', 'setblock 30 200 -21 minecraft:red_bed[facing=north,part=head]',
    'fill 36 200 -20 39 204 -20 minecraft:obsidian', 'fill 37 201 -20 38 203 -20 minecraft:air'
  [IO.File]::WriteAllLines((Join-Path $fn 'village.mcfunction'), [string[]]$village, $utf8)
  $pack
}

function Test-Worlds {
  foreach ($c in 'gamerule doDaylightCycle false', 'gamerule sendCommandFeedback true', 'difficulty normal', 'time set 1000', 'weather clear 1000000') { Send-Test $c | Out-Null }
  foreach ($p in $worlds.Values) { Send-Test "testkit player spawn $p" | Out-Null; Send-Test "gamemode survival $p" | Out-Null }
  foreach ($e in 'minecraft:resistance infinite 4 true', 'minecraft:saturation infinite 0 true', 'minecraft:slow_falling infinite 0 true') { Send-Test "effect give @a $e" | Out-Null }
  Send-Each 'forceload add -80 -80 79 79' 'force loaded|already'
  foreach ($corner in '-80 0 -80', '79 0 -80', '-80 0 79', '79 0 79', '0 0 0') { Wait-Each "if loaded $corner" 'passed' 300 }
  Send-Each 'function life:village' 'Executed \d+ command'
  Send-Each 'testkit tp PLAYER 0.5 201 3.5 WORLD' 'is at 0 20\d 3'
  Wait-Each 'if entity @e[type=minecraft:villager,distance=0..,nbt={Brain:{memories:{"minecraft:home":{}}}}]' 'count: [6-8]' 90   # their beds are theirs: cats and sieges go by those

  $rows = @{}
  foreach ($d in $worlds.Keys) { $rows[$d] = [ordered]@{ world = $d } }
  Send-Test 'time set 162100' | Out-Null   # the night of day 6
  foreach ($p in $worlds.Values) { Send-Test "testkit tired $p 100000000" | Out-Null }
  Start-Sleep -Seconds 1
  Send-Test 'testkit spawners hurry 200' | Out-Null
  Start-Sleep -Seconds 11
  $night = Send-Test 'testkit spawners counts'
  foreach ($d in $worlds.Keys) {
    $rows[$d].phantoms = Get-Came $night $d 'minecraft:phantom' 'natural'
    $rows[$d].cats = Get-Came $night $d 'minecraft:cat' 'natural'
    $rows[$d].sieges = Get-Came $night $d 'minecraft:zombie' 'event'
    $rows[$d].wandering_trader = Get-Came $night $d 'minecraft:wandering_trader' 'event'
  }
  Send-Each 'kill @e[type=!minecraft:player,distance=0..]' ''   # no village left: patrols keep away from one
  Send-Test 'time set 150000' | Out-Null   # noon of day 6: patrols come from day 5 on, by day
  Start-Sleep -Seconds 2
  Send-Test 'testkit spawners hurry 200' | Out-Null
  Start-Sleep -Seconds 11
  $day = Send-Test 'testkit spawners counts'
  foreach ($d in $worlds.Keys) { $rows[$d].patrols = Get-Came $day $d 'minecraft:pillager' 'patrol' }
  Write-Output "   by night: $night"
  Write-Output "   by day:   $day"

  # the bed, one world after the other: the clock is one for all
  Send-Test 'difficulty peaceful' | Out-Null
  Send-Each 'testkit tp PLAYER 30.5 200 -17.5 WORLD' 'is at 30 200 -1[78]'
  foreach ($d in $worlds.Keys) {
    Send-Test 'time set 158000' | Out-Null; Send-Test 'weather thunder 100000' | Out-Null
    Start-Sleep -Seconds 5   # the dark and the rain grow slowly
    Send-Test 'gamerule doDaylightCycle true' | Out-Null
    $before = Send-Test 'testkit sky'
    Send-Test "testkit open $($worlds[$d]) 30 200 -20" | Out-Null
    $asleep = Send-Test "data get entity $($worlds[$d]) SleepingX"
    Start-Sleep -Seconds 6
    $after = Send-Test 'testkit sky'
    Send-Test 'gamerule doDaylightCycle false' | Out-Null
    if ($before -notmatch 'day 6, .*thunder' -or $asleep -notmatch 'data: 30') { throw "${d}: the bed wasn't tried: '$before', '$asleep'" }
    # the game wakes everyone at the day's first tick. A mod may end nights by itself, at an hour of its own (Prehistoric
    # Fauna sets the clock back to day 0, hour 1000, whoever sleeps wherever): then the rain in the quiet copy isn't ours to judge
    $rows[$d].sleep = [int]($after -match 'time \d{1,3},')
    $rows[$d].rain_over = [int]($after -match 'clear')
    if ($d -like '*:quiet' -and $after -notmatch 'time 14\d{3},' -and -not $rows[$d].sleep) { $rows[$d].rain_over = 'not judged'; $notes.Add('a mod of this set ends the night by itself, in every world') }
    $notes.Add("${d}, in bed: '$before', then '$after'")
  }
  Send-Each 'testkit tp PLAYER 37.5 200 -17.5 WORLD' 'is at 37 200 -1[78]'
  Send-Test 'clear @a' | Out-Null
  Send-Each 'testkit give PLAYER minecraft:flint_and_steel' 'got 1'
  Send-Each 'testkit open PLAYER 37 200 -20' 'right-clicked'
  Start-Sleep -Milliseconds 500
  foreach ($d in $worlds.Keys) { $rows[$d].nether_portals = [int]((Send-Test "execute in $d if block 38 203 -20 minecraft:nether_portal") -match 'passed') }
  $script:rows = @($worlds.Keys | ForEach-Object { [pscustomobject]$rows[$_] })
}

$jars = @((Get-Jar 'divine_stage'), (Get-Jar 'divine_unlocks'), $(if ($Worldgen) { (Resolve-Path -LiteralPath $Worldgen).Path } else { Get-Jar 'divine_worldgen' }), (Get-Jar 'divine_patches'), (Get-Jar 'divine_tools'))
$rows = @()
$pack = Write-Pack
$clock = 'not asked'; $cost = ''; $reload = ''
try {
  Write-Output '== the server'
  Start-Server
  Write-Output '== the same moments in the three worlds'
  Test-Worlds

  if (-not $Worldgen) {
    Write-Output '== the settings changed while the world runs'
    $file = Join-Path $srvDir 'config\divine_worldgen.json'
    $was = [IO.File]::ReadAllText($file)
    $full = 'divine_worldgen:copy: .*its spawners: PhantomSpawner, PatrolSpawner, CatSpawner, VillageSiege, WanderingTraderSpawner'
    $first = Send-Test 'divineworldgen copies'
    if ($first -notmatch $full) { $failures.Add("the copy's list at first: $first") }
    if ($first -notmatch 'divine_worldgen:quiet: nothing of the overworld''s; its spawners: none') { $failures.Add("the quiet copy's list: $first") }
    [IO.File]::WriteAllText($file, ($was -replace '"id": "copy", "allow": \[\],', '"id": "copy", "allow": [], "as_overworld": {"phantoms": false, "wandering_trader": false},'), $utf8)
    Send-Test 'divineworldgen reload' | Out-Null
    $less = Send-Test 'divineworldgen copies'
    if ($less -notmatch 'divine_worldgen:copy: .*its spawners: PatrolSpawner, CatSpawner, VillageSiege(;|$)') { $failures.Add("after a reload without phantoms and the trader: $less") }
    [IO.File]::WriteAllText($file, $was, $utf8)
    Send-Test 'divineworldgen reload' | Out-Null
    $again = Send-Test 'divineworldgen copies'
    if ($again -notmatch 'PatrolSpawner, CatSpawner, VillageSiege' -or $again -notmatch 'PhantomSpawner' -or $again -notmatch 'WanderingTraderSpawner') { $failures.Add("after they were put back: $again") }
    $reload = "at first: $first; without two: $less; put back: $again"

    Write-Output '== the trader''s clock over a restart'
    foreach ($p in $worlds.Values) { Send-Test "testkit player remove $p" | Out-Null }
    $c1 = Wait-Answer 'divineworldgen copies' 'copy: .*next try in about (?!0 |24000 )\d+ ticks' 90
    if ($c1 -match 'divine_worldgen:copy: .*?next try in about (\d+) ticks, at (\d+)%') { $d1 = $Matches[1]; $p1 = $Matches[2] } else { $d1 = '?'; $p1 = '?' }
    & $server -Name $srvName -Stop | Out-Null
    Start-Server -Keep
    $c2 = Send-Test 'divineworldgen copies'
    if ($c2 -match 'divine_worldgen:copy: .*?next try in about (\d+) ticks, at (\d+)%') { $d2 = $Matches[1]; $p2 = $Matches[2] } else { $d2 = '??'; $p2 = '??' }
    $clock = "$d1 ticks at $p1% before the restart, $d2 at $p2% after"
    if ($d1 -ne $d2 -or $p1 -ne $p2) { $failures.Add("the trader's clock: $clock") }
    $cost = Send-Test 'testkit spawners cost'
  }
} finally {
  & $server -Name $srvName -Stop | Out-Null
}

$parts = 'phantoms', 'patrols', 'cats', 'sieges', 'wandering_trader', 'sleep', 'rain_over', 'nether_portals'
foreach ($r in $rows) {
  foreach ($p in $parts) {
    $n = $r.$p
    if ($r.world -eq 'divine_worldgen:quiet') { if ("$n" -ne 'not judged' -and $n -gt 0) { $failures.Add("$($r.world): $p happened ($n) though it is off") } }
    elseif ($n -lt 1) { $failures.Add("$($r.world): $p didn't happen") }
  }
}
$md = New-Object Text.StringBuilder
[void]$md.AppendLine("# What a copy has of the overworld beyond its land: $Name")
[void]$md.AppendLine('')
[void]$md.AppendLine("$(Get-Date -Format 'yyyy-MM-dd HH:mm'), ``tools\copy-life-test.ps1``. How many mobs of each kind came by the game's own spawners, their waiting cut (testkit spawners hurry); for sleep, rain and the portal, 1 is yes. ``quiet`` has it all off.")
[void]$md.AppendLine('')
[void]$md.AppendLine("| World | $($parts -join ' | ') |")
[void]$md.AppendLine("|---|$('---:|' * $parts.Count)")
foreach ($r in $rows) { [void]$md.AppendLine("| ``$($r.world)`` | $(($parts | ForEach-Object { $r.$_ }) -join ' | ') |") }
[void]$md.AppendLine('')
[void]$md.AppendLine("- The trader's clock of ``copy``: $clock.")
if ($cost) { [void]$md.AppendLine("- $cost.") }
if ($reload) { [void]$md.AppendLine("- Settings changed while the world runs: $reload.") }
foreach ($n in $notes) { [void]$md.AppendLine("- $n") }
[void]$md.AppendLine('')
[void]$md.AppendLine($(if ($failures.Count) { "**FAIL**`n`n- " + ($failures -join "`n- ") } else { '**PASS**' }))
$report = Join-Path $ws "analysis\worldgen\copy-life-$Name.md"
[IO.File]::WriteAllText($report, $md.ToString(), $utf8)
$rows | Format-Table -AutoSize | Out-String -Width 220 | Write-Output
Write-Output "the trader's clock: $clock"
if ($cost) { Write-Output $cost }
if ($failures.Count) { Write-Output "RESULT: FAIL`n  - $($failures -join "`n  - ")"; Write-Output $report; exit 1 }
Write-Output "RESULT: PASS -> $report"
exit 0
