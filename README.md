# KernelSU-Sunstone-plus

这是 [lxtapoty/KernelSU-Sunstone](https://github.com/lxtapoty/KernelSU-Sunstone) 的非官方 fork，整理了 Redmi Note 12 5G（`sunstone`）的一次临时 Root 测试记录。**Plus 只代表文档补充，不代表新增内核适配。**

本次整理基于上游提交 `aff311ec`，没有改动核心代码。GitHub Actions 已按该提交完成 CI 构建并发布 [v3.3.2-1](https://github.com/Guzhuooo/KernelSU-Sunstone-plus/releases/tag/v3.3.2-1)。**该构建尚未实机复测**；下面的实测记录来自上游 `v3.3.2-70-pre`。

## 实测范围

| 项目 | 单台测试设备 |
| --- | --- |
| 机型 | Redmi Note 12 5G，22101317C |
| 系统 | HyperOS OS2.0.6.0.UMQCNXM，Android 14 |
| 内核 | `5.4.289-qgki-g3dd36cfe40b3` |
| 安全补丁 | 2025-08-01 |
| 上游管理器 | `v3.3.2-70-pre`（预发布版） |

测试期间，管理器显示「工作中［越狱模式］」。重启并首次解锁后，再次观察到内核模块已加载。**无法确定本次是否自动加载，也不能保证每次重启后都能恢复。** 本次未测试其他固件或 Note 12R Pro。

`v3.3.2-1` 的常规与 debug APK、两个 `.ko` 模块及校验和见[发布页](https://github.com/Guzhuooo/KernelSU-Sunstone-plus/releases/tag/v3.3.2-1)。它使用本 fork 新建的签名证书，与上游包签名不同。

## 风险与数据留存

- 该方案依赖内核漏洞，运行时可能削弱系统隔离，导致异常重启、数据丢失或敏感信息暴露。不要在主力机或存有重要数据的设备上测试。
- 临时的是运行时权限，不是所有更改。应用、授权配置、模块文件和日志可能保留在 `/data`。重启不是完整回滚，卸载应用也不保证清除所有残留。
- 不要在引导加载程序锁定时刷写启动分区，设备可能无法启动。此方案不能替代系统安全更新。
- ADB Root 会扩大已获调试授权的电脑对手机的访问权限。调试结束后，建议关闭 ADB Root 和 USB 调试，撤销不再使用的调试授权。

参见[架构与数据边界](docs/ARCHITECTURE.md)和[发布与许可核对说明](docs/BUILD.md)。

## 反馈

欢迎通过 [Issues](https://github.com/Guzhuooo/KernelSU-Sunstone-plus/issues) 指正文档。请提供机型、系统版本、预期和实际现象。**不要公开上传完整日志、聊天截图、设备序列号、账号或密钥。** 安全漏洞请通过受影响项目的私密安全渠道报告。

## 来源与许可

Sunstone 适配来自 lxtapoty，相关上游包括 KernelSU、DirtyFrag、DFRoot 和小米开源内核。原作者的版权与许可声明保持不变。

仓库根目录的 [GPLv3 文本](LICENSE) 和子目录的 [GPLv2 文本](exploit/LICENSE) 分别保留。两份文本并存不代表合并分发已获许可，具体条款以各组件的授权声明为准。
