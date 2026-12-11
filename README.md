# 南航教务通知速览 · NUAA AAO Notice

把教务处四个栏目（教学服务 / 学生培养 / 教学建设 / 教学资源）的通知抓到一个手机网页应用里，
自动**分类**、生成**三句话摘要**、抽取**截止时间**，并给出发送时间线视图。

- **安卓 App：全程本机运行**，手机自己直连教务处站点，抓取 / 解析 / 分类 / 摘要都在手机上完成，
  不经过任何服务器（见第 5 节）
- 也可当网页用：移动端优先的 PWA，添加到主屏后全屏运行、支持离线壳缓存
- 网页版服务端零依赖（只用 Node 内置模块 + `fetch`），一条命令启动
- 全部数据落盘（App 用 `notices-cache.json`，网页版用 `data/notices.json`），随时可离线浏览

```
┌─ 顶部：栏目切换（全部 / 教学服务 / 学生培养 / 教学建设 / 教学资源）
├─ 摘要卡：本周新通知 · 临近截止 · 未读统计
├─ 分类条：考试考务 / 选课学籍 / 教学运行 / 教材课程 / 实践毕设 / 教改质量 / 国际交流 / 公示公告
└─ 列表：卡片（分类色标 + 标题 + 摘要 + 截止倒计时 + 附件数 + 收藏）
```

---

## 1. 快速开始

```bash
cd nuaa-notice
node --version          # 需 Node 18+（用到全局 fetch），实测 v24 正常
npm start               # = node server.mjs，默认 http://0.0.0.0:8787
```

首次启动若 `data/notices.json` 不存在，会自动抓取四个栏目**全部历史页**（约 100+ 页，1~2 分钟）。
之后启动直接读缓存。

自定义端口 / 关闭启动时抓取：

```bash
PORT=9000 AUTO_CRAWL=0 node server.mjs          # macOS / Linux / Git Bash
$env:PORT='9000'; $env:AUTO_CRAWL='0'; node server.mjs   # Windows PowerShell
```

---

## 2. 命令

| 命令 | 作用 |
| --- | --- |
| `npm start` | 启动 Web 服务（含自动抓取） |
| `npm run crawl` | 增量抓取（每栏前 2 页 + 补 40 条详情），合并进 `data/notices.json` |
| `npm run crawl:deep` | 深抓（每栏前 8 页 + 补 200 条详情），用于长期没开机后的补齐 |
| `node tools/gen-icons.mjs` | 由 `public/icon.svg` 重新生成 PNG 图标 |
| `node tools/reanalyze.mjs` | 只用已缓存的正文重跑分类/摘要（不联网） |
| `node tools/probe-detail.mjs` | 抓 1 条详情页存到 `samples/`，用于排查解析问题 |

---

