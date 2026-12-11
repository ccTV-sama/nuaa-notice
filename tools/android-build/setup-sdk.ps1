# 安装 Android SDK 组件（cmdline-tools + platform 34 + build-tools 34.0.0）
# 用法: pwsh -File setup-sdk.ps1
$ErrorActionPreference = 'Stop'
$here = $PSScriptRoot
$sdk  = Join-Path $here 'sdk'
$zip  = Join-Path $here 'cmdline-tools.zip'

$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-25.0.4.7-hotspot'
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"

if (-not (Test-Path $zip)) { throw '缺少 cmdline-tools.zip，先跑：node download.mjs <url> cmdline-tools.zip' }

if (-not (Test-Path (Join-Path $sdk 'cmdline-tools\latest\bin\sdkmanager.bat'))) {
  Write-Host '[1/3] 解压 cmdline-tools'
  New-Item -ItemType Directory -Force -Path "$sdk\cmdline-tools" | Out-Null
  Expand-Archive -Path $zip -DestinationPath "$sdk\cmdline-tools\tmp" -Force
  Move-Item "$sdk\cmdline-tools\tmp\cmdline-tools" "$sdk\cmdline-tools\latest"
  Remove-Item "$sdk\cmdline-tools\tmp" -Recurse -Force
}

$sm = Join-Path $sdk 'cmdline-tools\latest\bin\sdkmanager.bat'

Write-Host '[2/3] 接受许可'
'y' * 20 | & $sm --sdk_root="$sdk" --licenses | Select-Object -Last 3

Write-Host '[3/3] 安装 platform-tools / platforms;android-34 / build-tools;34.0.0'
& $sm --sdk_root="$sdk" 'platform-tools' 'platforms;android-34' 'build-tools;34.0.0'

Write-Host '`nSDK 就绪:'
Get-ChildItem $sdk -Directory | Select-Object -ExpandProperty Name
