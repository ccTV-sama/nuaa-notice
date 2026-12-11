# 手工打包 APK（aapt2 + javac + d8 + zipalign + apksigner，不依赖 Gradle/AGP）
# 用法: pwsh -File build-apk.ps1
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$sdk  = Join-Path $here 'sdk'
$bt   = Join-Path $sdk 'build-tools\34.0.0'
$platformJar = Join-Path $sdk 'platforms\android-34\android.jar'
$out  = Join-Path $here 'out'

# d8(R8 8.2) 读 JDK25 编译出的 class 会 NPE，统一用自带的 JDK17
$jdkDir = Join-Path $here 'jdk17'
if (Test-Path $jdkDir) {
  $env:JAVA_HOME = (Get-ChildItem $jdkDir -Directory | Select-Object -First 1).FullName
  $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
  Write-Host "使用 JDK: $env:JAVA_HOME"
}

if (-not (Test-Path $platformJar)) { throw "缺少 android.jar：请先跑 setup-sdk.ps1" }
New-Item -ItemType Directory -Force -Path $out, "$out\obj", "$out\gen", "$out\dex" | Out-Null
Remove-Item "$out\*.apk", "$out\*.idsig", "$out\res.zip" -Force -ErrorAction SilentlyContinue
# 清掉上一次的中间产物，避免已删除的类（例如旧版 ServerConfig）残留在 dex 里
Remove-Item "$out\obj", "$out\gen", "$out\dex" -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path "$out\obj", "$out\gen", "$out\dex" | Out-Null

Write-Host '[1/6] aapt2 compile 资源'
& "$bt\aapt2.exe" compile --dir "$here\res" -o "$out\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile 失败' }

Write-Host '[2/6] aapt2 link 生成资源表 + R.java'
& "$bt\aapt2.exe" link `
  -o "$out\base.apk" `
  -I $platformJar `
  --manifest "$here\AndroidManifest.xml" `
  -R "$out\res.zip" `
  --java "$out\gen" `
  --min-sdk-version 24 `
  --target-sdk-version 34 `
  --version-code 4 `
  --version-name 2.2 `
  --auto-add-overlay
if ($LASTEXITCODE) { throw 'aapt2 link 失败' }

Write-Host '[3/6] javac 编译 Java 源码'
$srcs = Get-ChildItem "$here\src" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$rjava = Get-ChildItem "$out\gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$all = @($srcs) + @($rjava)
& javac -encoding UTF-8 --release 11 -nowarn -classpath $platformJar -d "$out\obj" @all
if ($LASTEXITCODE) { throw 'javac 失败' }

Write-Host '[4/6] d8 生成 dex'
$classes = Get-ChildItem "$out\obj" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& cmd /c "`"$bt\d8.bat`" --lib `"$platformJar`" --min-api 24 --output `"$out\dex`" $($classes -join ' ')"
if ($LASTEXITCODE) { throw 'd8 失败' }

Write-Host '[5/6] 组装 APK（全部 STORED，manifest/arsc 不压缩） + zipalign'
$packSrc = Join-Path $here 'tools\PackApk.java'
& javac -encoding UTF-8 --release 11 -nowarn -d "$out\tool" $packSrc
if ($LASTEXITCODE) { throw 'javac(PackApk) 失败' }
$plainApk = Join-Path $out 'plain.apk'
& java -cp "$out\tool" PackApk "$out\base.apk" "$out\dex\classes.dex" $plainApk
if ($LASTEXITCODE) { throw 'PackApk 失败' }
& "$bt\zipalign.exe" -f -p 4 $plainApk "$out\aligned.apk"
if ($LASTEXITCODE) { throw 'zipalign 失败' }

Write-Host '[6/6] 签名'
$ks = Join-Path $here 'debug.keystore'
if (-not (Test-Path $ks)) {
  & keytool -genkeypair -v -keystore $ks -storepass android -keypass android `
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 `
    -dname "CN=NUAA Notice, OU=Debug, O=Local, L=Nanjing, ST=Jiangsu, C=CN" | Out-Null
}
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android `
  --ks-key-alias androiddebugkey --v1-signing-enabled false `
  --v2-signing-enabled true --v3-signing-enabled true --min-sdk-version 24 `
  --out "$out\nuaa-notice.apk" "$out\aligned.apk"
if ($LASTEXITCODE) { throw 'apksigner 失败' }

& "$bt\apksigner.bat" verify --print-certs "$out\nuaa-notice.apk" | Select-Object -First 4
$apk = Get-Item "$out\nuaa-notice.apk"
Write-Host ("`n完成: {0}  ({1:N2} MB)" -f $apk.FullName, ($apk.Length / 1MB))


