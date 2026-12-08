<#
.SYNOPSIS
  Test loot by stage (divine_unlocks, D-043) with a design: every rule of every stage checked on a running server.
.DESCRIPTION
  Generates the design's settings (tools\Progression.java), boots a server with nothing but our mods (vanilla's loot
  tables), and has the test player roll the tables the design changes (and the tables they roll instead) and kill the
  mobs whose tables it changes, in these phases:
    norules   the design's stages, no loot rules: the tables as the game has them (the yardstick)
    base      the loot rules read in game (/divine reload, as when tuning), no stage open: nothing may change yet
    <stage>   each stage of the design opened by command, in the design's order, one more per phase
    locked    every stage locked again: as with no rules
    reordered every stage open again, in the reverse order: where stages say something about the same entry or
              table, the one opened last (the design's first) wins (D-044)
    reloaded  then a datapack reload (/reload, new loot tables): as reordered
  Then checks every rule against what came out. Stages override each other (D-044): on each entry, the last word of
  the open stages, in the order the phase opened them, wins (a remove, a weight, or, on an entry a stage adds, its add);
  within one stage, a remove beats its weight, and its weight reaches what it adds.
    - an added item comes out once its stage is open and no later stage removed it, and never before (unless the
      table's own entries give it);
    - a removed item never comes out while the remove is the last word on every entry giving it (#tags: the tag's
      items, from the game);
    - an item a rule names that the table gives on its own still comes out while nothing in force takes it out
      (judged when the phase's rolls should give it 10 times or more; a rarer one is listed as not judged);
    - a factor of 0 means never; 2 or more, clearly more often; 0.5 or less, clearly less often (than with no rules);
    - a replaced table gives what the replacement of the stage opened last gives (rolled in the same phase), and
      something the table itself never gives;
    - an item that waits for a stage in step 4 (the design's "opens") waits for it here too, even when a stage adds it;
    - a table with no rule in force gives what it gives with no rules (each item in 10% of rolls or more, within half
      to double);
    - the server log has no warning that a rule names a table, a pool or an item the game doesn't have.
  Report: analysis\core\loot-<Name>.md; the raw rolls, the phases and the server log stay in .cache\loot-test\<Name>\.
  Exit 0 = every check held. A small test on vanilla (3 GB); still one test at a time on this PC (T-09).
  -Instance: the mods of a game instance instead of vanilla (its jars but the client-only ones, found by
  tools\Sides.java, and the structure-spacing mods, T-20; and its settings), so the tables are that pack's own: what
  its mods add to them, in their data or their code, is there with no rules and stays as the rules don't touch it.
  5 GB; a few minutes on the old instance.
  -CheckOnly: no server; the last run's rolls checked again against -Design (after changing the checks, or with a
  design that claims what didn't happen, to see the checks fail); the report goes to .cache\loot-test\<Name>\check.md.
.EXAMPLE
  tools\loot-test.ps1
  tools\loot-test.ps1 -Design my-design.yaml -Name mine -Rolls 1000
  tools\loot-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Name old-instance
  tools\loot-test.ps1 -CheckOnly -Design .cache\wrong-claims.yaml
#>
param(
  [string]$Design,
  [string]$Name = 'test',
  [string]$Instance,
  [int]$Rolls = 500,
  [int]$Kills = 30,
  [string]$Memory,
  [switch]$CheckOnly
)
$ErrorActionPreference = 'Stop'
if (-not $Memory) { $Memory = if ($Instance) { '5G' } else { '3G' } }
$ws = Split-Path -Parent $PSScriptRoot
if (-not $Design) { $Design = Join-Path $ws 'docs\progression\test-design-loot.yaml' }
$Design = (Resolve-Path -LiteralPath $Design).Path
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "lt-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\loot-test\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 600) -join ' ' }
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}

if ($CheckOnly) {
  if (-not (Test-Path -LiteralPath (Join-Path $runDir 'phases.json'))) { throw "no finished run to check again in $runDir" }
} else {
  if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
  New-Item -ItemType Directory -Force -Path $runDir | Out-Null
  Write-Output '== our mods (divine_stage first: the others compile against it)'
  $stageJar = Build 'divine_stage'
  $unlocksJar = Build 'divine_unlocks'
  $toolsJar = Build 'divine_tools'
}

Write-Output "== the design's settings: $Design"
$gen = Join-Path $runDir $(if ($CheckOnly) { 'generated-check' } else { 'generated' })
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $Design $gen }
Write-Output $r.Out
if ($r.Code -ne 0) { throw 'the design has errors (above); nothing tested' }
$stageCfg = Join-Path $gen 'config\divine_stage.json'
$unlocksCfg = Join-Path $gen 'config\divine_unlocks.json'
$stageDoc = Get-Content -LiteralPath $stageCfg -Raw -Encoding UTF8 | ConvertFrom-Json
$unlocksDoc = Get-Content -LiteralPath $unlocksCfg -Raw -Encoding UTF8 | ConvertFrom-Json

# the rules: stage -> table -> rule, and the stages in the design's order
$order = @($stageDoc.stages | ForEach-Object { $_.id })
$rules = @{}
foreach ($p in $unlocksDoc.loot_by_stage.PSObject.Properties) {
  $t = @{}
  foreach ($q in $p.Value.PSObject.Properties) { $t[$q.Name] = $q.Value }
  $rules[$p.Name] = $t
}
if ($rules.Count -eq 0) { throw "the design has no loot rules: nothing to test" }
function Get-Rule([string]$stage, [string]$table) { if ($rules.ContainsKey($stage) -and $rules[$stage].ContainsKey($table)) { $rules[$stage][$table] } else { $null } }
$tables = New-Object System.Collections.Generic.List[string]
$rolled = New-Object System.Collections.Generic.List[string]
$tagKeys = New-Object System.Collections.Generic.List[string]
foreach ($s in $order) {
  if (-not $rules.ContainsKey($s)) { continue }
  foreach ($t in $rules[$s].Keys) {
    $rule = $rules[$s][$t]
    if (-not $tables.Contains($t)) { $tables.Add($t) }
    if (-not $rolled.Contains($t)) { $rolled.Add($t) }
    if ($rule.replace -and -not $rolled.Contains($rule.replace)) { $rolled.Add($rule.replace) }
    foreach ($k in @($rule.remove)) { if ($k -and $k.StartsWith('#') -and -not $tagKeys.Contains($k)) { $tagKeys.Add($k) } }
    if ($rule.weight) { foreach ($k in $rule.weight.PSObject.Properties.Name) { if ($k.StartsWith('#') -and -not $tagKeys.Contains($k)) { $tagKeys.Add($k) } } }
  }
}
# a mob's table is rolled by killing the mob (the game's own death path); any other table by the test kit's roll
$chestish = @($rolled | Where-Object { $_ -notmatch '^[^:]+:entities/' })
$mobs = @($rolled | Where-Object { $_ -match '^[^:]+:entities/' } | ForEach-Object { $_ -replace '^([^:]+):entities/(.+)$', '$1:$2' })
Write-Output "   tables with rules: $($tables -join ', ')"
Write-Output "   rolled in every phase: $($chestish -join ', '); killed: $($mobs -join ', ')"

$phases = New-Object System.Collections.Generic.List[object]
if ($CheckOnly) {
  # assigned first: PowerShell 5.1's ConvertFrom-Json passes a JSON array on as one object, which @() would not unroll
  $loaded = Get-Content -LiteralPath (Join-Path $runDir 'phases.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  foreach ($p in $loaded) { $phases.Add([pscustomobject]@{ Name = [string]$p.Name; Open = @(([string]$p.Open -split ',') | Where-Object { $_ }) }) }
  if ($phases.Count -lt 3) { throw "phases.json holds $($phases.Count) phase(s): not a finished run" }
  Write-Output "== checking the rolls of the last run again: $($phases.Count) phases"
} else {
$noRules = Join-Path $runDir 'norules'
New-Item -ItemType Directory -Force -Path $noRules | Out-Null
$emptyUnlocks = Join-Path $noRules 'divine_unlocks.json'
[IO.File]::WriteAllText($emptyUnlocks, "{ `"_about`": `"tools\\loot-test.ps1: the norules phase`", `"loot_by_stage`": {} }`n", $utf8)
$bootArgs = @{ Name = $srvName; ExtraMods = @($stageJar, $unlocksJar, $toolsJar); ExtraConfig = @($stageCfg, $emptyUnlocks); KeepRunning = $true; Memory = $Memory }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  Write-Output "== the server ($inst's mods, its settings, and ours), the loot rules left out at first"
  $sidesOut = Join-Path $runDir 'sides'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
  if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
  $sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
  $bootArgs.ModsFrom = Join-Path $inst 'mods'
  $bootArgs.ConfigFrom = $inst
  $bootArgs.ExcludeJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $serverDesc = "the mods of ``$(Split-Path -Leaf $inst)`` but its client-only ones and its structure-spacing mods (T-20), with its settings, and ``divine_stage``, ``divine_unlocks`` and ``divine_tools``"
} else {
  Write-Output '== the server (vanilla and our mods), the loot rules left out at first'
  $noMods = Join-Path $runDir 'no-mods'
  New-Item -ItemType Directory -Force -Path $noMods | Out-Null
  $bootArgs.ModsFrom = $noMods
  $serverDesc = 'vanilla 1.20.1 with `divine_stage`, `divine_unlocks` and `divine_tools` only'
}
[IO.File]::WriteAllText((Join-Path $runDir 'server.txt'), $serverDesc, $utf8)
$r = Invoke-Native { & $server @bootArgs }
Write-Output ($r.Out -split "`n" | Select-Object -First 3)
if ($r.Code -ne 0) { & $server -Name $srvName -Stop | Out-Null; throw 'the server did not boot' }
$kitDir = Join-Path $srvDir 'divine_testkit'
if (Test-Path -LiteralPath $kitDir) { Remove-Item -LiteralPath $kitDir -Recurse -Force }

$t0Run = Get-Date
try {
  Send 'gamerule spawnRadius 0' | Out-Null
  $joined = Send 'testkit player spawn Tester'
  Write-Output "   $joined"
  if ($joined -notmatch 'joined at (-?\d+) (-?\d+) (-?\d+)') { throw "the test player did not join: $joined" }
  $spot = @([int]$Matches[1], [int]$Matches[2], [int]$Matches[3])
  function Put-OnSpot {
    # a small stone floor, the space above it cleared: what a kill leaves is gathered around the player (T-14)
    $x, $y, $z = $spot
    Send "fill $($x - 4) $($y - 1) $($z - 4) $($x + 4) $($y - 1) $($z + 4) minecraft:stone" | Out-Null
    Send "fill $($x - 4) $y $($z - 4) $($x + 4) $($y + 4) $($z + 4) minecraft:air" | Out-Null
    Send "tp Tester $x.5 $y $z.5" | Out-Null
  }
  if ($tagKeys.Count) { Write-Output "   $(Send "testkit tags tags $($tagKeys -join ' ')")" }
  function Roll([string]$phase, [string[]]$open) {
    Put-OnSpot
    if ($chestish.Count) { Write-Output "   [$phase] $(Send "testkit loot Tester $Rolls $phase $($chestish -join ' ')")" }
    if ($mobs.Count) { Write-Output "   [$phase] $(Send "testkit kills Tester $Kills $phase $($mobs -join ' ')")" }
    $dl = Send 'divine loot'
    [IO.File]::WriteAllText((Join-Path $runDir "$phase-divine-loot.txt"), ($dl -replace ' \| ', "`n") + "`n", $utf8)
    $phases.Add([pscustomobject]@{ Name = $phase; Open = @($open) })
  }

  Roll 'norules' @()
  # the loot rules read in game, the way the owner tries a change without restarting
  Copy-Item -LiteralPath $unlocksCfg -Destination (Join-Path $srvDir 'config\divine_unlocks.json') -Force
  Write-Output "   $(Send 'divine reload')"
  Roll 'base' @()
  $open = @()
  foreach ($s in $order) {
    $open += $s
    Write-Output "   $(Send "divine stage unlock $s")"
    Roll $s $open
  }
  for ($i = $order.Count - 1; $i -ge 0; $i--) { Send "divine stage lock $($order[$i])" | Out-Null }
  Write-Output "   $(Send 'divine stage list')"
  Roll 'locked' @()
  # every stage open again, in the reverse order: the one opened last wins where stages say the same thing (D-044)
  $reverse = @($order[($order.Count - 1)..0])
  foreach ($s in $reverse) { Send "divine stage unlock $s" | Out-Null }
  Write-Output "   $(Send 'divine stage list')"
  Roll 'reordered' $reverse
  Write-Output "   $(Send 'reload')"
  # the reload finishes over the next ticks: roll only once divine_unlocks says it worked the new loot out
  $reloaded = $false
  # (a large pack's reload takes tens of seconds)
  for ($i = 0; $i -lt 90 -and -not $reloaded; $i++) { Start-Sleep -Seconds 2; $reloaded = (Send 'divine loot') -match '\(datapack reload\)' }
  if (-not $reloaded) { throw 'after /reload, divine_unlocks never said it worked the new loot out (180 s)' }
  Roll 'reloaded' $reverse
} finally {
  & $server -Name $srvName -Stop | Out-Null
}
Write-Output ("== rolled in {0:N0} s; checking" -f ((Get-Date) - $t0Run).TotalSeconds)
# what the checks read, kept with the run: the rolls, the phases, the server log
New-Item -ItemType Directory -Force -Path (Join-Path $runDir 'rolls') | Out-Null
foreach ($f in Get-ChildItem -LiteralPath $kitDir -Filter *.json -File -ErrorAction SilentlyContinue) { Copy-Item -LiteralPath $f.FullName -Destination (Join-Path $runDir 'rolls') -Force }
# plain strings: PowerShell 5.1's ConvertTo-Json fails on these objects as built ("argument types do not match")
$phaseRows = @(foreach ($ph in $phases) { [pscustomobject]@{ Name = [string]$ph.Name; Open = [string](@($ph.Open) -join ',') } })
[IO.File]::WriteAllText((Join-Path $runDir 'phases.json'), [string](ConvertTo-Json -InputObject $phaseRows -Depth 3), $utf8)
$srvLog = Join-Path $srvDir 'logs\latest.log'
if (Test-Path -LiteralPath $srvLog) { Copy-Item -LiteralPath $srvLog -Destination (Join-Path $runDir 'server.log') -Force }
}

# ---------------------------------------------------------------- the reports
$reports = @{}
foreach ($f in Get-ChildItem -LiteralPath (Join-Path $runDir 'rolls') -Filter *.json -File -ErrorAction SilentlyContinue) {
  $reports[$f.BaseName] = Get-Content -LiteralPath $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
}
$tagMembers = @{}
if ($reports.ContainsKey('tags-tags')) { foreach ($p in $reports['tags-tags'].tags.PSObject.Properties) { $tagMembers[$p.Name] = @($p.Value) } }

function Get-Tally([string]$phase, [string]$table) {
  if ($table -match '^([^:]+):entities/(.+)$') { $kind = 'kills'; $key = "$($Matches[1]):$($Matches[2])" } else { $kind = 'loot'; $key = $table }
  $rep = $reports["$phase-$kind"]
  if (-not $rep) { return $null }
  $p = $rep.sources.PSObject.Properties[$key]
  if ($p) { $p.Value } else { $null }
}
function Get-Share($tally, [string]$item) {
  if (-not $tally -or [int]$tally.rolls -eq 0) { return 0.0 }
  $p = $tally.items.PSObject.Properties[$item]
  if (-not $p) { return 0.0 }
  [double]@($p.Value)[1] / [int]$tally.rolls
}
function Get-Stacks($tally, [string]$item) { $p = $tally.items.PSObject.Properties[$item]; if ($p) { [int]@($p.Value)[0] } else { 0 } }
function Get-Items($tally) { if (-not $tally) { return @() }; @($tally.items.PSObject.Properties.Name | Where-Object { $_ -notmatch '^(ench|potion):' }) }
function Test-ItemKey([string]$item, [string]$key) { if ($key.StartsWith('#')) { @($tagMembers[$key]) -contains $item } else { $key -eq $item } }

# step 4: the stage an item waits for (the design's "opens"), the most specific rule first; 'unknown' when only a tag could say
$always = @($stageDoc.always | Where-Object { $_ })
$content = @()
foreach ($s in $stageDoc.stages) { foreach ($c in @($s.content)) { if ($c) { $content += [pscustomobject]@{ Rule = [string]$c; Stage = $s.id } } } }
function Get-LockStage([string]$item) {
  if ($always -contains $item) { return $null }
  $hit = @($content | Where-Object { $_.Rule -eq $item })
  if ($hit.Count) { return $hit[0].Stage }
  $hit = @($content | Where-Object { $_.Rule.Contains('*') -and $item -like $_.Rule })
  if ($hit.Count) { return $hit[0].Stage }
  if (@($content | Where-Object { $_.Rule.StartsWith('#') }).Count) { return 'unknown' }
  $hit = @($content | Where-Object { $_.Rule -eq $item.Split(':')[0] })
  if ($hit.Count) { return $hit[0].Stage }
  return $null
}

$checks = New-Object System.Collections.Generic.List[object]
function Add-Check([string]$phase, [string]$table, [bool]$ok, [string]$what) { $checks.Add([pscustomobject]@{ Phase = $phase; Table = $table; Ok = $ok; What = $what }) }
$shareRows = [ordered]@{}   # "table|item" -> phase -> share, for the report
$notJudged = New-Object System.Collections.Generic.List[string]   # what the rolls can't say, listed rather than skipped

# Too few rolls make every share meaningless: the test kit stops rolling a table that is slow, which a table that
# makes a map is (every map searches the world: the dungeon's chest in the old instance, a second a roll)
function Test-Enough([string]$phase, [string]$table, $tally) {
  $min = if ($table -match '^[^:]+:entities/') { [Math]::Min(10, $Kills) } else { [Math]::Min(50, [Math]::Max(1, [int]($Rolls / 10))) }
  if ($tally -and [int]$tally.rolls -ge $min) { return $true }
  $n = if ($tally) { [int]$tally.rolls } else { 0 }
  $why = if ($tally -and $tally.note) { " ($($tally.note))" } else { '' }
  Add-Check $phase $table $false ("rolled only {0} times in {1}{2}: too few to check. A table that makes a map searches the world at every roll; test with another table" -f $n, $phase, $why)
  return $false
}

foreach ($ph in $phases) {
  if ($ph.Name -eq 'norules') { continue }
  $open = @($ph.Open)
  foreach ($t in $tables) {
    $now = Get-Tally $ph.Name $t
    $ref = Get-Tally 'norules' $t
    if (-not $now -or [int]$now.rolls -eq 0 -or -not $ref) { Add-Check $ph.Name $t $false 'not rolled: no report for this phase or for norules'; continue }
    if (-not (Test-Enough $ph.Name $t $now) -or -not (Test-Enough 'norules' $t $ref)) { continue }
    # a replacement: of the open stages that replace the table, the one opened last ($open is in the order they opened)
    $with = $null; $by = $null
    foreach ($s in $open) { $rule = Get-Rule $s $t; if ($rule -and $rule.replace) { $with = $rule.replace; $by = $s } }
    if ($with) {
      if (-not (Test-Enough $ph.Name $with (Get-Tally $ph.Name $with))) { continue }
      $theirs = Get-Items (Get-Tally $ph.Name $with)
      $foreign = 0; $all = 0
      foreach ($k in (Get-Items $now)) { $n = Get-Stacks $now $k; $all += $n; if ($theirs -notcontains $k) { $foreign += $n } }
      $fs = if ($all) { $foreign / $all } else { 1.0 }
      Add-Check $ph.Name $t ($all -gt 0 -and $fs -le 0.03) ("rolls {0} instead ({1}): {2:P1} of its stacks are things {0} didn't give in as many rolls" -f $with, $by, $fs)
      $novel = @(Get-Items $now | Where-Object { $theirs -contains $_ -and (Get-Share $ref $_) -eq 0 })
      Add-Check $ph.Name $t ($novel.Count -gt 0) ("gives what only {0} gives: {1}" -f $with, (($novel | Select-Object -First 4) -join ', '))
      continue
    }
    $active = @($order | Where-Object { $open -contains $_ -and (Get-Rule $_ $t) })
    # every item a rule for this table names, in any stage; a tag stands for its items this table gives or a stage adds
    $named = New-Object System.Collections.Generic.List[string]
    foreach ($s in $order) {
      $rule = Get-Rule $s $t; if (-not $rule) { continue }
      foreach ($e in @(@($rule.add) + @($(if ($rule.add_pool) { $rule.add_pool.entries })))) { if ($e -and -not $named.Contains($e.item)) { $named.Add($e.item) } }
    }
    foreach ($s in $order) {
      $rule = Get-Rule $s $t; if (-not $rule) { continue }
      $keys = @(@($rule.remove) + @($(if ($rule.weight) { $rule.weight.PSObject.Properties.Name })) | Where-Object { $_ })
      foreach ($k in $keys) {
        if ($k.StartsWith('#')) { foreach ($m in @($tagMembers[$k])) { if (((Get-Share $ref $m) -gt 0) -and -not $named.Contains($m)) { $named.Add($m) } } }
        elseif (-not $named.Contains($k)) { $named.Add($k) }
      }
    }
    foreach ($k in $named) {
      # what the open stages say about the entries giving this item, in the order the phase opened them: a remove or a
      # weight factor. The last word on each entry wins (D-044)
      $addedBy = @()
      foreach ($s in $order) {
        $rule = Get-Rule $s $t; if (-not $rule) { continue }
        $adds = @(@(@($rule.add) + @($(if ($rule.add_pool) { $rule.add_pool.entries }))) | Where-Object { $_ -and $_.item -eq $k })
        if ($adds.Count) { $addedBy += $s }
      }
      $words = New-Object System.Collections.Generic.List[object]
      foreach ($s in $open) {
        $rule = Get-Rule $s $t; if (-not $rule) { continue }
        if (@(@($rule.remove) | Where-Object { $_ -and (Test-ItemKey $k $_) }).Count) { $words.Add([pscustomobject]@{ Stage = $s; Remove = $true; F = 0.0 }); continue }
        if ($rule.weight) {
          $direct = $rule.weight.PSObject.Properties[$k]
          if ($direct) { $words.Add([pscustomobject]@{ Stage = $s; Remove = $false; F = [double]$direct.Value }) }
          else {
            $tagHit = @($rule.weight.PSObject.Properties | Where-Object { $_.Name.StartsWith('#') -and (Test-ItemKey $k $_.Name) })
            if ($tagHit.Count) { $words.Add([pscustomobject]@{ Stage = $s; Remove = $false; F = [double]$tagHit[0].Value }) }
          }
        }
      }
      # the table's own entries giving it: the last word, if any
      $ownLast = if ($words.Count) { $words[$words.Count - 1] } else { $null }
      $f = if ($ownLast) { $ownLast.F } else { 1.0 }
      $ownOut = [bool]($ownLast -and ($ownLast.Remove -or $ownLast.F -eq 0))
      $why = if (-not $ownLast) { '' } elseif ($ownLast.Remove) { "removed by $($ownLast.Stage)" } else { "weight factor $($ownLast.F) from $($ownLast.Stage)" }
      # each entry an open stage adds: its add is a word at its stage's place; words from that stage on count after it
      # (within one stage, a remove beats its add and a weight reaches it)
      $addedIn = @(); $addedOut = @()
      foreach ($a in @($addedBy | Where-Object { $open -contains $_ })) {
        $pos = [array]::IndexOf(@($open), $a)
        $last = $null
        foreach ($w in $words) { if ([array]::IndexOf(@($open), $w.Stage) -ge $pos) { $last = $w } }
        if (-not $last -or (-not $last.Remove -and $last.F -gt 0)) { $addedIn += $a } else { $addedOut += "$a (then $(if ($last.Remove) { 'removed' } else { 'weight 0' }) by $($last.Stage))" }
      }
      $lock = Get-LockStage $k
      $lockedNow = ($lock -and $lock -ne 'unknown' -and $open -notcontains $lock)
      $s0 = Get-Share $ref $k; $s1 = Get-Share $now $k
      $row = "$t|$k"
      if (-not $shareRows.Contains($row)) { $shareRows[$row] = @{ norules = $s0 } }
      $shareRows[$row][$ph.Name] = $s1
      $desc = "{0}: in {1:P1} of rolls (no rules: {2:P1})" -f $k, $s1, $s0
      if ($lockedNow) { Add-Check $ph.Name $t ($s1 -eq 0) "$desc; doesn't exist before $lock (step 4): never" }
      elseif ($addedIn.Count) { Add-Check $ph.Name $t ($s1 -gt 0) "$desc; added by $($addedIn -join ', '), nothing after taking it out: comes out" }
      elseif ($ownOut) { Add-Check $ph.Name $t ($s1 -eq 0) "$desc; $why, the last word on it$(if ($addedOut.Count) { '; added by ' + ($addedOut -join ', ') }): never" }
      elseif ($addedOut.Count -and $s0 -eq 0) { Add-Check $ph.Name $t ($s1 -eq 0) "$desc; added by $($addedOut -join ', '): never" }
      elseif ($addedBy.Count -and $s0 -eq 0) { Add-Check $ph.Name $t ($s1 -eq 0) "$desc; added by $($addedBy -join ', '), not open: never" }
      elseif ($s0 -gt 0) {
        # judged when this phase's rolls should give it 10 times or more: none at all is then all but impossible by chance
        $expect = $s0 * [int]$now.rolls
        if ($expect -ge 10) { Add-Check $ph.Name $t ($s1 -gt 0) "$desc; the table's own, nothing taking it out now: comes out" }
        else { $notJudged.Add(("{0}: ``{1}``: {2}; the table's own, nothing taking it out now: about {3:N1} expected in this phase's rolls, too few to judge whether it still comes out (10 or more)" -f $ph.Name, $t, $desc, $expect)) }
      }
      if (-not $lockedNow -and -not $addedIn.Count -and -not $ownOut -and $f -gt 0 -and $s0 -gt 0) {
        if ($f -ge 2) { Add-Check $ph.Name $t ($s1 -ge 1.25 * $s0) ("{0}; {1}: clearly more often" -f $desc, $why) }
        elseif ($f -le 0.5) { Add-Check $ph.Name $t ($s1 -le 0.8 * $s0) ("{0}; {1}: clearly less often" -f $desc, $why) }
      }
    }
    if (-not $active.Count) {
      $off = @()
      foreach ($k in (Get-Items $ref)) {
        $s0 = Get-Share $ref $k; if ($s0 -lt 0.10) { continue }
        $ratio = (Get-Share $now $k) / $s0
        if ($ratio -lt 0.5 -or $ratio -gt 2) { $off += ("{0} ({1:N2}x)" -f $k, $ratio) }
      }
      Add-Check $ph.Name $t ($off.Count -eq 0) ("no rule in force: gives what it gives with no rules (items in 10% of rolls or more, within half to double){0}" -f $(if ($off.Count) { '; off: ' + ($off -join ', ') } else { '' }))
    }
  }
}

# ---------------------------------------------------------------- the server log: rules naming what isn't there, cost
$log = Join-Path $runDir 'server.log'
$logText = if (Test-Path -LiteralPath $log) { Get-Content -LiteralPath $log -Encoding UTF8 } else { @() }
$unfound = @($logText | Where-Object { $_ -match 'divine_unlocks: loot by stage: (no |not |a weight|pools count|could not)' } | ForEach-Object { ($_ -replace '^.*divine_unlocks: loot by stage: ', '').Trim() } | Sort-Object -Unique)
Add-Check 'log' 'all' ($unfound.Count -eq 0) ("the rules name only tables, pools and items the game has{0}" -f $(if ($unfound.Count) { ': ' + ($unfound -join '; ') } else { '' }))
# ours by our loggers' and classes' names (divine.unlocks...) or our mixin settings, case and all: a path through this
# project's folder ("Divine") in another mod's error is not ours (BetterX logs one for every jar in mods\)
$errors = @($logText | Where-Object { $_ -match '/ERROR\]' -and $_ -cmatch 'divine\.(stage|unlocks|worldgen|tools)\b|divine_(stage|unlocks|worldgen|tools)\.mixins' })
Add-Check 'log' 'all' ($errors.Count -eq 0) ("no ERROR lines from our mods{0}" -f $(if ($errors.Count) { ': ' + (($errors | Select-Object -First 3) -join ' / ') } else { '' }))
$costs = @($logText | Where-Object { $_ -match 'divine_unlocks: step 4 \(loot, trades, enchantments\) followed the stages in (\d+) ms \((.*)\)' } | ForEach-Object { "$($Matches[1]) ms ($($Matches[2]))" })
$byStage = @($logText | Where-Object { $_ -match 'divine_unlocks: loot by stage: \d+ entries added' } | ForEach-Object { ($_ -replace '^.*divine_unlocks: loot by stage: ', '').Trim() })

# ---------------------------------------------------------------- the report
$failed = @($checks | Where-Object { -not $_.Ok })
$result = if ($failed.Count -eq 0) { "PASS: all $($checks.Count) checks held" } else { "FAIL: $($failed.Count) of $($checks.Count) checks failed" }
$designRel = $Design.Replace($ws + '\', '').Replace('\', '/')
$md = New-Object System.Text.StringBuilder
[void]$md.AppendLine("# Loot by stage: test ``$Name``")
[void]$md.AppendLine()
$serverFile = Join-Path $runDir 'server.txt'
$serverNow = if (Test-Path -LiteralPath $serverFile) { (Get-Content -LiteralPath $serverFile -Raw -Encoding UTF8).Trim() } else { 'vanilla 1.20.1 with our mods' }
[void]$md.AppendLine("> Generated by ``tools\loot-test.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). Design: ``$designRel``. Server: $serverNow. $(if ($CheckOnly) { 'Checked again from the last run''s rolls (-CheckOnly).' } else { "$Rolls rolls per table and $Kills kills per mob in each phase." })")
[void]$md.AppendLine()
[void]$md.AppendLine("**$result.**")
[void]$md.AppendLine()
[void]$md.AppendLine('## Phases')
[void]$md.AppendLine()
[void]$md.AppendLine('| phase | stages open | what it shows |')
[void]$md.AppendLine('|---|---|---|')
foreach ($ph in $phases) {
  $why = switch ($ph.Name) {
    'norules' { 'the tables as the game has them (loot rules left out): the yardstick' }
    'base' { 'the rules read in game (/divine reload), no stage open: nothing changes yet' }
    'locked' { 'every stage locked again: as with no rules' }
    'reordered' { 'every stage open again, in the reverse order: the stage opened last (the design''s first) wins where stages say the same thing (D-044)' }
    'reloaded' { 'then /reload (new loot tables): the rules put back on them, as reordered' }
    default { "$($ph.Name) opened by command" }
  }
  [void]$md.AppendLine("| $($ph.Name) | $(if ($ph.Open.Count) { $ph.Open -join ', ' } else { '-' }) | $why |")
}
[void]$md.AppendLine()
[void]$md.AppendLine('## How often each item the rules name came out')
[void]$md.AppendLine()
[void]$md.AppendLine('Share of rolls (or kills) that gave it. A replaced table is checked against its replacement instead (below).')
[void]$md.AppendLine()
$cols = @($phases | ForEach-Object { $_.Name })
[void]$md.AppendLine("| table | item | $($cols -join ' | ') |")
[void]$md.AppendLine("|---|---|$(($cols | ForEach-Object { '---:' }) -join '|')|")
foreach ($row in $shareRows.Keys) {
  $t, $k = $row -split '\|', 2
  $cells = foreach ($c in $cols) { if ($shareRows[$row].ContainsKey($c)) { '{0:P0}' -f $shareRows[$row][$c] } else { '' } }
  [void]$md.AppendLine("| ``$t`` | ``$k`` | $($cells -join ' | ') |")
}
[void]$md.AppendLine()
[void]$md.AppendLine('## Checks')
foreach ($grp in ($checks | Group-Object Phase)) {
  [void]$md.AppendLine()
  [void]$md.AppendLine("### $($grp.Name)")
  [void]$md.AppendLine()
  foreach ($c in $grp.Group) { [void]$md.AppendLine("- $(if ($c.Ok) { 'PASS' } else { '**FAIL**' }) ``$($c.Table)``: $($c.What)") }
}
if ($notJudged.Count) {
  [void]$md.AppendLine()
  [void]$md.AppendLine('## Not judged')
  [void]$md.AppendLine()
  [void]$md.AppendLine('Too rare in the rolls to judge (more rolls, `-Rolls` or `-Kills`, would judge them):')
  [void]$md.AppendLine()
  foreach ($n in $notJudged) { [void]$md.AppendLine("- $n") }
}
[void]$md.AppendLine()
[void]$md.AppendLine('## Cost')
[void]$md.AppendLine()
[void]$md.AppendLine('Step 4 and loot by stage are worked out when the stages change and when the loot loads, never during a roll. Each time, as the server logged it:')
[void]$md.AppendLine()
foreach ($c in $costs) { [void]$md.AppendLine("- $c") }
if ($byStage.Count) {
  [void]$md.AppendLine()
  [void]$md.AppendLine("Last state logged: $($byStage[-1])")
}
if ($CheckOnly) { $report = Join-Path $runDir 'check.md' }
else { $reportDir = Join-Path $ws 'analysis\core'; New-Item -ItemType Directory -Force -Path $reportDir | Out-Null; $report = Join-Path $reportDir "loot-$Name.md" }
[IO.File]::WriteAllText($report, $md.ToString(), $utf8)

foreach ($c in $failed) { Write-Output "   FAIL [$($c.Phase)] $($c.Table): $($c.What)" }
if ($notJudged.Count) { Write-Output "   not judged (too rare in the rolls): $($notJudged.Count), listed in the report" }
Write-Output "== $result -> $report"
if ($failed.Count) { exit 1 }
exit 0
