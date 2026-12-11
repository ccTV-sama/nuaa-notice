# 推送加速（Windows / PowerShell）
# 用法：
#   .\scripts\push-fast.ps1              # 调优 + 整理对象 + 推送，打印耗时
#   .\scripts\push-fast.ps1 -DryRun      # 只测连通性与协商，不真正推送
#   .\scripts\push-fast.ps1 -Retry 3     # 失败自动重试
#   .\scripts\push-fast.ps1 -Proxy http://127.0.0.1:15556 -Http11
#
# 说明：只改 git 配置与打包方式，不动任何项目代码。

[CmdletBinding()]
param(
    [string]$Remote = 'origin',
    [string]$Branch = '',
    [int]$Retry = 1,
    [string]$Proxy = '',
    [switch]$DryRun,
    [switch]$Http11,
    [switch]$NoCompress,
    [switch]$SkipGc,
    [switch]$Sync,
    [switch]$NoProxy
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

function Step($msg) { Write-Host "==> $msg" -ForegroundColor Cyan }
function Ok($msg) { Write-Host "    $msg" -ForegroundColor DarkGray }

$gitDir = (& git rev-parse --git-dir).Trim()
if (-not (Test-Path (Join-Path $gitDir 'config'))) { throw '这里不是 git 仓库' }

if (-not $Branch) {
    $Branch = (& git rev-parse --abbrev-ref HEAD).Trim()
    if ($Branch -eq 'HEAD') { throw '当前处于游离 HEAD，请先切到分支' }
}

# ---------- 1. 配置调优 ----------
Step '设置 git 传输参数（可重复执行）'
& git config http.postBuffer 524288000        # 大对象走整块上传，减少分片握手
& git config http.maxRequestBuffer 100M
& git config core.compression 9               # 上传前把包压到最小
& git config pack.windowMemory 256m
& git config pack.threads 0
& git config push.default current
& git config http.lowSpeedLimit 0             # 慢但没断就别中途放弃
& git config http.lowSpeedTime 999999
if ($Http11) {
    & git config http.version HTTP/1.1        # 代理对 HTTP/2 多路复用支持差时，1.1 反而更快
    Ok 'http.version = HTTP/1.1'
} else {
    & git config --unset http.version 2>$null
}
$cur = (& git config --get http.proxy) 2>$null
if ($NoProxy) {
    if ($cur) { & git config --unset http.proxy }
    Ok '不使用代理（走系统 TUN / 直连）'
} elseif ($Proxy) {
    & git config http.proxy $Proxy
    Ok "http.proxy = $Proxy"
} elseif ($cur) {
    Ok "当前代理 http.proxy = $cur（连不上会自动回退直连）"
} else {
    Ok '未配置代理（直连 / 系统 TUN 透明代理）'
}
Ok 'done'

# ---------- 2. 收紧对象库 ----------
Step '整理对象库（把松散对象压成一个 pack，减少协商与上传开销）'
$before = (Get-ChildItem (Join-Path $gitDir 'objects') -Recurse -File -ErrorAction SilentlyContinue |
           Measure-Object Length -Sum).Sum
if (-not $SkipGc) {
    & git gc --auto --quiet
    & git repack -adf --window=250 --depth=50 --quiet
}
$after = (Get-ChildItem (Join-Path $gitDir 'objects') -Recurse -File -ErrorAction SilentlyContinue |
          Measure-Object Length -Sum).Sum
Ok ('objects: {0:N0} B -> {1:N0} B' -f $before, $after)

# ---------- 3. 连通性与待推送体积 ----------
Step '大文件体检（>1 MB 的已跟踪文件都会拖慢每次推送）'
$big = & git ls-files | ForEach-Object {
    $f = Get-Item -LiteralPath $_ -ErrorAction SilentlyContinue
    if ($f -and $f.Length -gt 1MB) { [pscustomobject]@{ Size = $f.Length; Path = $_ } }
} | Sort-Object Size -Descending
if ($big) {
    $big | ForEach-Object { Write-Host ('    {0,8:N2} MB  {1}' -f ($_.Size / 1MB), $_.Path) -ForegroundColor Yellow }
    Write-Host '    建议：移出版本库或改用 .gitignore 忽略' -ForegroundColor Yellow
} else {
    Ok '没有超过 1 MB 的跟踪文件'
}

Step "检测远端 $Remote"
$url = (& git remote get-url $Remote).Trim()
Ok "url = $url"
$probeProxy = (& git config --get http.proxy) 2>$null
if ($probeProxy -and -not $Proxy -and -not $NoProxy) {
    try {
        $u = [uri]$probeProxy
        $tc = New-Object Net.Sockets.TcpClient
        $iar = $tc.BeginConnect($u.Host, $u.Port, $null, $null)
        if (-not $iar.AsyncWaitHandle.WaitOne(500)) { throw '端口 500ms 内无响应' }
        $tc.EndConnect($iar)
        $tc.Close()
    } catch {
        Write-Host ("    代理 {0} 不通（{1}），改用直连" -f $probeProxy, $_.Exception.Message) -ForegroundColor Yellow
        & git config --unset http.proxy
    }
}

$eap = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$sw = [Diagnostics.Stopwatch]::StartNew()
$probe = & git ls-remote --heads $Remote $Branch 2>&1
$probeCode = $LASTEXITCODE
$sw.Stop()
if ($probeCode -ne 0) {
    $used = (& git config --get http.proxy) 2>$null
    if ($used -and -not $Proxy -and -not $NoProxy) {
        Write-Host ("    经代理 {0} 连不上，改用直连重试" -f $used) -ForegroundColor Yellow
        & git config --unset http.proxy
        $sw = [Diagnostics.Stopwatch]::StartNew()
        $probe = & git -c http.proxy= ls-remote --heads $Remote $Branch 2>&1
        $probeCode = $LASTEXITCODE
        $sw.Stop()
    }
}
$ErrorActionPreference = $eap
if ($probeCode -ne 0) { throw ("无法连接远端：{0}" -f ($probe -join ' ')) }
Ok ('ls-remote 往返 {0:N0} ms' -f $sw.Elapsed.TotalMilliseconds)

$upstream = "$Remote/$Branch"
$hasUpstream = $false
& git rev-parse --verify --quiet $upstream | ForEach-Object { $hasUpstream = [bool]$_ }
if ($hasUpstream) {
    $range = "$upstream..HEAD"
    $stats = & git rev-list --count $range
    $bytes = & git cat-file --batch-check='%(objectsize)' --batch-all-objects |
             ForEach-Object { [int64]$_ } | Measure-Object -Sum
    Ok "待推送提交 $stats 个"
} else {
    Ok "远端还没有 $Branch 分支（将新建）"
}

# ---------- 4. 预估待上传对象数 ----------
if ($hasUpstream) {
    $newObjs = (& git rev-list --objects "$upstream..HEAD" | Measure-Object).Count
    Ok "待上传对象约 $newObjs 个（已推过的对象不会重复上传）"
}

# ---------- 4.5 可选：同步（fetch + rebase），等价 VS Code 的 Sync 按钮 ----------
if ($Sync) {
    Step "同步：fetch + pull --rebase（等价 VS Code 的 Sync Changes）"
    $tc = [Diagnostics.Stopwatch]::StartNew()
    & git fetch --prune $Remote 2>&1 | Out-Null
    $tc.Stop()
    Ok ('fetch      {0,7:N0} ms' -f $tc.Elapsed.TotalMilliseconds)
    $td = [Diagnostics.Stopwatch]::StartNew()
    $pullOut = & git pull --rebase --autostash $Remote $Branch 2>&1
    $pullCode = $LASTEXITCODE
    $td.Stop()
    $pullOut | ForEach-Object { Ok $_ }
    Ok ('pull       {0,7:N0} ms（退出码 {1}）' -f $td.Elapsed.TotalMilliseconds, $pullCode)
    if ($pullCode -ne 0) { throw 'pull 失败：先解决冲突，再单独推送' }
}
# ---------- 5. 推送 ----------
$attempt = 0
do {
    $attempt++
    Step "推送 $Branch -> $Remote（第 $attempt/$Retry 次）"
    $env:GIT_HTTP_LOW_SPEED_LIMIT = '0'
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $args = @('push', '--progress', '--porcelain')
    if ($DryRun) { $args += '--dry-run' }
    $args += @($Remote, "refs/heads/$Branch")
    $out = & git @args 2>&1
    $code = $LASTEXITCODE
    $sw.Stop()
    $out | ForEach-Object { Ok $_ }
    Ok ('耗时 {0:N1} s，退出码 {1}' -f $sw.Elapsed.TotalSeconds, $code)
    if ($code -eq 0) { break }
    if ($attempt -lt $Retry) {
        Write-Host '    失败，10 秒后重试…' -ForegroundColor Yellow
        Start-Sleep -Seconds 10
    }
} while ($attempt -lt $Retry)

if ($code -ne 0) { throw "推送失败（退出码 $code）" }
Write-Host "完成：$Branch 已推送到 $Remote" -ForegroundColor Green
