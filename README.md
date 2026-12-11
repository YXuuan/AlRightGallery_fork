<div align="center">

<img src="app/src/main/res/drawable/ic_launcher.png" width="120" alt="App icon"/>  
<img src="app/src/gplay/res/drawable/ic_launcher.png" width="120" alt="App icon"/>

# Right Gallery/Alright Gallery
<a href='https://play.google.com/store/apps/details?id=com.goodwy.gallery'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png' height=80/></a>  <a href='https://play.google.com/store/apps/details?id=dev.goodwy.gallery'><img alt='Get it on Google Play' src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png' height=80/></a>
</div>

Your private moments are protected. Discover Right Gallery/Alright Gallery, where your privacy is our priority. <br><br>

## 本 Fork 的改动：完整支持 Android/data 目录

上游 Gallery 在 Android 11+ 无法把 `Android/data/`（含其他 app 的私有目录，如迅雷下载目录）加入"包含的文件夹"并正常浏览。本 fork 用 SAF（Storage Access Framework）文档树授权打通了整条链路：

- **添加文件夹**：设置 → 管理包含的文件夹 → 添加文件夹，通过系统文档树选择器直接授权 `Android/data/` 下的任意子目录，授权被持久保存。
- **扫描与展示**：对授权的目录正常递归扫描，显示缩略图（图片/视频封面）。
- **浏览与播放**：点击可打开图片详情、播放视频。
- **文件操作**：删除单个文件、删除整个相册、重命名、查看属性，均走 SAF `DocumentsContract` 实现。

核心实现见 `app/src/main/kotlin/com/goodwy/gallery/helpers/AndroidDataSafHelper.kt`：读取系统 `persistedUriPermissions`，用**最长路径前缀匹配**定位每个路径实际授权的树根（不依赖上游 commons "tree 根 = Android/data 根"的错误假设）；所有子文档 Uri 用 `DocumentsContract.buildDocumentUriUsingTree` 构造以继承授权，避免 `Permission Denial` / `No root for ...`。

### 构建产物

GitHub Actions（`.github/workflows/android-build.yml`）一次构建两个可安装的 APK：

| APK | 包名 | 说明 |
|---|---|---|
| `gallery-*-gplay-debugOriginal.apk` | `com.goodwy.gallery` | 原版包名 |
| `gallery-*-gplay-debug.apk` | `com.goodwy.gallery.debug` | 调试包名，可与原版共存 |

> 两者均为 debug 签名（仓库未配置正式 release keystore）。

下载最新构建：[GitHub Releases](https://github.com/YXuuan/Gallery_forked/releases)

### 构建与发布

- **本地构建**：需要 Android SDK（platform android-36、build-tools 36.0.0）与 Gradle 9.3.1：`gradle assembleGplayDebug assembleGplayDebugOriginal`。
- **CI 构建**：推送到 `android-data-saf-actions-build` 分支自动构建并上传 artifacts。
- **发布 Release**：推送 `v*` 标签（如 `git tag v1.2 && git push origin v1.2`），CI 会自动构建并把两个 APK 发布为该标签的 GitHub Release。

### 已知限制

- `Android/data/` 依赖系统文档树授权，授权失效或目标 app 数据被清除后需重新添加文件夹。
- SAF 受限目录无法复制进应用私有回收站，删除操作在这些目录下为**永久删除**。
- 未配置正式签名密钥，Release 中 APK 为 debug 签名；如需正式签名请自行配置 `keystore.properties` 或 `SIGNING_*` 环境变量。

## ☕ Support the Project

If you find **Right Gallery/Alright Gallery** useful and would like to support its development, consider
buying me a coffee! Your support helps me maintain and improve this project.

[![Buy Me A Coffee](https://img.shields.io/badge/Buy%20Me%20A%20Coffee-FFDD00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://www.buymeacoffee.com/goodwy)

*Every contribution, no matter how small, helps keep this project alive and growing! ❤️*<br><br><br>


*Based on [Simple Gallery](https://github.com/SimpleMobileTools/Simple-Gallery), [Fossify Gallery](https://github.com/FossifyOrg/Gallery).*
