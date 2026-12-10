<#
.SYNOPSIS
  The paired-hooks test of divine_worldgen (C-06; the code audit's finding W-1): is every "this thread is now doing X"
  note that a hook opens also closed, whatever the other mods' hooks do?
.DESCRIPTION
  Boots a test server (a jar folder on vanilla, -Mods; or an instance's mods and settings, -Instance) with our mods,
  two overworld copies ("plain" allowing nothing, "allowed" allowing -Allow) and -Lock behind a closed stage "test",
  so that our own gates refuse things too. It generates fresh land in the overworld and in both copies, opens the stage
  and generates more, waits until nothing generates, and reads /divineworldgen pairs: every pair's starts must equal
  its ends, and no thread may have a scope frame, a working-for note or a layout note left.
  Then the negative control (T-15): /testkit plant unended leaves one of each open on a worker thread on purpose, and
  the same report must show exactly that.
  Report: analysis\worldgen\pairs-<Name>.md. Exit 0 = PASS (balanced, and the control seen).
  The default mods are YUNG's (seven of them leave ChunkGenerator.tryGenerateStructure at its start for the vanilla
  structure each replaces): -Mods a folder holding their jars and YUNG's API.
.EXAMPLE
  tools\pairs-test.ps1 -Mods .cache\audit\yung-mods -Name yung
.EXAMPLE
  tools\pairs-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance -Radius 5
#>
param(
  [string]$Name = 'pairs',
  [string]$Mods,
  [string]$Instance,
  [string[]]$Allow = @('yungsapi', 'betterdeserttemples', 'betterdungeons', 'betterendisland', 'betterjungletemples', 'bettermineshafts', 'betterfortresses', 'betteroceanmonuments', 'betterstrongholds', 'betterwitchhuts'),
  [string[]]$Lock = @('betterdungeons'),
  [int]$Radius = 8,
  [string]$Memory,
  [string[]]$JvmArgs = @()
)
$ErrorActionPreference = 'Stop'
if (-not $Memory) { $Memory = if ($Instance) { '6G' } else { '3G' } }
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "pt-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\pairs-test\$Name"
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
function Wait-File([string]$file, [int]$minutes) {
  $deadline = (Get-Date).AddMinutes($minutes)
  while (-not (Test-Path -LiteralPath $file)) {
    if ((Get-Date) -gt $deadline) { throw "timed out waiting for $file" }
    Start-Sleep -Seconds 2
  }
  Start-Sleep -Milliseconds 500
}
# What a pairs report says, as numbers: the pairs out of balance, and what is left open.
function Read-Pairs([string]$text) {
  $o = [ordered]@{ text = $text; unbalanced = ''; structure = 0; frames = -1; notes = -1; atTick = -1; layoutOver = -1; replaced = -1; deepest = -1 }
  if ($text -match 'unbalanced pairs: (.*?); scope frames') { $o.unbalanced = $Matches[1] }
  if ($text -match 'tryGenerateStructure\) \+(\d+)') { $o.structure = [int]$Matches[1] }
  if ($text -match 'scope frames: \d+ threads, deepest (\d+) of \d+, left open now (\d+)') { $o.deepest = [int]$Matches[1]; $o.frames = [int]$Matches[2] }
  if ($text -match 'found open at a server tick (\d+)') { $o.atTick = [int]$Matches[1] }
  if ($text -match 'layout notes set over one left behind (\d+)') { $o.layoutOver = [int]$Matches[1] }
  if ($text -match 'working-for notes: \d+ threads, deepest \d+ of \d+, left open now (\d+)') { $o.notes = [int]$Matches[1] }
  if ($text -match 'placements found left behind (\d+)') { $o.replaced = [int]$Matches[1] }
  [pscustomobject]$o
}

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
Write-Output '== our mods (divine_stage first: the others compile against it)'
$stageJar = Build 'divine_stage'
$unlocksJar = Build 'divine_unlocks'
$worldgenJar = Build 'divine_worldgen'
$patchesJar = Build 'divine_patches'
$toolsJar = Build 'divine_tools'

# the design: -Lock behind a stage nothing opens but our command; the copies, in place before the world is made
$design = Join-Path $runDir 'design.yaml'
$opens = ($Lock | ForEach-Object { $_ }) -join ', '
[IO.File]::WriteAllText($design, "# tools\pairs-test.ps1: its locks`nacts:`n  - id: act1`n    name: `"Pairs (test)`"`n    stages:`n      - id: test`n        name: `"Test`"`n        opens: [$opens]`n", $utf8)
$gen = Join-Path $runDir 'generated'
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $design $gen }
if ($r.Code -ne 0) { throw "the test design has errors:`n$($r.Out)" }
$worldgenCfg = Join-Path $runDir 'divine_worldgen.json'
$cfg = [ordered]@{ dimensions = @{}; copies = @([ordered]@{ id = 'plain'; allow = @() }, [ordered]@{ id = 'allowed'; allow = @($Allow) }) }
[IO.File]::WriteAllText($worldgenCfg, ($cfg | ConvertTo-Json -Depth 6), $utf8)

