package me.weishu.kernelsu.ui.screen.home

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ghost.df.DfLog
import com.ghost.df.DfLogExporter
import com.ghost.df.DfService
import com.ghost.df.DfShell
import com.ghost.df.ExploitRunner
import com.ghost.df.KeepAliveHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.weishu.kernelsu.Natives
import me.weishu.kernelsu.ui.component.material.TonalCard
import me.weishu.kernelsu.ui.viewmodel.HomeViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class SunstoneUiStatus(
    val isLoading: Boolean = true,
    val attemptCount: Int = 0,
    val breakerTripped: Boolean = false,
    val breakerReason: String = "",
    val handoffActive: Boolean = false,
    val ksuOnline: Boolean = false,
    val moduleLoaded: Boolean = false,
    val koPresent: Boolean = true,
    val nativeRunnerPresent: Boolean = true,
    val batteryWhitelisted: Boolean = false,
    val notificationsEnabled: Boolean = false,
    val hyperOs: Boolean = false,
    val autoStart: Int = KeepAliveHelper.AUTOSTART_UNKNOWN,
    val lastLogLine: String = "",
    val stage: String = "",
)

private data class SunstoneCardState(
    val status: SunstoneUiStatus,
    val isExporting: Boolean,
    val exportHint: String,
    val onActivateClick: () -> Unit,
    val onExportLogsClick: () -> Unit,
    val onKeepAliveClick: () -> Unit,
)

