# 架构说明

本文说明 KernelSU-Sunstone 这套 **临时 Root（越狱模式）** 的分层与执行流程。所有核心实现来自上游 [lxtapoty/KernelSU-Sunstone](https://github.com/lxtapoty/KernelSU-Sunstone)。

## 一句话

**DirtyFrag 内核漏洞临时提权 → bootstrap 内核模块开一个临时 SELinux 窗口 → 交接脚本加载 KernelSU LKM → ksud 完成 KernelSU 用户态安装 → 用户态看门狗负责每次开机自动重来。**

## 分层

```
┌────────────────── 用户态 · 打过补丁的 KernelSU Manager APK ──────────────────┐
│  me.weishu.kernelsu                                                          │
│   ├─ KernelSU 管理器 UI（超级用户、模块、设置…）                            │
│   ├─ assets: kernelsu.ko、ksu_boot.sh、libksud.so                            │
│   ├─ libdfroot.so：DirtyFrag 提权（内嵌 bootstrap_ksu.ko）                   │
│   └─ com.ghost.df 看门狗 / 保活                                            │
│        DfService（前台服务）· BootReceiver · BootScheduler · DfJobService   │
│        KeepAliveHelper：通知权限 / 电池白名单 / HyperOS 自启动 AppOp 10008  │
└───────────────┬──────────────────────────────┬──────────────────────────────┘
                │ ① 调 libdfroot.so            │ ④ su -c / ksud
                ▼                              ▼
      /data/user/0/me.weishu.kernelsu/files/   /data/adb/ksud
        kernelsu.ko · ksu_boot.sh               /data/adb/ksu/bin · ksu/lib
        .exploit.log · .ksu_stages ...          /data/adb/modules
                │
                ▼
┌──────────────── 内核态 · Linux 5.4.289-qgki ────────────────────────────────┐
│  ③ kernelsu_custom.ko   KernelSU LKM：supercall、sucompat、管理器授权…     │
│  ② bootstrap_ksu.ko     临时把 SELinux avc_has_perm 改成 return 0（限时）   │
│  ① DirtyFrag 漏洞原语   page cache 改写 libc++ → shellcode → insmod         │
└─────────────────────────────────────────────────────────────────────────────┘
```

## 各层职责

| 层 | 组件 | 作用 |
|---|---|---|
| 漏洞原语 | `libdfroot.so`（DirtyFrag，CVE-2026-43284） | IPsec AES-CBC ESP 解密数据直接写进 `splice()` 文件的 page cache，绕过文件写权限与 Copy-on-Write 改写 `libc++` 代码页；特权进程（init）执行到被改函数时运行 shellcode，经 `crash_dump64` / `vendor_file` 链路以 `vendor_modprobe` 域执行 `insmod` |
| Bootstrap | `bootstrap_ksu.ko` | 用 kprobe/kallsyms 找到并临时 patch `avc_has_perm` / `avc_has_perm_noaudit` 返回 0；**限时 30 分钟**，`rmmod` 或超时立即写回原指令 |
| 交接 | `ksu_boot.sh` | uid 0 的总调度：熔断计数、等待 FBE 解锁、单实例锁 + 心跳、防砖检查、`ksud insmod kernelsu.ko`、切 `u:r:ksu:s0` 执行 `ksud late-load`、写阶段结果、`rmmod bootstrap` 关 SELinux 窗口 |
| KernelSU 内核 | `kernelsu_custom.ko` | 基于 KernelSU 3.3.2、针对 `5.4.289-qgki-g3dd36cfe40b3` 编译的 LKM：supercall、SU 授权、sucompat（虚拟 `/system/bin/su`）、管理器认领（按 APK V2 签名哈希 crown） |
| KernelSU 用户态 | `/data/adb/ksud` | 管理命令、模块挂载、`late-load` 管线（元模块 overlay、post-mount、service、boot-completed 阶段脚本）、模块安装 |
| 保活 / 自愈 | `DfService` 等 | 看门狗：检查 KernelSU 是否在线，掉线就重新调 `libdfroot.so` 跑完整条链；通知权限、电池白名单、HyperOS 自启动保证每次开机都能跑起来 |

## 一次“越狱”的时序

```
开机 → 解锁（FBE 后 APP_FILES 可用）→ BOOT_COMPLETED / USER_PRESENT
 → BootReceiver → DfService 前台看门狗启动
 → isKsuOnline()? 否 → ensureRootChannel()
 → libdfroot.so → DirtyFrag 漏洞 → shellcode → insmod bootstrap_ksu.ko
 → bootstrap 打开 SELinux 窗口 → call_usermodehelper 启动 ksu_boot.sh（uid 0，init 域）
 → ksu_boot.sh: insmod kernelsu_custom.ko → runcon u:r:ksu:s0 → ksud late-load
 → 模块阶段脚本执行（等待 metamodule/overlay 完成）→ 写 .ksu_stages
 → rmmod bootstrap → SELinux 恢复 → KernelSU 在线（工作中 [越狱模式]）
 → 看门狗确认 root（su / ksud 版本）→ 写 .ksu_loaded、保活设置
```

## 为什么是“临时 Root”

- `kernelsu_custom.ko` 只加载在**内核内存**里；`libc++` 的 page cache 修改也只存在于内存中。整个过程**不写任何分区**（Bootloader 锁着，不能刷 boot），所以重启后 Root 消失——这也是“防砖”的退路。
- 持久的是：APK、`/data/adb/ksud`、`/data/adb/ksu/bin`、`/data/adb/modules`、日志、KernelSU 配置，以及 `com.ghost.df` 看门狗和 HyperOS 自启动权限。重启后看门狗重跑漏洞链，所以表现为“重启后自动恢复 Root”。

## 防砖 / 自恢复设计

- `.ksu_attempt`：熔断计数（0/2），连续失败后停止自动尝试；用户在 Manager 点“重置熔断并激活 KSU”清零。
- `.ksu_stages`：本次 boot 的 late-load 结果，避免同一个 boot 重复 `ksud late-load`（会叠两层 overlay）。
- `.ksu_boot.lock` + 心跳：单实例锁，避免两个 `ksu_boot.sh` 同时运行。
- bootstrap 限时窗口（30 分钟）兜底：脚本挂掉也会恢复 SELinux。
- FBE 解锁等待、安全模式检查、手动禁用开关 `/data/local/tmp/.disable_ksu`。

## 关键目录 / 文件

| 路径 | 说明 |
|---|---|
| `/data/user/0/me.weishu.kernelsu/files/` | APK 私有：`kernelsu.ko`、`ksu_boot.sh`、`.exploit.log`、`.ksuboot.log`、`.ksu_stages`、`.ksu_attempt`、`.dmesg.log` 等 |
| `/data/adb/ksud` | KernelSU 用户态 CLI |
| `/data/adb/ksu/{bin,lib}` | `busybox`、`ksud`、`bootctl`、`resetprop`、`libadbroot.so` 等 |
| `/data/adb/modules/` | KernelSU 模块目录 |
| `/sys/module/kernelsu`、`/sys/module/bootstrap`、`/proc/modules` | 内核模块状态 |
| AppOps `10008` / 电池白名单 / 通知权限 | HyperOS 保活设置 |

## 安全边界

- 这是内核漏洞利用链：提权过程中会短暂把 SELinux 权限检查放行（bootstrap 限时窗口）；交接完成即 `rmmod` 恢复。
- 管理器身份按 APK V2 签名哈希绑定到内核模块：换管理器必须重编对应 `.ko`，不是拿来一个 APK 就能用。
- OTA / 系统更新会更换内核，现有 `.ko` 的 vermagic / 符号可能不匹配，需要重新适配。
- 不建议在这个环境运行银行 / 支付 / 政务类应用，不建议在非个人设备使用。
