<#
.SYNOPSIS
  Static content atlas of a mods folder: bosses, mobs, dimensions, biomes, structures (+ spacing), gear,
  advancements, licenses. Reads jars in place - nothing is extracted.
.EXAMPLE
  tools\scan.ps1 -Mods "C:\path\to\instance\mods"            # -> analysis\atlas.md + atlas.json
  tools\scan.ps1 -Mods ".cache\servers\test\mods" -Out analysis\foundation
#>
param(
  [Parameter(Mandatory)][string]$Mods,
  [string]$Out
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Out) { $Out = Join-Path $ws 'analysis' }
& java -Xmx4g (Join-Path $PSScriptRoot 'ModScan.java') (Resolve-Path -LiteralPath $Mods).Path $Out
if ($LASTEXITCODE -ne 0) { throw "ModScan failed ($LASTEXITCODE)" }
