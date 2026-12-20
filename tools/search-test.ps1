<#
.SYNOPSIS
  The search test (D-080 and "Searches the progression can rely on", docs/backlog.md): do searches answer at once for
  a structure that can't exist yet, find what a stage brings in, keep finding what was placed before a stage set it to
  0, and read the disk only where land was made?
.DESCRIPTION
  Vanilla with our shipping mods, YUNG's API and YUNG's Better Mineshafts (it switches vanilla's mineshafts off in
  code), an overworld copy "plain" allowing no mod (vanilla's mineshafts are put back there), seed divine, the design
  docs\progression\test-design-search.yaml. Every search is a /locate, timed.
  World A (divine_patches' fix minecraft_search_empty_region_files on):
    1. first, a far search through land never made (the desert pyramid at 0.02, from 30000 30000): its place, its
       time, and the empty region files it left (first, since the searches below walk up to 128,000 blocks around the
       spawn and would make the region files there);
    2. the mansion and the pillager outpost, at 0 from the start and never placed: "not found", at once;
    3. vanilla's mineshaft, by /divineworldgen find (Better Mineshafts answers /locate for it itself): "not found" at
       once in the overworld (switched off there), found in the copy;
    4. the igloo: found; stage "thaw" sets igloos to 0; found again at the same place (placed before, so searched);
    5. stage "woodland" brings mansions in: found;
    6. a restart with the world kept: the igloo found at the same place (now read from disk), the pillager outpost
       still "not found" at once (the record of what was placed is kept with the world).
  World B (the fix off): step 1 again; the same place must be found, World A must take at most half the time, and,
  once the world is saved (save-all flush: the chunks the search made get their data), A must leave no empty region file.
  "At once" is under -InstantSec seconds (a search through all 100 rings of a grid takes minutes).
  Report: analysis\worldgen\search-<Name>.md. Exit 0 = PASS.
  -Jars <folder>: take our mods' jars from that folder instead of building them (an older build: the negative control).
.EXAMPLE
  tools\search-test.ps1
.EXAMPLE
  tools\search-test.ps1 -Name before -Jars .cache\search-test\jars-before
#>
param(
  [string]$Name = 'search',
  [string]$Design,
  [string]$Jars,
  [string[]]$ExtraMods,
  [double]$InstantSec = 5,
  [string]$Memory = '3G'
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$runDir = Join-Path $ws ".cache\search-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
if (-not $Design) { $Design = Join-Path $ws 'docs\progression\test-design-search.yaml' }
if (-not $ExtraMods) {
  $inst = Join-Path $ws '..\Eyes of Divine (Copy)\mods'
  $ExtraMods = @((Join-Path $inst 'YungsApi-1.20-Forge-4.0.6.jar'), (Join-Path $inst 'YungsBetterMineshafts-1.20-Forge-4.0.4.jar'))
}
$fixId = 'minecraft_search_empty_region_files'

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}
# A /locate, timed: where it pointed (x, z, distance) or that it found nothing, and the seconds it took.
function Locate([string]$srv, [string]$cmd) {
  $t = Get-Date
  try { $o = (& $server -Name $srv -Rcon $cmd -RconTimeoutSec 900) -join ' ' } catch { $o = "NO ANSWER: $($_.Exception.Message)" }
  $sec = ((Get-Date) - $t).TotalSeconds
  $r = [ordered]@{ cmd = $cmd; sec = $sec; found = $false; x = $null; z = $null; dist = $null; text = ($o -replace '\s+', ' ').Trim() }
  # /locate: "... at [x, ~, z] (N blocks away)"; /divineworldgen find: "NAME: N blocks away, at x z" (or the log's "at x z (N blocks)")
  if ($o -match '\[(-?\d+), [^,]+, (-?\d+)\] \((\d+) blocks away\)') { $r.found = $true; $r.x = [int]$Matches[1]; $r.z = [int]$Matches[2]; $r.dist = [int]$Matches[3] }
  elseif ($o -match '(\d+) blocks away, at (-?\d+) (-?\d+)') { $r.found = $true; $r.dist = [int]$Matches[1]; $r.x = [int]$Matches[2]; $r.z = [int]$Matches[3] }
  elseif ($o -match ' at (-?\d+) (-?\d+) \((\d+) blocks\)') { $r.found = $true; $r.x = [int]$Matches[1]; $r.z = [int]$Matches[2]; $r.dist = [int]$Matches[3] }
  Write-Output ("   {0,-78} {1,7:N1} s  {2}" -f $cmd, $sec, $(if ($r.found) { "at $($r.x) $($r.z) ($($r.dist) blocks)" } else { $r.text.Substring(0, [Math]::Min(90, $r.text.Length)) })) | Out-Host
  [pscustomobject]$r
}
function Empty-Regions([string]$srv) {
  $dir = Join-Path $ws ".cache\servers\$srv\world\region"
  if (-not (Test-Path -LiteralPath $dir)) { return 0 }
  @(Get-ChildItem -LiteralPath $dir -Filter *.mca -File | Where-Object { $_.Length -eq 0 }).Count
}
$checks = New-Object System.Collections.Generic.List[object]
function Check([string]$what, [bool]$ok, [string]$detail) {
  $checks.Add([pscustomobject]@{ What = $what; Ok = $ok; Detail = $detail })
  Write-Output ("   {0} {1}: {2}" -f $(if ($ok) { 'PASS' } else { 'FAIL' }), $what, $detail) | Out-Host
}
function At-Once($r) { (-not $r.found) -and $r.sec -lt $InstantSec -and ($r.text -match 'Could not find' -or $r.text -match ': no \S+ near ') }

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

# our mods: built from mods-src, or taken from -Jars (an older build)
if ($Jars) {
  $ours = @(Get-ChildItem -LiteralPath $Jars -Filter *.jar -File | Where-Object { $_.Name -match '^divine_(stage|unlocks|worldgen|patches)-' } | ForEach-Object { $_.FullName })
  if ($ours.Count -ne 4) { throw "-Jars: expected the four shipping mods' jars in $Jars, found $($ours.Count)" }
  $built = "from $(Split-Path -Leaf $Jars)"
} else {
  Write-Output '== our mods (divine_stage first: the others compile against it)'
  $ours = @((Build 'divine_stage'), (Build 'divine_unlocks'), (Build 'divine_worldgen'), (Build 'divine_patches'))
  $built = 'this build'
}

# the design's settings, a copy "plain" allowing no mod in them, and divine_patches' switch on (A) and off (B)
$gen = Join-Path $runDir 'generated'
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $Design $gen }
if ($r.Code -ne 0) { throw "the design has errors:`n$($r.Out)" }
$worldgenCfg = Join-Path $gen 'config\divine_worldgen.json'
$text = [IO.File]::ReadAllText($worldgenCfg, $utf8)
$at = $text.IndexOf('{')
[IO.File]::WriteAllText($worldgenCfg, $text.Substring(0, $at + 1) + ' "copies": [ { "id": "plain", "allow": [] } ], ' + $text.Substring($at + 1), $utf8)
$patchesOn = Join-Path $runDir 'on\divine_patches.json'; $patchesOff = Join-Path $runDir 'off\divine_patches.json'
New-Item -ItemType Directory -Force -Path (Split-Path $patchesOn), (Split-Path $patchesOff) | Out-Null
[IO.File]::WriteAllText($patchesOn, "{ `"fixes`": { `"$fixId`": true } }", $utf8)
[IO.File]::WriteAllText($patchesOff, "{ `"fixes`": { `"$fixId`": false } }", $utf8)
$cfg = @((Join-Path $gen 'config\divine_stage.json'), $worldgenCfg)
$noMods = Join-Path $runDir 'no-mods'
New-Item -ItemType Directory -Force -Path $noMods | Out-Null
$jarsAll = @($ours) + @($ExtraMods)
function Boot([string]$srv, [string]$patchesCfg, [switch]$Keep) {
  $boot = @{ Name = $srv; ModsFrom = $noMods; ExtraMods = $jarsAll; ExtraConfig = @($cfg + $patchesCfg); KeepRunning = $true; Memory = $Memory }
  if ($Keep) { $boot.KeepWorld = $true }
  $r = Invoke-Native { & $server @boot }
  ($r.Out -split "`n" | Where-Object { $_ -match 'hook check|RESULT|ERROR/FATAL' }) | ForEach-Object { "   boot> $_" } | Out-Host
  if ($r.Code -ne 0) { & $server -Name $srv -Stop | Out-Null; throw "the server $srv did not boot" }
}
$far = 'execute positioned 30000 64 30000 run locate structure minecraft:desert_pyramid'

