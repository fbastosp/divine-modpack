<#
.SYNOPSIS
  Does divine_worldgen handle a worldgen mod without code written for it? (docs/archive/worldgen-compat-test-plan.md)

  Each mod is tested alone, with the mods it requires and divine_worldgen, on the fixed seed, in three fresh worlds:
    A  its own overworld: every block saved at several places, surveys (mobs, structures), spawn lists, spawn rules
    B  the overworld leaves the mod out, and a copy on the same seed allows it:
         the copy against A (blocks, biomes, structures, spawn lists, spawn rules)
         the overworld against a world without any mod (blocks, biomes, spawn lists), and nothing of the mod in it
    C  the mod locked behind a stage: nothing of it in new land; unlocked: it appears in land generated after
  Once, before the first mod: two worlds without mods (what "no mod" looks like, and how much it varies).
  Results: .cache\worldgen\<Name>\<mod>.json each, and the table analysis\worldgen\compat-matrix.md.

.EXAMPLE
  tools\worldgen-compat.ps1 -Instance '..\Eyes of Divine (Copy)' -Tier 1
  tools\worldgen-compat.ps1 -Instance '..\Eyes of Divine (Copy)' -Mods cataclysm,iceandfire -Redo
  tools\worldgen-compat.ps1 -Instance '..\Eyes of Divine (Copy)' -MatrixOnly
