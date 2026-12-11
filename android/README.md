# Android App（原生 Java，全程本机运行）

这是一个**独立 App**：装到手机上后，它自己用 HTTPS 直接访问教务处四个栏目，
列表解析、正文抓取、分类、摘要、截止时间都在手机本地算完。
不需要电脑、不需要局域网、不需要 Node 服务，也没有任何第三方依赖（不用 AndroidX / Kotlin）。

```
app/src/main/java/cn/edu/nuaa/notice/
├── MainActivity.java    # 首页：标题栏 + 分类 chip + 通知卡片列表 + 刷新
├── DetailActivity.java  # 详情：摘要 / 要点 / 关键时间 / 附件 / 标签 / 全文
├── Notice.java          # 数据模型（含 Attach / Deadline）
├── Source.java          # 站点抓取与 HTML 解析（列表、详情、分页）——纯 Java
├── Crawl.java           # 抓取编排：四栏目 → 去重 → 并发补正文 → 分析
├── Analyzer.java        # 分类、一句话摘要、要点、截止时间、重要度、标签——纯 Java
├── Html.java            # HTML 反转义 / 去标签 / 配平 div 截取——纯 Java
├── Store.java           # 本机缓存（filesDir/notices-cache.json，手写 JSON）
└── Ui.java              # 纯代码建界面用的小工具（dp / 圆角 / 文字）
```

## 直接用现成 APK

仓库根目录的 `nuaa-notice.apk` 已签好名（v2+v3，minSdk 24 / targetSdk 34，49 KB）。

```bash
adb install -r nuaa-notice.apk     # 或传到手机点击安装（允许「未知来源」）
```

装完打开即抓，右上角「刷新」手动更新；断网时显示上次抓到的缓存。

## 在 Android Studio 里打包

Android Studio 打开 `android/` → Run；或命令行：

```bash
cd android
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
```

首次命令行需要 Gradle Wrapper（Android Studio 会自动生成，或 `gradle wrapper --gradle-version 8.7`）。

## 不装 Android Studio / Gradle 也能打

只依赖 JDK 17 + Android SDK（`platforms;android-34`、`build-tools;34.0.0`）：

```powershell
pwsh -File build-apk.ps1
```

脚本做的事：`aapt2 compile` → `aapt2 link`（生成 R.java）→ `javac --release 11` → `d8` →
把 `classes.dex` 塞回 APK → `zipalign` → `apksigner` 签名，产物 `out/nuaa-notice.apk`。

注意两点：

- **必须用 JDK 17**（脚本会自动指向自带的 `jdk17/`）。d8（R8 8.2）读 JDK 25 编译出的 class 会 NPE。
- dex 要**整批**生成；单独喂单个 class 会报 nest-mate 相关的错。

## 先在电脑上验证解析与分类

`Source` / `Crawl` / `Analyzer` / `Html` 都是纯 Java，不依赖 Android，可以直接在桌面上跑：

```powershell
$jdk = "path\to\jdk17"
& "$jdk\bin\javac.exe" -encoding UTF-8 -d out\st -sourcepath src selftest\SelfTest.java
& "$jdk\bin\java.exe" "-Dstdout.encoding=UTF-8" -cp out\st SelfTest 1 6
```

参数是「每栏页数」「补正文条数」。会真的抓一遍站点，打印栏目成功数、通知总数、
分类分布、以及每条的分类 / 摘要 / 要点 / 截止时间 / 附件数，方便调规则。

## 实现说明

- 纯 `android.app.Activity` + 手写 View，**不用 AndroidX**，所以 `aapt2 + javac + d8` 就能手工打出来；
- 抓取在后台线程（`Crawl` 内部用 5 线程并发补正文），进度通过 `Handler` 回主线程；
- 列表按日期倒序，分类 chip 带条数；卡片上的截止倒计时按本机日期算（今天 / 明天 / 还有 N 天 / 已截止）；
- 详情页附件和「在浏览器中打开原网页」交给系统浏览器；
- 缓存写 `getFilesDir()/notices-cache.json`，冷启动先渲染缓存再判断是否需要刷新（超过 30 分钟或为空才自动抓）。

## 想改成别的栏目

`Source.COLUMNS` 里就是四个栏目（`8230` 教学服务、`8231` 学生培养、`8232` 教学建设、`8233` 教学资源），
换 id 和名称即可；分页规则是把 `list.htm` 换成 `list2.htm`、`list3.htm`。
