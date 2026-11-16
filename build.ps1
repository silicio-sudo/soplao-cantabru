# ============================================================
#  build.ps1 - Compila y firma Soplao Cantabru
#  Sin Gradle: aapt2 + ecj + d8 + apksigner del Android SDK.
# ============================================================
$ErrorActionPreference = "Stop"
$root   = Split-Path -Parent $MyInvocation.MyCommand.Path
$SDK    = Join-Path $env:LOCALAPPDATA "Android\Sdk"
$BT     = Join-Path $SDK "build-tools\36.0.0"
$BUILD  = Join-Path $root "build"
$TOOLS  = Join-Path $root "tools"
$ECJ    = Join-Path $TOOLS "ecj.jar"
$VERSION_CODE = 1
$VERSION_NAME = "1.0"

# --- Java 17 ---
$JAVA = $null
foreach ($c in @("C:\Program Files\Android\Android Studio\jbr\bin\java.exe")) {
    if (Test-Path $c) { $JAVA = $c; break }
}
if (-not $JAVA) {
    $adoptium = Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory -ErrorAction SilentlyContinue |
                Sort-Object Name -Descending | Select-Object -First 1
    if ($adoptium) {
        $cand = Join-Path $adoptium.FullName "bin\java.exe"
        if (Test-Path $cand) { $JAVA = $cand }
    }
}
if (-not $JAVA) { throw "Se necesita Java 17 (Android Studio o Temurin)." }
$env:PATH = (Split-Path $JAVA) + ";" + $env:PATH
Write-Host "Java: $JAVA"

# --- android.jar ---
$AJ = Get-ChildItem (Join-Path $SDK "platforms") -Directory |
      Where-Object { $_.Name -eq "android-36" } | Select-Object -First 1
if (-not $AJ) { $AJ = Get-ChildItem (Join-Path $SDK "platforms") -Directory | Select-Object -Last 1 }
$AJAR = Join-Path $AJ.FullName "android.jar"

Write-Host "== Soplao Cantabru $VERSION_NAME ==" -ForegroundColor Magenta
Write-Host "SDK: $SDK  |  build-tools: $BT"

if (Test-Path $BUILD) { Remove-Item $BUILD -Recurse -Force }
New-Item -ItemType Directory -Force -Path $BUILD, (Join-Path $BUILD "classes"),
    (Join-Path $BUILD "dex"), (Join-Path $BUILD "gen") | Out-Null

$RES = Join-Path $root "app\src\main\res"
$ASSETS = Join-Path $root "app\src\main\assets"
$SRC = Get-ChildItem (Join-Path $root "app\src\main\java") -Filter *.java -Recurse |
       ForEach-Object { $_.FullName }

$MANIFEST = Join-Path $BUILD "AndroidManifest.xml"
$manifestText = [IO.File]::ReadAllText((Join-Path $root "app\src\main\AndroidManifest.xml"), [Text.Encoding]::UTF8)
$manifestText = $manifestText -replace '<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
    '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.soplaocantabru.app">'
[IO.File]::WriteAllText($MANIFEST, $manifestText, (New-Object System.Text.UTF8Encoding($false)))

# --- 1. Recursos ---
& (Join-Path $BT "aapt2.exe") compile --dir $RES -o (Join-Path $BUILD "res.zip")
if ($LASTEXITCODE -ne 0) { throw "Fallo aapt2 compile" }

# --- 2. Enlazar recursos + manifiesto ---
$BASE = Join-Path $BUILD "base.apk"
& (Join-Path $BT "aapt2.exe") link -o $BASE -I $AJAR `
    --manifest $MANIFEST `
    --custom-package com.soplaocantabru.app `
    --min-sdk-version 26 --target-sdk-version 34 `
    --version-code $VERSION_CODE --version-name $VERSION_NAME `
    --java (Join-Path $BUILD "gen") (Join-Path $BUILD "res.zip")
if ($LASTEXITCODE -ne 0) { throw "Fallo aapt2 link" }

# --- 3. Java con ecj ---
$R = Join-Path $BUILD "gen"
& $JAVA -jar $ECJ -source 1.8 -target 1.8 -encoding UTF-8 -nowarn -proc:none `
    -classpath "$AJAR;$R" `
    -d (Join-Path $BUILD "classes") $SRC (Get-ChildItem $R -Filter *.java -Recurse | ForEach-Object { $_.FullName })
if ($LASTEXITCODE -ne 0) { throw "Fallo compilacion Java" }

# --- 4. Dex ---
$JAR = Join-Path $BUILD "classes.jar"
& (Join-Path (Split-Path $JAVA) "jar.exe") cf $JAR -C (Join-Path $BUILD "classes") .
if ($LASTEXITCODE -ne 0) { throw "Fallo al empaquetar las clases" }
& (Join-Path $BT "d8.bat") --release --min-api 26 --lib $AJAR --output (Join-Path $BUILD "dex") $JAR
if ($LASTEXITCODE -ne 0) { throw "Fallo d8" }

# --- 5. Anadir assets con "/" y classes.dex ---
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open($BASE, 'Update')
try {
    $assetRoot = (Get-Item $ASSETS).FullName.TrimEnd('\')
    Get-ChildItem $ASSETS -Recurse -File | ForEach-Object {
        $rel = $_.FullName.Substring($assetRoot.Length + 1).Replace('\', '/')
        $entry = $zip.CreateEntry("assets/$rel", [System.IO.Compression.CompressionLevel]::Optimal)
        $entry.LastWriteTime = $_.LastWriteTime
        $out = $entry.Open()
        $in = [IO.File]::OpenRead($_.FullName)
        $in.CopyTo($out)
        $in.Close(); $out.Close()
    }
    $entry = $zip.CreateEntry("classes.dex", [System.IO.Compression.CompressionLevel]::Optimal)
    $out = $entry.Open()
    $in = [IO.File]::OpenRead((Join-Path $BUILD "dex\classes.dex"))
    $in.CopyTo($out)
    $in.Close(); $out.Close()
} finally { $zip.Dispose() }

# --- 6. Alinear ---
$ALIGNED = Join-Path $BUILD "aligned.apk"
& (Join-Path $BT "zipalign.exe") -f -p 4 $BASE $ALIGNED
if ($LASTEXITCODE -ne 0) { throw "Fallo zipalign" }

# --- 7. Firmar ---
$KS = Join-Path $root "soplao-release.jks"
$OUT = Join-Path $root "Soplao-Cantabru-$VERSION_NAME.apk"
if (Test-Path $OUT) { Remove-Item $OUT -Force }
& (Join-Path $BT "apksigner.bat") sign --ks $KS --ks-key-alias soplao `
    --ks-pass "pass:Soplao2027!" --key-pass "pass:Soplao2027!" --out $OUT $ALIGNED
if ($LASTEXITCODE -ne 0) { throw "Fallo al firmar" }

# --- 8. Verificar ---
& (Join-Path $BT "apksigner.bat") verify --print-certs $OUT
if ($LASTEXITCODE -ne 0) { throw "La verificacion del APK ha fallado" }

$size = [math]::Round((Get-Item $OUT).Length/1MB, 2)
Write-Host ""
Write-Host "APK LISTO -> $OUT ($size MB)" -ForegroundColor Green
