<#
.SYNOPSIS
  Test how strong mobs are (divine_scaling, step 5) with a design: every kind of living creature read in the game before
  and after each stage, and worked out again by a checker of its own.
.DESCRIPTION
  First the generator: docs\progression\test-design-strength-wrong.yaml has one mistake a line, and each must be refused
  with its own reason and nothing written. Then generates the design's settings, boots a server with nothing but our mods
  (vanilla's creatures) or with an instance's mods (-Instance), and in each phase spawns every kind of living creature,
  reads its stats as it joins and half a second later, and takes it away (the test kit: testkit strength dump). Phases:
    norules, norules2  no lines on mobs: what each has without us; what differs between the two is random
    base               the design's lines read in game (/divine reload, as when tuning), no stage open
    <stage>            each stage of the design opened by command, in the design's order
    restarted          the server stopped and started with every stage open, the same world: all as before it
    locked             every stage locked again: as base
    reordered          every stage open again, in the reverse order: the one opened last wins (D-044)
    reloaded           then a datapack reload (/reload): as reordered
  In the overworld in every phase; in the Nether and the End too without rules, at the start and with every stage open.
  With -Instance shorter, since vanilla has proved the rest: the overworld only, no locked phase, and one round of fights,
  with every stage open; and Forge takes away a creature that fails in its own code instead of stopping the server.
  The test's world is set to day 104. Beside that, each checked by itself: how old vanilla takes that world to be, and what
  2000 zombies wear by it (D-109); the damage of everything a mob does: every kind fights a still villager for
  -FightSeconds, at the start and with every stage open, and each hit is read before and after our change; a few creatures that stay, whose strength may not change with a stage, a portal or
  the restart; the Wither summoned from blocks; a raid's count; how far a husk notices a player; single cases that no
  fight shows (testkit strength cases: what the second reader found, 2026-12-30).
  tools\StrengthTest.java works out what each creature should have, by itself, and checks all of it.
  Report: analysis\scaling\strength-<Name>.md; the readings, phases and server logs stay in .cache\strength-test\<Name>\.
  Exit 0 = every check held. Vanilla: 3 GB, about 4 minutes. -Instance: its jars but the client-only ones and the
  structure-spacing mods (T-20), and its settings, 6 GB; one test at a time on this PC (T-09).
  -ItemsOnly: items and the player, without the creatures. -PowersOnly: what creatures and items do, without their stats (3 minutes). -NoRestart: without the restart (an instance's second boot takes minutes). -CheckOnly: no server; the last run checked
  again against -Design (with one that claims what never happened, to see the checks fail: T-15); the report goes to
  .cache\strength-test\<Name>\check.md. -GeneratorOnly: the design with mistakes, nothing else (2 seconds).
.EXAMPLE
  tools\strength-test.ps1
  tools\strength-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance -NoRestart
  tools\strength-test.ps1 -CheckOnly -Design docs\progression\test-design-strength-lies.yaml
#>
param(
  [string]$Design,
  [string]$Name = 'test',
  [string]$Instance,
  [string]$Memory,
  [int]$FightSeconds = 10,   # how long each kind fights a still villager
  [switch]$NoRestart,
  [switch]$ItemsOnly,         # items and the player only: no creature is read and none fights
  [switch]$PowersOnly,        # the fights and the items' tries only: no stats of creatures or items
  [string]$Items,             # with -PowersOnly, to look at some again after a fix: only the items whose id fits this pattern are tried...
  [string]$Mobs,              # ...and only such creatures fight (nobody, when only -Items is given)
  [switch]$CheckOnly,
  [switch]$GeneratorOnly
)
$ErrorActionPreference = 'Stop'
$onlyMobs = if ($Mobs) { " only $Mobs" } else { '' }
if (-not $Memory) { $Memory = if ($Instance) { '6G' } else { '3G' } }
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Design) { $Design = Join-Path $ws 'docs\progression\test-design-strength.yaml' }
$Design = (Resolve-Path -LiteralPath $Design).Path
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "st-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\strength-test\$Name"
$kitDir = Join-Path $srvDir 'divine_testkit'
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 600) -join ' ' }

