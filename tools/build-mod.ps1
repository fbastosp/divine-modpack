<#
.SYNOPSIS
  Build one of our Forge mods in mods-src\, or several, with the portable Gradle from tools\setup.ps1.
.DESCRIPTION
  Every Gradle and ForgeGradle cache lives in .cache\gradle-home (never %USERPROFILE%\.gradle: we write only inside this folder).
  The first build of a fresh cache sets up Minecraft for ForgeGradle (download, decompile, patch, recompile):
  expect several minutes. Later builds take seconds. The reobfuscated jar is copied to .cache\mods-build\.
  Several at once: divine_stage first when it is among them (the others compile against its jar), then the rest side by
  side, -AtOnce at a time (each takes about 1 GB of memory while it builds). Each runs its unit tests, as alone. The jars
  come out in the order asked. One that fails stops the whole, once the others are done.
  A mod whose files are the same as at its last good build (and divine_stage's jar, for the others) isn't built again: its jar
  is there and its unit tests passed. -Force builds it all the same.
.EXAMPLE
  tools\build-mod.ps1 divine_tools              # -> .cache\mods-build\divine_tools-1.1.0.jar
  tools\build-mod.ps1 divine_tools -Tasks clean,build
  tools\build-mod.ps1 divine_stage,divine_scaling,divine_tools
#>
param(
  [Parameter(Mandatory, Position = 0)][string[]]$Project,
  [string[]]$Tasks = @('build'),
  [int]$AtOnce = 3,
  [switch]$Force
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$gradle = Join-Path $ws '.cache\toolchain\gradle-8.8\bin\gradle.bat'
if (-not (Test-Path -LiteralPath $gradle)) { throw 'Gradle missing - run tools\setup.ps1' }
$env:GRADLE_USER_HOME = Join-Path $ws '.cache\gradle-home'
$out = Join-Path $ws '.cache\mods-build'
New-Item -ItemType Directory -Force -Path $out | Out-Null

function Get-Dir([string]$p) {
  $dir = if (Test-Path -LiteralPath (Join-Path $ws "mods-src\$p")) { Join-Path $ws "mods-src\$p" } else { (Resolve-Path -LiteralPath $p).Path }
  if (-not (Test-Path -LiteralPath (Join-Path $dir 'build.gradle'))) { throw "no build.gradle in $dir" }
  $dir
}
# What a mod is built from, in one line: every file's own fingerprint, and the jar of divine_stage that the others compile against
function Get-Print([string]$dir) {
  $files = @(Get-ChildItem -LiteralPath (Join-Path $dir 'src') -Recurse -File) + @(Get-ChildItem -LiteralPath $dir -File | Where-Object { $_.Extension -in '.gradle', '.properties' })
  if ((Split-Path -Leaf $dir) -ne 'divine_stage') { $files += @(Get-ChildItem -LiteralPath $out -Filter 'divine_stage-*.jar' -File) }
  $sha = [Security.Cryptography.SHA1]::Create()
  $all = foreach ($f in ($files | Sort-Object FullName)) { "$($f.FullName.Substring($ws.Length)) $([BitConverter]::ToString($sha.ComputeHash([IO.File]::ReadAllBytes($f.FullName))))" }
  [BitConverter]::ToString($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes(($all -join "`n")))) -replace '-', ''
}
# The jars of a mod's last good build, if nothing it is built from has changed since; else nothing
function Get-Same([string]$dir) {
  $note = Join-Path $out "$(Split-Path -Leaf $dir)-built.txt"
  if ($Force -or ($Tasks -join ',') -ne 'build' -or -not (Test-Path -LiteralPath $note)) { return }
  $was = @(Get-Content -LiteralPath $note -Encoding UTF8)
  if ($was.Count -lt 2 -or $was[0] -ne (Get-Print $dir)) { return }
  $jars = @($was[1..($was.Count - 1)])
  if (@($jars | Where-Object { -not (Test-Path -LiteralPath $_) }).Count) { return }
  $jars
}
# Starts one build; its output goes to .cache\mods-build\<mod>-build.log
function Start-Build([string]$dir) {
  $same = @(Get-Same $dir)
  if ($same) { $script:made[$dir] = $same; return }
  $log = Join-Path $out "$(Split-Path -Leaf $dir)-build.log"
  $line = "`"`"$gradle`" -p `"$dir`" --no-daemon --console=plain $($Tasks -join ' ') > `"$log`" 2>&1`""
  $psi = New-Object Diagnostics.ProcessStartInfo
  $psi.FileName = 'cmd.exe'; $psi.Arguments = "/d /s /c $line"; $psi.UseShellExecute = $false; $psi.CreateNoWindow = $true
  @{ Dir = $dir; Log = $log; Print = (Get-Print $dir); Process = [Diagnostics.Process]::Start($psi) }   # as it was when the build began
}
# Waits for some builds, copies each one's jars and says what failed
function Complete-Builds($builds) {
  $failed = @()
  foreach ($b in @($builds | Where-Object { $_ })) {
    $b.Process.WaitForExit()
    if ($b.Process.ExitCode -ne 0) {
      Get-Content -LiteralPath $b.Log | Select-String -Pattern 'error:|FAILED|What went wrong' -Context 0, 4 | Select-Object -First 30 | ForEach-Object { "$_" }
      $failed += "gradle failed (exit $($b.Process.ExitCode)) - full log: $($b.Log)"
      continue
    }
    foreach ($j in @(Get-ChildItem -LiteralPath (Join-Path $b.Dir 'build\libs') -Filter *.jar -File | Where-Object { $_.Name -notmatch '-(sources|slim|dev)\.jar$' })) {
      Copy-Item -LiteralPath $j.FullName -Destination $out -Force
      $script:made[$b.Dir] = @($script:made[$b.Dir] | Where-Object { $_ }) + (Join-Path $out $j.Name)
    }
    if (($Tasks -join ',') -eq 'build') { [IO.File]::WriteAllLines((Join-Path $out "$(Split-Path -Leaf $b.Dir)-built.txt"), [string[]](@($b.Print) + $script:made[$b.Dir])) }
  }
  if ($failed) { throw ($failed -join "`n") }
}

$dirs = @($Project | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { Get-Dir $_.Trim() })
$made = @{}
$first = @($dirs | Where-Object { (Split-Path -Leaf $_) -eq 'divine_stage' })
$rest = @($dirs | Where-Object { (Split-Path -Leaf $_) -ne 'divine_stage' })
if ($first) { Complete-Builds @(Start-Build $first[0]) }
for ($i = 0; $i -lt $rest.Count; $i += $AtOnce) {
  $now = @(foreach ($d in $rest[$i..([Math]::Min($i + $AtOnce, $rest.Count) - 1)]) { Start-Build $d })
  Complete-Builds $now
}
# one asked alone gives every jar it holds (an old version's too, the newest last by name); of several, the one just made each
if ($dirs.Count -eq 1) { $made[$dirs[0]] } else { foreach ($d in $dirs) { $made[$d] | Sort-Object { (Get-Item -LiteralPath (Join-Path $d "build\libs\$(Split-Path -Leaf $_)")).LastWriteTime } | Select-Object -Last 1 } }
exit 0   # said out loud: our tools read $LASTEXITCODE after it, and no native command of ours has set it
