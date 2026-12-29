<#
.SYNOPSIS
  Test that a locked mod shows nothing in the advancements (step 8 of the stages, in divine_unlocks: D-103), with any set of mods.
.DESCRIPTION
  Boots the headless test server with the mods and ours, and looks at what the test player's game would show (the test kit's
  "look": the messages it is sent, taken as a person's game takes them), at these moments:
    joined      what comes by itself on joining: nothing of a locked mod, no pop-up, no chat line
    earned      every advancement of every mod and of Minecraft's own earned at once while the mods are locked, the most
                there can be: still nothing of theirs, and Minecraft's own all there, each where the game's own files have it
    rejoined, reloaded   the same after leaving and joining, and after /reload
    open        every stage opened (one with a kill as its trigger by that kill): every advancement the mods' files have to
                show is there, ticked, with no pop-up and no chat line (D-103)
    rejoined-open, closed   the same after leaving and joining; and every stage locked again: gone again
  What is expected comes from the design and from the mods' and the game's data files, never from our mod. The cost is what
  divine_unlocks logs at each moment. Report: analysis\core\advancements-<Name>.md. Exit 0 = everything as expected.
  About three minutes with the old instance's mods, one on a small set (our mods already built). What a person sees of it, in the
  game window: tests\client\advancements.json (tools\client-test.ps1).
.EXAMPLE
  tools\advancements-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Design docs\progression\test-design-everything.yaml -Name old-instance
  tools\advancements-test.ps1 -Mods .cache\step8\mods-small -Lock iceandfire,caverns_and_chasms -Name small
#>
param(
  [string]$Instance,              # a game instance: its mods (the client-only ones left out) and its settings
  [string]$Mods,                  # or a folder of jars, with their own default settings
  [string]$Design,                # a design file; or -Lock for a quick one
  [string[]]$Lock,                # quick design: these mods behind one stage "test", opened by killing a zombie
  [string]$Name = 'test',
  [string]$UnlocksJar,            # another build of divine_unlocks (an older one: to see the test fail)
  [switch]$NoBuild,               # our mods as they were last built
  [string]$Memory
)
$ErrorActionPreference = 'Stop'
if (-not $Instance -and -not $Mods) { throw 'which mods? -Instance <dir> or -Mods <dir>' }
if (-not $Memory) { $Memory = if ($Instance) { '5G' } else { '3G' } }
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "adv-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\advancements-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { ((& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 300) -join ' ').Trim() }
function Get-Cost { (Send 'divine advancements') -replace '^divine: advancements: ', '' }   # an older build doesn't know the command: its answer says so
function Get-Ours([string]$project) {
  if (-not $NoBuild) {
    $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
    if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  }
  $version = (Select-String -LiteralPath (Join-Path $ws "mods-src\$project\gradle.properties") -Pattern '^mod_version=(.+)$').Matches[0].Groups[1].Value.Trim()
  $jar = Join-Path $ws ".cache\mods-build\$project-$version.jar"
  if (-not (Test-Path -LiteralPath $jar)) { throw "$jar isn't there: run without -NoBuild" }
  $jar
}

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$ours = @('divine_stage', 'divine_unlocks', 'divine_worldgen', 'divine_patches', 'divine_tools' | ForEach-Object { if ($_ -eq 'divine_unlocks' -and $UnlocksJar) { (Resolve-Path -LiteralPath $UnlocksJar).Path } else { Get-Ours $_ } })

# ---------------------------------------------------------------- the design
$Lock = @($Lock | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
if ($Lock) {
  $Design = Join-Path $runDir 'design.yaml'
  [IO.File]::WriteAllText($Design, "stages:`n  - id: test`n    unlock: { kill: minecraft:zombie }`n    opens: [$($Lock -join ', ')]`n", $utf8)
}
if (-not $Design) { throw 'give -Design or -Lock' }
$r = Invoke-Native { & (Join-Path $PSScriptRoot 'progression.ps1') -Design $Design -Out $runDir }
if ($r.Code -ne 0) { throw "the design has a problem:`n$($r.Out)" }
$stageCfg = Join-Path $runDir 'config\divine_stage.json'
$stages = @((Get-Content -LiteralPath $stageCfg -Raw -Encoding UTF8 | ConvertFrom-Json).stages)
$locked = @($stages | ForEach-Object { $_.content } | Where-Object { $_ -notmatch '[:#*]' } | Sort-Object -Unique)
if (-not $locked) { throw 'the design locks no whole mod: nothing to look for' }

# ---------------------------------------------------------------- the server
$boot = @{ Name = $srvName; ExtraMods = $ours; ExtraConfig = @($stageCfg); KeepRunning = $true; Memory = $Memory }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') (Join-Path $runDir 'sides') }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $runDir 'sides\sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $boot.ModsFrom = Join-Path $inst 'mods'
  $boot.ConfigFrom = $inst
  $boot.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
} else { $boot.ModsFrom = (Resolve-Path -LiteralPath $Mods).Path }

