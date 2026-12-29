<#
.SYNOPSIS
  The four tests a content mod gets at its intake (.claude\skills\intake\content-mods.md), one after another, on the
  files tools\intake.ps1 fetched for it.
.DESCRIPTION
  strength  how strong its creatures, bosses and gear are, what its bosses drop and what that makes
            (tools\balance.ps1): analysis\balance\<mod id>\
  land      behind a stage: none of its blocks, creatures or places in new land; once open: there. The same land in an
            overworld copy that allows it, none of it in an overworld that leaves it out (tools\worldgen-compat.ps1):
            its row in analysis\worldgen\compat-matrix.md
  items     behind a stage: none of its things in loot, drops, trades or enchanting; once open: all of them
            (tools\absence-test.ps1): analysis\core\<mod id>-intake.md
  advancements  behind a stage: no tab, no pop-up, no chat line of its, even with all of them earned; once open: all
            there (tools\advancements-test.ps1): analysis\core\advancements-<mod id>.md
  One test server at a time, so the four take a while: run it in the background.

  Boots nothing before the malware check (S-03): tools\intake.ps1 writes the word in the batch when it is told, and this
  asks for it. A test that fails or stops doesn't keep the next one from running; what each one printed is in
  .cache\eval\<Batch>\test-<name>.log. Exit 0 = every test ran and found nothing; 1 = read what it says at the end.
.EXAMPLE
  tools\content-tests.ps1 -Batch born-in-chaos
  tools\content-tests.ps1 -Batch hostiles -Mod alexsmobs -Only land,items
#>
param(
  [Parameter(Mandatory)][string]$Batch,
  [string]$Mod,                                         # its mod id; left out: the batch's one mod that adds content
  [string[]]$Only = @('strength', 'land', 'items', 'advancements'),
  [string]$Memory = '4G'
)
$ErrorActionPreference = 'Stop'
$ws   = Split-Path -Parent $PSScriptRoot
$root = Join-Path $ws ".cache\eval\$Batch"
$Only = @($Only | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
foreach ($o in $Only) { if ($o -notin @('strength', 'land', 'items', 'advancements')) { throw "no test called '$o': strength, land, items, advancements" } }

$infoFile = Join-Path $root 'intake.json'
if (-not (Test-Path -LiteralPath $infoFile)) { throw "no batch '$Batch' in .cache\eval: tools\intake.ps1 comes first" }
$info = Get-Content -LiteralPath $infoFile -Raw -Encoding UTF8 | ConvertFrom-Json
if ("$($info.safetyChecked)" -notmatch '^pass') { throw 'nothing is booted: the malware check comes first (S-03). tools\intake.ps1 again, with -SafetyChecked "passed, <date>"' }
if (-not $Mod) {
  $ids = @($info.content | Where-Object { $_ })
  if ($ids.Count -ne 1) { throw "which mod? -Mod <id>; the batch's mods that add content: $(if ($ids.Count) { $ids -join ', ' } else { 'none' })" }
  $Mod = $ids[0]
}
$pack = Join-Path $root 'pack'
$inst = Join-Path $root 'instance'
$summary = New-Object Collections.Generic.List[string]
$bad = 0

function Get-LandVerdict {
  # the land test has no exit code of its own: its verdict is the mod's row in the table
  $table = Get-Content -LiteralPath (Join-Path $ws 'analysis\worldgen\compat-matrix.md') -Encoding UTF8
  $row = @($table | Where-Object { $_ -like "| $Mod |*" })[0]
  if (-not $row) { return $null }
  $cells = @($row.Trim('|') -split '\|' | ForEach-Object { $_.Trim() })
  [pscustomobject]@{ Verdict = $cells[-1] -replace '\*', ''; Lock = $cells[5]; Note = (@($table | Where-Object { $_ -like "- **$Mod**:*" })[0] -replace '^- \*\*[^*]+\*\*: ', '') }
}

foreach ($t in $Only) {
  $t0 = Get-Date
  Write-Output "== $t (started $(Get-Date -Format 'HH:mm'))"
  $code = 0; $stopped = ''
  try {
    $global:LASTEXITCODE = 0
    & {
      switch ($t) {
        'strength' { & (Join-Path $PSScriptRoot 'balance.ps1') -Name $Mod -Pack $pack -Memory $Memory }
        'land'     { & (Join-Path $PSScriptRoot 'worldgen-compat.ps1') -Instance $inst -Mods $Mod -Redo }
        'items'    { & (Join-Path $PSScriptRoot 'absence-test.ps1') -Instance $inst -Lock $Mod -Name $Mod -Label intake -Memory $Memory }
        'advancements' { & (Join-Path $PSScriptRoot 'advancements-test.ps1') -Instance $inst -Lock $Mod -Name $Mod -Memory $Memory }
      }
    } *>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath (Join-Path $root "test-$t.log") | ForEach-Object { "   $_" }
    $code = $LASTEXITCODE
  } catch { $stopped = "$($_.Exception.Message)" }
  $took = '{0:N0} min' -f [math]::Ceiling(((Get-Date) - $t0).TotalMinutes)
  $line = "${t}: "
  if ($stopped) { $line += "STOPPED: $stopped"; $bad++ }
  elseif ($t -eq 'strength') { $line += "measured; analysis\balance\$Mod (bosses.md, boss-loot.md, gear.md)" }
  elseif ($t -eq 'land') {
    $v = Get-LandVerdict
    if (-not $v) { $line += 'no result in analysis\worldgen\compat-matrix.md'; $bad++ }
    else { $line += "$($v.Verdict); $($v.Lock)$(if ($v.Note) { "; $($v.Note)" })"; if ($v.Verdict -notlike 'works*') { $bad++ } }
  }
  else {
    $report = if ($t -eq 'items') { "analysis\core\$Mod-intake.md" } else { "analysis\core\advancements-$Mod.md" }
    if ($code -eq 0) { $line += "passed; $report" } else { $line += "LOOK: $report"; $bad++ }
  }
  $summary.Add("$line ($took)")
  Write-Output "   $line ($took)"
}

# the items and the advancements test's servers are this run's own and nobody reuses them; the land test's holds the world it compares with
foreach ($srv in "abs-$Mod", "adv-$Mod" | ForEach-Object { Join-Path $ws ".cache\servers\$_" }) {
  if (-not $bad -and (Test-Path -LiteralPath $srv)) { Remove-Item -LiteralPath $srv -Recurse -Force }
}

Write-Output "== $Mod"
$summary | ForEach-Object { "   $_" }
exit $(if ($bad) { 1 } else { 0 })
