<#
.SYNOPSIS
  Measures the finders (the search work, D-083; docs/guides/test-tools.md, "The finders"): how long each finder's search
  takes, what it costs the server's main thread while it runs, and how fast fresh land is made, on vanilla or on an
  instance's mods, with or without some jars (Structure Layout Optimizer). It judges nothing: it reports numbers, the
  same way each time, so a run before a change can be read against a run after it.
.DESCRIPTION
  One server per run (seed divine): vanilla with our shipping mods and the test kit, or an instance's mods and settings
  (-Instance: client-only jars and the structure-spacing mods left out, T-20), plus -With (jars added) and minus
  -Without (name patterns of the instance's jars left out).
  Parts (-Parts; give one per run: the finders part brings a design and more mods, which the land part must not have):
    land     fresh land far from everything: a square of structure starts only (-StartsRadius, 48: 9,409 chunks) and a
             square of whole chunks (-LandRadius, 8: 289 chunks), each timed by divine_worldgen's survey (the time
             inside the game's own chunk making); the structure starts counted by id, so two runs on the same land can
             be seen to hold the same structures.
    finders  each finder searched from a spot of its own, in land never made: treasure maps in chests to a near, a
             middling and a far structure and a cartographer's map trade (Async Locator's thread, with divine_patches'
             fixes and the pack's settings for it), Explorer's Compass for the same three structures and for one that
             can't exist, Nature's Compass for a near, a middling and a rare biome and for one the dimension doesn't
             have. For each: its time, where it pointed, and the server's ticks while it ran (the test kit's "ticks"
             watch): the longest, how many over 55 ms (on time a tick is 50 ms, give or take the timer), and what the server thread was doing in their time past 50 ms.
             First an idle stretch (what the pack costs by itself, T-07) and a search run on the server thread on
             purpose (/locate from the remote console): the watch must show it as one long tick, or it sees nothing
             (T-15). The design docs\progression\test-design-finders.yaml (the desert pyramid rare: the far search;
             the mansion at 0: what can't exist), the datapack tests\finders\divinefinders, Async Locator and both
             compasses (-AsyncLocator, -Compasses; an instance's own compass jars are left out for them).
  Records: .cache\finders\<Name>\ (run.log, the surveys, the tick records, the server's log); report:
  analysis\worldgen\finders-<Name>.md. One large server at a time (T-09, T-19); run it while the PC does nothing else:
  it measures time.
.EXAMPLE
  tools\finders-measure.ps1 -Name old-land-noslo -Instance "..\Eyes of Divine (Copy)" -Parts land
.EXAMPLE
  tools\finders-measure.ps1 -Name vanilla -Parts finders
.EXAMPLE
  tools\finders-measure.ps1 -Name old-slo -Instance "..\Eyes of Divine (Copy)" -Parts finders -With .cache\eval\search-mods\instance\mods\structure_layout_optimizer-forge-1.0.12.jar
#>
param(
  [string]$Name = 'vanilla',
  [string]$Instance,                 # an instance folder: its mods and settings instead of vanilla
  [string[]]$With = @(),             # jars added to the server
  [string[]]$Without = @(),          # name patterns of the instance's jars left out
  [string[]]$Parts = @('finders'),
  [string]$Jars,                     # our mods' jars (and divine_tools) from this folder instead of building them
  [string]$Memory,
  [int]$StartsRadius = 48,
  [int]$LandRadius = 8,
  [string]$AsyncLocator,             # Async Locator's jar (the finders part)
  [string[]]$Compasses,              # the two compasses' jars (the finders part)
  [string[]]$ExtraConfig = @(),      # more settings files for the server (a fix switched off)
  [int]$SearchMinutes = 40           # a search still running after this long is stopped and reported so
)
$ErrorActionPreference = 'Stop'
$Parts = @($Parts | ForEach-Object { $_ -split ',' } | Where-Object { $_ })   # -File hands a list over as one word
$ws = Split-Path -Parent $PSScriptRoot
$server = Join-Path $PSScriptRoot 'server.ps1'
$srv = "fm-$Name"
$srvDir = Join-Path $ws ".cache\servers\$srv"
$runDir = Join-Path $ws ".cache\finders\$Name"
$utf8 = New-Object Text.UTF8Encoding($false)
if (-not $Memory) { $Memory = if ($Instance) { '6G' } else { '3G' } }
$finders = $Parts -contains 'finders'
if ($finders -and $Parts.Count -gt 1) { throw 'give the finders part a run of its own: it brings a design and more mods, which the land part must not have' }

function Invoke-Native([scriptblock]$Block) {
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { $o = & $Block 2>&1 | ForEach-Object { "$_" }; $code = $LASTEXITCODE } finally { $ErrorActionPreference = $old }
  [pscustomobject]@{ Out = ($o -join "`n"); Code = $code }
}
function Build([string]$project) {
  $r = Invoke-Native { & (Join-Path $PSScriptRoot 'build-mod.ps1') $project }
  if ($r.Code -ne 0) { throw "build of $project failed:`n$($r.Out)" }
  ($r.Out -split "`n" | Where-Object { $_ -match "$project-.*\.jar$" } | Select-Object -Last 1).Trim()
}
# The run's own log, written with retries: a watch may hold the file open at that instant (T-33)
function Say([string]$text) {
  $line = "[{0}] {1}" -f (Get-Date -Format 'HH:mm:ss'), $text
  Write-Output $line | Out-Host
  for ($i = 0; $i -lt 20; $i++) {
    try { [IO.File]::AppendAllText((Join-Path $runDir 'run.log'), $line + "`n", $utf8); break } catch { Start-Sleep -Milliseconds 200 }
  }
}
function Short([string]$s, [int]$max = 160) { $s = ($s -replace '\s+', ' ').Trim(); if ($s.Length -gt $max) { $s.Substring(0, $max) + '...' } else { $s } }

# ---------------------------------------------------------------- one RCON connection for the run
$script:client = $null; $script:stream = $null
function Rcon-Send([int]$id, [int]$type, [string]$body) {
  $payload = [Text.Encoding]::UTF8.GetBytes($body); $len = 10 + $payload.Length
  $buf = New-Object byte[] (4 + $len)
  [BitConverter]::GetBytes($len).CopyTo($buf, 0); [BitConverter]::GetBytes($id).CopyTo($buf, 4); [BitConverter]::GetBytes($type).CopyTo($buf, 8)
  $payload.CopyTo($buf, 12); $script:stream.Write($buf, 0, $buf.Length)
}
function Rcon-Recv {
  $hdr = New-Object byte[] 4; $k = 0
  while ($k -lt 4) { $r = $script:stream.Read($hdr, $k, 4 - $k); if ($r -le 0) { throw 'RCON connection closed' }; $k += $r }
  $len = [BitConverter]::ToInt32($hdr, 0); $data = New-Object byte[] $len; $k = 0
  while ($k -lt $len) { $r = $script:stream.Read($data, $k, $len - $k); if ($r -le 0) { throw 'RCON connection closed' }; $k += $r }
  [pscustomobject]@{ Id = [BitConverter]::ToInt32($data, 0); Body = [Text.Encoding]::UTF8.GetString($data, 8, [Math]::Max(0, $len - 10)) }
}
function Rcon-Open {
  $password = (Get-Content -LiteralPath (Join-Path $srvDir 'rcon.secret') -Raw).Trim()
  $script:client = New-Object Net.Sockets.TcpClient('127.0.0.1', 25576)
  $script:stream = $script:client.GetStream(); $script:stream.ReadTimeout = 3600000   # a search on the server thread answers when it ends
  Rcon-Send 1 3 $password; if ((Rcon-Recv).Id -eq -1) { throw 'RCON authentication failed' }
}
# A command's whole answer: the server cuts one longer than 4096 bytes into several packets, and a reader that takes
# one packet per command then reads every later answer one command late (T-46). Once the first packet is in, a request
# of a kind the server doesn't know is sent, and every packet before the answer to that one belongs to the command.
# (Only then: the server takes one request per read, and two arriving together end the connection.)
function Rcon-Ask([string]$cmd) {
  Rcon-Send 2 2 $cmd
  $p = Rcon-Recv
  $all = New-Object Text.StringBuilder; [void]$all.Append($p.Body)
  try {
    Rcon-Send 3 100 ''
    while ($true) { $p = Rcon-Recv; if ($p.Id -ne 2) { break }; [void]$all.Append($p.Body) }
  } catch { try { $script:client.Close() } catch { } }   # the command has run and its answer's start is in: it is not sent a second time
  $all.ToString()
}
function Rcon([string]$cmd) {
  try { Rcon-Ask $cmd }
  catch { try { $script:client.Close() } catch { }; Rcon-Open; Rcon-Ask $cmd }
}
function Server-Alive { [bool](Get-Process -Id ([int](Get-Content -LiteralPath (Join-Path $srvDir 'server.pid') -ErrorAction SilentlyContinue)) -ErrorAction SilentlyContinue) }
function Wait-File([string]$file, [int]$minutes) {
  $deadline = (Get-Date).AddMinutes($minutes)
  while ((Get-Date) -lt $deadline) {
    if (Test-Path -LiteralPath $file) { Start-Sleep -Seconds 2; return $true }
    if (-not (Server-Alive)) { throw "the server ended while waiting for $file" }
    Start-Sleep -Seconds 5
  }
  $false
}
function Wait-Until([scriptblock]$cond, [int]$sec) {
  $deadline = (Get-Date).AddSeconds($sec)
  while ((Get-Date) -lt $deadline) { if (& $cond) { return $true }; Start-Sleep -Milliseconds 500 }
  return [bool](& $cond)
}
function Log-Text { $f = Join-Path $srvDir 'logs\latest.log'; if (-not (Test-Path -LiteralPath $f)) { return '' }; $fs = [IO.File]::Open($f, 'Open', 'Read', 'ReadWrite'); try { (New-Object IO.StreamReader($fs)).ReadToEnd() } finally { $fs.Close() } }

if (Test-Path -LiteralPath $runDir) { Remove-Item -LiteralPath $runDir -Recurse -Force }
New-Item -ItemType Directory -Force -Path $runDir | Out-Null

# ---------------------------------------------------------------- the server's jars and settings
if ($Jars) {
  $ours = @(Get-ChildItem -LiteralPath $Jars -Filter *.jar -File | Where-Object { $_.Name -match '^divine_(stage|unlocks|worldgen|patches|tools)-' } | ForEach-Object { $_.FullName })
  if ($ours.Count -ne 5) { throw "-Jars: expected our four shipping mods' jars and divine_tools' in $Jars, found $($ours.Count)" }
  $built = "from $(Split-Path -Leaf $Jars)"
} else {
  Say 'building our mods (divine_stage first: the others compile against it) and the test kit'
  $ours = @((Build 'divine_stage'), (Build 'divine_unlocks'), (Build 'divine_worldgen'), (Build 'divine_patches'), (Build 'divine_tools'))
  $built = 'this build'
}
$withJars = @($With | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$withoutPatterns = @($Without | ForEach-Object { $_ -split ',' } | Where-Object { $_ })
$config = @($ExtraConfig | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
$farStructure = 'minecraft:desert_pyramid'
if ($finders) {
  if (-not $AsyncLocator) { $AsyncLocator = Join-Path $ws '.cache\eval\search-mods\instance\mods\async-locator-forge-1.20-1.3.0.jar' }
  if (-not $Compasses) { $Compasses = @((Join-Path $ws '.cache\eval\finders\new-jars\ExplorersCompass-1.20.1-1.4.0-forge.jar'), (Join-Path $ws '.cache\eval\finders\new-jars\NaturesCompass-1.20.1-1.12.0-forge.jar')) }
  $withJars += @((Resolve-Path -LiteralPath $AsyncLocator).Path) + @($Compasses | ForEach-Object { $_ -split ',' } | Where-Object { $_ } | ForEach-Object { (Resolve-Path -LiteralPath $_).Path })
  $withoutPatterns += @('ExplorersCompass-*', 'NaturesCompass-*', 'async-locator-*')   # the instance's own, if it has them: the given ones are used
  # the design: the far structure rare, the mansion at 0. Where YUNG's Better Desert Temples is installed it switches
  # vanilla's desert pyramid off in code, and its own temple is the far structure, as rare (a copy of the design)
  $design = Join-Path $ws 'docs\progression\test-design-finders.yaml'
  if ($Instance -and @(Get-ChildItem -LiteralPath (Join-Path (Resolve-Path -LiteralPath $Instance).Path 'mods') -Filter 'YungsBetterDesertTemples*.jar' -File).Count) {
    $farStructure = 'betterdeserttemples:desert_temple'
    $text = [IO.File]::ReadAllText($design, $utf8)
    $design = Join-Path $runDir 'design-instance.yaml'
    [IO.File]::WriteAllText($design, ($text -replace '(?m)^structures:\r?\n', "structures:`n  betterdeserttemples:desert_temple: 0.02`n"), $utf8)
  }
  $gen = Join-Path $runDir 'generated'
  $r = Invoke-Native { & java (Join-Path $PSScriptRoot 'Progression.java') $design $gen }
  if ($r.Code -ne 0) { throw "the design has errors:`n$($r.Out)" }
  $config += @((Join-Path $gen 'config\divine_stage.json'), (Join-Path $gen 'config\divine_worldgen.json'), (Join-Path $ws 'pack\defaultconfigs\asynclocator-server.toml'))
}
$boot = @{ Name = $srv; ExtraMods = @($ours + $withJars); KeepRunning = $true; Memory = $Memory; TimeoutSec = 1800 }
if ($config.Count) { $boot.ExtraConfig = $config }
if ($Instance) {
  $inst = (Resolve-Path -LiteralPath $Instance).Path
  $sidesDir = Join-Path $runDir 'sides'
  $sr = Invoke-Native { & java (Join-Path $PSScriptRoot 'Sides.java') (Join-Path $inst 'mods') $sidesDir }
  if ($sr.Code -ne 0) { throw "Sides.java failed:`n$($sr.Out)" }
  $exclude = @((Get-Content -LiteralPath (Join-Path $sidesDir 'sides.json') -Raw -Encoding UTF8 | ConvertFrom-Json) | Where-Object { $_.side -eq 'client' } | ForEach-Object { $_.file })
  $left = @()
  foreach ($pattern in $withoutPatterns) {
    $left += @(Get-ChildItem -LiteralPath (Join-Path $inst 'mods') -Filter *.jar -File | Where-Object { $_.Name -like $pattern } | ForEach-Object { $_.Name })
  }
  $boot.ModsFrom = Join-Path $inst 'mods'; $boot.ConfigFrom = $inst; $boot.ExcludeJars = @($exclude + $left)
  $setting = "the mods and settings of $(Split-Path -Leaf $inst) (client-only jars left out$(if ($left.Count) { '; left out too: ' + ($left -join ', ') }))"
} else {
  $noMods = Join-Path $runDir 'no-mods'; New-Item -ItemType Directory -Force -Path $noMods | Out-Null
  $boot.ModsFrom = $noMods
  $setting = 'vanilla 1.20.1'
}
if ($withJars.Count) { $setting += '; added: ' + (($withJars | ForEach-Object { Split-Path -Leaf $_ }) -join ', ') }

$L = New-Object System.Collections.Generic.List[string]
$L.Add("# Finders, measured: $Name"); $L.Add('')
$L.Add("Generated by ``tools\finders-measure.ps1`` on $(Get-Date -Format 'yyyy-MM-dd HH:mm'). $setting, with our shipping mods and the test kit ($built), seed ``divine``, the server given $Memory. Part: $($Parts -join ', '). It measures and judges nothing.")
$L.Add('')

try {
  Say "booting $srv ($setting)"
  $t0 = Get-Date
  $r = Invoke-Native { & $server @boot }
  ($r.Out -split "`n" | Where-Object { $_ -match 'hook check|RESULT|ERROR/FATAL|jars in mods' }) | ForEach-Object { Say "boot> $_" }
  if ($r.Code -ne 0) { throw "the server $srv did not boot:`n$($r.Out)" }
  $bootLine = ($r.Out -split "`n" | Where-Object { $_ -match 'jars in mods' } | Select-Object -First 1)
  $jarCount = if ($bootLine -match 'jars in mods/: (\d+)') { $Matches[1] } else { '?' }
  $doneSec = if ($bootLine -match 'Done: ([\d\.,]+)s') { $Matches[1] } else { '?' }
  $L.Add("- The server: $jarCount jars, ""Done"" after $doneSec s (the server's own count), $([int]((Get-Date) - $t0).TotalSeconds) s with the files copied.")
  Rcon-Open
  Rcon 'gamerule doMobSpawning false' | Out-Null

  # -------------------------------------------------------------- land
  if ($Parts -contains 'land') {
    $out = Join-Path $srvDir 'divine_worldgen'
    $surveys = @(
      @{ Id = 'starts'; Cmd = "divineworldgen survey fm-starts 40000 40000 $StartsRadius starts"; File = 'survey-fm-starts.json'; What = 'structure starts only' },
      @{ Id = 'land';   Cmd = "divineworldgen survey fm-land -40000 40000 $LandRadius";          File = 'survey-fm-land.json';   What = 'whole chunks' }
    )
    $L.Add(''); $L.Add('## Fresh land'); $L.Add('')
    $L.Add('| what | chunks | time in the game''s chunk making | per chunk | structure starts | wall time |'); $L.Add('|---|---|---|---|---|---|')
    foreach ($s in $surveys) {
      $file = Join-Path $out $s.File
      if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file }   # T-30
      Say "land: $($s.Cmd)"
      $w0 = Get-Date
      Rcon $s.Cmd | Out-Null
      if (-not (Wait-File $file 180)) { throw "the survey $($s.Id) did not finish in 3 hours" }
      $wall = ((Get-Date) - $w0).TotalSeconds
      Copy-Item -LiteralPath $file -Destination (Join-Path $runDir $s.File) -Force
      $j = Get-Content -LiteralPath $file -Raw -Encoding UTF8 | ConvertFrom-Json
      $starts = 0; $kinds = 0
      if ($j.structures) { foreach ($p in $j.structures.PSObject.Properties) { $starts += [int]$p.Value; $kinds++ } }
      Say ("land: {0}: {1} chunks, {2:N1} s in chunk making, {3:N1} ms a chunk, {4} structure starts of {5} kinds, {6:N0} s wall" -f $s.Id, $j.chunks, ($j.generationMs / 1000), $j.msPerChunk, $starts, $kinds, $wall)
      $L.Add(("| {0} | {1} | {2:N1} s | {3:N1} ms | {4} of {5} kinds | {6:N0} s |" -f $s.What, $j.chunks, ($j.generationMs / 1000), $j.msPerChunk, $starts, $kinds, $wall))
    }
    $L.Add('')
    $L.Add('The squares: structure starts around block 40000 40000, whole chunks around -40000 40000, the same in every run. The time is counted inside the game''s own chunk making (the survey works about 40 ms of each tick). The surveys, with every structure start by id: `.cache\finders\' + $Name + '\`.')
  }

  # -------------------------------------------------------------- finders
  if ($finders) {
    $kit = Join-Path $srvDir 'divine_testkit'
    Copy-Item -Recurse -Force (Join-Path $ws 'tests\finders\divinefinders') (Join-Path $srvDir 'world\datapacks\divinefinders')
    Rcon 'reload' | Out-Null   # a reload runs alongside the server: seconds on vanilla, longer with many mods
    if (-not (Wait-Until { (Rcon 'datapack list enabled') -match 'divinefinders' } 300)) { throw 'the test datapack did not load' }
    Start-Sleep -Seconds 5
    Rcon 'testkit player spawn Tester' | Out-Null
    foreach ($e in @('resistance infinite 4', 'water_breathing infinite 0', 'fire_resistance infinite 0', 'saturation infinite 0')) { Rcon "effect give Tester minecraft:$e true" | Out-Null }   # a dead player isn't ticked (T-43)

    # Async Locator's own log: a search begins ("Trying to locate") and ends ("Found ... (took" / "No ... found (took")
    function Searches-Begun { ([regex]::Matches((Log-Text), 'Async Locator -> Trying to locate')).Count }
    function Searches-Ended { ([regex]::Matches((Log-Text), 'Async Locator -> (Found .* \(took|No .* found \(took)')).Count }
    function Wait-Idle([int]$sec) {
      $deadline = (Get-Date).AddSeconds($sec); $since = $null
      while ((Get-Date) -lt $deadline) {
        if ((Searches-Begun) -eq (Searches-Ended)) { if (-not $since) { $since = Get-Date } elseif (((Get-Date) - $since).TotalSeconds -ge 3) { return $true } } else { $since = $null }
        Start-Sleep -Milliseconds 500
      }
      $false
    }
    # Async Locator's answers since a count of them: each as found/nothing, its place, its own time (whole milliseconds,
    # grouped as the system writes numbers: only the digits count)
    function Answers-Since([int]$n) {
      $ms = [regex]::Matches((Log-Text), 'Async Locator -> (?:Found (?<what>.*?) at BlockPos\{x=(?<x>-?\d+), y=-?\d+, z=(?<z>-?\d+)\} \(took (?<t>[^)]*?)ms\)|No (?<none>.*?) found \(took (?<t2>[^)]*?)ms\))')
      $out = @()
      for ($i = $n; $i -lt $ms.Count; $i++) {
        $m = $ms[$i]
        if ($m.Groups['x'].Success) { $out += [pscustomobject]@{ Found = $true; X = [int]$m.Groups['x'].Value; Z = [int]$m.Groups['z'].Value; Ms = [double]($m.Groups['t'].Value -replace '\D', '') } }
        else { $out += [pscustomobject]@{ Found = $false; X = 0; Z = 0; Ms = [double]($m.Groups['t2'].Value -replace '\D', '') } }
      }
      , $out
    }
    function Is-StandIn([string]$snbt) { $snbt -match 'asynclocator\.locating' }
    function Is-Filled([string]$snbt) { ($snbt -match 'filled_map') -and ($snbt -match '\bmap: \d+') -and -not (Is-StandIn $snbt) }
    # A spot ready: its chunk forced to stay loaded (once: a second forceload of a chunk clears the game's mark that its
    # list changed, T-43), and a marker summoned there found (with many mods a chunk's entities show up seconds later, T-40)
    $script:forced = @{}
    function Ready-Spot([int]$x, [int]$y, [int]$z) {
      $key = '{0} {1}' -f [Math]::Floor($x / 16), [Math]::Floor($z / 16)
      if (-not $script:forced.ContainsKey($key)) { $script:forced[$key] = $true; Rcon "forceload add $x $z" | Out-Null }
      $null = Wait-Until { (Rcon "execute if loaded $x $y $z") -match 'passed' } 300
      Rcon "summon marker $x $y $z {Tags:[`"divine_ready`"]}" | Out-Null
      $ok = Wait-Until { (Rcon 'data get entity @e[type=marker,tag=divine_ready,limit=1] Pos') -notmatch 'No entity' } 300
      Rcon 'kill @e[type=marker,tag=divine_ready]' | Out-Null
      if (-not $ok) { Say "(the spot $x $y $z never showed its entities)" }
    }
    # The tick watch around a step: started, the step run, stopped; its record read
    function Watch-Start([string]$id) {
      $f = Join-Path $kit "ticks-$id.json"; if (Test-Path -LiteralPath $f) { Remove-Item -LiteralPath $f }   # T-30
      $a = Rcon "testkit ticks start $id"
      if ($a -notmatch 'watching') { throw "the tick watch did not start: $a" }
    }
    function Watch-Stop([string]$id) {
      Rcon 'testkit ticks stop' | Out-Null
      $f = Join-Path $kit "ticks-$id.json"
      if (-not (Wait-Until { Test-Path -LiteralPath $f } 30)) { throw "the tick record $id was not written" }
      Copy-Item -LiteralPath $f -Destination (Join-Path $runDir "ticks-$id.json") -Force
      Get-Content -LiteralPath $f -Raw -Encoding UTF8 | ConvertFrom-Json
    }
    function Kinds-Of($table, [switch]$Named) {
      $parts = @()
      if ($table) { foreach ($p in $table.PSObject.Properties) { if ([double]$p.Value -ge 1 -and -not ($Named -and $p.Name -eq 'other')) { $parts += ('{0} {1:N0} ms' -f $p.Name, [double]$p.Value) } } }
      if ($parts.Count) { $parts -join '; ' } else { '-' }
    }
    function Kinds-Text($t) { Kinds-Of $t.overMsByKind }
    # all the time the server thread spent in each named kind of work, long tick or not (what the game does otherwise, "other", left out)
    function Work-Text($t) { Kinds-Of $t.msByKind -Named }
    $rows = New-Object System.Collections.Generic.List[object]
    function Row([string]$finder, [string]$target, [string]$from, [string]$result, [string]$time, $t, [string]$note) {
      $rows.Add([pscustomobject]@{ Finder = $finder; Target = $target; From = $from; Result = $result; Time = $time; T = $t; Note = $note })
      Say ("{0} / {1} from {2}: {3}; {4}; ticks: longest {5:N0} ms, over 55 ms: {6}, {7:N0} ms past 50 in all ({8}); the server thread's search work in all: {10}{9}" -f $finder, $target, $from, $result, $time, $t.longestMs, $t.over55, $t.overMs, (Kinds-Text $t), $(if ($note) { "; $note" } else { '' }), (Work-Text $t))
    }
    function Dist([int]$x0, [int]$z0, [int]$x, [int]$z) { [int][Math]::Sqrt([double]($x - $x0) * ($x - $x0) + [double]($z - $z0) * ($z - $z0)) }

    # --- what the pack costs by itself: an idle stretch (T-07)
    Start-Sleep -Seconds 20
    Watch-Start 'idle'; Start-Sleep -Seconds 30; $idle = Watch-Stop 'idle'
    Row 'nothing (30 s idle)' '-' '-' '-' '-' $idle ''

    # --- the watch's own control (T-15): a search run on the server thread on purpose (/locate from the remote console is
    # never Async Locator's) must show as a long tick spent in "a search on the server thread"
    Watch-Start 'control'
    $c0 = Get-Date
    $ca = Rcon "execute positioned -15000 64 -15000 run locate structure $farStructure"
    $csec = ((Get-Date) - $c0).TotalSeconds
    $control = Watch-Stop 'control'
    Row '/locate on the server thread (the control)' $farStructure '-15000 -15000' (Short $ca 70) ('{0:N1} s' -f $csec) $control ''
    $searchKindMs = 0.0
    if ($control.overMsByKind) { foreach ($p in $control.overMsByKind.PSObject.Properties) { if ($p.Name -like 'a search on the server thread*') { $searchKindMs += [double]$p.Value } } }
    $controlOk = ($control.longestMs -ge [Math]::Min(500, $csec * 1000 * 0.5)) -and ($searchKindMs -ge 0.5 * [double]$control.overMs)
    $controlText = if ($controlOk) { "The watch sees a search on the server thread: one tick of $('{0:N0}' -f $control.longestMs) ms for a /locate that took $('{0:N1}' -f $csec) s, $('{0:N0}' -f $searchKindMs) of its $('{0:N0}' -f $control.overMs) ms over 50 ms named as a search on the server thread." }
                   else { "**The watch did NOT show the control** (a /locate of $('{0:N1}' -f $csec) s on the server thread: longest tick $('{0:N0}' -f $control.longestMs) ms, $('{0:N0}' -f $searchKindMs) ms named as a search): its numbers below can't be trusted." }
    Say $controlText

    # --- treasure maps in chests (Async Locator's thread): the chest's loot is made by a comparator reading it
    $chests = @(@{ Id = 'chest-near'; Table = 'near_map'; X = 10000; Z = 10000 }, @{ Id = 'chest-mid'; Table = 'mid_map'; X = 10000; Z = -10000 }, @{ Id = 'chest-far'; Table = 'far_map'; X = -10000; Z = 10000 })
    foreach ($c in $chests) {
      Ready-Spot $c.X 300 $c.Z
      $null = Wait-Idle 1800
      $e0 = Searches-Ended
      Watch-Start $c.Id
      Rcon "setblock $($c.X) 300 $($c.Z) chest{LootTable:`"divinefinders:$($c.Table)`"}" | Out-Null
      Rcon "setblock $($c.X + 1) 299 $($c.Z) stone" | Out-Null
      Rcon "setblock $($c.X + 1) 300 $($c.Z) comparator[facing=west]" | Out-Null
      Rcon "setblock $($c.X + 1) 300 $($c.Z + 1) stone" | Out-Null
      $answered = Wait-Until { (Searches-Ended) -ge $e0 + 1 } ($SearchMinutes * 60)
      $a = @(Answers-Since $e0) | Select-Object -First 1
      # the map itself is made on the server thread once the answer is back (its picture drawn): wait for it, then 2 s more
      $filled = $false
      if ($answered -and $a.Found) { $filled = Wait-Until { Is-Filled (Rcon "data get block $($c.X) 300 $($c.Z) Items") } 300 }
      Start-Sleep -Seconds 2
      $t = Watch-Stop $c.Id
      $result = if (-not $answered) { "no answer in $SearchMinutes min" } elseif ($a.Found) { "found at $($a.X) $($a.Z) ($(Dist $c.X $c.Z $a.X $a.Z) blocks)$(if (-not $filled) { ', the map NOT filled' })" } else { 'nothing found' }
      Row 'a treasure map in a chest' "divinefinders:$($c.Table)" "$($c.X) $($c.Z)" $result $(if ($answered) { '{0:N1} s' -f ($a.Ms / 1000) } else { '-' }) $t ''
    }

    # --- a cartographer's map trade (level 2: the ocean explorer map), read once the villager is found
    $vx = -10000; $vz = -10000
    Ready-Spot $vx 200 $vz
    $null = Wait-Idle 1800
    $e0 = Searches-Ended; $b0 = Searches-Begun
    Watch-Start 'trade'
    Rcon "summon villager $vx 200 $vz {VillagerData:{profession:`"minecraft:cartographer`",level:2,type:`"minecraft:plains`"},NoAI:1b,NoGravity:1b,Silent:1b,Invulnerable:1b}" | Out-Null
    $offersCmd = "data get entity @e[type=villager,limit=1,sort=nearest,x=$vx,y=200,z=$vz,distance=..4] Offers.Recipes"
    $null = Wait-Until { (Rcon $offersCmd) -match 'Recipes|sell|\[\]' } 60
    Start-Sleep -Seconds 2
    $asked = (Searches-Begun) - $b0
    $answered = $true
    if ($asked -gt 0) { $answered = Wait-Until { (Searches-Ended) -ge $e0 + $asked } ($SearchMinutes * 60) }
    $as = @(Answers-Since $e0)
    if ($asked -gt 0 -and $answered) { $null = Wait-Until { $o = Rcon $offersCmd; -not (Is-StandIn $o) } 300 }
    Start-Sleep -Seconds 2
    $t = Watch-Stop 'trade'
    $result = if ($asked -eq 0) { 'no map trade picked' } elseif (-not $answered) { "no answer in $SearchMinutes min" } else { (@($as | ForEach-Object { if ($_.Found) { "found at $($_.X) $($_.Z) ($(Dist $vx $vz $_.X $_.Z) blocks)" } else { 'nothing found' } }) -join '; ') }
    Row 'a cartographer''s map trade (level 2)' 'its trades'' own' "$vx $vz" $result $(if ($asked -gt 0 -and $answered) { (@($as | ForEach-Object { '{0:N1} s' -f ($_.Ms / 1000) }) -join '; ') } else { '-' }) $t $(if ($asked -gt 1) { "$asked map searches, one after the other" } else { '' })

    # --- the compasses: the test player searches from a spot of its own for each target
    function Compass-Step([string]$kind, [string]$label, [string]$target, [int]$x, [int]$z, [string]$id) {
      Ready-Spot $x 200 $z
      Rcon "fill $($x - 1) 199 $($z - 1) $($x + 1) 199 $($z + 1) stone" | Out-Null   # the floor first: a player falls from the moment it arrives
      Rcon "testkit tp Tester $x 200 $z" | Out-Null
      Start-Sleep -Seconds 3
      $null = Wait-Idle 600
      Watch-Start $id
      $a = Rcon "testkit compass search Tester $kind $target"
      if ($a -notmatch 'searches with') { $t = Watch-Stop $id; Row $label $target "$x $z" (Short $a 90) '-' $t 'the search did not start'; return }
      $deadline = (Get-Date).AddMinutes($SearchMinutes); $res = ''
      while ((Get-Date) -lt $deadline) { $res = Rcon "testkit compass result Tester $kind"; if ($res -notmatch 'SEARCHING') { break }; Start-Sleep -Seconds 1 }
      $note = ''
      if ($res -match 'SEARCHING') { $note = "still searching after $SearchMinutes min: stopped ($(Short ($res -replace '^testkit: ', '') 60))"; $res = Rcon "testkit compass stop Tester $kind" }
      Start-Sleep -Seconds 1
      $t = Watch-Stop $id
      $time = if ($res -match 'after ([\d\.]+) ms') { '{0:N1} s' -f ([double]$Matches[1] / 1000) } else { '-' }
      $result = if ($res -match 'FOUND at (-?\d+) (-?\d+) \((\d+) blocks\).*samples (\d+)') { "found at $($Matches[1]) $($Matches[2]) ($($Matches[3]) blocks), $($Matches[4]) samples" }
                elseif ($res -match 'NOT_FOUND.*radius (\d+), samples (\d+)') { "not found (radius $($Matches[1]), $($Matches[2]) samples)" } else { Short ($res -replace '^testkit: ', '') 80 }
      Row $label $target "$x $z" $result $time $t $note
    }
    # the right-click that opens a compass: its list gathered and sent, on the server thread
    foreach ($k in @('explorer', 'nature')) {
      $item = if ($k -eq 'explorer') { 'explorerscompass:explorerscompass' } else { 'naturescompass:naturescompass' }
      Rcon 'clear Tester' | Out-Null
      Rcon "testkit give Tester $item 1" | Out-Null
      Start-Sleep -Seconds 1
      Watch-Start "use-$k"
      $u = Rcon 'testkit use Tester'
      Start-Sleep -Seconds 2
      $t = Watch-Stop "use-$k"
      $li = Rcon "testkit compass list Tester $k measure"
      Row "$(if ($k -eq 'explorer') { 'Explorer''s Compass' } else { 'Nature''s Compass' }): the right-click that opens it" 'its list' 'the spawn' (Short ($li -replace '^testkit: ', '') 90) $(if ($u -match 'in ([\d\.]+) ms') { "$($Matches[1]) ms" } else { '-' }) $t ''
      Rcon 'clear Tester' | Out-Null
    }
    Compass-Step 'explorer' 'Explorer''s Compass' 'minecraft:village_plains' 20000 20000 'explorer-near'
    Compass-Step 'explorer' 'Explorer''s Compass' 'minecraft:ancient_city' 20000 -20000 'explorer-mid'
    Compass-Step 'explorer' 'Explorer''s Compass' $farStructure -20000 20000 'explorer-far'
    Compass-Step 'explorer' 'Explorer''s Compass' 'minecraft:mansion' -20000 -20000 'explorer-none'
    Compass-Step 'nature' 'Nature''s Compass' 'minecraft:forest' 30000 0 'nature-near'
    Compass-Step 'nature' 'Nature''s Compass' 'minecraft:jungle' 0 30000 'nature-mid'
    Compass-Step 'nature' 'Nature''s Compass' 'minecraft:mushroom_fields' -30000 0 'nature-far'
    Compass-Step 'nature' 'Nature''s Compass' 'minecraft:nether_wastes' 0 -30000 'nature-none'

    $L.Add(''); $L.Add('## The finders'); $L.Add('')
    $L.Add("The design ``$((Resolve-Path -LiteralPath $design).Path.Replace($ws + '\', '').Replace('\', '/'))`` (the far structure, ``$farStructure``, at 0.02 of its spots; the mansion at 0, never placed), the datapack ``tests/finders/divinefinders``, Async Locator with divine_patches' fixes and the pack's settings for it. Each search starts from a spot of its own, in land never made. A tick is counted from one tick's start to the next one's (50 ms when the server keeps up); ""over"" is the time past 50 ms, and its kinds are what the server thread was doing then, read from its stack every few milliseconds. The last column is all the time the server thread spent in each kind of search work while the step ran, long tick or not.")
    $L.Add('')
    $L.Add($controlText)
    $L.Add('')
    $L.Add('| finder | target | from | result | search time | longest tick | ticks over 55 ms (over 250) | their time past 50 ms in all | what the server thread did in that time | the server thread''s search work in all, long tick or not |')
    $L.Add('|---|---|---|---|---|---|---|---|---|---|')
    foreach ($row in $rows) {
      $L.Add(("| {0} | ``{1}`` | {2} | {3} | {4} | {5:N0} ms | {6} ({7}) of {8} | {9:N0} ms | {10} | {12}{11} |" -f $row.Finder, $row.Target, $row.From, ($row.Result -replace '\|', '/'), $row.Time, $row.T.longestMs, $row.T.over55, $row.T.over250, $row.T.ticks, $row.T.overMs, ((Kinds-Text $row.T) -replace '\|', '/'), $(if ($row.Note) { ' (' + $row.Note + ')' } else { '' }), ((Work-Text $row.T) -replace '\|', '/')))
    }
    $L.Add('')
    $L.Add('The tick records, with whole stacks of each kind of work and the unnamed ones by their innermost frame: `.cache\finders\' + $Name + '\ticks-*.json`.')
  }
} finally {
  # no test server left behind (T-19), whatever ended the run
  try { $script:client.Close() } catch { }
  $old = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
  try { & $server -Name $srv -Stop *>&1 | Out-Null } catch { }
  $ErrorActionPreference = $old
  $log = Join-Path $srvDir 'logs\latest.log'
  if (Test-Path -LiteralPath $log) { Copy-Item -LiteralPath $log -Destination (Join-Path $runDir 'server.log') -Force }
}

$report = Join-Path $ws "analysis\worldgen\finders-$Name.md"
[IO.File]::WriteAllText($report, ($L -join "`n") + "`n", $utf8)
Say "report: $report"
[IO.File]::WriteAllText((Join-Path $runDir 'finished.txt'), "finished $(Get-Date -Format 'yyyy-MM-dd HH:mm:ss')`n", $utf8)
exit 0
