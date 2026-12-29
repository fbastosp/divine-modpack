<#
.SYNOPSIS
  The overlap scan: which mods hook the same game methods as our mods (C-17, C-19; mod intake).
.DESCRIPTION
  Reads the hooks (mixins) of our four shipping mods from their built jars, and those of every jar in -Mods (a folder,
  or jars), and lists each game method both sides hook, with the kind of each hook (@Inject, @Redirect, @Overwrite,
  MixinExtras' injectors), where it sits and whether it can cancel, and what the pair means: two hooks that each own
  the same call can't both apply; a mod replacing a whole method removes what we hook in it; a hook that leaves a
  method early skips what comes later; everything else chains. It also lists every game method our mods hook.
  Names are compared as the game runs them (each jar's refmap is read), so a readable name and a runtime name
  (m_123_) meet. The work is done by tools\HookScan.java (ASM from the test server's own libraries).
  Report: -Out (default analysis\hook-overlaps.md). Exit 0 = no overlap of a kind that clashes, 1 = some.
  Run it at intake for a mod's jars, and for the whole pack when the mod list or one of our hooks changes.
.EXAMPLE
  tools\hook-scan.ps1 -Mods "..\Eyes of Divine (Copy)\mods"
.EXAMPLE
  tools\hook-scan.ps1 -Mods .cache\eval\batch1\mods -Out analysis\hook-overlaps-batch1.md
#>
param(
  [Parameter(Mandatory = $true)][string[]]$Mods,
  [string]$Out,
  [string]$Targets   # also write, to this file, the other mods' classes our hooks go into and the jar holding each (for tools\hooked-boot.ps1)
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Out) { $Out = Join-Path $ws 'analysis\hook-overlaps.md' }
$libs = Join-Path $ws '.cache\servers\base-forge-1.20.1-47.4.28\libraries\org\ow2\asm'
$cp = @((Join-Path $libs 'asm\9.6\asm-9.6.jar'), (Join-Path $libs 'asm-tree\9.6\asm-tree-9.6.jar'))
foreach ($j in $cp) { if (-not (Test-Path -LiteralPath $j)) { throw "ASM is missing ($j): tools\setup.ps1 installs the test server's libraries" } }

$ours = @()
foreach ($m in 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches') {
  $jar = Get-ChildItem -LiteralPath (Join-Path $ws '.cache\mods-build') -Filter "$m-*.jar" -File -ErrorAction SilentlyContinue | Sort-Object LastWriteTime | Select-Object -Last 1
  if (-not $jar) {
    $built = & (Join-Path $PSScriptRoot 'build-mod.ps1') $m | Select-Object -Last 1
    if (-not $built -or -not (Test-Path -LiteralPath $built)) { throw "could not build $m" }
    $jar = Get-Item -LiteralPath $built
  }
  $ours += $jar.FullName
}
$theirs = @($Mods | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$targetArgs = if ($Targets) { @('--targets', $Targets) } else { @() }
$javaArgs = @('-cp', ($cp -join ';'), (Join-Path $PSScriptRoot 'HookScan.java'), $Out) + $targetArgs + @('--ours') + $ours + @('--mods') + $theirs
& java @javaArgs
exit $LASTEXITCODE
