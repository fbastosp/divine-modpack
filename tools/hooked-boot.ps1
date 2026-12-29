<#
.SYNOPSIS
  The hooked-mods boot: proves that our hooks into other mods' code apply (D-053, C-19; the code audit's finding X-5).
.DESCRIPTION
  Mixin's injection count, which our test tools start the game with, concerns every mod's hooks, so a whole pack can
  hold a mod whose own hook fails it (the old instance's ModernFix does) and the tools then boot without it. This tool
  boots a small set where the count does work: vanilla, our four mods, and only the mods our hooks go into.
    1. tools\hook-scan.ps1 lists the classes of other mods our hooks go into, and which jar of -Mods holds each.
    2. Those jars, the jars they need (the mandatory dependencies their mods.toml names, as far as -Mods holds them)
       and whatever -Also names are copied to .cache\hooked-boot\<Name>\mods.
    3. tools\server.ps1 boots them with our mods, under the count and with Mixin exporting every class it changed.
    4. PASS when the server reaches "Done", the count stayed on (no other mod's hook failed it), and every hooked
       class a dedicated server uses was exported, which means it was loaded and our hooks were counted in it. A class
       that never loaded proves nothing and fails the run: add the mod that makes it load with -Also.
  Not proved here, and said in the report: classes no jar of -Mods holds (that mod isn't in the set), hooks that
  are for the game client only (the recipe viewer's: the client test proves those, tests\client\sides.json), and
  classes that load only in play (Async Locator's when a map is made, the compasses' when one is used: the test
  that does those things under the count proves them, tools\background-search-test.ps1 and tools\finders-test.ps1).
  Report: -Out (default analysis\hooked-boot.md). Exit 0 = PASS.
  Run it when a mod our code hooks enters the pack or is updated, and when one of our hooks into another mod changes.
.PARAMETER Mods
  The folder of mod jars to choose from (an instance's mods folder, or a pack's).
.PARAMETER Also
  More jars for the boot: name patterns looked for in -Mods ('Quark-*'), or paths to jars elsewhere (also scanned).
.EXAMPLE
  tools\hooked-boot.ps1 -Mods "..\Eyes of Divine (Copy)\mods" -Also 'Quark-*'
#>
param(
  [Parameter(Mandatory = $true)][string]$Mods,
  [string[]]$Also = @(),
  [string]$Name = 'hooked-boot',
  [string]$Out,
  [string]$Memory = '4G',
  [int]$TimeoutSec = 900
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Out) { $Out = Join-Path $ws 'analysis\hooked-boot.md' }
$work = Join-Path $ws ".cache\hooked-boot\$Name"
New-Item -ItemType Directory -Force -Path $work | Out-Null
$modsDir = (Resolve-Path -LiteralPath $Mods).Path
Add-Type -AssemblyName System.IO.Compression.FileSystem

# every jar we may choose from, by file name: the folder's, and the jars -Also gives by path
$byName = @{}
foreach ($j in Get-ChildItem -LiteralPath $modsDir -Filter *.jar -File) { $byName[$j.Name] = $j.FullName }
$alsoFiles = @()
$alsoPatterns = @()
foreach ($a in $Also) {
  if (Test-Path -LiteralPath $a -PathType Leaf) { $f = Get-Item -LiteralPath $a; $byName[$f.Name] = $f.FullName; $alsoFiles += $f.Name }
  else { $alsoPatterns += $a }
}

# 1. the classes of other mods our hooks go into
$targetsFile = Join-Path $work 'targets.txt'
$scanInput = @($modsDir) + @($alsoFiles | ForEach-Object { $byName[$_] })
& (Join-Path $PSScriptRoot 'hook-scan.ps1') -Mods $scanInput -Out (Join-Path $work 'overlaps.md') -Targets $targetsFile | Out-Null
if (-not (Test-Path -LiteralPath $targetsFile)) { throw 'the overlap scan wrote no list of hooked classes' }
$targets = @(Get-Content -LiteralPath $targetsFile | Where-Object { $_ } | ForEach-Object {
  $p = $_ -split "`t"
  [pscustomobject]@{ Class = $p[0]; Jar = $p[1]; Side = $p[2]; State = '' }
})
if (-not $targets.Count) { throw 'our mods hook no class of another mod: nothing to boot' }

# 2. the jars to boot: the holders, what -Also names, and what they need
function Get-ModInfo([string]$jar) {
  $ids = New-Object Collections.Generic.List[string]
  $needs = New-Object Collections.Generic.List[string]
  $text = $null
  $zip = [IO.Compression.ZipFile]::OpenRead($jar)
  try {
    $e = $zip.GetEntry('META-INF/mods.toml')
    if ($e) { $r = New-Object IO.StreamReader($e.Open()); try { $text = $r.ReadToEnd() } finally { $r.Dispose() } }
  } finally { $zip.Dispose() }
  if ($text) {
    $section = ''
    $depId = $null
    $depMust = $false
    foreach ($line in ($text -split "`r?`n")) {
      $l = $line.Trim()
      if ($l -match '^\[\[\s*([^\]]+?)\s*\]\]') {
        if ($depId -and $depMust) { $needs.Add($depId) }
        $section = $Matches[1]
        $depId = $null
        $depMust = $false
        continue
      }
      if ($l -match '^modId\s*=\s*"([^"]+)"') {
        if ($section -eq 'mods') { $ids.Add($Matches[1]) } elseif ($section -like 'dependencies.*') { $depId = $Matches[1] }
      } elseif ($section -like 'dependencies.*' -and $l -match '^mandatory\s*=\s*true') { $depMust = $true }
    }
    if ($depId -and $depMust) { $needs.Add($depId) }
  }
  return [pscustomobject]@{ Ids = $ids; Needs = $needs }
}
$info = @{}
$provider = @{}
foreach ($n in $byName.Keys) {
  $info[$n] = Get-ModInfo $byName[$n]
  foreach ($id in $info[$n].Ids) { if (-not $provider.ContainsKey($id)) { $provider[$id] = $n } }
}
$chosen = New-Object Collections.Generic.List[string]
$why = @{}
foreach ($t in $targets) { if ($t.Jar -ne '-' -and -not $chosen.Contains($t.Jar)) { $chosen.Add($t.Jar); $why[$t.Jar] = 'our hooks go into it' } }
foreach ($n in $alsoFiles) { if (-not $chosen.Contains($n)) { $chosen.Add($n); $why[$n] = 'named with -Also' } }
foreach ($pat in $alsoPatterns) {
  $hit = @($byName.Keys | Where-Object { $_ -like $pat })
  if (-not $hit.Count) { throw "-Also '$pat' matches no jar in $modsDir" }
  foreach ($n in $hit) { if (-not $chosen.Contains($n)) { $chosen.Add($n); $why[$n] = 'named with -Also' } }
}
$notFound = New-Object Collections.Generic.List[string]
for ($i = 0; $i -lt $chosen.Count; $i++) {
  foreach ($id in $info[$chosen[$i]].Needs) {
    if ($id -in 'forge', 'minecraft', 'neoforge' -or $id -like 'divine_*') { continue }
    if (-not $provider.ContainsKey($id)) { if (-not $notFound.Contains($id)) { $notFound.Add($id) }; continue }
    $n = $provider[$id]
    if (-not $chosen.Contains($n)) { $chosen.Add($n); $why[$n] = "needed by $($chosen[$i])" }
  }
}
$bootMods = Join-Path $work 'mods'
if (Test-Path -LiteralPath $bootMods) { Remove-Item -LiteralPath $bootMods -Recurse -Force }
New-Item -ItemType Directory -Force -Path $bootMods | Out-Null
foreach ($n in $chosen) { Copy-Item -LiteralPath $byName[$n] -Destination $bootMods }

$ours = @()
foreach ($m in 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches') {
  $jar = Get-ChildItem -LiteralPath (Join-Path $ws '.cache\mods-build') -Filter "$m-*.jar" -File -ErrorAction SilentlyContinue | Sort-Object LastWriteTime | Select-Object -Last 1
  if (-not $jar) { throw "$m is not built: tools\build-mod.ps1 $m" }
  $ours += $jar.FullName
}

# 3. the boot, under the count, every changed class exported
$serverDir = Join-Path $ws ".cache\servers\$Name"
$exported = Join-Path $serverDir '.mixin.out'
if (Test-Path -LiteralPath $exported) { Remove-Item -LiteralPath $exported -Recurse -Force }
Write-Host "hooked-mods boot: $($chosen.Count) jar(s) of $($byName.Count), with our $($ours.Count) mods..."
$report = @(& (Join-Path $PSScriptRoot 'server.ps1') -Name $Name -ModsFrom $bootMods -ExtraMods $ours -Memory $Memory -TimeoutSec $TimeoutSec -JvmArgs '-Dmixin.debug.export=true')
$bootCode = $LASTEXITCODE
$resultLine = @($report | Where-Object { $_ -like 'RESULT:*' } | Select-Object -First 1)
$hookLine = @($report | Where-Object { $_ -match 'hook check: (.+)$' } | Select-Object -First 1)
$hookState = if ($hookLine.Count -and $hookLine[0] -match 'hook check: (.+)$') { $Matches[1] } else { 'not reported' }

# 4. the verdict
$problems = New-Object Collections.Generic.List[string]
if ($bootCode -ne 0) { $problems.Add("the boot failed ($(if ($resultLine.Count) { $resultLine[0] } else { 'no result' })): a hook of ours that didn't apply stops it here; see the server's report") }
if ($hookState -ne 'on') { $problems.Add("Mixin's count was not on for this boot (hook check: $hookState): nothing is proved; leave that mod out of the set if our hooks don't go into it") }
# Classes that load only when a player does something (a map is made, a compass is used): no boot loads them and no
# mod added with -Also would. The test that does those things under the count proves them, in its own report.
$inPlay = [ordered]@{
  'brightspark.asynclocator.logic.' = 'tools\background-search-test.ps1 and tools\finders-test.ps1 (a map is made there)'
  'com.chaosthedude.explorerscompass.util.' = 'tools\finders-test.ps1 (the compass is used there)'
  'com.chaosthedude.explorerscompass.worker.StructureSearchWorker' = 'tools\finders-test.ps1 (the compass searches there)'
  'com.chaosthedude.naturescompass.util.' = 'tools\finders-test.ps1 (the compass is used and searches there)'
}
foreach ($t in $targets) {
  if ($t.Jar -eq '-') { $t.State = 'no jar of this set of mods holds it: not checked'; continue }
  if ($t.Side -eq 'client') { $t.State = 'hooked on the game client only: not applied on a server, the client test proves it'; continue }
  $class = Join-Path $exported ('class\' + ($t.Class -replace '\.', '\') + '.class')
  $later = @($inPlay.Keys | Where-Object { $t.Class.StartsWith($_) }) | Select-Object -First 1
  if ((Test-Path -LiteralPath $class) -and $hookState -ne 'on') { $t.State = 'loaded, but the count was off: not proved' }
  elseif (Test-Path -LiteralPath $class) { $t.State = 'loaded, our hooks counted in it' }
  elseif ($later) { $t.State = "loads only in play, never at a boot: proved by $($inPlay[$later])" }
  else { $t.State = '**never loaded in this boot: not proved**'; $problems.Add("$($t.Class) ($($t.Jar)) was never loaded: add the mod that uses it with -Also") }
}
$pass = $problems.Count -eq 0
$proved = @($targets | Where-Object { $_.State -like 'loaded, our hooks*' }).Count

$sb = New-Object Text.StringBuilder
[void]$sb.AppendLine('# The hooked-mods boot')
[void]$sb.AppendLine()
[void]$sb.AppendLine("Generated by ``tools\hooked-boot.ps1`` ($(Get-Date -Format 'yyyy-MM-dd')). Chosen from $($byName.Count) jar(s) of ``$(Split-Path -Leaf (Split-Path -Parent $modsDir))\$(Split-Path -Leaf $modsDir)``: $($chosen.Count) booted with our mods ($(($ours | ForEach-Object { Split-Path -Leaf $_ }) -join ', ')), under Mixin's injection count (D-053).")
[void]$sb.AppendLine()
[void]$sb.AppendLine("**Result: $(if ($pass) { 'PASS' } else { 'FAIL' }).** $proved of $($targets.Count) hooked classes proved here; boot: $(if ($resultLine.Count) { $resultLine[0] } else { 'no result' }); hook check: $hookState.")
foreach ($p in $problems) { [void]$sb.AppendLine("- $p") }
[void]$sb.AppendLine()
[void]$sb.AppendLine('## The classes of other mods our hooks go into')
[void]$sb.AppendLine()
[void]$sb.AppendLine('| class | jar | in this boot |')
[void]$sb.AppendLine('|---|---|---|')
foreach ($t in $targets) { [void]$sb.AppendLine("| ``$($t.Class)`` | $(if ($t.Jar -eq '-') { 'none' } else { $t.Jar }) | $($t.State) |") }
[void]$sb.AppendLine()
[void]$sb.AppendLine('## The jars booted')
[void]$sb.AppendLine()
[void]$sb.AppendLine('| jar | why |')
[void]$sb.AppendLine('|---|---|')
foreach ($n in $chosen) { [void]$sb.AppendLine("| $n | $($why[$n]) |") }
if ($notFound.Count) {
  [void]$sb.AppendLine()
  [void]$sb.AppendLine("Named as needed by a booted mod but in no jar's own list of mods (often carried inside another jar; the boot fails by itself when one is really missing): $($notFound -join ', ').")
}
[IO.File]::WriteAllText($Out, $sb.ToString(), (New-Object Text.UTF8Encoding($false)))

Write-Output "RESULT: $(if ($pass) { 'PASS' } else { 'FAIL' }): $proved of $($targets.Count) hooked classes proved; $($chosen.Count) jar(s) booted; hook check: $hookState"
foreach ($t in $targets) { Write-Output "  $($t.Class) [$(if ($t.Jar -eq '-') { 'none' } else { $t.Jar })]: $($t.State -replace '\*', '')" }
foreach ($p in $problems) { Write-Output "  problem: $p" }
Write-Output "report: $Out"
if ($pass) { exit 0 } else { exit 1 }
