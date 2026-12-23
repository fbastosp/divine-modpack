<#
.SYNOPSIS
  Build one of our Forge mods in mods-src\ with the portable Gradle from tools\setup.ps1.
.DESCRIPTION
  Every Gradle and ForgeGradle cache lives in .cache\gradle-home (never %USERPROFILE%\.gradle: we write only inside this folder).
  The first build of a fresh cache sets up Minecraft for ForgeGradle (download, decompile, patch, recompile):
  expect several minutes. Later builds take seconds. The reobfuscated jar is copied to .cache\mods-build\.
.EXAMPLE
  tools\build-mod.ps1 divine_tools              # -> .cache\mods-build\divine_tools-1.1.0.jar
  tools\build-mod.ps1 divine_tools -Tasks clean,build
#>
param(
  [Parameter(Mandatory, Position = 0)][string]$Project,
  [string[]]$Tasks = @('build')
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$gradle = Join-Path $ws '.cache\toolchain\gradle-8.8\bin\gradle.bat'
if (-not (Test-Path -LiteralPath $gradle)) { throw 'Gradle missing - run tools\setup.ps1' }
$dir = if (Test-Path -LiteralPath (Join-Path $ws "mods-src\$Project")) { Join-Path $ws "mods-src\$Project" } else { (Resolve-Path -LiteralPath $Project).Path }
if (-not (Test-Path -LiteralPath (Join-Path $dir 'build.gradle'))) { throw "no build.gradle in $dir" }

$env:GRADLE_USER_HOME = Join-Path $ws '.cache\gradle-home'
$log = Join-Path $ws ".cache\mods-build\$(Split-Path -Leaf $dir)-build.log"
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $log) | Out-Null
$old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
try { & $gradle -p $dir --no-daemon --console=plain @Tasks *> $log; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
if ($code -ne 0) {
  Get-Content -LiteralPath $log | Select-String -Pattern 'error:|FAILED|What went wrong' -Context 0, 4 | Select-Object -First 30 | ForEach-Object { "$_" }
  throw "gradle failed (exit $code) - full log: $log"
}
$jars = @(Get-ChildItem -LiteralPath (Join-Path $dir 'build\libs') -Filter *.jar -File | Where-Object { $_.Name -notmatch '-(sources|slim|dev)\.jar$' })
foreach ($j in $jars) { Copy-Item -LiteralPath $j.FullName -Destination (Split-Path -Parent $log) -Force; Write-Output (Join-Path (Split-Path -Parent $log) $j.Name) }
