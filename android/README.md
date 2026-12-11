# Android 外壳（纯 framework，无第三方依赖）

把 `nuaa-notice` 的网页端包成可安装的 APK。抓取、分类、摘要在 Node 服务端跑，App 只做全屏展示。

## 直接用现成 APK

仓库根目录的 `nuaa-notice.apk` 已经签好名（v2 签名，minSdk 24 / targetSdk 34，20 KB），
默认连 `http://10.20.18.160:8787`（打包时这台电脑的 WiFi 地址）。**换个网络也不用重打包**：
首次启动会弹框让你填地址，填完存进 SharedPreferences；连不上会再问一次，长按右上角刷新钮也能改。

```java
// 想改出厂默认值再打包，改这里
// app/src/main/java/cn/edu/nuaa/notice/ServerConfig.java
public static final String APP_URL = "http://10.20.18.160:8787";
```

安装：`adb install -r nuaa-notice.apk`，或把 APK 拷到手机点击安装（需允许「安装未知来源应用」）。
Android 7+ 上装 debug 签名的包需要允许「未知来源」；同一台设备换签名包时要先卸载旧版。

## 在 Android Studio 里打包

1. 先用手机浏览器确认 `http://<电脑内网IP>:8787` 能打开；
2. 改 `ServerConfig.APP_URL`；
3. Android Studio 打开 `android/` → Run；或命令行：

   ```bash
   cd android
   ./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
   ```

   首次命令行需要 Gradle Wrapper（Android Studio 会自动生成，或 `gradle wrapper --gradle-version 8.7`）。

## 不装 Android Studio / Gradle 也能打

只依赖 JDK + Android SDK（cmdline-tools、platforms;android-34、build-tools;34.0.0）：

```powershell
pwsh -File build-apk.ps1
```

脚本做的事：`aapt2 compile` → `aapt2 link`（生成 R.java）→ `javac` → `d8` → 把 `classes.dex` 塞回 APK →
`zipalign` → `apksigner` 签名，产物 `out/nuaa-notice.apk`。

## 实现说明

- 纯 `android.app.Activity` + `WebView`，**不用 AndroidX**，所以 `aapt2 + javac + d8` 就能手工打出来；
- `usesCleartextTraffic="true"`：局域网 http 明文可访问（服务端没证书）；
- 顶部 3dp 进度条 + 右上角半透明刷新钮；返回键优先走 WebView 历史；
- 站外链接（附件 PDF、教务处原文、邮箱）交给系统浏览器；回到前台自动调一次 `window.__nuaaRefresh()`。

## 想要彻底离线

1. `node tools/crawl.mjs --pages 8 --enrich 200` 抓全量数据；
2. 把 `public/` 和 `data/notices.json` 放进 `app/src/main/assets/web/`；
3. 用 `androidx.webkit:webkit` 的 `WebViewAssetLoader` 指向 `https://appassets.androidplatform.net/assets/web/`，
   前端 `api()` 增加一层「读打包 JSON」的兜底。

这样 APK 自带数据，但不再实时；建议电脑上定时跑抓取，App 只做增量拉取。
