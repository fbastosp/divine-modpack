<#
.SYNOPSIS
  Test that locking a mod locks everything its file brings, whatever name its things carry, and that a locked mod's
  commands don't run (ModNames in divine_stage, Functions in divine_unlocks).
.DESCRIPTION
  A datapack offered as a mod has two names: its file's ("ultris_mr", given by the site that wrapped it) and its things'
  ("1_splatus:..."). It also acts by commands: functions the game runs on loading, 20 times a second, or when an
  advancement is earned. This test makes a tiny one of its own (mod "probe_mr", things "0_probe:...") with one of each: a
  recipe, a structure, an advancement with a tab, a function on loading, one on every tick, an advancement that runs a
  function and takes itself back, as such packs do to react to a player, and the two ways such packs greet one in the chat. It boots a small headless server with it behind a stage and asks the
  game itself (scores, /locate, what the test player's game shows), never our mod:
    locked       nothing of it: no recipe, no structure, no tab, no command has run
    open         all of it, its loading function run once, its ticks counting, its trigger still working for a player who
                 had done the deed while it was locked
    reloaded     the loading function run once more, by the game itself
    closed       its ticks stand still again, and its trigger is asleep
    opened again everything of the first opening, once more
  -Mods: a folder with real ones beside it (the old instance's Ultris; Towns and Towers with Cristel Lib): they go behind the same
  stage, and are asked for their own: Ultris' Giant, made of a zombie by a strength potion, and a structure of each.
  Exit 0 = everything as expected. About a minute and a half, our mods already built.
.EXAMPLE
  tools\datapack-mod-test.ps1
  tools\datapack-mod-test.ps1 -Mods .cache\two-names\mods -NoBuild
#>
param(
  [string]$Mods,                  # a folder of jars to put beside the probe, behind the same stage
  [string]$Name = 'datapack-mod',
  [switch]$NoBuild,               # our mods as they were last built (an older build: to see it fail)
  [string]$OurJars,               # or our jars from this folder, instead of .cache\mods-build (an older set: to see it fail)
  [string]$Memory = '3G'
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$runDir = Join-Path $ws ".cache\datapack-mod-test\$Name"
$srvDir = Join-Path $ws ".cache\servers\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path "$runDir\mods", "$runDir\config" | Out-Null

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { ((& $server -Name $Name -Rcon $cmd -RconTimeoutSec 120) -join ' ').Trim() }

# ---------------------------------------------------------------- the probe: a datapack in a mod file
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
$files = [ordered]@{
  'META-INF/mods.toml' = "modLoader=`"lowcodefml`"`nloaderVersion=`"[40,)`"`nlicense=`"Test only`"`nshowAsResourcePack=false`n[[mods]]`nmodId=`"probe_mr`"`nversion=`"1.0`"`ndisplayName=`"Probe: a datapack in a mod file`"`n"
  'pack.mcmeta' = '{"pack":{"pack_format":15,"description":"probe"}}'
  'data/minecraft/tags/functions/load.json' = '{"values":["0_probe:load"]}'
  'data/minecraft/tags/functions/tick.json' = '{"values":["0_probe:tick"]}'
  'data/0_probe/functions/load.mcfunction' = "scoreboard objectives add probe dummy`nscoreboard players add #loaded probe 1`ntellraw @a {`"text`":`"Probe loaded`"}`n"
  'data/0_probe/functions/tick.mcfunction' = "scoreboard players add #ticks probe 1`nexecute as @a[tag=!probe_greeted] run function 0_probe:greet`n"
  'data/0_probe/functions/greet.mcfunction' = "tellraw @s {`"text`":`"Probe greets by ticks`"}`ntag @s add probe_greeted`n"
  'data/0_probe/functions/new_player.mcfunction' = "tellraw @s {`"text`":`"Probe greets a new player`"}`ntag @s add probe_new`n"
  'data/0_probe/advancements/new_player.json' = '{"criteria":{"here":{"trigger":"minecraft:tick"}},"rewards":{"function":"0_probe:new_player"}}'
  'data/0_probe/functions/reward.mcfunction' = "scoreboard players add #rewards probe 1`nadvancement revoke @s only 0_probe:trigger`n"
  'data/0_probe/advancements/trigger.json' = '{"criteria":{"stick":{"trigger":"minecraft:inventory_changed","conditions":{"items":[{"items":["minecraft:stick"]}]}}},"rewards":{"function":"0_probe:reward"}}'
  'data/0_probe/advancements/root.json' = '{"display":{"icon":{"item":"minecraft:stick"},"title":"Probe","description":"Its tab","background":"minecraft:textures/block/stone.png"},"criteria":{"here":{"trigger":"minecraft:tick"}}}'
  'data/0_probe/recipes/made.json' = '{"type":"minecraft:crafting_shapeless","ingredients":[{"item":"minecraft:stick"},{"item":"minecraft:dirt"}],"result":{"item":"minecraft:diamond"}}'
  'data/0_probe/worldgen/structure/hut.json' = '{"type":"minecraft:igloo","biomes":"#minecraft:is_overworld","step":"surface_structures","spawn_overrides":{}}'
  'data/0_probe/worldgen/structure_set/huts.json' = '{"structures":[{"structure":"0_probe:hut","weight":1}],"placement":{"type":"minecraft:random_spread","spacing":4,"separation":2,"salt":20261229}}'
}
$zip = [IO.Compression.ZipFile]::Open("$runDir\mods\probe-1.0.jar", 'Create')
try {
  foreach ($f in $files.Keys) {
    $s = $zip.CreateEntry($f).Open(); $b = $utf8.GetBytes($files[$f]); $s.Write($b, 0, $b.Length); $s.Dispose()
  }
} finally { $zip.Dispose() }

# ---------------------------------------------------------------- the stage, and the server
$behind = @('probe_mr')
$real = @()
if ($Mods) {
  $real = @(Get-ChildItem -LiteralPath $Mods -Filter *.jar)
  $real | Copy-Item -Destination "$runDir\mods"
  if ($real.Name -like 'ultris*') { $behind += 'ultris_mr' }
  if ($real.Name -like 'Towns-and-Towers*') { $behind += 't_and_t' }
}
[IO.File]::WriteAllText("$runDir\config\divine_stage.json", (@{ stages = @(@{ id = 'later'; content = $behind }) } | ConvertTo-Json -Depth 5), $utf8)
$ours = @(foreach ($p in 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_patches', 'divine_tools') {
  if ($OurJars) { (Get-ChildItem -LiteralPath $OurJars -Filter "$p-*.jar" | Select-Object -First 1).FullName; continue }
  if (-not $NoBuild) { $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $p }; if ($r.Code -ne 0) { throw "build of $p failed:`n$($r.Out)" } }
  $v = (Select-String -LiteralPath (Join-Path $ws "mods-src\$p\gradle.properties") -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value.Trim()
  Join-Path $ws ".cache\mods-build\$p-$v.jar"
})

$bad = 0
# what the game answers to a command, against what it should say
function Expect([string]$what, [string]$cmd, [string]$pattern, [switch]$Not) {
  $a = Send $cmd
  $ok = ($a -match $pattern) -ne [bool]$Not
  if (-not $ok) { $script:bad++ }
  Write-Output ("   {0,-5} {1}{2}" -f $(if ($ok) { 'ok' } else { 'WRONG' }), $what, $(if ($ok) { '' } else { ": `"$(if ($a.Length -gt 260) { $a.Substring(0, 260) + '...' } else { $a })`"" }))
}
function Ticks { $m = [regex]::Match((Send 'scoreboard players get #ticks probe'), 'has (\d+)'); if ($m.Success) { [int]$m.Groups[1].Value } else { -1 } }
# Ultris makes a Giant of a zombie that a strength potion comes near, within 10 blocks of a player who isn't in spectator mode
function Try-Giant {
  Send 'execute at Tester run summon minecraft:zombie ~3 ~ ~ {NoAI:1b,PersistenceRequired:1b}' | Out-Null
  Send 'execute at Tester run summon minecraft:potion ~3 ~3 ~ {Item:{id:"minecraft:splash_potion",Count:1b,tag:{Potion:"minecraft:strong_strength"}}}' | Out-Null
  Start-Sleep -Seconds 3
}
$ultris = $behind -contains 'ultris_mr'; $towns = $behind -contains 't_and_t'
$t0 = Get-Date
try {
  $r = Invoke-Native { & $server -Name $Name -ModsFrom "$runDir\mods" -ExtraMods $ours -ExtraConfig "$runDir\config\divine_stage.json" -KeepRunning -Memory $Memory }
  if ($r.Code -ne 0) { throw "the server did not boot:`n$($r.Out)" }
  Write-Output "server up after $([int]((Get-Date) - $t0).TotalSeconds) s; behind the stage: $($behind -join ', ')"
  Send 'testkit player spawn Tester' | Out-Null
  Send 'gamemode creative Tester' | Out-Null
  Start-Sleep -Seconds 2

  Send 'testkit heard Tester' | Out-Null
  Write-Output 'locked:'
  Expect 'its loading function has not run' 'scoreboard players get #loaded probe' 'has \d+' -Not
  Send 'give Tester minecraft:stick' | Out-Null; Start-Sleep -Seconds 1
  Expect 'picking up a stick set nothing off' 'execute if entity @a[advancements={0_probe:trigger=true}]' 'passed' -Not
  Expect 'its recipe is not there' 'recipe give Tester 0_probe:made' 'Unlocked' -Not
  Expect 'its structure is nowhere' 'locate structure 0_probe:hut' 'nearest' -Not
  Expect 'its tab does not show' 'testkit look Tester locked shown.0_probe=0' 'AS EXPECTED'
  if ($ultris) {
    Expect 'Ultris: no tab' 'testkit look Tester locked-ultris shown.1_splatus=0' 'AS EXPECTED'
    Expect 'Ultris: its loading function has not run' 'scoreboard objectives list' 'ultris_' -Not
    Expect 'Ultris: its sanctum is nowhere' 'locate structure 1_splatus:sanctum' 'nearest' -Not
    Try-Giant
    Expect 'Ultris: a strength potion makes no Giant of a zombie' 'execute if entity @e[tag=giantzombieboss]' 'passed' -Not
    Send 'kill @e[type=!minecraft:player]' | Out-Null
  }
  if ($towns) { Expect 'Towns and Towers: its towns are nowhere' 'locate structure #towns_and_towers:town' 'nearest' -Not }

  Send 'divine stage unlock later' | Out-Null
  Start-Sleep -Seconds 2
  Write-Output 'open:'
  Expect 'its loading function ran once' 'scoreboard players get #loaded probe' 'has 1 '
  Expect 'nothing in the chat tells what opened: not its loading, nor its two ways of greeting a player' 'testkit heard Tester' 'loaded|greets' -Not
  Expect 'and both greetings did run' 'execute if entity @a[tag=probe_greeted,tag=probe_new]' 'passed'
  $a = Ticks; Start-Sleep -Seconds 1; $b = Ticks
  if ($a -gt 0 -and $b -gt $a) { Write-Output "   ok    its ticks count ($a, then $b)" } else { $bad++; Write-Output "   WRONG its ticks don't count ($a, then $b)" }
  Send 'clear Tester' | Out-Null; Send 'give Tester minecraft:stick' | Out-Null; Start-Sleep -Seconds 1
  Expect 'its trigger works, for a player who picked up a stick while it was locked' 'scoreboard players get #rewards probe' 'has [1-9]'
  Send 'recipe take Tester *' | Out-Null   # the game may have put it in the book itself
  Expect 'its recipe is there' 'recipe give Tester 0_probe:made' 'Unlocked'
  Expect 'its structure is found' 'locate structure 0_probe:hut' 'nearest'
  Expect 'its tab shows' 'testkit look Tester open complete=0_probe' 'AS EXPECTED'
  Expect 'the look goes by every name of a mod (asked for the opposite, it says so)' 'testkit look Tester open-other absent=probe_mr' 'WRONG: shown\.0_probe'
  if ($ultris) {
    Expect 'Ultris: its tab shows' 'testkit look Tester open-ultris shown.1_splatus=>0' 'AS EXPECTED'
    Expect 'Ultris: its loading function ran' 'scoreboard objectives list' 'ultris_'
    Try-Giant
    Expect 'Ultris: a strength potion makes its Giant of a zombie' 'execute if entity @e[tag=giantzombieboss]' 'passed'
    Send 'kill @e[type=!minecraft:player]' | Out-Null
  }
  if ($towns) { Expect 'Towns and Towers: its towns are found' 'locate structure #towns_and_towers:town' 'nearest' }

  Send 'reload' | Out-Null
  Start-Sleep -Seconds 6
  Write-Output 'reloaded:'
  Expect 'the game ran its loading function again' 'scoreboard players get #loaded probe' 'has 2 '
  Expect 'the test would have seen a line in the chat (the game''s own run writes it)' 'testkit heard Tester' 'Probe loaded'

  Send 'divine stage reset' | Out-Null
  Start-Sleep -Seconds 1
  Write-Output 'closed again:'
  $a = Ticks; Start-Sleep -Seconds 1; $b = Ticks
  if ($a -eq $b) { Write-Output "   ok    its ticks stand still ($b)" } else { $bad++; Write-Output "   WRONG its ticks go on ($a, then $b)" }

  $had = [int]([regex]::Match((Send 'scoreboard players get #rewards probe'), 'has (\d+)').Groups[1].Value)
  Send 'clear Tester' | Out-Null; Send 'give Tester minecraft:stick' | Out-Null; Start-Sleep -Seconds 1
  Expect 'its trigger is asleep again' 'scoreboard players get #rewards probe' "has $had "
  Send 'divine stage unlock later' | Out-Null
  Start-Sleep -Seconds 1
  Write-Output 'opened again:'
  Expect 'its loading function ran once more' 'scoreboard players get #loaded probe' 'has 3 '
  Send 'clear Tester' | Out-Null; Send 'give Tester minecraft:stick' | Out-Null; Start-Sleep -Seconds 1
  Expect 'its trigger works again' 'scoreboard players get #rewards probe' "has $had " -Not
  $c = Ticks
  if ($c -gt $b) { Write-Output "   ok    its ticks count again ($b, then $c)" } else { $bad++; Write-Output "   WRONG its ticks don't count again ($b, then $c)" }

  $log = Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Encoding UTF8 -ErrorAction SilentlyContinue
  $errs = @($log | Where-Object { $_ -match '(ERROR|FATAL)\]' -and $_ -match '\[divine\.' })
  if ($errs) { $bad++; Write-Output "   errors of ours in the log: $($errs.Count)"; $errs | Select-Object -First 5 | ForEach-Object { "      $_" } }
  $log | Where-Object { $_ -match 'divine_stage: \d+ stage\(s\)|divine_unlocks: commands' } | Select-Object -Last 4 | ForEach-Object { Write-Output "   log: $($_ -replace '^\[[^\]]*\] \[[^\]]*\] \[[^\]]*\]: ', '')" }
} finally {
  & $server -Name $Name -Stop | Out-Null
}
if (Test-Path -LiteralPath (Join-Path $srvDir 'logs\latest.log')) { Copy-Item -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Destination (Join-Path $runDir 'server.log') -Force }
Write-Output "$(if ($bad) { "NOT as expected ($bad)" } else { 'everything as expected' }), in $([int]((Get-Date) - $t0).TotalSeconds) s"
exit $(if ($bad) { 1 } else { 0 })
