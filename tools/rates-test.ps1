<#
.SYNOPSIS
  Test rates by stage (divine_worldgen, step 6, D-043) with a design: every rule checked before and after each stage.
.DESCRIPTION
  Generates the design's settings (tools\Progression.java), boots a server with nothing but our mods (vanilla's mobs,
  structures and features) or with an instance's mods (-Instance), and in each phase dumps what divine_worldgen has in
  force (/divineworldgen rates dump: every spawn list of every biome and structure, the rates of every structure and
  feature, the game's facts the checks need) and surveys fresh land: a square of the overworld and one of the Nether
  generated in full (blocks, animals placed with it, what the rates did), and a large square of the overworld only as
  far as structure starts (structures counted, cheaply). The phases:
    norules       the design's stages, no rates (the yardstick for land)
    norules_open  every stage open, no rates: dump only (the yardstick for spawn lists, with every mob in them)
    base          the rates read in game (/divine reload, as when tuning), no stage open: only those from the start
    <stage>       each stage of the design opened by command, in the design's order, one more per phase
    locked        every stage locked again: as base
    reordered     every stage open again, in the reverse order: where stages set the same thing, the one opened last
                  (the design's first) wins (D-044)
    reloaded      then a datapack reload (/reload): as reordered
  Then tools\RatesTest.java works every rate out again from the design, by itself, and checks the spawn lists exactly,
  the rates the mod reports, what the rates did while land generated, what came out in the land, and the log.
  Report: analysis\worldgen\rates-<Name>.md; the dumps, surveys, phases and server log stay in .cache\rates-test\<Name>\.
  Exit 0 = every check held. Vanilla: 3 GB, a few minutes. -Instance: its jars but the client-only ones (found by
  tools\Sides.java) and the structure-spacing mods (Structurify, Sparse Structures: T-20, left out by tools\server.ps1)
  and its settings, 6 GB, smaller squares by default; one test at a time on this PC (T-09).
  -CheckOnly: no server; the last run checked again against -Design (with a design that claims what didn't happen, to
  see the checks fail: T-15); the report goes to .cache\rates-test\<Name>\check.md.
  -ExtraMods <jar>...: jars added to the server (a mod whose own generator a design's kinds name: Chaos Persists, with
  vanilla or on top of an instance). -Settle <s>: the full land surveys counted that many seconds after the land is
  made, so a mod that decorates a chunk after it is made (Chaos Persists) has done so; then a generator of its own must
  have decorated every chunk of the land (its hook's count), and its kinds and hooks are checked (D-049).
  -Copy <id>: an overworld copy allowing no mod, made with the world (so the vanilla structures a mod of -ExtraMods
  switches off in code are restored there), its structure starts surveyed in every phase and checked as the
  overworld's; the rates the mod reports are checked in every loaded dimension anyway. -StartsIn <dims>: more
  dimensions whose structure starts are surveyed and checked (another mod's: the catch-all mustn't reach it, D-079).
  -WorldgenJar <jar>: that divine_worldgen jar instead of a fresh build (an older one, to see the checks fail: C-34).
.EXAMPLE
  tools\rates-test.ps1
  tools\rates-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance
  tools\rates-test.ps1 -CheckOnly -Design docs\progression\test-design-rates-wrong.yaml
  tools\rates-test.ps1 -Name catchall -Design docs\progression\test-design-catchall.yaml -Copy plain -StartsIn undergarden:undergarden -ExtraMods <YUNG's API> <YUNG's Better Mineshafts> <The Undergarden>
#>
param(
  [string]$Design,
  [string]$Name = 'test',
  [string]$Instance,
  [int]$LandRadius = -1,     # full surveys: (2r+1)^2 chunks of the overworld per phase
  [int]$NetherRadius = -1,   # and of the Nether
  [int]$StartsRadius = -1,   # structure starts only: (2r+1)^2 chunks per phase
  [string]$Memory,
  [string[]]$ExtraMods = @(), # jars added to the server's mods (a mod to test with vanilla or an instance: Chaos Persists)
  [int]$Settle = 0,           # full land surveys counted this many seconds after the land is made (mods that decorate a chunk after it is made)
  [string]$Copy,              # an overworld copy allowing no mod, in place from the first boot; its structure starts surveyed in every phase
  [string[]]$StartsIn,        # other dimensions whose structure starts are surveyed in every phase (another mod's: undergarden:undergarden)
  [string]$WorldgenJar,       # this divine_worldgen jar instead of a fresh build (an older one: the negative control)
  [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
$worldgenGiven = [bool]$WorldgenJar
if (-not $Memory) { $Memory = if ($Instance) { '6G' } else { '3G' } }
if ($LandRadius -lt 0) { $LandRadius = if ($Instance) { 6 } else { 8 } }
if ($NetherRadius -lt 0) { $NetherRadius = if ($Instance) { 4 } else { 5 } }
if ($StartsRadius -lt 0) { $StartsRadius = if ($Instance) { 40 } else { 128 } }
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Design) { $Design = Join-Path $ws 'docs\progression\test-design-rates.yaml' }
$Design = (Resolve-Path -LiteralPath $Design).Path
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "rt-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\rates-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 600) -join ' ' }
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}

if ($CheckOnly) {
  if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.txt'))) { throw "no finished run to check again in $runDir" }
} else {
  if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
  New-Item -ItemType Directory -Force -Path $runDir | Out-Null
  Write-Output '== our mods (divine_stage first: the others compile against it)'
  $stageJar = Build 'divine_stage'
  # (PowerShell names ignore case: the parameter -WorldgenJar and $worldgenJar are one variable)
  $worldgenJar = if ($worldgenGiven) { (Resolve-Path -LiteralPath $WorldgenJar).Path } else { Build 'divine_worldgen' }
  $patchesJar = Build 'divine_patches' # as they ship: its fixes are part of what a world looks like (D-050)
  $toolsJar = Build 'divine_tools'
}

Write-Output "== the design's settings: $Design"
$gen = Join-Path $runDir $(if ($CheckOnly) { 'generated-check' } else { 'generated' })
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $Design $gen }
Write-Output $r.Out
if ($r.Code -ne 0) { throw 'the design has errors (above); nothing tested' }
[IO.File]::WriteAllText((Join-Path $gen 'design.txt'), $Design.Replace($ws + '\', '').Replace('\', '/'), $utf8)
$stageCfg = Join-Path $gen 'config\divine_stage.json'
$worldgenCfg = Join-Path $gen 'config\divine_worldgen.json'
# -Copy: the copy goes into every phase's settings (a copy is made with the world; the design's file is read in game
# later, and a file without it would take the copy's settings away), and with -StartsIn into the dimensions surveyed
$copyJson = ''
$startsDims = @($StartsIn | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { $_.Trim() })
if ($Copy) {
  if ($Copy -notmatch '^[a-z0-9_]{1,40}$') { throw "-Copy: a copy's id is lower-case letters, digits and _ (got '$Copy')" }
  $copyJson = "`"copies`": [ { `"id`": `"$Copy`", `"allow`": [] } ], "
  $startsDims = @("divine_worldgen:$Copy") + $startsDims
  $text = [IO.File]::ReadAllText($worldgenCfg, $utf8)
  $at = $text.IndexOf('{')
  [IO.File]::WriteAllText($worldgenCfg, $text.Substring(0, $at + 1) + ' ' + $copyJson + $text.Substring($at + 1), $utf8)
}
if (-not $CheckOnly) {
  [IO.File]::WriteAllText((Join-Path $runDir 'copies.txt'), $(if ($Copy) { "divine_worldgen:$Copy`n" } else { '' }), $utf8)
  [IO.File]::WriteAllText((Join-Path $runDir 'starts-dims.txt'), (($startsDims | ForEach-Object { "$_`n" }) -join ''), $utf8)
}
function Get-FileTag([string]$dim) { $dim.Replace(':', '_').Replace('/', '_') }
$stageDoc = Get-Content -LiteralPath $stageCfg -Raw -Encoding UTF8 | ConvertFrom-Json
$order = @($stageDoc.stages | ForEach-Object { $_.id })

if (-not $CheckOnly) {
$noRates = Join-Path $runDir 'norules'
New-Item -ItemType Directory -Force -Path $noRates | Out-Null
$emptyWorldgen = Join-Path $noRates 'divine_worldgen.json'
[IO.File]::WriteAllText($emptyWorldgen, "{ $copyJson`"_about`": `"tools\\rates-test.ps1: the norules phases`" }`n", $utf8)
$extraJars = @($ExtraMods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$bootArgs = @{ Name = $srvName; ExtraMods = @($extraJars) + @($stageJar, $worldgenJar, $patchesJar, $toolsJar); ExtraConfig = @($stageCfg, $emptyWorldgen); KeepRunning = $true; Memory = $Memory }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  Write-Output "== the server ($inst's mods, its settings, and ours), no rates at first"
  $sidesOut = Join-Path $runDir 'sides'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $bootArgs.ModsFrom = Join-Path $inst 'mods'
  $bootArgs.ConfigFrom = $inst
  $bootArgs.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $serverDesc = "the mods of ``$(Split-Path -Leaf $inst)`` but its client-only ones and its structure-spacing mods (T-20), with its settings, and ``divine_stage``, ``divine_worldgen``, ``divine_patches`` and ``divine_tools``"
} else {
  Write-Output '== the server (vanilla and our mods), no rates at first'
  $noMods = Join-Path $runDir 'no-mods'
  New-Item -ItemType Directory -Force -Path $noMods | Out-Null
  $bootArgs.ModsFrom = $noMods
  $serverDesc = 'vanilla 1.20.1 with `divine_stage`, `divine_worldgen`, `divine_patches` and `divine_tools` only'
}
if ($extraJars.Count) { $serverDesc += ', with ' + (($extraJars | ForEach-Object { '`' + (Split-Path -Leaf $_) + '`' }) -join ', ') + ' added' }
$serverDesc += "; squares: overworld radius $LandRadius, Nether $NetherRadius, structure starts $StartsRadius (chunks)"
if ($Copy) { $serverDesc += "; an overworld copy ``divine_worldgen:$Copy`` allowing no mod, made with the world" }
if ($startsDims.Count) { $serverDesc += '; structure starts also surveyed in ' + (($startsDims | ForEach-Object { '`' + $_ + '`' }) -join ', ') }
if ($worldgenGiven) { $serverDesc += "; ``divine_worldgen`` from ``$(Split-Path -Leaf $worldgenJar)`` (not this build)" }
if ($Settle -gt 0) { $serverDesc += "; full surveys counted $Settle s after the land was made" }
[IO.File]::WriteAllText((Join-Path $runDir 'server.txt'), $serverDesc, $utf8)
$r = Invoke-Native { & $server @bootArgs }
Write-Output ($r.Out -split "`n" | Select-Object -First 3)
if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw 'the server did not boot' }
$outDir = Join-Path $srvDir 'divine_worldgen'
Get-ChildItem -LiteralPath $outDir -Filter '*.json' -File -ErrorAction SilentlyContinue | Where-Object { $_.Name -like 'survey-*' -or $_.Name -like 'rates-*' } | Remove-Item -Force

$phases = New-Object System.Collections.Generic.List[string]
$t0Run = Get-Date
function Wait-File([string]$file, [int]$minutes) {
  $deadline = (Get-Date).AddMinutes($minutes)
  while (-not (Test-Path -LiteralPath $file)) {
    if ((Get-Date) -gt $deadline) { throw "timed out waiting for $file" }
    Start-Sleep -Seconds 2
  }
  Start-Sleep -Milliseconds 500
}
function Phase([string]$phase, [string[]]$open, [int]$i, [switch]$DumpOnly) {
  Write-Output "   [$phase] $(Send "divineworldgen rates dump $phase")"
  if (-not $DumpOnly) {
    # fresh land for every phase, far from every other phase's
    $x = 2000 + 5000 * $i
    $settled = if ($Settle -gt 0) { " settle $Settle" } else { '' }
    Write-Output "   [$phase] $(Send "divineworldgen survey $phase-land $x 2000 $LandRadius$settled")"
    Write-Output "   [$phase] $(Send "execute in minecraft:the_nether run divineworldgen survey $phase-nether $(4000 * $i) 0 $NetherRadius$settled")"
    Write-Output "   [$phase] $(Send "divineworldgen survey $phase-starts $x -6000 $StartsRadius starts")"
    $t = Get-Date
    Wait-File (Join-Path $outDir "survey-$phase-starts.json") 60
    foreach ($d in $startsDims) {
      $tag = Get-FileTag $d
      Write-Output "   [$phase] $(Send "execute in $d run divineworldgen survey $phase-starts-$tag $x -6000 $StartsRadius starts")"
      Wait-File (Join-Path $outDir "survey-$phase-starts-$tag.json") 60
    }
    Write-Output ("   [$phase] surveyed in {0:N0} s" -f ((Get-Date) - $t).TotalSeconds)
  }
  $phases.Add("$phase|$(@($open) -join ',')")
}

try {
  Phase 'norules' @() 0
  foreach ($s in $order) { Send "divine stage unlock $s" | Out-Null }
  Phase 'norules_open' $order 0 -DumpOnly
  for ($i = $order.Count - 1; $i -ge 0; $i--) { Send "divine stage lock $($order[$i])" | Out-Null }
  # the rates read in game, the way the owner tries a change without restarting
  Copy-Item -LiteralPath $worldgenCfg -Destination (Join-Path $srvDir 'config\divine_worldgen.json') -Force
  Write-Output "   $(Send 'divine reload')"
  Write-Output "   $(Send 'divineworldgen rates')"
  $i = 1
  Phase 'base' @() $i
  $open = @()
  foreach ($s in $order) {
    $open += $s; $i++
    Write-Output "   $(Send "divine stage unlock $s")"
    Phase $s $open $i
  }
  for ($k = $order.Count - 1; $k -ge 0; $k--) { Send "divine stage lock $($order[$k])" | Out-Null }
  Write-Output "   $(Send 'divine stage list')"
  $i++
  Phase 'locked' @() $i
  # every stage open again, in the reverse order: where stages set the same thing, the one opened last wins (D-044)
  $reverse = @($order[($order.Count - 1)..0])
  foreach ($s in $reverse) { Send "divine stage unlock $s" | Out-Null }
  Write-Output "   $(Send 'divine stage list')"
  $i++
  Phase 'reordered' $reverse $i
  Write-Output "   $(Send 'reload')"
  # the reload finishes over the next ticks: go on once divine_worldgen says it followed it
  $done = $false
  for ($k = 0; $k -lt 90 -and -not $done; $k++) { Start-Sleep -Seconds 2; $done = (Send 'divineworldgen rates') -match 'last change: datapack reload' }
  if (-not $done) { throw 'after /reload, divine_worldgen never said it followed the datapack reload (180 s)' }
  $i++
  Phase 'reloaded' $reverse $i
} finally {
  & $server -Name $srvName -Stop | Out-Null
}
$srvLog = Join-Path $srvDir 'logs\latest.log'
if (Test-Path -LiteralPath $srvLog) { Copy-Item -LiteralPath $srvLog -Destination (Join-Path $runDir 'server.log') -Force }
if ($Settle -gt 0) {
  # The same land with no rates: a fresh world on the same seed, no rates, the base phase's land and Nether surveyed
  # again (phase 1 of Phase: x = 2000 + 5000, the Nether's at 4000), so the kinds of a mod's own generator are compared
  # on the very same land: their parts follow things a survey can't see, such as the biome under a chunk's corner, and
  # two different lands don't compare (T-16)
  Write-Output '== the same land with no rates (a fresh world on the same seed): the base phase''s land again'
  $r = Invoke-Native { & $server @bootArgs }
  if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw 'the server did not boot for the same land' }
  try {
    Get-ChildItem -LiteralPath $outDir -Filter 'survey-sameland-*.json' -File -ErrorAction SilentlyContinue | Remove-Item -Force
    Write-Output "   [sameland] $(Send "divineworldgen survey sameland-land $(2000 + 5000) 2000 $LandRadius settle $Settle")"
    Write-Output "   [sameland] $(Send "execute in minecraft:the_nether run divineworldgen survey sameland-nether 4000 0 $NetherRadius settle $Settle")"
    Wait-File (Join-Path $outDir 'survey-sameland-nether.json') 60
    $phases.Add('sameland|')
  } finally {
    & $server -Name $srvName -Stop | Out-Null
  }
  if (Test-Path -LiteralPath $srvLog) { Copy-Item -LiteralPath $srvLog -Destination (Join-Path $runDir 'server-sameland.log') -Force }
}
Write-Output ("== surveyed in {0:N0} s; checking" -f ((Get-Date) - $t0Run).TotalSeconds)
$data = Join-Path $runDir 'data'
New-Item -ItemType Directory -Force -Path $data | Out-Null
foreach ($f in Get-ChildItem -LiteralPath $outDir -Filter *.json -File -ErrorAction SilentlyContinue) {
  if ($f.Name -like 'survey-*' -or $f.Name -like 'rates-*') { Copy-Item -LiteralPath $f.FullName -Destination $data -Force }
}
[IO.File]::WriteAllText((Join-Path $runDir 'phases.txt'), (($phases -join "`n") + "`n"), $utf8)
}

if ($CheckOnly) { $report = Join-Path $runDir 'check.md' }
else { $reportDir = Join-Path $ws 'analysis\worldgen'; New-Item -ItemType Directory -Force -Path $reportDir | Out-Null; $report = Join-Path $reportDir "rates-$Name.md" }
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'RatesTest.java') $runDir $gen $report $Name }
Write-Output $r.Out
exit $r.Code
