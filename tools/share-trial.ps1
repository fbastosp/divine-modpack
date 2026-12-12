# The runner of the biome-share trial (docs/systems/worldgen.md, 18.10): each set measured without ("off") and with ("on") its share file, then pictures.
param([string[]]$Sets = @('terralith','bop-foolish','nether-end'), [switch]$OnOnly)
$ErrorActionPreference = 'Stop'
$ws = Split-Path -Parent $PSScriptRoot
Set-Location $ws
$log = Join-Path $ws '.cache\share-run.log'
Remove-Item $log -ErrorAction SilentlyContinue
$all = @{
  'terralith'   = @{ Instance = $null; Jars = @('Terralith*','tectonic-*','lithostitched-*'); Dims = @('minecraft:overworld'); Title = 'Terralith + Tectonic' }
  'bop-foolish' = @{ Instance = '.cache\instances\foolish'; Jars = @('foolish-*','geckolib-*','TerraBlender-*','BiomesOPlenty-*','GlitchCore-*'); Dims = @('minecraft:overworld','minecraft:the_nether','foolish:stellar_hollow'); Title = "Biomes O' Plenty (TerraBlender) + Foolish" }
  'nether-end'  = @{ Instance = '.cache\instances\biome-mix'; Jars = @('Connector-*','ConnectorExtras-*','fabric-api-*','bclib-*','better-nether-*','better-end-*','TerraBlender-*','blueprint-*','BiomesOPlenty-*','GlitchCore-*','RegionsUnexplored*','TheOuterEnd-*','endergetic-*'); Dims = @('minecraft:the_nether','minecraft:the_end'); Title = 'BetterNether, BetterEnd, BOP, Regions Unexplored, Outer End, Endergetic' }
  'old'         = @{ Instance = $null; Jars = @(); Dims = @('minecraft:overworld','minecraft:the_nether','minecraft:the_end'); Title = 'The old pack (151 mods)' }
}
$b = & tools\build-mod.ps1 divine_worldgen 2>&1
if ($LASTEXITCODE -ne 0) { $b | Add-Content $log; "build failed" | Add-Content $log; "all done" | Add-Content $log; exit 1 }
foreach ($set in $Sets) {
  $s = $all[$set]
  foreach ($mode in 'off','on') {
    if ($mode -eq 'off' -and ($OnOnly -or (Test-Path ".cache\biome-test\share-$set-off\data\biomes-none_0.grid"))) { continue }
    $a = @{ Name = "share-$set-$mode"; Dimensions = $s.Dims; Half = 8000; Step = 32 }
    if ($s.Instance) { $a.Instance = $s.Instance }
    if ($s.Jars.Count) { $a.Jars = $s.Jars }
    if ($mode -eq 'on') { $a.ExtraConfig = "tests\biome-share\$set\divine_worldgen_share.json" }
    "== $set $mode" | Add-Content $log
    try { & tools\biome-test.ps1 @a *>> $log; "$set $mode exit $LASTEXITCODE" | Add-Content $log } catch { "$set $mode threw: $_" | Add-Content $log }
  }
  for ($i = 0; $i -lt $s.Dims.Count; $i++) {
    $off = ".cache\biome-test\share-$set-off\data\biomes-none_$i.grid"; $on = ".cache\biome-test\share-$set-on\data\biomes-none_$i.grid"
    if ((Test-Path $off) -and (Test-Path $on)) {
      $dim = $s.Dims[$i] -replace '.*:', ''
      $share = (Get-Content "tests\biome-share\$set\divine_worldgen_share.json" -Raw | ConvertFrom-Json).dimensions.($s.Dims[$i]) | ConvertTo-Json -Compress -Depth 5
      "-- picture $set $dim" | Add-Content $log
      & java tools\BiomeGridPng.java $off $on "analysis\worldgen\share-trial\$set-$dim.png" "$($s.Title): $dim, 16 km across. Shares: $($share -replace '"','')" *>> $log
      foreach ($m in 'off','on') {
        $j = Get-Content ".cache\biome-test\share-$set-$m\data\biomes-none_$i.json" -Raw | ConvertFrom-Json
        "   $set $dim $m : $($j.microsPerPoint) microseconds a point; shares: $($j.shares | ConvertTo-Json -Compress -Depth 4); chunk fill: $($j.chunkFill | ConvertTo-Json -Compress -Depth 4)" | Add-Content $log
      }
    }
  }
}
"all done" | Add-Content $log
