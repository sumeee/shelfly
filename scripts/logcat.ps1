# Stream live logs from the debug build on the attached device.
# This is the Windows counterpart of scripts/logcat.sh and behaves the same way.
#
# Scoped to the app's own process, so it shows Timber output and the OkHttp request/response bodies that debug builds enable, without the system noise a keyword search over the full buffer drags in.
#
#   scripts\logcat.ps1            # follow live
#   scripts\logcat.ps1 omdb       # follow live, only lines matching a pattern
#
# Note the app must be running: the PID is resolved once, at startup.
param(
  [Parameter(Position = 0)]
  [string]$Pattern
)

$ErrorActionPreference = 'Stop'

$package = if ($env:SHELFLY_PACKAGE) { $env:SHELFLY_PACKAGE } else { 'io.github.sumeee.shelfly.debugoss' }

# Android Studio on Windows does not put adb on PATH, so fall back to the SDK that Gradle itself uses.
# The SDK is looked up in the same order Gradle does: the environment first, then sdk.dir in local.properties.
function Find-Adb {
  $onPath = Get-Command adb -ErrorAction SilentlyContinue
  if ($onPath) { return $onPath.Source }

  $sdkDirs = @($env:ANDROID_HOME, $env:ANDROID_SDK_ROOT)
  $localProperties = Join-Path $PSScriptRoot '..\local.properties'
  if (Test-Path $localProperties) {
    $line = Get-Content $localProperties | Where-Object { $_ -match '^\s*sdk\.dir\s*=' } | Select-Object -First 1
    if ($line) {
      # A properties file escapes the colon and the backslash, so C:\Sdk is stored as C\:\\Sdk.
      $sdkDirs += ($line -replace '^\s*sdk\.dir\s*=\s*', '') -replace '\\(.)', '$1'
    }
  }

  foreach ($sdkDir in $sdkDirs) {
    if (-not $sdkDir) { continue }
    $candidate = Join-Path $sdkDir 'platform-tools\adb.exe'
    if (Test-Path $candidate) { return $candidate }
  }
  return $null
}

$adb = Find-Adb
if (-not $adb) {
  [Console]::Error.WriteLine('error: adb was not found on PATH, in ANDROID_HOME, or under sdk.dir from local.properties.')
  exit 1
}

# $PID is PowerShell's own process id and cannot be assigned, hence the different name.
# pidof prints every matching PID on one line, so only the first is kept.
$appPid = (-split ((& $adb shell pidof $package) -join ' ')) | Select-Object -First 1
if (-not $appPid) {
  [Console]::Error.WriteLine("error: $package is not running. Launch it first:")
  [Console]::Error.WriteLine("  adb shell monkey -p $package -c android.intent.category.LAUNCHER 1")
  exit 1
}

$filterNote = if ($Pattern) { ", filtered on /$Pattern/" } else { '' }
[Console]::Error.WriteLine("streaming $package (pid $appPid)$filterNote - ctrl-c to stop")

if ($Pattern) {
  # -match is a case-insensitive regular expression match, the same as grep -iE.
  & $adb logcat -v time "--pid=$appPid" | Where-Object { $_ -match $Pattern }
} else {
  & $adb logcat -v time "--pid=$appPid"
}
