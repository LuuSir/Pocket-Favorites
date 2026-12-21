# 发布与保留数据升级

在项目根目录执行。依赖本机 JDK、Android SDK、Python、Git、可用的 GitHub 凭据，以及当前正式发布密钥。

## 从 1.0.2 或更早版本迁移

1. 在旧版打开首页菜单 → 导出 JSON，将文件保存到系统「下载」或电脑。确认文件已保存并可打开。
2. 保存自定义剪贴板规则和设置。JSON 保存收藏树，媒体条目只记录路径。若收藏含图片、视频或文件，先在旧版逐个分享或保存可读的原件到应用外，并确认能打开，迁移后重新关联。
3. Uninstall 旧应用，从 [GitHub Release](https://github.com/LuuSir/Pocket-Favorites/releases/tag/v1.0.3) 安装 1.0.3，打开首页菜单 → 导入 JSON。核对收藏目录、条目、置顶和排序，重新配置规则与授权。

On 1.0.2 and earlier, use Home → menu → Export JSON and verify that the file was saved outside the app. Save custom rules, settings and copies of attached media before uninstalling. Install 1.0.3 and use Home → menu → Import JSON, then verify your favorites and reattach media. JSON contains media references only.

## GitHub Actions 签名与发布

签名必须使用 1.0.3 的原密钥，证书 SHA-256 为 `847d2199dde6749649706f81e28b3e1cb1ad29308bd670a99c49cc7571236f35`。正式版和 Debug APK 签名不同。请勿卸载已有正式版来测试。

### 首次配置

在原 Windows 维护机用原账号登录。按 Win + R，打开 `%USERPROFILE%\.android\pocket-favorites-release\`。保留原密钥库及密码备份。不要向聊天、工单或 Git 提交私钥、密码或 Base64。

在可信的仓库副本中检出最新 main，核对 [配置脚本](../scripts/configure_release_signing.py) 和 [发布工作流](../.github/workflows/android-release.yml)。安装 Python 3.9+、JDK 或 Android Studio、GitHub CLI。在仓库根目录的 PowerShell 执行下列命令。已登录时可以略过登录步骤。

```powershell
gh auth login --hostname github.com
py -3 scripts/configure_release_signing.py
```

脚本会尝试查找目录中唯一的密钥库，也可以用 `--store "完整文件路径" --alias "实际别名"` 指定。可先加 `--check-only` 在本地核对证书。原有四个 `RESOURCETREE_SIGNING_*` 环境变量可继续用。未配置时交互输入别名和密码。DPAPI 文件须由原用户在本机解密，不能直接用作密码。若忘记别名，可用 JDK 的 `keytool -list -keystore "完整文件路径"` 查看。

核对证书和目标仓库后，输入 `release`。脚本会在缺少时创建仅允许 main 分支部署的 `release` 环境，再通过 GitHub CLI 的标准输入加密写入四个 Secrets。已存在的环境保护策略不会被覆盖。设置前应限制能合并到 main 的账号，并可在 GitHub 中为 release 添加必需审阅人。

也可以手动打开 [Settings → Environments](https://github.com/LuuSir/Pocket-Favorites/settings/environments)，创建 `release`。在 **Deployment branches and tags** 选择 **Selected branches and tags**，只添加分支 `main`。在 **Environment secrets** 里配置以下四项。

| Secret | 值 |
| --- | --- |
| `RESOURCETREE_SIGNING_STORE_BASE64` | 原始密钥库文件的单行 Base64，保留原密钥库密码保护 |
| `RESOURCETREE_SIGNING_STORE_PASSWORD` | 密钥库密码 |
| `RESOURCETREE_SIGNING_ALIAS` | 私钥别名 |
| `RESOURCETREE_SIGNING_KEY_PASSWORD` | 私钥密码，与库密码相同时仍须填写 |

GitHub Environment 与 Codex Cloud 的密钥互不共享。Base64 仅用于编码。禁止提交编码结果或把密码写入命令参数。

### 运行

打开 [Actions → Android Release](https://github.com/LuuSir/Pocket-Favorites/actions/workflows/android-release.yml)，点 **Run workflow**，选择 `main`，标签对应版本，例如 `v1.0.4`，并准备同名的 `releases/v1.0.4.md`。

- `build-only` 执行 Android 验证、干净 Release 构建和 Lint，产出未签名包，无需密钥。
- `sign-only` 再用独立运行器签名并验证，产出正式签名的 APK 和 SHA-256，不创建标签和公开版本。公开仓库的普通 Actions 附件可能被其他登录用户下载。
- `private-test` 仅上传加密的签名试用包，不创建标签或发布。分支、日志、摘要和构建阶段的未签名产物仍按仓库可见性公开。
- `publish` 再次核验签名和摘要，确认远端 main 仍是本次提交，创建缺少的标签，上传 APK 和 SHA-256，核对 GitHub 返回的两个附件摘要，再公开 Release。不会覆盖已有的正式版。

只有签名步骤能读取四个 Secrets，Gradle 与发布任务不接触私钥。发布任务单独授予 `contents: write`。留意保护规则可能要求人工批准部署或创建标签。

### 单独交付试用包

在接收端的私有临时目录中使用 OpenSSL 3，生成独立的临时接收证书。仅把最后一行命令输出的公用证书填入 `trial_recipient`。私钥 `recipient.key` 留在接收端。它与 Android 签名密钥相互独立。

```bash
umask 077
openssl req -x509 -newkey rsa:3072 -noenc -days 3 -subj /CN=Trial -keyout recipient.key -out recipient.pem
openssl x509 -in recipient.pem -outform DER | openssl base64 -A
```

选择 `private-test`，下载本次运行的 `encrypted-trial-<commit>` 附件并解压得到 `trial.cms`。核对附件摘要后，在同一私有目录解密。只在命令成功后使用输出，并用发布脚本复查版本及签名。

```bash
openssl cms -decrypt -binary -inform DER -in trial.cms -recip recipient.pem -inkey recipient.key -out trial.zip &&
  unzip trial.zip && sha256sum --check PocketFavorites-*.apk.sha256
```

## 本机发布检查

1. 按 [命令速查](../reports/commands.md) 构建 Debug、运行本地测试并编译 AndroidTest；连接设备时执行真机回归。编译测试包与实际运行必须分别记录。
2. 有真实数据的手机，更新前先运行只读快照：

   ```powershell
   & 'D:\Android\SDK\platform-tools\adb.exe' shell am instrument -w -r -e class com.example.resouretree.InstalledDataPreservationInstrumentedTest -e preservationMode snapshot com.example.resouretree.test/androidx.test.runner.AndroidJUnitRunner
   ```

   保存结果中的 `snapshotNodes`、`snapshotTree`、`snapshotRules`、`snapshotSchema` 到本地忽略目录 `results/resourcetree/<YYYYMMDD>-<description>-<operator>/`；operator 默认为实际操作者缩写，用户使用 `lsf`。需要已安装同签名测试包；快照不读取资源正文到日志。
3. 配置本机环境变量 `RESOURCETREE_SIGNING_STORE`、`RESOURCETREE_SIGNING_STORE_PASSWORD`、`RESOURCETREE_SIGNING_ALIAS`、`RESOURCETREE_SIGNING_KEY_PASSWORD`，然后运行 `:app:clean :app:assembleRelease :app:lintRelease --no-build-cache -Pkotlin.incremental=false -Pksp.incremental=false`。必须从干净的编译输出生成正式 APK；旧增量缓存可能改变 Compose stability 代码，导致 APK 无法复现。1.0.3 起使用 `Pocket Favorites Release` 证书。核对签名指纹与 [publish_release.py](../scripts/publish_release.py) 及 fdroiddata 的 AllowedAPKSigningKeys 一致。维护机密钥位于 `%USERPROFILE%/.android/pocket-favorites-release/`。同目录的 DPAPI 密码文件仅当前 Windows 用户可解密。换电脑前，用 keytool 的 importkeystore 将同一私钥导出到由用户掌握密码的加密 PKCS12，再做离线备份和指纹校验。
4. 将已签名 APK 复制到 `build/releases/PocketFavorites-v<版本>.apk`，执行 `publish_release.py --check-only`。必须通过 ZIP、签名、版本和非调试校验。
5. 已使用当前正式签名的安装用 `adb install -r` 覆盖更新。1.0.2 及更早的安装按上面的换签迁移步骤处理。再次运行步骤 2 的检查，将模式改为 `compare`，并使用 `-e snapshotNodes <原值>` 等方式传入全部四个原始字段。只在 `OK (1 test)` 且无失败时认定数据一致；不完整参数会失败。
6. 核对 `git status --short`，仅提交相关源码、测试与文档；Word 稿件、数据库快照、截图和日志留在忽略目录。提交后推送 main，创建同一提交上的版本标签并推送标签。
7. 执行发布，以 v1.0 为例，将发布说明写入本地 results 目录后运行：

   ```powershell
   python scripts/publish_release.py --tag v1.0 --apk build/releases/PocketFavorites-v1.0.apk --build-tools D:/Android/SDK/build-tools/36.0.0 --notes results/resourcetree/20261116-release-1.0-codex/release-notes.md --direct-git
   ```

   工具确认远端 main 和标签指向当前提交，使用 Git credential helper 的凭据上传 APK 与校验文件，核对服务端摘要后发布。它拒绝修改已发布的同名 Release；先检查结果再决定新版本，不反复覆盖附件。

## 常见问题

| 现象 | 检查方法 |
| --- | --- |
| `PackageInfo is null` | 核对下载文件 SHA256、ZIP 与签名，重新下载完整 APK；历史问题曾由损坏下载导致 |
| 签名不一致不能覆盖 | 核对当前发布证书。首次从历史签名迁移时，先验证备份并按换签迁移步骤操作 |
| Gradle 等待依赖 | 已缓存环境使用 `--offline`；新电脑检查网络和代理后在线下载 |
| MIUI 测试无界面 | 解锁手机，检查后台启动限制；临时变更系统设置应记录原值并在结束后恢复 |
| 久置后快捷开关无法开启 | v0.9 使用独立前台启动窗口避开 MIUI 后台服务拦截；确认已更新、悬浮窗权限已授权，再查看启动失败提示；不要通过清空数据排查 |
| 悬浮单击无反应 | 检查悬浮窗及后台弹出界面权限；无匹配剪贴板规则时不会打开编辑表单 |
| compare 失败 | 暂停发布结论，先核对是否使用正确的升级前快照及是否有用户主动修改；不能以清空数据库修复 |

最后更新 [使用总览](../reports/README.md) 与 [验证报告](../reports/resourcetree.md)，区分实际通过、跳过和未执行项目。
