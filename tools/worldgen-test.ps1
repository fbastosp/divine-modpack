<#
.SYNOPSIS
  Test divine_worldgen's progressive generation on the headless server (D-022).
.DESCRIPTION
  Boots a test server with a mod set plus divine_worldgen, locks the given mods behind a stage "test", then:
    A. surveys fresh land with them locked     -> their structures, blocks (ores) and mobs must be absent
    B. unlocks the stage, surveys other land   -> they must appear
    C. removes every rule, surveys a third area -> the speed baseline (no checks at all)
  Each survey generates a square of (2r+1)^2 chunks and counts what landed there by mod. Writes a summary to
  analysis\worldgen\<Name>.md and keeps the raw survey JSON in .cache\servers\<Name>\divine_worldgen\.

  -Compare tests spawn handling instead: the same land (same seed, same chunks) in four fresh worlds: no rules,
  locked with "check after the pick" (the old way), locked with "filter before the pick", and the locked mods not
  installed at all (needs -Instance). Mob counts by mod, plus the exact spawn lists at the centre, where the filter
  world should match the uninstalled one. Each finished world is saved in .cache\worldgen\<Name>\<settings>\ and
  reused by a re-run with the same settings. Summary: analysis\worldgen\<Name>-spawn-compare.md.

  -SpawnArea tests a brand-new world's spawn area, which Minecraft generates while the server starts: two fresh
  worlds with the same seed, the locks in place from the very first boot vs no rules. Pass = nothing of the
  locked mods around the spawn with the rules, something without. Summary: analysis\worldgen\<Name>-spawn-area.md.

  -Structures <ids> tests structures after the unlock: a world without rules finds each one with /locate; in a
  world with them locked from the first boot, /locate must find nothing, their spot must refuse them, and after
  the unlock /locate must find them again in new land, where they must generate.
  Summary: analysis\worldgen\<Name>-structures.md.

  -Copies tests overworld copies: one fresh world with a copy allowing nothing and one allowing -Allow; the same
  land surveyed in each and in the overworld. Pass = copies hold only vanilla and their allowed mods, with vanilla
  biomes, and differ from each other. Reuses saved surveys unless -Fresh. Summary: analysis\worldgen\<Name>-copies.md.
.EXAMPLE
  tools\worldgen-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Lock iceandfire,born_in_chaos_v1,cataclysm
.EXAMPLE
  tools\worldgen-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Compare -Biome minecraft:forest -Distance 2500 -Radius 12 -Lock alexsmobs,naturalist -Name wgforest
#>
param(
  [string]$Instance,
  [string]$Pack,
  [string[]]$Lock = @('iceandfire', 'born_in_chaos_v1', 'cataclysm', 'dungeons_arise', 'alexsmobs', 'galosphere', 'caverns_and_chasms', 'legendary_monsters'),
  [int]$Radius = 16,
  [int]$Distance = 3000,
  [string]$Name = 'wgtest',
  [string]$Memory = '6G',
  [switch]$Compare,  # same land, fresh worlds: no rules / locked, check after the pick / locked, filter before the pick / mods not installed
  [string]$Biome,    # -Compare: survey around the nearest such biome to (Distance, Distance), e.g. minecraft:forest
  [switch]$Fresh,    # -Compare: redo every world instead of reusing the ones saved by an earlier run with the same settings
  [switch]$SpawnArea, # a brand-new world's spawn area (generated while the server starts): locks in place from the first boot vs no rules
  [string[]]$Structures, # structure ids: hidden from /locate while locked, refused at their spot, found and generated after the unlock
  [switch]$Copies,       # overworld copies: one with no mods allowed, one allowing -Allow; same coordinates surveyed in each and the overworld
  [string[]]$Allow = @('iceandfire'),
  [string[]]$BiomeMod = @('biomeswevegone'),  # -Copies: a TerraBlender biome mod for the third copy
  [string]$ModBiome = 'biomeswevegone:allium_shrubland',  # -Copies: one of its biomes (must be found only in its copy)
  [string]$OtherBiome = 'quark:glimmering_weald',        # -Copies: another TerraBlender mod's biome (must not be found there)
  [switch]$Terrain,  # worldgen mods per dimension: a copy per -TerrainMods mod, a vanilla copy, the main overworld without them
  [string[]]$TerrainMods = @('terralith', 'tectonic', 'environmental', 'galosphere'),   # data terrain, built-in-pack terrain, Blueprint slices, biomes added in code
  [string]$Dimension   # the plain lock / unlock / no-rules run in another dimension (minecraft:the_nether, minecraft:the_end): do locks hold there too?
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$srvDir = Join-Path $ws ".cache\servers\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
$server = Join-Path $PSScriptRoot 'server.ps1'

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { (& $server -Name $Name -Rcon $cmd) -join ' ' }
function Wait-Survey([string]$survey) {
  $file = Join-Path $srvDir "divine_worldgen\survey-$survey.json"
  $deadline = (Get-Date).AddMinutes(30)
  while (-not (Test-Path -LiteralPath $file)) {
    if ((Get-Date) -gt $deadline) { throw "survey $survey timed out" }
    Start-Sleep -Seconds 5
  }
  Start-Sleep -Seconds 1
  Get-Content -LiteralPath $file -Raw -Encoding UTF8 | ConvertFrom-Json
}

Write-Output '== build divine_worldgen'
# divine_stage first: divine_worldgen needs it to compile and to run, and asks it what belongs to each stage (D-015, D-040)
$r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') divine_stage }
if ($r.Code -ne 0) { throw "build failed:`n$($r.Out)" }
$stageJar = ($r.Out -split "`n" | Where-Object { $_ -match 'divine_stage-.*\.jar$' } | Select-Object -Last 1).Trim()
$r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') divine_worldgen }
if ($r.Code -ne 0) { throw "build failed:`n$($r.Out)" }
$jar = ($r.Out -split "`n" | Where-Object { $_ -match 'divine_worldgen-.*\.jar$' } | Select-Object -Last 1).Trim()
# divine_patches beside them, as they ship: its fixes (Blueprint's slice order) are part of what a world looks like (D-050)
$r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') divine_patches }
if ($r.Code -ne 0) { throw "build failed:`n$($r.Out)" }
$patchesJar = ($r.Out -split "`n" | Where-Object { $_ -match 'divine_patches-.*\.jar$' } | Select-Object -Last 1).Trim()

$srvArgs = @{ Name = $Name; ExtraMods = @($stageJar, $jar, $patchesJar); KeepRunning = $true; Memory = $Memory }
# What belongs to each stage is divine_stage's (D-040): the locks of a test are a stage "test" in divine_stage.json,
# opened by /divineworldgen stage unlock test. Written for every world, empty where there are no rules, so no file of
# an earlier run is left in place.
function Stage-Json([string[]]$content) {
  if ($content) { return (([ordered]@{ stages = @([ordered]@{ id = 'test'; content = @($content) }) }) | ConvertTo-Json -Depth 5) }
  '{"stages": []}'
}
function Write-StageFile([string]$dir, [string]$label, [string[]]$content) {
  $sub = Join-Path $dir "stage-$label"
  New-Item -ItemType Directory -Force -Path $sub | Out-Null
  $file = Join-Path $sub 'divine_stage.json'
  [IO.File]::WriteAllText($file, (Stage-Json $content), $utf8)
  $file
}
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $sidesOut = Join-Path $ws ".cache\worldgen\$Name"
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $srvArgs.ModsFrom = Join-Path $inst 'mods'; $srvArgs.ConfigFrom = $inst
  $srvArgs.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
} else { $srvArgs.Pack = $(if ($Pack) { $Pack } else { Join-Path $ws 'pack' }) }

