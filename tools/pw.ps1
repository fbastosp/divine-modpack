<#
.SYNOPSIS
  Run packwiz against pack\ (or another pack folder) with its cache and config kept inside .cache\.
  Every pack operation goes through this wrapper, so all sessions behave identically.
.EXAMPLE
  tools\pw.ps1 curseforge add https://www.curseforge.com/minecraft/mc-mods/jei -y
  tools\pw.ps1 modrinth add lootjs -y
  tools\pw.ps1 list
  tools\pw.ps1 -Pack .cache\eval\batch1\pack refresh
.NOTES
  No param() block on purpose: every argument is passed straight to packwiz, except a leading "-Pack <dir>".
#>
$ErrorActionPreference = 'Stop'
$ws  = Split-Path -Parent $PSScriptRoot
$exe = Join-Path $ws '.cache\toolchain\packwiz.exe'
if (-not (Test-Path -LiteralPath $exe)) { throw 'packwiz is not built - run tools\setup.ps1 -WithPackwiz' }
$rest = @($args)
$pack = Join-Path $ws 'pack'
if ($rest.Count -ge 2 -and $rest[0] -eq '-Pack') { $pack = $rest[1]; $rest = @($rest | Select-Object -Skip 2) }
$cfgDir = Join-Path $ws '.cache\packwiz'
New-Item -ItemType Directory -Force -Path $cfgDir | Out-Null
Push-Location (Resolve-Path -LiteralPath $pack).Path
try {
  & $exe --cache (Join-Path $cfgDir 'cache') --config (Join-Path $cfgDir 'packwiz.toml') @rest
  $code = $LASTEXITCODE
} finally { Pop-Location }
exit $code
