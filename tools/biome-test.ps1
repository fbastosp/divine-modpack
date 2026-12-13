<#
.SYNOPSIS
  Measure a pack's biome maps, and test biome values (shares and patch sizes: divine_worldgen, D-058 to D-060) with a design.
.DESCRIPTION
  Boots a server with an instance's mods (all of them with its settings, or only the jars -Jars names, with their own
  defaults) and ours, and reads each dimension's biome map, as the land is made from it (shares included), over a wide square with no land
  generated
  (/divineworldgen biomes map): each biome's and each mod's share, how wide the patches are, which mod's cell each
  point is in for the biome libraries that draw cells (TerraBlender, Blueprint), and the world's record of its biome
  values. Every phase is a server start, because biome values are fixed when a world is made:
    none    a new world, no biome values: the pack as it is
    a       a new world made with -Design                         (only with -Design)
    kept    the same world started again with -DesignB in the pack: the map must not change   (only with -DesignB)
    b       a new world made with -DesignB                        (only with -DesignB)
    early   a new world without the jars -Late names; late: the same world with them: the map must not change (only with -Late)
  Then tools\BiomeTest.java checks the designs' shares against the worlds' records, that each names a biome and that
  every refused place found another, the land against the world with no values, the game's searches (/locate) for what
  design A takes out (and -LocateStructures), and the libraries' own draws, and writes analysis\worldgen\biomes-<Name>.md
  with a before/after picture per dimension. -Land: whole chunks of new land timed in the worlds none, a and b, beside
  the biome step's cost with and without the shares (the report's "Cost" table). -CopiesFrom: overworld copies for every
  phase. With no -Design it only reports where the pack stands. Exit 0 = every check held.
  -CheckOnly: no server; the last run checked again against -Design (a design that claims what didn't happen, to see the
  checks fail: T-15); the report goes to .cache\biome-test\<Name>\check.md.
  One test server at a time (T-19). A whole instance: 6 GB; a few jars: 3 GB.
.EXAMPLE
  tools\biome-test.ps1 -Name old-instance                                            # where the old instance stands
  tools\biome-test.ps1 -Name bwg -Jars 'Oh-The-Biomes-*','Oh-The-Trees-*','TerraBlender-*','Corgilib-*','geckolib-*' -Design docs\progression\test-design-biomes.yaml -DesignB docs\progression\test-design-biomes-b.yaml
  tools\biome-test.ps1 -Name bwg -CheckOnly -Design docs\progression\test-design-biomes-wrong.yaml