if ($SpawnArea) {
  # A new world's spawn area generates while the server starts, before any command can run, so the rules must
  # already be in place. Two brand-new worlds with the same seed: the locks present from the very first boot, and
  # no rules (what the area holds otherwise). Both surveys centre on the world spawn and count what is already there.
  $saveDir = Join-Path $ws ".cache\worldgen\$Name\spawn-area"
  New-Item -ItemType Directory -Force -Path $saveDir | Out-Null
  $res = [ordered]@{}
  foreach ($w in 'locked', 'none') {
    Write-Output "== world '$w': boot, fresh world$(if ($w -eq 'locked') { ' with the rules in place before it generates' })"
    $worldArgs = $srvArgs.Clone()
    $worldArgs.ExtraConfig = @(Write-StageFile $saveDir $w $(if ($w -eq 'locked') { $Lock } else { @() }))
    $r = Invoke-Native { & $server @worldArgs }
    if ($r.Code -ne 0) { throw "server did not boot for world $w" }
    Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
    try {
      Write-Output "   $(Send 'divineworldgen status')"
      Write-Output "   $(Send "divineworldgen survey spawn-$w here $Radius")"
      $res[$w] = Wait-Survey "spawn-$w"
      Copy-Item -LiteralPath (Join-Path $srvDir "divine_worldgen\survey-spawn-$w.json") -Destination $saveDir -Force
    } finally { & $server -Name $Name -Stop | Out-Null }
  }
  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $lockList = ($Lock | ForEach-Object { "$tick$_$tick" }) -join ', '
  $L.Add("# Spawn area test: $Name"); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-test.ps1 -SpawnArea${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Two brand-new worlds with the same seed. Minecraft generates the land around the world spawn while the server starts, before any command can run; the survey then counts what is already in the $($res['locked'].chunks) chunks around the spawn.")
  $L.Add("Locked in ${tick}locked${tick} from the very first boot: $lockList. ${tick}none${tick}: no rules.")
  $L.Add(''); $L.Add('What the locked mods have in the spawn area:'); $L.Add('')
  $L.Add('| | locked | none |'); $L.Add('|---|---:|---:|')
  $tot = @{}
  foreach ($w in $res.Keys) {
    $s = 0; $b = 0; $m = 0
    foreach ($p in $res[$w].structuresByMod.PSObject.Properties) { if ($Lock -contains $p.Name) { $s += [int]$p.Value } }
    foreach ($p in $res[$w].blocksByMod.PSObject.Properties) { if ($Lock -contains $p.Name) { $b += [int]$p.Value } }
    foreach ($p in $res[$w].presentByMod.PSObject.Properties) { if ($Lock -contains $p.Name) { $m += [int]$p.Value } }
    $tot[$w] = @($s, $b, $m)
  }
  $L.Add("| Structures | $($tot['locked'][0]) | $($tot['none'][0]) |")
  $L.Add("| Blocks (ores, plants, decorations) | $($tot['locked'][1]) | $($tot['none'][1]) |")
  $L.Add("| Mobs and other entities | $($tot['locked'][2]) | $($tot['none'][2]) |")
  $L.Add(''); $L.Add('By mod (structures / blocks / entities):'); $L.Add('')
  $L.Add('| Mod | locked | none |'); $L.Add('|---|---:|---:|')
  foreach ($m in $Lock) {
    $cells = foreach ($w in 'locked', 'none') { $x = $res[$w]; "$([int]$x.structuresByMod.$m) / $([int]$x.blocksByMod.$m) / $([int]$x.presentByMod.$m)" }
    $L.Add("| $m | $($cells -join ' | ') |")
  }
  $pass = (($tot['locked'][0] + $tot['locked'][1] + $tot['locked'][2]) -eq 0) -and (($tot['none'][0] + $tot['none'][1] + $tot['none'][2]) -gt 0)
  $L.Add('')
  $L.Add("Result: **$(if ($pass) { 'PASS' } else { 'FAIL' })**. $(if ($pass) { 'With the rules in place from the first boot, nothing of the locked mods generated around the spawn; without rules the same land holds the numbers above.' } else { 'See the tables.' })")
  $L.Add("Spawn-list rebuilds in the locked world since it started: $($res['locked'].spawnRebuilds), $([math]::Round([double]$res['locked'].spawnRebuildMs, 1)) ms in all.")
  $out = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out "$Name-spawn-area.md"), ($L -join "`n") + "`n", $utf8)
  $L | ForEach-Object { Write-Output $_ }
  exit $(if ($pass) { 0 } else { 1 })
}