# ---------------------------------------------------------------- the generator refuses mistakes, each with its reason
if (-not $CheckOnly) {
  $wrongOut = Join-Path $ws '.cache\strength-test\wrong'
  if (Test-Path -LiteralPath $wrongOut) { Remove-Item -LiteralPath $wrongOut -Recurse -Force }
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') (Join-Path $ws 'docs\progression\test-design-strength-wrong.yaml') $wrongOut }
  $expected = @(
    'minecraft:zombie: a number for each thing', '"helth" is not one of', 'drowned.health: a mob with no health', 'stray.armor: a number was expected',
    "witch: a mob's damage is more", 'Minecraft Zombie: not a mod', 'minecraft:bat: no numbers', 'cow.dimensions: not a dimension', 'one.mobs must map mobs', 'goat.speed: a number was expected', 'two.world_age: a number from 0',
    'items.minecraft:iron_sword: an item is the same in every dimension', 'items.minecraft:iron_axe: "health" is not one of', 'items.minecraft:iron_hoe.attack_speed: a weapon at 0', 'two: "items" can''t sit under a stage',
    'two.player.health: nobody plays with none', 'two.player: "hearts" is not one of',
    'parrot: "cooldown" is not one of', 'items.minecraft:bread: "explosion" is not one of')
  $missing = @($expected | Where-Object { -not $r.Out.Contains($_) })
  $said = [regex]::Matches($r.Out, '(?m)^error: ').Count
  if ($r.Code -eq 0 -or $missing.Count -or $said -ne $expected.Count -or (Test-Path -LiteralPath $wrongOut)) {
    Write-Output $r.Out
    throw "the generator: exit $($r.Code), $said error(s) for $($expected.Count) mistakes, not said: $($missing -join '; '); written: $(Test-Path -LiteralPath $wrongOut)"
  }
  Write-Output "== the generator refuses each of the $($expected.Count) mistakes with its reason, and writes nothing"
  if ($GeneratorOnly) { exit 0 }
}

if ($CheckOnly) {
  if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.txt'))) { throw "no finished run to check again in $runDir" }
} else {
  if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
  New-Item -ItemType Directory -Force -Path (Join-Path $runDir 'data') | Out-Null
  Write-Output '== our mods'
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') divine_stage, divine_scaling, divine_tools }
  if ($r.Code -ne 0) { throw "a build failed:`n$($r.Out)" }
  $jars = @($r.Out -split "`n" | Where-Object { $_ -match 'divine_\w+-[\d.]+\.jar$' } | ForEach-Object { $_.Trim() })
  if ($jars.Count -ne 3) { throw "three jars were expected, got: $($jars -join ', ')" }
}

