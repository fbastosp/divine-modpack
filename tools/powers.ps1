<#
.SYNOPSIS
  What the mobs, bosses and items of a set of mods do beyond their stats: hits, effects, healing, explosions, helpers, cooldowns.
.DESCRIPTION
  Reads it from the code in the mods' jars (tools\PowerScan.java); nothing is run. It needs the stats of the same mods,
  measured before by tools\balance.ps1 -Name <Name>: they say which class is behind each creature and item.
  For every hit and effect it also says whether the code names who did it, and for every item when its power acts:
  what divine_scaling's general way reaches, and what it doesn't (docs/systems/scaling.md).
  It can't see what a datapack's functions do, nor what a mod changes through its own hooks into the game.
  Fabric mods are read as Connector translated them, when -Mods has a .connector folder (an instance that ran once).
  Report: analysis\balance\<Name>\powers.md; every place in the code: .cache\powers\<Name>\*.tsv. About half a minute
  for 175 mods. Exit 0 = written; 1 = a creature or an item whose class is in none of the jars (listed).
  Run it when a content mod is judged, after its strength test, and when asking what a mob or an item does.
.EXAMPLE
  tools\powers.ps1 -Name eyes-of-divine -Mods "..\Eyes of Divine (Copy)\mods"
#>
param(
  [Parameter(Mandatory = $true)][string]$Name,
  [Parameter(Mandatory = $true)][string]$Mods,
  [string]$Memory = '3G'
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$raw = Join-Path $ws ".cache\balance\$Name\raw"
foreach ($f in 'entities.json', 'items.json') { if (-not (Test-Path -LiteralPath (Join-Path $raw $f))) { throw "no stats for '$Name' ($raw\$f): run tools\balance.ps1 -Name $Name first" } }
$map = Join-Path $ws '.cache\toolchain\srg2official-1.20.1.tsv'
$libs = Join-Path $ws '.cache\servers\base-forge-1.20.1-47.4.28\libraries'
$asm = @('asm', 'asm-tree', 'asm-analysis') | ForEach-Object { Join-Path $libs "org\ow2\asm\$_\9.9.1\$_-9.9.1.jar" }
$game = @(
  (Join-Path $libs 'net\minecraftforge\forge\1.20.1-47.4.28\forge-1.20.1-47.4.28-server.jar'),
  (Join-Path $libs 'net\minecraftforge\forge\1.20.1-47.4.28\forge-1.20.1-47.4.28-universal.jar'),
  (Join-Path $libs 'net\minecraft\server\1.20.1-20230612.114412\server-1.20.1-20230612.114412-srg.jar'))
foreach ($j in @($map) + $asm + $game) { if (-not (Test-Path -LiteralPath $j)) { throw "missing $j (tools\setup.ps1 installs the toolchain and the test server's libraries)" } }
$modsDir = (Resolve-Path -LiteralPath $Mods).Path
$jars = @()
if (Test-Path -LiteralPath (Join-Path $modsDir '.connector')) { $jars += Join-Path $modsDir '.connector' }
$jars += $modsDir
$bosses = Join-Path $ws "analysis\balance\$Name\bosses.md"
if (-not (Test-Path -LiteralPath $bosses)) { $bosses = '-' }
& java "-Xmx$Memory" -cp ($asm -join ';') (Join-Path $PSScriptRoot 'PowerScan.java') $map $raw $bosses (Join-Path $ws ".cache\powers\$Name") (Join-Path $ws "analysis\balance\$Name\powers.md") @game @jars
exit $LASTEXITCODE