@Composable
private fun rememberSunstoneCardState(): SunstoneCardState {
    val context = LocalContext.current
    // The watchdog/exploit loads the KernelSU module while this screen is already
    // visible, and the kernel only crowns this APK afterwards. Keep the home state
    // reachable so the status card can flip to "working" on its own.
    val homeViewModel = viewModel<HomeViewModel>()
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(SunstoneUiStatus()) }
    var tick by remember { mutableIntStateOf(0) }
    var isExporting by remember { mutableStateOf(false) }
    var exportHint by remember { mutableStateOf("") }

    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }

    LaunchedEffect(tick) {
        val loaded = withContext(Dispatchers.IO) {
            try {
                DfLog.install(context)
                val reason = ExploitRunner.breakerReason(context).orEmpty()
                val attempt = ExploitRunner.readAttemptCount(context)
                val handoff = ExploitRunner.isBootHandoffActive(context)
                val online = DfShell.isKsuOnline()
                val moduleLoaded = DfShell.isKsuModuleLoaded()
                val koPresent = ExploitRunner.isKsuKoPresent(context)
                val runnerPresent = ExploitRunner.isNativeRunnerPresent(context)
                val batteryOk = KeepAliveHelper.isIgnoringBatteryOptimizations(context)
                val notifOk = KeepAliveHelper.areNotificationsEnabled(context)
                val hyper = KeepAliveHelper.isHyperOs(context)
                val autoStart = if (hyper) {
                    KeepAliveHelper.queryAutoStart(context)
                } else {
                    KeepAliveHelper.AUTOSTART_UNKNOWN
                }
                val stage = ExploitRunner.lastStage(context)
                val tailLines = DfLog.tail(3)
                val lastLine = tailLines.lastOrNull()?.take(120).orEmpty()
                SunstoneUiStatus(
                    isLoading = false,
                    attemptCount = attempt,
                    breakerTripped = reason.isNotEmpty(),
                    breakerReason = reason,
                    handoffActive = handoff,
                    ksuOnline = online,
                    moduleLoaded = moduleLoaded,
                    koPresent = koPresent,
                    nativeRunnerPresent = runnerPresent,
                    batteryWhitelisted = batteryOk,
                    notificationsEnabled = notifOk,
                    hyperOs = hyper,
                    autoStart = autoStart,
                    lastLogLine = lastLine,
                    stage = stage,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                SunstoneUiStatus(
                    isLoading = false,
                    lastLogLine = "状态读取失败: ${t.message ?: t.javaClass.simpleName}",
                )
            }
        }
        status = loaded
        if (loaded.handoffActive && !loaded.ksuOnline) {
            delay(3000L)
            tick++
        }
    }

    // KernelSU can come online, and the kernel can crown this APK, at any moment:
    // the watchdog loads the module after boot, then track_throne scans /data/app
    // and only then is Natives.isManager true. Poll cheaply and refresh the home
    // state on the flip so the status card leaves "unsupported" and the
    // superuser/module pages appear without a manual refresh or an app restart.
    //
    // Blind-process trap: the kernel installs the manager driver fd only at
    // fork time (setresuid hook) and only when already crowned. A process
    // forked before the late-load insmod (the normal boot-autostart case)
    // therefore reports isManager=false forever, even after the module is
    // online. Polling alone can never heal it; after 15s of "online but
    // blind" we ask the watchdog to restart the process once (it re-forks
    // post-crown, gets the fd, and relaunches this activity).
    LaunchedEffect(Unit) {
        var blindStreak = 0
        var restartRequested = false
        while (true) {
            val probe = withContext(Dispatchers.IO) {
                val ready = runCatching { Natives.isManager }.getOrDefault(false)
                val online = if (ready) {
                    false
                } else {
                    // Raw sysfs probe: isKsuOnline() also requires a working
                    // root channel, which a blind release process by
                    // definition does not have.
                    runCatching { DfShell.isKsuModuleLoaded() }.getOrDefault(false)
                }
                ready to online
            }
            if (probe.first) {
                DfLog.i("ui", "KernelSU ready, refreshing home")
                homeViewModel.refresh()
                tick++
                return@LaunchedEffect
            }
            if (probe.second) {
                blindStreak++
                if (blindStreak >= 3 && !restartRequested) {
                    restartRequested = true
                    DfLog.w(
                        "ui",
                        "KernelSU online but JNI blind (streak $blindStreak); " +
                            "requesting one-shot process restart",
                    )
                    withContext(Dispatchers.IO) {
                        runCatching {
                            DfService.sendAction(context, DfService.ACTION_RESTART_IF_BLIND)
                        }
                    }
                }
            } else {
                blindStreak = 0
            }
            delay(5_000L)
        }
    }

    val onActivateClick: () -> Unit = {
        scope.launch {
            val started = withContext(Dispatchers.IO) {
                DfService.sendAction(context, DfService.ACTION_RESET_AND_ACTIVATE)
            }
            val msg = when {
                !started -> "保活服务未能启动，请先授予自启动与保活权限，或导出日志查看原因"
                !status.nativeRunnerPresent && !status.ksuOnline ->
                    "熔断已清除（未找到内置引导库，请导出日志核对）"
                else -> "熔断已清除，即将重新提权"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            delay(800L)
            tick++
        }
    }

    val onExportLogsClick: () -> Unit = {
        if (!isExporting) {
            isExporting = true
            exportHint = "正在整理日志…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    DfLogExporter.exportLogsToDownloads(context)
                }
                isExporting = false
                if (result.success) {
                    val hint = "日志已导出至 ${result.displayPath}"
                    exportHint = hint
                    Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
                } else {
                    val hint = "日志导出失败: ${result.error ?: "未知错误"}"
                    exportHint = hint
                    Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
                }
                tick++
            }
        }
    }

    val onKeepAliveClick: () -> Unit = {
        when {
            !status.notificationsEnabled -> {
                KeepAliveHelper.openNotificationSettings(context)
                Toast.makeText(context, "请允许常驻通知，以保持前台保活", Toast.LENGTH_LONG).show()
            }
            !status.batteryWhitelisted -> {
                KeepAliveHelper.requestIgnoreBatteryOptimizations(context)
                Toast.makeText(context, "请将本应用设为「无限制」后台运行", Toast.LENGTH_LONG).show()
            }
            else -> {
                // Do not write MIUI's auto-start switch through root/AppOps.
                // Open the system page and let the user flip it manually.
                KeepAliveHelper.openAutoStartSettings(context)
                val msg = if (status.autoStart == KeepAliveHelper.AUTOSTART_ALLOWED) {
                    "已打开自启动管理，请确认本应用的自启动开关"
                } else {
                    "请在「自启动管理」中允许本应用自启动，完成后返回"
                }
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                tick++
            }
        }
    }

    return SunstoneCardState(
        status = status,
        isExporting = isExporting,
        exportHint = exportHint,
        onActivateClick = onActivateClick,
        onExportLogsClick = onExportLogsClick,
        onKeepAliveClick = onKeepAliveClick,
    )
}

