# Android Linux 构建与 CI

## 本地 Linux

需要 JDK 25、Node.js 24 和 [Android SDK Command-line Tools](https://developer.android.com/studio#command-line-tools-only)。用 `JAVA_HOME` 或 `PATH` 指向 JDK，用 `ANDROID_HOME` 指向 SDK。脚本也接受 `ANDROID_SDK_ROOT`，默认路径是 `$HOME/Android/Sdk`。把 Command-line Tools 解压到 SDK 的 `cmdline-tools/latest`，确保其中的 `bin/sdkmanager` 可执行。

在仓库根目录运行：

```bash
bash scripts/android-linux.sh setup
bash scripts/android-linux.sh verify
bash scripts/android-linux.sh debug-apk
```

`setup` 在需要时安装 SDK Platform 37.0 和 Build Tools 36.0.0。新 SDK 尚未同意许可时，先用 `sdkmanager --licenses` 查看并接受许可。已审阅许可后，可在自动化安装中运行 `setup --accept-sdk-licenses`。

`verify` 会生成供导入兼容性测试使用的合成 JSON，再经 Gradle wrapper 运行 JVM 单元测试、编译 Android instrumentation 测试并运行 lint。Instrumentation 用例的执行需要模拟器或真机。`debug-apk` 输出 `app/build/outputs/apk/debug/app-debug.apk`。两个命令都接受 Gradle 参数，例如 `--offline`。

## Codex Cloud

在 Codex 的 **Work in → Cloud → Select environment → Create environment** 选择本仓库。先使环境具备上述工具，再在 **Install script** 设置以下命令。首次安装需要网络来获取 SDK、Gradle、依赖和 Robolectric 测试运行时。完成预热后，任务可以在同一环境运行离线验证。[Codex Cloud 环境文档](https://learn.chatgpt.com/docs/environments/cloud-environments)

```bash
bash scripts/android-linux.sh setup --accept-sdk-licenses
bash scripts/android-linux.sh verify
bash scripts/android-linux.sh debug-apk
```

确认已审阅 Android SDK 许可后再使用这段配置。环境准备完成后运行 `bash scripts/android-linux.sh verify --offline` 检查缓存，通过后保存并选择 **Publish** 供新任务使用。Codex Cloud 用于开发和验证。GitHub Actions 根据仓库事件独立执行工作流。

## GitHub Actions

- 目标为 `main` 的 Pull Request 和推送到 `main` 的提交都会运行 `verify`。
- 工作流进入默认分支后，在 **Actions → Android CI → Run workflow** 手动启动。运行器会重新下载产物，并用随包的 SHA-256 文件校验 APK。校验通过后，从该次运行的 **Artifacts** 下载 APK 和 SHA-256 文件，保留期为 7 天。
- 测试 APK 由运行器生成的 Android 调试密钥签名。用测试环境安装。正式签名、保留数据升级及发布另走 [发布流程](release.md)。
