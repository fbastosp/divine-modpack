<#
.SYNOPSIS
  Turn the progression design file into what the game reads (D-014, D-015).
.DESCRIPTION
  Runs tools\Progression.java on a design file (YAML; the format is in that file's header) and writes
    <Out>\config\divine_stage.json    the stages, what opens them and what belongs to each, read by divine_stage (D-040)
    <Out>\config\divine_unlocks.json  how loot changes as stages open, read by divine_unlocks (D-043)
    <Out>\config\divine_worldgen.json how spawns, structures and features change as stages open, read by divine_worldgen (step 6)
    <Out>\map.md                      a picture of the stages (Mermaid)
  The design is checked first: a wrong id, a stage that requires one that doesn't exist, stages that require each
  other in a circle, an unknown trigger, or a loot change or a rate it can't read stop the run with exit code 1 and
  nothing written.
  Defaults: the design docs\progression\progression.yaml, the output .cache\progression\out. Nothing is written
  into pack\ unless -Out says so.
.EXAMPLE
  tools\progression.ps1 -Design docs\progression\test-design.yaml -Out .cache\progression\test
#>
param(
  [string]$Design,
  [string]$Out
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Design) { $Design = Join-Path $ws 'docs\progression\progression.yaml' }
if (-not $Out) { $Out = Join-Path $ws '.cache\progression\out' }
if (-not (Test-Path -LiteralPath $Design)) { throw "no design file at $Design" }
$old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
try { $lines = & java (Join-Path $PSScriptRoot 'Progression.java') $Design $Out 2>&1; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
$lines | ForEach-Object { "$_" }
exit $code
