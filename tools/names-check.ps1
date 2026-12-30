<#
.SYNOPSIS
  Searches the code of our five shipping mods for other mods' names outside their compat\ and fixes\ folders (D-050:
  "a search proves it").

.DESCRIPTION
  Collects every mod id from the jars in -Mods (META-INF/mods.toml), adds the libraries our code is known to deal with,
  and looks for each id as a whole word in the Java, JSON and TOML files of divine_stage, divine_unlocks,
  divine_worldgen, divine_scaling and divine_patches, leaving out their compat\ and fixes\ folders. Each line found is sorted as a
  comment (a line that starts with *, /* or //, or a match after //), as quoted text (inside a string: a help text, a
  log line) or as code (anything else), for a person to judge: a comment or a text that uses a mod as an example is
  allowed; code that names a mod belongs in that mod's folder. Ids that are also plain words (configured, for one)
  show up as comments or text.
  Writes the list to -Out (default analysis\names-check.md) and prints the counts. Exit 0 when no line of code
  names a mod, 1 otherwise.

.EXAMPLE
  tools\names-check.ps1 -Mods "..\Eyes of Divine (Copy)\mods"
#>
param(
  [string]$Mods,
  [string]$Out
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Out) { $Out = Join-Path $ws 'analysis\names-check.md' }
Add-Type -AssemblyName System.IO.Compression.FileSystem

$ids = New-Object 'System.Collections.Generic.SortedSet[string]'
if ($Mods) {
  foreach ($jar in Get-ChildItem -LiteralPath $Mods -Filter *.jar) {
    try { $z = [IO.Compression.ZipFile]::OpenRead($jar.FullName) } catch { continue }
    try {
      $e = $z.GetEntry('META-INF/mods.toml')
      if ($e) {
        $r = New-Object IO.StreamReader($e.Open()); $t = $r.ReadToEnd(); $r.Dispose()
        foreach ($m in [regex]::Matches($t, '(?m)^\s*modId\s*=\s*"([^"]+)"')) { [void]$ids.Add($m.Groups[1].Value) }
      }
    } finally { $z.Dispose() }
  }
}
# the libraries and viewers our code is known to deal with, whether or not -Mods has them
foreach ($x in @('jei', 'emi', 'rei', 'mezz', 'terrablender', 'blueprint', 'cpapireforged', 'customportalapi', 'tectonic', 'terralith',
                 'zeta', 'quark', 'chaospersists', 'lithostitched', 'structurify', 'sparsestructures', 'galosphere', 'environmental',
                 'biomeswevegone', 'betteroceanmonuments', 'betterstrongholds', 'bettermineshafts', 'betterdeserttemples',
                 'betterjungletemples', 'betterwitchhuts', 'betterfortresses')) { [void]$ids.Add($x) }
# ours, the game's, and ids that are plain words our code uses as such (the Configured mod's id: a variable "configured")
$skip = @('minecraft', 'forge', 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches', 'divine_tools', 'configured')

$files = foreach ($m in @('divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches')) {
  $src = Join-Path $ws "mods-src\$m\src\main"
  Get-ChildItem -LiteralPath $src -Recurse -File -Include *.java, *.json, *.toml | Where-Object { $_.FullName -notmatch '\\(compat|fixes)\\' }
}
$code = New-Object Collections.Generic.List[string]
$texts = New-Object Collections.Generic.List[string]
$comments = New-Object Collections.Generic.List[string]
# any of them at all: asked once a line, so that only the few lines with one are gone through id by id
$any = New-Object Text.RegularExpressions.Regex ('(?<![A-Za-z0-9_])(?:' + (($ids | Where-Object { $skip -notcontains $_ -and $_.Length -ge 3 } | ForEach-Object { [regex]::Escape($_) }) -join '|') + ')(?![A-Za-z0-9_])'), 'IgnoreCase'
foreach ($f in $files) {
  $rel = $f.FullName.Substring($ws.Length + 1)
  $n = 0
  foreach ($line in [IO.File]::ReadAllLines($f.FullName)) {
    $n++
    if (-not $any.IsMatch($line)) { continue }
    $t = $line.Trim()
    foreach ($id in $ids) {
      if ($skip -contains $id -or $id.Length -lt 3) { continue }
      $m = [regex]::Match($line, '(?i)(?<![A-Za-z0-9_])' + [regex]::Escape($id) + '(?![A-Za-z0-9_])')
      if (-not $m.Success) { continue }
      $slash = $line.IndexOf('//')
      $isComment = $t.StartsWith('*') -or $t.StartsWith('/*') -or $t.StartsWith('//') -or ($slash -ge 0 -and $slash -lt $m.Index)
      # inside a string literal: an odd number of unescaped quotes before the match (a help text, a log line)
      $before = [regex]::Matches($line.Substring(0, $m.Index), '(?<!\\)"')
      $isText = $false
      if (-not $isComment -and ($before.Count % 2 -eq 1) -and $f.Extension -eq '.java') {
        # the string it sits in counts as text when it reads like one (has a space); a bare id in quotes is code
        $start = $before[$before.Count - 1].Index
        $after = [regex]::Match($line.Substring($m.Index), '(?<!\\)"')
        $end = if ($after.Success) { $m.Index + $after.Index } else { $line.Length }
        $isText = $line.Substring($start, $end - $start).Contains(' ')
      }
      $entry = "| ``$id`` | ``$($rel):$n`` | $($t.Replace('|', '\|').Substring(0, [Math]::Min(160, $t.Length))) |"
      if ($isComment) { $comments.Add($entry) } elseif ($isText) { $texts.Add($entry) } else { $code.Add($entry) }
    }
  }
}
$L = New-Object Collections.Generic.List[string]
$tick = [char]96
$L.Add('# Other mods named in our shipping mods'' code'); $L.Add('')
$L.Add("Generated by ${tick}tools\names-check.ps1${tick} on $(Get-Date -Format 'yyyy-MM-dd HH:mm'): $($ids.Count) mod ids, $($files.Count) files of ${tick}divine_stage${tick}, ${tick}divine_unlocks${tick}, ${tick}divine_worldgen${tick}, ${tick}divine_scaling${tick} and ${tick}divine_patches${tick} outside their ${tick}compat${tick} and ${tick}fixes${tick} folders (D-050). Code that names a mod belongs in that mod's folder; a comment or a help text using one as an example is allowed.")
$L.Add(''); $L.Add("## Code ($($code.Count)): must be none"); $L.Add('')
if ($code.Count) { $L.Add('| Id | Where | Line |'); $L.Add('|---|---|---|'); $code | ForEach-Object { $L.Add($_) } } else { $L.Add('None.') }
$L.Add(''); $L.Add("## Text in quotes ($($texts.Count)): help texts and log lines, a mod as an example only"); $L.Add('')
if ($texts.Count) { $L.Add('| Id | Where | Line |'); $L.Add('|---|---|---|'); $texts | ForEach-Object { $L.Add($_) } } else { $L.Add('None.') }
$L.Add(''); $L.Add("## Comments ($($comments.Count))"); $L.Add('')
if ($comments.Count) { $L.Add('| Id | Where | Line |'); $L.Add('|---|---|---|'); $comments | ForEach-Object { $L.Add($_) } } else { $L.Add('None.') }
[IO.File]::WriteAllLines($Out, $L, (New-Object Text.UTF8Encoding($false)))
Write-Output "$($ids.Count) mod ids, $($files.Count) files: $($code.Count) in code, $($texts.Count) in quoted text, $($comments.Count) in comments -> $Out"
if ($code.Count) { exit 1 } else { exit 0 }
