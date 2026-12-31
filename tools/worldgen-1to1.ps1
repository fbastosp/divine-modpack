<#
.SYNOPSIS
  Is a copy that allows one worldgen mod the same world, block for block, as that mod's own world on the same seed? Of the overworld, or of the Nether (-Of).

  Two fresh worlds with only that mod (and what it needs; none: vanilla) plus our mods:
    A  the mod's own world: snapshots of every block at several places
    B  the same again, with copies beside it: how much the game differs from itself between two runs (the baseline);
       a copy allowing the mod, on the same seed; and a copy on another seed, which must be told apart
  The copy passes if its biomes match everywhere and its blocks differ no more than B's did (with some slack).

.EXAMPLE
  tools\worldgen-1to1.ps1 -Of minecraft:the_nether -Name nether     # a plain copy of the Nether
  tools\worldgen-1to1.ps1 -Instance '..\Eyes of Divine (Copy)' -Mods terralith -Jars 'Terralith_*'
  tools\worldgen-1to1.ps1 -Instance '..\Eyes of Divine (Copy)' -Mods tectonic -Jars 'tectonic-*','lithostitched-*'
#>
param(
  [string]$Instance,                                    # where the jars come from; not needed without -Jars
  [string[]]$Mods = @(),              # the mod ids the copy allows
  [string[]]$Jars = @(),              # jar name patterns in the instance's mods folder: the mod and what it needs
  [ValidateSet("minecraft:overworld", "minecraft:the_nether")] [string]$Of = "minecraft:overworld",   # what the copy is a copy of
  [string[]]$Points = @('0 0', '3000 3000', '-2000 1500', '5000 -4000', '784 -848', '-6000 -6000'),
  [string[]]$ExtraJars = @(),                           # jars from elsewhere (full paths)
  [string[]]$ExtraConfig = @(),                         # more settings files for config\ in both worlds (a divine_patches.json with a fix switched off)
  [int]$Radius = 3,
  [int]$Settle = 0,                                     # seconds to wait between generating the land and reading it (mods that decorate a little after a chunk loads)
  [string]$Name = 'onetoone'
)
$ErrorActionPreference = 'Stop'
$Mod = if ($Mods) { $Mods -join ' + ' } else { 'vanilla' }
$allow = ($Mods | ForEach-Object { '"' + $_ + '"' }) -join ', '
$ws = Split-Path $PSScriptRoot -Parent
$server = Join-Path $PSScriptRoot 'server.ps1'
$utf8 = New-Object Text.UTF8Encoding($false)
$work = Join-Path $ws ".cache\worldgen\$Name"
$srvDir = Join-Path $ws ".cache\servers\$Name"
$modDir = Join-Path $work 'mods'
Remove-Item -LiteralPath $modDir -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path $modDir | Out-Null
if ($Jars) { $src = Join-Path (Resolve-Path -LiteralPath $Instance).Path 'mods' }
foreach ($p in $Jars) { Copy-Item -Path (Join-Path $src $p) -Destination $modDir }
foreach ($p in $ExtraJars) { Copy-Item -LiteralPath $p -Destination $modDir }
Write-Output "== build divine_worldgen"
# divine_stage first: divine_worldgen needs it to compile and to run (D-015, D-040); divine_patches beside them, as
# they ship (its fixes, such as Blueprint's slice order, are part of what a world looks like: D-050)
$jar = @((& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_stage | Select-Object -Last 1), (& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_worldgen | Select-Object -Last 1),
  (& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_patches | Select-Object -Last 1))
$cfgFile = Join-Path $work 'divine_worldgen.json'

function Send([string]$cmd) { return ((& $server -Name $Name -Rcon $cmd) -join ' ') }
function Boot([string]$config) {
  [IO.File]::WriteAllText($cfgFile, $config, $utf8)
  $null = & $server -Name $Name -ModsFrom $modDir -ExtraMods $jar -ExtraConfig (@($cfgFile) + $ExtraConfig) -KeepRunning 2>&1
  if ($LASTEXITCODE -ne 0) { throw 'server did not boot' }
}
# generates the land at every place first and lets late decorators finish, so the snapshots see the settled world
function Settle-Land([string]$dim) {
  if ($Settle -le 0) { return }
  foreach ($p in $Points) { $x, $z = $p -split ' '; $null = Send "execute in $dim positioned $x 64 $z run divineworldgen blocks $Radius" }
  Start-Sleep -Seconds $Settle
}
function Read-Compare([string]$reply) {
  if ($reply -notmatch 'blocks (\d+), different (\d+); chunks \d+, with a difference (\d+); columns (\d+), biome different (\d+); most common \(here / snapshot\): \[(.*)\]') { throw "unexpected reply: $reply" }
  return [pscustomobject]@{ blocks = [long]$Matches[1]; different = [long]$Matches[2]; chunks = [int]$Matches[3]; columns = [int]$Matches[4]; biomes = [int]$Matches[5]; top = $Matches[6] }
}

