# 链路体检：量化「推送到底慢在哪」
# 用法：
#   .\scripts\net-bench.ps1                        # 用仓库当前 http.proxy 测一轮
#   .\scripts\net-bench.ps1 -Proxy http://127.0.0.1:7890   # 对比另一个代理节点
#   .\scripts\net-bench.ps1 -Proxy '' -Direct      # 完全不走代理（会查 DNS 解析）
#
# 输出五段：代理 CONNECT / TLS 握手 / 上行吞吐 / 下行吞吐 / 空包 push 往返。

[CmdletBinding()]
param(
    [string]$Proxy = '__use_git_config__',
    [string]$Remote = 'origin',
    [switch]$Direct,
    [int]$TlsSamples = 6
)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

function Line($t) { Write-Host "`n== $t" -ForegroundColor Cyan }
function Stat($label, [double[]]$v, [string]$unit = 'ms') {
    if (-not $v -or $v.Count -eq 0) { Write-Host "  $label : 无数据" -ForegroundColor Yellow; return }
    $s = $v | Sort-Object
    $med = $s[[int][Math]::Floor($s.Count / 2)]
    Write-Host ('  {0,-12} min {1,8:N0}  med {2,8:N0}  max {3,8:N0}  {4}' -f $label, $s[0], $med, $s[-1], $unit)
}

if ($Proxy -eq '__use_git_config__') {
    $Proxy = (& git config --get http.proxy) 2>$null
    if (-not $Proxy) { $Proxy = '' }
}
if ($Direct) { $Proxy = '' }

$url = (& git remote get-url $Remote).Trim()
$host_ = ([uri]$url).Host
Write-Host "目标 $url"
if ($Proxy) { Write-Host "代理 $Proxy" } else { Write-Host '代理 直连' -ForegroundColor Yellow }

$curlBase = @('-sS', '--max-time', '25', '-o', 'NUL')
if ($Proxy) { $curlBase += @('-x', $Proxy) } else { $curlBase += '--noproxy' , '*' }

# ---------- 1. CONNECT + TLS ----------
Line "TLS / 握手（$TlsSamples 次）"
$conn = @(); $tls = @(); $ttfb = @()
for ($i = 1; $i -le $TlsSamples; $i++) {
    $o = & curl.exe @curlBase -w '%{time_connect} %{time_appconnect} %{time_starttransfer}' "https://$host_/" 2>$null
    if ($o -match '^([\d.]+) ([\d.]+) ([\d.]+)') {
        $conn += [double]$matches[1] * 1000
        $tls += [double]$matches[2] * 1000
        $ttfb += [double]$matches[3] * 1000
    } else {
        Write-Host "  第 $i 次失败：$o" -ForegroundColor Yellow
    }
}
Stat 'connect' $conn
Stat 'tls' $tls
Stat 'ttfb' $ttfb

# ---------- 2. 上行：POST 512 KB 到 git-receive-pack ----------
Line '上行吞吐（512 KB POST，HTTP 400 属正常：没带真实 pack）'
$cred = "protocol=https`nhost=$host_`n`n" | git credential fill 2>$null
$tok = ($cred | Where-Object { $_ -like 'password=*' }) -replace '^password=', ''
$up = @()
if (-not $tok) {
    Write-Host '  没有可用凭据，跳过上行测试' -ForegroundColor Yellow
} else {
    $b64 = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("x-access-token:$tok"))
    $hdr = Join-Path $env:TEMP 'bench-gh.hdr'
    [IO.File]::WriteAllText($hdr, "Authorization: Basic $b64`r`nContent-Type: application/x-git-receive-pack-request`r`n")
    $body = Join-Path $env:TEMP 'bench-512k.bin'
    $fs = [IO.File]::Create($body); $fs.SetLength(512KB); $fs.Close()
    $recv = $url -replace '\.git$', '' ; $recv = "$recv.git/git-receive-pack"
    foreach ($i in 1..3) {
        $o = & curl.exe @curlBase -H "@$hdr" -X POST --data-binary "@$body" -w '%{speed_upload}' $recv 2>$null
        if ($o -match '^[\d.]+$') { $up += [double]$o / 1KB } else { Write-Host "  第 $i 次失败" -ForegroundColor Yellow }
    }
    Stat '上行' $up 'KB/s'
    Remove-Item $hdr, $body -Force -ErrorAction SilentlyContinue
}

# ---------- 3. 下行：拉仓库压缩包 ----------
Line '下行吞吐（仓库 tar.gz）'
$down = @()
$owner = (([uri]$url).AbsolutePath -split '/')[1]
$name = (([uri]$url).AbsolutePath -split '/')[2] -replace '\.git$', ''
foreach ($i in 1..2) {
    $o = & curl.exe @curlBase -w '%{speed_download}' "https://codeload.github.com/$owner/$name/tar.gz/refs/heads/main" 2>$null
    if ($o -match '^[\d.]+$') { $down += [double]$o / 1KB }
}
Stat '下行' $down 'KB/s'

# ---------- 4. 空包 push 往返（git 自身开销） ----------
Line '空包 push 往返（协商 + 认证，不含数据）'
$pushes = @()
foreach ($i in 1..4) {
    $old = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $sw = [Diagnostics.Stopwatch]::StartNew()
    & git push --dry-run $Remote 2>&1 | Out-Null
    $sw.Stop(); $pushes += [double]$sw.Elapsed.TotalMilliseconds
    $ErrorActionPreference = $old
}
Stat 'dry-run' $pushes

# ---------- 5. 换算 ----------
Line '换算：一次真实推送大概多久'
$medTls = if ($tls.Count) { ($tls | Sort-Object)[[int]($tls.Count / 2)] } else { 0 }
$medUp = if ($up.Count) { ($up | Sort-Object)[[int]($up.Count / 2)] } else { 0 }
$medPush = if ($pushes.Count) { ($pushes | Sort-Object)[[int]($pushes.Count / 2)] } else { 0 }
$tracked = & git ls-files | ForEach-Object { (Get-Item $_ -ErrorAction SilentlyContinue).Length } | Measure-Object -Sum
$totalKB = if ($tracked) { $tracked.Sum / 1KB } else { 0 }
Write-Host ("  跟踪文件合计 {0:N0} KB" -f $totalKB)
if ($medUp -gt 0) {
    Write-Host ("  全量上传约 {0:N1} s（{1:N0} KB ÷ {2:N0} KB/s），握手固定成本 {3:N0} ms，git 协商 {4:N0} ms" -f `
        ($totalKB / $medUp), $totalKB, $medUp, $medTls, $medPush)
}
Write-Host '  结论口径：握手/协商 >2 s 说明节点绕路；上行 <200 KB/s 说明节点限速，换节点比改 git 配置有效。' -ForegroundColor DarkGray
