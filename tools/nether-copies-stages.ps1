<#
.SYNOPSIS
  Do stages, amounts and mob strength work in a copy of the Nether as in the Nether itself? (D-112)
  One server with docs\progression\test-design-nether-copies.yaml, the real Nether and a copy on the same seed: the same
  questions before the stage opens, after, and once it is closed again; each answer must be the design's and the same in
  both. Exit 0 = all as expected. Report: analysis\worldgen\nether-stages.md
.EXAMPLE
  tools\nether-copies-stages.ps1
#>
param([string]$Name = 'nether-stages', [string]$Memory = '4G')
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent
$server = Join-Path $PSScriptRoot 'server.ps1'
$work = Join-Path $ws ".cache\nether-copies\$Name"
$none = Join-Path $work 'mods'; New-Item -ItemType Directory -Force -Path $none | Out-Null
$utf8 = New-Object Text.UTF8Encoding($false)
$mods = 'divine_stage', 'divine_worldgen', 'divine_scaling', 'divine_tools'
$built = @(& (Join-Path $PSScriptRoot 'build-mod.ps1') $mods)
$jars = foreach ($m in $mods) { $built | Where-Object { (Split-Path -Leaf $_) -like "$m-*" } | Sort-Object { (Get-Item $_).LastWriteTime } | Select-Object -Last 1 }
$gen = Join-Path $work 'generated'
$said = & (Join-Path $PSScriptRoot 'progression.ps1') -Design (Join-Path $ws 'docs\progression\test-design-nether-copies.yaml') -Out $gen
if ($LASTEXITCODE -ne 0) { throw "the design has errors: $said" }
$cfg = Join-Path $gen 'config\divine_worldgen.json'
$text = [IO.File]::ReadAllText($cfg, $utf8); $at = $text.IndexOf('{')
[IO.File]::WriteAllText($cfg, $text.Substring(0, $at + 1) + ' "copies": [{"id": "twin", "of": "minecraft:the_nether", "allow": [], "seed": -1331462737}],' + $text.Substring($at + 1), $utf8)
function Send([string]$c) { ((& $server -Name $Name -Rcon $c) -join ' ').Trim() }
$lines = New-Object Collections.Generic.List[string]; $script:fails = 0
function Judge([string]$what, [bool]$ok, [string]$saw) {
  if (-not $ok) { $script:fails++ }
  $l = "| $what | $(if ($ok) { 'as expected' } else { '**WRONG**' }) | $saw |"; $lines.Add($l); Write-Output $l
}
$dims = 'minecraft:the_nether', 'divine_worldgen:twin'
# what each phase must show: the ghast's weight (0: not in the list), the magma cube, a fortress found, quartz, a piglin's health; and where its new land is
$phases = @(
  @{ n = 'before the stage'; ghast = 0; cube = $false; fort = $false; quartz = $false; health = 32; x = 784; z = -848 },
  @{ n = 'the stage open'; ghast = 150; cube = $true; fort = $true; quartz = $true; health = 64; x = 3000; z = 3000 },
  @{ n = 'closed again'; ghast = 0; cube = $false; fort = $null; quartz = $false; health = 32; x = -3000; z = 3000 })