## 3. HTTP 接口

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/api/health` | 健康检查：通知总数、最后更新时间、是否正在抓取 |
| GET | `/api/columns` | 四个栏目元信息 |
| GET | `/api/categories` | 分类清单（key + 颜色 + 图标） |
| GET | `/api/notices` | 列表查询（见下） |
| GET | `/api/notice/:id` | 单条详情（正文、附件、要点） |
| GET | `/api/digest` | 摘要卡数据：本周新增、临近截止、分类计数、urgent |
| GET | `/api/refresh` | 触发一次抓取（`?deep=1` 深抓）；前端下拉刷新调用 |
| GET | `/api/log` | 最近一次抓取的状态与日志尾部 |

`/api/notices` 查询参数：

```
column=8230        栏目 id，或 all
category=选课学籍   分类名，或 all
q=选课             标题/摘要/正文关键词
days=14            仅看最近 N 天
sort=date|importance
limit=30           返回条数上限
```

收藏与已读是**纯前端本地状态**（localStorage），不占用服务端接口；前端拿全量列表后自行过滤。

返回项字段：

```json
{
  "id": "c8230a419893",
  "title": "关于2026-2027学年第二学期选课的通知",
  "url": "https://aao.nuaa.edu.cn/2026/1208/c8230a419893/page.htm",
  "date": "2026-12-09",
  "columnIds": ["8230"],
  "columnNames": ["教学服务"],
  "category": "选课学籍",
  "categoryColor": "#3e63dd",
  "abstract": "选课前，开放课程查询时间：12月10日10:00 ……",
  "points": ["选课前，开放课程查询时间：12月10日10:00", "……"],
  "deadlines": [{ "date": "2026-12-10", "time": "16:00", "text": "12月10日16:00" }],
  "tags": ["教务系统", "含附件", "面向学生"],
  "importance": 86,
  "clicks": 1204,
  "attachments": [{ "name": "附件1.pdf", "url": "..." }]
}
```

---

## 4. 分类与摘要

`lib/analyze.mjs` 是纯规则实现（不联网、不调用大模型，结果可复现、可解释）：

**分类**：8 个类目各有一组关键词，标题命中权重 ×3、正文 ×1，取分数最高者；
全部低于阈值时归入「其他通知」。类目与关键词表在 `CATEGORIES` 里，直接改数组即可扩展。

**摘要**：把正文切成句子 → 逐句打分（含数字/日期/`请/须/务必/截止/报名/申请` 等指令词加分，
`：` 结尾、`如下/以下` 结尾、`一、` 编号、`《（(附件` 开头、过短句子减分）→ 取前 3 句作要点，
最高分那句作卡片摘要。

**截止时间**：识别 `12月10日16:00`、`2027年1月15日前`、`12月29日前`、`即日起至…` 等写法，
输出标准化 `{date, time, text}`，前端据此显示「还剩 N 天 / 已截止」。

**重要度**：截止时间远近 + 类目权重 + 附件数 + 点击量综合评分（0~100），列表默认按日期倒序，
摘要卡里的「临近截止」按重要度排序。

改完规则后不必重抓正文，跑 `node tools/reanalyze.mjs` 即可即时看到效果。

---

## 5. 安卓 App

仓库根目录的 `nuaa-notice.apk` 是原生 Java 版 App（49 KB，minSdk 24 / targetSdk 34，v2+v3 签名）。
解析、分类、摘要、截止时间全部在手机本地算完，结果只写在 App 私有目录的 `notices-cache.json` 里。

功能：

- **打开即抓** —— 冷启动时缓存为空或超过 30 分钟就自动刷新；右上角「刷新」手动更新
- **分类筛选** —— 全部 + 8 个分类 chip（带条数），加一个「只看有截止」开关
- **卡片摘要** —— 分类色标、标题、一句话摘要、截止倒计时（今天 / 明天 / 还有 N 天 / 已截止）、附件数、浏览量
- **详情页** —— 一句话摘要、3 条要点、关键时间（D-day + 原文片段）、附件直链、标签、通知全文（可选中复制）、在浏览器打开原文
- **离线可看** —— 断网时直接显示上次抓到的内容并给出提示；长按卡片复制原文链接
- 抓取参数在 `MainActivity.refresh()`：`opt.pagesPerColumn`（每栏页数，默认 2）、`opt.detailLimit`（补正文条数，默认 40）

---

## 6. 目录

```
nuaa-notice/
├── server.mjs              # HTTP 服务 + API 路由（零依赖）
├── lib/
│   ├── source.mjs          # 站点抓取与 HTML 解析（列表 / 详情 / 分页）
│   ├── analyze.mjs         # 分类、摘要、截止时间、重要度
│   ├── store.mjs           # 本地 JSON 存储、去重合并、查询
│   └── util.mjs            # 通用工具（HTML 反转义、日期、限流）
├── public/                 # 前端（无构建步骤，原生 ES Module）
│   ├── index.html
│   ├── app.js
│   ├── style.css
│   ├── sw.js               # Service Worker（离线壳）
│   ├── manifest.webmanifest
│   └── icon-*.png
├── tools/                  # 抓取 / 图标 / 排查脚本
│   └── android-build/      # 命令行打 APK 的脚本（aapt2+javac+d8+apksigner）与 PC 自测
├── android/                # 原生 Java 工程：本机直连站点 + 本地分类摘要（无 WebView、无第三方依赖）
├── nuaa-notice.apk         # 已签名的安卓安装包（49 KB，全程本机运行）
├── data/notices.json       # 抓取结果（运行时生成）
└── samples/                # 排查用 HTML 样本
```

---

## 7. 常见问题

**列表有通知但摘要很长/很碎？**
摘要完全由规则决定，遇到新的排版套路（例如「有关事项通知如下」后接长段），
在 `lib/analyze.mjs` 的 `score()` 里给该模式加一条降权，再跑 `reanalyze`。

**同一篇通知出现在两个栏目？**
站点会跨栏转载。存储层按文章 id 去重，`columnIds` 保留全部归属，前端按归属过滤。

**App 里刷新失败／一直转圈？**
App 走的是手机自己的网络：连校园网或能访问 `aao.nuaa.edu.cn` 的网络即可，不需要电脑在旁边。
先用手机浏览器打开 https://aao.nuaa.edu.cn/8230/list.htm 确认能不能通；能通但 App 失败，多半是
运营商 DNS 劫持或代理证书问题，换个网络重试。断网时 App 会继续显示上次抓到的缓存。
想改抓取深度：`MainActivity.refresh()` 里的 `opt.pagesPerColumn` / `opt.detailLimit`。

**会漏掉新通知吗？**
网页版 `crawlColumn` 只抓第 1 页就能覆盖最新通知；App 默认每栏抓 2 页并为最新 40 条补正文，
点刷新即可增量覆盖。`npm run crawl` / `crawl:deep` 是网页版的增量与深抓脚本。

---

仅用于个人便捷浏览，内容版权归南京航空航天大学教务处所有，请以官网原文为准。

## 8. App 2.1 -> 2.2：闪退根因与修复

2.1 打开就闪退，真机日志给出的原文是：

```
NoSuchMethodError: No virtual method replaceAll(Ljava/util/function/Function;)Ljava/lang/String;
in class Ljava/util/regex/Matcher;
```

`Html.decodeEntities()` 用了 Java 9 才有的 `Matcher.replaceAll(Function)`，Android 运行时没有这个方法。
`javac --release 11` 能编过，但设备上一进列表就炸。2.2 改成手写循环：

```java
while (DEC_ENT.find()) {
    String rep = ENTITY_MAP.get(DEC_ENT.group(1)) ...;
    DEC_ENT.appendReplacement(sb, Matcher.quoteReplacement(rep));
}
DEC_ENT.appendTail(sb);
```

复查了全部 Java 源码，`List.of/String.join/isBlank/strip/Files.readString/Stream` 之类 Java 9+ API 在
Android 侧都是 0 处使用；`classes.dex` 里 `Ljava/util/function/` 的引用也是 0。

同批修的还有打包问题：之前用 .NET `ZipArchive` 的 `CompressionLevel.NoCompression` 打包，实际写出的仍是
deflate（level 0），`AndroidManifest.xml` 被压缩，安装器对 4 字节对齐的要求也不满足。2.2 起改用
`tools/android-build/PackApk.java`（`java.util.zip`，STORED + 预置 CRC/size）重打包，`apksigner`
只签 v2/v3，`zipalign` 的 4 字节对齐由构造时的 extra 字段保证。

排查命令：

```powershell
adb logcat -b crash -d                     # 上次崩溃完整堆栈
adb shell run-as cn.edu.nuaa.notice cat files/last-crash.txt
```

App 自己也会把最后一次崩溃写进 `filesDir/last-crash.txt`，下次启动在列表顶部红条显示，点一下复制全文。

## 9. 推 GitHub 慢：改了什么

`.gitignore` 补上了 `tools/android-build/{sdk,jdk17,dl,out}`、`android/**/build`、Gradle/IDE 缓存；
`.gitattributes` 明确二进制（APK/PNG/jar）与不做换行转换的 `samples/*.html`、`data/*.json`；
删掉了与根目录重复的 `tools/android-build/out/nuaa-notice.apk`；对象库重打包成一个 pack
（`git repack -adf --window=250 --depth=50`）。仓库侧已经没有可继续削减的体积：

| 项 | 数值 |
|---|---|
| 跟踪文件 | 64 个，合计 1,043 KB |
| `.git` 体积 | 约 353 KB（单 pack 289,379 B） |
| 历史最大 blob | `data/notices.json` 396,609 B |
| `git status` | 233 ms |
| `git pack-objects --all` | 0.12 s |
| `git credential fill` | 0.31 s |

### 9.1 链路体检（`scripts/net-bench.ps1`）

```powershell
.\scripts\net-bench.ps1                                # 用仓库当前 http.proxy
.\scripts\net-bench.ps1 -Proxy http://127.0.0.1:7890   # 换节点对比
.\scripts\net-bench.ps1 -Direct                        # 直连
```

2026-12-12 00:10 实测（代理 `127.0.0.1:15556`）：

| 指标 | 结果 | 含义 |
|---|---|---|
| 到代理 CONNECT | 1 ms | 本地代理自身没问题 |
| TLS 握手到 github.com | 0.49 / 1.13 / 2.34 s，偶发 4.0 s | 节点绕路、抖动大 |
| 首字节 TTFB | 1.07 / 1.51 / 2.29 s | 同上 |
| 上行（512 KB POST 到 `git-receive-pack`） | 187 / 314 / 440 KB/s | 够用 |
| 下行（codeload tar.gz） | 80 / 106 / 116 KB/s | 最弱一环 |
| `git push --dry-run` | 1.6 / 2.4 / 3.0 s | 每次推送的固定成本 |
| `git ls-remote` / `git fetch` | 2.2–3.8 s / 1.1–4.9 s | 每次同步都要付 |

对照实验（各 6 次中位数）：默认 schannel **2.02 s** ＜ OpenSSL 后端 2.50 s ＜ OpenSSL+HTTP/1.1 2.79 s；
HTTP/1.1 + schannel 1.89 s 与默认持平。**别开 `http.version=HTTP/1.1`，也别换 OpenSSL 后端。**
直连 `140.82.114.4:443` 能握手（0.49 s）但只有约 22 KB/s；`20.205.243.166`、`140.82.112.3` 超时；
`ssh.github.com:443` 经当前代理 `schannel: failed to receive handshake`，SSH-over-443 走不通。

### 9.2 一次推送的时间去哪了

按 354 KB/s 上行算，**全量** 1,043 KB 只要 2.9 s；日常只传增量，加 2.4 s 协商，**3–5 s 就该结束**。
实测中唯一一次 12.18 s 的推送，`GIT_TRACE_CURL` 里最大相邻间隔只有 392 ms，慢在 TLS 那 4 s 握手上，
是节点瞬时抖动而不是 git 配置问题。单次超过 30 s 就不在 git 侧了，记录三样再看：`push-fast.ps1` 的耗时、
`net-bench.ps1 -Proxy <另一节点>` 的对比、以及是命令行还是用编辑器推的。

## 10. 用 VS Code 推的时候慢？先把 GUI 那一层排掉

VS Code 用的是同一份 git。它自己的日志（`%APPDATA%\Code\logs\*\window*\exthost\vscode.git\Git.log`）写着：

```
使用来自 "E:\git\Git\cmd\git.exe" 的 git "2.56.1.windows.2"
> git status -z -uall [86ms]
> git for-each-ref ... [66ms]
> git check-ignore -v -z --stdin [62ms]
```

GUI 侧的本地命令全是 **50–110 ms**，没有额外开销。日志里唯一的长记录是

```
> git -c user.useConfigOnly=true commit --quiet [548254ms]
Aborting commit due to empty commit message.
```

548 秒来自「提交信息为空时输入框一直开着」，与网络无关；窗口刚打开时的
`git rev-parse --git-dir [964ms]`、`git merge-base [1517ms]` 是冷启动磁盘/杀软扫描，也不是网络。

这版 VS Code 的内置 Git 扩展默认值已经是 `git.autofetch=false`、`git.fetchOnPull=false`、
`git.pruneOnFetch=false`，本来就没有多余往返。**点 Sync 和敲命令行走同一条路，慢只可能慢在链路上。**

「Sync Changes」实际是三步，每步都吃一次 2–4 s 的跨境往返：

| 步骤 | 实测 |
|---|---|
| `git fetch`（prune 与否一样） | 1.08 / 1.18 / **4.89** s |
| `git pull --rebase --autostash` | ~1.2 s |
| `git push` | 1.4–3.0 s（空包），带增量约 +1 s |

仓库里已放好 `.vscode/settings.json`，只做三件事：关掉 autofetch 与不必要的 submodule 探测；
把 `tools/android-build/{sdk,jdk17,dl,out}` 从文件监视和搜索里排除（这三个目录合计约 1 GB，
以前每保存一次文件 VS Code 都在里面翻）；让 Git 日志带上推送命令的完整输出：

```json
"git.commandsToLog": ["push", "fetch", "pull", "ls-remote"]
```

以后在 GUI 里推一次，`Git.log` 里就能直接看到 `> git push ... [xxxxms]`，不用再猜。

想在命令行复现「Sync 按钮」并逐段计时：

```powershell
.\scripts\push-fast.ps1 -Sync              # fetch + pull --rebase + push，逐段打印 ms
.\scripts\push-fast.ps1 -Sync -SkipGc      # 跳过每次重打包（仓库小，本来只花 0.1 s）
```

> 提醒：这个仓库的 README 曾在编辑器里用旧缓冲区保存，把第 8、9 章覆盖掉过一次。
> 在 VS Code 里改 README 前先 `Ctrl+Shift+P` → `File: Revert File`，确认缓冲区是最新的再保存。

## 11. 保证上传速率的稳定配置

实测结论（2026-12-12 00:45）：同一台机器、同一条宽带，`git push` 走旧的 HTTP 代理
`127.0.0.1:15556` 是 61.85 KiB / 12 s；清掉 `http.proxy` 交给系统 TUN 直连是
**61.85 KiB / 2.99 s，写入 12.37 MiB/s**。差距全在代理节点，不在 git、VS Code 或打包。

### 11.1 已经固化的配置（一次设好，长期有效）

仓库级（`D:\nuaa-notice\.git\config`）：

```powershell
git config --local --unset http.proxy     # 不再写死某个代理端口
```

全局（`~/.gitconfig`）：

```powershell
git config --global http.https://github.com/.proxy ""   # 针对 github 强制直连（优先级高于 http.proxy）
git config --global core.compression 9                  # 上传前把包压到最小
git config --global push.default current
git config --global http.postBuffer 524288000
git config --global http.lowSpeedLimit 0                # 慢但不报错，别中途断
git config --global http.lowSpeedTime 999999
git config --global pull.rebase true                    # 和 VS Code 的 Sync 语义一致，不产生合并提交
git config --global rebase.autoStash true
git config --global fetch.prune true
```

第二条是关键：`http.<url>.proxy` 的优先级高于 `http.proxy`，所以哪怕哪天仓库或环境变量里
又写回了 `127.0.0.1:15556`，访问 GitHub 时也会被这条空值覆盖成直连。要重新走代理时，
把 `-Proxy` 传给 `push-fast.ps1`，或在命令里显式 `-c http.proxy=http://127.0.0.1:PORT`。

验证（应输出空行后再跟一行 url，且能列出远端提交）：

```powershell
git config --get http.proxy
git ls-remote --heads origin main        # 正常 1.3–1.8 s
```

### 11.2 代理失效会自动回退

`scripts/push-fast.ps1` 现在先做 500 ms 的 TCP 预检：配了代理但端口不通时打印

```
代理 http://127.0.0.1:1 不通（端口 500ms 内无响应），改用直连
```

并自动 `git config --unset http.proxy`，不会像以前那样卡十几秒再报
`Could not connect to server`。新增开关：

```powershell
.\scripts\push-fast.ps1 -NoProxy            # 强制直连（TUN）
.\scripts\push-fast.ps1 -Proxy http://127.0.0.1:7890   # 指定代理试一次
.\scripts\push-fast.ps1 -Sync               # fetch + pull --rebase + push，逐段计时
```

注意：Clash 的 fake-ip 模式会把 `github.com` 解析成 `127.0.0.1`，此时**再往 7890 转发会命中回环保护**
（`git -c http.proxy=http://127.0.0.1:7890 ls-remote` 0.1 s 直接失败）。TUN 模式下正确做法就是
「什么都不设」，让流量被透明代理接管。

### 11.3 每次推送前 30 秒体检

```powershell
.\scripts\net-bench.ps1
```

判读口径（三条都满足才算链路健康）：

| 指标 | 合格线 | 现在 |
|---|---|---|
| TLS 握手 | < 1.5 s | 0.5–1.8 s |
| 上行吞吐 | > 300 KB/s | 12 MiB/s（直连） |
| 空包 push 往返 | < 2.5 s | 1.8 s |

任一条不达标，说明当前节点/线路抖动：换节点后重测，或用 `-Proxy` 指定另一个端口对比。
日常一次推送的正常耗时是 **2–4 s**；连续几次都超过 15 s 再怀疑配置。

## 12. 点了「提交」后一直转圈、以为“传不上去”？

2026-12-12 01:05 现场抓到的一次：VS Code 源代码管理点提交后，界面一直在“正在提交…”，
几分钟没有反应。查进程：

```powershell
Get-CimInstance Win32_Process -Filter "Name='git.exe'" | ForEach-Object { $_.ProcessId, $_.CommandLine }
```

输出里挂着两个：

```
14256 | E:\git\Git\cmd\git.exe -c user.useConfigOnly=true commit --quiet
12700 | git.exe -c user.useConfigOnly=true commit --quiet
```

再列 VS Code 窗口标题，会看到一个是 `COMMIT_EDITMSG - nuaa-notice - Visual Studio Code`。

**原因：提交信息框是空的。** 空信息时 VS Code 不会替你编一条消息，而是打开
`COMMIT_EDITMSG` 让你手写，git 随即阻塞在这个编辑器上；只要那个标签页不关，`commit` 就一直等，
`push` 根本还没开始。所以现象是“网络在传”，实质是“压根没提交”。同一天 00:22 那次
`commit --quiet` 挂了 548 秒，最后以 `Aborting commit due to empty commit message.` 结束，是同一回事。

处理：

1. 把标题为 `COMMIT_EDITMSG` 的标签页关掉（里面填一句话再 Ctrl+S 保存并关闭也行）；
   也可以直接结束卡住的 git：`Stop-Process -Id <pid> -Force`（不会留 `index.lock`，已确认）。
2. **改掉习惯**：点提交前先在信息框里写一句非空的话。想让它自动带模板就配：
   `git config --local commit.template .gitmessage`。
3. 判据：`git status` 里改动标记在第一列（`M  ` 暂存）说明提交确实没落地；
   如果一直是“正在提交”而进程里有 `commit --quiet` 挂着，就是本条。

顺带一句：同一时间段里 README 被编辑器旧缓冲区回写了三次（每次删掉 214–216 行，把第 8–11 章抹掉），
三次都用 `git checkout HEAD -- README.md` 恢复。**在 VS Code 里打开 README 时别顺手 Ctrl+S**，
或者先 `Ctrl+Shift+P → File: Revert File` 把缓冲区换成磁盘上的版本再改。