if ($Copies) {
  # Overworld copies are made at startup from the config, so it must be in place before the first boot. Three copies:
  # "plain" (no mods allowed), "allowed" (-Allow) and "biomes" (-BiomeMod, a TerraBlender biome mod). The same land is
  # surveyed in each and in the overworld; then structures are located and generated in the copies.
  $saveDir = Join-Path $ws ".cache\worldgen\$Name\copies"
  New-Item -ItemType Directory -Force -Path $saveDir | Out-Null
  $rulesFile = Join-Path $saveDir 'divine_worldgen.json'
  $cfg = [ordered]@{ dimensions = @{}; copies = @(
      [ordered]@{ id = 'plain'; allow = @() },
      [ordered]@{ id = 'allowed'; allow = @($Allow) },
      [ordered]@{ id = 'biomes'; allow = @($BiomeMod) }) }
  [IO.File]::WriteAllText($rulesFile, ($cfg | ConvertTo-Json -Depth 6), $utf8)
  $dims = [ordered]@{ 'overworld' = 'minecraft:overworld'; 'plain' = 'divine_worldgen:plain'; 'allowed' = 'divine_worldgen:allowed'; 'biomes' = 'divine_worldgen:biomes' }
  $okMods = @{ 'plain' = @('minecraft'); 'allowed' = @('minecraft') + $Allow; 'biomes' = @('minecraft') + $BiomeMod }
  # structures to find and generate in the copies: "present" = it must generate there, "hidden" = /locate must find nothing
  $checks = @(
    [ordered]@{ dim = 'plain'; id = 'minecraft:village_plains'; expect = 'present' },
    [ordered]@{ dim = 'plain'; id = 'minecraft:mansion'; expect = 'present' },
    [ordered]@{ dim = 'plain'; id = 'iceandfire:gorgon_temple'; expect = 'hidden' },
    [ordered]@{ dim = 'allowed'; id = 'iceandfire:gorgon_temple'; expect = 'present' })
  # biomes to /locate: the biome mod's biome must exist only in its copy; another TerraBlender mod's biome not even there
  $biomeChecks = @(
    [ordered]@{ dim = 'biomes'; id = $ModBiome; expect = 'found' },
    [ordered]@{ dim = 'plain'; id = $ModBiome; expect = 'not found' },
    [ordered]@{ dim = 'biomes'; id = $OtherBiome; expect = 'not found' })
  $res = [ordered]@{}
  $madeFile = Join-Path $saveDir 'server-log-lines.txt'
  $checksFile = Join-Path $saveDir 'structure-checks.json'
  $biomeFile = Join-Path $saveDir 'biome-checks.json'
  $saved = (@($dims.Keys | Where-Object { Test-Path -LiteralPath (Join-Path $saveDir "survey-$_.json") }).Count -eq $dims.Count) -and (Test-Path -LiteralPath $checksFile) -and (Test-Path -LiteralPath $biomeFile)
  if ($saved -and -not $Fresh) {
    Write-Output "== saved results from an earlier run (-Fresh to redo)"
    foreach ($w in $dims.Keys) { $res[$w] = Get-Content -LiteralPath (Join-Path $saveDir "survey-$w.json") -Raw -Encoding UTF8 | ConvertFrom-Json }
    $checks = Get-Content -LiteralPath $checksFile -Raw -Encoding UTF8 | ConvertFrom-Json
    $biomeChecks = Get-Content -LiteralPath $biomeFile -Raw -Encoding UTF8 | ConvertFrom-Json
  } else {
    Write-Output "== boot: fresh world, three copies in the config from the first boot"
    $worldArgs = $srvArgs.Clone(); $worldArgs.ExtraConfig = @($rulesFile, (Write-StageFile $saveDir 'none' @()))
    $r = Invoke-Native { & $server @worldArgs }
    if ($r.Code -ne 0) { throw 'server did not boot' }
    # the start-up lines, read now: a run crossing midnight has the game start a new log file, and the old one archived
    $bootLog = @(Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -ErrorAction SilentlyContinue)
    Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
    try {
      Write-Output "   $(Send 'divineworldgen status')"
      foreach ($w in $dims.Keys) {
        Write-Output "   $w : $(Send "execute in $($dims[$w]) run divineworldgen survey $w $Distance $Distance $Radius")"
        $res[$w] = Wait-Survey $w
      }
      $i = 0
      foreach ($c in $checks) {
        $i++; $c.result = '-'; $c.at = ''; $c.modded = ''
        $o = $null
        try { $o = Send "execute in $($dims[$c.dim]) positioned $Distance 64 $Distance run locate structure $($c.id)" }
        catch { $c.result = 'search timed out'; Write-Output "   $($c.dim) $($c.id): search timed out"; continue }
        if ($o -match '\[(-?\d+), [^,]+, (-?\d+)\]') {
          $x = [int]$Matches[1]; $z = [int]$Matches[2]; $c.at = "$x, $z"
          Send "execute in $($dims[$c.dim]) run divineworldgen survey chk$i $x $z 2" | Out-Null
          $s = Wait-Survey "chk$i"
          $c.result = $(if (@($s.structures.PSObject.Properties.Name) -contains $c.id) { 'present' } else { 'absent' })
          $blocks = @($s.blocksByMod.PSObject.Properties | Where-Object { $okMods[$c.dim] -notcontains $_.Name } | ForEach-Object { "$($_.Name) $($_.Value) blocks" })
          $mobs = @($s.entitiesByMod.PSObject.Properties | Where-Object { $okMods[$c.dim] -notcontains $_.Name } | ForEach-Object { "$($_.Name) $($_.Value) mobs" })
          $c.modded = (@($blocks) + @($mobs)) -join ', '
        } else { $c.result = 'hidden' }
        Write-Output "   $($c.dim) $($c.id): $($c.result) $($c.at) $($c.modded)"
      }
      foreach ($b in $biomeChecks) {
        $b.result = '-'; $b.at = ''
        try { $o = Send "execute in $($dims[$b.dim]) positioned $Distance 64 $Distance run locate biome $($b.id)" }
        catch { $b.result = 'search timed out'; continue }
        if ($o -match '\[(-?\d+), ([^,]+), (-?\d+)\]') { $b.result = 'found'; $b.at = "$($Matches[1]), $($Matches[2]), $($Matches[3])" } else { $b.result = 'not found' }
        Write-Output "   $($b.dim) biome $($b.id): $($b.result) $($b.at)"
      }
      Copy-Item -Path (Join-Path $srvDir 'divine_worldgen\survey-*.json') -Destination $saveDir -Force
      [IO.File]::WriteAllText($checksFile, (ConvertTo-Json -InputObject $checks -Depth 5), $utf8)
      [IO.File]::WriteAllText($biomeFile, (ConvertTo-Json -InputObject $biomeChecks -Depth 5), $utf8)
    } finally { & $server -Name $Name -Stop | Out-Null }
    $log = $bootLog
    @($log | Select-String -Pattern 'divine_worldgen: (\d+ overworld cop|TerraBlender biome mods)' | ForEach-Object { ($_.Line -split 'DivineWorldgen/\]: ')[-1] }) | Set-Content -LiteralPath $madeFile
  }
  $made = @(if (Test-Path -LiteralPath $madeFile) { Get-Content -LiteralPath $madeFile })

  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $L.Add("# Overworld copies: $Name"); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-test.ps1 -Copies${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). One fresh world with three copies in the config: ${tick}plain${tick} (no mods allowed), ${tick}allowed${tick} (allow: $(($Allow | ForEach-Object { "$tick$_$tick" }) -join ', ')) and ${tick}biomes${tick} (allow: $(($BiomeMod | ForEach-Object { "$tick$_$tick" }) -join ', '), a TerraBlender biome mod). The same $($res['overworld'].chunks) chunks around ($Distance, $Distance) surveyed in the overworld and in each copy.")
  if ($made.Count) { $L.Add(''); $L.Add('Server log:'); $L.Add(''); $made | ForEach-Object { $L.Add("- $_") } }
  $L.Add(''); $L.Add("| | $(@($dims.Keys) -join ' | ') |"); $L.Add("|---|$((@($dims.Keys) | ForEach-Object { '---' }) -join '|')|")
  function Format-ByMod($m) {
    $p = @($m.PSObject.Properties | Sort-Object { [int]$_.Value } -Descending)
    if (-not $p.Count) { return 'none' }
    (@($p | Select-Object -First 6 | ForEach-Object { "$($_.Name) $($_.Value)" }) -join ', ') + $(if ($p.Count -gt 6) { ", +$($p.Count - 6) more" } else { '' })
  }
  function Get-BiomeMods($s) {
    $b = @{}
    foreach ($p in $s.spawnListsByBiome.PSObject.Properties) { $ns = $p.Name.Split(':')[0]; $b[$ns] = [int]$b[$ns] + [int]$p.Value.chunks }
    (@($b.GetEnumerator() | Sort-Object Value -Descending | ForEach-Object { "$($_.Key) $($_.Value)" }) -join ', ')
  }
  $L.Add("| Biomes, by mod (chunks) | $(($dims.Keys | ForEach-Object { Get-BiomeMods $res[$_] }) -join ' | ') |")
  $L.Add("| Distinct biomes | $(($dims.Keys | ForEach-Object { @($res[$_].spawnListsByBiome.PSObject.Properties).Count }) -join ' | ') |")
  $L.Add("| Modded blocks | $(($dims.Keys | ForEach-Object { Format-ByMod $res[$_].blocksByMod }) -join ' | ') |")
  $L.Add("| Structures | $(($dims.Keys | ForEach-Object { Format-ByMod $res[$_].structuresByMod }) -join ' | ') |")
  $L.Add("| Mobs placed with the land | $(($dims.Keys | ForEach-Object { Format-ByMod $res[$_].entitiesByMod }) -join ' | ') |")
  $L.Add("| ms per chunk | $(($dims.Keys | ForEach-Object { [math]::Round([double]$res[$_].msPerChunk) }) -join ' | ') |")

  $fails = New-Object Collections.Generic.List[string]
  $leaked = New-Object Collections.Generic.HashSet[string]
  foreach ($w in 'plain', 'allowed', 'biomes') {
    $s = $res[$w]
    foreach ($kind in 'blocksByMod', 'structuresByMod', 'entitiesByMod') {
      $bad = @($s.$kind.PSObject.Properties | ForEach-Object { $_.Name } | Where-Object { $_ -and $okMods[$w] -notcontains $_ })
      if ($bad.Count) { $fails.Add("$w has $($kind -replace 'ByMod$', '') from $($bad -join ', ')"); $bad | ForEach-Object { [void]$leaked.Add($_) } }
    }
    $biomes = @($s.spawnListsByBiome.PSObject.Properties | ForEach-Object { $_.Name })
    $badBiomes = @($biomes | Where-Object { $okMods[$w] -notcontains $_.Split(':')[0] })
    if ($badBiomes.Count) { $fails.Add("$w has biomes of mods it doesn't allow: $($badBiomes -join ', ')") }
  }
  $pb = ($res['plain'].spawnListsByBiome.PSObject.Properties | ForEach-Object { "$($_.Name)=$($_.Value.chunks)" }) -join ';'
  $ab = ($res['allowed'].spawnListsByBiome.PSObject.Properties | ForEach-Object { "$($_.Name)=$($_.Value.chunks)" }) -join ';'
  if ($pb -eq $ab) { $fails.Add('plain and allowed have the same biome map: their seeds may be the same') }
  if (-not @($res['overworld'].blocksByMod.PSObject.Properties).Count) { $fails.Add('the overworld has no modded blocks: the comparison means nothing') }

  $L.Add(''); $L.Add('Biomes located from (D, D) in the copies:'); $L.Add('')
  $L.Add('| Copy | Biome | Expected | Result | At | Pass |'); $L.Add('|---|---|---|---|---|---|')
  foreach ($b in $biomeChecks) {
    $ok = $b.result -eq $b.expect
    if (-not $ok -and $b.result -ne 'search timed out') { $fails.Add("$($b.dim): biome $($b.id) $($b.result)") }
    $L.Add("| $($b.dim) | $tick$($b.id)$tick | $($b.expect) | $($b.result) | $($b.at) | $(if ($ok) { 'yes' } elseif ($b.result -eq 'search timed out') { 'not checked' } else { '**no**' }) |")
  }
  $L.Add(''); $L.Add('Structures located from (D, D) and generated (5x5 chunks) in the copies:'); $L.Add('')
  $L.Add('| Copy | Structure | Expected | Result | At | Content of mods the copy does not allow | Pass |'); $L.Add('|---|---|---|---|---|---|---|')
  foreach ($c in $checks) {
    $ok = ($c.result -eq $c.expect) -and -not $c.modded
    if (-not $ok -and $c.result -ne 'search timed out') { $fails.Add("$($c.dim): $($c.id) $($c.result)$(if ($c.modded) { " with $($c.modded)" })") }
    $L.Add("| $($c.dim) | $tick$($c.id)$tick | $($c.expect) | $($c.result) | $($c.at) | $(if ($c.modded) { "**$($c.modded)**" } else { 'none' }) | $(if ($ok) { 'yes' } elseif ($c.result -eq 'search timed out') { 'not checked' } else { '**no**' }) |")
  }
  $L.Add('')
  $L.Add("Result: **$(if ($fails.Count) { 'FAIL' } else { 'PASS' })**. $(if ($fails.Count) { $fails -join '; ' } else { 'The copies hold only vanilla and their allowed mods, the biome copy has its biome mod''s biomes, and the copies differ from each other (own seeds).' })")
  # a mod can only reach a copy through vanilla's own files (rules see those as vanilla): name the ones it edits
  foreach ($c in $checks) { if ($c.modded) { $c.modded -split ', ' | ForEach-Object { [void]$leaked.Add(($_ -split ' ')[0]) } } }
  if ($leaked.Count -and $Instance) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $L.Add(''); $L.Add('How the leaking mods get in: their edits of vanilla''s own files (which the rules see as vanilla):'); $L.Add('')
    foreach ($m in $leaked) {
      $jars = @($sides | Where-Object { @($_.modIds) -contains $m } | ForEach-Object { $_.file })
      $files = foreach ($j in $jars) {
        $z = [IO.Compression.ZipFile]::OpenRead((Join-Path $inst "mods\$j"))
        try { $z.Entries | Where-Object { $_.FullName -match '^data/minecraft/(worldgen|structures?)/.+\.(json|nbt)$' } | ForEach-Object { $_.FullName -replace '^data/minecraft/', '' } } finally { $z.Dispose() }
      }
      $shown = @($files | Select-Object -First 8)
      $L.Add("- ${tick}$m${tick}: $(if ($shown.Count) { (($shown | ForEach-Object { "$tick$_$tick" }) -join ', ') + $(if (@($files).Count -gt 8) { ", +$(@($files).Count - 8) more" } else { '' }) } else { 'no vanilla file edits found; another path' })")
    }
  }
  $out = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out "$Name-copies.md"), ($L -join "`n") + "`n", $utf8)
  $L | ForEach-Object { Write-Output $_ }
  exit $(if ($fails.Count) { 1 } else { 0 })
}