#>
param(
  [Parameter(Mandatory)] [string]$Instance,
  [string[]]$Mods = @(),
  [int[]]$Tier = @(),
  [string]$Name = 'compat',
  [int]$Settle = 30,        # seconds between generating land and reading it (mods that decorate after a chunk loads)
  [switch]$Redo,            # run mods again that already have a result
  [switch]$MatrixOnly
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path $PSScriptRoot -Parent
$server = Join-Path $PSScriptRoot 'server.ps1'
$utf8 = New-Object Text.UTF8Encoding($false)
$work = Join-Path $ws ".cache\worldgen\$Name"
$srvDir = Join-Path $ws ".cache\servers\$Name"
$modDir = Join-Path $work 'mods'
$cfgFile = Join-Path $work 'divine_worldgen.json'
$stageFile = Join-Path $work 'divine_stage.json'
$instMods = Join-Path (Resolve-Path -LiteralPath $Instance).Path 'mods'
New-Item -ItemType Directory -Force -Path $work | Out-Null

$Tiers = @{
  1 = @('born_in_chaos_v1', 'unearthed_journey', 'stalwart_dungeons', 'cataclysm', 'alexsmobs', 'prehistoricfauna', 'blue_skies', 'rediscovered', 'dungeons_plus', 'ba_bt', 'majruszsdifficulty')
  2 = @('iceandfire', 'dungeons_arise', 'dungeons_arise_seven_seas', 't_and_t', 'legendary_monsters', 'mowziesmobs', 'illagerinvasion', 'biomemakeover', 'species', 'crittersandcompanions', 'naturalist', 'creeperoverhaul', 'endermanoverhaul', 'unusualfishmod', 'dungeonnowloading', 'ribbits', 'conjurer_illager', 'ultris_mr', 'waystones', 'caverns_and_chasms', 'galosphere', 'quark')
  3 = @('terralith', 'tectonic', 'biomeswevegone', 'environmental', 'atmospheric', 'betterstrongholds', 'bettermineshafts', 'betteroceanmonuments', 'betterdeserttemples', 'betterjungletemples', 'betterwitchhuts', 'betterdungeons')
  4 = @('aether', 'ancient_aether', 'deep_aether', 'lost_aether_content', 'aether_villages', 'twilightforest', 'undergarden', 'incendium', 'nullscape', 'betterfortresses')
}
$Places = @('3000 3000', '-2000 1500', '5000 -4000', '-6000 -6000')   # every block compared here (49 chunks each)
$Surveys = @('3000 3000', '-2000 1500')                               # mobs and structures counted here (169 chunks each)
$LockPlace = '8000 8000'; $UnlockPlace = '-8000 8000'
$Categories = @('monster', 'creature', 'ambient', 'water_creature', 'water_ambient', 'underground_water_creature', 'axolotls')

# ---------------------------------------------------------------- the instance's mods and what they require
Add-Type -AssemblyName System.IO.Compression.FileSystem
function Read-ModsToml([string]$jar) {
  $z = [IO.Compression.ZipFile]::OpenRead($jar)
  try {
    $e = $z.GetEntry('META-INF/mods.toml')
    if (-not $e) { return $null }
    $r = New-Object IO.StreamReader($e.Open()); try { return $r.ReadToEnd() } finally { $r.Dispose() }
  } finally { $z.Dispose() }
}
$jarOf = @{}; $needs = @{}; $wants = @{}
foreach ($f in Get-ChildItem -LiteralPath $instMods -Filter *.jar) {
  $toml = $null; try { $toml = Read-ModsToml $f.FullName } catch { }
  if (-not $toml) { continue }
  $parts = $toml -split '\[\[dependencies\.'
  $ids = @([regex]::Matches($parts[0], '(?m)^\s*modId\s*=\s*"([^"]+)"') | ForEach-Object { $_.Groups[1].Value })
  $deps = @(); $opts = @()
  foreach ($p in $parts | Select-Object -Skip 1) {
    if ($p -match '(?m)^\s*modId\s*=\s*"([^"]+)"') { $dep = $Matches[1]; if ($p -match '(?m)^\s*mandatory\s*=\s*true' -and $dep -notin @('forge', 'minecraft')) { $deps += $dep } elseif ($dep -notin @('forge', 'minecraft', 'jei')) { $opts += $dep } }
  }
  foreach ($id in $ids) { $jarOf[$id] = $f.FullName; $needs[$id] = $deps; $wants[$id] = $opts }
}
# libraries a mod needs without saying so in its mods.toml (found by booting it alone)
$undeclared = @{ cataclysm = @('curios'); unusualfishmod = @('geckolib') }
foreach ($k in $undeclared.Keys) { if ($needs.ContainsKey($k)) { $needs[$k] = @($needs[$k]) + $undeclared[$k] } }
# $withOptional: also the mods it lists as optional that aren't themselves under test (some mods need a library they call optional)
function Get-Jars([string]$mod, [bool]$withOptional = $false) {
  $seen = New-Object Collections.Generic.HashSet[string]; $todo = New-Object Collections.Generic.Queue[string]; $todo.Enqueue($mod); $missing = @()
  if ($withOptional) { $tested = @($Tiers.Values | ForEach-Object { $_ }); foreach ($o in $wants[$mod]) { if ($jarOf.ContainsKey($o) -and $o -notin $tested) { $todo.Enqueue($o) } } }
  while ($todo.Count) {
    $m = $todo.Dequeue(); if (-not $seen.Add($m)) { continue }
    if (-not $jarOf.ContainsKey($m)) { if ($m -ne $mod) { $missing += $m }; continue }
    foreach ($d in $needs[$m]) { $todo.Enqueue($d) }
  }
  return [pscustomobject]@{ jars = @($seen | Where-Object { $jarOf.ContainsKey($_) } | ForEach-Object { $jarOf[$_] } | Sort-Object -Unique); missing = $missing }
}

# ---------------------------------------------------------------- the test server
function Send([string]$cmd) { return ((& $server -Name $Name -Rcon $cmd) -join ' ') }
function Stop-Srv { try { & $server -Name $Name -Stop | Out-Null } catch { } }
# $lock: mods put in a stage "test" of divine_stage.json (D-040: what belongs to each stage is divine_stage's); none = no rules
function Boot([string]$config, [string[]]$jars, [string[]]$lock = @()) {
  Remove-Item -LiteralPath $modDir -Recurse -Force -ErrorAction SilentlyContinue
  New-Item -ItemType Directory -Force -Path $modDir | Out-Null
  foreach ($j in $jars) { Copy-Item -LiteralPath $j -Destination $modDir }
  [IO.File]::WriteAllText($cfgFile, $config, $utf8)
  $stages = if ($lock) { ([ordered]@{ stages = @([ordered]@{ id = 'test'; content = @($lock) }) }) | ConvertTo-Json -Depth 5 } else { '{"stages": []}' }
  [IO.File]::WriteAllText($stageFile, $stages, $utf8)
  Remove-Item -Path (Join-Path $srvDir 'divine_worldgen\survey-*.json') -Force -ErrorAction SilentlyContinue
  $out = & $server -Name $Name -ModsFrom $modDir -ExtraMods $script:jar -ExtraConfig $cfgFile, $stageFile -KeepRunning 2>&1
  $ok = ($LASTEXITCODE -eq 0) -and (($out -join ' ') -match 'still running')
  $log = Join-Path $srvDir 'logs\latest.log'
  $errors = 0; $ours = @()
  if (Test-Path $log) {
    $lines = @(Select-String -LiteralPath $log -Pattern '/ERROR\]')
    $errors = $lines.Count
    $ours = @($lines | Where-Object { $_.Line -match 'divine[_.]worldgen' -and $_.Line -notmatch 'worlds_together' } | ForEach-Object { $_.Line.Substring(0, [Math]::Min(220, $_.Line.Length)) })
  }
  return [pscustomobject]@{ ok = $ok; errors = $errors; ours = $ours }
}
function Our-Errors { $log = Join-Path $srvDir 'logs\latest.log'; return @(Select-String -LiteralPath $log -Pattern '/ERROR\]' | Where-Object { $_.Line -match 'divine[_.]worldgen' -and $_.Line -notmatch 'worlds_together' }).Count }
function Settle-Land([string]$dim) {
  foreach ($p in $Places) { $x, $z = $p -split ' '; $null = Send "execute in $dim positioned $x 64 $z run divineworldgen blocks 3" }
  Start-Sleep -Seconds $Settle
}
function Snapshot([string]$dim, [string]$prefix) {
  $rows = @(); $i = 0
  foreach ($p in $Places) {
    $i++; $x, $z = $p -split ' '
    $r = Send "execute in $dim positioned $x 64 $z run divineworldgen snapshot $prefix$i 3"
    $found = @{}; if ($r -match "mods' blocks here \{([^}]*)\}") { foreach ($kv in ($Matches[1] -split ', ')) { if ($kv -match '^(.+)=(\d+)$') { $found[$Matches[1]] = [int]$Matches[2] } } }
    if ($r -match 'blocks (\d+), different (\d+); chunks \d+, with a difference \d+; columns (\d+), biome different (\d+); most common \(here / snapshot\): \[(.*?)\];') {
      $rows += [pscustomobject]@{ place = $p; blocks = [long]$Matches[1]; different = [long]$Matches[2]; columns = [int]$Matches[3]; biomes = [int]$Matches[4]; top = (($Matches[5] -split ', ' | Select-Object -First 4) -join ', '); mods = $found }
    } elseif ($r -match 'saved from .*?: (\d+) blocks') { $rows += [pscustomobject]@{ place = $p; blocks = [long]$Matches[1]; saved = $true; mods = $found } }
    else { $rows += [pscustomobject]@{ place = $p; error = $r.Substring(0, [Math]::Min(200, $r.Length)) } }
  }
  return $rows
}
function Survey([string]$dim, [string]$id, [string]$place) {
  $x, $z = $place -split ' '
  $f = Join-Path $srvDir "divine_worldgen\survey-$id.json"
  Remove-Item -LiteralPath $f -Force -ErrorAction SilentlyContinue
  $null = Send "execute in $dim run divineworldgen survey $id $x $z 6"
  $deadline = (Get-Date).AddMinutes(15)
  while (-not (Test-Path $f) -and (Get-Date) -lt $deadline) { Start-Sleep -Seconds 4 }
  if (-not (Test-Path $f)) { return $null }
  Start-Sleep -Seconds 1
  $s = Get-Content -LiteralPath $f -Raw | ConvertFrom-Json
  $toMap = { param($o) $m = [ordered]@{}; if ($o) { foreach ($p in $o.PSObject.Properties) { $m[$p.Name] = $p.Value } }; $m }
  return [pscustomobject]@{ place = $place; structures = (& $toMap $s.structures); mobs = (& $toMap $s.entitiesByMod); blocks = (& $toMap $s.blocksByMod); eras = (& $toMap $s.erasByChunk); msPerChunk = [math]::Round([double]$s.msPerChunk) }
}
function Spawn-Lists([string]$dim) {
  $m = [ordered]@{}
  foreach ($p in $Surveys) { $x, $z = $p -split ' '; foreach ($c in $Categories) { $r = Send "execute in $dim positioned $x 70 $z run divineworldgen spawns $c"; $m["$p $c"] = $(if ($r -match '\((.*)$') { $Matches[1].Trim() } else { $r }) } }
  return $m
}
function Spawn-Rules([string]$dim, [string]$mod) {
  $x, $z = $Surveys[0] -split ' '
  $r = Send "execute in $dim positioned $x 70 $z run divineworldgen spawncheck $mod"
  return $(if ($r -match ': (\d+ of \d+ .*)$') { $Matches[1].Trim() } else { $r })
}
function Of-Mod($map, [string]$mod) { $n = 0; if ($map) { foreach ($k in @($map.Keys)) { if ($k -eq $mod -or $k -like "${mod}:*") { $n += [int]$map[$k] } } }; return $n }

# ---------------------------------------------------------------- the table
function Write-Matrix {
  $van = $null; $vf = Join-Path $work '_vanilla.json'; if (Test-Path $vf) { $van = Get-Content $vf -Raw | ConvertFrom-Json }
  $vanPct = if ($van) { [double]$van.variationPct } else { 0.1 }
  $L = New-Object Collections.Generic.List[string]
  $tick = [char]96
  $L.Add('# Worldgen mods against divine_worldgen: compatibility table'); $L.Add('')
  $L.Add("Generated by ${tick}tools\worldgen-compat.ps1${tick}, last on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Plan and checks: ${tick}docs/archive/worldgen-compat-test-plan.md${tick}. Each mod alone with the mods it requires, three fresh worlds on the same seed. A world without mods differs from itself by $vanPct% of blocks between two runs.")
  $L.Add(''); $L.Add('How to read it. **Copy**: a copy that allows the mod against the mod''s own overworld (biome columns that differ / blocks that differ / same structures / same spawn lists / same spawn rules). **Kept out**: the overworld leaving the mod out (its blocks, mobs, structures found there / blocks that differ from a world without mods / same spawn lists as that world). **Lock**: its content in new land while locked, then after the unlock (its own world has the third number at that place).')
  $L.Add(''); $L.Add('| Mod | Tier | Boots | Copy | Kept out | Lock | Verdict |'); $L.Add('|---|---:|---|---|---|---|---|')
  $notes = New-Object Collections.Generic.List[string]
  $tierOf = @{}; foreach ($t in $Tiers.Keys) { foreach ($m in $Tiers[$t]) { $tierOf[$m] = $t } }
  # the mods' results only: not the test's own settings files (divine_worldgen.json, and divine_stage.json since D-040)
  $files = @(Get-ChildItem -LiteralPath $work -Filter *.json | Where-Object { $_.Name -notlike '_*' -and $_.Name -notin @('divine_worldgen.json', 'divine_stage.json') })
  $rows = foreach ($f in $files) { Get-Content $f.FullName -Raw | ConvertFrom-Json }
  foreach ($r in ($rows | Sort-Object @{ e = { [int]$tierOf[$_.mod] } }, mod)) {
    $bad = New-Object Collections.Generic.List[string]; $gap = New-Object Collections.Generic.List[string]
    if ($r.skipped) { $L.Add("| $($r.mod) | $($tierOf[$r.mod]) | | | | | not run: $($r.skipped) |"); continue }
    $boots = if ($r.bootsOk) { "ok$(if ($r.ourErrors) { ", $($r.ourErrors) errors from our mod" })" } else { 'FAILED' }
    if (-not $r.bootsOk) { $bad.Add("did not boot ($($r.bootNote))") }
    if ($r.ourErrors) { $bad.Add('errors from our mod in the log') }
    $copy = ''; $kept = ''; $lock = ''
    if ($r.copy) {
      $cb = ($r.copy.rows | Measure-Object biomes -Sum).Sum; $cd = ($r.copy.rows | Measure-Object different -Sum).Sum; $ct = ($r.copy.rows | Measure-Object blocks -Sum).Sum
      $pct = if ($ct) { [math]::Round(100.0 * $cd / $ct, 3) } else { -1 }
      $copy = "$cb / $pct% / structures $(if ($r.copy.sameStructures) { 'same' } else { 'DIFFER' }) / lists $(if ($r.copy.sameLists) { 'same' } else { 'DIFFER' }) / rules $(if ($r.copy.sameRules) { 'same' } else { 'DIFFER' })"
      if ($cb -gt 0) { $bad.Add("copy: another biome in $cb columns") }
      if ($pct -gt 1.0) { $bad.Add("copy: $pct% of blocks differ") } elseif ($pct -gt [math]::Max(0.3, 3 * $vanPct)) { $gap.Add("copy: $pct% of blocks differ (check against the mod's own variation)") }
      if (-not $r.copy.sameStructures) { $bad.Add("copy: structures differ ($($r.copy.structureNote))") }
      if (-not $r.copy.sameLists) { $bad.Add("copy: spawn lists differ ($($r.copy.listNote))") }
      if (-not $r.copy.sameRules) { $gap.Add("copy: its mobs' spawn rules answer differently (own: $($r.copy.ownRules); copy: $($r.copy.copyRules))") }
    }
    if ($r.kept) {
      $kd = ($r.kept.rows | Measure-Object different -Sum).Sum; $kt = ($r.kept.rows | Measure-Object blocks -Sum).Sum; $kb = ($r.kept.rows | Measure-Object biomes -Sum).Sum
      $kpct = if ($kt) { [math]::Round(100.0 * $kd / $kt, 3) } else { -1 }
      $kept = "$($r.kept.itsBlocks) blocks, $($r.kept.itsMobs) mobs, $($r.kept.itsStructures) structures / $kpct% / lists $(if ($r.kept.sameLists) { 'same' } else { 'DIFFER' })"
      if ($r.kept.itsBlocks + $r.kept.itsMobs + $r.kept.itsStructures -gt 0) { $bad.Add("kept out: $($r.kept.itsBlocks) of its blocks, $($r.kept.itsMobs) mobs, $($r.kept.itsStructures) structures in the overworld") }
      if ($kb -gt 0) { $bad.Add("kept out: the overworld has another biome than a world without mods in $kb columns") }
      if ($kpct -gt [math]::Max(0.5, 4 * $vanPct)) { $bad.Add("kept out: the overworld differs from a world without mods in $kpct% of blocks ($($r.kept.top))") }
      if (-not $r.kept.sameLists) { $bad.Add("kept out: spawn lists differ from a world without mods ($($r.kept.listNote))") }
    }
    if ($r.lock) {
      $lock = "locked $($r.lock.locked) / unlocked $($r.lock.unlocked) / own $($r.lock.own)"
      if ($r.lock.locked -gt 0) { $bad.Add("locked: $($r.lock.locked) of its things generated anyway") }
      if ($r.lock.own -gt 0 -and $r.lock.unlocked -eq 0) { $bad.Add('unlocked: nothing of it in new land') }
      if (-not $r.lock.eraOk) { $gap.Add("era of the land after the unlock: $($r.lock.era)") }
    }
    if ($r.little) { $gap.Add('little of it generates at the places tested, so the copy check says little') }
    if ($r.missing) { $gap.Add("required mods not in the instance: $($r.missing -join ', ')") }
    $verdict = if ($bad.Count) { '**needs a look**' } elseif ($gap.Count) { 'works, with notes' } else { 'works' }
    $L.Add("| $($r.mod) | $($tierOf[$r.mod]) | $boots | $copy | $kept | $lock | $verdict |")
    if ($bad.Count -or $gap.Count) { $notes.Add("- **$($r.mod)**: $((@($bad) + @($gap)) -join '; ')") }
  }
  if ($notes.Count) { $L.Add(''); $L.Add('## Notes per mod'); $L.Add(''); $notes | ForEach-Object { $L.Add($_) } }
  $out = Join-Path $ws 'analysis\worldgen'; New-Item -ItemType Directory -Force -Path $out | Out-Null
  [IO.File]::WriteAllText((Join-Path $out 'compat-matrix.md'), ($L -join "`n") + "`n", $utf8)
}
if ($MatrixOnly) { Write-Matrix; Write-Output 'table written'; exit 0 }

# ---------------------------------------------------------------- run
Write-Output '== build divine_worldgen'
# the stage core first: divine_worldgen needs it to compile and to run (D-015); divine_patches beside them, as they ship (D-050)
$script:jar = @((& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_stage | Select-Object -Last 1), (& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_worldgen | Select-Object -Last 1),
  (& (Join-Path $PSScriptRoot 'build-mod.ps1') divine_patches | Select-Object -Last 1))
$none = '{"dimensions": {}, "copies": []}'
$vanFile = Join-Path $work '_vanilla.json'
# the saved blocks of that world live in the server's folder and go with it when finished runs are cleaned up (T-39);
# without them the overworld that leaves a mod out would be compared with nothing, and pass
$vanSaved = @(Get-ChildItem -Path (Join-Path $srvDir 'divine_worldgen\snapshot-van*.bin') -File -ErrorAction SilentlyContinue).Count -ge $Places.Count
if (-not (Test-Path $vanFile) -or -not $vanSaved) {
  Write-Output '== a world without mods, twice'
  Remove-Item -Path (Join-Path $srvDir 'divine_worldgen\snapshot-van*.bin') -Force -ErrorAction SilentlyContinue
  $b = Boot $none @(); if (-not $b.ok) { throw 'the server without mods did not boot' }
  try { $seed = if ((Send 'seed') -match '\[(-?\d+)\]') { $Matches[1] } else { throw 'no seed' }; Settle-Land 'minecraft:overworld'; $null = Snapshot 'minecraft:overworld' 'van'; $lists = Spawn-Lists 'minecraft:overworld' } finally { Stop-Srv }
  $b = Boot $none @(); if (-not $b.ok) { throw 'the server without mods did not boot' }
  try { Settle-Land 'minecraft:overworld'; $again = Snapshot 'minecraft:overworld' 'van' } finally { Stop-Srv }
  $pct = [math]::Round(100.0 * ($again | Measure-Object different -Sum).Sum / ($again | Measure-Object blocks -Sum).Sum, 3)
  [IO.File]::WriteAllText($vanFile, ([pscustomobject]@{ seed = $seed; lists = $lists; variationPct = $pct; rows = $again } | ConvertTo-Json -Depth 6), $utf8)
  Write-Output "   seed $seed; a world without mods differs from itself by $pct% of blocks"
}
$van = Get-Content $vanFile -Raw | ConvertFrom-Json
$seed = $van.seed

$list = @($Mods) + @($Tier | ForEach-Object { $Tiers[$_] })
foreach ($mod in $list) {
  $resFile = Join-Path $work "$mod.json"
  if ((Test-Path $resFile) -and -not $Redo) { Write-Output "== ${mod}: already done"; continue }
  Write-Output "== $mod  ($(Get-Date -Format 'HH:mm'))"
  $res = [ordered]@{ mod = $mod; when = (Get-Date -Format 'yyyy-MM-dd HH:mm') }
  try {
    if (-not $jarOf.ContainsKey($mod)) { $res.skipped = 'no jar with this mod id in the instance'; throw 'skip' }
    $j = Get-Jars $mod
    if ($j.missing.Count) { $res.missing = $j.missing }
    $res.jars = @($j.jars | ForEach-Object { Split-Path $_ -Leaf })
    Remove-Item -Path (Join-Path $srvDir 'divine_worldgen\snapshot-own*.bin') -Force -ErrorAction SilentlyContinue
    $ourErrors = 0

    # A: the mod's own overworld
    $b = Boot $none $j.jars
    if (-not $b.ok) {
      Stop-Srv
      $j = Get-Jars $mod $true
      $res.jars = @($j.jars | ForEach-Object { Split-Path $_ -Leaf }); $res.withOptional = $true
      $b = Boot $none $j.jars
    }
    if (-not $b.ok) { $res.bootsOk = $false; $res.bootNote = 'its own world, also with the libraries it lists as optional'; Stop-Srv; throw 'boot' }
    try {
      Settle-Land 'minecraft:overworld'
      $ownSnap = Snapshot 'minecraft:overworld' 'own'
      $ownSurveys = @($Surveys | ForEach-Object { Survey 'minecraft:overworld' "a$([array]::IndexOf($Surveys, $_))" $_ })
      $ownFar = Survey 'minecraft:overworld' 'afar' $UnlockPlace
      $ownLists = Spawn-Lists 'minecraft:overworld'
      $ownRules = Spawn-Rules 'minecraft:overworld' $mod
      $ourErrors += Our-Errors
    } finally { Stop-Srv }
    $ownBlocks = 0; foreach ($s in $ownSnap) { if ($s.mods -and $s.mods.ContainsKey($mod)) { $ownBlocks += $s.mods[$mod] } }
    $ownThings = $ownBlocks; foreach ($s in $ownSurveys) { $ownThings += (Of-Mod $s.mobs $mod) + (Of-Mod $s.structures $mod) }
    $res.own = [ordered]@{ blocks = $ownBlocks; mobs = (($ownSurveys | ForEach-Object { Of-Mod $_.mobs $mod }) | Measure-Object -Sum).Sum; structures = (($ownSurveys | ForEach-Object { Of-Mod $_.structures $mod }) | Measure-Object -Sum).Sum; msPerChunk = $ownSurveys[0].msPerChunk }
    if ($ownThings -lt 5) { $res.little = $true }

    # B: left out of the overworld; allowed in a copy on the same seed
    $b = Boot ('{"dimensions": {"minecraft:overworld": {"mode": "blacklist", "match": ["' + $mod + '"]}}, "copies": [{"id": "same", "allow": ["' + $mod + '"], "seed": ' + $seed + '}]}') $j.jars
    if (-not $b.ok) { $res.bootsOk = $false; $res.bootNote = 'the world with a copy'; Stop-Srv; throw 'boot' }
    try {
      $copyDim = 'divine_worldgen:same'
      Settle-Land $copyDim
      $copySnap = Snapshot $copyDim 'own'
      $copySurveys = @($Surveys | ForEach-Object { Survey $copyDim "c$([array]::IndexOf($Surveys, $_))" $_ })
      $copyLists = Spawn-Lists $copyDim
      $copyRules = Spawn-Rules $copyDim $mod
      Settle-Land 'minecraft:overworld'
      $keptSnap = Snapshot 'minecraft:overworld' 'van'
      $keptSurveys = @($Surveys | ForEach-Object { Survey 'minecraft:overworld' "k$([array]::IndexOf($Surveys, $_))" $_ })
      $keptLists = Spawn-Lists 'minecraft:overworld'
      $ourErrors += Our-Errors
    } finally { Stop-Srv }
    $structNote = @(); for ($k = 0; $k -lt $Surveys.Count; $k++) {
      $a = $ownSurveys[$k].structures; $c = $copySurveys[$k].structures
      foreach ($id in (@($a.Keys) + @($c.Keys) | Sort-Object -Unique)) { if ([int]$a[$id] -ne [int]$c[$id]) { $structNote += "$id own $([int]$a[$id]) copy $([int]$c[$id])" } }
    }
    $listNote = @(); foreach ($k in $ownLists.Keys) { if ($ownLists[$k] -ne $copyLists[$k]) { $listNote += $k } }
    $res.copy = [ordered]@{ rows = $copySnap; sameStructures = ($structNote.Count -eq 0); structureNote = (($structNote | Select-Object -First 4) -join ', '); sameLists = ($listNote.Count -eq 0); listNote = (($listNote | Select-Object -First 4) -join ', '); sameRules = ($ownRules -eq $copyRules); ownRules = $ownRules.Substring(0, [Math]::Min(40, $ownRules.Length)); copyRules = $copyRules.Substring(0, [Math]::Min(40, $copyRules.Length)); mobs = (($copySurveys | ForEach-Object { Of-Mod $_.mobs $mod }) | Measure-Object -Sum).Sum; msPerChunk = $copySurveys[0].msPerChunk }
    $keptBlocks = 0; foreach ($s in $keptSnap) { if ($s.mods -and $s.mods.ContainsKey($mod)) { $keptBlocks += $s.mods[$mod] } }
    $keptListNote = @(); foreach ($p in $van.lists.PSObject.Properties) { if ($p.Value -ne $keptLists[$p.Name]) { $keptListNote += $p.Name } }
    $res.kept = [ordered]@{ rows = $keptSnap; itsBlocks = $keptBlocks + (($keptSurveys | ForEach-Object { Of-Mod $_.blocks $mod }) | Measure-Object -Sum).Sum; itsMobs = (($keptSurveys | ForEach-Object { Of-Mod $_.mobs $mod }) | Measure-Object -Sum).Sum; itsStructures = (($keptSurveys | ForEach-Object { Of-Mod $_.structures $mod }) | Measure-Object -Sum).Sum; sameLists = ($keptListNote.Count -eq 0); listNote = (($keptListNote | Select-Object -First 4) -join ', '); top = (($keptSnap | Sort-Object different -Descending | Select-Object -First 1).top) }

    # C: locked behind a stage, then unlocked
    $b = Boot '{"dimensions": {}, "copies": []}' $j.jars @($mod)
    if (-not $b.ok) { $res.bootsOk = $false; $res.bootNote = 'the world with a lock'; Stop-Srv; throw 'boot' }
    try {
      $locked = Survey 'minecraft:overworld' 'locked' $LockPlace
      $null = Send 'divineworldgen stage unlock test'
      $unlocked = Survey 'minecraft:overworld' 'unlocked' $UnlockPlace
      $ourErrors += Our-Errors
    } finally { Stop-Srv }
    $count = { param($s) (Of-Mod $s.blocks $mod) + (Of-Mod $s.mobs $mod) + (Of-Mod $s.structures $mod) }
    $era = (@($unlocked.eras.Keys) -join ', ')
    $res.lock = [ordered]@{ locked = (& $count $locked); unlocked = (& $count $unlocked); own = (& $count $ownFar); era = $era; eraOk = ($era -match 'test') }
    $res.bootsOk = $true; $res.ourErrors = $ourErrors
  } catch {
    if ("$_" -notin @('skip', 'boot')) { $res.skipped = "the test itself failed: $_"; Stop-Srv }
  }
  [IO.File]::WriteAllText($resFile, ($res | ConvertTo-Json -Depth 8), $utf8)
  Write-Matrix
  Write-Output "   done: $(if ($res.skipped) { $res.skipped } elseif (-not $res.bootsOk) { 'did not boot' } else { 'ok' })"
}
Write-Matrix
Write-Output '== all done; table: analysis\worldgen\compat-matrix.md'

