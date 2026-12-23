<#
.SYNOPSIS
  The warnings a test server or a test game starts with (D-087). Called by tools\server.ps1 and tools\client-test.ps1,
  not by hand: it looks at the PC, says what could spoil or stop the run, and the run goes on.
.DESCRIPTION
  It warns when the owner's game is open (his dev client: Java with "Divine Dev" in its command line, T-09), when another
  test server or test game of ours is running (T-19), when less memory is free than the run asks for (T-35), when the
  disk is nearly full (T-39), and when a kept game folder still holds its old world (T-22). Prints nothing when all is well.
.EXAMPLE
  tools\run-warnings.ps1 -Memory 4G
#>
param(
  [Parameter(Mandatory)][string]$Memory,   # what the run gives Java: 4G, 4500M
  [string]$KeptFolder,                     # a game folder kept without -NewWorld: say so when it holds a world
  [double]$SpareGB = 1.5,                  # memory to leave for Windows and the rest, beside what the run asks for
  [double]$DiskGB = 15                     # warn below this much free disk
)
$ws = Split-Path -Parent $PSScriptRoot
function Say([string]$text) { Write-Host "warning: $text" -ForegroundColor Yellow }

try {
  $java = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" -ErrorAction Stop | Where-Object { $_.CommandLine })
  if ($java | Where-Object { $_.CommandLine -match 'Divine Dev' }) {
    Say "the owner's game is open: it and this run will slow each other down, and nothing measured now can be trusted (T-09)"
  }
  $ours = @($java | Where-Object { $_.CommandLine -match '\\\.cache\\(client|servers)\\' })
  if ($ours) { Say "another test server or test game of ours is running (process $(@($ours | ForEach-Object { $_.ProcessId }) -join ', ')): one at a time on this PC (T-19)" }

  $free = (Get-CimInstance Win32_OperatingSystem -ErrorAction Stop).FreePhysicalMemory / 1MB
  $asked = if ($Memory -match '^\s*(\d+(?:\.\d+)?)\s*([GgMm])') { [double]$Matches[1] / $(if ($Matches[2] -match '[Mm]') { 1024 } else { 1 }) } else { 0 }
  if ($asked -and $free -lt $asked + $SpareGB) {
    Say ("{0:N1} GB of memory free, and this run asks for {1:N1}: it may be stopped half-way. Close something, or give it less with -Memory (T-35)" -f $free, $asked)
  }
} catch { Say "could not look at the PC's programs and memory: $($_.Exception.Message)" }

try {
  $disk = (New-Object IO.DriveInfo ([IO.Path]::GetPathRoot($ws))).AvailableFreeSpace / 1GB
  if ($disk -lt $DiskGB) {
    Say ("{0:N0} GB free on the disk: a run can write 6 GB. Finished runs' servers in .cache\servers can go (T-39)" -f $disk)
  }
} catch { }

if ($KeptFolder -and @(Get-ChildItem -LiteralPath (Join-Path $KeptFolder 'saves') -Directory -ErrorAction SilentlyContinue)) {
  Say "this game folder still holds the last run's world, with the stages opened in it: add -NewWorld for a fresh one (T-22)"
}