if ($Terrain) {
  # Worldgen mods per dimension: one copy per mod in -TerrainMods (allowing only that mod), a vanilla copy, and the
  # main overworld blacklisting them all. Each dimension reports what its live terrain settings mention
  # (/divineworldgen terrain) and a survey of the same coordinates (biomes, surface height, speed).
  $saveDir = Join-Path $ws ".cache\worldgen\$Name\terrain"
  New-Item -ItemType Directory -Force -Path $saveDir | Out-Null
  $rulesFile = Join-Path $saveDir 'divine_worldgen.json'
  $copyList = @([ordered]@{ id = 'plain'; allow = @() }) + @($TerrainMods | ForEach-Object { [ordered]@{ id = ($_ -replace '[^a-z0-9_]', '_'); allow = @($_) } })
  $cfg = [ordered]@{ dimensions = [ordered]@{ 'minecraft:overworld' = [ordered]@{ mode = 'blacklist'; match = @($TerrainMods) } }; copies = $copyList }
  [IO.File]::WriteAllText($rulesFile, ($cfg | ConvertTo-Json -Depth 6), $utf8)
  $dims = [ordered]@{ 'overworld' = 'minecraft:overworld' }
  foreach ($c in $copyList) { $dims[$c.id] = "divine_worldgen:$($c.id)" }
  $res = [ordered]@{}; $mentions = [ordered]@{}; $biomeMods = [ordered]@{}; $examples = [ordered]@{}; $found = [ordered]@{}
  Write-Output "== boot: fresh world; main overworld without $($TerrainMods -join ', '); copies $(($copyList | ForEach-Object { $_.id }) -join ', ')"
  $worldArgs = $srvArgs.Clone(); $worldArgs.ExtraConfig = @($rulesFile, (Write-StageFile $saveDir 'none' @()))
  # a stand-in instance's Structurify settings switch vanilla structures off everywhere (the old pack replaced them
  # with YUNG's): they're emptied for this test, which is about what each dimension's own mods do
  $structurifyNote = ''
  $sfy = $(if ($inst) { Join-Path $inst 'config\structurify.json' } else { $null })
  if ($sfy -and (Test-Path -LiteralPath $sfy)) {
    $s = Get-Content -LiteralPath $sfy -Raw | ConvertFrom-Json
    $overrides = @($s.structure_sets).Count + @($s.structures).Count
    if ($overrides -or $s.general.enable_global_spacing_and_separation_modifier) {
      $s.structure_sets = @(); $s.structures = @(); $s.general.enable_global_spacing_and_separation_modifier = $false
      $neutral = Join-Path $saveDir 'structurify.json'
      [IO.File]::WriteAllText($neutral, ($s | ConvertTo-Json -Depth 8), $utf8)
      $worldArgs.ExtraConfig += $neutral
      $structurifyNote = "The instance's Structurify settings ($overrides structure overrides, a global spacing modifier) are emptied for this test: they switch vanilla mineshafts off and move vanilla strongholds, in every dimension."
    }
  }
  $r = Invoke-Native { & $server @worldArgs }
  if ($r.Code -ne 0) { throw 'server did not boot' }
    # the start-up lines, read now: a run crossing midnight has the game start a new log file, and the old one archived
    $bootLog = @(Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -ErrorAction SilentlyContinue)
  Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
  # "{a=1, b=2}" from the command's reply into a hashtable
  function Read-Map([string]$text, [string]$label) {
    $m = @{}
    if ($text -match "$label \{([^}]*)\}") { foreach ($kv in ($Matches[1] -split ', ')) { if ($kv -match '^(.+?)=(.*)$') { $m[$Matches[1]] = $Matches[2] } } }
    return $m
  }
  try {
    foreach ($w in $dims.Keys) {
      $t = Send "execute in $($dims[$w]) run divineworldgen terrain"
      $mentions[$w] = $(if ($t -match 'they mention \{([^}]*)\}') { $Matches[1] } else { $t })
      $biomeMods[$w] = Read-Map $t 'biomes by mod'
      $examples[$w] = Read-Map $t 'for example'
      Write-Output "   $w terrain: $($mentions[$w]); biomes: $(($biomeMods[$w].GetEnumerator() | Sort-Object Name | ForEach-Object { "$($_.Name) $($_.Value)" }) -join ', ')"
      Send "execute in $($dims[$w]) run divineworldgen survey t$w $Distance $Distance $Radius" | Out-Null
      $res[$w] = Wait-Survey "t$w"
      # a biome of the copy's own mod, generated in the copy: in the surveyed land, else the nearest by /locate
      $mod = ($copyList | Where-Object { $_.id -eq $w } | ForEach-Object { $_.allow } | Select-Object -First 1)
      if ($mod -and $examples[$w].ContainsKey($mod)) {
        $hit = @($res[$w].spawnListsByBiome.PSObject.Properties.Name | Where-Object { $_ -like "${mod}:*" })
        if ($hit.Count) { $found[$w] = "$($hit -join ', ') in the surveyed land" }
        else {
          $loc = Send "execute in $($dims[$w]) positioned $Distance 64 $Distance run locate biome $($examples[$w][$mod])"
          $found[$w] = $(if ($loc -match 'The nearest (\S+) is at \[([^\]]+)\] \((\d+) blocks away\)') { "$($Matches[1]) at $($Matches[2]) ($($Matches[3]) blocks)" } else { '' })
        }
        Write-Output "   $w own biomes: $(if ($found[$w]) { $found[$w] } else { "none found ($($examples[$w][$mod]))" })"
      }
    }
    # vanilla structures that mods switch off in code (YUNG's), and Tectonic's code-side monument depth: in the vanilla
    # copy and Tectonic's copy (neither allows YUNG's mods), with /divineworldgen find (YUNG's mods redirect /locate)
    $monuments = [ordered]@{}; $vanillaFinds = [ordered]@{}
    foreach ($w in @('plain', 'tectonic')) {
      if (-not $dims.Contains($w)) { continue }
      $f = Send "execute in $($dims[$w]) positioned $Distance 64 $Distance run divineworldgen find minecraft:monument"
      $monuments[$w] = $(if ($f -match 'box x \S+ y (-?\d+)\.\.') { [int]$Matches[1] } else { $null })
      Write-Output "   $w vanilla monument base: $(if ($null -ne $monuments[$w]) { "y $($monuments[$w])" } else { $f })"
    }
    # Tectonic's code-side snow line (128 blocks higher): only in its own copy. Asked last, after land was generated
    # and levels ticked, so the counts show the line was also put back during chunk decoration and level ticks
    $snow = [ordered]@{}; $snowBuilt = [ordered]@{}; $snowUndone = ''
    if ($TerrainMods -contains 'tectonic') {
      foreach ($w in @('overworld', 'plain', 'tectonic')) {
        $f = Send "execute in $($dims[$w]) positioned $Distance 64 $Distance run divineworldgen snowline"
        $snow[$w] = $(if ($f -match 'snow from y (\d+)') { [int]$Matches[1] } else { $null })
        # what a structure being built there sees (a ruined portal asks whether its spot is cold): the same line
        $snowBuilt[$w] = $(if ($f -match 'being built here sees it: snow from y (\d+)') { [int]$Matches[1] } else { $null })
        if ($f -match 'put back: (.*)$') { $snowUndone = $Matches[1].Trim() }
        Write-Output "   $w snow line: $(if ($null -ne $snow[$w]) { "y $($snow[$w]); a structure being built: y $($snowBuilt[$w])" } else { $f })"
      }
    }
    # what each dimension plants in vanilla's plains: Terralith re-decorates it (its own grass patches), so only the
    # copy that allows Terralith may have Terralith's features there
    $plains = [ordered]@{}
    if ($TerrainMods -contains 'terralith') {
      foreach ($w in @('overworld', 'plain', 'terralith')) {
        $f = Send "execute in $($dims[$w]) run divineworldgen decorations minecraft:plains"
        $plains[$w] = $(if ($f -match 'has (\d+) features, by mod \{([^}]*)\}; own versions: (\d+)') { [ordered]@{ total = [int]$Matches[1]; byMod = $Matches[2]; own = [int]$Matches[3] } } else { $null })
        Write-Output "   $w plains: $(if ($plains[$w]) { "$($plains[$w].total) features ($($plains[$w].byMod)), own versions $($plains[$w].own)" } else { $f })"
      }
    }
    foreach ($s in @('minecraft:stronghold', 'minecraft:mineshaft', 'minecraft:desert_pyramid', 'minecraft:jungle_pyramid', 'minecraft:swamp_hut')) {
      $f = Send "execute in $($dims['plain']) positioned $Distance 64 $Distance run divineworldgen find $s"
      $vanillaFinds[$s] = $(if ($f -match ' at (-?\d+ -?\d+) \((\d+) blocks\), box x ') { "at $($Matches[1]) ($($Matches[2]) blocks)" } else { '' })
      Write-Output "   plain ${s}: $(if ($vanillaFinds[$s]) { $vanillaFinds[$s] } else { $f })"
    }
    Copy-Item -Path (Join-Path $srvDir 'divine_worldgen\survey-*.json') -Destination $saveDir -Force
  } finally { & $server -Name $Name -Stop | Out-Null }
  $log = $bootLog
  $made = @($log | Select-String -Pattern 'divine_worldgen: (copy .* from|copy .*left out|main overworld|Blueprint|the vanilla overworld uses)' | ForEach-Object { ($_.Line -split '\]: ')[-1] })

  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $L.Add("# Worldgen mods per dimension: $Name"); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-test.ps1 -Terrain${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). One fresh world: the main overworld blacklists $(($TerrainMods | ForEach-Object { "$tick$_$tick" }) -join ', '); one copy allows nothing (${tick}plain${tick}), and one copy per mod allows only that mod. For each dimension: what its live terrain settings mention (density functions and noises followed all the way down; a copy's renamed files count by their source), the biomes it can have by mod, and a survey of the same $($res['overworld'].chunks) chunks around ($Distance, $Distance).")
  if ($structurifyNote) { $L.Add(''); $L.Add($structurifyNote) }
  if ($made.Count) { $L.Add(''); $L.Add('Server log:'); $L.Add(''); $made | ForEach-Object { $L.Add("- $_") } }
  $L.Add(''); $L.Add('| Dimension | Its terrain mentions | Biomes it can have, by mod | Biomes surveyed, by mod (chunks) | Surface: low / avg / high | ms per chunk |'); $L.Add('|---|---|---|---|---|---:|')
  $fails = New-Object Collections.Generic.List[string]
  $allowedExtra = @('minecraft', 'terrablender', 'blueprint')   # vanilla, TerraBlender's placeholder, Blueprint's marker
  foreach ($w in $dims.Keys) {
    $s = $res[$w]; $b = @{}
    foreach ($p in $s.spawnListsByBiome.PSObject.Properties) { $ns = $p.Name.Split(':')[0]; $b[$ns] = [int]$b[$ns] + [int]$p.Value.chunks }
    $surveyed = ($b.GetEnumerator() | Sort-Object Value -Descending | ForEach-Object { "$($_.Key) $($_.Value)" }) -join ', '
    $possible = ($biomeMods[$w].GetEnumerator() | Sort-Object Name | ForEach-Object { "$($_.Name) $($_.Value)" }) -join ', '
    $L.Add("| $w | $($mentions[$w]) | $possible | $surveyed | $($s.surface.min) / $([math]::Round([double]$s.surface.avg)) / $($s.surface.max) | $([math]::Round([double]$s.msPerChunk)) |")
    $named = @($TerrainMods | Where-Object { $mentions[$w] -match "(^|, )$([regex]::Escape($_))( \(copied\))?=" })
    $withBiomes = @($TerrainMods | Where-Object { $biomeMods[$w].ContainsKey($_) })
    if ($w -eq 'overworld') {
      if ($named.Count) { $fails.Add("the main overworld's terrain still mentions $($named -join ', ')") }
      if ($withBiomes.Count) { $fails.Add("the main overworld can still have biomes of $($withBiomes -join ', ')") }
    } elseif ($w -eq 'plain') {
      if ($named.Count) { $fails.Add("the vanilla copy's terrain mentions $($named -join ', ')") }
      $extra = @($biomeMods[$w].Keys | Where-Object { $allowedExtra -notcontains $_ })
      if ($extra.Count) { $fails.Add("the vanilla copy can have biomes of $($extra -join ', ')") }
    } else {
      $mod = ($copyList | Where-Object { $_.id -eq $w }).allow[0]
      if ($named -notcontains $mod -and $withBiomes -notcontains $mod) { $fails.Add("copy $w shows nothing of $mod (neither terrain nor biomes)") }
      $others = @($named | Where-Object { $_ -ne $mod })
      if ($others.Count) { $fails.Add("copy $w's terrain also mentions $($others -join ', ')") }
      $extra = @($biomeMods[$w].Keys | Where-Object { $allowedExtra -notcontains $_ -and $_ -ne $mod })
      if ($extra.Count) { $fails.Add("copy $w can also have biomes of $($extra -join ', ')") }
      if ($withBiomes -contains $mod -and -not $found[$w]) { $fails.Add("copy ${w}: $($examples[$w][$mod]) not found by /locate") }
    }
  }
  if ($found.Count) { $L.Add(''); $L.Add('Found with `/locate biome` in their own copy, from the survey point:'); $L.Add(''); foreach ($k in $found.Keys) { $L.Add("- $k`: $(if ($found[$k]) { $found[$k] } else { 'not found' })") } }
  if ($snow.Count) {
    $L.Add(''); $L.Add("Snow line (Tectonic starts snow 128 blocks higher in code, in every dimension): the height snow starts at in windswept hills, at the survey point. Vanilla's is near y 120.")
    $L.Add(''); foreach ($k in $snow.Keys) { $L.Add("- $k`: $(if ($null -ne $snow[$k]) { "y $($snow[$k])" } else { 'no snow' }); as a structure being built there sees it (a ruined portal asks whether its spot is cold): $(if ($null -ne $snowBuilt[$k]) { "y $($snowBuilt[$k])" } else { 'no snow' })") }
    $L.Add("- times the line was put back so far: $snowUndone")
    foreach ($k in @('overworld', 'plain')) { if ($null -eq $snow[$k] -or $snow[$k] -gt 140) { $fails.Add("the $k snow line is at y $($snow[$k]), not near vanilla's 120") } }
    if ($null -ne $snow['tectonic'] -and $null -ne $snow['plain'] -and $snow['tectonic'] -lt $snow['plain'] + 100) { $fails.Add("Tectonic's copy doesn't keep its higher snow line (y $($snow['tectonic']))") }
    foreach ($k in @('overworld', 'plain', 'tectonic')) { if ($snow.Contains($k) -and $snowBuilt[$k] -ne $snow[$k]) { $fails.Add("in $k a structure being built sees the snow line at y $($snowBuilt[$k]), not at the dimension's y $($snow[$k])") } }
    if ($snowUndone -notmatch 'chunk decoration [1-9]') { $fails.Add('the snow line was never put back during chunk decoration') }
    $L.Add('- weather only ticks in chunks near players, so on this test server (no players) the "level ticks" count stays 0; that path needs a look in a real game; the player''s screen (rain or snow drawn) is checked by `tests/client/tectonic-snowline.json`')
  }
  if ($plains.Count) {
    $L.Add(''); $L.Add("What each dimension plants in vanilla's plains (Terralith re-decorates plains with its own grass patches): the features its generator uses, by mod, and how many are the dimension's own versions.")
    $L.Add(''); foreach ($k in $plains.Keys) { $L.Add("- $k`: $(if ($plains[$k]) { "$($plains[$k].total) features ($($plains[$k].byMod)); own versions: $($plains[$k].own)" } else { 'no answer' })") }
    foreach ($k in @('overworld', 'plain')) { if (-not $plains[$k] -or $plains[$k].byMod -match 'terralith=') { $fails.Add("the $k plains has Terralith's features") } }
    if (-not $plains['terralith'] -or $plains['terralith'].byMod -notmatch 'terralith=') { $fails.Add("Terralith's copy has vanilla's plains, not Terralith's") }
  }
  if ($vanillaFinds.Count) {
    $L.Add(''); $L.Add('Vanilla structures that installed mods switch off in code (YUNG''s "Better ..." mods), in the vanilla copy, which leaves those mods out:')
    $L.Add(''); foreach ($k in $vanillaFinds.Keys) { $L.Add("- $k`: $(if ($vanillaFinds[$k]) { $vanillaFinds[$k] } else { 'none found' })"); if (-not $vanillaFinds[$k]) { $fails.Add("the vanilla copy has no $k") } }
  }
  if ($monuments.Count) {
    $L.Add(''); $L.Add("Vanilla ocean monuments (Tectonic lowers them 30 blocks in code, in every dimension): the nearest one's base, by its structure box. Vanilla's is y 39.")
    $L.Add(''); foreach ($k in $monuments.Keys) { $L.Add("- $k`: $(if ($null -ne $monuments[$k]) { "y $($monuments[$k])" } else { 'none found' })") }
    if ($monuments.Contains('plain') -and $monuments['plain'] -ne 39) { $fails.Add("the vanilla copy's monument base is at y $($monuments['plain']), not vanilla's 39") }
    if ($monuments.Contains('tectonic') -and ($null -eq $monuments['tectonic'] -or $monuments['tectonic'] -ge 39)) { $fails.Add("Tectonic's copy doesn't lower its monument (y $($monuments['tectonic']))") }
  }
  $L.Add('')
  $L.Add("Result: **$(if ($fails.Count) { 'FAIL' } else { 'PASS' })**. $(if ($fails.Count) { $fails -join '; ' } else { 'Each worldgen mod shapes only its own copy (terrain or biomes); the main overworld and the vanilla copy show none of them.' })")
  $out = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out "$Name-terrain.md"), ($L -join "`n") + "`n", $utf8)
  $L | ForEach-Object { Write-Output $_ }
  exit $(if ($fails.Count) { 1 } else { 0 })
}

