<#
.SYNOPSIS
  Keep the owner's dev client in sync with pack\: ensures the "Divine (Dev)" profile exists in the official
  Minecraft Launcher, then installs the pack's client-side files into its game folder with packwiz-installer.
.DESCRIPTION
  Game folder: ..\Divine Dev\ (next to this repo; durable, outside git). Worlds, screenshots and options.txt
  in it are never touched; only files the pack owns are installed, updated or removed (incremental).
  Refuses to run while that game folder is in use. Before editing launcher_profiles.json, a backup is written
  to .cache\backups\. The Forge client must be installed in the launcher (tools\setup.ps1 does it).
.EXAMPLE
  tools\sync-client.ps1                 # sync pack\ into the dev client
  tools\sync-client.ps1 -ProfileOnly    # only (re)create the launcher profile
  tools\sync-client.ps1 -ExtraMods .cache\mods-build\divine_worldgen-1.0.0.jar   # plus dev-only jars (prototypes)
  tools\sync-client.ps1 -ExtraMods (old instance's jars + ours) -ConfigFrom "..\Eyes of Divine (Copy)" -ExtraConfig ...
                                        # a playtest of another instance's mods, with that instance's settings
#>
param(
  [string]$Pack,
  [switch]$ProfileOnly,
  [string]$Memory = '8G',
  [string[]]$ExtraMods = @(),   # dev-only jars on top of the pack; the next sync without them removes them again
  [string]$ConfigFrom,          # an instance folder: its config\ and defaultconfigs\ are copied in (its mods' settings)
  [string[]]$ExtraConfig = @()  # dev-only config files into the game folder's config\ (kept until replaced)
)
$ErrorActionPreference = 'Stop'
$ForgeVersionId = '1.20.1-forge-47.4.28'
$ws      = Split-Path -Parent $PSScriptRoot
$tc      = Join-Path $ws '.cache\toolchain'
$gameDir = Join-Path (Split-Path -Parent $ws) 'Divine Dev'
$mc      = Join-Path $env:APPDATA '.minecraft'
$utf8    = New-Object Text.UTF8Encoding($false)

# ---- refuse while the dev client is running -------------------------------------------------------
$running = Get-CimInstance Win32_Process -Filter "Name = 'javaw.exe' OR Name = 'java.exe'" -ErrorAction SilentlyContinue |
  Where-Object { $_.CommandLine -and $_.CommandLine.Contains($gameDir) }
if ($running) { throw "The dev client is running (pid $($running.ProcessId -join ', ')). Close Minecraft first." }

# ---- launcher profile -----------------------------------------------------------------------------
if (-not (Test-Path -LiteralPath (Join-Path $mc "versions\$ForgeVersionId"))) { throw "Forge $ForgeVersionId is not installed in the launcher - run tools\setup.ps1" }
New-Item -ItemType Directory -Force -Path $gameDir | Out-Null
$lpFile = Join-Path $mc 'launcher_profiles.json'
$lp = Get-Content -LiteralPath $lpFile -Raw | ConvertFrom-Json
$now = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ss.fffZ')
$javaArgs = "-Xmx$Memory -XX:+UnlockExperimentalVMOptions -XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50 -XX:G1HeapRegionSize=32M"
$existing = $lp.profiles.PSObject.Properties['divine-dev']
$changed = $false
if (-not $existing -or $existing.Value.gameDir -ne $gameDir -or $existing.Value.lastVersionId -ne $ForgeVersionId -or $existing.Value.javaArgs -ne $javaArgs) {
  $bk = Join-Path $ws '.cache\backups'; New-Item -ItemType Directory -Force -Path $bk | Out-Null
  Copy-Item -LiteralPath $lpFile -Destination (Join-Path $bk ("launcher_profiles.{0}.json" -f (Get-Date -Format 'yyyyMMdd-HHmmss')))
  $profile = [pscustomobject]@{
    created = $(if ($existing) { $existing.Value.created } else { $now }); gameDir = $gameDir; icon = 'Enchanting_Table'
    javaArgs = $javaArgs; lastUsed = $now; lastVersionId = $ForgeVersionId; name = 'Divine (Dev)'; type = 'custom'
  }
  if ($existing) { $lp.profiles.'divine-dev' = $profile } else { $lp.profiles | Add-Member -NotePropertyName 'divine-dev' -NotePropertyValue $profile }
  $changed = $true
}
# the Forge installer injects a bare "forge" profile that would run modless Forge in the default folder
if ($lp.profiles.PSObject.Properties['forge'] -and $lp.profiles.forge.lastVersionId -eq $ForgeVersionId -and -not $lp.profiles.forge.gameDir) {
  $lp.profiles.PSObject.Properties.Remove('forge'); $changed = $true
}
if ($changed) {
  [IO.File]::WriteAllText($lpFile, ($lp | ConvertTo-Json -Depth 20), $utf8)
  Write-Output "launcher profile 'Divine (Dev)' written (game folder: $gameDir)"
} else { Write-Output "launcher profile 'Divine (Dev)' already up to date" }
if ($ProfileOnly) { exit 0 }

# ---- sync pack (client side, incremental) ---------------------------------------------------------
if (-not $Pack) { $Pack = Join-Path $ws 'pack' }
$packToml = Join-Path (Resolve-Path -LiteralPath $Pack).Path 'pack.toml'
$out = Join-Path $gameDir 'packwiz-install.out.log'; $err = Join-Path $gameDir 'packwiz-install.err.log'
$piArgs = @('-jar', "`"$(Join-Path $tc 'packwiz-installer-bootstrap.jar')`"", '--bootstrap-no-update',
            '--bootstrap-main-jar', "`"$(Join-Path $tc 'packwiz-installer.jar')`"", '-g', '-s', 'client', ([Uri]$packToml).AbsoluteUri)
$pi = Start-Process -FilePath 'java' -ArgumentList $piArgs -WorkingDirectory $gameDir -RedirectStandardOutput $out -RedirectStandardError $err -NoNewWindow -Wait -PassThru
if ($pi.ExitCode -ne 0) { throw "packwiz-installer failed (exit $($pi.ExitCode)) - see $out" }
$owned = @()
$manifestFile = Join-Path $gameDir 'packwiz.json'
if (Test-Path -LiteralPath $manifestFile) {
  $manifest = Get-Content -LiteralPath $manifestFile -Raw | ConvertFrom-Json
  $owned = @($manifest.cachedFiles.PSObject.Properties | ForEach-Object { $_.Value.cachedLocation -replace '/', '\' })
}
$modsDir = Join-Path $gameDir 'mods'
New-Item -ItemType Directory -Force -Path $modsDir | Out-Null
$removed = 0
foreach ($jar in Get-ChildItem -LiteralPath $modsDir -Filter *.jar -File) {
  if ($owned -notcontains "mods\$($jar.Name)") { Remove-Item -LiteralPath $jar.FullName; $removed++; Write-Output "removed stray jar: $($jar.Name)" }
}
foreach ($x in $ExtraMods) {
  Copy-Item -LiteralPath (Resolve-Path -LiteralPath $x).Path -Destination $modsDir -Force
  Write-Output "dev-only jar added: $(Split-Path -Leaf $x)"
}
if ($ConfigFrom) {
  # another instance's settings (read only from there): config\ and defaultconfigs\ (the server settings a new
  # world starts with); files only the game folder has are kept, and ExtraConfig below still goes on top
  $inst = (Resolve-Path -LiteralPath $ConfigFrom).Path
  foreach ($d in 'config', 'defaultconfigs') {
    $from = Join-Path $inst $d
    if (-not (Test-Path -LiteralPath $from)) { continue }
    & robocopy $from (Join-Path $gameDir $d) /E /NFL /NDL /NJH /NJS /NP | Out-Null
    if ($LASTEXITCODE -ge 8) { throw "copying $from failed (robocopy exit $LASTEXITCODE)" }
    $global:LASTEXITCODE = 0 # robocopy's 1 to 7 mean files were copied: not an error
    Write-Output "settings copied from the instance: $d\ ($(@(Get-ChildItem -LiteralPath $from -Recurse -File).Count) files)"
  }
}
foreach ($x in $ExtraConfig) {
  New-Item -ItemType Directory -Force -Path (Join-Path $gameDir 'config') | Out-Null
  Copy-Item -LiteralPath (Resolve-Path -LiteralPath $x).Path -Destination (Join-Path $gameDir 'config') -Force
  Write-Output "dev-only config added: config\$(Split-Path -Leaf $x)"
}
$jars = @(Get-ChildItem -LiteralPath $modsDir -Filter *.jar -File).Count
Write-Output "dev client synced: $jars mod jars, $($owned.Count) pack files, $removed stray removed -> $gameDir"
