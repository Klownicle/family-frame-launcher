#requires -Version 7.0
<# Build the dependency-free launcher with the existing Android SDK. No device access. #>
[CmdletBinding()]
param(
    [string]$SdkRoot = 'C:\DevTools\android-sdk',
    [string]$BuildToolsVersion = '36.0.0',
    [string]$CompilePlatform = 'android-33',
    [string]$JavaBin = (Split-Path (Get-Command javac -ErrorAction Stop).Source)
)
$ErrorActionPreference = 'Stop'
$project = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$app = $project
$source = Join-Path $app 'src\main'
$buildTools = Join-Path $SdkRoot "build-tools\$BuildToolsVersion"
$androidJar = Join-Path $SdkRoot "platforms\$CompilePlatform\android.jar"
$aapt = Join-Path $buildTools 'aapt2.exe'
$align = Join-Path $buildTools 'zipalign.exe'
$d8 = Join-Path $buildTools 'lib\d8.jar'
$signer = Join-Path $buildTools 'lib\apksigner.jar'
$java = Join-Path $JavaBin 'java.exe'
$javac = Join-Path $JavaBin 'javac.exe'
$jar = Join-Path $JavaBin 'jar.exe'
$keytool = Join-Path $JavaBin 'keytool.exe'
foreach($path in @($androidJar,$aapt,$align,$d8,$signer,$java,$javac,$jar,$keytool,(Join-Path $source 'AndroidManifest.xml'))) {
    if(-not (Test-Path -LiteralPath $path -PathType Leaf)) { throw "Required build input missing: $path" }
}
function Invoke-BuildTool([string]$Tool,[string[]]$ToolArguments) {
    & $Tool @ToolArguments
    if($LASTEXITCODE -ne 0) { throw "Build tool failed ($LASTEXITCODE): $Tool" }
}
$run = Join-Path $app ('build\' + [DateTimeOffset]::UtcNow.ToString('yyyyMMddTHHmmssZ') + '-' + [guid]::NewGuid().ToString('N').Substring(0,6))
$classes = Join-Path $run 'classes'
$generated = Join-Path $run 'generated'
$dex = Join-Path $run 'dex'
foreach($dir in @($run,$classes,$generated,$dex)) { [void](New-Item -ItemType Directory -Path $dir -Force) }
$resources = Join-Path $run 'resources.zip'
$unsigned = Join-Path $run 'unsigned.apk'
$aligned = Join-Path $run 'aligned.apk'
$signed = Join-Path $run 'Frame-Launcher-test.apk'
# The security-sensitive decision rules are pure Java and run before any APK is produced.
$testClasses = Join-Path $run 'policy-tests'
[void](New-Item -ItemType Directory -Path $testClasses -Force)
Invoke-BuildTool $javac @('--release','8','-encoding','UTF-8','-d',$testClasses,
    (Join-Path $source 'java\com\klownicle\framechooser\FirewallPolicy.java'),
    (Join-Path $source 'java\com\klownicle\framechooser\LaunchReturnState.java'),
    (Join-Path $app 'tests\com\klownicle\framechooser\FirewallPolicyTest.java'),
    (Join-Path $app 'tests\com\klownicle\framechooser\LaunchReturnStateTest.java'))
Invoke-BuildTool $java @('-cp',$testClasses,'com.klownicle.framechooser.FirewallPolicyTest')
Invoke-BuildTool $java @('-cp',$testClasses,'com.klownicle.framechooser.LaunchReturnStateTest')
Invoke-BuildTool $aapt @('compile','--dir',(Join-Path $source 'res'),'-o',$resources)
Invoke-BuildTool $aapt @('link','-o',$unsigned,'--manifest',(Join-Path $source 'AndroidManifest.xml'),'-I',$androidJar,'--java',$generated,'--min-sdk-version','27','--target-sdk-version','27',$resources)
$javaSources = @((Get-ChildItem -LiteralPath (Join-Path $source 'java'),$generated -Recurse -Filter '*.java' -File).FullName)
if($javaSources.Count -eq 0) { throw 'No Java sources found.' }
Invoke-BuildTool $javac (@('--release','8','-encoding','UTF-8','-classpath',$androidJar,'-d',$classes) + $javaSources)
$classesJar = Join-Path $run 'classes.jar'
Invoke-BuildTool $jar @('--create','--file',$classesJar,'-C',$classes,'.')
Invoke-BuildTool $java @('-cp',$d8,'com.android.tools.r8.D8','--min-api','27','--lib',$androidJar,'--output',$dex,$classesJar)
# ZIP APIs preserve resource entries while adding the single DEX file.
$archive = [IO.Compression.ZipFile]::Open($unsigned,[IO.Compression.ZipArchiveMode]::Update)
try {
    foreach($dexFile in Get-ChildItem -LiteralPath $dex -File -Filter '*.dex') {
        [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,$dexFile.FullName,$dexFile.Name,[IO.Compression.CompressionLevel]::Optimal)
    }
} finally { $archive.Dispose() }
Invoke-BuildTool $align @('-f','4',$unsigned,$aligned)
$keyDirectory = Join-Path $project 'local\launcher-test-signing'
[void](New-Item -ItemType Directory -Path $keyDirectory -Force)
$keystore = Join-Path $keyDirectory 'test-only.jks'
if(-not (Test-Path -LiteralPath $keystore)) {
    # Conventional public Android debug password; this key is local test-only, never a production credential.
    Invoke-BuildTool $keytool @('-genkeypair','-keystore',$keystore,'-storetype','JKS','-storepass','android','-keypass','android','-alias','frame-launcher-test','-keyalg','RSA','-keysize','3072','-validity','3650','-dname','CN=Frame Launcher Local Test','-noprompt')
}
Invoke-BuildTool $java @('-jar',$signer,'sign','--ks',$keystore,'--ks-key-alias','frame-launcher-test','--ks-pass','pass:android','--key-pass','pass:android','--min-sdk-version','27','--out',$signed,$aligned)
Invoke-BuildTool $java @('-jar',$signer,'verify','--verbose','--print-certs','--min-sdk-version','27',$signed)
Invoke-BuildTool $align @('-c','4',$signed)
$badging = & $aapt dump badging $signed
if($LASTEXITCODE -ne 0) { throw 'APK manifest inspection failed.' }
$badging | Set-Content -LiteralPath (Join-Path $run 'apk-badging.txt') -Encoding utf8
if(($badging -join "`n") -match 'uses-permission:') { throw 'Test launcher must request no permissions.' }
$receipt = [ordered]@{
    CreatedUtc=[DateTimeOffset]::UtcNow.ToString('o'); Apk=$signed
    Sha256=(Get-FileHash -LiteralPath $signed -Algorithm SHA256).Hash.ToLowerInvariant()
    CompilePlatform=$CompilePlatform; BuildTools=$BuildToolsVersion; MinSdk=27; TargetSdk=27
    PolicyGuardTests='passed'; ReturnLifecycleTests='passed'; RootPolicyQueryCompiled=$true
    Sources=@(Get-ChildItem -LiteralPath $source -Recurse -File | Sort-Object FullName | ForEach-Object {
        @{Path=[IO.Path]::GetRelativePath($app,$_.FullName);Sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
    })
}
$receipt | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $run 'build-receipt.json') -Encoding utf8
Write-Host "APK built and verified: $signed"
Write-Host "SHA256: $($receipt.Sha256)"