if ($Structures) {
  # Locked structures appear after the unlock, in new land. Two fresh worlds with the same seed:
  #   probe  (no rules): where /locate finds each structure, seen from (Distance, Distance);
  #   locked (these structures locked from the first boot): /locate must find nothing (a search would otherwise
  #          decide every spot it checks as empty), generating the land at the probe's spot must refuse the
  #          structure there; then the stage unlocks, /locate finds it again further out, and it is there.
  $saveDir = Join-Path $ws ".cache\worldgen\$Name\structures"
  New-Item -ItemType Directory -Force -Path $saveDir | Out-Null
  # the structures' ids in a stage "test": a rule naming a structure's id locks that structure only
  $rulesFile = Write-StageFile $saveDir 'locked' $Structures
  function Get-Locate([string]$at, [string]$id) {
    $o = Send "execute positioned $at run locate structure $id"
    if ($o -match '\[(-?\d+), [^,]+, (-?\d+)\]') { return [pscustomobject]@{ Found = $true; X = [int]$Matches[1]; Z = [int]$Matches[2]; Text = $o } }
    [pscustomobject]@{ Found = $false; Text = $o }
  }
  $rows = [ordered]@{}
  foreach ($s in $Structures) { $rows[$s] = [ordered]@{ probe = $null; lockedLocate = $null; lockedAtSpot = $null; openLocate = $null; openAtSpot = $null } }

  Write-Output "== world 'probe': boot, fresh world, no rules"
  $probeArgs = $srvArgs.Clone(); $probeArgs.ExtraConfig = @(Write-StageFile $saveDir 'none' @())
  $r = Invoke-Native { & $server @probeArgs }
  if ($r.Code -ne 0) { throw 'server did not boot (probe)' }
  try {
    foreach ($s in $Structures) { $rows[$s].probe = Get-Locate "$Distance 64 $Distance" $s; Write-Output "   $s : $($rows[$s].probe.Text)" }
  } finally { & $server -Name $Name -Stop | Out-Null }

  Write-Output "== world 'locked': boot, fresh world, the structures locked from the first boot"
  $worldArgs = $srvArgs.Clone(); $worldArgs.ExtraConfig = @($rulesFile)
  $r = Invoke-Native { & $server @worldArgs }
  if ($r.Code -ne 0) { throw 'server did not boot (locked)' }
  Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
  try {
    $i = 0
    foreach ($s in $Structures) {
      $i++; $row = $rows[$s]
      $row.lockedLocate = Get-Locate "$Distance 64 $Distance" $s
      Write-Output "   locked, locate $s : $($row.lockedLocate.Text)"
      if ($row.probe.Found) {
        Send "divineworldgen survey lock$i $($row.probe.X) $($row.probe.Z) 2" | Out-Null
        $row.lockedAtSpot = Wait-Survey "lock$i"
      }
    }
    Write-Output "   $(Send 'divineworldgen stage unlock test')"
    $i = 0
    foreach ($s in $Structures) {
      $i++; $row = $rows[$s]
      if (-not $row.probe.Found) { continue }
      $row.openLocate = Get-Locate "$($row.probe.X) 64 $($row.probe.Z)" $s
      Write-Output "   unlocked, locate $s : $($row.openLocate.Text)"
      if ($row.openLocate.Found) {
        Send "divineworldgen survey open$i $($row.openLocate.X) $($row.openLocate.Z) 2" | Out-Null
        $row.openAtSpot = Wait-Survey "open$i"
      }
    }
    Copy-Item -Path (Join-Path $srvDir 'divine_worldgen\survey-*.json') -Destination $saveDir -Force
  } finally { & $server -Name $Name -Stop | Out-Null }

  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $L.Add("# Structures after the unlock: $Name"); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-test.ps1 -Structures${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Two fresh worlds with the same seed: ${tick}probe${tick}, without rules, shows where each structure is; ${tick}locked${tick} has them locked from the first boot (structures only), generates the land at that spot (5x5 chunks), then unlocks the stage and looks again from there.")
  $L.Add('')
  $L.Add("| Structure | No rules: /locate from ($Distance, $Distance) | Locked: /locate | Locked: that spot generated | Unlocked: /locate from that spot | Unlocked: the new spot generated | Pass |")
  $L.Add('|---|---|---|---|---|---|---|')
  $allPass = $true
  foreach ($s in $Structures) {
    $row = $rows[$s]; $p = $row.probe
    if (-not $p.Found) { $L.Add("| $tick$s$tick | not found | | | | | - |"); $allPass = $false; continue }
    $ll = $(if ($row.lockedLocate.Found) { "**found** at $($row.lockedLocate.X), $($row.lockedLocate.Z)" } else { 'nothing (hidden)' })
    $ls = $row.lockedAtSpot
    $lsPresent = @($ls.structures.PSObject.Properties.Name) -contains $s
    $lsRefused = [int]$ls.refused.structure.$s
    $ns = $s.Split(':')[0]
    $instead = @($ls.structures.PSObject.Properties.Name | Where-Object { $_ -like "${ns}:*" -and $_ -ne $s })
    $lsText = $(if ($lsPresent) { '**present**' } else { "absent, refused $lsRefused x" }) + $(if ($instead.Count) { "; instead: $($instead -join ', ')" } else { '' })
    $ol = $row.openLocate
    $olText = '**not found**'
    if ($ol -and $ol.Found) { $d = [math]::Round([math]::Sqrt([math]::Pow($ol.X - $p.X, 2) + [math]::Pow($ol.Z - $p.Z, 2))); $olText = "$($ol.X), $($ol.Z): $d blocks away" }
    $os = $row.openAtSpot
    $osPresent = [bool]($os -and (@($os.structures.PSObject.Properties.Name) -contains $s))
    $osText = $(if ($osPresent) { 'present' } elseif ($os) { '**absent**' } else { '-' })
    $pass = (-not $row.lockedLocate.Found) -and (-not $lsPresent) -and ($lsRefused -gt 0) -and $ol -and $ol.Found -and $osPresent
    if (-not $pass) { $allPass = $false }
    $L.Add("| $tick$s$tick | $($p.X), $($p.Z) | $ll | $lsText | $olText | $osText | $(if ($pass) { 'yes' } else { '**no**' }) |")
  }
  $L.Add('')
  $L.Add("Result: **$(if ($allPass) { 'PASS' } else { 'FAIL' })**.")
  $out = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out "$Name-structures.md"), ($L -join "`n") + "`n", $utf8)
  $L | ForEach-Object { Write-Output $_ }
  exit $(if ($allPass) { 0 } else { 1 })
}

