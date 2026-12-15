<#
.SYNOPSIS
  The automated client test of biome values (T-31): what a run of tools\biome-test.ps1 changed, looked at in the game.
.DESCRIPTION
  Reads the plan design A's world wrote in a biome-test run (.cache\biome-test\<Run>\data\plan-a_<n>.json: the places
  where the land changed, each kind "gained X" and "lost X", and what the land holds there before and after), writes a
  client script (tests\client\biome-lists-<Run>-<Phase>.json) and runs it with tools\client-test.ps1 on the run's mods
  and the phase's settings: a new world on the test's seed, in spectator mode with clouds off, at each place a view from
  90 blocks over the ground and one from 30 over it, and the biome at the ground checked (in phase "a" what the edited
  lists give, in "none" what the pack's lists give: the same places in both worlds); then the searches for the biomes
  design A takes out (not found with it, found without). -Portal COPY: the copy's portal built and lit in the
  overworld, walked into, the copy looked at, and the portal walked into again back to the overworld (both ways).
  Exit 0 = every expectation held. The screenshots are for a person: look at them (T-31).
.EXAMPLE
  tools\biome-client.ps1 -Run lists-tf -Phase a
  tools\biome-client.ps1 -Run lists-tropics -Phase a -Portal tropics -Memory 4G
#>
param(
  [Parameter(Mandatory = $true)][string]$Run,
  [string]$RunsFrom,              # the folder holding biome-test runs (default: this checkout's .cache\biome-test; a second checkout's when the run was made there, T-21)
  [ValidateSet('a', 'none')][string]$Phase = 'a',
  [int]$PerKind = 1,              # places per kind of change
  [int]$MaxPlaces = 10,           # per dimension (a copy's places aren't crowded out by the overworld's: 2026-12-15)
  [int]$Load = 500,               # ticks to let a new place load
  [string]$Portal,                # an overworld copy whose portal is walked through, both ways
  [string]$Memory = '4G',
  [int]$Timeout = 1800
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $RunsFrom) { $RunsFrom = Join-Path $ws '.cache\biome-test' }
$runDir = Join-Path $RunsFrom $Run
$data = Join-Path $runDir 'data'
if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.txt'))) { throw "no finished biome-test run named $Run" }
$utf8 = New-Object Text.UTF8Encoding($false)
$dims = @()
foreach ($line in Get-Content -LiteralPath (Join-Path $runDir 'phases.txt') -Encoding UTF8) { if ($line -like 'a|*') { $dims = ($line.Split('|')[1]).Split(',') } }
if (-not $dims.Count) { throw "the run $Run has no phase a" }
$steps = New-Object System.Collections.Generic.List[object]
$steps.Add(@{ wait = 60 })
foreach ($c in 'gamemode spectator @s', 'gamerule doDaylightCycle false', 'time set noon', 'weather clear', 'gamerule doMobSpawning false') { $steps.Add(@{ command = $c }) }
$n = 0
for ($i = 0; $i -lt $dims.Count; $i++) {
  $dim = $dims[$i]
  $planFile = Join-Path $data "plan-a_$i.json"
  if (-not (Test-Path -LiteralPath $planFile)) { continue }
  $plan = Get-Content -LiteralPath $planFile -Raw -Encoding UTF8 | ConvertFrom-Json
  $short = ($dim -replace '^[a-z_]+:', '') -replace '[^a-z0-9]+', '-'
  $nDim = 0
  foreach ($k in $plan.places.byKind.PSObject.Properties) {
    if ($k.Name -eq 'tie') { continue }
    $j = 0
    foreach ($p in $k.Value.places) {
      if ($j -ge $PerKind -or $nDim -ge $MaxPlaces) { break }
      $j++; $n++; $nDim++
      $label = "$Phase-$short-" + (($k.Name -replace '[^a-z0-9]+', '-').Trim('-')) + "-$j"
      $expect = if ($Phase -eq 'a') { $p.after } else { $p.before }
      $x = [int]$p.x; $z = [int]$p.z
      $steps.Add(@{ command = "execute in $dim run tp @s $x 200 $($z + 33) 180 70" })
      $steps.Add(@{ wait = $Load })
      $steps.Add(@{ command = "execute in $dim positioned $x 0 $z positioned over motion_blocking run tp @s ~ ~90 ~33 180 70" })
      $steps.Add(@{ wait = 160 })
      $steps.Add(@{ screenshot = "$label-above" })
      $steps.Add(@{ command = "execute in $dim positioned $x 0 $z positioned over motion_blocking run tp @s ~ ~30 ~40 180 25" })
      $steps.Add(@{ wait = 100 })
      $steps.Add(@{ screenshot = "$label-near" })
      $steps.Add(@{ command = "execute in $dim positioned $x 0 $z positioned over world_surface if biome ~ ~-1 ~ $expect"; expect = 'Test passed' })
    }
  }
  # the searches: what design A takes out is not found with it, and is found without it
  $cfgA = Join-Path $runDir 'generated-a\config\divine_worldgen.json'
  if (Test-Path -LiteralPath $cfgA) {
    $c = Get-Content -LiteralPath $cfgA -Raw -Encoding UTF8 | ConvertFrom-Json
    $d = $c.biomes.$dim
    if ($d -and $d.never) {
      foreach ($b in @($d.never)) {
        if ($b -notmatch '^[a-z0-9_.-]+:[a-z0-9_./-]+$') { continue }
        $s = @{ command = "execute in $dim run locate biome $b" }
        if ($Phase -eq 'a') { $s.expect = 'Could not find' } else { $s.expectNot = 'Could not find' }
        $steps.Add($s)
      }
    }
  }
}
if ($Portal) {
  # the copy's portal, both ways: built and lit on a glass floor high over the overworld's spawn, walked into, and back
  $steps.Add(@{ command = 'execute in minecraft:overworld run fill -4 219 -4 10 219 9 minecraft:glass' })
  $steps.Add(@{ command = 'execute in minecraft:overworld run tp @s 0.5 220 0.5 -90 35' })
  $steps.Add(@{ wait = 200 })
  $steps.Add(@{ command = 'gamemode creative @s' })
  $steps.Add(@{ command = "execute in minecraft:overworld run divineworldgen testportal $Portal 4 220 0"; expect = 'lit in minecraft:overworld' })
  $steps.Add(@{ wait = 60 })
  $steps.Add(@{ command = 'execute in minecraft:overworld run tp @s 5.5 220 6.5 180 -5' })
  $steps.Add(@{ wait = 40 })
  $steps.Add(@{ screenshot = "$Phase-portal-lit-overworld" })
  $steps.Add(@{ command = 'execute in minecraft:overworld if block 5 221 0 cpapireforged:custom_portal_block'; expect = 'Test passed' })
  $steps.Add(@{ command = 'execute in minecraft:overworld run tp @s 5.5 221 0.5 -90 0' })
  $steps.Add(@{ wait = 240 })
  $steps.Add(@{ command = "execute if entity @s[nbt={Dimension:`"divine_worldgen:$Portal`"}]"; expect = 'Test passed' })
  $steps.Add(@{ screenshot = "$Phase-arrived-in-$Portal" })
  $steps.Add(@{ command = 'execute as @s at @s if block ~ ~ ~ cpapireforged:custom_portal_block'; expect = 'Test passed' })
  $steps.Add(@{ command = 'execute as @s at @s run tp @s ~ ~ ~5 180 -5' })
  $steps.Add(@{ wait = 120 })
  $steps.Add(@{ screenshot = "$Phase-$Portal-portal-from-the-south" })
  $steps.Add(@{ command = 'execute as @s at @s run tp @s ~ ~ ~-5 0 0' })
  $steps.Add(@{ wait = 240 })
  $steps.Add(@{ command = 'execute if entity @s[nbt={Dimension:"minecraft:overworld"}]'; expect = 'Test passed' })
  $steps.Add(@{ screenshot = "$Phase-back-in-the-overworld" })
  $steps.Add(@{ command = 'gamemode spectator @s' })
}
$script = Join-Path $ws "tests\client\biome-lists-$Run-$Phase.json"
$o = [ordered]@{
  _about = "Biome values in the lists as a player sees them ($Run, phase $Phase): $n places the design changed (written by tools\biome-client.ps1 from .cache\biome-test\$Run\data\plan-a_*.json), seen from above and near the ground, the biome at the ground checked ($(if ($Phase -eq 'a') { 'what the edited lists give' } else { 'what the pack''s lists give' })); the searches for what the design takes out$(if ($Portal) { "; the copy $Portal's portal walked through both ways" })."
  timeoutTicks = 4000 + (400 + $Load) * $n + $(if ($Portal) { 2000 } else { 0 })
  steps = $steps
}
[IO.File]::WriteAllText($script, ($o | ConvertTo-Json -Depth 6), $utf8)
Write-Output "wrote $script ($n places, $($steps.Count) steps)"
# the run's mods and the phase's settings
$cfg = @()
$copies = Join-Path $runDir "with-copies-$Phase\divine_worldgen.json"
if ($Phase -eq 'a') {
  $cfg += $(if (Test-Path -LiteralPath $copies) { $copies } else { Join-Path $runDir 'generated-a\config\divine_worldgen.json' })
  $cfg += Join-Path $runDir 'generated-a\config\divine_stage.json'
} else {
  $cfg += $(if (Test-Path -LiteralPath $copies) { $copies } else { Join-Path $runDir 'none-cfg\divine_worldgen.json' })
}
$mods = Join-Path $runDir 'mods'
$args2 = @{ Name = "bl-$Run-$Phase"; Script = $script; ExtraConfig = $cfg; Timeout = $Timeout; Memory = $Memory; NoClouds = $true }
if (Test-Path -LiteralPath $mods) { $args2.ModsFrom = $mods }
& (Join-Path $PSScriptRoot 'client-test.ps1') @args2
exit $LASTEXITCODE
