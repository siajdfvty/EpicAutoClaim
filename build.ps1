# Epic 自动领取 构建脚本（无 Gradle：aapt2 + javac + d8 + zipalign + apksigner）
# 用法：pwsh -File build.ps1
$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Sdk  = "C:\Users\User\subhelper_build\android-sdk"
$Jdk  = "C:\Users\User\subhelper_build\jdk\jdk-17.0.21.1+2"
$env:JAVA_HOME = $Jdk
$env:PATH = (Join-Path $Jdk "bin") + ";" + $env:PATH
$Bt   = Join-Path $Sdk "build-tools\35.0.0"
if (-not (Test-Path (Join-Path $Bt "aapt2.exe"))) { $Bt = Join-Path $Sdk "build-tools\36.0.0" }
$Platform = Join-Path $Sdk "platforms\android-34\android.jar"
if (-not (Test-Path $Platform)) { $Platform = Join-Path $Sdk "platforms\android-36\android.jar" }

$Build = Join-Path $Root "build"
$Out   = Join-Path $Root "out"
$Ver   = "2.0.1"
New-Item -ItemType Directory -Force $Build, $Out | Out-Null
Remove-Item -Recurse -Force (Join-Path $Build "*") -ErrorAction SilentlyContinue

Write-Host "[1/7] aapt2 compile"
& (Join-Path $Bt "aapt2.exe") compile --dir (Join-Path $Root "res") -o (Join-Path $Build "res.zip")
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "[2/7] aapt2 link"
& (Join-Path $Bt "aapt2.exe") link -o (Join-Path $Build "base.apk") `
    -I $Platform --manifest (Join-Path $Root "AndroidManifest.xml") `
    -R (Join-Path $Build "res.zip") -A (Join-Path $Root "assets") --java (Join-Path $Build "gen") --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "[3/7] javac"
$genDir = Join-Path $Build "gen"
$classesDir = Join-Path $Build "classes"
New-Item -ItemType Directory -Force $classesDir | Out-Null
$srcList = @()
Get-ChildItem (Join-Path $Root "src"), $genDir -Recurse -Filter *.java | ForEach-Object { $srcList += $_.FullName }
$srcFile = Join-Path $Build "srcs.txt"
[IO.File]::WriteAllLines($srcFile, $srcList)
& (Join-Path $Jdk "bin\javac.exe") -encoding UTF-8 -source 8 -target 8 -Xlint:-options `
    -bootclasspath $Platform -classpath $Platform -d $classesDir "@$srcFile"
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[4/7] d8"
$dexDir = Join-Path $Build "dex"
New-Item -ItemType Directory -Force $dexDir | Out-Null
# 类文件打成 jar 再交给 d8（避免命令行过长）
$classesJar = Join-Path $Build "classes.jar"
& (Join-Path $Jdk "bin\jar.exe") cf $classesJar -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& (Join-Path $Bt "d8.bat") --release --lib $Platform --min-api 24 --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[5/7] package + zipalign"
$unsigned = Join-Path $Build "unsigned.apk"
Copy-Item (Join-Path $Build "base.apk") $unsigned -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($unsigned, 'Update')
$entry = $zip.GetEntry("classes.dex")
if ($entry) { $entry.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, (Join-Path $dexDir "classes.dex"), "classes.dex", [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$zip.Dispose()
$aligned = Join-Path $Build "aligned.apk"
& (Join-Path $Bt "zipalign.exe") -f -p 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "[6/7] sign"
$ks = Join-Path $Root "keystore.jks"
if (-not (Test-Path $ks)) {
    & (Join-Path $Jdk "bin\keytool.exe") -genkeypair -keystore $ks -alias epicautoclaim -keyalg RSA -keysize 2048 `
        -validity 10000 -storepass epicautoclaim -keypass epicautoclaim -dname "CN=EpicAutoClaim,O=OpenSource,C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}
$final = Join-Path $Out "EpicAutoClaim-v$Ver.apk"
& (Join-Path $Bt "apksigner.bat") sign --ks $ks --ks-pass pass:epicautoclaim --key-pass pass:epicautoclaim --out $final $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "[7/7] verify"
& (Join-Path $Bt "apksigner.bat") verify --print-certs $final | Select-Object -First 6
Write-Host ("APK: " + $final + " (" + [Math]::Round((Get-Item $final).Length / 1KB, 1) + " KB)")