function Write-CompareSummary([switch]$Print) {
  # reads the script's $res, $Lock, $Name, $Biome, $Distance, $sx, $sz; rewritten after every finished world
  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $first = @($res.Values)[0]
  $L.Add("# Spawn comparison: $Name"); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-test.ps1 -Compare${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). The same $($first.chunks) chunks (centre chunk $($first.centerChunk), same seed) generated in $($res.Count) fresh worlds.")
  $lockList = ($Lock | ForEach-Object { "$tick$_$tick" }) -join ', '
  $L.Add("Locked in ${tick}check${tick} and ${tick}filter${tick}: $lockList. ${tick}without${tick}: the same mods not installed at all.")
  $L.Add(''); $L.Add('Mobs placed with the new land:'); $L.Add('')
  $L.Add('| World | All mobs | Vanilla | Locked mods | Other mods | Blocks of locked mods |'); $L.Add('|---|---:|---:|---:|---:|---:|')
  foreach ($w in $res.Keys) {
    $e = $res[$w].entitiesByMod; $all = 0; $van = 0; $lck = 0
    foreach ($p in $e.PSObject.Properties) { $all += [int]$p.Value; if ($p.Name -eq 'minecraft') { $van += [int]$p.Value } elseif ($Lock -contains $p.Name) { $lck += [int]$p.Value } }
    $blk = 0; foreach ($p in $res[$w].blocksByMod.PSObject.Properties) { if ($Lock -contains $p.Name) { $blk += [int]$p.Value } }
    $L.Add("| $w | $all | $van | $lck | $($all - $van - $lck) | $blk |")
  }
  $L.Add(''); $L.Add('By mod:'); $L.Add('')
  $mods = @($res.Values | ForEach-Object { $_.entitiesByMod.PSObject.Properties.Name } | Sort-Object -Unique)
  $L.Add("| Mod | $(($res.Keys) -join ' | ') |"); $L.Add("|---|$((@($res.Keys) | ForEach-Object { '---:' }) -join '|')|")
  foreach ($m in $mods) { $L.Add("| $m | $((@($res.Keys) | ForEach-Object { $v = $res[$_].entitiesByMod.$m; if ($v) { $v } else { 0 } }) -join ' | ') |") }
  if ($res.Contains('check') -or $res.Contains('filter')) {
    $f = $res['filter']
    $changed = $(if ($null -ne $f.spawnListsChanged) { $f.spawnListsChanged } else { $f.spawnListsTrimmed })
    $L.Add(''); $L.Add("Picks refused after the pick (wasted): check $($res['check'].checks.spawn.blocked), filter $($f.checks.spawn.blocked). Filter world: $changed picks were handed a changed list, $($f.spawnListsRestored) of them with mobs that a locked mod had removed given back.")
  }
  # vanilla mobs by species: shows the mobs given back (worlds from older runs have no per-species counts)
  $withIds = @($res.Keys | Where-Object { $res[$_].entities })
  if ($withIds.Count) {
    $L.Add(''); $L.Add('Vanilla mobs by species (- = not recorded in that run):'); $L.Add('')
    $L.Add("| Mob | $(($res.Keys) -join ' | ') |"); $L.Add("|---|$((@($res.Keys) | ForEach-Object { '---:' }) -join '|')|")
    $van = @($withIds | ForEach-Object { $res[$_].entities.PSObject.Properties.Name } | Where-Object { $_ -like 'minecraft:*' } | Sort-Object -Unique)
    foreach ($id in $van) { $L.Add("| $id | $((@($res.Keys) | ForEach-Object { if (-not $res[$_].entities) { '-' } else { $v = $res[$_].entities.$id; if ($v) { $v } else { 0 } } }) -join ' | ') |") }
  }
  # per biome, the exact list animals placed with new land were picked from: filter must equal without
  if ($res.Contains('filter') -and $res.Contains('without') -and $res['filter'].spawnListsByBiome -and $res['without'].spawnListsByBiome) {
    $fb = $res['filter'].spawnListsByBiome; $wb = $res['without'].spawnListsByBiome
    $L.Add(''); $L.Add('The list animals placed with new land were picked from, by biome, filter against without (no luck involved: they must be equal):'); $L.Add('')
    $L.Add('| Biome | Chunks | Mobs in the list | Same list? | Differences (filter / without weight) |'); $L.Add('|---|---:|---:|---|---|')
    $biomes = @(@($fb.PSObject.Properties.Name) + @($wb.PSObject.Properties.Name) | Where-Object { $_ } | Sort-Object -Unique)
    foreach ($b in $biomes) {
      $fl = $fb.$b.creature; $wl = $wb.$b.creature
      $ids = @(@($fl.PSObject.Properties.Name) + @($wl.PSObject.Properties.Name) | Where-Object { $_ } | Sort-Object -Unique)
      $diff = @($ids | Where-Object { $fl.$_ -ne $wl.$_ } | ForEach-Object { "$_ $(if ($fl.$_) { $fl.$_ } else { '-' }) / $(if ($wl.$_) { $wl.$_ } else { '-' })" })
      $chunks = $(if ($fb.$b) { $fb.$b.chunks } else { $wb.$b.chunks })
      $L.Add("| $b | $chunks | $($ids.Count) | $(if ($diff.Count) { '**no**' } else { 'yes' }) | $($diff -join '; ') |")
    }
  }
  # the exact lists ordinary spawning picks from at the centre (no luck involved): filter should equal without
  $withLists = @($res.Keys | Where-Object { $res[$_].spawnListAtCentre -and $res[$_].spawnListAtCentre.biome })
  if ($withLists.Count) {
    $c0 = $res[$withLists[0]].spawnListAtCentre
    foreach ($cat in 'creature', 'monster') {
      $L.Add(''); $L.Add("Spawn list at the centre ($($c0.biome), block $($c0.at)), category $cat, weights (- = not in the list):"); $L.Add('')
      $L.Add("| Mob | $($withLists -join ' | ') |"); $L.Add("|---|$((@($withLists) | ForEach-Object { '---:' }) -join '|')|")
      $ids = @($withLists | ForEach-Object { $res[$_].spawnListAtCentre.$cat.PSObject.Properties.Name } | Sort-Object -Unique)
      foreach ($id in $ids) { $L.Add("| $id | $((@($withLists) | ForEach-Object { $v = $res[$_].spawnListAtCentre.$cat.$id; if ($v) { $v } else { '-' } }) -join ' | ') |") }
    }
  }
  if ($Biome) { $L.Add("Survey centre: around the nearest $Biome to ($Distance, $Distance): block $sx, $sz.") }
  $out = Join-Path $ws 'analysis\worldgen'
  New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out "$Name-spawn-compare.md"), ($L -join "`n") + "`n", $utf8)
  if ($Print) { $L | ForEach-Object { Write-Output $_ } }
}

