<#
.SYNOPSIS
  Test biome values (divine_worldgen, D-058, D-061 to D-063): a design's wishes (never, times, land, only, heirs) and
  patch sizes, edited into the dimensions' own lists when a world is made; or measure where a pack stands.
.DESCRIPTION
  Boots a server with an instance's mods (all of them with its settings, or only the jars -Jars names, with their own
  defaults) and ours. Every phase is a server start, because biome values are fixed when a world is made:
    a       a new world made with -Design                                             (only with -Design)
    kept    the same world started again with -DesignB in the pack: nothing may change (only with -DesignB)
    b       a new world made with -DesignB                                            (only with -DesignB)
    none    a new world with every list as the pack makes it ("biome_lists": "off"): the yardstick, and the
            negative control of every claim (T-15)
    early   a new world without the jars -Late names; late: the same world with them: nothing may change (with -Late)
  In each: the world's record; each dimension's biome map on two squares, around 0 0 (2 x -Half across, a point every
  -Step) and far away (around 100000 100000, 2 x -FarHalf, every -FarStep) (/divineworldgen biomes map); what the list
  edit did (biomes plan: every wish with what the pack gave, what was asked and what the lists now give, and places
  where the land changed); ties at the ground (biomes ties). In a and none: real land made at the places design A
  changed (biomes landties: the biome at each ground column against the list's best entry and the ties); the game's
  searches (/locate) for each biome the design names by its id and for -LocateStructures, timed, and where one is
  found, the biome the land holds there (biomes at); whole chunks of new land timed (-Land). Then tools\BiomeTest.java
  judges every claim on the world made with the design and the same claim on "none", where it must fail; writes
  analysis\worldgen\biomes-<Name>.md and a before/after picture per dimension. Exit 0 = every check held.
  -CheckOnly: no server; the last run checked again against -Design (a design claiming what didn't happen: every
  claim must fail, T-15); report .cache\biome-test\<Name>\check.md.
  One test server at a time (T-19). A whole instance: 6 GB; a few jars: 3 GB. Run it from a second checkout (T-21).
.EXAMPLE
  tools\biome-test.ps1 -Name vanilla -Design docs\progression\test-design-biomes.yaml -DesignB docs\progression\test-design-biomes-b.yaml -LocateStructures 'minecraft:overworld=minecraft:mansion'
  tools\biome-test.ps1 -Name vanilla -CheckOnly -Design docs\progression\test-design-biomes-wrong.yaml
#>
param(
  [string]$Name = 'test',
  [string]$Instance,
  [string[]]$Jars = @(),          # jar name patterns in the instance's mods folder (or full paths); none: the whole instance, with its settings
  [string[]]$Late = @(),          # jar name patterns left out of the "early" world and added for "late"
  [string]$Design,
  [string]$DesignB,
  [string[]]$Dimensions = @(),    # the dimensions read; default: those the designs name, or the three vanilla ones
  [int]$Half = 16000,
  [int]$Step = 64,
  [int]$FarHalf = 32000,
  [int]$FarStep = 128,
  [string]$Memory,
  [string[]]$UnstableMaps = @(),  # dimensions whose map changes between two starts by a library's own fault (BCLib's Nether): "the same map" is reported there, not judged
  [string[]]$ExtraConfig = @(),
  [string]$CopiesFrom,            # a JSON file with a "copies" list, added to every phase's settings
  [string[]]$LocateStructures = @(), # 'dimension=structure': structures whose every biome design A takes out: not found with it, found without
  [int]$Land = 6,                 # whole chunks of new land timed in a and none: a square of 2 x Land + 1 chunks (0: none)
  [string]$LandAt = '6000 6000',
  [int]$PlacesPerKind = 2,        # real land made at this many places for each kind of change in the plan
  [int]$MaxPlaces = 24,           # and at most this many per dimension, taken a kind at a time ("only" changes dozens of biomes)
  [int]$PlaceRadius = 2,          # chunks around each place (2: 5 x 5, 80 blocks). A place is a point whose four neighbours 64 blocks away changed the same way, which vouches for the diamond between them: a square of 80 blocks lies inside it but for 8% (its corners); one of 112 (radius 3) for 63% (2026-12-14: a "lost" place held 12.5% of its biome, in the square's corners)
  [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Instance) {
  # the old instance sits beside the project's own folder: for a second checkout (T-21, inside .cache\wt) that is the
  # main checkout's, found through git; this checkout's parent otherwise
  $project = $ws
  $common = $null
  try { $common = & git -C $ws rev-parse --path-format=absolute --git-common-dir 2>$null } catch { $common = $null }
  if ($LASTEXITCODE -eq 0 -and $common) { $project = Split-Path -Parent ("$common".Trim() -replace '/', '\') }
  $Instance = Join-Path (Split-Path -Parent $project) 'Eyes of Divine (Copy)'
}
if (-not $Memory) { $Memory = if ($Jars.Count) { '3G' } else { '6G' } }
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "bt-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\biome-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd, [int]$timeout = 900) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec $timeout 2>&1 | ForEach-Object { "$_" }) -join ' ' } finally { $ErrorActionPreference = $old }
  $o
}
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}
function Generate([string]$design, [string]$into) {
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $design $into }
  Write-Output $r.Out
  if ($r.Code -ne 0) { throw "the design $design has errors (above); nothing tested" }
}
# the run's own log: a watch may be reading it at that moment (T-27, T-33), so a write that finds it busy tries again, and never stops the run
function Say([string]$s) {
  $line = "$(Get-Date -Format HH:mm:ss) $s"
  Write-Output $line
  for ($try = 0; $try -lt 20; $try++) {
    try { [IO.File]::AppendAllText((Join-Path $runDir 'run.log'), $line + "`r`n", (New-Object Text.UTF8Encoding($false))); break } catch { Start-Sleep -Milliseconds 250 }
  }
}

if ($CheckOnly) {
  if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.txt'))) { throw "no finished run to check again in $runDir" }
  if (-not $Design) { throw '-CheckOnly needs -Design: the design to check the last run against' }
  $genA = Join-Path $runDir 'generated-check'
  Generate (Resolve-Path -LiteralPath $Design).Path $genA
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'BiomeTest.java') $runDir $genA '-' (Join-Path $runDir 'check.md') "$Name (checked against $(Split-Path -Leaf $Design))" }
  Write-Output $r.Out
  exit $r.Code
}

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
Remove-Item -LiteralPath (Join-Path $runDir 'finished.txt') -ErrorAction SilentlyContinue
Say "== $Name`: our mods (divine_stage first: the others compile against it)"
$stageJar = Build 'divine_stage'
$worldgenJar = Build 'divine_worldgen'
$patchesJar = Build 'divine_patches' # as they ship: its fixes are part of what a world looks like (D-050)
$genA = '-'; $genB = '-'
$dims = New-Object System.Collections.Generic.List[string]
foreach ($d in $Dimensions) { foreach ($x in ($d -split ',')) { if ($x.Trim()) { $dims.Add($x.Trim()) } } }
$named = New-Object System.Collections.Generic.List[string]
foreach ($pair in @(@('a', $Design), @('b', $DesignB))) {
  if (-not $pair[1]) { continue }
  $g = Join-Path $runDir "generated-$($pair[0])"
  Generate (Resolve-Path -LiteralPath $pair[1]).Path $g
  if ($pair[0] -eq 'a') { $genA = $g } else { $genB = $g }
  $cfg = Get-Content -LiteralPath (Join-Path $g 'config\divine_worldgen.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  if ($cfg.biomes) { $cfg.biomes.PSObject.Properties | ForEach-Object { if (-not $named.Contains($_.Name)) { $named.Add($_.Name) } } }
}
if ($DesignB -and -not $Design) { throw '-DesignB needs -Design' }
if ($dims.Count -eq 0) { if ($named.Count) { $dims = $named } else { $dims.AddRange([string[]]@('minecraft:overworld', 'minecraft:the_nether', 'minecraft:the_end')) } }

$inst = (Resolve-Path -LiteralPath $Instance).Path
$base = @{ Name = $srvName; KeepRunning = $true; Memory = $Memory }
$ours = @($stageJar, $worldgenJar, $patchesJar)
$lateDir = $null
if ($Jars.Count) {
  $modDir = Join-Path $runDir 'mods'
  New-Item -ItemType Directory -Force -Path $modDir | Out-Null
  foreach ($p in $Jars) { if ([IO.Path]::IsPathRooted($p)) { Copy-Item -LiteralPath $p -Destination $modDir } else { Copy-Item -Path (Join-Path $inst "mods\$p") -Destination $modDir } }
  $base.ModsFrom = $modDir
  $serverDesc = "the jars " + ((Get-ChildItem -LiteralPath $modDir -Filter *.jar | ForEach-Object { '`' + $_.Name + '`' }) -join ', ') + " with their own default settings, and ``divine_stage``, ``divine_worldgen``, ``divine_patches``"
  if ($Late.Count) {
    $lateDir = Join-Path $runDir 'mods-early'
    New-Item -ItemType Directory -Force -Path $lateDir | Out-Null
    Copy-Item -Path (Join-Path $modDir '*.jar') -Destination $lateDir
    foreach ($p in $Late) { Get-ChildItem -LiteralPath $lateDir -Filter $p -File | Remove-Item -Force }
  }
} else {
  if ($Late.Count) { throw '-Late works with -Jars (a small set of mods)' }
  $sidesOut = Join-Path $runDir 'sides'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $base.ModsFrom = Join-Path $inst 'mods'
  $base.ConfigFrom = $inst
  $base.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $serverDesc = "the mods of ``$(Split-Path -Leaf $inst)`` but its client-only ones and its structure-spacing mods (T-20), with its settings, and ``divine_stage``, ``divine_worldgen``, ``divine_patches``"
}
$serverDesc += "; maps: $(2 * $Half) blocks across around 0 0 (a point every $Step) and $(2 * $FarHalf) around 100000 100000 (every $FarStep)"
[IO.File]::WriteAllText((Join-Path $runDir 'server.txt'), $serverDesc, $utf8)
[IO.File]::WriteAllText((Join-Path $runDir 'unstable.txt'), (($UnstableMaps | ForEach-Object { $_ -split ',' }) -join "`n"), $utf8)
$extra = @($ExtraConfig | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$data = Join-Path $runDir 'data'
New-Item -ItemType Directory -Force -Path $data | Out-Null
$outDir = Join-Path $srvDir 'divine_worldgen'
$phases = New-Object System.Collections.Generic.List[string]
$logs = New-Object System.Collections.Generic.List[string]
$searches = New-Object System.Collections.Generic.List[string]
$t0Run = Get-Date

# the settings of a world with every list as the pack makes it, and a phase's settings with the copies merged in
$noneDir = Join-Path $runDir 'none-cfg'
New-Item -ItemType Directory -Force -Path $noneDir | Out-Null
$noneWorldgen = Join-Path $noneDir 'divine_worldgen.json'
[IO.File]::WriteAllText($noneWorldgen, "{ `"_about`": `"tools\\biome-test.ps1: no biome values, every list as the pack makes it`", `"biome_lists`": `"off`" }`n", $utf8)
function WithCopies([string]$cfg, [string]$tag) {
  if (-not $CopiesFrom) { return $cfg }
  $o = Get-Content -LiteralPath $cfg -Raw -Encoding UTF8 | ConvertFrom-Json
  $c = Get-Content -LiteralPath (Resolve-Path -LiteralPath $CopiesFrom).Path -Raw -Encoding UTF8 | ConvertFrom-Json
  foreach ($p in $c.PSObject.Properties) { if ($p.Name -ne '_about') { $o | Add-Member -NotePropertyName $p.Name -NotePropertyValue $p.Value -Force } }
  $dir = Join-Path $runDir "with-copies-$tag"
  New-Item -ItemType Directory -Force -Path $dir | Out-Null
  $out = Join-Path $dir 'divine_worldgen.json'
  [IO.File]::WriteAllText($out, ($o | ConvertTo-Json -Depth 30), $utf8)
  $out
}
# what is searched for: every biome a design names by its id (never, land, times), and -LocateStructures
function SearchesOf([string]$gen) {
  $out = New-Object System.Collections.Generic.List[object]
  if ($gen -eq '-') { return $out }
  $cfg = Get-Content -LiteralPath (Join-Path $gen 'config\divine_worldgen.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  if ($cfg.biomes) {
    foreach ($dimP in $cfg.biomes.PSObject.Properties) {
      $ids = @()
      if ($dimP.Value.never) { $ids += @($dimP.Value.never) }
      if ($dimP.Value.land) { $ids += @($dimP.Value.land.PSObject.Properties | ForEach-Object { $_.Name }) }
      if ($dimP.Value.times) { $ids += @($dimP.Value.times.PSObject.Properties | ForEach-Object { $_.Name }) }
      foreach ($id in $ids) { if ($id -match '^[a-z0-9_.-]+:[a-z0-9_./-]+$') { $out.Add([pscustomobject]@{ Dim = $dimP.Name; Kind = 'biome'; Id = $id }) } }
    }
  }
  foreach ($s in $LocateStructures) { $p = $s -split '=', 2; if ($p.Count -eq 2) { $out.Add([pscustomobject]@{ Dim = $p[0].Trim(); Kind = 'structure'; Id = $p[1].Trim() }) } }
  $out
}
function WaitFile([string]$file, [int]$minutes) {
  $deadline = (Get-Date).AddMinutes($minutes)
  while (-not (Test-Path -LiteralPath $file)) { if ((Get-Date) -gt $deadline) { throw "timed out waiting for $file" }; Start-Sleep -Seconds 1 }
  Start-Sleep -Milliseconds 400
}
# the places design A (or B) changed, from its plan: kinds "gained X", "lost X" and "tie", a few of each
function PlacesOf([string]$planFile) {
  $out = New-Object System.Collections.Generic.List[object]
  if (-not (Test-Path -LiteralPath $planFile)) { return $out }
  $p = Get-Content -LiteralPath $planFile -Raw -Encoding UTF8 | ConvertFrom-Json
  if (-not $p.places) { return $out }
  # ties first, then the biomes the design names (its wishes), then the rest
  $wished = @(); if ($p.wishes) { $wished = @($p.wishes.PSObject.Properties | ForEach-Object { ($_.Name -split ' ')[1] }) }
  $kinds = @($p.places.byKind.PSObject.Properties | Where-Object { @($_.Value.places).Count -gt 0 } | Sort-Object { if ($_.Name -eq 'tie') { 0 } elseif ($wished -contains (($_.Name -split ' ')[1])) { 1 } else { 2 } })
  for ($round = 0; $round -lt $PlacesPerKind; $round++) {
    foreach ($k in $kinds) {
      if ($out.Count -ge $MaxPlaces) { break }
      $pl = @($k.Value.places)
      if ($round -lt $pl.Count) { $out.Add([pscustomobject]@{ Kind = $k.Name; X = [int]$pl[$round].x; Z = [int]$pl[$round].z; Before = $pl[$round].before; After = $pl[$round].after }) }
    }
  }
  $out
}

# One phase: a server start (a new world unless -Keep), every dimension read, the server stopped.
function Phase([string]$phase, [string]$worldgenCfg, [string]$stageCfg, [switch]$Keep, [string]$ModsFrom, [object[]]$Search = @(), [hashtable]$PlacesFrom = @{}, [switch]$Survey) {
  Say "== [$phase] $(if ($Keep) { 'the same world, started again' } else { 'a new world' })"
  $boot = @{} + $base
  if ($ModsFrom) { $boot.ModsFrom = $ModsFrom }
  $boot.ExtraMods = $ours
  $cfgs = @($worldgenCfg) + $extra
  if ($stageCfg) { $cfgs += $stageCfg }
  $boot.ExtraConfig = $cfgs
  if ($Keep) { $boot.KeepWorld = $true }
  if (Test-Path -LiteralPath $outDir) { Get-ChildItem -LiteralPath $outDir -File | Remove-Item -Force } # no file of the run before is read as this one's (T-30)
  $t0 = Get-Date
  $r = Invoke-Native { & $server @boot }
  ($r.Out -split "`n" | Where-Object { $_ -match 'RESULT|ERROR/FATAL|wall time|hook check' }) | ForEach-Object { Say "   $_" }
  if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw "[$phase] the server did not boot" }
  Say ("   booted in {0:N0} s" -f ((Get-Date) - $t0).TotalSeconds)
  try {
    $v = "$(Send 'divineworldgen biomes values')"
    Say "   $($v.Substring(0, [Math]::Min(200, $v.Length)))"
    for ($i = 0; $i -lt $dims.Count; $i++) {
      $dim = $dims[$i]
      foreach ($sq in @(@{ Tag = ''; X = 0; Z = 0; H = $Half; S = $Step }, @{ Tag = 'far'; X = 100000; Z = 100000; H = $FarHalf; S = $FarStep })) {
        $nm = "${phase}_$i$($sq.Tag)"
        $answer = Send "execute in $dim run divineworldgen biomes map $nm $($sq.X) $($sq.Z) $($sq.H) $($sq.S)"
        if ($answer -notmatch 'reading the biome map') { Say "   [$phase] $dim`: $answer"; continue }
        WaitFile (Join-Path $outDir "biomes-$nm.json") 60
        Copy-Item -LiteralPath (Join-Path $outDir "biomes-$nm.json"), (Join-Path $outDir "biomes-$nm.grid") -Destination $data -Force
        $m = Get-Content -LiteralPath (Join-Path $outDir "biomes-$nm.json") -Raw -Encoding UTF8 | ConvertFrom-Json
        Say ("   [$phase] $dim map $($sq.Tag): {0:N0} points in {1:N1} s" -f $m.points, ($m.millis / 1000))
      }
      $answer = Send "execute in $dim run divineworldgen biomes plan ${phase}_$i"
      if ($answer -match 'writing plan') {
        WaitFile (Join-Path $outDir "plan-${phase}_$i.json") 20
        Copy-Item -LiteralPath (Join-Path $outDir "plan-${phase}_$i.json") -Destination $data -Force
        $pl = Get-Content -LiteralPath (Join-Path $outDir "plan-${phase}_$i.json") -Raw -Encoding UTF8 | ConvertFrom-Json
        Say "   [$phase] $dim plan: $($pl.mode); $(if ($pl.wishes) { ($pl.wishes.PSObject.Properties | ForEach-Object { '{0}: {1:N3}% -> {2:N3}% (asked {3:N3}%)' -f $_.Name, (100 * $_.Value.before), (100 * $_.Value.expected), (100 * $_.Value.asked) }) -join '; ' })"
      } else { Say "   [$phase] $dim plan: $answer" }
      $answer = Send "execute in $dim run divineworldgen biomes ties ties_${phase}_$i 0 0 $Half $Step"
      if ($answer -match 'checking ties') {
        WaitFile (Join-Path $outDir "ties-ties_${phase}_$i.json") 20
        Copy-Item -LiteralPath (Join-Path $outDir "ties-ties_${phase}_$i.json") -Destination $data -Force
        $t = Get-Content -LiteralPath (Join-Path $outDir "ties-ties_${phase}_$i.json") -Raw -Encoding UTF8 | ConvertFrom-Json
        Say "   [$phase] $dim ties at the ground: $($t.tiePoints) of $($t.points); scan and afresh differ at $($t.scanDiffersFromAfresh)"
      } else { Say "   [$phase] $dim ties: $answer" }
      # real land at the places a design changed (the same places in each world compared)
      foreach ($src in $PlacesFrom.Keys) {
        $pf = Join-Path $data "plan-${src}_$i.json"
        $k = 0
        foreach ($p in (PlacesOf $pf)) {
          $k++
          $nm = "${phase}_${i}_${src}_$k"
          $answer = Send "execute in $dim run divineworldgen biomes landties $nm $($p.X) $($p.Z) $PlaceRadius" 1800
          if (Test-Path -LiteralPath (Join-Path $outDir "landties-$nm.json")) {
            Copy-Item -LiteralPath (Join-Path $outDir "landties-$nm.json") -Destination $data -Force
            Add-Content -LiteralPath (Join-Path $data 'places.txt') -Value "$phase|$i|$src|$k|$($p.Kind)|$($p.X)|$($p.Z)|$($p.Before)|$($p.After)" -Encoding UTF8
            Say "   [$phase] $dim land at $($p.Kind) $($p.X) $($p.Z): $($answer.Substring(0, [Math]::Min(160, $answer.Length)))"
          } else { Say "   [$phase] $dim land at $($p.X) $($p.Z): $answer" }
        }
      }
      # the game's searches, timed; and where one finds something, the biome the land holds there
      foreach ($q in $Search) {
        if ($q.Dim -ne $dim) { continue }
        $s0 = Get-Date
        $answer = ("$(Send "execute in $dim run locate $($q.Kind) $($q.Id)" 1800)" -replace "[`r`n|]+", ' ')
        $secs = ((Get-Date) - $s0).TotalSeconds
        $there = ''
        if ($q.Kind -eq 'biome' -and $answer -match '\[(-?\d+), (~|-?\d+), (-?\d+)\]') {
          $y = if ($Matches[2] -eq '~') { 64 } else { $Matches[2] }
          $there = ("$(Send "execute in $dim run divineworldgen biomes at $($Matches[1]) $y $($Matches[3])")" -replace "[`r`n|]+", ' ')
        }
        $searches.Add(("{0}|{1}|{2}|{3}|{4:N1}|{5}|{6}" -f $phase, $dim, $q.Kind, $q.Id, $secs, $answer, $there))
        Say ("   [$phase] locate $($q.Kind) $($q.Id): {0:N1} s: {1}" -f $secs, $answer.Substring(0, [Math]::Min(120, $answer.Length)))
      }
      if ($Survey -and $Land -gt 0) {
        $sf = Join-Path $outDir "survey-land_${phase}_$i.json"
        $answer = Send "execute in $dim run divineworldgen survey land_${phase}_$i $LandAt $Land"
        if ($answer -match 'survey queued') {
          WaitFile $sf 45
          Copy-Item -LiteralPath $sf -Destination $data -Force
          $s = Get-Content -LiteralPath $sf -Raw -Encoding UTF8 | ConvertFrom-Json
          Say ("   [$phase] $dim`: {0} chunks of new land, {1:N1} ms each" -f $s.chunks, $s.msPerChunk)
        } else { Say "   [$phase] $dim`: no land made: $answer" }
      }
    }
  } finally {
    & $server -Name $srvName -Stop | Out-Null
  }
  $phases.Add("$phase|$($dims -join ',')")
  $log = Join-Path $srvDir 'logs\latest.log'
  if (Test-Path -LiteralPath $log) { $logs.Add("==== phase $phase`n" + [IO.File]::ReadAllText($log, [Text.Encoding]::GetEncoding(28591))) }
  [IO.File]::WriteAllText((Join-Path $runDir 'phases.txt'), (($phases -join "`n") + "`n"), $utf8)
}

$stageA = if ($Design) { Join-Path $genA 'config\divine_stage.json' } else { $null }
$searchA = SearchesOf $genA
$searchB = SearchesOf $genB
if ($Design) {
  Phase 'a' (WithCopies (Join-Path $genA 'config\divine_worldgen.json') 'a') $stageA -Search $searchA -PlacesFrom @{ a = 1 } -Survey
  if ($DesignB) {
    Phase 'kept' (WithCopies (Join-Path $genB 'config\divine_worldgen.json') 'b') (Join-Path $genB 'config\divine_stage.json') -Keep
    Phase 'b' (WithCopies (Join-Path $genB 'config\divine_worldgen.json') 'b2') (Join-Path $genB 'config\divine_stage.json') -Search $searchB -PlacesFrom @{ b = 1 }
  }
  $from = @{ a = 1 }
  if ($DesignB) { $from.b = 1 }
  $both = New-Object System.Collections.Generic.List[object]
  foreach ($q in $searchA) { $both.Add($q) }
  foreach ($q in $searchB) { if (-not ($both | Where-Object { $_.Dim -eq $q.Dim -and $_.Id -eq $q.Id -and $_.Kind -eq $q.Kind })) { $both.Add($q) } }
  Phase 'none' (WithCopies $noneWorldgen 'none') $stageA -Search $both -PlacesFrom $from -Survey
} else {
  Phase 'none' (WithCopies $noneWorldgen 'none') $null
}
if ($lateDir) {
  $cfgLate = WithCopies $(if ($Design) { Join-Path $genA 'config\divine_worldgen.json' } else { $noneWorldgen }) 'late'
  Phase 'early' $cfgLate $stageA -ModsFrom $lateDir
  Phase 'late' $cfgLate $stageA -Keep
}
[IO.File]::WriteAllText((Join-Path $data 'locate.txt'), (($searches -join "`n") + "`n"), $utf8)
[IO.File]::WriteAllText((Join-Path $runDir 'server.log'), ($logs -join "`n"), [Text.Encoding]::GetEncoding(28591))
Say ("== read in {0:N0} s; checking" -f ((Get-Date) - $t0Run).TotalSeconds)
$reportDir = Join-Path $ws 'analysis\worldgen'
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
$report = Join-Path $reportDir "biomes-$Name.md"
# the map without the edit and with design A, and what changed, for each dimension
if ($Design) {
  for ($i = 0; $i -lt $dims.Count; $i++) {
    $before = Join-Path $data "biomes-none_$i.grid"; $after = Join-Path $data "biomes-a_$i.grid"
    if ((Test-Path -LiteralPath $before) -and (Test-Path -LiteralPath $after)) {
      $png = Join-Path $reportDir ("biomes-$Name-" + ($dims[$i] -replace '[^a-z0-9_]+', '_') + '.png')
      $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'BiomeGridPng.java') $before $after $png "$Name, $($dims[$i]): the lists as the pack makes them, then with design A ($(2 * $Half) blocks across)" }
      if ($r.Code -ne 0) { Say "   no picture for $($dims[$i]): $($r.Out)" } else { Say "   picture: $png" }
    }
  }
}
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'BiomeTest.java') $runDir $genA $genB $report $Name }
foreach ($l in ("$($r.Out)" -split "`r?`n")) { if ($l.Trim()) { Say $l } } # shown and written with retries, as every line of the run's log (T-33)
[IO.File]::WriteAllText((Join-Path $runDir 'finished.txt'), "finished $(Get-Date -Format s), exit $($r.Code)`n", $utf8)
exit $r.Code
