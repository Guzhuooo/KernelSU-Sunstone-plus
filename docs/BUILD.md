# 构建与发布说明

本文面向维护者，说明如何从源码构建本项目的发行产物。普通用户直接下载 [Releases](https://github.com/Guzhuooo/KernelSU-Sunstone-plus/releases) 即可，不需要自行构建。

## GitHub Actions 流水线

主流水线：`.github/workflows/build-sunstone-ksu.yml`。

触发方式：

- `workflow_dispatch`（手动，可填参数）
- 推送 `v*` tag（会尝试按 tag 名发布 Release）

`workflow_dispatch` 输入（默认值见 workflow）：

| 输入 | 默认 | 说明 |
|---|---|---|
| `ksu_ref` | `bc3c423f` | tiann/KernelSU git ref |
| `ksu_release_tag` | `v3.3.2` | 官方 KernelSU release（取 `libksud.so`） |
| `android_min_sdk` | `33` | Manager 的 minSdk |
| `android_target_sdk` | `37` | Manager 的 targetSdk |
| `kernel_branch` | `sunstone-u-oss` | 小米内核源码分支 |
| `kernel_release` | `5.4.289-qgki-g3dd36cfe40b3` | 目标内核 vermagic |
| `release_version` | 空 | 版本 tag；留空时自动取 `<ksu版本>-<n+1>` |
| `publish_release` | `true` | 是否创建/更新 GitHub Release |

流水线产物（`dist/`）：

- `KernelSU_<ksu>_sunstone_<version>.apk`：打过补丁的 Manager
- `bootstrap_ksu_<version>.ko`
- `kernelsu_custom_<version>.ko`
- `SHA256SUMS.txt`

## 发布必需的 Secrets

正式发布的 APK 与内核模块必须使用**同一把签名密钥**：内核模块里嵌入的是 APK V2 证书的 size/SHA-256 哈希，用来做管理器认领。流水线需要以下 4 个 Repository Secrets：

| Secret | 说明 |
|---|---|
| `KEYSTORE_BASE64` | JKS keystore 的 Base64（单行） |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | key alias（默认 `ksu`） |
| `KEY_PASSWORD` | key 密码（可默认同 keystore 密码） |

可用仓库自带脚本生成：

```powershell
.\scripts\make-release-keystore.ps1 -Out F:\secure\ksu-release.jks
```

脚本会随机生成密码并打印，请妥善保存密钥与密码。**绝对不要把 keystore、密码或 `KEYSTORE_BASE64` 提交到仓库**，只应写入 GitHub Secrets。

用 GitHub CLI 设置 secret 的示例：

```powershell
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes('F:\secure\ksu-release.jks'))
$b64 | gh secret set KEYSTORE_BASE64 -R <owner>/<repo>
gh secret set KEYSTORE_PASSWORD -R <owner>/<repo>
gh secret set KEY_ALIAS -R <owner>/<repo>
gh secret set KEY_PASSWORD -R <owner>/<repo>
```

> 更换签名密钥意味着一套全新的 Manager 签名，旧版本无法覆盖安装；请重新构建整套 `kernelsu_custom.ko`（签名哈希是编进内核模块里的）。

## 没有 secrets 时

- `publish_release=true` 且没有 `KEYSTORE_BASE64`：流水线会直接报错退出。
- 把 `publish_release` 设为 `false`：流水线会生成一个 **ephemeral（临时）keystore** 做干跑构建，产物自洽（管理器与 `.ko` 签名匹配），但**每次构建的签名都不同**，不能当正式发布包（用户后续无法覆盖升级，也会和现有上游 `v3.3.2-70-pre` 不兼容）。

## Fork 仓库的注意事项

- GitHub 上 fork 出来的仓库，Actions 可能需要先到 Actions 页面手动启用。
- Fork 默认没有上游的 Secrets，必须自己配置（见上）。
- 发布 tag 时注意和上游 tag 名区分（本仓库目前的 `v3.3.2-70-pre` 是上游同签名构建的镜像，不是本 fork 重新构建）。

## 本地构建要点

仓库里还有一组构建 / 验证脚本：

- `scripts/build_kernelsu.sh`：需要小米内核源码（`KERNEL_DIR`）与 KernelSU 源码（`KSU_DIR`），用 `kernel-env/Module.symvers`、`kernel-env/kallsyms.txt`、`kernel-module/ksu-5.4.289-qgki.patch` 打补丁后编出 `kernelsu.ko`。
- `scripts/build_bootstrap.sh` / `build_patcher3.sh`：bootstrap 等内核模块。
- `scripts/build_apk.ps1`：Manager APK 的打包脚本。
- 其余 `verify_*.ps1` / `probe_root.sh` / `collect-diag.sh` 为真机验证与诊断脚本。

**这些脚本的默认路径 / 参数大多是上游作者机器上的，直接跑可能需要按你的环境调整。** 对普通发布来说，优先用 GitHub Actions 流水线更省事。

## 版本与发布检查清单

- [ ] `versionName` / 产物文件名一致
- [ ] 三个 `.ko` 与 APK 来自同一次构建、同一个签名
- [ ] `SHA256SUMS.txt` 与产物匹配
- [ ] Release 说明写明适配机型 / 内核版本 / 风险提示
- [ ] 不上传 debug APK 到普通用户下载入口（debug 包带 `run-as` / root channel，仅供调试）
- [ ] 注明上游来源与许可证
