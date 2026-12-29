# Local test APK using only JDK 17+ and the Android SDK. No global Gradle install.
[CmdletBinding()]
param(
    [string]$Sdk = $env:ANDROID_HOME,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$BuildTools
)
$ErrorActionPreference = 'Stop'
if (!$Sdk) { $Sdk = $env:ANDROID_SDK_ROOT }
if (!$Sdk -or !$Jdk) { throw 'Set ANDROID_HOME and JAVA_HOME or pass -Sdk and -Jdk.' }
$Sdk = (Resolve-Path -LiteralPath $Sdk).Path
$Jdk = (Resolve-Path -LiteralPath $Jdk).Path
if (!$BuildTools) { $BuildTools = Join-Path $Sdk 'build-tools\36.0.0' }
$BuildTools = (Resolve-Path -LiteralPath $BuildTools).Path
function Invoke-AndroidTool([string]$Tool, [string[]]$Parameters) {
    & $Tool @Parameters
    if ($LASTEXITCODE -ne 0) { throw "$Tool failed with $LASTEXITCODE" }
}
Push-Location $PSScriptRoot
try {
    $metadata = Get-Content -Raw -LiteralPath 'app\build.gradle'
    function Get-AndroidField([string]$Field) {
        if ($metadata -notmatch "(?m)^\s*$Field\s+'?([A-Za-z0-9.]+)'?\s*$") {throw "Missing $Field"}
        $Matches[1]
    }
    $platform = Get-AndroidField 'compileSdk'
    $min = Get-AndroidField 'minSdk'
    $target = Get-AndroidField 'targetSdk'
    $version = Get-AndroidField 'versionName'
    $code = Get-AndroidField 'versionCode'
    $package = Get-AndroidField 'applicationId'
    $android = (Get-Item -LiteralPath "$Sdk\platforms\android-$platform\android.jar").FullName
    $src = (Get-Item -LiteralPath 'app\src\main').FullName
    $out = (New-Item -ItemType Directory -Path 'output' -Force).FullName
    $stage = (New-Item -ItemType Directory -Path "build\apk-$([guid]::NewGuid().ToString('N').Substring(0,8))").FullName
    foreach ($item in 'gen','classes','dex') {
        New-Item -ItemType Directory -Path "$stage\$item" | Out-Null
    }
    # AGP supplies the manifest package when building in Android Studio.
    [xml]$manifest = Get-Content -Raw "$src\AndroidManifest.xml"
    $manifest.DocumentElement.SetAttribute('package',$package)
    $manifest.Save("$stage\AndroidManifest.xml")
    $java = "$Jdk\bin\java.exe"
    $aapt = "$BuildTools\aapt2.exe"
    Invoke-AndroidTool $aapt @('compile','--dir',"$src\res",'-o',"$stage\res.zip")
    Invoke-AndroidTool $aapt @('link','-I',$android,'--manifest',"$stage\AndroidManifest.xml",
        '--java',"$stage\gen",'--min-sdk-version',$min,'--target-sdk-version',$target,
        '--version-code',$code,'--version-name',$version,'-o',"$stage\base.apk","$stage\res.zip")
    $sources = Get-ChildItem "$src\java","$stage\gen" -Recurse -Filter '*.java' |
        Select-Object -ExpandProperty FullName
    Invoke-AndroidTool "$Jdk\bin\javac.exe" (@('--release','8','-encoding','UTF-8','-classpath',$android,
        '-d',"$stage\classes") + $sources)
    Invoke-AndroidTool "$Jdk\bin\jar.exe" @('cf',"$stage\app.jar",'-C',"$stage\classes",'.')
    Invoke-AndroidTool $java @('-cp',"$BuildTools\lib\d8.jar",'com.android.tools.r8.D8',
        '--release','--min-api',$min,'--lib',$android,'--output',"$stage\dex","$stage\app.jar")
    $apk = [IO.Compression.ZipFile]::Open("$stage\base.apk",'Update')
    try {
        # aapt2 -A on Windows can emit backslashes in nested asset names.
        # AssetManager on Android requires forward slashes, including inside the ZIP.
        $assets = Get-ChildItem "$src\assets" -Recurse -File
        foreach ($file in $assets) {
            $entry = [IO.Path]::GetRelativePath($src,$file.FullName).Replace('\','/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk,$file.FullName,$entry) | Out-Null
        }
        foreach ($dex in (Get-ChildItem "$stage\dex\*.dex")) {
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                $apk,$dex.FullName,$dex.Name,[IO.Compression.CompressionLevel]::NoCompression) | Out-Null
        }
    } finally { $apk.Dispose() }
    $apk = [IO.Compression.ZipFile]::OpenRead("$stage\base.apk")
    try {
        foreach ($entry in $apk.Entries) {
            if ($entry.FullName.Contains('\')) { throw "Invalid APK entry $($entry.FullName)" }
        }
        foreach ($file in $assets) {
            $entry = [IO.Path]::GetRelativePath($src,$file.FullName).Replace('\','/')
            if ($apk.GetEntry($entry).Length -ne $file.Length) { throw "Missing or incomplete asset $entry" }
        }
    } finally { $apk.Dispose() }
    Invoke-AndroidTool "$BuildTools\zipalign.exe" @('-f','4',"$stage\base.apk","$stage\aligned.apk")
    $key = "$PSScriptRoot\.local\android-debug.keystore"
    if (!(Test-Path -LiteralPath $key)) {
        New-Item -ItemType Directory -Path '.local' -Force | Out-Null
        Invoke-AndroidTool "$Jdk\bin\keytool.exe" @('-genkeypair','-keystore',$key,
            '-alias','androiddebugkey','-storepass','android','-keypass','android',
            '-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=HLocation Android Local Test')
    }
    $name = "HLocation-Android-$version.apk"
    $signer = "$BuildTools\lib\apksigner.jar"
    Invoke-AndroidTool $java @('-jar',$signer,'sign','--ks',$key,'--ks-key-alias','androiddebugkey',
        '--ks-pass','pass:android','--v4-signing-enabled','false','--out',"$stage\$name","$stage\aligned.apk")
    Invoke-AndroidTool $java @('-jar',$signer,'verify','--verbose','--print-certs',"$stage\$name")
    Invoke-AndroidTool "$BuildTools\zipalign.exe" @('-c','4',"$stage\$name")
    Copy-Item -LiteralPath "$stage\$name" -Destination "$out\$name" -Force
    $hash = (Get-FileHash "$out\$name").Hash.ToLowerInvariant()
    "$hash  $name" | Set-Content "$out\SHA256SUMS.txt" -Encoding ascii
    Write-Output "$out\$name"
} finally { Pop-Location }
