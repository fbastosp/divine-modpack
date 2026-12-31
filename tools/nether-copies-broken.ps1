<#
.SYNOPSIS
  One copy that can't be made: do the game, the normal Nether and the other copies go on without it? (C-31, D-112)
  A test mod (tests\nether-broken) gives the Nether a definition that can't be read. The normal Nether leaves the mod out, one
  copy allows it, one doesn't: the server must start, the good copy and the normal Nether be there, the bad one not, and the
  log say why. Exit 0 = so.
#>
param([string]$Name = 'nether-broken', [string]$Memory = '3G')
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent; $server = Join-Path $PSScriptRoot 'server.ps1'; $work = Join-Path $ws ".cache\nether-copies\$Name"
New-Item -ItemType Directory -Force -Path "$work\mods" | Out-Null
$jar = Join-Path (Split-Path (Get-Command java).Source) 'jar.exe'; if (-not (Test-Path $jar)) { $jar = (Get-ChildItem 'C:\Program Files\Eclipse Adoptium\*17*\bin\jar.exe' | Select-Object -First 1).FullName }
& $jar --create --no-manifest --file "$work\mods\nether_broken.jar" -C (Join-Path $ws 'tests\nether-broken') .
[IO.File]::WriteAllText("$work\divine_worldgen.json", '{"dimensions": {"minecraft:the_nether": {"mode": "blacklist", "match": ["nether_broken"]}}, "copies": [{"id": "bad", "of": "minecraft:the_nether", "allow": ["nether_broken"]}, {"id": "good", "of": "minecraft:the_nether", "allow": []}]}')
$mine = 'divine_stage', 'divine_worldgen', 'divine_patches'; $built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') $mine)
$jars = foreach ($m in $mine) { $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
$null = & $server -Name $Name -ModsFrom "$work\mods" -ExtraMods $jars -ExtraConfig "$work\divine_worldgen.json" -Memory $Memory -KeepRunning 2>&1
if ($LASTEXITCODE -ne 0) { Write-Output 'WRONG: the server did not start'; exit 1 }
$fails = 0
try {
  foreach ($q in @('minecraft:the_nether', $true), @('divine_worldgen:good', $true), @('divine_worldgen:bad', $false)) {
    $r = (& $server -Name $Name -Rcon "execute in $($q[0]) positioned 0 64 0 run divineworldgen snapshot b$($q[0] -replace '\W', '') 1") -join ' '
    $there = $r -match 'blocks'; if ($there -ne $q[1]) { $fails++ }
    Write-Output "$(if ($there -eq $q[1]) { 'as expected' } else { 'WRONG' }): $($q[0]) $(if ($there) { 'is there' } else { 'is not there: ' + $r.Substring(0, [math]::Min(80, $r.Length)) })"
  }
  $said = Select-String (Join-Path $ws ".cache\servers\$Name\logs\latest.log") -Pattern "copy 'bad' could not be made" | Select-Object -First 1
  if (-not $said) { $fails++ }; Write-Output "$(if ($said) { 'as expected' } else { 'WRONG' }): the log says why: $(if ($said) { ($said.Line -replace '^.*?\]: ', '') })"
} finally { & $server -Name $Name -Stop | Out-Null; Remove-Item (Join-Path $ws ".cache\servers\$Name\divine_worldgen\snapshot-b*.bin") -ErrorAction SilentlyContinue }
Write-Output "RESULT: $(if ($fails) { "$fails WRONG" } else { 'PASS' })"; exit $(if ($fails) { 1 } else { 0 })
