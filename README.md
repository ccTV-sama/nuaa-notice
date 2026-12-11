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

### 手机上打开

1. 电脑与手机连同一个 Wi-Fi；
2. 查电脑内网 IP：`ipconfig`（Wi-Fi 适配器 IPv4，例如 `192.168.1.23`）；
3. 手机浏览器访问 `http://192.168.1.23:8787`；
4. 安卓 Chrome：菜单 →「添加到主屏幕」；iOS Safari：分享 →「添加到主屏幕」。
   之后像原生 App 一样全屏启动。

> PWA 的「安装」与服务端缓存脚本在 **https 或 localhost** 下才会完全生效。
> 局域网 http 访问可以正常用，只是不注册 Service Worker（页面功能不受影响）。
> 想要 https：用 `caddy reverse-proxy --from 你的域名 --to 127.0.0.1:8787`，
> 或 `cloudflared tunnel --url http://127.0.0.1:8787` 拿一个临时域名。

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

## 4. 分类与摘要怎么来的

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

## 5. 安卓 App（全程本机，不经过服务器）

仓库根目录的 `nuaa-notice.apk` 是原生 Java 版 App（49 KB，minSdk 24 / targetSdk 34，v2+v3 签名）。
**它不连接任何服务器**：装到手机上，App 自己用 HTTPS 请求 `aao.nuaa.edu.cn` 的四个栏目列表和正文，
解析、分类、摘要、截止时间全部在手机本地算完，结果只写在 App 私有目录的 `notices-cache.json` 里。

功能：

- **打开即抓** —— 冷启动时缓存为空或超过 30 分钟就自动刷新；右上角「刷新」手动更新
- **分类筛选** —— 全部 + 8 个分类 chip（带条数），加一个「只看有截止」开关
- **卡片摘要** —— 分类色标、标题、一句话摘要、截止倒计时（今天 / 明天 / 还有 N 天 / 已截止）、附件数、浏览量
- **详情页** —— 一句话摘要、3 条要点、关键时间（D-day + 原文片段）、附件直链、标签、通知全文（可选中复制）、在浏览器打开原文
- **离线可看** —— 断网时直接显示上次抓到的内容并给出提示；长按卡片复制原文链接
- 抓取参数在 `MainActivity.refresh()`：`opt.pagesPerColumn`（每栏页数，默认 2）、`opt.detailLimit`（补正文条数，默认 40）

装：

```bash
adb install -r nuaa-notice.apk        # 或把 APK 传到手机点击安装（允许“未知来源”）
```

自己改再打：

- **Android Studio**：打开 `android/` 直接 Run / Build（纯 Java，无第三方依赖、无 AndroidX，见 `android/README.md`）
- **不装 Studio**：`powershell -File tools/android-build/build-apk.ps1`
  （脚本自带 SDK/JDK 下载，跑 aapt2 → javac → d8 → zipalign → apksigner，产物 `out/nuaa-notice.apk`）
- **先在电脑上验证解析/分类**（不需要 Android）：`tools/android-build/selftest/SelfTest.java`
  会真的抓一遍站点并打印分类、摘要、要点、截止时间，例如 `java -cp out/st SelfTest 1 6`

> 桌面网页版（第 1~3 节的 Node 服务 + PWA）仍然保留，两者共用同一套分类/摘要规则：
> 移动端在 `android/app/src/main/java/cn/edu/nuaa/notice/Analyzer.java`，网页端在 `lib/analyze.mjs`。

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

**抓取报 `fetch failed` / `SEC_E_NO_CREDENTIALS`？**
本站 TLS 套件较老，Windows 自带的 curl(PowerShell) 可能握手失败，而 Node 的 OpenSSL 正常。
抓取一律走 Node，不要用 `Invoke-WebRequest` 验证连通性。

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
