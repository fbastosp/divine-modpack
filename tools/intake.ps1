<#
.SYNOPSIS
  Mod intake (the intake skill, .claude/skills/intake) in one command: fetch mods + their dependencies into a scratch copy of the
  pack, map their content, decompile them, boot-test them, and write a report skeleton per mod.
.DESCRIPTION
  Accepts CurseForge or Modrinth links, or "cf:<slug>" / "mr:<slug>". Prefer links or slugs: a bare name
  triggers a search, and non-interactive mode picks the first hit. Nothing touches pack\; all work happens in
  .cache\eval\<Batch>\. Reports go to docs\mods\<slug>.md when that file doesn't exist yet; otherwise they're
  written to the batch folder so an existing review is never overwritten.

  Nothing is booted before its malware check (S-03, D-085: the intake skill, step 0). The first run fetches, maps and
  decompiles, and lists each file's page on Modgrade; once every file has passed (dependencies too), the same command
  with -SafetyChecked "passed, <date>" boots them, and the reports say so.

  A mod that adds content (creatures, places, worlds, more than a few items) is named as such: the content page of the
  intake skill applies to it (.claude\skills\intake\content-mods.md), and its three tests are one command more,
  tools\content-tests.ps1 -Batch <Batch>.
.EXAMPLE
  tools\intake.ps1 mr:history-stages -Batch history-stages
  tools\intake.ps1 mr:history-stages -Batch history-stages -SafetyChecked 'passed, 2026-12-23'
  tools\intake.ps1 https://www.curseforge.com/minecraft/mc-mods/alexs-mobs
  tools\intake.ps1 cf:born-in-chaos mr:lootjs -Batch hostiles -Commands 'forge tps','summon born_in_chaos_v1:lord_pumpkinhead'
#>
param(
  [Parameter(Mandatory, Position = 0)][string[]]$Mods,
  [string]$Batch = ('intake-' + (Get-Date -Format 'yyyyMMdd-HHmm')),
  [switch]$NoBoot,
  [switch]$NoDecompile,
  [string]$SafetyChecked = '',
  [string[]]$Commands = @('forge tps')
)
$ErrorActionPreference = 'Stop'
$ws       = Split-Path -Parent $PSScriptRoot
$tc       = Join-Path $ws '.cache\toolchain'
$root     = Join-Path $ws ".cache\eval\$Batch"
$evalPack = Join-Path $root 'pack'
$inst     = Join-Path $root 'instance'
$newJars  = Join-Path $root 'new-jars'
$utf8     = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  # PowerShell 5.1 turns native stderr into errors under 'Stop'; capture output and exit code instead.
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
# the reports are public: a folder of this PC is written from the repo's own folder on, without the account's name
function Hide-Folder($text) { "$text" -replace [regex]::Escape("$ws\"), '' }
function Join-Max($items, [int]$max) {
  $arr = @($items | Where-Object { $_ })
  if ($arr.Count -eq 0) { return '-' }
  if ($arr.Count -le $max) { return ($arr -join ', ') }
  return (($arr[0..($max - 1)] -join ', ') + ", ... (+$($arr.Count - $max))")
}
function Read-Meta([string]$path) {
  $t = Get-Content -LiteralPath $path -Raw
  $get = { param($k) if ($t -match "(?m)^$k\s*=\s*""([^""]*)""") { $Matches[1] } elseif ($t -match "(?m)^$k\s*=\s*(\d+)") { $Matches[1] } else { '' } }
  [pscustomobject]@{
    Slug = (Split-Path -Leaf $path) -replace '\.pw\.toml$', ''
    Name = & $get 'name'; File = & $get 'filename'; Side = & $get 'side'
    CfProject = & $get 'project-id'; CfFile = & $get 'file-id'; MrProject = & $get 'mod-id'; MrVersion = & $get 'version'
  }
}

# ---- 1. scratch copy of the pack -----------------------------------------------------------------
if (Test-Path -LiteralPath $root) { Remove-Item -LiteralPath $root -Recurse -Force }
New-Item -ItemType Directory -Force -Path $evalPack, $inst, $newJars | Out-Null
& robocopy (Join-Path $ws 'pack') $evalPack /E /NFL /NDL /NJH /NJS /NP | Out-Null
$metaDir = Join-Path $evalPack 'mods'
$before = @()
if (Test-Path -LiteralPath $metaDir) { $before = @(Get-ChildItem -LiteralPath $metaDir -Filter *.pw.toml -File | ForEach-Object { $_.Name }) }

# ---- 2. fetch (packwiz resolves required dependencies) -------------------------------------------
$requested = @()
foreach ($m in $Mods) {
  $src = 'curseforge'; $arg = $m
  if ($m -match 'modrinth\.com') { $src = 'modrinth' }
  elseif ($m -like 'mr:*') { $src = 'modrinth'; $arg = $m.Substring(3) }
  elseif ($m -like 'cf:*') { $arg = $m.Substring(3) }
  $requested += (($arg.TrimEnd('/') -split '/')[-1]).ToLower()
  Write-Output "== fetch ($src) $arg"
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'pw.ps1') -Pack $evalPack $src add $arg -y }
  ($r.Out -split "`n") | Where-Object { $_ -match 'successfully added|Dependencies found|already|not found|error|Error' } | ForEach-Object { "   $_" }
  if ($r.Code -ne 0) { throw "packwiz could not add $m :`n$($r.Out)" }
}
$added = @(Get-ChildItem -LiteralPath $metaDir -Filter *.pw.toml -File | Where-Object { $before -notcontains $_.Name })
if ($added.Count -eq 0) { throw 'nothing new was added (already in the pack?)' }
$meta = @($added | ForEach-Object { Read-Meta $_.FullName })

