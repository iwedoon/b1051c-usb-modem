# Builds usbmodem.apk without Gradle: aapt2 + javac + d8 + zipalign + apksigner (Windows PowerShell)
# Usage:  powershell -ExecutionPolicy Bypass -File build.ps1 [-Sdk C:\Android\Sdk] [-Jdk C:\jdk17]
# Needs JDK 17, Android SDK platform 34 and build-tools 34.0.0.
param([string]$Sdk = $env:ANDROID_HOME, [string]$Jdk = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
if (-not $Sdk -or -not $Jdk) { throw 'Set ANDROID_HOME and JAVA_HOME, or pass -Sdk and -Jdk' }
$proj = $PSScriptRoot
$bt   = "$Sdk\build-tools\34.0.0"
$jar  = "$Sdk\platforms\android-34\android.jar"
$env:JAVA_HOME = $Jdk
$env:Path = "$Jdk\bin;$env:Path"
$out  = "$proj\build"

function Invoke-Step($exe, [string[]]$argv) {
    & $exe @argv
    if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE)" }
}

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force "$out\gen", "$out\classes", "$out\dex" | Out-Null

# 1. resources + manifest
Invoke-Step "$bt\aapt2.exe" @('compile', '--dir', "$proj\res", '-o', "$out\res.zip")
Invoke-Step "$bt\aapt2.exe" @('link', '-o', "$out\base.apk", '-I', $jar, '--manifest', "$proj\AndroidManifest.xml",
    '--java', "$out\gen", "-A", "$proj\assets", "$out\res.zip")

# 2. java -> class (stubs = hidden system classes, compile only)
New-Item -ItemType Directory -Force "$out\stubs" | Out-Null
Invoke-Step "$env:JAVA_HOME\bin\javac.exe" (@('--release','17','-encoding','UTF-8','-Xlint:-options','-classpath',$jar,'-d',"$out\stubs") + @(Get-ChildItem -Recurse "$proj\stubs" -Filter *.java | ForEach-Object { $_.FullName }))
$srcs = @(Get-ChildItem -Recurse "$proj\src", "$out\gen" -Filter *.java | ForEach-Object { $_.FullName })
Invoke-Step "$env:JAVA_HOME\bin\javac.exe" (@('--release', '17', '-encoding', 'UTF-8', '-Xlint:-options',
    '-classpath', "$jar;$out\stubs", '-d', "$out\classes") + $srcs)

# 3. class -> dex
Push-Location "$out\classes"
Invoke-Step "$env:JAVA_HOME\bin\jar.exe" @('cf', "$out\classes.jar", '.')
Pop-Location
Invoke-Step "$bt\d8.bat" @('--release', '--min-api', '31', '--lib', $jar, '--classpath', "$out\stubs", '--output', "$out\dex", "$out\classes.jar")

# 4. package, align, sign
Copy-Item "$out\base.apk" "$out\unsigned.apk"
Push-Location "$out\dex"
Invoke-Step "$bt\aapt.exe" @('add', "$out\unsigned.apk", 'classes.dex')
Pop-Location
Invoke-Step "$bt\zipalign.exe" @('-f', '-p', '4', "$out\unsigned.apk", "$out\aligned.apk")
$ks = "$proj\debug.keystore"
if (-not (Test-Path $ks)) {
    Invoke-Step "$env:JAVA_HOME\bin\keytool.exe" @('-genkeypair', '-keystore', $ks, '-alias', 'usbmodem',
        '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-storepass', 'android', '-keypass', 'android',
        '-dname', 'CN=UsbModem')
}
Invoke-Step "$bt\apksigner.bat" @('sign', '--ks', $ks, '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
    '--out', "$proj\usbmodem.apk", "$out\aligned.apk")
Write-Host "APK: $proj\usbmodem.apk"
