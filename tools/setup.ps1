<#
.SYNOPSIS
  (Re)create the local toolchain in .cache\ - idempotent, safe to re-run.
  Everything is portable and lives inside this folder; nothing is installed system-wide.
  Every download is checksum-verified.
.PARAMETER WithPackwiz
  Also build packwiz (pack-as-code CLI) from its official source with a portable Go toolchain.
  Opt-in: the auto-mode safety check needs the owner's approval for the build (D-003).
.PARAMETER WithClient
  Also install the Forge client into the official Minecraft Launcher and create the "Divine (Dev)" profile
  (D-017). This writes outside the repo (%APPDATA%\.minecraft); launcher_profiles.json is backed up first.
#>
param([switch]$WithPackwiz, [switch]$WithClient)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

# ---- pinned versions ---------------------------------------------------------------------------
$ForgeVersion      = '1.20.1-47.4.28'          # Forge "recommended" for 1.20.1 (D-001)
$VineflowerVersion = '1.11.2'
$McpConfigVersion  = '1.20.1-20230612.114412'
$GoVersion         = '1.26.11'
$GoSha256          = '71ae086f0137e665f855a811cc119152b6a783e0bbc1b906e709f46d80141eb0'
$GhVersion         = '2.104.0'                 # GitHub CLI (D-018)
$GradleVersion     = '8.8'                     # what the Forge 47.4.28 MDK's wrapper pins (custom mods in mods-src\)

$ws = Split-Path -Parent $PSScriptRoot
$tc = Join-Path $ws '.cache\toolchain'
$dl = Join-Path $ws '.cache\downloads'
New-Item -ItemType Directory -Force -Path $tc, $dl | Out-Null

function Get-Text([string]$url) {
  $c = (Invoke-WebRequest -Uri $url -UseBasicParsing).Content
  if ($c -is [byte[]]) { [Text.Encoding]::ASCII.GetString($c).Trim() } else { "$c".Trim() }
}
function Save-Verified([string]$url, [string]$dest, [string]$algo, [string]$expected) {
  if (-not (Test-Path -LiteralPath $dest)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dest) | Out-Null
    Invoke-WebRequest -Uri $url -OutFile $dest -UseBasicParsing
  }
  $actual = (Get-FileHash -LiteralPath $dest -Algorithm $algo).Hash.ToLower()
  if ($actual -ne $expected.ToLower().Split(' ')[0]) { Remove-Item -LiteralPath $dest; throw "Checksum mismatch for $url" }
  Write-Host "ok  $(Split-Path -Leaf $dest)"
}

# ---- Vineflower (decompiler) --------------------------------------------------------------------
$vfUrl = "https://repo1.maven.org/maven2/org/vineflower/vineflower/$VineflowerVersion/vineflower-$VineflowerVersion.jar"
Save-Verified $vfUrl (Join-Path $tc "vineflower-$VineflowerVersion.jar") SHA1 (Get-Text "$vfUrl.sha1")

# ---- Mappings -> SRG-to-official name table -----------------------------------------------------
$mcpUrl = "https://maven.minecraftforge.net/de/oceanlabs/mcp/mcp_config/$McpConfigVersion/mcp_config-$McpConfigVersion.zip"
$mcpZip = Join-Path $dl 'mappings\mcp_config-1.20.1.zip'
Save-Verified $mcpUrl $mcpZip SHA1 (Get-Text "$mcpUrl.sha1")
$manifest = Invoke-RestMethod -Uri 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'
$ver = Invoke-RestMethod -Uri (($manifest.versions | Where-Object { $_.id -eq '1.20.1' }).url)
$mojang = Join-Path $dl 'mappings\client-1.20.1.txt'
Save-Verified $ver.downloads.client_mappings.url $mojang SHA1 $ver.downloads.client_mappings.sha1
$map = Join-Path $tc 'srg2official-1.20.1.tsv'
if (-not (Test-Path -LiteralPath $map)) { & java (Join-Path $PSScriptRoot 'Deobf.java') build-map $mcpZip $mojang $map }

# ---- packwiz-installer (syncs instances/servers from pack/) -------------------------------------
foreach ($repo in 'packwiz/packwiz-installer', 'packwiz/packwiz-installer-bootstrap') {
  $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases/latest" -Headers @{ 'User-Agent' = 'divine-setup' }
  foreach ($a in $rel.assets | Where-Object { $_.name -like '*.jar' }) {
    $dest = Join-Path $tc $a.name
    if (-not (Test-Path -LiteralPath $dest)) { Invoke-WebRequest -Uri $a.browser_download_url -OutFile $dest -UseBasicParsing }
    Write-Host "ok  $($a.name) ($($rel.tag_name))"
  }
}

