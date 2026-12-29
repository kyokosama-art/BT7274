<#
.SYNOPSIS
Measure a reproducible Android cold-start and memory baseline over ADB.

.DESCRIPTION
Runs `am force-stop` followed by `am start -W` for the requested package/activity,
records TotalTime values, and captures `dumpsys meminfo` PSS/RSS snapshots.
The output is Markdown. It never installs, modifies, or clears app data.

.EXAMPLE
pwsh ./tools/android-perf-baseline.ps1 -Serial DEVICE_SERIAL -Runs 5
#>
[CmdletBinding()]
param(
    [string]$Serial = "",
    [string]$Package = "com.bt7274",
    [string]$Activity = "com.bt7274/.ui.MainActivity",
    [string]$SecondaryPackage = "com.tencent.tim",
    [int]$Runs = 5,
    [string]$OutputPath = ""
)

$ErrorActionPreference = "Stop"

function Resolve-Adb {
    if ($env:ADB -and (Test-Path $env:ADB)) { return $env:ADB }
    $command = Get-Command adb -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    if ($env:ANDROID_HOME) {
        $candidate = Join-Path $env:ANDROID_HOME "platform-tools\adb.exe"
        if (Test-Path $candidate) { return $candidate }
    }
    throw "adb not found. Set ADB or ANDROID_HOME."
}

$script:adb = Resolve-Adb
$script:adbPrefix = @()
if ($Serial) { $script:adbPrefix = @("-s", $Serial) }

function Invoke-Adb {
    param([string[]]$CommandArgs)
    $all = @($script:adbPrefix) + $CommandArgs
    # Windows PowerShell 5.1 turns native stderr into a terminating error when
    # ErrorActionPreference is Stop; keep adb's own status/output handling local.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $output = & $script:adb @all 2>&1
    } finally {
        $ErrorActionPreference = $previous
    }
    return $output
}

function Get-SingleLine {
    param([string[]]$CommandArgs)
    $value = (
        Invoke-Adb $CommandArgs |
            Where-Object { -not [string]::IsNullOrWhiteSpace([string]$_) } |
            Select-Object -Last 1
    )
    if ($null -eq $value) { return "" }
    return ([string]$value).Trim()
}

$state = Get-SingleLine @("get-state")
if ($state -ne "device") {
    throw "No usable Android device (adb state: '$state')."
}

$model = Get-SingleLine @("shell", "getprop", "ro.product.model")
$release = Get-SingleLine @("shell", "getprop", "ro.build.version.release")
$sdk = Get-SingleLine @("shell", "getprop", "ro.build.version.sdk")

$times = @()
for ($i = 1; $i -le $Runs; $i++) {
    Invoke-Adb @("shell", "am", "force-stop", $Package) | Out-Null
    Start-Sleep -Milliseconds 800
    $startOutput = Invoke-Adb @("shell", "am", "start", "-W", "-n", $Activity)
    $line = $startOutput | Where-Object { $_ -match '^TotalTime:\s*\d+' } | Select-Object -First 1
    if (-not $line) {
        throw "am start -W did not report TotalTime for $Activity (run $i)."
    }
    $ms = [int]([regex]::Match($line, 'TotalTime:\s*(\d+)').Groups[1].Value)
    $times += $ms
}

function Get-MemorySnapshot {
    param([string]$TargetPackage)
    $lines = Invoke-Adb @("shell", "dumpsys", "meminfo", $TargetPackage)
    $pssMatch = $lines | Select-String -Pattern 'TOTAL PSS:\s*(\d+)' | Select-Object -First 1
    $rssMatch = $lines | Select-String -Pattern 'TOTAL RSS:\s*(\d+)' | Select-Object -First 1
    if (-not $pssMatch) {
        return [pscustomobject]@{ Package = $TargetPackage; PssKb = $null; RssKb = $null }
    }
    $pss = [int]$pssMatch.Matches[0].Groups[1].Value
    $rss = if ($rssMatch) { [int]$rssMatch.Matches[0].Groups[1].Value } else { $null }
    return [pscustomobject]@{ Package = $TargetPackage; PssKb = $pss; RssKb = $rss }
}

$primaryMem = Get-MemorySnapshot $Package
$secondaryMem = if ($SecondaryPackage) { Get-MemorySnapshot $SecondaryPackage } else { $null }
$stats = $times | Measure-Object -Average -Minimum -Maximum

$out = New-Object System.Collections.Generic.List[string]
$out.Add("## Android performance baseline")
$out.Add("")
$out.Add("- Device: $model")
$out.Add("- Android: $release (API $sdk)")
$out.Add("- Cold-start target: $Package / $Activity")
$out.Add("- Runs: $Runs")
$out.Add("")
$out.Add("| Run | Cold start (ms) |")
$out.Add("|---:|---:|")
for ($i = 0; $i -lt $times.Count; $i++) {
    $out.Add("| $($i + 1) | $($times[$i]) |")
}
$out.Add("")
$out.Add("Average: **$([math]::Round($stats.Average, 1)) ms**; min: $($stats.Minimum) ms; max: $($stats.Maximum) ms.")
$out.Add("")
$out.Add("| Process | TOTAL PSS (KB) | TOTAL RSS (KB) |")
$out.Add("|---|---:|---:|")
foreach ($snapshot in @($primaryMem, $secondaryMem)) {
    if ($null -eq $snapshot) { continue }
    if ($null -eq $snapshot.PssKb) {
        $out.Add("| $($snapshot.Package) | n/a | n/a |")
    } else {
        $out.Add("| $($snapshot.Package) | $($snapshot.PssKb) | $($snapshot.RssKb) |")
    }
}
$out.Add("")
$out.Add("Note: single-device adb baseline; it is not a substitute for a version matrix or long-running stability test.")

$text = ($out -join [Environment]::NewLine) + [Environment]::NewLine
if ($OutputPath) {
    $parent = Split-Path -Parent $OutputPath
    if ($parent -and -not (Test-Path $parent)) { New-Item -ItemType Directory -Path $parent -Force | Out-Null }
    Set-Content -Path $OutputPath -Value $text -Encoding UTF8 -NoNewline
}
Write-Output $text