$bootArgs = @{ Name = $srvName; ExtraMods = @($stageJar, $unlocksJar, $worldgenJar, $patchesJar, $toolsJar); ExtraConfig = @((Join-Path $gen 'config\divine_stage.json'), $worldgenCfg); KeepRunning = $true; Memory = $Memory; TimeoutSec = 1800 }
if ($JvmArgs.Count) { $bootArgs.JvmArgs = $JvmArgs }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $sidesOut = Join-Path $runDir 'sides'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $bootArgs.ModsFrom = Join-Path $inst 'mods'
  $bootArgs.ConfigFrom = $inst
  $bootArgs.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $serverDesc = "the mods of ``$(Split-Path -Leaf $inst)`` but its client-only ones and its structure-spacing mods (T-20), with its settings, and our mods"
} elseif ($Mods) {
  $bootArgs.ModsFrom = (Resolve-Path -LiteralPath $Mods).Path
  $jars = @(Get-ChildItem -LiteralPath $bootArgs.ModsFrom -Filter *.jar -File | ForEach-Object { $_.Name })
  $serverDesc = "vanilla 1.20.1 with $($jars.Count) jars ($(($jars | ForEach-Object { '`' + $_ + '`' }) -join ', ')) and our mods"
} else {
  $noMods = Join-Path $runDir 'no-mods'
  New-Item -ItemType Directory -Force -Path $noMods | Out-Null
  $bootArgs.ModsFrom = $noMods
  $serverDesc = 'vanilla 1.20.1 with our mods only'
}
Write-Output "== the server: $serverDesc"
$t0 = Get-Date
$r = Invoke-Native { & $server @bootArgs }
Write-Output ($r.Out -split "`n" | Select-Object -First 3)
if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw 'the server did not boot' }
$outDir = Join-Path $srvDir 'divine_worldgen'
Get-ChildItem -LiteralPath $outDir -Filter 'survey-*.json' -File -ErrorAction SilentlyContinue | Remove-Item -Force

