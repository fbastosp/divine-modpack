<#
.SYNOPSIS
  Is a copy of the Nether the Nether in all it does, does each of its settings work, and did the rest stay as it was? (D-112)

  Start 1, only with -Before (an older divine_worldgen jar): an overworld copy and the normal Nether, every block saved.
  Start 2, today's build: both compared with that; then the same questions in the real Nether (the yardstick), in a copy
  of it on the same seed ("twin": every answer must be the yardstick's) and in one with every behaviour off ("mild": every
  behaviour must be gone, so each check is seen failing too): what spawns, where the nearest fortress and bastion are, how
  far lava flows, whether a piglin turns, whether a bed and a respawn anchor explode, whether a nether portal lights.
  1 block for 8 is the portal's test. Exit 0 = all as expected. Report: analysis\worldgen\nether-behaviour.md
.EXAMPLE
  tools\nether-copies-test.ps1 -Before .cache\nether-copies\before\divine_worldgen-1.5.0.jar
#>
param([string]$Before, [string]$Name = 'nether-behaviour', [string]$Memory = '4G')
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent
$server = Join-Path $PSScriptRoot 'server.ps1'
$work = Join-Path $ws ".cache\nether-copies\$Name"
$none = Join-Path $work 'mods'
New-Item -ItemType Directory -Force -Path $none | Out-Null
$cfg = Join-Path $work 'divine_worldgen.json'
$utf8 = New-Object Text.UTF8Encoding($false)
$built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_stage, divine_worldgen, divine_tools)
$jars = @{}
foreach ($m in 'divine_stage', 'divine_worldgen', 'divine_tools') { $jars[$m] = $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
$plain = '{"id": "plain", "allow": [], "seed": 77}'
$off = '{"one_for_eight": false, "heat": false, "beds_explode": false, "respawn_anchors": false, "piglins_safe": false, "nether_portals": false}'
function Send([string]$c) { ((& $server -Name $Name -Rcon $c) -join ' ').Trim() }
function Boot([string]$worldgen, [string]$copies) {
  [IO.File]::WriteAllText($cfg, '{"copies": [' + $copies + ']}', $utf8)
  $null = & $server -Name $Name -ModsFrom $none -ExtraMods $jars.divine_stage, $worldgen, $jars.divine_tools -ExtraConfig $cfg -Memory $Memory -KeepRunning 2>&1
  if ($LASTEXITCODE -ne 0) { throw 'server did not boot' }
}
$lines = New-Object Collections.Generic.List[string]; $script:fails = 0
function Judge([string]$what, [bool]$ok, [string]$saw) {
  if (-not $ok) { $script:fails++ }
  $l = "| $what | $(if ($ok) { 'as expected' } else { '**WRONG**' }) | $saw |"; $lines.Add($l); Write-Output $l
}
$places = @(@('divine_worldgen:plain', '0 0'), @('divine_worldgen:plain', '3000 3000'), @('minecraft:the_nether', '784 -848'), @('minecraft:the_nether', '3000 3000'))
function Snap([int]$i) { $x, $z = $places[$i][1] -split ' '; Send "execute in $($places[$i][0]) positioned $x 64 $z run divineworldgen snapshot before$i 2" }
if ($Before) {
  Remove-Item -Path (Join-Path $ws ".cache\servers\$Name\divine_worldgen\snapshot-before*.bin") -Force -ErrorAction SilentlyContinue
  Boot (Resolve-Path -LiteralPath $Before).Path $plain
  try { for ($i = 0; $i -lt $places.Count; $i++) { $r = Snap $i; if ($r -notmatch 'saved from') { throw "no snapshot: $r" } } } finally { & $server -Name $Name -Stop | Out-Null }
}
Boot $jars.divine_worldgen ($plain + ', {"id": "twin", "of": "minecraft:the_nether", "allow": [], "seed": -1331462737}, {"id": "mild", "of": "minecraft:the_nether", "allow": [], "seed": -1331462737, "as_nether": ' + $off + '}')
try {
  if ($Before) { for ($i = 0; $i -lt $places.Count; $i++) {
    $r = Snap $i
    if ($r -notmatch 'blocks (\d+), different (\d+);.*?biome different (\d+)') { throw "unexpected: $r" }
    $share = 100.0 * $Matches[2] / $Matches[1]
    Judge "$($places[$i][0]) at $($places[$i][1]) against the older build" ($Matches[3] -eq '0' -and $share -lt 0.5) ("{0:N3}% of blocks differ, {1} columns of another biome" -f $share, $Matches[3])
  } }
  $dims = 'minecraft:the_nether', 'divine_worldgen:twin', 'divine_worldgen:mild'
  $null = Send 'testkit player spawn Tester'; $null = Send 'gamemode creative Tester'
  foreach ($d in $dims) {
    foreach ($c in 'forceload add 0 0 31 15', 'fill -1 89 -1 32 97 16 minecraft:bedrock', 'fill 0 90 0 31 96 15 minecraft:air', 'fill 16 90 0 16 96 15 minecraft:bedrock',
      'setblock 2 90 8 minecraft:lava', 'summon minecraft:piglin 28 90 4 {Tags:["probe"],PersistenceRequired:1b}',
      'fill 20 90 12 23 94 12 minecraft:obsidian', 'fill 21 91 12 22 93 12 minecraft:air', 'setblock 21 91 12 minecraft:fire') { $null = Send "execute in $d run $c" }
  }
  $saw = @{}
  foreach ($d in $dims) {
    $s = [ordered]@{}
    foreach ($k in 'monster', 'creature') { $s["spawns: $k"] = (Send "execute in $d positioned 784 64 -848 run divineworldgen spawns $k") }
    foreach ($k in 'fortress', 'bastion_remnant') { $s["nearest $k"] = (Send "execute in $d positioned 0 64 0 run divineworldgen find minecraft:$k") -replace [regex]::Escape($d), 'HERE' }
    $s['a nether portal lights'] = (Send "execute in $d if block 22 93 12 minecraft:nether_portal") -match 'passed'
    $saw[$d] = $s
  }
  Start-Sleep -Seconds 18   # a piglin turns after 300 ticks, 15 seconds on time. (Its place is named: a selector without one looks in every dimension.)
  $gone = (Get-Date).AddSeconds(30)   # a server behind its time needs longer: the one that must turn is waited for, then all three are asked
  while ((Get-Date) -lt $gone -and (Send "execute in $($dims[2]) if entity @e[type=minecraft:piglin,tag=probe,x=17,y=90,z=0,dx=14,dy=6,dz=15]") -match 'passed') { Start-Sleep -Seconds 2 }
  foreach ($d in $dims) {
    $s = $saw[$d]
    $s['lava reaches 6 blocks'] = (Send "execute in $d if block 8 90 8 minecraft:lava") -match 'passed'
    $s['a piglin stays one'] = (Send "execute in $d if entity @e[type=minecraft:piglin,tag=probe,x=17,y=90,z=0,dx=14,dy=6,dz=15]") -match 'passed'
    $null = Send "testkit tp Tester 26 90 8 $d"
    $null = Send "execute in $d run setblock 28 90 8 minecraft:red_bed[facing=east,part=foot]"; $null = Send "execute in $d run setblock 29 90 8 minecraft:red_bed[facing=east,part=head]"
    $s['a bed was there'] = (Send "execute in $d if block 29 90 8 minecraft:red_bed") -match 'passed'
    $null = Send 'testkit open Tester 28 90 8'
    $s['a bed explodes'] = -not ((Send "execute in $d if block 29 90 8 minecraft:red_bed") -match 'passed')
    $null = Send "testkit tp Tester 26 90 8 $d"; $null = Send "execute in $d run setblock 28 90 8 minecraft:respawn_anchor[charges=1]"
    $null = Send 'testkit open Tester 28 90 8'
    $s['a respawn anchor works'] = (Send "execute in $d if block 28 90 8 minecraft:respawn_anchor") -match 'passed'
  }
  $real = $saw[$dims[0]]
  foreach ($k in $real.Keys) {
    $a = "$($real[$k])"; $b = "$($saw[$dims[1]][$k])"; $c = "$($saw[$dims[2]][$k])"
    $behaviour = $real[$k] -is [bool]
    if ($behaviour) { Judge "the real Nether: $k" ($a -eq 'True') $a }
    elseif ($a.Length -lt 20) { Judge "the real Nether: $k" $false "no answer: $a" }
    Judge "a copy: $k" ($a -eq $b) $(if ($a -eq $b) { 'the same: ' + $a.Substring(0, [math]::Min(160, $a.Length)) } else { "Nether: $a; copy: $b" })
    if ($behaviour -and $k -ne 'a bed was there') { Judge "a copy with it off: $k" ($c -eq 'False') $c }
  }
} finally { & $server -Name $Name -Stop | Out-Null }
$head = "# A copy of the Nether: does it do what the Nether does?`n`nGenerated by ``tools\nether-copies-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'), our mods only. What is asked: the script's own header.`n`n| What | Judged | Seen |`n|---|---|---|`n"
[IO.File]::WriteAllText((Join-Path $ws 'analysis\worldgen\nether-behaviour.md'), $head + ($lines -join "`n") + "`n`nResult: **$(if ($script:fails) { "$($script:fails) WRONG" } else { 'PASS' })**`n", $utf8)
Write-Output "RESULT: $(if ($script:fails) { "$($script:fails) WRONG" } else { 'PASS' }) ($($lines.Count) checks)"
exit $(if ($script:fails) { 1 } else { 0 })