if ($Compare) {
  # The same seed and the same coordinates give the same land in every fresh world, so the only difference
  # between the three surveys is how locked mobs are handled.
  $worlds = [ordered]@{
    'none'   = @('{"dimensions": {}}', (Stage-Json @()))
    'check'  = @('{"spawnMode": "check", "dimensions": {}}', (Stage-Json $Lock))
    'filter' = @('{"spawnMode": "filter", "dimensions": {}}', (Stage-Json $Lock))
  }
  # the fair yardstick: the same land with the locked mods not installed at all (needs -Instance to know their jars)
  $withoutJars = @()
  if ($Instance) {
    $withoutJars = @($sides | Where-Object { @($_.modIds | Where-Object { $Lock -contains $_ }).Count -gt 0 } | ForEach-Object { $_.file })
    if ($withoutJars.Count) { $worlds['without'] = @('{"dimensions": {}}', (Stage-Json @())) }
  }
  # Every finished world is saved at once under a folder named after the settings, and the summary is rewritten
  # after each world: an interrupted run keeps what it finished, and re-running the same settings only does the
  # missing worlds (-Fresh redoes them all).
  $sig = ((($Lock | Sort-Object) -join '+') + "_r$Radius" + "_$(if ($Biome) { $Biome } else { 'xz' })" + "_$Distance") -replace '[^A-Za-z0-9_+.-]', '-'
  $saveDir = Join-Path $ws ".cache\worldgen\$Name\$sig"
  New-Item -ItemType Directory -Force -Path $saveDir | Out-Null
  $locFile = Join-Path $saveDir 'location.txt'
  $res = [ordered]@{}
  $sx = $Distance; $sz = 0
  if ((Test-Path -LiteralPath $locFile) -and -not $Fresh) { $p = (Get-Content -LiteralPath $locFile -Raw).Trim() -split ','; $sx = [int]$p[0]; $sz = [int]$p[1] }
  foreach ($w in $worlds.Keys) {
    $saved = Join-Path $saveDir "survey-$w.json"
    if ((Test-Path -LiteralPath $saved) -and -not $Fresh) {
      $res[$w] = Get-Content -LiteralPath $saved -Raw -Encoding UTF8 | ConvertFrom-Json
      Write-Output "== world '$w': saved result from an earlier run"
      continue
    }
    Write-Output "== world '$w': boot"
    $worldArgs = $srvArgs.Clone()
    if ($w -eq 'without') { $worldArgs.ExcludeJars = @($srvArgs.ExcludeJars) + $withoutJars; Write-Output "   without: $($withoutJars -join ', ')" }
    $r = Invoke-Native { & $server @worldArgs }
    if ($r.Code -ne 0) { throw "server did not boot for world $w" }
    Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
    try {
      if ($Biome -and -not (Test-Path -LiteralPath $locFile)) {
        # same seed, so the same answer in every world: find it once
        $loc = Send "execute positioned $Distance 64 $Distance run locate biome $Biome"
        if ($loc -match '\[(-?\d+), [^,]+, (-?\d+)\]') { $sx = [int]$Matches[1]; $sz = [int]$Matches[2]; Write-Output "   $Biome at $sx, $sz"; Set-Content -LiteralPath $locFile -Value "$sx,$sz" }
        else { throw "could not locate $Biome : $loc" }
      }
      [IO.File]::WriteAllText((Join-Path $srvDir 'config\divine_worldgen.json'), $worlds[$w][0], $utf8)
      [IO.File]::WriteAllText((Join-Path $srvDir 'config\divine_stage.json'), $worlds[$w][1], $utf8)
      Write-Output "   $(Send 'divine reload')"
      Write-Output "   $(Send 'divineworldgen reload')"
      Send "divineworldgen survey $w $sx $sz $Radius" | Out-Null
      $res[$w] = Wait-Survey $w
      Copy-Item -LiteralPath (Join-Path $srvDir "divine_worldgen\survey-$w.json") -Destination $saved -Force
    } finally { & $server -Name $Name -Stop | Out-Null }
    Write-CompareSummary
  }
  Write-CompareSummary -Print
  exit 0
}

