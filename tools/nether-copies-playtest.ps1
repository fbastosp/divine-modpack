<#
.SYNOPSIS
  Are the game's own Nether and overworld vanilla, block for block, while mods they leave out are installed, and does each copy hold its own? (D-112)
  Start 1: our mods only, the land saved. Start 2: the mods of -ModsFrom with the settings of -Settings: the Nether and the
  overworld compared with it: no other biome, no block of a mod, the same amounts (what is more of one block and less of
  another) and in the same places. The game never makes the same land twice exactly (jungles and basalt deltas: up to 1.3% of blocks), so start 1 is done twice and what differs there is the measure: at most 0.5% more. Then which mods' blocks and biomes each dimension has. Exit 0 = as expected.
.EXAMPLE
  tools\nether-copies-playtest.ps1 -ModsFrom .cache\nether-copies\playtest2-mods
.EXAMPLE
  tools\nether-copies-playtest.ps1 -ModsFrom .cache\nether-copies\playtest2-mods -Against .cache\nether-copies\playtest2-nobcl -Same copy,plenty -Seed another
  (start 1 with the same mods but BCLib and the mods built on it, and the same settings: these copies are compared too)
#>
param([Parameter(Mandatory)][string]$ModsFrom, [string]$Settings, [string]$Name = 'nether-playtest', [string]$Memory = '4G', [switch]$KeepFirst,
  [string]$Seed = 'divine', [string]$Against, [string[]]$Same = @(),
  [string]$Jar) # another build of divine_worldgen, to see the test fail
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent; $server = Join-Path $PSScriptRoot 'server.ps1'
if (-not $Settings) { $Settings = Join-Path $ws 'tests\client\nether-copies-playtest\divine_worldgen.json' }
$work = Join-Path $ws ".cache\nether-copies\$Name"; New-Item -ItemType Directory -Force -Path "$work\none", "$work\bare" | Out-Null
[IO.File]::WriteAllText("$work\bare\divine_worldgen.json", '{}')
$mine = 'divine_stage', 'divine_worldgen', 'divine_patches'; $built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') $mine)
$jars = foreach ($m in $mine) { $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
if ($Jar) { $jars = @($jars | Where-Object { $_ -notlike '*divine_worldgen-*' }) + (Resolve-Path -LiteralPath $Jar).Path }
$Same = @($Same -split ',' | Where-Object { $_ })
function Send([string]$c) { ((& $server -Name $Name -Rcon $c) -join ' ').Trim() }
function Boot([string]$mods, [string]$cfg) { $null = & $server -Name $Name -ModsFrom $mods -ExtraMods $jars -ExtraConfig $cfg -Memory $Memory -Seed $Seed -NoHookCheck -KeepRunning 2>&1; if ($LASTEXITCODE -ne 0) { throw 'server did not boot' } }
$own = @(@('minecraft:the_nether', 784, -848), @('minecraft:the_nether', 3000, 3000), @('minecraft:the_nether', -2000, 1500), @('minecraft:overworld', 1500, 1500))
foreach ($c in $Same) { $own += @(@("divine_worldgen:$c", 784, -848), @("divine_worldgen:$c", 3000, 3000)) }
function Snap($p) { Send "execute in $($p[0]) positioned $($p[1]) 64 $($p[2]) run divineworldgen snapshot v$(($p -join '') -replace '\W', '') 2" }
if (-not $KeepFirst) {
  Remove-Item -Path (Join-Path $ws ".cache\servers\$Name\divine_worldgen\snapshot-v*.bin") -Force -ErrorAction SilentlyContinue
  if ($Against) { Boot (Resolve-Path -LiteralPath $Against).Path $Settings } else { Boot "$work\none" "$work\bare\divine_worldgen.json" }
  try { foreach ($p in $own) { if ((Snap $p) -notmatch 'saved from') { throw 'no snapshot' } }; $fort = Send 'execute in minecraft:the_nether positioned 0 64 0 run divineworldgen find minecraft:fortress'; [IO.File]::WriteAllText("$work\fortress.txt", $fort) } finally { & $server -Name $Name -Stop | Out-Null }
}
function Share([string]$r) { if ($r -match 'blocks (\d+), different (\d+);') { 100.0 * $Matches[2] / $Matches[1] } else { throw "unexpected: $r" } }
if (-not $KeepFirst) { # the same start again: how much the game itself differs at each place
  if ($Against) { Boot (Resolve-Path -LiteralPath $Against).Path $Settings } else { Boot "$work\none" "$work\bare\divine_worldgen.json" }
  try { [IO.File]::WriteAllLines("$work\itself.txt", [string[]]@(foreach ($p in $own) { (Share (Snap $p)).ToString([Globalization.CultureInfo]::InvariantCulture) })) } finally { & $server -Name $Name -Stop | Out-Null }
}
$itself = @([IO.File]::ReadAllLines("$work\itself.txt") | ForEach-Object { [double]::Parse($_, [Globalization.CultureInfo]::InvariantCulture) }); $at = 0
if ($itself.Count -ne $own.Count) { throw 'the first start was for other places: run without -KeepFirst' }
$fails = 0
Boot (Resolve-Path -LiteralPath $ModsFrom).Path $Settings
try {
  foreach ($p in $own) {
    $r = Snap $p
    if ($r -notmatch "blocks (\d+), different (\d+);.*?biome different (\d+).*?mods' blocks here (\{.*?\})") { throw "unexpected: $r" }
    $share = 100.0 * $Matches[2] / $Matches[1]; $all = [double]$Matches[1]; $bio = $Matches[3]; $of = $Matches[4]
    $net = @{}; foreach ($m in [regex]::Matches(($r -replace '; mods.*$', ''), '([a-z_:]+) / ([a-z_:]+) (\d+)')) { $net[$m.Groups[1].Value] += [int]$m.Groups[3].Value; $net[$m.Groups[2].Value] -= [int]$m.Groups[3].Value }
    $more = 100.0 * (($net.Values | Where-Object { $_ -gt 0 } | Measure-Object -Sum).Sum) / $all
    $ok = $bio -eq '0' -and ($of -eq '{}' -or $p[0] -like 'divine_worldgen:*') -and $more -lt 1 -and $share -lt $itself[$at] + 0.5
    if (-not $ok) { $fails++ }
    Write-Output ("{0}: {1} at {2} {3} against the land without them: {4:N3}% of blocks differ (the game by itself {9:N3}%), {8:N3}% more of one than of another, {5} columns of another biome, mods' blocks {6}{7}" -f $(if ($ok) { 'as expected' } else { 'WRONG' }), $p[0], $p[1], $p[2], $share, $bio, $of, $(if ($ok) { '' } else { ' || ' + $r.Substring(0, [math]::Min(700, $r.Length)) }), $more, $itself[$at]); $at++
  }
  $was = [IO.File]::ReadAllText("$work\fortress.txt"); $now = Send 'execute in minecraft:the_nether positioned 0 64 0 run divineworldgen find minecraft:fortress'
  $same = ($was -replace '^.*fortress at', '') -eq ($now -replace '^.*fortress at', ''); if (-not $same) { $fails++ }
  Write-Output "$(if ($same) { 'as expected' } else { 'WRONG' }): the nearest fortress in the normal Nether:$($now -replace '^.*fortress at', '')$(if (-not $same) { ', in vanilla' + ($was -replace '^.*fortress at', '') })"
  foreach ($c in ((Get-Content -LiteralPath $Settings -Raw | ConvertFrom-Json).copies | Where-Object { $_.of -eq 'minecraft:the_nether' })) {
    $d = "divine_worldgen:$($c.id)"; $blocks = foreach ($p in '784 64 -848', '3000 64 3000', '-2000 64 1500') { if ((Send "execute in $d positioned $p run divineworldgen snapshot c$($c.id)$(($p -replace '\W', '')) 2") -match "mods' blocks here (\{.*?\})") { $Matches[1] } }
    $t = Send "execute in $d run divineworldgen terrain"; $b = if ($t -match 'biomes by mod (\{.*?\})') { $Matches[1] } else { '?' }
    $has = [regex]::Matches("$b $blocks", '([a-z_]+)=') | ForEach-Object { $_.Groups[1].Value } | Where-Object { $_ -ne 'minecraft' } | Sort-Object -Unique
    $ok = -not (Compare-Object @($has) @($c.allow)); if (-not $ok) { $fails++ }
    Write-Output "$(if ($ok) { 'as expected' } else { 'WRONG' }): $d allows $($c.allow -join ', '): biomes by mod $b, mods' blocks $($blocks -join ' ')"
  }
} finally { & $server -Name $Name -Stop | Out-Null; Remove-Item -Path (Join-Path $ws ".cache\servers\$Name\divine_worldgen\snapshot-c*.bin") -Force -ErrorAction SilentlyContinue }
Write-Output "RESULT: $(if ($fails) { "$fails WRONG" } else { 'PASS' })"; exit $(if ($fails) { 1 } else { 0 })