# ---- GitHub CLI, portable (the GitHub remote, D-018) --------------------------------------------
$ghBase = "https://github.com/cli/cli/releases/download/v$GhVersion"
$ghSums = Get-Text "$ghBase/gh_${GhVersion}_checksums.txt"
$ghSha  = ((($ghSums -split "`n") | Where-Object { $_ -match "gh_${GhVersion}_windows_amd64\.zip\s*$" }) -split '\s+')[0]
$ghZip  = Join-Path $dl "gh\gh_${GhVersion}_windows_amd64.zip"
Save-Verified "$ghBase/gh_${GhVersion}_windows_amd64.zip" $ghZip SHA256 $ghSha
if (-not (Test-Path -LiteralPath (Join-Path $tc 'gh\bin\gh.exe'))) { Expand-Archive -LiteralPath $ghZip -DestinationPath (Join-Path $tc 'gh') -Force }
Write-Host "ok  gh $GhVersion"

# ---- Gradle, portable (builds our Forge mods in mods-src\ via tools\build-mod.ps1) --------------
$gUrl = "https://services.gradle.org/distributions/gradle-$GradleVersion-bin.zip"
$gZip = Join-Path $dl "gradle\gradle-$GradleVersion-bin.zip"
Save-Verified $gUrl $gZip SHA256 (Get-Text "$gUrl.sha256")
if (-not (Test-Path -LiteralPath (Join-Path $tc "gradle-$GradleVersion\bin\gradle.bat"))) { Expand-Archive -LiteralPath $gZip -DestinationPath $tc -Force }
Write-Host "ok  gradle $GradleVersion"

# ---- Forge dedicated server base (test harness) -------------------------------------------------
$fUrl = "https://maven.minecraftforge.net/net/minecraftforge/forge/$ForgeVersion/forge-$ForgeVersion-installer.jar"
$fJar = Join-Path $dl "forge\forge-$ForgeVersion-installer.jar"
Save-Verified $fUrl $fJar SHA1 (Get-Text "$fUrl.sha1")
$base = Join-Path $ws ".cache\servers\base-forge-$ForgeVersion"
if (-not (Test-Path -LiteralPath (Join-Path $base 'libraries\net\minecraftforge\forge'))) {
  New-Item -ItemType Directory -Force -Path $base | Out-Null
  Push-Location $base
  try { & java -jar $fJar --installServer $base *> (Join-Path $ws '.cache\servers\forge-install.log') } finally { Pop-Location }
  if ($LASTEXITCODE -ne 0) { throw "Forge server install failed - see .cache\servers\forge-install.log" }
}
Write-Host "ok  Forge server base $ForgeVersion"

# ---- Forge client in the official Minecraft Launcher + "Divine (Dev)" profile (opt-in) -----------
if ($WithClient) {
  $mc = Join-Path $env:APPDATA '.minecraft'
  $versionId = $ForgeVersion -replace '^(\d+\.\d+(?:\.\d+)?)-', '$1-forge-'
  if (-not (Test-Path -LiteralPath (Join-Path $mc "versions\$versionId"))) {
    $bk = Join-Path $ws '.cache\backups'; New-Item -ItemType Directory -Force -Path $bk | Out-Null
    Copy-Item -LiteralPath (Join-Path $mc 'launcher_profiles.json') -Destination (Join-Path $bk ("launcher_profiles.{0}.json" -f (Get-Date -Format 'yyyyMMdd-HHmmss')))
    Push-Location (Split-Path -Parent $fJar)
    try { & java -jar $fJar --installClient $mc *> (Join-Path $ws '.cache\downloads\forge\client-install.log') } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw "Forge client install failed - see .cache\downloads\forge\client-install.log" }
  }
  & (Join-Path $PSScriptRoot 'sync-client.ps1') -ProfileOnly
  Write-Host "ok  Forge client $versionId + launcher profile"
}

# ---- packwiz (opt-in) ---------------------------------------------------------------------------
if ($WithPackwiz) {
  $goZip = Join-Path $dl "go\go$GoVersion.windows-amd64.zip"
  Save-Verified "https://go.dev/dl/go$GoVersion.windows-amd64.zip" $goZip SHA256 $GoSha256
  if (-not (Test-Path -LiteralPath (Join-Path $tc 'go\bin\go.exe'))) { Expand-Archive -LiteralPath $goZip -DestinationPath $tc -Force }
  $src = Join-Path $ws '.cache\src\packwiz'
  if (-not (Test-Path -LiteralPath $src)) { git clone --depth 1 https://github.com/packwiz/packwiz $src }
  $env:GOROOT = Join-Path $tc 'go'; $env:GOPATH = Join-Path $tc 'gopath'; $env:GOCACHE = Join-Path $tc 'gocache'
  Push-Location $src
  try { & (Join-Path $tc 'go\bin\go.exe') build -o (Join-Path $tc 'packwiz.exe') . } finally { Pop-Location }
  Write-Host "ok  packwiz.exe"
}

# ---- this repo's git hooks (D-067: a commit changing mods-src\ names the code principles it was checked against) ---
Push-Location $ws
try { git config core.hooksPath tools/git-hooks; Write-Host "ok  git hooks: tools\git-hooks" } finally { Pop-Location }
Write-Host "toolchain ready in $tc"
