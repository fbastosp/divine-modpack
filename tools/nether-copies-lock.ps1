<#
.SYNOPSIS
  Does what a mod adds to vanilla's Nether biomes in code wait for its stage, in the normal Nether and in a copy that allows it? (D-112)
  One server with BetterNether behind a stage: its ores in new land before the stage (none), with it open (some), closed
  again (none). Its biomes' own ground isn't asked: biomes don't wait for stages (D-035). Exit 0 = as expected.
.EXAMPLE
  tools\nether-copies-lock.ps1 -ModsFrom <a folder with BetterNether and what it needs>
#>
param([Parameter(Mandatory)][string]$ModsFrom, [string]$Name = 'nether-lock', [string]$Memory = '4G')
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent; $server = Join-Path $PSScriptRoot 'server.ps1'; $utf8 = New-Object Text.UTF8Encoding($false)
$gen = Join-Path $ws ".cache\nether-copies\$Name\generated"
$said = & (Join-Path $PSScriptRoot 'progression.ps1') -Design (Join-Path $ws 'docs\progression\test-design-nether-lock.yaml') -Out $gen; if ($LASTEXITCODE -ne 0) { throw "the design has errors: $said" }
$cfg = Join-Path $gen 'config\divine_worldgen.json'; $text = [IO.File]::ReadAllText($cfg, $utf8); $at = $text.IndexOf('{')
[IO.File]::WriteAllText($cfg, $text.Substring(0, $at + 1) + ' "copies": [{"id": "crazy", "of": "minecraft:the_nether", "allow": ["betternether"]}],' + $text.Substring($at + 1), $utf8)
$mine = 'divine_stage', 'divine_worldgen', 'divine_patches'; $built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') $mine)
$jars = foreach ($m in $mine) { $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
$null = & $server -Name $Name -ModsFrom (Resolve-Path -LiteralPath $ModsFrom).Path -ExtraMods $jars -ExtraConfig (Join-Path $gen 'config\divine_stage.json'), $cfg -Memory $Memory -NoHookCheck -KeepRunning 2>&1
if ($LASTEXITCODE -ne 0) { throw 'server did not boot' }
function Send([string]$c) { ((& $server -Name $Name -Rcon $c) -join ' ').Trim() }
$fails = 0
try {
  foreach ($p in @('before the stage', 784, -848, $false), @('the stage open', 3000, 3000, $true), @('closed again', -2000, 1500, $false)) {
    if ($p[0] -eq 'the stage open') { $null = Send 'divine stage unlock nether_two' } elseif ($p[0] -eq 'closed again') { $null = Send 'divine stage lock nether_two' }
    foreach ($d in 'minecraft:the_nether', 'divine_worldgen:crazy') {
      $r = Send "execute in $d positioned $($p[1]) 64 $($p[2]) run divineworldgen ores 2"
      if ($r -notmatch 'ore blocks per chunk (.*)$') { throw "unexpected: $r" }
      $his = ([regex]::Matches($Matches[1], '(cincinnasite|nether_ruby|nether_lapis|nether_redstone) [\d.]+') | ForEach-Object { $_.Value }) -join ', '
      $ok = [bool]$his -eq $p[3]; if (-not $ok) { $fails++ }
      Write-Output "$(if ($ok) { 'as expected' } else { 'WRONG' }): $($p[0]), $($d): its ores a chunk: $(if ($his) { $his } else { 'none' })"
    }
  }
} finally { & $server -Name $Name -Stop | Out-Null }
Write-Output "RESULT: $(if ($fails) { "$fails WRONG" } else { 'PASS' })"; exit $(if ($fails) { 1 } else { 0 })