# ---- 3. download every file (both sides) ---------------------------------------------------------
Write-Output "== download $($meta.Count) mod(s)"
$packToml = Join-Path $evalPack 'pack.toml'
$piArgs = @('-jar', "`"$(Join-Path $tc 'packwiz-installer-bootstrap.jar')`"", '--bootstrap-no-update',
            '--bootstrap-main-jar', "`"$(Join-Path $tc 'packwiz-installer.jar')`"", '-g', '-s', 'both', ([Uri]$packToml).AbsoluteUri)
$pi = Start-Process -FilePath 'java' -ArgumentList $piArgs -WorkingDirectory $inst -RedirectStandardOutput (Join-Path $root 'install.out.log') -RedirectStandardError (Join-Path $root 'install.err.log') -NoNewWindow -Wait -PassThru
if ($pi.ExitCode -ne 0) { throw "packwiz-installer failed (exit $($pi.ExitCode)) - see $root\install.out.log" }
foreach ($a in $meta) {
  $jar = Join-Path $inst "mods\$($a.File)"
  if (Test-Path -LiteralPath $jar) { Copy-Item -LiteralPath $jar -Destination $newJars } else { Write-Output "   warning: $($a.File) was not downloaded" }
}

# ---- 4. content atlas of the new jars ------------------------------------------------------------
Write-Output '== content atlas'
$r = Invoke-Native { & java -Xmx4g (Join-Path $PSScriptRoot 'ModScan.java') $newJars $root }
if ($r.Code -ne 0) { throw "ModScan failed:`n$($r.Out)" }
$atlas = Get-Content -LiteralPath (Join-Path $root 'atlas.json') -Raw -Encoding UTF8 | ConvertFrom-Json

# which of the mods asked for add content: creatures, places, worlds, or more than a few things to hold or build with
$content = @()
foreach ($a in $meta | Where-Object { $requested -contains $_.Slug.ToLower() }) {
  $e = $atlas | Where-Object { $_.file -eq $a.File -and -not $_.nestedIn } | Select-Object -First 1
  if (-not $e -or @($e.mods).Count -eq 0) { continue }
  $creatures = @($e.entityNames.PSObject.Properties).Count; $places = @($e.structures).Count
  $worlds = @($e.dimensions).Count + @($e.biomes).Count; $things = [int]$e.itemCount + [int]$e.blockCount
  if ($creatures + $places + $worlds -eq 0 -and $things -lt 10) { continue }
  $id = @($e.mods)[0].modId; $content += $id
  Write-Output "== $id adds content ($creatures creatures and the like, $places places, $worlds worlds and biomes, $things items and blocks): read .claude\skills\intake\content-mods.md too"
}

# ---- 5. decompile --------------------------------------------------------------------------------
$decompiled = @{}
if (-not $NoDecompile) {
  foreach ($j in Get-ChildItem -LiteralPath $newJars -Filter *.jar -File) {
    Write-Output "== decompile $($j.Name)"
    $r = Invoke-Native { & (Join-Path $PSScriptRoot 'decompile.ps1') $j.FullName }
    $decompiled[$j.Name] = (($r.Out -split "`n") | Where-Object { $_ -match '\\decompiled\\' } | Select-Object -Last 1)
  }
}

# ---- 6. boot test, only after the malware check (S-03, D-085) -------------------------------------
$checked = $SafetyChecked.Trim()
$sha1 = @{}
foreach ($j in Get-ChildItem -LiteralPath $newJars -Filter *.jar -File) { $sha1[$j.Name] = (Get-FileHash -LiteralPath $j.FullName -Algorithm SHA1).Hash.ToLower() }
$boot = @('not run (-NoBoot)')
if (-not $NoBoot -and $checked -notmatch '^pass') {
  $boot = @('not run: the malware check comes first (S-03)')
  Write-Output '== NOT booted: the malware check comes first (S-03; how: the intake skill, step 0). Each file''s page:'
  foreach ($n in ($sha1.Keys | Sort-Object)) { Write-Output "   ${n}: https://modgrade.com/file/$($sha1[$n])" }
  Write-Output '   All passed: the same command again with -SafetyChecked "passed, <date>". One that did not pass goes no further.'
} elseif (-not $NoBoot) {
  Write-Output '== boot test (headless server, fresh world, our own mods in it)'
  # our five beside it: they aren't in pack\ yet, and a mod that takes a place our hooks need shows here, by stopping the start
  $ours = @(foreach ($p in 'divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_scaling', 'divine_patches') {
    $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $p }
    if ($r.Code -ne 0) { throw "build of $p failed:`n$($r.Out)" }
    ($r.Out -split "`n" | Where-Object { $_ -match "$p-.*\.jar$" } | Select-Object -Last 1).Trim()
  })
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'server.ps1') -Name intake -Pack $evalPack -ExtraMods $ours -Memory 4G -Commands $Commands }
  $boot = @(($r.Out -split "`n") | Where-Object { $_ -notmatch '^booting' } | ForEach-Object { Hide-Folder $_ })
  $boot | Select-Object -First 4 | ForEach-Object { "   $_" }
}