$null = & $server -Name $Name -ModsFrom $none -ExtraMods $jars -ExtraConfig (Get-ChildItem (Join-Path $gen 'config') -Filter *.json).FullName -Memory $Memory -KeepRunning 2>&1
if ($LASTEXITCODE -ne 0) { throw 'server did not boot' }
try {
  foreach ($d in $dims) { $null = Send "execute in $d run forceload add 0 0 15 15"; $null = Send "execute in $d run fill 4 90 4 10 94 10 minecraft:bedrock hollow" }
  Start-Sleep -Seconds 3   # the land becomes active: a mob summoned before that is not found
  foreach ($p in $phases) {
    if ($p.n -eq 'the stage open') { $null = Send 'divine stage unlock nether_one' } elseif ($p.n -eq 'closed again') { $null = Send 'divine stage lock nether_one' }
    $quartz = @{}; $forts = @{}
    foreach ($d in $dims) {
      $in = if ($d -like 'minecraft*') { 'the Nether' } else { 'the copy' }
      $s = Send "execute in $d positioned 784 64 -848 run divineworldgen spawns monster"
      # against the zombified piglin's 100: the rates write every weight of a list 100 times larger, to keep fractions
      $all = if ($s -match 'minecraft:zombified_piglin (\d+)') { [int]$Matches[1] } else { 0 }
      $g = if ($all -and $s -match 'minecraft:ghast (\d+)') { [int](100 * [int]$Matches[1] / $all) } else { 0 }
      Judge "$($p.n), $($in): a ghast's weight" ($g -eq $p.ghast -and $s -match 'zombified_piglin') "$g"
      Judge "$($p.n), $($in): magma cubes spawn" (($s -match 'magma_cube') -eq $p.cube) "$($s -match 'magma_cube')"
      $f = Send "execute in $d positioned 0 64 0 run divineworldgen find minecraft:fortress"
      $forts[$d] = if ($f -match 'fortress at (-?\d+ -?\d+)') { $Matches[1] } else { 'none' }
      if ($null -ne $p.fort) { Judge "$($p.n), $($in): a fortress is found" (($forts[$d] -ne 'none') -eq $p.fort) $forts[$d] }
      $o = Send "execute in $d positioned $($p.x) 64 $($p.z) run divineworldgen ores 2"
      $quartz[$d] = if ($o -match 'nether_quartz ([\d.]+)') { [double]::Parse($Matches[1], [Globalization.CultureInfo]::InvariantCulture) } else { 0 }
      Judge "$($p.n), $($in): quartz in new land" (($quartz[$d] -gt 0) -eq $p.quartz -and $o -match 'per chunk') "$($quartz[$d]) a chunk"
      $null = Send "execute in $d run summon minecraft:piglin 7 91 7 {Tags:[`"probe`"],PersistenceRequired:1b}"; Start-Sleep -Milliseconds 600
      $h = Send "execute in $d run attribute @e[type=minecraft:piglin,tag=probe,limit=1,x=7,y=91,z=7,distance=..9] minecraft:generic.max_health get"
      $v = if ($h -match 'is (\d+)') { [int]$Matches[1] } else { -1 }
      Judge "$($p.n), $($in): a piglin's health" ($v -eq $p.health) "$v"
      $null = Send "execute in $d run kill @e[type=minecraft:piglin,tag=probe,x=7,y=91,z=7,distance=..9]"
    }
    $a, $b = $quartz[$dims[0]], $quartz[$dims[1]]
    Judge "$($p.n): as much quartz in both" ([math]::Abs($a - $b) -le [math]::Max(0.5, 0.05 * $a)) "$a and $b"
    if ($p.fort) { Judge "$($p.n): the same fortress in both" ($forts[$dims[0]] -eq $forts[$dims[1]]) "$($forts[$dims[0]]) and $($forts[$dims[1]])" }
  }
} finally { & $server -Name $Name -Stop | Out-Null }
$head = "# Stages, amounts and strength in a copy of the Nether`n`nGenerated by ``tools\nether-copies-stages.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'), our mods only, the design ``docs/progression/test-design-nether-copies.yaml``.`n`n| What | Judged | Seen |`n|---|---|---|`n"
[IO.File]::WriteAllText((Join-Path $ws 'analysis\worldgen\nether-stages.md'), $head + ($lines -join "`n") + "`n`nResult: **$(if ($script:fails) { "$($script:fails) WRONG" } else { 'PASS' })**`n", $utf8)
Write-Output "RESULT: $(if ($script:fails) { "$($script:fails) WRONG" } else { 'PASS' }) ($($lines.Count) checks)"
exit $(if ($script:fails) { 1 } else { 0 })
