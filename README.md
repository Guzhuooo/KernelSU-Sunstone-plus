# KernelSU-Sunstone-plus

适配 **Redmi Note 12 / Note 12R Pro（sunstone）** 的临时 KernelSU root 方案：无需解锁 Bootloader，利用内核漏洞加载 KernelSU LKM，重启后自动（或手动）重新越狱。

> 本仓库是 [lxtapoty/KernelSU-Sunstone](https://github.com/lxtapoty/KernelSU-Sunstone) 的 fork，核心代码与上游 `main` 一致（当前为 `aff311ec`），本 fork 只补充了中文文档和发布页。
> **不是官方 KernelSU，也与官方 KernelSU / 小米 / Redmi 没有隶属关系。**

---

## ⚠️ 先读：风险提示

- 这是 **临时 Root / 安全研究** 工具：利用内核漏洞（DirtyFrag，CVE-2026-43284）提权，不是永久 Root。
- **重启后 Root 会消失**，需要等自动越狱或手动在 Manager 里重新激活。
- **绝对不要刷写 boot / init_boot / vendor_boot 分区**：Bootloader 锁定状态下刷写会破坏 AVB，可能导致无法开机。
- 只在**你自己的设备**上使用，不要用于非授权设备。
- 提权过程中会短暂放开 SELinux 检查、加载临时内核模块；系统稳定性、安全性都不保证。**不建议在存有银行、支付、政务等重要应用的日常主力机上使用**，风险自负。
- 系统 OTA 更新内核后，现成 `.ko` 可能失效，需要等适配新内核的版本。
- 不同管理器（KernelSU / KernelSU-Next / 其他）的签名、ksud、内核模块互不通用；**不要随便换装别的管理器**。

## 已验证环境

| 项目 | 值 |
|---|---|
| 设备 | Redmi Note 12 5G / Redmi Note 12R Pro（`sunstone`，22101317C） |
| 系统 | HyperOS 2.0.6.0.UMQCNXM（Android 14） |
| 内核 | `5.4.289-qgki-g3dd36cfe40b3` |
| 安全补丁 | 2025-08-01 |
| Manager | v3.3.2-70-pre（`32769-7`），KernelSU 基线 3.3.2 |
| 实测 | 首次激活成功；重启 + 解锁后自动越狱成功 |

> 只在上表这一套固件/内核上验证过。其他版本请先确认内核版本是否一致，不要盲试。

## 下载

- **本仓库 Releases**：<https://github.com/Guzhuooo/KernelSU-Sunstone-plus/releases>
- 上游 Releases（源头）：<https://github.com/lxtapoty/KernelSU-Sunstone/releases>

本仓库当前发布的 `v3.3.2-70-pre` 是**上游同签名构建的镜像**：文件来自 lxtapoty 的 release，未改动、未重新签名。上游有新版本时，建议直接去上游 release 下载。

一个完整版本包含：

| 文件 | 说明 |
|---|---|
| `KernelSU_…_sunstone_….apk` | 打过补丁的 Manager（内含 `ksu_boot.sh`、`kernelsu.ko`、`libdfroot.so`）——**普通用户只需要这个** |
| `bootstrap_ksu_….ko` | 交接模块：限时放宽 SELinux，`rmmod` 或超时后自动恢复（手动/调试用） |
| `kernelsu_custom_….ko` | 定制签名版 KernelSU 内核模块（手动/调试用） |
| `SHA256SUMS.txt` | 校验和 |

> 三个文件的版本号必须一致，不要混用。APK 已自带提权和内核模块，**普通用户不用手动推送 `.ko`**。

校验（PowerShell）：

```powershell
Get-FileHash .\KernelSU_*.apk, .\*.ko -Algorithm SHA256
# 对比 SHA256SUMS.txt 或上游 Release 页面
```

Linux / macOS：`sha256sum -c SHA256SUMS.txt`

## 安装步骤

0. **先备份**重要数据，确认自己了解风险。
1. 手机开启开发者选项 → **USB 调试**；如果通过 `adb install` 安装时报 `INSTALL_FAILED_USER_RESTRICTED`，还需要打开 **USB 安装**（小米/HyperOS 的安全限制）。也可以把 APK 传到手机上用文件管理器安装。
2. **处理旧 Manager**：本包 `me.weishu.kernelsu` 与官方 KernelSU 的签名不同。
   - 如果手机里装了官方/其它签名的 KernelSU Manager，直接覆盖会报 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`；
   - 需要先卸载旧 Manager。卸载会清掉旧 Manager 的应用数据（已授权列表、设置等），请自行确认。
3. 安装 APK：
   ```powershell
   adb install -r .\KernelSU_3.3.2_sunstone_v3.3.2-70-pre.apk
   ```
4. 打开 **KernelSU**，首页先显示“不支持”是正常的（内核模块还没加载）。往下找到 **“Sunstone 防砖引导 & 保活”** 卡片，点 **“重置熔断并激活 KSU”**。
5. 等待几秒，状态变成 **“工作中 [越狱模式]”**、卡片显示 **“KernelSU 在线”** 即成功。
6. 依次完成保活设置（建议全部开启，否则重启后可能不会自动越狱）：
   - 点 **“开启常驻通知保活权限”** 并允许通知；
   - 点 **“申请电池白名单（忽略优化）”** 并允许；
   - 点 **“一键开启澎湃自启动”**，在系统“自启动管理”页里把 **KernelSU** 的开关打开（返回后卡片应显示 `澎湃自启动 ✓`）。

## 重启后 / 常见问题

**重启后 Root 没了吗？**
Root 是临时的，内核模块只存在内存里，不写分区。重启后 KernelSU Manager 还在，但需要重新越狱。

**重启后怎么恢复？**
保持上面三个权限开启（通知、电池白名单、HyperOS 自启动），**解锁屏幕后**等几秒，看门狗会自动重新越狱。实测：解锁后 `/proc/modules` 重新出现 `kernelsu`，`bootstrap` 已卸载，Manager 显示“工作中 [越狱模式]”。

**自动越狱失败怎么办？**
打开 KernelSU → 首页 Sunstone 卡片 → 点 **“重置熔断并激活 KSU”**（会清零熔断计数并立即重试）；再不行就重启一次。

**首页显示“不支持”**
说明当前还没加载内核模块。按上面的步骤手动点“重置熔断并激活 KSU”。

**提示“熔断已触发 / 熔断计数 0/2”**
连续失败后会自动暂停，避免反复尝试导致问题。点“重置熔断并激活 KSU”或重启后重试。可点“查看日志（打包下载）”导出日志排查。

**为什么需要解锁屏幕？**
`/data/user/0` 是 FBE 加密的，开机后在首次解锁前不可用，所以要等用户解锁后才继续自动越狱。

**为什么会自动越狱？**
看门狗在系统启动/解锁后检查 KernelSU 是否在线，不在线就重新跑一遍漏洞链。它依赖通知前台服务、电池白名单和自启动权限，所以这三个权限不要关。

**能装别的管理器吗？**
不能直接换。当前内核模块内嵌了当前 Manager 的签名证书哈希，`ksud late-load` 也用的是当前包名 `me.weishu.kernelsu`；换 KernelSU-Next 等需要重新适配签名、模块和 ksud。

**能持久吗？**
重启即失效是设计上的安全退路。不要试图刷 boot 分区或“永久化”。

## 工作原理（简版）

```
用户态：打过补丁的 KernelSU Manager APK
  ├─ KernelSU UI / 超级用户 / 模块
  ├─ com.ghost.df 看门狗：DfService、BootReceiver、BootScheduler、保活
  ├─ libdfroot.so：DirtyFrag 漏洞（CVE-2026-43284）
  └─ assets：ksu_boot.sh、kernelsu.ko、libksud.so
                  │
                  ▼
内核态：Linux 5.4.289-qgki
  ├─ bootstrap_ksu.ko：临时把 SELinux avc_has_perm 改成 return 0（限时窗口）
  └─ kernelsu_custom.ko：KernelSU LKM（supercall / sucompat / 管理器授权）
                  │
                  ▼
用户态：/data/adb/ksud、/data/adb/ksu/*、/data/adb/modules
```

1. **DirtyFrag**：利用 IPsec AES-CBC ESP 解密写入 `splice()` 文件的 page cache，改写 `libc++` 的代码页，让 init 进程执行 shellcode → `insmod`。
2. **bootstrap_ksu.ko**：临时放开 SELinux 权限检查，给交接脚本一个限时（30 分钟）窗口。
3. **ksu_boot.sh**：uid 0 交接脚本，`ksud insmod kernelsu.ko` → 切 `u:r:ksu:s0` → `ksud late-load` → 恢复 SELinux（`rmmod bootstrap`）。
4. **KernelSU LKM**：提供 supercall、sucompat，管理器被内核按签名认领后即可正常授权、加载模块。
5. **看门狗**：开机解锁后检测在线状态，掉线就重跑上面整条链。

更详细的分层 / 文件 / 时序说明见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

## 仓库结构

| 目录 | 内容 |
|---|---|
| `manager/` | 打过补丁的 KernelSU Manager（含 `com.ghost.df` 看门狗、`ksu_boot.sh` 等） |
| `exploit/` | DirtyFrag 提权代码（独立 GPL-2.x 许可） |
| `kernel-module/` | bootstrap_ksu、kernelsu_custom 及 5.4.289-qgki 补丁 |
| `kernel-env/` | 目标内核的 config、Module.symvers、kallsyms 等构建素材 |
| `scripts/` | 构建与验证脚本（打包、keystore、日志、probe 等） |
| `.github/workflows/` | GitHub Actions 构建与发布流水线 |

## 构建（维护者向）

发布流水线：`.github/workflows/build-sunstone-ksu.yml`，`workflow_dispatch` 或推送 `v*` tag 触发。

- `workflow_dispatch` 输入：`ksu_ref`、`ksu_release_tag`、`kernel_branch`、`kernel_release`、`release_version`、`publish_release` 等（默认值见 workflow）。
- 正式发布需要 4 个 GitHub Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`（keystore 可用 `scripts/make-release-keystore.ps1` 生成）。
- 私有 keystore 会同时决定 APK 的 V2 签名和 `kernelsu.ko` 内嵌的允许哈希，两者必须来自同一把密钥，不能分开换。
- 如果没配 secrets 又不想发布，可以把 `publish_release` 设为 `false`：CI 会生成临时 keystore 做干跑，但那个签名每次构建都不同，产物**不能当正式发布包**。
- 细节与注意事项见 [docs/BUILD.md](docs/BUILD.md)。

## 致谢与许可

- [lxtapoty/KernelSU-Sunstone](https://github.com/lxtapoty/KernelSU-Sunstone)：本 fork 的源头，sunstone 适配、Manager/看门狗/交接脚本的主要实现。
- [DirtyFrag](https://github.com/mitschud/DirtyFrag)（以及上游 [DFRoot](https://github.com/diabl0w/DFRoot)）：CVE-2026-43284 提权链。
- [tiann/KernelSU](https://github.com/tiann/KernelSU)：KernelSU 内核与用户态。
- Xiaomi_Kernel_OpenSource：内核源码。

许可：本仓库根目录为 **GPL-3.0**（见 [LICENSE](LICENSE)）；`exploit/` 目录保留其原有的 GPL-2.x 许可（见 [exploit/LICENSE](exploit/LICENSE)）。转载、二次分发请保留许可证、版权声明和上游链接，并附上对应源码。

---

*本项目仅供学习、研究与个人设备使用。使用本工具造成的数据丢失、变砖、账号/安全风险或法律问题，由使用者自行承担。*
