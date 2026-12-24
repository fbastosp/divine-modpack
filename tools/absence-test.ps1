<#
.SYNOPSIS
  Test that locked content is absent from loot, mob drops, trades and enchanting (step 4 of the stages, in divine_unlocks: D-036, D-040).
.DESCRIPTION
  Boots the headless test server with an instance's mods (client-only jars and structure-spacing mods left out, T-20;
  its configs), our mods and the
  test player, and has the test player do what a player does to get things (the test kit of divine_tools: Absence):
    loot        roll every loot table (chests, fishing, bartering, archaeology, gifts, block drops) -Rolls times
    kills       kill -Kills of every mob that exists, through the game's own death path
    villagers   raise -Villagers villagers of every profession through levels 1 to 5
    merchants   meet -Wanderers merchants of each kind in -Merchants (the wandering trader; mods' own merchants)
                through the real trading screen
    enchanting  ask the enchanting table's choice -Enchant times per enchantable item and level
    bench       the average time of one loot roll
  in up to three fresh worlds with the same seed:
    rules       the design's rules in force; the tests run, then the stage opens by a real zombie kill
                (-Stage; the design's first stage by default) and they run again
    yardstick   the locked mods not installed at all, no rules: what "as without them" means
    norules     every mod installed, no rules: what the world holds once everything is open
  tools\Absence.java compares them: nothing locked may come out before the stage; every source must give as much
  and the same things as in the yardstick; after the stage, as much and the same things as with no rules. The records go to
  .cache\absence\<Name>\<Label>\, the report to analysis\core\<Name>-<Label>.md. Exit code 0 = PASS.
.EXAMPLE
  tools\absence-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Design docs\progression\test-design-everything.yaml -Name all65
.EXAMPLE
  tools\absence-test.ps1 -Instance "..\Eyes of Divine (Copy)" -Lock quark -Name quark -UnlocksJar .cache\step4\jars\divine_unlocks-old.jar -Label baseline
#>
param(
  [Parameter(Mandatory)][string]$Instance,
  [string]$Design,                 # a design file; or -Lock for a quick one
  [string[]]$Lock,                 # quick design: these mods behind one stage "test", opened by killing a zombie
  [string]$Stage,                  # the stage the "after" phase opens (default: the design's first)
  [string]$Name = 'absence',
  [string]$Label = 'run',
  [string]$StageJar,               # a divine_stage jar to test instead of building mods-src\divine_stage
  [string]$UnlocksJar,             # a divine_unlocks jar instead of building mods-src\divine_unlocks
  [string]$WorldgenJar,            # a divine_worldgen jar instead of building mods-src\divine_worldgen
  [string]$PatchesJar,             # a divine_patches jar instead of building mods-src\divine_patches
  [string[]]$Worlds = @('rules', 'yardstick', 'norules'),
  [int]$Rolls = 100,
  [int]$Kills = 20,
  [int]$Villagers = 20,
  [int]$Wanderers = 200,
  [string[]]$Merchants = @('minecraft:wandering_trader'),
  [int]$Enchant = 20,
  [switch]$Reload,                 # rules world: also time a /reload (the step's cost at a datapack reload)
  [switch]$BeforeOnly,             # rules world: only the tests before the stage (a baseline of what leaks)
  [switch]$MapLevels,              # villagers: also raise levels whose trades make maps (a small set, where the map search is quick)
  [string]$Memory = '5G'           # the server's heap: 5 GB peaked at 4.5 GB used and left 4 GB of this PC free (T-09)
)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$srvName = "abs-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srvName"
$runDir = Join-Path $ws ".cache\absence\$Name\$Label"
$utf8 = New-Object Text.UTF8Encoding($false)

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Send([string]$cmd) { (& $server -Name $srvName -Rcon $cmd -RconTimeoutSec 900) -join ' ' }
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}

New-Item -ItemType Directory -Force -Path $runDir | Out-Null
# only the records of the worlds this run makes are cleared: a rerun of one world keeps the others'
foreach ($w in $Worlds) { Get-ChildItem -LiteralPath $runDir -File -Filter "$w-*" | Remove-Item }

Write-Output '== builds'
if (-not $StageJar) { $StageJar = Build 'divine_stage' } # first: the others compile against it
if (-not $UnlocksJar) { $UnlocksJar = Build 'divine_unlocks' }
if (-not $WorldgenJar) { $WorldgenJar = Build 'divine_worldgen' }
if (-not $PatchesJar) { $PatchesJar = Build 'divine_patches' } # as they ship; without it a map search of Async Locator's keeps a stopping server alive (D-082)
$toolsJar = Build 'divine_tools'
Write-Output "   stage: $StageJar`n   unlocks: $UnlocksJar`n   worldgen: $WorldgenJar`n   tools: $toolsJar"

Write-Output '== the design'
$cfgDir = Join-Path $runDir 'config'
if ($Lock) {
  $Design = Join-Path $runDir 'design.yaml'
  [IO.File]::WriteAllText($Design, "stages:`n  - id: test`n    unlock: { kill: minecraft:zombie }`n    opens: [$($Lock -join ', ')]`n", $utf8)
}
if (-not $Design) { throw 'give -Design or -Lock' }
$r = Invoke-Native { & (Join-Path $PSScriptRoot 'progression.ps1') -Design $Design -Out $cfgDir }
if ($r.Code -ne 0) { throw "the design has a problem:`n$($r.Out)" }
$stageCfg = Join-Path $cfgDir 'config\divine_stage.json'
$stageJson = Get-Content -LiteralPath $stageCfg -Raw -Encoding UTF8 | ConvertFrom-Json
if (-not $Stage) { $Stage = $stageJson.stages[0].id }
# divine_worldgen keeps the same things out of world generation: it asks divine_stage (D-040), no config of its own
$lockedMods = @($stageJson.stages | ForEach-Object { $_.content } | Where-Object { $_ -notmatch '[:#*]' } | Sort-Object -Unique)
# the mobs whose kill opens a stage: never killed by the tests (that would open the stage before its time); the
# "after" phase opens -Stage by killing its own trigger mob, the real way, or by command when it has none
$triggerMobs = @(); $stageMob = $null
foreach ($s in $stageJson.stages) {
  if (-not $s.unlock) { continue }
  foreach ($c in $s.unlock.criteria.PSObject.Properties) {
    if ($c.Value.trigger -ne 'minecraft:player_killed_entity') { continue }
    foreach ($e in @($c.Value.conditions.entity)) { if ($e.predicate.type) { $triggerMobs += $e.predicate.type; if ($s.id -eq $Stage -and -not $stageMob) { $stageMob = $e.predicate.type } } }
  }
}
$except = (@($triggerMobs | Sort-Object -Unique) | ForEach-Object { "!$_" }) -join ' '
Write-Output "   stage opened in the 'after' phase: $Stage ($(if ($stageMob) { "by killing $stageMob" } else { 'by command' })); $($lockedMods.Count) whole mods locked; never killed by the tests: $(if ($except) { $except } else { 'none' })"

Write-Output '== which jars are client-only'
$inst = (Resolve-Path -LiteralPath $Instance).Path
$sidesOut = Join-Path $ws ".cache\absence\$Name\sides"
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesOut }
if ($r.Code -ne 0) { throw "Sides.java failed:`n$($r.Out)" }
$sides = Get-Content -LiteralPath (Join-Path $sidesOut 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json
$clientJars = @($sides | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
$lockedJars = @($sides | Where-Object { @($_.modIds | Where-Object { $lockedMods -contains $_ }).Count -gt 0 } | ForEach-Object { $_.file })

foreach ($w in $Worlds) {
  Write-Output "== world '$w'"
  $args1 = @{ Name = $srvName; ModsFrom = (Join-Path $inst 'mods'); ConfigFrom = $inst; ExtraMods = @($StageJar, $UnlocksJar, $WorldgenJar, $PatchesJar, $toolsJar); KeepRunning = $true; Memory = $Memory; ExcludeJars = $clientJars }
  if ($w -eq 'rules') { $args1.ExtraConfig = @($stageCfg) }
  if ($w -eq 'yardstick') { $args1.ExcludeJars = $clientJars + $lockedJars; Write-Output "   not installed: $($lockedJars.Count) jars" }
  for ($attempt = 1; $attempt -le 6; $attempt++) {
    $r = Invoke-Native { & $server @args1 }
    Write-Output ($r.Out -split "`n" | Select-Object -First 3)
    if ($r.Code -eq 0) { break }
    & $server -Name $srvName -Stop | Out-Null
    # without the locked mods, a mod that needs one of them can't load either: leave it out too, and try again
    $log = Get-Content -LiteralPath (Join-Path $srvDir 'logs\latest.log') -Raw -Encoding UTF8 -ErrorAction SilentlyContinue
    # Minecraft's colour marks (a section sign and one letter) come out of the log as a section sign or, in the
    # system's code page, as a replacement character: both are stripped before reading "Mod X requires Y"
    $needs = @([regex]::Matches(($log -replace "[$([char]0x00A7)$([char]0xFFFD)].", ''), 'Mod (\S+) requires (\S+)') | ForEach-Object { $_.Groups[1].Value } | Sort-Object -Unique)
    $more = @($sides | Where-Object { @($_.modIds | Where-Object { $needs -contains $_ }).Count -gt 0 } | ForEach-Object { $_.file } | Where-Object { $args1.ExcludeJars -notcontains $_ })
    if ($w -ne 'yardstick' -or -not $more) { throw "the server did not boot for world $w" }
    $args1.ExcludeJars = @($args1.ExcludeJars) + $more
    Write-Output "   also not installed (they need a locked mod): $($more -join ', ')"
  }
  if ($r.Code -ne 0) { throw "the server did not boot for world $w" }
  Remove-Item -LiteralPath (Join-Path $srvDir 'divine_testkit') -Recurse -Force -ErrorAction SilentlyContinue
  try {
    # the test player stands on the same spot in every world (T-14): what a mob is and drops, and some loot, follow
    # the biome under it (Ice and Fire's trolls), and each world's own spawn can sit elsewhere when its mods differ (3
    # blocks across and 14 down, into another biome, in a run of 2026-12-06). The spot is the first world's spawn,
    # kept in spot.txt for reruns of single worlds. Every world gets the same small stone floor there, with the space
    # above it cleared, and the player is put back on it as each phase starts: a spawn on a tree over a river once
    # left the player drifting 35 blocks downstream during a phase
    Send 'gamerule spawnRadius 0' | Out-Null
    $joined = Send 'testkit player spawn Tester'
    Write-Output "   $joined"
    $spotFile = Join-Path $runDir 'spot.txt'
    if (-not (Test-Path -LiteralPath $spotFile) -and $joined -match 'joined at (-?\d+) (-?\d+) (-?\d+)') { [IO.File]::WriteAllText($spotFile, "$($Matches[1]) $($Matches[2]) $($Matches[3])", $utf8) }
    $spot = @(((Get-Content -LiteralPath $spotFile -Raw).Trim() -split ' ') | ForEach-Object { [int]$_ })
    if ($spot.Count -ne 3) { throw "spot.txt holds no X Y Z: $spotFile" }
    function Put-OnSpot {
      $x, $y, $z = $spot
      Send "fill $($x - 4) $($y - 1) $($z - 4) $($x + 4) $($y - 1) $($z + 4) minecraft:stone" | Out-Null
      Send "fill $($x - 4) $y $($z - 4) $($x + 4) $($y + 4) $($z + 4) minecraft:air" | Out-Null
      Send "tp Tester $x.5 $y $z.5"
    }
    Write-Output "   $(Put-OnSpot)"
    $phases = if ($w -eq 'rules' -and -not $BeforeOnly) { @('before', 'after') } else { @('before') }
    foreach ($ph in $phases) {
      if ($ph -eq 'after') {
        if ($stageMob) { Write-Output "   $(Send "testkit kill Tester $stageMob")" }
        $list = Send 'divine stage list'
        Write-Output "   $list"
        if ($list -notmatch "\b$Stage\b") { Write-Output "   (the kill did not open $Stage; opening it by command)"; Write-Output "   $(Send "divine stage unlock $Stage")" }
        # D-038: now every villager whose trades no player has seen picks again when first right-clicked, and no other
        $rp = Send 'testkit repick Tester check after'
        Write-Output "   $rp"
        [IO.File]::WriteAllText((Join-Path $runDir "$w-after-repick.txt"), "$rp`n", $utf8)
      }
      $lab = "$w-$ph"
      $cmds = @("testkit loot Tester $Rolls $lab all", "testkit kills Tester $Kills $lab all $except", "testkit villagers Tester $Villagers $lab$(if ($MapLevels) { ' maps' })")
      foreach ($m in $Merchants) { $cmds += "testkit merchants Tester $m $Wanderers $lab" }
      $cmds += "testkit enchanting Tester $Enchant $lab"
      # back on the spot as each phase starts: what a kill leaves is gathered around the player (and where the mob died)
      $null = Put-OnSpot
      Write-Output "   $ph phase: $(Send 'data get entity Tester Pos')"
      foreach ($c in $cmds) {
        $t0 = Get-Date
        $ans = Send $c
        Write-Output ("   [{0,4:N0} s] {1}" -f ((Get-Date) - $t0).TotalSeconds, $ans)
      }
      if ($w -eq 'rules' -and $ph -eq 'before') {
        # D-038: villagers of five kinds (unseen, looked at for the first time now, looked at, traded, apprentice) pick
        # their trades now; right-clicked with no stage change since, none may pick again (the unseen ones aren't
        # looked at); the after phase checks them all again once the stage is open
        $mk = Send 'testkit repick Tester make 5'
        $rp = Send 'testkit repick Tester check before'
        Write-Output "   $mk"
        Write-Output "   $rp"
        [IO.File]::WriteAllText((Join-Path $runDir "$w-before-repick.txt"), "$mk`n$rp`n", $utf8)
      }
      $nets = Send 'divine nets'
      [IO.File]::WriteAllText((Join-Path $runDir "$w-$ph-nets.txt"), ($nets -replace ' \| ', "`n") + "`n", $utf8)
      if ($ph -eq 'before') {
        # the cost of a roll with the rules in force (before the stage), against the same in the other worlds
        $bench = Send 'testkit bench Tester 200'
        Write-Output "   $bench"
        [IO.File]::WriteAllText((Join-Path $runDir "$w-bench.txt"), "$bench`n", $utf8)
        if ($Reload -and $w -eq 'rules') {
          # step 4's share of a datapack reload, with the rules in force: divine_unlocks logs it
          $t0 = Get-Date
          Write-Output "   $(Send 'reload')"
          Start-Sleep -Seconds 30
          Write-Output ("   /reload: {0:N1} s until the next command" -f ((Get-Date) - $t0).TotalSeconds)
          Write-Output "   $(Send 'divine loot')"
        }
      }
    }
  } finally {
    & $server -Name $srvName -Stop | Out-Null
  }
  foreach ($f in Get-ChildItem -LiteralPath (Join-Path $srvDir 'divine_testkit') -Filter *.json -File -ErrorAction SilentlyContinue) { Copy-Item -LiteralPath $f.FullName -Destination $runDir -Force }
  $log = Join-Path $srvDir 'logs\latest.log'
  if (Test-Path -LiteralPath $log) {
    $lines = Get-Content -LiteralPath $log -Encoding UTF8 | Where-Object { $_ -match 'divine_(stage|unlocks): (step 4|loot|trades|enchant|nets|recipes|stage|open stages|potion|quiet)' -or $_ -match 'Done \(' }
    [IO.File]::WriteAllText((Join-Path $runDir "$w-log.txt"), (($lines | ForEach-Object { $_ -replace '^\[[^\]]*\] \[[^\]]*\] ', '' }) -join "`n") + "`n", $utf8)
  }
}

Write-Output '== compare'
$out = Join-Path $ws 'analysis\core'
New-Item -ItemType Directory -Force -Path $out | Out-Null
$md = Join-Path $out "$Name-$Label.md"
$r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Absence.java') $runDir $md "$Name ($Label)" }
Write-Output $r.Out
exit $r.Code
