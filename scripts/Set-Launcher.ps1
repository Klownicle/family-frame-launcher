#requires -Version 7.0
<# Reversible HOME selection for this exact pilot frame. Frameo stays installed/enabled.
   Restore: .\Set-Launcher.ps1 -Serial <USB-serial> -Launcher Frameo -OpenHome
   Requires working Android and authorized USB ADB; this is not firmware recovery. #>
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^[A-Za-z0-9._-]+$')][string]$Serial,
    [Parameter(Mandatory)][ValidateSet('Frameo','Chooser')][string]$Launcher,
    [switch]$OpenHome,
    [string]$AdbPath = 'C:\DevTools\android-sdk\platform-tools\adb.exe'
)
$ErrorActionPreference = 'Stop'
$frameo = 'net.frameo.frame/.ui.activities.AWaitForDeferredInitCompleted'
$chooser = 'com.klownicle.framechooser/.MainActivity'
$events = [Collections.Generic.List[object]]::new()
function Invoke-Adb([string[]]$AdbArguments) {
    $psi = [Diagnostics.ProcessStartInfo]::new($AdbPath)
    $psi.UseShellExecute=$false; $psi.CreateNoWindow=$true
    $psi.RedirectStandardOutput=$true; $psi.RedirectStandardError=$true
    foreach($arg in (@('-H','127.0.0.1','-P','5037')+$AdbArguments)) { $psi.ArgumentList.Add($arg) }
    $process = [Diagnostics.Process]::new(); $process.StartInfo=$psi
    try {
        [void]$process.Start()
        $stdout=$process.StandardOutput.ReadToEndAsync(); $stderr=$process.StandardError.ReadToEndAsync()
        $timedOut = -not $process.WaitForExit(10000)
        if($timedOut) { $process.Kill($true); $process.WaitForExit() }
        $record=[pscustomobject]@{At=[DateTimeOffset]::UtcNow.ToString('o');Arguments=$AdbArguments;Exit=$process.ExitCode;TimedOut=$timedOut;Stdout=$stdout.GetAwaiter().GetResult().Trim();Stderr=$stderr.GetAwaiter().GetResult().Trim()}
        $events.Add($record)
        if($timedOut -or $record.Exit -ne 0) { throw "ADB operation failed: timeout=$timedOut, exit=$($record.Exit), error=$($record.Stderr)" }
        return $record.Stdout
    } finally { $process.Dispose() }
}
function Canonical-Component([string]$Value) {
    if($Value -notmatch '^([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)$') { throw 'Expected one concrete activity component.' }
    $package=$Matches[1]; $activity=$Matches[2]
    if($activity.StartsWith('.')) { $activity=$package+$activity }
    return "$package/$activity"
}
function Get-Home {
    $resolved=Invoke-Adb @('-s',$Serial,'shell','cmd package resolve-activity --components --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME')
    $components=@($resolved -split '\r?\n' | ForEach-Object {$_.Trim()} | Where-Object {$_ -match '^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$'})
    if($components.Count -ne 1) { throw "HOME did not resolve to one activity: $resolved" }
    return Canonical-Component $components[0]
}
function Select-Home([string]$Component) {
    $result=Invoke-Adb @('-s',$Serial,'shell',"cmd package set-home-activity --user 0 $Component")
    if($result.Trim() -ne 'Success') { throw "Default HOME command did not report success: $result" }
    $actual=Get-Home
    if($actual -ne (Canonical-Component $Component)) { throw "Default HOME verification failed: $actual" }
    return $actual
}
$logDirectory=Join-Path $PSScriptRoot '..\diagnostics\launcher-test'
[void](New-Item -ItemType Directory -Path $logDirectory -Force)
$log=Join-Path $logDirectory ('home-'+$Launcher.ToLowerInvariant()+'-'+[DateTimeOffset]::UtcNow.ToString('yyyyMMddTHHmmssfffZ')+'.json')
$changeAttempted=$false
try {
    if((Invoke-Adb @('-d','get-serialno')).Trim() -ne $Serial) { throw 'Exactly one matching authorized USB target is required.' }
    if((Invoke-Adb @('-s',$Serial,'shell','getprop ro.build.fingerprint')).Trim() -ne 'rockchip/rk3326_go/rk3326_go:8.1.0/OC/025023:user/release-keys') { throw 'Firmware guard failed.' }
    if((Invoke-Adb @('-s',$Serial,'shell','am get-current-user')).Trim() -ne '0') { throw 'Expected Android user 0.' }
    if((Invoke-Adb @('-s',$Serial,'shell','pm list packages -e --user 0 net.frameo.frame')).Trim() -ne 'package:net.frameo.frame') { throw 'Frameo must be installed and enabled.' }
    if($Launcher -eq 'Chooser' -and (Invoke-Adb @('-s',$Serial,'shell','pm list packages -e --user 0 com.klownicle.framechooser')).Trim() -ne 'package:com.klownicle.framechooser') { throw 'Chooser must be installed and enabled.' }
    if($Launcher -eq 'Chooser') {
        $candidates=Invoke-Adb @('-s',$Serial,'shell','cmd package query-activities --components --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME')
        $homes=@($candidates -split '\r?\n' | ForEach-Object {$_.Trim()} | Where-Object {$_ -match '^[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+$'} | ForEach-Object {Canonical-Component $_})
        if((Canonical-Component $frameo) -notin $homes -or (Canonical-Component $chooser) -notin $homes) { throw 'Both exact activities must be enabled HOME candidates.' }
    }
    # Missing prior HOME must not block the Frameo restoration command.
    try { Write-Host "Previous HOME: $(Get-Home)" }
    catch { if($Launcher -eq 'Chooser') { throw }; Write-Warning 'Prior HOME is unresolved; proceeding to restore Frameo.' }
    $target=if($Launcher -eq 'Frameo'){$frameo}else{$chooser}
    $changeAttempted=$true
    $actual=Select-Home $target
    Write-Host "Verified default HOME: $actual"
    if($OpenHome) {
        $opened=Invoke-Adb @('-s',$Serial,'shell','am start -W -a android.intent.action.MAIN -c android.intent.category.HOME')
        if($opened -match '(?m)^Error:|Exception|Status: timeout') { throw "HOME failed to open: $opened" }
        Write-Host $opened
    }
} catch {
    $originalFailure=$_
    if($changeAttempted -and $Launcher -eq 'Chooser') {
        try { [void](Select-Home $frameo); Write-Warning 'Restored and verified Frameo HOME after the failed chooser operation.' }
        catch { Write-Warning 'Could not verify automatic rollback. Restore Frameo explicitly when USB ADB is available.' }
    }
    throw $originalFailure
} finally {
    $events.ToArray() | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath $log -Encoding utf8
}