Remove-Item -Path (Join-Path $srvDir 'divine_worldgen\snapshot-*.bin') -Force -ErrorAction SilentlyContinue
$none = '{"dimensions": {}, "copies": []}'
Write-Output "== A: $Mod's own world ($Of), snapshots"
Boot $none
try {
  Settle-Land $Of
  $seed = if ((Send 'seed') -match '\[(-?\d+)\]') { $Matches[1] } else { throw 'no seed' }
  $i = 0; foreach ($p in $Points) { $i++; $x, $z = $p -split ' '; Write-Output ("   " + (Send "execute in $Of positioned $x 64 $z run divineworldgen snapshot p$i $Radius")) }
} finally { & $server -Name $Name -Stop | Out-Null }

function Compare-All([string]$dim, [string[]]$places) {
  Settle-Land $dim
  $i = 0; foreach ($p in $places) { $i++; $x, $z = $p -split ' '; Read-Compare (Send "execute in $dim positioned $x 64 $z run divineworldgen snapshot p$i $Radius") }
}
Write-Output "== B: a fresh world: the same again (how much the game differs from itself, copies beside it), a copy allowing $Mod on seed $seed, and a wrong copy on another seed"
$ofLine = if ($Of -eq 'minecraft:overworld') { '' } else { '"of": "' + $Of + '", ' }
Boot ('{"dimensions": {}, "copies": [{"id": "same", ' + $ofLine + '"allow": [' + $allow + '], "seed": ' + $seed + '}, {"id": "wrong", ' + $ofLine + '"allow": [' + $allow + '], "seed": 77}]}')
try {
  $base = @(Compare-All $Of $Points)
  $copy = @(Compare-All 'divine_worldgen:same' $Points)
  $wrong = @(Compare-All 'divine_worldgen:wrong' @($Points[0]))
} finally { & $server -Name $Name -Stop | Out-Null }

$L = New-Object Collections.Generic.List[string]
$tick = [char]96
$L.Add("# Is a copy 1:1 with the mod's own world? $Mod"); $L.Add('')
$L.Add("Generated by ${tick}tools\worldgen-1to1.ps1${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Two fresh worlds on seed $seed with $(if ($Jars) { "only $Mod (jars: $($Jars -join ', '))" } else { 'no other mod' }) and our mods (divine_stage, divine_worldgen, divine_patches)$(if ($ExtraConfig) { ', with the settings ' + (($ExtraConfig | ForEach-Object { $tick + (Split-Path -Leaf $_) + $tick + ' (' + ((Get-Content -LiteralPath $_ -Raw) -replace '\s+', ' ').Trim() + ')' }) -join ', ') }). A: $Mod's own world ($Of), every block saved in $((2 * $Radius + 1) * (2 * $Radius + 1)) chunks around each place. B, compared with A: the same dimension again, with copies beside it (how much the game differs from itself), and a copy that allows $Mod, on the same seed. A copy on another seed, for the check that the test can fail: $($wrong[0].different) of $($wrong[0].blocks) blocks differ at the first place.")
$L.Add(''); $L.Add('| Place | Blocks | Own world again: different | Copy: different | Copy: columns with another biome | Copy: most common differences (copy / own world) |'); $L.Add('|---|---:|---:|---:|---:|---|')
$fails = New-Object Collections.Generic.List[string]
for ($k = 0; $k -lt $Points.Count; $k++) {
  $b = $base[$k]; $c = $copy[$k]
  $L.Add("| $($Points[$k]) | $($c.blocks) | $($b.different) ($([math]::Round(100.0 * $b.different / $b.blocks, 3))%) | $($c.different) ($([math]::Round(100.0 * $c.different / $c.blocks, 3))%) | $($c.biomes) | $(($c.top -split ', ' | Select-Object -First 4) -join ', ') |")
  if ($c.biomes -gt 0) { $fails.Add("at $($Points[$k]) the copy has another biome in $($c.biomes) columns") }
}
$sumB = ($base | Measure-Object different -Sum).Sum; $sumC = ($copy | Measure-Object different -Sum).Sum; $all = ($copy | Measure-Object blocks -Sum).Sum
$L.Add("| **all** | $all | $sumB ($([math]::Round(100.0 * $sumB / $all, 3))%) | $sumC ($([math]::Round(100.0 * $sumC / $all, 3))%) | $(($copy | Measure-Object biomes -Sum).Sum) | |")
# the check has to be able to fail: another seed is another world
if ($wrong[0].different -le 10 * ($copy[0].different + 500)) { $fails.Add("the wrong copy (another seed) was not told apart: $($wrong[0].different) blocks differ") }
if ($sumC -gt 2 * $sumB + 500) { $fails.Add("the copy differs from the mod's own world in $sumC blocks, the mod's own world from itself in only $sumB") }
$L.Add(''); $L.Add("Result: **$(if ($fails.Count) { 'FAIL' } else { 'PASS' })**. $(if ($fails.Count) { $fails -join '; ' } else { "The copy has the same biomes everywhere, and its blocks differ from $Mod's own world by about as much as that world differs from itself between two runs (the check allows up to twice that)." })")
$out = Join-Path $ws 'analysis\worldgen'
New-Item -ItemType Directory -Force -Path $out | Out-Null
[IO.File]::WriteAllText((Join-Path $out "$Name-$(if ($Mods) { $Mods -join '-' } else { 'vanilla' }).md"), ($L -join "`n") + "`n", $utf8)
$L | ForEach-Object { Write-Output $_ }
exit $(if ($fails.Count) { 1 } else { 0 })
