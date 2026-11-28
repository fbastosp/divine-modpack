<#
.SYNOPSIS
  Decompile a mod jar into readable Java (official Mojang names) under .cache\src\decompiled\<jar-name>\.
.EXAMPLE
  tools\decompile.ps1 "C:\path\to\mods\alexsmobs-1.22.9.jar"
.NOTES
  Vineflower decompiles; tools\Deobf.java then swaps SRG ids (m_8099_) for official names (registerGoals).
  Nested jar-in-jar libraries are not decompiled; decompile them separately if needed.
#>
param(
  [Parameter(Mandatory, Position = 0)][string]$Jar,
  [string]$Out
)
$ErrorActionPreference = 'Stop'
$ws  = Split-Path -Parent $PSScriptRoot
$vf  = Join-Path $ws '.cache\toolchain\vineflower-1.11.2.jar'
$map = Join-Path $ws '.cache\toolchain\srg2official-1.20.1.tsv'
foreach ($p in $vf, $map) { if (-not (Test-Path -LiteralPath $p)) { throw "Missing $p - run tools\setup.ps1 first" } }
$jarItem = Get-Item -LiteralPath $Jar
if (-not $Out) { $Out = Join-Path $ws (".cache\src\decompiled\" + [IO.Path]::GetFileNameWithoutExtension($jarItem.Name)) }
New-Item -ItemType Directory -Force -Path $Out | Out-Null
& java -jar $vf --log-level=warn --decompile-generics --remove-synthetic $jarItem.FullName $Out
if ($LASTEXITCODE -ne 0) { throw "Vineflower failed ($LASTEXITCODE)" }
& java (Join-Path $PSScriptRoot 'Deobf.java') apply $map $Out
Write-Output $Out
