# 外置收藏夹 · Pocket Favorites

**简体中文** | [English](README.en.md)

**把稍后想看的视频、读到一半的文章、经常要发的回复，放进同一个能搜索的 Android 收藏夹。** 无需注册，收藏保存在手机上。点一下打开链接，或复制常用文字。

[下载最新正式版 APK](https://github.com/LuuSir/Pocket-Favorites/releases/latest) · [1.0.4 使用说明](releases/v1.0.4.md) · [B 站视频教程](https://www.bilibili.com/video/BV1dQYs6JEbT/)

> Android 8.0 及以上。从 1.0.2 或更早版本升级，请先按[换签迁移步骤](workflows/release.md#从-102-或更早版本迁移)备份。媒体原件和自定义剪贴板规则需要单独保存。

## 从 B 站或浏览器直接收藏

系统分享和抖音识别需要 1.0.4 或更新版本。下载前可在发布页核对版本。

1. 在视频或网页上点 **分享 → 更多**，从 Android 系统分享面板选 **外置收藏夹**。选中文字后也可以分享。
2. 检查自动填好的标题。默认保存到首页，点文件夹一栏可以改到「稍后观看」等目录。
3. 点 **保存**，回到原来的应用。取消不会写入收藏。

<img src="design/share-zh.png" width="340" alt="分享确认页，显示视频标题、b23.tv 短链接、稍后观看文件夹和保存按钮">

- **B 站视频**保留分享原文。点收藏时优先尝试用哔哩哔哩打开视频或 `b23.tv` 短链，客户端无法接收时用网页。可在编辑页改为「应用内打开网页」。保存的是链接，播放仍需网络。
- **单个网页链接**用应用内浏览器打开。**纯文字或多个链接**默认复制原文。接收分享无需读取剪贴板或开启悬浮按钮。
- 如果来源应用没有调出系统分享面板，可以复制链接后在首页手动新建。若收到请求后处理失败，在错误提示处或 **菜单 → 导出分享日志** 保存文本文件。日志只含最近 20 次失败的时间、错误代码和版本信息，保存在本机，由你选择是否导出。

含「优先用哔哩哔哩打开」动作的 JSON 备份需使用支持该动作的版本导入。

## 抖音只有「复制链接」时怎么收藏

在抖音点 **分享 → 复制链接**，然后点悬浮按钮，或直接回到外置收藏夹首页。编辑页会从口令中提取标题和单个视频链接，自动选择「应用内打开网页」。确认后点保存，不用手动删掉前后文。保存的是网址，不会下载视频。

在 **菜单 → 剪贴板规则 → 识别抖音分享链接** 可以关掉自动识别。自定义的复制并打开应用规则仍保留全文。含多个网址的文案不会自动选择其中一个。

## 悬浮轮盘（1.0.5 试用）

在「菜单 → 悬浮按钮」中开启「长按打开轮盘」。轻点收集、直接拖动移位。长按后沿弧滑选，外推文件夹进入，收至绿圈返回。松手执行，回到球心松手取消。

每页最多 4 项。沿蓝色弧带顺时针滑到下一页，逆时针回上一页，首尾循环。往外滑到扇区继续选，在「列表」上松手可搜索本目录。两行仍显示不全的名称会先在列表中定位，核对后点选。详见[试用说明](releases/v1.0.5.md)。

## 快速上手

- 首页「＋ 新建」添加条目或文件夹；「更多」中置顶和批量整理，长按列表行拖拽排序。
- 「菜单 → 界面语言」选择「跟随系统 / 简体中文 / English」。默认跟随系统；其他系统语言使用 English。语言切换保留已有内容与规则原文。
- 点击左上角应用名称切换可缩放图视角；点击文件夹进入，点击条目执行动作；支持平移和展开全部后代。
- 「菜单 → 悬浮按钮」开启悬浮收集：单击直接读取并按规则预填，下拉通知栏添加「外置收藏夹悬浮窗」快捷开关，点亮开启、再点关闭；按钮大小可调。
- 剪贴板规则支持前缀、通配符和候选包名；只预填，确认保存后才写入首页。
- 导入 JSON v1 / v2，统一导出 v2。同名根目录再次导入会追加独立副本。

## 构建与维护

Android Studio 打开项目根目录，使用自带 JBR 与 Android SDK 37；已缓存依赖时执行：

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug --offline --console=plain
```

Debug APK 输出到 `app/build/outputs/apk/debug/app-debug.apk`。Linux、Codex Cloud 和 GitHub Actions 的构建与测试见 [Android CI 指南](workflows/android-ci.md)。签名 Release、真机数据核对和发布步骤见 [发布流程](workflows/release.md)。

从 [reports/README.md](reports/README.md) 查看完整功能速查和文档索引：

- [架构与修改入口](files.md)
- [English 技术术语表](glossary.md)
- [构建、测试与安装命令](reports/commands.md)
- [发布与保留数据升级](workflows/release.md)
- [当前验证报告](reports/resourcetree.md)
- [待验证事项](unsure.md)
- [B 站收藏夹导出工具](tools/bilibili-export/README.md)

后续重点是媒体收藏体验和真机兼容性。Android 包名继续使用 `com.example.resouretree`，Room schema 保持 v3，JSON schema 保持 v2。

## License

本项目采用 [MIT License](LICENSE)。F-Droid 应用介绍位于 [fastlane/metadata/android](fastlane/metadata/android/)。

已提交 [F-Droid MR !57711](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/57711)，1.0.3 的统一正式签名已通过 F-Droid CI，提交仍在审核；目前尚未上架。验证结果见 [报告](reports/resourcetree.md)，维护步骤见 [流程](workflows/fdroid.md)。