# what tools\content-tests.ps1 asks of this batch: the word on the malware check, and which mods add content
[IO.File]::WriteAllText((Join-Path $root 'intake.json'), ([ordered]@{ safetyChecked = $checked; content = @($content) } | ConvertTo-Json), $utf8)

# ---- 7. report skeletons -------------------------------------------------------------------------
$docs = Join-Path $ws 'docs\mods'
New-Item -ItemType Directory -Force -Path $docs, (Join-Path $root 'reports') | Out-Null
$today = Get-Date -Format 'yyyy-MM-dd'
foreach ($a in $meta) {
  $e = $atlas | Where-Object { $_.file -eq $a.File -and -not $_.nestedIn } | Select-Object -First 1
  $mm = $null; if ($e -and @($e.mods).Count -gt 0) { $mm = @($e.mods)[0] }
  $role = if ($requested -contains $a.Slug.ToLower()) { 'requested' } else { 'dependency (pulled in automatically)' }
  $source = if ($a.CfProject) { "CurseForge project $($a.CfProject), file $($a.CfFile)" } elseif ($a.MrProject) { "Modrinth project $($a.MrProject), version $($a.MrVersion)" } else { 'direct URL' }
  $L = New-Object Collections.Generic.List[string]
  $L.Add("# $($a.Name)"); $L.Add('')
  $L.Add("> Intake $today, batch ``$Batch``. **Facts** are generated by ``tools\intake.ps1``; **Verdict**, **Code review** and **Fit** are written by Claude after reading the code.")
  $L.Add(''); $L.Add('**Verdict:** _pending review_'); $L.Add('')
  $L.Add('## Facts'); $L.Add('| | |'); $L.Add('|---|---|')
  $L.Add("| File | ``$($a.File)`` |")
  $L.Add("| Source | $source |")
  $L.Add("| Malware check (S-03) | $(if ($checked) { $checked } else { '_not done yet_' }); SHA-1 ``$($sha1[$a.File])`` |")
  $L.Add("| Role in this intake | $role |")
  $L.Add("| Side (packwiz) | $($a.Side) |")
  if ($mm) {
    $L.Add("| Mod id / version | ``$($mm.modId)`` / $($mm.version) |")
    $L.Add("| License | $($mm.license) |")
    $L.Add("| Requires | $(Join-Max $mm.requires 20) |")
    $L.Add("| Issue tracker | $($mm.issueTracker) |")
    $L.Add("| Homepage | $($mm.homepage) |")
  }
  if ($decompiled[$a.File]) { $L.Add("| Decompiled source (local only) | ``$((Hide-Folder $decompiled[$a.File]).Trim())`` |") }
  $L.Add('')
  if ($mm -and $mm.description) { $L.Add("_$($mm.description)_"); $L.Add('') }
  if ($e) {
    $ents = @($e.entityNames.PSObject.Properties | ForEach-Object { $_.Value })
    $L.Add('## What it adds (from the jar)')
    $L.Add("- **Entities ($($ents.Count)):** $(Join-Max $ents 60)")
    $L.Add("- **Boss candidates:** $(Join-Max $e.bossCandidates 30)")
    if ($e.dimensions.Count) { $L.Add("- **Dimensions:** $(Join-Max $e.dimensions 20)") }
    $L.Add("- **Biomes:** $($e.biomes.Count) | **Structures:** $($e.structures.Count) | **Items:** $($e.itemCount) | **Blocks:** $($e.blockCount) | **Advancements:** $($e.advancements.Count) | **Classes:** $($e.classes)")
    if ($e.structures.Count) { $L.Add("- **Structures:** $(Join-Max $e.structures 40)") }
    foreach ($s in @($e.structureSets)) { if ($s.spacing) { $L.Add("  - ``$($s.id)``: spacing $($s.spacing), separation $($s.separation)") } }
    if ($e.weapons.Count) { $L.Add("- **Weapons/tools ($($e.weapons.Count)):** $(Join-Max $e.weapons 40)") }
    if ($e.armor.Count) { $L.Add("- **Armor ($($e.armor.Count)):** $(Join-Max $e.armor 40)") }
    $ench = @($e.enchantments.PSObject.Properties | ForEach-Object { $_.Value }); if ($ench.Count) { $L.Add("- **Enchantments:** $(Join-Max $ench 30)") }
    $eff = @($e.effects.PSObject.Properties | ForEach-Object { $_.Value }); if ($eff.Count) { $L.Add("- **Effects:** $(Join-Max $eff 30)") }
    $help = @(if (@($e.guideBooks).Count) { "guide books $(Join-Max $e.guideBooks 10)" } else { 'no guide book in the usual folders (its code may draw one)' })
    if (@($e.thingsToRead).Count) { $help += "to read, by name: $(Join-Max $e.thingsToRead 12)" }
    $L.Add("- **Explains itself with:** $($help -join '; '); $($e.shownAdvancements) advancements the player sees")
    if (@($e.nestedJars).Count) { $L.Add("- **Bundled libraries:** $(Join-Max $e.nestedJars 20)") }
    $L.Add('')
  }
  $L.Add('## Boot test (whole batch, headless server)'); $L.Add('```'); $boot | ForEach-Object { $L.Add($_) }; $L.Add('```'); $L.Add('')
  $L.Add('## Code review'); $L.Add('_pending: the nine parts of docs/guides/mod-intake.md, a line or two each; every change it makes to vanilla (D-032), and whether it opens a way around our stages_'); $L.Add('')
  $L.Add('## How a player learns it'); $L.Add('_pending: what the game tells the player, what still needs a wiki, what shows too early (the intake skill, step 4b)_'); $L.Add('')
  if ($mm -and $content -contains $mm.modId) {
    $L.Add('## Bosses and encounters'); $L.Add('_pending: every one, a row each, with what the progression could need from it and whether it is mandatory (.claude/skills/intake/content-mods.md, section 2)_'); $L.Add('')
    $L.Add('## In the progression'); $L.Add('_pending: the questions of the same page, section 4, each with where its answer comes from_'); $L.Add('')
    $L.Add('## Where it could go'); $L.Add('_pending: two or three places, for the owner to choose from_'); $L.Add('')
  }
  $L.Add('## Against the principles'); $L.Add('_pending: docs/vision.md_')
  $target = Join-Path $docs "$($a.Slug).md"
  if (Test-Path -LiteralPath $target) { $target = Join-Path $root "reports\$($a.Slug).md"; Write-Output "   existing review kept; new facts in $target" }
  [IO.File]::WriteAllText($target, ($L -join "`n") + "`n", $utf8)
  Write-Output "== report: $target"
}
if ($content.Count -and $checked -match '^pass') { Write-Output "== next, for its content: tools\content-tests.ps1 -Batch $Batch (three tests, in the background), then .claude\skills\intake\content-mods.md: its bosses, what it tells the player, the questions" }
Write-Output "== done: batch $Batch ($root)"
