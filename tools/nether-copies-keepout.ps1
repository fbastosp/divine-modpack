<#
.SYNOPSIS
  Does a mod with biomes of its own stay out of the Nethers that leave it out, and get into the copy that allows it? (D-112)
  One server with the mod: the normal Nether, whose list leaves it out, a copy that allows nothing and a copy that allows
  it. In the first two none of its biomes is possible, and the copy has none of its blocks; the third has both. Exit 0 = all as expected.
.EXAMPLE
  tools\nether-copies-keepout.ps1 -Mod betternether -ModsFrom <a folder with it and what it needs>
#>
param([Parameter(Mandatory)][string]$Mod, [Parameter(Mandatory)][string]$ModsFrom, [string]$Name = 'nether-keepout', [string]$Memory = '4G')
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent; $server = Join-Path $PSScriptRoot 'server.ps1'
$work = Join-Path $ws ".cache\nether-copies\$Name"; New-Item -ItemType Directory -Force -Path $work | Out-Null
$cfg = Join-Path $work 'divine_worldgen.json'
[IO.File]::WriteAllText($cfg, '{"dimensions": {"minecraft:the_nether": {"mode": "blacklist", "match": ["' + $Mod + '"]}}, "copies": [{"id": "bare", "of": "minecraft:the_nether", "allow": []}, {"id": "crazy", "of": "minecraft:the_nether", "allow": ["' + $Mod + '"]}]}', (New-Object Text.UTF8Encoding($false)))
$mine = 'divine_stage', 'divine_worldgen', 'divine_patches'; $built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') $mine)
$jars = foreach ($m in $mine) { $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
Remove-Item -Path (Join-Path $ws ".cache\servers\$Name\divine_worldgen\snapshot-keep*.bin") -Force -ErrorAction SilentlyContinue
$null = & $server -Name $Name -ModsFrom (Resolve-Path -LiteralPath $ModsFrom).Path -ExtraMods $jars -ExtraConfig $cfg -Memory $Memory -NoHookCheck -KeepRunning 2>&1
if ($LASTEXITCODE -ne 0) { throw 'server did not boot' }
function Send([string]$c) { ((& $server -Name $Name -Rcon $c) -join ' ').Trim() }
$fails = 0
try {
  foreach ($d in 'minecraft:the_nether', 'divine_worldgen:bare', 'divine_worldgen:crazy') {
    $in = $d -eq 'divine_worldgen:crazy'; $blocks = 0
    foreach ($p in '784 -848', '3000 3000', '-2000 1500') { $x, $z = $p -split ' '
      $r = Send "execute in $d positioned $x 64 $z run divineworldgen snapshot keep$($d -replace '\W', '')$($x -replace '-', 'm') 2"
      if ($r -notmatch "mods' blocks here") { throw "unexpected: $r" }
      if ($r -match "[{ ]$Mod=(\d+)") { $blocks += [int]$Matches[1] } }
    $t = Send "execute in $d run divineworldgen terrain"
    $biomes = if ($t -match "biomes by mod \{[^}]*\b$Mod=(\d+)") { [int]$Matches[1] } else { 0 }
    # the normal Nether is judged by its biomes: ores a mod adds to vanilla's biomes in code, without a name, still get in there (a known gap, docs\backlog.md)
    $ok = if ($in) { $blocks -gt 0 -and $biomes -gt 0 } elseif ($d -eq 'minecraft:the_nether') { $biomes -eq 0 } else { $blocks -eq 0 -and $biomes -eq 0 }
    if (-not $ok) { $fails++ }
    Write-Output "$(if ($ok) { 'as expected' } else { 'WRONG' }): $d $(if ($in) { 'allows' } else { 'leaves out' }) $($Mod): $blocks of its blocks in 75 chunks, $biomes of its biomes possible"
  }
} finally { & $server -Name $Name -Stop | Out-Null }
Write-Output "RESULT: $(if ($fails) { "$fails WRONG" } else { 'PASS' })"; exit $(if ($fails) { 1 } else { 0 })
