# 电量检测系统 · 一键构建脚本
# 纯 Java + aapt2 / javac / d8 / zipalign / apksigner，不依赖 Gradle。
# 说明：aapt2、d8 在 Windows 下对含中文的路径不友好，因此构建在 %TEMP%\bsbuild 下进行，
#       产物自动回拷到 dist\。源码与产物仍在原项目目录。
#
# 用法：powershell -ExecutionPolicy Bypass -File build.ps1 [-SkipSign]
param(
    [switch]$SkipSign
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $MyInvocation.MyCommand.Path
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME }
       elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT }
       else { 'C:\Users\Y\AppData\Local\Android\Sdk' }
$bt = Join-Path $sdk 'build-tools\36.0.0'
$platform = Join-Path $sdk 'platforms\android-36\android.jar'
$version = '1.3.3'
$versionCode = '19'
$apkName = "电量检测系统-$version.apk"

function Step($name) { Write-Host "==> $name" -ForegroundColor Cyan }
function Check($code, $name) { if ($code -ne 0) { throw "$name 失败（exit=$code）" } }

# JDK：先看 PATH，找不到就去常见安装目录里挑一个（有的安装器不写 PATH，
# 直接跑脚本会报 javac 不是命令；1.3.1 起构建脚本自己兜底）
if (-not (Get-Command javac -ErrorAction SilentlyContinue)) {
    $cand = Get-ChildItem -Path 'C:\Program Files\Eclipse Adoptium','C:\Program Files\Java',
        'C:\Program Files\Microsoft','C:\Program Files\Android\Android Studio\jbr' `
        -Filter javac.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($cand) {
        $env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $cand.FullName)
        $env:Path = "$($cand.DirectoryName);$env:Path"
    } else {
        throw '找不到 javac：请安装 JDK 17+，或把它的 bin 目录加进 PATH'
    }
}
if (-not (Get-Command cmd -ErrorAction SilentlyContinue)) {
    # 极少数环境的 PATH 被裁剪过，cmd 不在里面；补上系统目录即可
    $env:Path = "$env:SystemRoot\System32;$env:SystemRoot;$env:Path"
}

if (-not (Test-Path $platform)) { throw "找不到 android.jar：$platform" }
if (-not (Test-Path (Join-Path $bt 'aapt2.exe'))) { throw "找不到 build-tools：$bt" }

# ---------------------------------------------------------------- 准备干净工作目录
$work = Join-Path $env:TEMP 'bsbuild'
if (Test-Path $work) { Remove-Item -LiteralPath $work -Recurse -Force -ErrorAction SilentlyContinue }
New-Item -ItemType Directory -Force -Path $work | Out-Null
Copy-Item -Path (Join-Path $project 'app') -Destination $work -Recurse -Force
Copy-Item -Path (Join-Path $project 'libs') -Destination $work -Recurse -Force

$app = Join-Path $work 'app'
$libs = Join-Path $work 'libs'
$out = Join-Path $work 'out'
$gen = Join-Path $out 'gen'
$classes = Join-Path $out 'classes'
$dexDir = Join-Path $out 'dex'
$flatDir = Join-Path $out 'flat'
New-Item -ItemType Directory -Force -Path $out, $gen, $classes, $dexDir, $flatDir | Out-Null

# ---------------------------------------------------------------- 1. 编译资源
Step 'aapt2 compile'
& "$bt\aapt2.exe" compile --dir "$app\res" -o "$out\res.zip"
Check $LASTEXITCODE 'aapt2 compile'

# ---------------------------------------------------------------- 2. 解开 flat + 链接
Step 'aapt2 link'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zipArc = [System.IO.Compression.ZipFile]::OpenRead("$out\res.zip")
foreach ($e in $zipArc.Entries) {
    [System.IO.Compression.ZipFileExtensions]::ExtractToFile(
        $e, (Join-Path $flatDir $e.FullName), $true)
}
$zipArc.Dispose()
$flat = Get-ChildItem -LiteralPath $flatDir -Recurse -Filter *.flat | ForEach-Object { $_.FullName }
$linkArgs = @('link', '-o', "$out\base.apk", '-I', $platform,
    '--manifest', "$app\AndroidManifest.xml", '--java', $gen,
    '--min-sdk-version', '26', '--target-sdk-version', '36',
    '--version-code', $versionCode, '--version-name', $version, '--auto-add-overlay') + $flat
& "$bt\aapt2.exe" @linkArgs
Check $LASTEXITCODE 'aapt2 link'

# ---------------------------------------------------------------- 3. javac
Step 'javac'
$src = @(Get-ChildItem -LiteralPath "$app\src" -Recurse -Filter *.java) +
       @(Get-ChildItem -LiteralPath $gen -Recurse -Filter *.java)
$jars = @("$libs\api-classes.jar", "$libs\provider-classes.jar",
          "$libs\aidl-classes.jar", "$libs\shared-classes.jar")
$cp = $jars -join ';'
& javac -encoding UTF-8 -source 8 -target 8 -nowarn -Xlint:-options `
    -bootclasspath $platform -classpath $cp -d $classes $src.FullName
Check $LASTEXITCODE 'javac'

# ---------------------------------------------------------------- 4. 打包 class + d8
Step 'd8'
$classesJar = Join-Path $out 'classes.jar'
& jar cf $classesJar -C $classes .
Check $LASTEXITCODE 'jar'
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $platform `
    --output $dexDir $classesJar @jars
Check $LASTEXITCODE 'd8'

# ---------------------------------------------------------------- 5. 组装
Step '装 dex 进 APK'
Copy-Item "$out\base.apk" "$out\unsigned.apk" -Force
$z = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
    $z, "$dexDir\classes.dex", 'classes.dex',
    [System.IO.Compression.CompressionLevel]::Optimal) | Out-Null
$z.Dispose()

Step 'zipalign'
& "$bt\zipalign.exe" -p -f 4 "$out\unsigned.apk" "$out\aligned.apk"
Check $LASTEXITCODE 'zipalign'

# ---------------------------------------------------------------- 6. 签名 + 回拷
$distDir = Join-Path $project 'dist'
New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$target = Join-Path $distDir $apkName

if ($SkipSign) {
    Copy-Item "$out\aligned.apk" $target -Force
    Write-Host "已跳过签名：$target" -ForegroundColor Yellow
    exit 0
}

$ks = Join-Path $work 'batteryscope.keystore'
$ksPass = 'batteryscope'
$projectKs = Join-Path $project 'tools\batteryscope.keystore'
if (Test-Path $projectKs) {
    Copy-Item $projectKs $ks -Force
} else {
    Step '生成签名密钥'
    & keytool -genkeypair -v -keystore $ks -alias batteryscope -keyalg RSA -keysize 2048 `
        -validity 36500 -storepass $ksPass -keypass $ksPass `
        -dname 'CN=BatteryScope, OU=App, O=Local, L=Guangzhou, S=Guangdong, C=CN'
    Check $LASTEXITCODE 'keytool'
    New-Item -ItemType Directory -Force -Path (Join-Path $project 'tools') | Out-Null
    Copy-Item $ks $projectKs -Force
}

Step 'apksigner'
& "$bt\apksigner.bat" sign --ks $ks --ks-pass "pass:$ksPass" --key-pass "pass:$ksPass" `
    --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
    --out $target "$out\aligned.apk"
Check $LASTEXITCODE 'apksigner'

Step '校验'
& "$bt\apksigner.bat" verify --print-certs $target | Select-Object -First 4
& "$bt\aapt2.exe" dump badging $target | Select-Object -First 2

$size = [math]::Round((Get-Item $target).Length / 1MB, 2)
Write-Host "`n构建成功：$target（$size MB）" -ForegroundColor Green