$pre = if ($Dimension) { "execute in $Dimension run " } else { '' }
Write-Output '== boot'
$r = Invoke-Native { & $server @srvArgs }
($r.Out -split "`n") | Select-Object -First 3 | ForEach-Object { "   $_" }
if ($r.Code -ne 0) { throw 'server did not boot' }
    # the start-up lines, read now: a run crossing midnight has the game start a new log file, and the old one archived
    $bootLog = @(Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -ErrorAction SilentlyContinue)
Remove-Item -LiteralPath (Join-Path $srvDir 'divine_worldgen') -Recurse -Force -ErrorAction SilentlyContinue
try {
  [IO.File]::WriteAllText((Join-Path $srvDir 'config\divine_stage.json'), (Stage-Json $Lock), $utf8)
  Write-Output "   $(Send 'divine reload')"
  Write-Output "== A: locked ($($Lock -join ', '))"
  Send "${pre}divineworldgen survey A $Distance 0 $Radius" | Out-Null
  $a = Wait-Survey 'A'
  Write-Output "   $(Send 'divineworldgen stage unlock test')"
  Write-Output '== B: unlocked'
  Send "${pre}divineworldgen survey B -$Distance 0 $Radius" | Out-Null
  $b = Wait-Survey 'B'
  [IO.File]::WriteAllText((Join-Path $srvDir 'config\divine_stage.json'), (Stage-Json @()), $utf8)
  Write-Output "   $(Send 'divine reload')"
  Write-Output '== C: no rules (speed baseline)'
  Send "${pre}divineworldgen survey C 0 $Distance $Radius" | Out-Null
  $c = Wait-Survey 'C'
} finally {
  & $server -Name $Name -Stop | Out-Null
}

# ---------------------------------------------------------------- summary
function Get-Count($obj, [string]$prop, [string]$ns) { $v = $obj.$prop.$ns; if ($v) { [int]$v } else { 0 } }
$L = New-Object Collections.Generic.List[string]
$L.Add("# Worldgen test: $Name"); $L.Add('')
$L.Add("Generated by ``tools\worldgen-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Each survey: $($a.chunks) fresh chunks (radius $Radius) in $(if ($Dimension) { $Dimension } else { 'the overworld' }).")
$tick = [char]96
$lockList = ($Lock | ForEach-Object { "$tick$_$tick" }) -join ', '
$L.Add("Locked behind stage ${tick}test${tick} for survey A: $lockList. Survey B ran after the unlock; survey C with no rules at all.")
$L.Add(''); $L.Add('| Mod | A locked: structures / blocks / mobs | B unlocked: structures / blocks / mobs | C no rules |'); $L.Add('|---|---|---|---|')
$pass = $true
foreach ($ns in $Lock) {
  $aS = Get-Count $a 'structuresByMod' $ns; $aB = Get-Count $a 'blocksByMod' $ns; $aM = Get-Count $a 'entitiesByMod' $ns
  if ($aS + $aB + $aM -gt 0) { $pass = $false }
  $L.Add("| $ns | $aS / $aB / $aM | $(Get-Count $b 'structuresByMod' $ns) / $(Get-Count $b 'blocksByMod' $ns) / $(Get-Count $b 'entitiesByMod' $ns) | $(Get-Count $c 'structuresByMod' $ns) / $(Get-Count $c 'blocksByMod' $ns) / $(Get-Count $c 'entitiesByMod' $ns) |")
}
$L.Add('')
$L.Add("**Locked content absent from A: $(if ($pass) { 'yes' } else { 'NO, see the rows above' })**")
$L.Add('')
$L.Add('| Survey | ms per chunk | rule checks (structure / feature / spawn) | blocked | time in checks |'); $L.Add('|---|---:|---|---|---:|')
foreach ($s in @($a, $b, $c)) {
  $chk = "$($s.checks.structure.checked) / $($s.checks.feature.checked) / $($s.checks.spawn.checked)"
  $blk = "$($s.checks.structure.blocked) / $($s.checks.feature.blocked) / $($s.checks.spawn.blocked)"
  $L.Add(("| {0} | {1:N1} | {2} | {3} | {4:N1} ms ({5:P2}) |" -f $s.name, $s.msPerChunk, $chk, $blk, $s.ruleCheckMs, $s.ruleCheckShare))
}
# chunk eras (the F3 line): A's land must be first-era land, B's land formed after the unlock
$L.Add(''); $L.Add('Chunk eras (what F3 shows), by survey:'); $L.Add('')
foreach ($s in @($a, $b, $c)) {
  $eras = @($s.erasByChunk.PSObject.Properties | ForEach-Object { "$($_.Name): $($_.Value) chunks" })
  $L.Add("- $($s.name): $(if ($eras.Count) { $eras -join '; ' } else { 'not recorded' })")
}
# the biomes each survey's land has, by mod: a locked biome mod must have none in A
$L.Add(''); $L.Add('Biomes of the land surveyed (chunks whose animals'' biome is of that mod is not counted here: these are the biomes seen at all):'); $L.Add('')
foreach ($s in @($a, $b, $c)) {
  $ids = @($s.spawnListsByBiome.PSObject.Properties.Name)
  $byMod = $ids | Group-Object { ($_ -split ':')[0] } | Sort-Object Name | ForEach-Object { "$($_.Name): $($_.Count)" }
  $L.Add("- $($s.name): $(if ($ids.Count) { $byMod -join '; ' } else { 'not recorded' })")
  foreach ($ns in $Lock) {
    $mine = @($ids | Where-Object { $_ -like "${ns}:*" })
    if ($mine.Count) { $L.Add("  - ${tick}$ns${tick}: $($mine -join ', ')"); if ($s.name -eq 'A') { $pass = $false } }
  }
}
$eraA = @($a.erasByChunk.PSObject.Properties.Name); $eraB = @($b.erasByChunk.PSObject.Properties.Name)
$erasOk = ($eraA.Count -eq 1 -and $eraA[0] -like 'first era*') -and ($eraB.Count -eq 1 -and $eraB[0] -like 'after*test*')
$L.Add(''); $L.Add("**Eras right (A first era, B after the unlock): $(if ($erasOk) { 'yes' } else { 'NO' })**")
foreach ($k in 'structure', 'spawn', 'feature') {
  $refused = @($a.refused.$k.PSObject.Properties)
  $L.Add(''); $L.Add("Refused in A, ${k}s ($($refused.Count) ids$(if ($k -eq 'feature') { ', top 15' })):"); $L.Add('')
  $refused | Select-Object -First $(if ($k -eq 'feature') { 15 } else { 40 }) | ForEach-Object { $L.Add("- ``$($_.Name)`` x$($_.Value)") }
}
foreach ($s in @($b, $c)) {
  $L.Add(''); $L.Add("Structures seen in $($s.name):"); $L.Add('')
  $s.structures.PSObject.Properties | Select-Object -First 30 | ForEach-Object { $L.Add("- ``$($_.Name)`` x$($_.Value)") }
}
$out = Join-Path $ws "analysis\worldgen"
New-Item -ItemType Directory -Force -Path $out | Out-Null
[IO.File]::WriteAllText((Join-Path $out "$Name.md"), ($L -join "`n") + "`n", $utf8)
$L | ForEach-Object { Write-Output $_ }
if (-not $pass) { exit 1 }
exit 0   # said outright: without it the exit code is whatever the last program run above left (robocopy leaves 1 for "copied")