Write-Output "== world A ($fixId on)"
$a = "st-$Name-a"
Boot $a $patchesOn
# the far search first, in land nothing has touched: a search through all the rings of a grid (the mansion's reaches
# 128,000 blocks) would otherwise have made the region files there already
$e0 = Empty-Regions $a
$fa = Locate $a $far
& $server -Name $a -Rcon 'save-all flush' | Out-Null # the chunks the search made get their data: only files never written stay empty
$ea = (Empty-Regions $a) - $e0
Write-Output "   empty region files left by the far search: $ea" | Out-Host
$r1 = Locate $a 'locate structure minecraft:mansion'
Check 'a structure at 0, never placed (mansion)' (At-Once $r1) ("{0:N1} s: {1}" -f $r1.sec, $r1.text)
$r2 = Locate $a 'locate structure minecraft:pillager_outpost'
Check 'a structure at 0, never placed (pillager outpost)' (At-Once $r2) ("{0:N1} s: {1}" -f $r2.sec, $r2.text)
# /divineworldgen find, the game's own search without the command: Better Mineshafts answers /locate for vanilla's
# mineshaft itself ("use its tag instead") and searches nothing
$r3 = Locate $a 'divineworldgen find minecraft:mineshaft'
Check "vanilla's mineshaft in the overworld (switched off there by Better Mineshafts)" (At-Once $r3) ("{0:N1} s: {1}" -f $r3.sec, $r3.text)
$r4 = Locate $a 'execute in divine_worldgen:plain run divineworldgen find minecraft:mineshaft'
Check "vanilla's mineshaft in the copy (put back there)" $r4.found ("{0:N1} s: {1}" -f $r4.sec, $(if ($r4.found) { "at $($r4.x) $($r4.z)" } else { $r4.text }))
$i1 = Locate $a 'locate structure minecraft:igloo'
Check 'the igloo, at its rate of 1' $i1.found ("{0:N1} s: {1}" -f $i1.sec, $(if ($i1.found) { "at $($i1.x) $($i1.z)" } else { $i1.text }))
& $server -Name $a -Rcon 'divine stage unlock thaw' | Out-Null
$i2 = Locate $a 'locate structure minecraft:igloo'
Check 'the igloo after stage "thaw" set it to 0: the one placed before' ($i2.found -and $i1.found -and $i2.x -eq $i1.x -and $i2.z -eq $i1.z) ("{0:N1} s: {1}" -f $i2.sec, $(if ($i2.found) { "at $($i2.x) $($i2.z)" } else { $i2.text }))
& $server -Name $a -Rcon 'divine stage unlock woodland' | Out-Null
$m1 = Locate $a 'locate structure minecraft:mansion'
Check 'the mansion after stage "woodland" brought it in' $m1.found ("{0:N1} s: {1}" -f $m1.sec, $(if ($m1.found) { "at $($m1.x) $($m1.z)" } else { $m1.text }))
Write-Output "== world A again, after a restart (the world kept)"
& $server -Name $a -Stop | Out-Null
Boot $a $patchesOn -Keep
$i3 = Locate $a 'locate structure minecraft:igloo'
Check 'the igloo after the restart (read from disk)' ($i3.found -and $i1.found -and $i3.x -eq $i1.x -and $i3.z -eq $i1.z) ("{0:N1} s: {1}" -f $i3.sec, $(if ($i3.found) { "at $($i3.x) $($i3.z)" } else { $i3.text }))
$r5 = Locate $a 'locate structure minecraft:pillager_outpost'
Check 'the pillager outpost after the restart (the record kept)' (At-Once $r5) ("{0:N1} s: {1}" -f $r5.sec, $r5.text)
& $server -Name $a -Stop | Out-Null