$rows = New-Object Collections.Generic.List[string]
$bad = 0
# nothing of theirs shows; all of theirs is there; in both no pop-up and no chat line of theirs since the last look
$gone  = "absent=$($locked -join ',')"
$there = "complete=$($locked -join ',')"
if ($gone.Length -gt 1250) { throw "too many mods for one question to the server ($($gone.Length) letters): split the design" }
function Look([string]$label, [string]$expected) {
  $ans = Send "testkit look Tester $label $expected"
  $ok = $ans -match ' - AS EXPECTED\s*$'
  if (-not $ok) { $script:bad++ }
  $what = if ($ok) { 'as expected' } else { 'WRONG: ' + ($ans -replace '^.* - WRONG: ', '') }
  $seen = $ans -replace '^testkit: look \S+: ', '' -replace ' - (AS EXPECTED|WRONG: .*)$', ''
  $cost = Get-Cost
  [IO.File]::WriteAllText((Join-Path $runDir "$label.txt"), "$ans`n`n$cost`n", $utf8)
  $tabs = ([regex]::Match($seen, '^\d+ tabs')).Value
  $own = ([regex]::Match($seen, "Minecraft's own: .*$")).Value
  $script:rows.Add("| $label | $tabs | $own | $what |")
  Write-Output ("   {0,-14} {1}; {2}" -f $label, $tabs, $(if ($what.Length -gt 600) { $what.Substring(0, 600) + '...' } else { $what }))
  $script:lastCost = $cost
}
function Join-Again { Send 'testkit player remove Tester' | Out-Null; Send 'testkit player spawn Tester' | Out-Null; Start-Sleep -Seconds 2 }
$costs = New-Object Collections.Generic.List[string]

try {
  $r = Invoke-Native { & $server @boot }
  Write-Output ($r.Out -split "`n" | Select-Object -First 3 | ForEach-Object { "   $(if ($_.Length -gt 300) { $_.Substring(0, 300) + '...' } else { $_ })" })
  if ($r.Code -ne 0) { throw 'the server did not boot' }
  $costs.Add("the world opening: $(Get-Cost)")
  Send 'testkit player spawn Tester' | Out-Null
  Start-Sleep -Seconds 3
  Look 'joined' "$gone"
  Write-Output "   $(Send 'testkit earn Tester mods')"
  Write-Output "   $(Send 'testkit earn Tester minecraft')"
  Start-Sleep -Seconds 2
  Look 'earned' "$gone vanilla.missing=0 vanilla.wrong=0"
  Join-Again
  Look 'rejoined' "$gone vanilla.missing=0 vanilla.wrong=0"
  Send 'reload' | Out-Null
  $until = (Get-Date).AddSeconds(180)
  while ((Get-Date) -lt $until) {
    $c = Get-Cost
    if ($c -match 'datapack reload') { break }
    if ($c -match 'Unknown or incomplete') { Start-Sleep -Seconds 20; break }
    Start-Sleep -Seconds 2
  }
  Start-Sleep -Seconds 2
  Look 'reloaded' "$gone vanilla.missing=0 vanilla.wrong=0"
  $costs.Add("/reload: $lastCost")
  foreach ($s in $stages) {
    $mob = @($s.unlock.criteria.PSObject.Properties | Where-Object { $_.Value.trigger -eq 'minecraft:player_killed_entity' } | ForEach-Object { @($_.Value.conditions.entity)[0].predicate.type } | Where-Object { $_ -and $_ -notlike '#*' })[0]
    if ($mob) { Send "testkit kill Tester $mob" | Out-Null }
    if ((Send 'divine stage list') -notmatch "\b$($s.id)\b") { Send "divine stage unlock $($s.id)" | Out-Null }
    $costs.Add("the stage $($s.id) opening: $(Get-Cost)")
  }
  Start-Sleep -Seconds 2
  Look 'open' "$there vanilla.missing=0"
  Join-Again
  Look 'rejoined-open' "$there vanilla.missing=0"
  Send 'divine stage reset' | Out-Null
  Start-Sleep -Seconds 2
  Look 'closed' "$gone vanilla.missing=0 vanilla.wrong=0"
  # anything of ours that went wrong on the way
  $log = Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Encoding UTF8 -ErrorAction SilentlyContinue
  $errs = @($log | Where-Object { $_ -match '(ERROR|FATAL)\]' -and $_ -match "\[divine\.(unlocks|stage)\." })
  if ($errs) { $bad++; Write-Output "   errors of ours in the log: $($errs.Count)"; $errs | Select-Object -First 5 | ForEach-Object { "      $_" } }
} finally {
  & $server -Name $srvName -Stop | Out-Null
}
foreach ($f in Get-ChildItem -LiteralPath (Join-Path $srvDir 'divine_testkit') -Filter '*-advancements.json' -File -ErrorAction SilentlyContinue) { Copy-Item -LiteralPath $f.FullName -Destination $runDir -Force }
if (Test-Path -LiteralPath (Join-Path $srvDir 'logs\latest.log')) { Copy-Item -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Destination (Join-Path $runDir 'server.log') -Force }

$md = Join-Path $ws "analysis\core\advancements-$Name.md"
$text = "# A locked mod in the advancements: $Name`n`nMade by ``tools\advancements-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm') (what each moment is and what is expected: its header). $($locked.Count) whole mods locked, in $($stages.Count) stage(s). $(if ($UnlocksJar) { "**Another build of divine_unlocks: $(Split-Path -Leaf $UnlocksJar).** " })Result: **$(if ($bad) { 'NOT as expected' } else { 'as expected' })**.`n`n" +
  "| Moment | Tabs | Minecraft's own | |`n|---|---|---|---|`n$($rows -join "`n")`n`n## What it cost`n$(($costs | ForEach-Object { "- $_" }) -join "`n")`n"
[IO.File]::WriteAllText($md, $text, $utf8)
Write-Output '   cost:'; $costs | ForEach-Object { "      $_" }
Write-Output "$(if ($bad) { "NOT as expected ($bad)" } else { 'everything as expected' }) -> $md"
exit $(if ($bad) { 1 } else { 0 })