$fails = New-Object System.Collections.Generic.List[string]
$reports = [ordered]@{}
try {
  $reports['after the spawn area'] = Read-Pairs (Send 'divineworldgen pairs')
  $lands = @(
    @('land-overworld', "divineworldgen survey land-overworld 3000 3000 $Radius"),
    @('land-allowed', "execute in divine_worldgen:allowed run divineworldgen survey land-allowed 3000 3000 $Radius"),
    @('land-plain', "execute in divine_worldgen:plain run divineworldgen survey land-plain 3000 3000 $Radius"))
  foreach ($l in $lands) {
    $t = Get-Date
    Write-Output "   $(Send $l[1])"
    Wait-File (Join-Path $outDir "survey-$($l[0]).json") 60
    Write-Output ("   {0}: generated in {1:N0} s" -f $l[0], ((Get-Date) - $t).TotalSeconds)
  }
  Write-Output "   $(Send 'divine stage unlock test')"
  $t = Get-Date
  Write-Output "   $(Send "divineworldgen survey land-open -3000 3000 $Radius")"
  Wait-File (Join-Path $outDir 'survey-land-open.json') 60
  Write-Output ("   land-open: generated in {0:N0} s" -f ((Get-Date) - $t).TotalSeconds)
  # nothing generates: the chunks around the surveyed land finish on their own; wait, then read twice
  Start-Sleep -Seconds 20
  $first = Read-Pairs (Send 'divineworldgen pairs')
  Start-Sleep -Seconds 10
  $quiet = Read-Pairs (Send 'divineworldgen pairs')
  $reports['after the land, nothing generating'] = $quiet
  if ($first.frames -ne $quiet.frames -or $first.structure -ne $quiet.structure) { $fails.Add("the report still moved between two reads 10 s apart (frames left $($first.frames) then $($quiet.frames)): something was still generating") }
  if ($quiet.frames -lt 0 -or $quiet.notes -lt 0) { $fails.Add('the pairs report could not be read: ' + $quiet.text) }
  if ($quiet.unbalanced -ne 'none') { $fails.Add("pairs out of balance: $($quiet.unbalanced)") }
  if ($quiet.frames -ne 0) { $fails.Add("$($quiet.frames) scope frame(s) left open on worker threads (the deepest stack: $($quiet.deepest))") }
  if ($quiet.notes -ne 0) { $fails.Add("$($quiet.notes) working-for note(s) left open") }
  if ($quiet.atTick -ne 0) { $fails.Add("$($quiet.atTick) scope frame(s) found open at a server tick") }
  if ($quiet.layoutOver -ne 0) { $fails.Add("a layout note was set over one left behind $($quiet.layoutOver) time(s)") }
  if ($quiet.replaced -ne 0) { $fails.Add("a placement was found left behind $($quiet.replaced) time(s)") }
  # the negative control: one of each left open on purpose must show
  $planted = Send 'testkit plant unended'
  Write-Output "   $planted"
  $control = Read-Pairs (Send 'divineworldgen pairs')
  $reports['after the planted notes (the negative control)'] = $control
  # the planted note shows as one more left open, or, on a thread whose last placement never ended, as one more found left behind
  $seenNote = ($control.notes -eq $quiet.notes + 1) -or ($control.replaced -eq $quiet.replaced + 1)
  $seen = ($control.structure -eq $quiet.structure + 1) -and ($control.frames -eq $quiet.frames + 1) -and $seenNote
  if (-not $seen) { $fails.Add("the negative control was not seen: after planting one unended start, frame and note the report went from +$($quiet.structure) / $($quiet.frames) / $($quiet.notes) to +$($control.structure) / $($control.frames) / $($control.notes) (placements found left behind $($quiet.replaced) to $($control.replaced))") }
} finally {
  & $server -Name $srvName -Stop | Out-Null
}
$elapsed = ((Get-Date) - $t0).TotalSeconds

$tick = [char]0x60
$L = New-Object System.Collections.Generic.List[string]
$L.Add("# Paired hooks: $Name"); $L.Add('')
$L.Add("Generated by ${tick}tools\pairs-test.ps1${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Server: $serverDesc. Two overworld copies (${tick}plain${tick} allowing nothing, ${tick}allowed${tick} allowing $(($Allow | ForEach-Object { "$tick$_$tick" }) -join ', ')); $(($Lock | ForEach-Object { "$tick$_$tick" }) -join ', ') locked behind a stage, opened before the last square. $((2 * $Radius + 1) * (2 * $Radius + 1)) chunks generated around (3000, 3000) in the overworld and in each copy, and around (-3000, 3000) in the overworld after the stage; $([int]$elapsed) s in all.")
$L.Add('')
$L.Add("Every hook that opens a note at a method's start and closes it at the method's end counts both (${tick}/divineworldgen pairs${tick}); with nothing generating, every pair's starts must equal its ends and no thread may have anything left open. The negative control leaves one start, one scope frame and one working-for note open on purpose: the report must show exactly that.")
$L.Add('')
$L.Add('| read | pairs out of balance | scope frames left (deepest stack) | working-for notes left | placements found left behind | layout notes set over one left |')
$L.Add('|---|---|---:|---:|---:|---:|')
foreach ($k in $reports.Keys) { $p = $reports[$k]; $L.Add("| $k | $($p.unbalanced) | $($p.frames) ($($p.deepest)) | $($p.notes) | $($p.replaced) | $($p.layoutOver) |") }
$L.Add('')
$L.Add("Result: **$(if ($fails.Count) { 'FAIL' } else { 'PASS' })**. $(if ($fails.Count) { ($fails -join '; ') + '.' } else { 'Every pair is balanced, nothing is left open on any thread, and the planted notes were seen.' })")
$L.Add('')
$L.Add('The reports in full:'); $L.Add('')
foreach ($k in $reports.Keys) { $L.Add("- **${k}:** $($reports[$k].text)") }
$out = Join-Path $ws 'analysis\worldgen'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$report = Join-Path $out "pairs-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Write-Output "== $(if ($fails.Count) { 'FAIL' } else { 'PASS' }): $report"
foreach ($f in $fails) { Write-Output "   $f" }
exit $(if ($fails.Count) { 1 } else { 0 })