Write-Output "== the design's settings: $Design"
$gen = Join-Path $runDir $(if ($CheckOnly) { 'generated-check' } else { 'generated' })
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $Design $gen }
if ($r.Code -ne 0) { Write-Output $r.Out; throw 'the design has errors (above); nothing tested' }
Write-Output ($r.Out -split "`n" | Select-Object -Last 1)
[IO.File]::WriteAllText((Join-Path $gen 'design.txt'), $Design.Replace($ws + '\', '').Replace('\', '/'), $utf8)
$stageCfg = Join-Path $gen 'config\divine_stage.json'
$scalingCfg = Join-Path $gen 'config\divine_scaling.json'
$order = @((Get-Content -LiteralPath $stageCfg -Raw -Encoding UTF8 | ConvertFrom-Json).stages | ForEach-Object { $_.id })

if (-not $CheckOnly) {
$noRules = Join-Path $runDir 'norules'
New-Item -ItemType Directory -Force -Path $noRules | Out-Null
$empty = Join-Path $noRules 'divine_scaling.json'
[IO.File]::WriteAllText($empty, "{ `"_about`": `"tools\\strength-test.ps1: the norules phases`" }`n", $utf8)
$bootArgs = @{ Name = $srvName; ExtraMods = $jars; ExtraConfig = @($stageCfg, $empty); KeepRunning = $true; Memory = $Memory }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  Write-Output "== the server ($inst's mods, its settings, and ours), no lines on mobs at first"
  $sidesOut = Join-Path $runDir 'sides'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $bootArgs.ModsFrom = Join-Path $inst 'mods'
  $bootArgs.ConfigFrom = $inst
  $bootArgs.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $forgeCfg = Join-Path $noRules 'forge-server.toml'
  [IO.File]::WriteAllText($forgeCfg, "[server]`n`tremoveErroringBlockEntities = true`n`tremoveErroringEntities = true`n", $utf8)
  $bootArgs.ExtraConfig = @($bootArgs.ExtraConfig) + $forgeCfg
  $serverDesc = "the mods of ``$(Split-Path -Leaf $inst)`` but its client-only ones and its structure-spacing mods (T-20), with its settings, and ``divine_stage``, ``divine_scaling`` and ``divine_tools``"
} else {
  Write-Output '== the server (vanilla and our mods), no lines on mobs at first'
  $noMods = Join-Path $runDir 'no-mods'
  New-Item -ItemType Directory -Force -Path $noMods | Out-Null
  $bootArgs.ModsFrom = $noMods
  $serverDesc = 'vanilla 1.20.1 with `divine_stage`, `divine_scaling` and `divine_tools` only'
}
if ($NoRestart -or $Instance) { $serverDesc += '; not restarted in between' }
[IO.File]::WriteAllText((Join-Path $runDir 'server.txt'), $serverDesc, $utf8)
$r = Invoke-Native { & $server @bootArgs }
Write-Output ($r.Out -split "`n" | Select-Object -First 3)
if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw 'the server did not boot' }
if (Test-Path -LiteralPath $kitDir) { Remove-Item -LiteralPath $kitDir -Recurse -Force }

$phases = New-Object System.Collections.Generic.List[string]
$t0Run = Get-Date
# starts one of the test kit's readings and waits until it says it is done
function Read-Game([string]$cmd, [int]$minutes = 15) {
  $said = Send "testkit strength $cmd"
  if ($said -match 'busy|FAILED|can''t|no Wither|no skull|no player') { throw "testkit strength ${cmd}: $said" }
  $deadline = (Get-Date).AddMinutes($minutes)
  do {
    Start-Sleep -Milliseconds 700
    $status = Send 'testkit strength status'
    if ((Get-Date) -gt $deadline) { throw "testkit strength ${cmd}: still $status after $minutes minutes" }
  } while ($status -notmatch 'idle')
  if ($status -match 'FAILED') { throw "testkit strength ${cmd}: $status" }
  ($status -replace '^.*idle; ', '')
}
function Phase([string]$phase, [string[]]$open, [switch]$Everywhere) {
  $t = Get-Date
  if (-not $ItemsOnly -and (-not $PowersOnly -or $phase -eq 'norules')) { Write-Output "   [$phase] $(Read-Game "dump $phase")" } # (without rules: who has which #tags)
  if ($Everywhere -and -not $Instance -and -not $ItemsOnly -and -not $PowersOnly) {
    Write-Output "   [$phase] the Nether: $(Read-Game "dump $phase-nether minecraft:the_nether"); the End: $(Read-Game "dump $phase-end minecraft:the_end")"
  }
  if (-not $ItemsOnly -and -not $PowersOnly) { Write-Output "   [$phase] $((Send "testkit strength gear $phase 2000") -replace '^.*testkit: ', '')" }
  Write-Output "   [$phase] $((Send "testkit strength player Tester $phase") -replace '^.*testkit: ', '')"
  $cost = (Send 'divine strength') -replace '^.*divine: strength: ', ''
  [IO.File]::WriteAllText((Join-Path $runDir "data\$phase.txt"), $cost + "`n", $utf8)
  Write-Output "   [$phase] read in $([int]((Get-Date) - $t).TotalSeconds) s; $cost"
  $phases.Add("$phase|$(@($open) -join ',')")
}
function Set-Sight([string]$label) { if (-not $ItemsOnly -and -not $PowersOnly) { Write-Output "   [$label] $(Read-Game "sight Tester minecraft:husk 55 $label")" } }
function Again {
  # with one stage only, where the player has two hearts more than the game gives
  if ($order.Count -lt 2) { return 'not tried: a design of one stage' }
  foreach ($x in $order[($order.Count - 1)..1]) { Send "divine stage lock $x" | Out-Null }
  $said = @((Send 'testkit strength dies Tester'), (Send 'testkit strength player Tester died'), (Send 'testkit strength hurt Tester 22.5'), (Send 'testkit player remove Tester'),
    (Send 'testkit player spawn Tester'), (Send 'testkit strength player Tester rejoined'), (Send 'testkit strength hurt Tester 21.5'), (Send 'testkit strength leavestheend Tester'), (Send 'testkit strength player Tester fromtheend'))
  foreach ($x in $order[1..($order.Count - 1)]) { Send "divine stage unlock $x" | Out-Null }
  foreach ($x in 'died', 'rejoined', 'fromtheend') { $phases.Add("$x|$($order[0])") }
  ($said | ForEach-Object { $_ -replace '^.*testkit: ', '' }) -join '; '
}
function Read-Items([string]$label) {
  Write-Output "   [$label] $((Send "testkit strength items $label") -replace '^.*testkit: ', '')"
  $told = (Send 'divine strength told') -replace '^.*divine: ', ''
  [IO.File]::WriteAllText((Join-Path $runDir "data\$label-told.txt"), $told + "`n", $utf8)
  Write-Output "   [$label] $told"
}
function Kept([string]$label) { if (-not $ItemsOnly -and -not $PowersOnly) { Write-Output "   [$label] $((Send "testkit strength kept $label") -replace '^.*testkit: ', '')" } }

try {
  Send 'gamerule doMobSpawning false' | Out-Null
  Send 'gamerule doDaylightCycle false' | Out-Null
  Send 'gamerule mobGriefing false' | Out-Null
  Send 'gamerule naturalRegeneration false' | Out-Null   # a player left a little hurt is read as hurt
  Send 'time set 2496000' | Out-Null   # day 104, a full moon: vanilla's mobs already dress better by themselves
  Write-Output "   $(Send 'testkit player spawn Tester')"
  Send 'effect give Tester minecraft:resistance infinite 4 true' | Out-Null
  $last = (Send 'testkit strength last') -replace '^.*testkit: ', ''
  [IO.File]::WriteAllText((Join-Path $runDir 'data\last.txt'), $last + "`n", $utf8)
  Phase 'norules' @() -Everywhere
  Write-Output "   [norules] $((Send 'testkit strength items norules') -replace '^.*testkit: ', '')"
  Set-Sight 'norules'
  if (-not $Instance) { $b0 = (Send 'testkit strength bench 40') -replace '^.*testkit: ', ''; Write-Output "   [norules] $b0" }
  Phase 'norules2' @()
  # the lines read in game, the way the owner tries a change without restarting
  Copy-Item -LiteralPath $scalingCfg -Destination (Join-Path $srvDir 'config\divine_scaling.json') -Force
  Write-Output "   $(Send 'divine reload')"
  Phase 'base' @() -Everywhere
  Read-Items 'base'
  $cases = (Send 'testkit strength cases Tester') -replace '^.*?testkit: ', ''
  [IO.File]::WriteAllText((Join-Path $runDir 'data\base-cases.txt'), $cases + "`n", $utf8)
  Write-Output ($cases -split "`n" | ForEach-Object { "   [base] $_" })
  Write-Output "   [base] $(Read-Game 'wield Tester base')"
  Write-Output "   [base] $(Read-Game ("uses base $Items".Trim()) 45)"
  if (-not $ItemsOnly) {
  Write-Output "   [base] $((Send 'testkit strength keep') -replace '^.*testkit: ', '')"
  Kept 'base'
  if (-not $Instance) { $bench = (Send 'testkit strength bench 40') -replace '^.*testkit: ', ''
  [IO.File]::WriteAllText((Join-Path $runDir 'data\bench.txt'), "without a design: $b0`nwith one: $bench`n", $utf8)
  Write-Output "   [base] $bench"
  if ($Mobs -or -not $Items) { Write-Output "   [base] $(Read-Game "fight base $FightSeconds$onlyMobs")" } }
  if (-not $PowersOnly) {
  Write-Output "   [base] an arrow whose shooter is gone: $(Read-Game 'orphan base-orphan minecraft:skeleton')"
  Write-Output "   [base] $(Read-Game 'wither base')"
  Write-Output "   [base] $((Send 'testkit strength raid base') -replace '^.*testkit: ', '')"
  } }
  Set-Sight 'base'
  $open = @()
  foreach ($s in $order) {
    $open += $s
    Write-Output "   $(Send "divine stage unlock $s")"
    if ($s -eq $order[-1]) { Phase $s $open -Everywhere } else { Phase $s $open }
    Kept $s
  }
  if (-not $ItemsOnly -and ($Mobs -or -not $Items)) {
    Write-Output "   [$($order[-1])] $(Read-Game "fight $($order[-1]) $FightSeconds$onlyMobs")"
    Write-Output "   [$($order[-1])] $(Read-Game "wither $($order[-1])")"
  }
  Set-Sight $order[-1]
  # the player dies and comes back; then, a little hurt, leaves and joins again
  Write-Output "   [$($order[0])] $(Again)"
  # through a portal: a creature that changes dimension is made anew from what the old one had
  # (to a place no reading used: asked twice to keep one loaded, the game forgets to save that it should)
  Send 'execute in minecraft:the_nether run forceload add 1000 1000' | Out-Null
  Start-Sleep -Seconds 2
  Send 'execute in minecraft:the_nether run tp @e[tag=divine_strength_kept] 1000 100 1000' | Out-Null
  Start-Sleep -Seconds 2
  $phases.Add("portal|$($open -join ',')")
  # their land there may still be being made (a large pack): asked until they are there, 40 s at most
  if (-not $ItemsOnly -and -not $PowersOnly) { for ($k = 0; $k -lt 20 -and (Send 'testkit strength kept portal') -notmatch 'kept: [1-9]'; $k++) { Start-Sleep -Seconds 2 } }
  Kept 'portal'
  if (-not $NoRestart -and -not $Instance -and -not $PowersOnly) {
    Write-Output '   the server stops and starts again, the same world'
    & $server -Name $srvName -Stop | Out-Null
    Copy-Item -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Destination (Join-Path $runDir 'server-1.log') -Force
    $again = $bootArgs.Clone(); $again.KeepWorld = $true; $again.ExtraConfig = @($stageCfg, $scalingCfg)
    $r = Invoke-Native { & $server @again }
    if ($r.Code -ne 0) { Write-Output $r.Out; throw 'the server did not start again' }
    $ready = (Send 'testkit strength ready') -replace '^.*testkit: ', ''
    [IO.File]::WriteAllText((Join-Path $runDir 'data\ready.txt'), $ready + "`n", $utf8)
    Write-Output "   [restarted] $ready"
    $phases.Add("restarted|$($open -join ',')")
    # their land is read in the background once the server runs: asked until they are there, 30 s at most
    for ($k = 0; $k -lt 15; $k++) { Start-Sleep -Seconds 2; if ((Send 'testkit strength kept restarted') -match 'kept: [1-9]') { break } }
    Kept 'restarted'
    Send 'testkit player spawn Tester' | Out-Null   # with what was saved of them
    Write-Output "   [restarted] $((Send 'testkit strength player Tester restarted') -replace '^.*testkit: ', '')"
  }
  for ($i = $order.Count - 1; $i -ge 0; $i--) { Send "divine stage lock $($order[$i])" | Out-Null }
  if (-not $Instance) { Phase 'locked' @() }
  $reverse = @($order[($order.Count - 1)..0])
  foreach ($s in $reverse) { Send "divine stage unlock $s" | Out-Null }
  Write-Output "   $(Send 'divine stage list')"
  Phase 'reordered' $reverse
  Write-Output "   $(Send 'reload')"
  # the reload finishes over the next ticks: go on once divine_scaling says it followed it
  $done = $false
  for ($k = 0; $k -lt 90 -and -not $done; $k++) { Start-Sleep -Seconds 2; $done = (Send 'divine strength') -match '\(datapack reload\)' }
  if (-not $done) { throw 'after /reload, divine_scaling never said it followed the datapack reload (180 s)' }
  Phase 'reloaded' $reverse
  Kept 'reloaded'
  Read-Items 'reloaded'   # every stage open, after a reload: items are as at the start (D-039)
} finally {
  & $server -Name $srvName -Stop | Out-Null
}
Write-Output ("== read in {0:N0} s; checking" -f ((Get-Date) - $t0Run).TotalSeconds)
foreach ($f in Get-ChildItem -LiteralPath $kitDir -Filter 'strength-*.json' -File -ErrorAction SilentlyContinue) { Copy-Item -LiteralPath $f.FullName -Destination (Join-Path $runDir 'data') -Force }
$srvLog = Join-Path $srvDir 'logs\latest.log'
if (Test-Path -LiteralPath $srvLog) { Copy-Item -LiteralPath $srvLog -Destination (Join-Path $runDir 'server-2.log') -Force }
[IO.File]::WriteAllText((Join-Path $runDir 'phases.txt'), (($phases -join "`n") + "`n"), $utf8)
}

if ($CheckOnly) { $report = Join-Path $runDir 'check.md' }
else { $reportDir = Join-Path $ws 'analysis\scaling'; New-Item -ItemType Directory -Force -Path $reportDir | Out-Null; $report = Join-Path $reportDir "strength-$Name.md" }
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'StrengthTest.java') $runDir $gen $report $Name }
Write-Output $r.Out
exit $r.Code