#>
param(
  [string]$Name = 'test',
  [string]$Instance,
  [string[]]$Jars = @(),          # jar name patterns in the instance's mods folder; none: the whole instance, with its settings
  [string[]]$Late = @(),          # jar name patterns left out of the "early" world and added for "late"
  [string]$Design,
  [string]$DesignB,
  [string[]]$Dimensions = @(),    # the dimensions read; default: those the designs name, or the three vanilla ones
  [int]$Half = 16000,             # the square read is 2 x Half blocks across
  [int]$Step = 64,                # a point every Step blocks
  [string]$Memory,
  [string[]]$UnstableMaps = @(),  # dimensions whose map changes between two starts of a world by a library's own fault (BCLib's Nether): "the same map" is reported there, not judged
  [string[]]$ExtraConfig = @(),   # settings files for every phase (a library's own settings)
  [string]$CopiesFrom,            # a JSON file with a "copies" list (overworld copies, as in divine_worldgen.json): added to every phase's settings, so a copy's shares can be tested
  [string[]]$LocateStructures = @(), # 'dimension=structure' pairs: structures whose only biomes design A takes out; each is searched for (/locate) in the worlds none and a: found without the shares, not with them
  [int]$Land = 0,                 # whole chunks of new land generated in the worlds none, a and b, to time them: a square of 2 x Land + 1 chunks (0: none; 6: 169 chunks)
  [string]$LandAt = '6000 6000',  # where that land is made (blocks x z): far from the spawn area
  [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Instance) { $Instance = Join-Path (Split-Path -Parent $ws) 'Eyes of Divine (Copy)' }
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
function Send([string]$cmd) { (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 600) -join ' ' }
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

if ($CheckOnly) {
  if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.txt'))) { throw "no finished run to check again in $runDir" }
  if (-not $Design) { throw '-CheckOnly needs -Design: the design to check the last run against' }
  $genA = Join-Path $runDir 'generated-check'
  Generate (Resolve-Path -LiteralPath $Design).Path $genA
  $genB = '-'
  $report = Join-Path $runDir 'check.md'
} else {
  if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
  New-Item -ItemType Directory -Force -Path $runDir | Out-Null
  Write-Output '== our mods (divine_stage first: the others compile against it)'
  $stageJar = Build 'divine_stage'
  $worldgenJar = Build 'divine_worldgen'
  $patchesJar = Build 'divine_patches' # as they ship: its fixes are part of what a world looks like (D-050)
  $genA = '-'; $genB = '-'
  $dims = New-Object System.Collections.Generic.List[string]
  foreach ($d in $Dimensions) { foreach ($x in ($d -split ',')) { if ($x.Trim()) { $dims.Add($x.Trim()) } } }
  $named = New-Object System.Collections.Generic.List[string]
  if ($Design) {
    $genA = Join-Path $runDir 'generated-a'
    Generate (Resolve-Path -LiteralPath $Design).Path $genA
    $cfg = Get-Content -LiteralPath (Join-Path $genA 'config\divine_worldgen.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($cfg.biomes) { $cfg.biomes.PSObject.Properties | ForEach-Object { $named.Add($_.Name) } }
  }
  if ($DesignB) {
    if (-not $Design) { throw '-DesignB needs -Design' }
    $genB = Join-Path $runDir 'generated-b'
    Generate (Resolve-Path -LiteralPath $DesignB).Path $genB
    $cfg = Get-Content -LiteralPath (Join-Path $genB 'config\divine_worldgen.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($cfg.biomes) { $cfg.biomes.PSObject.Properties | ForEach-Object { if (-not $named.Contains($_.Name)) { $named.Add($_.Name) } } }
  }
  if ($dims.Count -eq 0) { if ($named.Count) { $dims = $named } else { $dims.AddRange([string[]]@('minecraft:overworld', 'minecraft:the_nether', 'minecraft:the_end')) } }

  # the settings of a world with no biome values: the design's stages (if any), divine_worldgen's with nothing in it
  $noneDir = Join-Path $runDir 'none'
  New-Item -ItemType Directory -Force -Path $noneDir | Out-Null
  $emptyWorldgen = Join-Path $noneDir 'divine_worldgen.json'
  [IO.File]::WriteAllText($emptyWorldgen, "{ `"_about`": `"tools\\biome-test.ps1: no biome values`" }`n", $utf8)

  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $base = @{ Name = $srvName; KeepRunning = $true; Memory = $Memory }
  $ours = @($stageJar, $worldgenJar, $patchesJar)
  $lateDir = $null
  if ($Jars.Count) {
    $modDir = Join-Path $runDir 'mods'
    New-Item -ItemType Directory -Force -Path $modDir | Out-Null
    foreach ($p in $Jars) { Copy-Item -Path (Join-Path $inst "mods\$p") -Destination $modDir }
    $base.ModsFrom = $modDir
    $serverDesc = "the jars " + (($Jars | ForEach-Object { '`' + $_ + '`' }) -join ', ') + " of ``$(Split-Path -Leaf $inst)`` with their own default settings, and ``divine_stage``, ``divine_worldgen``, ``divine_patches``"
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
  $serverDesc += "; a square $(2 * $Half) blocks across, a point every $Step blocks"
  [IO.File]::WriteAllText((Join-Path $runDir 'server.txt'), $serverDesc, $utf8)
  [IO.File]::WriteAllText((Join-Path $runDir 'unstable.txt'), (($UnstableMaps | ForEach-Object { $_ -split ',' }) -join "`n"), $utf8)
  $extra = @($ExtraConfig | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })

  $data = Join-Path $runDir 'data'
  New-Item -ItemType Directory -Force -Path $data | Out-Null
  $outDir = Join-Path $srvDir 'divine_worldgen'
  $phases = New-Object System.Collections.Generic.List[string]
  $logs = New-Object System.Collections.Generic.List[string]
  $t0Run = Get-Date

  # One phase: a server start (a new world unless -Keep), every dimension's map read, the server stopped.
  function Phase([string]$phase, [string]$worldgenCfg, [string]$stageCfg, [switch]$Keep, [string]$ModsFrom) {
    Write-Output "== [$phase] $(if ($Keep) { 'the same world, started again' } else { 'a new world' })"
    $boot = @{} + $base
    if ($ModsFrom) { $boot.ModsFrom = $ModsFrom }
    $boot.ExtraMods = $ours
    $cfgs = @($worldgenCfg) + $extra
    if ($stageCfg) { $cfgs += $stageCfg }
    $boot.ExtraConfig = $cfgs
    if ($Keep) { $boot.KeepWorld = $true }
    $r = Invoke-Native { & $server @boot }
    Write-Output ($r.Out -split "`n" | Where-Object { $_ -match 'RESULT|ERROR/FATAL|wall time' })
    if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw "[$phase] the server did not boot" }
    try {
      Get-ChildItem -LiteralPath $outDir -Filter 'biomes-*' -File -ErrorAction SilentlyContinue | Remove-Item -Force
      $v = "$(Send 'divineworldgen biomes values')"
      Write-Output "   $($v.Substring(0, [Math]::Min(170, $v.Length)))"
      for ($i = 0; $i -lt $dims.Count; $i++) {
        $file = Join-Path $outDir "biomes-${phase}_$i.json"
        $answer = Send "execute in $($dims[$i]) run divineworldgen biomes map ${phase}_$i 0 0 $Half $Step"
        if ($answer -notmatch 'reading the biome map') { Write-Output "   [$phase] $($dims[$i]): $answer"; continue }
        $deadline = (Get-Date).AddMinutes(60)
        while (-not (Test-Path -LiteralPath $file)) { if ((Get-Date) -gt $deadline) { throw "timed out waiting for $file" }; Start-Sleep -Seconds 1 }
        Start-Sleep -Milliseconds 300
        Copy-Item -LiteralPath $file -Destination $data -Force
        Copy-Item -LiteralPath (Join-Path $outDir "biomes-${phase}_$i.grid") -Destination $data -Force
        $m = Get-Content -LiteralPath $file -Raw -Encoding UTF8 | ConvertFrom-Json
        Write-Output ("   [$phase] $($dims[$i]): {0:N0} points in {1:N1} s ({2} microseconds each)" -f $m.points, ($m.millis / 1000), $m.microsPerPoint)
        # searches: a biome design A takes out of this dimension, and the structures named for it, looked for as a player would
        if ($phase -in 'none', 'a') {
          foreach ($q in $searches) {
            if ($q.Dim -ne $dims[$i]) { continue }
            $answer = "$(Send "execute in $($q.Dim) run locate $($q.Kind) $($q.Id)")" -replace "[`r`n|]+", ' '
            $found.Add("$phase|$($q.Dim)|$($q.Kind)|$($q.Id)|$answer")
            Write-Output "   [$phase] locate $($q.Kind) $($q.Id): $($answer.Substring(0, [Math]::Min(110, $answer.Length)))"
          }
        }
        # whole chunks of new land, timed (the cost of the shares against a whole chunk's)
        if ($Land -gt 0 -and $phase -in 'none', 'a', 'b') {
          $landFile = Join-Path $outDir "survey-land_${phase}_$i.json"
          if (Test-Path -LiteralPath $landFile) { Remove-Item -LiteralPath $landFile -Force }
          $answer = Send "execute in $($dims[$i]) run divineworldgen survey land_${phase}_$i $LandAt $Land"
          if ($answer -notmatch 'survey queued') { Write-Output "   [$phase] $($dims[$i]): no land made: $answer" } else {
            $deadline = (Get-Date).AddMinutes(45)
            while (-not (Test-Path -LiteralPath $landFile)) { if ((Get-Date) -gt $deadline) { throw "timed out waiting for $landFile" }; Start-Sleep -Seconds 2 }
            Start-Sleep -Milliseconds 300
            Copy-Item -LiteralPath $landFile -Destination $data -Force
            $s = Get-Content -LiteralPath $landFile -Raw -Encoding UTF8 | ConvertFrom-Json
            Write-Output ("   [$phase] $($dims[$i]): {0} chunks of new land, {1:N1} ms each" -f $s.chunks, $s.msPerChunk)
            # the land against the map: the chunks just made hold the biomes the map answers by its shares (BiomeLand)
            $checkFile = Join-Path $outDir "biomes-land-land_${phase}_$i.json"
            if (Test-Path -LiteralPath $checkFile) { Remove-Item -LiteralPath $checkFile -Force }
            $answer = Send "execute in $($dims[$i]) run divineworldgen biomes land land_${phase}_$i $LandAt $([Math]::Min($Land, 6))"
            if (Test-Path -LiteralPath $checkFile) {
              Copy-Item -LiteralPath $checkFile -Destination $data -Force
              $c = Get-Content -LiteralPath $checkFile -Raw -Encoding UTF8 | ConvertFrom-Json
              Write-Output "   [$phase] $($dims[$i]): the land against the map: $($c.differ) of $($c.placesAsked) places differ by the shares, $($c.differByTheGamesOwnReading) by the game's own two readings"
            } else { Write-Output "   [$phase] $($dims[$i]): no land check: $answer" }
          }
        }
      }
    } finally {
      & $server -Name $srvName -Stop | Out-Null
    }
    $phases.Add("$phase|$($dims -join ',')")
    $log = Join-Path $srvDir 'logs\latest.log'
    if (Test-Path -LiteralPath $log) { $logs.Add("==== phase $phase`n" + [IO.File]::ReadAllText($log, [Text.Encoding]::GetEncoding(28591))) }
  }

  # overworld copies for every phase (the design file doesn't write them yet): merged into each phase's divine_worldgen.json
  function WithCopies([string]$cfg, [string]$tag) {
    if (-not $CopiesFrom) { return $cfg }
    $o = Get-Content -LiteralPath $cfg -Raw -Encoding UTF8 | ConvertFrom-Json
    $c = Get-Content -LiteralPath (Resolve-Path -LiteralPath $CopiesFrom).Path -Raw -Encoding UTF8 | ConvertFrom-Json
    $o | Add-Member -NotePropertyName copies -NotePropertyValue @($c.copies) -Force
    $dir = Join-Path $runDir "with-copies-$tag"
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $out = Join-Path $dir 'divine_worldgen.json'
    [IO.File]::WriteAllText($out, ($o | ConvertTo-Json -Depth 30), $utf8)
    $out
  }
  # what is searched for in the worlds none and a: every biome design A gives a share of 0 by its id, and -LocateStructures
  $searches = New-Object System.Collections.Generic.List[object]
  $found = New-Object System.Collections.Generic.List[string]
  if ($Design) {
    $cfgA = Get-Content -LiteralPath (Join-Path $genA 'config\divine_worldgen.json') -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($dimP in $cfgA.biomes.PSObject.Properties) {
      if ($dimP.Value.biome) { foreach ($b in $dimP.Value.biome.PSObject.Properties) { if ($b.Value -eq 0 -and $b.Name -match '^[a-z0-9_.-]+:[a-z0-9_./-]+$') { $searches.Add([pscustomobject]@{ Dim = $dimP.Name; Kind = 'biome'; Id = $b.Name }) } } }
    }
    foreach ($s in $LocateStructures) { $p = $s -split '=', 2; if ($p.Count -eq 2) { $searches.Add([pscustomobject]@{ Dim = $p[0].Trim(); Kind = 'structure'; Id = $p[1].Trim() }) } }
  }
  $stageA = if ($Design) { Join-Path $genA 'config\divine_stage.json' } else { $null }
  Phase 'none' (WithCopies $emptyWorldgen 'none') $stageA
  if ($Design) {
    Phase 'a' (WithCopies (Join-Path $genA 'config\divine_worldgen.json') 'a') $stageA
    if ($DesignB) {
      Phase 'kept' (WithCopies (Join-Path $genB 'config\divine_worldgen.json') 'b') (Join-Path $genB 'config\divine_stage.json') -Keep
      Phase 'b' (WithCopies (Join-Path $genB 'config\divine_worldgen.json') 'b') (Join-Path $genB 'config\divine_stage.json')
    }
  }
  if ($lateDir) {
    $cfgLate = WithCopies $(if ($Design) { Join-Path $genA 'config\divine_worldgen.json' } else { $emptyWorldgen }) 'late'
    Phase 'early' $cfgLate $stageA -ModsFrom $lateDir
    Phase 'late' $cfgLate $stageA -Keep
  }
  [IO.File]::WriteAllText((Join-Path $runDir 'phases.txt'), (($phases -join "`n") + "`n"), $utf8)
  [IO.File]::WriteAllText((Join-Path $data 'locate.txt'), (($found -join "`n") + "`n"), $utf8)
  [IO.File]::WriteAllText((Join-Path $runDir 'server.log'), ($logs -join "`n"), [Text.Encoding]::GetEncoding(28591))
  Write-Output ("== read in {0:N0} s; checking" -f ((Get-Date) - $t0Run).TotalSeconds)
  $reportDir = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
  $report = Join-Path $reportDir "biomes-$Name.md"
  # the map before and after, and what changed, for each dimension read in both worlds
  if ($Design) {
    for ($i = 0; $i -lt $dims.Count; $i++) {
      $before = Join-Path $data "biomes-none_$i.grid"; $after = Join-Path $data "biomes-a_$i.grid"
      if ((Test-Path -LiteralPath $before) -and (Test-Path -LiteralPath $after)) {
        $png = Join-Path $reportDir ("biomes-$Name-" + ($dims[$i] -replace '[^a-z0-9_]+', '_') + '.png')
        $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'BiomeGridPng.java') $before $after $png "$Name, $($dims[$i]): no values, then design A ($(2 * $Half) blocks across)" }
        if ($r.Code -ne 0) { Write-Output "   no picture for $($dims[$i]): $($r.Out)" } else { Write-Output "   picture: $png" }
      }
    }
  }
}
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'BiomeTest.java') $runDir $genA $genB $report $Name }
Write-Output $r.Out
exit $r.Code