Write-Output "== world B ($fixId off)"
$b = "st-$Name-b"
Boot $b $patchesOff
$e0 = Empty-Regions $b
$fb = Locate $b $far
& $server -Name $b -Rcon 'save-all flush' | Out-Null
$eb = (Empty-Regions $b) - $e0
Write-Output "   empty region files left by the far search: $eb"
& $server -Name $b -Stop | Out-Null
Check 'the far search finds the same place with the fix on and off' ($fa.found -and $fb.found -and $fa.x -eq $fb.x -and $fa.z -eq $fb.z) ("on: {0}; off: {1}" -f $(if ($fa.found) { "$($fa.x) $($fa.z)" } else { 'not found' }), $(if ($fb.found) { "$($fb.x) $($fb.z)" } else { 'not found' }))
Check 'the far search leaves no new empty region files with the fix on' ($ea -le 0 -and $eb -gt 100) ("on: $ea; off: $eb")
Check 'the far search takes at most half the time with the fix on' ($fa.sec -lt 0.5 * $fb.sec) ("{0:N1} s on, {1:N1} s off" -f $fa.sec, $fb.sec)

$fails = @($checks | Where-Object { -not $_.Ok }).Count
$L = New-Object System.Collections.Generic.List[string]
$L.Add("# Search test: $Name"); $L.Add('')
$L.Add("Generated by ``tools\search-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Vanilla 1.20.1 with our shipping mods ($built), $((@($ExtraMods) | ForEach-Object { '`' + (Split-Path -Leaf $_) + '`' }) -join ', '), an overworld copy ``plain`` allowing no mod, seed ``divine``, design ``$((Resolve-Path -LiteralPath $Design).Path.Replace($ws + '\', '').Replace('\', '/'))``. ""At once"" is under $InstantSec s.")
$L.Add('')
$L.Add($(if ($fails -eq 0) { "**PASS: all $($checks.Count) checks held.**" } else { "**FAIL: $fails of $($checks.Count) checks failed.**" }))
$L.Add('')
$L.Add('| check | result | detail |'); $L.Add('|---|---|---|')
foreach ($c in $checks) { $L.Add("| $($c.What) | $(if ($c.Ok) { 'PASS' } else { '**FAIL**' }) | $($c.Detail -replace '\|', '/') |") }
$report = Join-Path $ws "analysis\worldgen\search-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Write-Output "== $(if ($fails -eq 0) { 'PASS' } else { 'FAIL' }): $report"
exit $(if ($fails -eq 0) { 0 } else { 1 })