private fun formatStatusSummary(status: SunstoneUiStatus): String {
    if (status.isLoading) {
        return "正在检查提权与保活状态…"
    }
    val bootState = when {
        status.ksuOnline -> "KernelSU 已就绪"
        status.breakerTripped -> "安全熔断已触发"
        status.moduleLoaded -> "模块已加载 · 重启后生效"
        status.handoffActive -> "提权交接中"
        !status.koPresent -> "未找到 kernelsu.ko"
        !status.nativeRunnerPresent -> "未找到引导动态库"
        else -> "等待提权"
    }
    val bat = if (status.batteryWhitelisted) "✓" else "✗"
    val ntf = if (status.notificationsEnabled) "✓" else "✗"
    val lines = mutableListOf(
        "熔断次数: ${status.attemptCount}/${ExploitRunner.MAX_ATTEMPTS} · 状态: $bootState",
        "保活状态: 电池白名单 $bat · 常驻通知 $ntf",
    )
    if (status.hyperOs) {
        val auto = when (status.autoStart) {
            KeepAliveHelper.AUTOSTART_ALLOWED -> "✓"
            KeepAliveHelper.AUTOSTART_DENIED -> "✗"
            else -> "?"
        }
        lines += "HyperOS 自启动: $auto" + when (status.autoStart) {
            KeepAliveHelper.AUTOSTART_ALLOWED -> "（已允许自启动）"
            KeepAliveHelper.AUTOSTART_DENIED -> "（已被安全中心拦截）"
            else -> "（需 Root 才能读取）"
        }
    }
    if (status.breakerTripped && status.breakerReason.isNotEmpty()) {
        lines += status.breakerReason
    }
    if (status.stage.isNotEmpty()) {
        lines += "提权阶段: ${status.stage}"
    }
    if (status.lastLogLine.isNotEmpty()) {
        lines += "最近记录: ${status.lastLogLine}"
    }
    return lines.joinToString("\n")
}

private fun keepAliveButtonLabel(status: SunstoneUiStatus): String = when {
    !status.notificationsEnabled -> "允许常驻通知保活"
    !status.batteryWhitelisted -> "加入电池白名单（忽略优化）"
    status.hyperOs && status.autoStart == KeepAliveHelper.AUTOSTART_ALLOWED ->
        "HyperOS 自启动已允许（点击查看）"
    status.hyperOs -> "一键打开自启动管理"
    else -> "设置自启动与后台限制"
}

@Composable
fun SunstoneWatchdogCardMaterial() {
    val state = rememberSunstoneCardState()

    TonalCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Sunstone 临时提权 · 防砖保活",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = formatStatusSummary(state.status),
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.status.breakerTripped) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (state.exportHint.isNotEmpty()) {
                Text(
                    text = state.exportHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Button(
                onClick = state.onActivateClick,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("清除熔断并立即提权")
            }
            OutlinedButton(
                onClick = state.onKeepAliveClick,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(keepAliveButtonLabel(state.status))
            }
            OutlinedButton(
                onClick = state.onExportLogsClick,
                enabled = !state.isExporting,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(if (state.isExporting) "正在整理日志…" else "导出运行日志")
            }
        }
    }
}

@Composable
fun SunstoneWatchdogCardMiuix() {
    val state = rememberSunstoneCardState()

    MiuixCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MiuixText(
                text = "Sunstone 临时提权 · 防砖保活",
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            MiuixText(
                text = formatStatusSummary(state.status),
                style = MiuixTheme.textStyles.body2,
                color = if (state.status.breakerTripped) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
            )
            if (state.exportHint.isNotEmpty()) {
                MiuixText(
                    text = state.exportHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            MiuixTextButton(
                text = "清除熔断并立即提权",
                onClick = state.onActivateClick,
                modifier = Modifier.fillMaxWidth(),
                colors = MiuixButtonDefaults.textButtonColorsPrimary(),
            )
            MiuixTextButton(
                text = keepAliveButtonLabel(state.status),
                onClick = state.onKeepAliveClick,
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            )
            MiuixTextButton(
                text = if (state.isExporting) "正在整理日志…" else "导出运行日志",
                onClick = state.onExportLogsClick,
                enabled = !state.isExporting,
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }
}
