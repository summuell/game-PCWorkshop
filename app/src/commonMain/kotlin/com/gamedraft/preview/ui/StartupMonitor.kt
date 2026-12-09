package com.gamedraft.preview

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val MonitorBezel = Color(0xFF1A232D)
private val MonitorBezelHi = Color(0xFF3E5266)
private val MonitorGlass = Color(0xFF070C12)
private val StartupGreen = AccentGreen
private val MonitorShape = RoundedCornerShape(12.dp)
private val ScreenShape = RoundedCornerShape(6.dp)

internal enum class BootSource { Disk, Usb }

internal class ComputerPower {
    var cycle by mutableStateOf(0L)
        private set
    var requested by mutableStateOf(false)
        private set
    var powered by mutableStateOf(false)
    var stage by mutableStateOf(StartupStage.Power)
    var stalled by mutableStateOf(false)
    var usb by mutableStateOf(false)
        private set
    val choosing: Boolean
        get() = powered && stage == StartupStage.BootDrive && usb && source == null
    var source by mutableStateOf<BootSource?>(BootSource.Disk)
        private set
    var installer by mutableStateOf(false)
    var destination by mutableStateOf<ComputerPart?>(null)
    var percent by mutableStateOf(0)
    var desktopPage by mutableStateOf(DesktopLocation.Desktop)
    var startMenuOpen by mutableStateOf(false)
    var benchmarkReport by mutableStateOf<BenchmarkReport?>(null)
    var benchmarkSample by mutableStateOf(0)
    var benchmarkCancelled by mutableStateOf(false)
    val benchmarkRunning: Boolean
        get() = powered && stage == StartupStage.Desktop && benchmarkReport != null && benchmarkSample < BenchmarkSamples

    fun startBenchmark(report: BenchmarkReport) {
        benchmarkSample = 0
        benchmarkCancelled = false
        benchmarkReport = report
    }

    fun cancelBenchmark() {
        benchmarkReport = null
        benchmarkSample = 0
        benchmarkCancelled = true
    }

    fun ejectUsb() {
        if (!usb) return
        usb = false
        if (requested && source == BootSource.Usb) stop()
        source = BootSource.Disk
        if (desktopPage.requiresUsb) {
            desktopPage = DesktopLocation.Computer
            benchmarkReport = null
            benchmarkSample = 0
        }
    }

    fun toggleUsb() {
        if (usb) ejectUsb() else usb = true
    }

    fun choose(device: BootSource) {
        if (choosing) source = device
    }

    fun start(device: BootSource? = null) {
        stop()
        requested = true
        source = if (usb) device else BootSource.Disk
    }

    fun stop() {
        cycle++
        requested = false
        powered = false
        stage = StartupStage.Power
        stalled = false
        source = BootSource.Disk
        installer = false
        destination = null
        percent = 0
        desktopPage = DesktopLocation.Desktop
        startMenuOpen = false
        benchmarkReport = null
        benchmarkSample = 0
        benchmarkCancelled = false
    }
}

internal suspend fun gameDelay(milliseconds: Long, paused: androidx.compose.runtime.State<Boolean>) {
    var remaining = milliseconds
    while (true) {
        androidx.compose.runtime.snapshotFlow { paused.value }.first { !it }
        if (remaining <= 0) return
        val start = kotlin.time.TimeSource.Monotonic.markNow()
        val interrupted = kotlinx.coroutines.withTimeoutOrNull(remaining) {
            androidx.compose.runtime.snapshotFlow { paused.value }.first { it }
        }
        if (interrupted == null) return
        remaining -= start.elapsedNow().inWholeMilliseconds
    }
}

@Composable
internal fun RunComputer(
    power: ComputerPower,
    session: RepairSession,
    paused: Boolean,
    onInstall: (ComputerPart) -> Unit,
    onBootVerified: () -> Unit = {},
    onBenchmarkCompleted: (BenchmarkReport) -> Unit = {},
) {
    val menuPaused = rememberUpdatedState(paused)
    val finishInstallation by rememberUpdatedState(onInstall)
    val notifyBootVerified by rememberUpdatedState(onBootVerified)
    val notifyBenchmarkCompleted by rememberUpdatedState(onBenchmarkCompleted)
    val cycle = power.cycle
    LaunchedEffect(power, cycle) {
        if (!power.requested) return@LaunchedEffect
        val failure = session.firstStartupFailure()
        if (failure == StartupStage.Power) {
            power.stop()
            return@LaunchedEffect
        }
        power.powered = true
        val shutdownDelay = session.thermalShutdownMillis
        if (shutdownDelay != null) launch {
            gameDelay(shutdownDelay, menuPaused)
            if (power.cycle == cycle) power.stop()
        }
        for (step in StartupStage.entries) {
            if (power.cycle != cycle) return@LaunchedEffect
            power.stage = step
            if (step == StartupStage.BootDrive && power.choosing) {
                androidx.compose.runtime.snapshotFlow { power.choosing }.first { !it }
            }
            gameDelay(step.durationMillis, menuPaused)
            val usbBoot = power.source == BootSource.Usb && power.usb
            if (step == failure && !(usbBoot && step == StartupStage.BootDrive)) {
                power.stalled = true
                return@LaunchedEffect
            }
            if (usbBoot && step == StartupStage.SystemLoading) {
                power.installer = true
                return@LaunchedEffect
            }
            if (step == StartupStage.Desktop && shutdownDelay == null) {
                notifyBootVerified()
            }
        }
    }
    LaunchedEffect(power, cycle, power.destination) {
        val disk = power.destination ?: return@LaunchedEffect
        if (!power.installer || !power.usb || disk !in session.availableDisks) return@LaunchedEffect
        for (tick in 1..50) {
            gameDelay(140, menuPaused)
            if (cycle != power.cycle || !power.usb) return@LaunchedEffect
            if (tick == 50) finishInstallation(disk)
            power.percent = tick * 2
        }
    }
    LaunchedEffect(power, cycle, power.benchmarkReport) {
        val activeReport = power.benchmarkReport ?: return@LaunchedEffect
        if (!power.powered || power.stage != StartupStage.Desktop) return@LaunchedEffect
        while (power.benchmarkSample < BenchmarkSamples) {
            gameDelay(BenchmarkSampleMillis, menuPaused)
            if (cycle != power.cycle || !power.powered || power.benchmarkReport !== activeReport) return@LaunchedEffect
            power.benchmarkSample++
        }
        notifyBenchmarkCompleted(activeReport)
    }
}

private enum class MeterPopup { Power, Thermal }

@Composable
internal fun StartupMonitor(
    power: ComputerPower,
    session: RepairSession,
    paused: Boolean,
    activeStation: WorkshopStation,
    onSelectStation: (WorkshopStation) -> Unit,
    onOpenTablet: () -> Unit,
    onPowerMeterChecked: () -> Unit = {},
    onThermalMeterChecked: () -> Unit = {},
) {
    val hasChassis = session.chassis != null
    var activePopup by remember(power, power.powered) {
        mutableStateOf<MeterPopup?>(null)
    }
    Box(Modifier.fillMaxSize().background(Background)) {
        Row(Modifier.fillMaxSize()) {
            Monitor(power, session, paused, Modifier.weight(1f).fillMaxHeight().padding(10.dp))
            WorkshopControlRail(activeStation, onSelectStation, onOpenTablet) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                // Current bench badge
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape).background(SlotBackground)
                        .border(1.dp, Border, SmallShape).padding(horizontal = 6.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GameText(session.currentBench.displayName, fontSize = 10, color = AccentCyan)
                }
                // Illuminated hardware power button
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(CardShape)
                        .background(
                            if (power.powered) Brush.verticalGradient(listOf(Color(0xFF1A4A3E), Color(0xFF103029)))
                            else Brush.verticalGradient(listOf(PanelElevated, SlotBackground)),
                        )
                        .border(if (power.powered) 2.dp else 1.dp, if (power.powered) StartupGreen else Border, CardShape)
                        .semantics { stateDescription = if (power.powered) "已开机" else "已关机" }
                        .clickable(enabled = hasChassis, role = Role.Button) {
                            if (power.requested) power.stop() else power.start()
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Canvas(Modifier.size(15.dp)) {
                            val color = if (power.powered) StartupGreen else if (hasChassis) MutedText else MutedText.copy(alpha = 0.45f)
                            drawArc(
                                color, -55f, 290f, false,
                                Offset(1.5f, size.height * .16f),
                                Size(size.width - 3f, size.height * .8f),
                                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round),
                            )
                            drawLine(color, Offset(center.x, 0f), center, 2.2.dp.toPx(), cap = StrokeCap.Round)
                        }
                        GameText(
                            "电源",
                            fontSize = 14,
                            color = if (power.powered) StartupGreen else if (hasChassis) TextColor else MutedText.copy(alpha = 0.5f),
                        )
                    }
                }
                GameButton("重启", { power.start(null) }, Modifier.fillMaxWidth(), enabled = power.powered)
                val usbEnabled = hasChassis && session.hasSystemUsb
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .clip(CardShape)
                        .background(
                            if (power.usb && session.hasSystemUsb) Brush.verticalGradient(listOf(Color(0xFF173647), Color(0xFF0E2330)))
                            else Brush.verticalGradient(listOf(PanelElevated, SlotBackground)),
                        )
                        .border(1.dp, if (power.usb && session.hasSystemUsb) AccentCyan else Border, CardShape)
                        .clickable(enabled = usbEnabled, role = Role.Button, onClick = power::toggleUsb)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (power.usb && session.hasSystemUsb) AccentCyan else Border))
                        GameText(
                            when {
                                !session.hasSystemUsb -> "需购 U 盘"
                                power.usb -> "拔出 U 盘"
                                else -> "插入 U 盘"
                            },
                            fontSize = 13,
                            color = if (power.usb && session.hasSystemUsb) AccentCyan else if (usbEnabled) TextColor else MutedText.copy(alpha = 0.5f),
                        )
                    }
                }
                if (session.hasPowerMeter || session.hasThermalMeter) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
                    if (session.hasPowerMeter) {
                        GameButton(
                            "功率检测",
                            { activePopup = MeterPopup.Power },
                            Modifier.fillMaxWidth(),
                            primary = power.powered,
                            enabled = power.powered,
                        )
                    }
                    if (session.hasThermalMeter) {
                        GameButton(
                            "散热检测",
                            { activePopup = MeterPopup.Thermal },
                            Modifier.fillMaxWidth(),
                            primary = power.powered,
                            enabled = power.powered,
                        )
                    }
                    if (!power.powered) {
                        GameText("请先开机", fontSize = 10, color = MutedText)
                    }
                }
            }
        }
        }
        val popup = activePopup
        if (popup != null && power.powered) {
            MeterPopupDialog(
                popup = popup,
                session = session,
                paused = paused,
                onScanComplete = {
                    when (popup) {
                        MeterPopup.Power -> onPowerMeterChecked()
                        MeterPopup.Thermal -> onThermalMeterChecked()
                    }
                },
                onDismiss = { activePopup = null },
            )
        }
    }
}

private data class MeterReading(
    val title: String,
    val level: Int,
    val durationMillis: Int,
    val enough: Boolean,
    val statusText: String,
    val demandText: String,
    val supplyText: String,
    val factor: Double,
)

@Composable
private fun MeterPopupDialog(
    popup: MeterPopup,
    session: RepairSession,
    paused: Boolean,
    onScanComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val reading = when (popup) {
        MeterPopup.Power -> {
            val req = session.requiredPowerWatts
            val sup = session.suppliedPowerWatts
            val ok = sup >= req
            MeterReading(
                title = "功率检测结果",
                level = session.powerMeterLevel,
                durationMillis = session.powerMeterDurationMillis,
                enough = ok,
                statusText = if (ok) "功率足" else "功率不足",
                demandText = "整机功耗 $req W",
                supplyText = "电源供电 $sup W",
                factor = session.powerThrottleRatio,
            )
        }
        MeterPopup.Thermal -> {
            val demand = session.cpuThermalDemandWatts
            val cap = session.coolerCapacityWatts
            val ok = cap >= demand
            MeterReading(
                title = "散热检测结果",
                level = session.thermalMeterLevel,
                durationMillis = session.thermalMeterDurationMillis,
                enough = ok,
                statusText = if (ok) "散热足" else "散热不足",
                demandText = "CPU 功耗 $demand W",
                supplyText = "散热压制 $cap W",
                factor = session.thermalThrottleRatio,
            )
        }
    }
    val pausedState = rememberUpdatedState(paused)
    val notifyScanComplete by rememberUpdatedState(onScanComplete)
    var progress by remember(popup, reading.durationMillis) { mutableStateOf(0f) }
    LaunchedEffect(popup, reading.durationMillis) {
        val steps = 20
        val stepDelay = (reading.durationMillis / steps).coerceAtLeast(10).toLong()
        for (i in 1..steps) {
            gameDelay(stepDelay, pausedState)
            progress = i / steps.toFloat()
        }
        notifyScanComplete()
    }
    val done = progress >= 1f
    val ok = reading.enough
    val ratio = reading.factor
    val accent = if (!done) AccentCyan else if (ok) AccentGreen else DangerRed
    Box(
        Modifier.fillMaxSize().background(Background.copy(alpha = 0.72f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(min = 240.dp, max = 320.dp)
                .clip(PillShape)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)))
                .border(2.dp, accent.copy(alpha = 0.85f), PillShape)
                .clickable(enabled = false) {}
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GameText("${reading.title} · Lv.${reading.level}", fontSize = 16, color = TextColor)
            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
            if (!done) {
                GameText("检测中... (${reading.durationMillis} ms)", fontSize = 13, color = AccentCyan)
                Box(
                    Modifier.fillMaxWidth().height(8.dp).clip(SmallShape).background(SlotBackground)
                        .border(1.dp, Border, SmallShape),
                ) {
                    Box(
                        Modifier.fillMaxWidth(progress).fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(AccentCyan, AccentGreen))),
                    )
                }
            } else {
                Box(
                    Modifier.fillMaxWidth().clip(CardShape)
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.75f), CardShape)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GameText(reading.statusText, fontSize = 18, color = accent)
                }
                Column(
                    Modifier.fillMaxWidth().clip(CardShape).background(SlotBackground)
                        .border(1.dp, Border, CardShape).padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    GameText(reading.demandText, fontSize = 13, color = TextColor)
                    GameText(reading.supplyText, fontSize = 13, color = TextColor)
                    if (!ok) {
                        val pct = kotlin.math.round(ratio * 100).toInt()
                        GameText("跑分 $pct%", fontSize = 12, color = DangerRed)
                    }
                }
                GameButton("确定", onDismiss, Modifier.fillMaxWidth(), primary = true)
            }
        }
    }
}

@Composable
private fun Monitor(
    power: ComputerPower,
    session: RepairSession,
    paused: Boolean,
    modifier: Modifier,
) {
    Column(
        modifier
            .clip(MonitorShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF24303E), MonitorBezel)))
            .border(2.dp, MonitorBezelHi.copy(alpha = 0.8f), MonitorShape)
            .padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 5.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(ScreenShape)
                .background(MonitorGlass)
                .border(1.dp, Color(0xFF05080C), ScreenShape)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !power.powered -> MonitorStandby()
                power.choosing -> UefiBootMenu(power)
                power.installer -> SystemInstaller(power, session)
                power.stalled -> MonitorOsdAlert(
                    if (power.stage == StartupStage.BootDrive) "找不到启动设备" else "无信号",
                    if (power.stage == StartupStage.BootDrive) "UEFI BOOT" else "DISPLAY",
                )
                power.stage == StartupStage.SystemLoading -> SystemLoading()
                power.stage == StartupStage.Welcome -> WelcomeSplash()
                power.stage == StartupStage.Desktop -> ComputerDesktop(power, session, paused)
            }
        }
        Row(
            Modifier.fillMaxWidth().height(12.dp).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameText("DISPLAY", fontSize = 8, color = MutedText.copy(alpha = 0.45f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (power.usb) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(AccentCyan))
                }
                Box(
                    Modifier.size(6.dp).clip(CircleShape)
                        .background(if (power.powered) StartupGreen else Color(0xFF3E4C59)),
                )
            }
        }
    }
}

@Composable
private fun MonitorStandby() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.radialGradient(
                colors = listOf(Color(0xFF101924), MonitorGlass),
                center = Offset(size.width * 0.5f, size.height * 0.45f),
                radius = size.maxDimension * 0.7f,
            ),
        )
    }
}

@Composable
private fun MonitorOsdAlert(message: String, tag: String) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(listOf(Color(0xFF101A26), MonitorGlass)),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(min = 210.dp, max = 300.dp)
                .clip(CardShape)
                .background(Panel.copy(alpha = 0.92f))
                .border(1.dp, BorderHighlight.copy(alpha = 0.75f), CardShape)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 8.dp, vertical = 2.dp)) {
                GameText(tag, fontSize = 10, color = Amber)
            }
            GameText(message, fontSize = 17, color = TextColor)
        }
    }
}

@Composable
private fun UefiBootMenu(power: ComputerPower) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0A1421), Color(0xFF060B12))),
        ).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .clip(CardShape)
                .background(Color(0xFF101D2D))
                .border(1.dp, AccentCyan.copy(alpha = 0.65f), CardShape)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF162C42)).padding(horizontal = 14.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("选择启动设备", fontSize = 16, color = AccentCyan)
                GameText("UEFI", fontSize = 11, color = MutedText)
            }
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GameButton("U 盘启动", { power.choose(BootSource.Usb) }, Modifier.fillMaxWidth(), primary = true)
                GameButton("硬盘启动", { power.choose(BootSource.Disk) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SystemInstaller(power: ComputerPower, session: RepairSession) {
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0D2742), Color(0xFF081729))),
        ).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .clip(PillShape)
                .background(Color(0xFF112338).copy(alpha = 0.95f))
                .border(1.dp, AccentCyan.copy(alpha = 0.45f), PillShape),
        ) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF16304C)).padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(AccentCyan))
                    GameText("系统安装", fontSize = 18)
                }
                GameText("OS SETUP", fontSize = 10, color = AccentCyan)
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (power.destination == null) {
                    GameText(
                        if (session.availableDisks.isEmpty()) "未找到可用磁盘" else "选择系统安装位置",
                        fontSize = 14,
                        color = MutedText,
                    )
                    for ((index, disk) in session.availableDisks.withIndex()) {
                        val capacity = session.parts.getValue(disk).specification.capacityGb
                        val label = "磁盘 $index · ${disk.socketName} · ${session.parts.getValue(disk).product?.model ?: disk.label} · ${capacity} GB"
                        GameButton(label, { power.destination = disk }, Modifier.fillMaxWidth())
                    }
                } else if (power.percent < 100) {
                    GameText(
                        when (power.percent) {
                            in 0..29 -> "正在复制系统文件"
                            in 30..69 -> "正在展开系统文件"
                            in 70..89 -> "正在安装组件"
                            else -> "正在配置启动文件"
                        },
                        fontSize = 16,
                    )
                    Box(
                        Modifier.fillMaxWidth().height(12.dp).clip(SmallShape)
                            .background(SlotBackground).border(1.dp, Border, SmallShape),
                    ) {
                        Box(
                            Modifier.fillMaxWidth(power.percent / 100f).fillMaxHeight()
                                .background(Brush.horizontalGradient(listOf(AccentCyan, StartupGreen))),
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        GameText("${power.percent}%", fontSize = 15, color = StartupGreen)
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(StartupGreen))
                        GameText("安装完成", fontSize = 18, color = StartupGreen)
                    }
                    GameButton("从硬盘重新启动", { power.start(BootSource.Disk) }, Modifier.fillMaxWidth(), primary = true)
                }
            }
        }
    }
}

@Composable
private fun WelcomeSplash() {
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(listOf(Color(0xFF143554), Color(0xFF091624))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(PanelElevated)
                    .border(2.dp, AccentCyan.copy(alpha = 0.75f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(22.dp)) {
                    drawCircle(AccentCyan, size.width * 0.22f, Offset(center.x, size.height * 0.34f))
                    drawArc(
                        AccentCyan, 180f, 180f, true,
                        Offset(size.width * 0.14f, size.height * 0.56f),
                        Size(size.width * 0.72f, size.height * 0.52f),
                    )
                }
            }
            GameText("欢迎", fontSize = 24, color = TextColor)
        }
    }
}

@Composable
private fun SystemLoading() {
    val transition = rememberInfiniteTransition()
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
    )
    Box(
        Modifier.fillMaxSize().background(
            Brush.radialGradient(listOf(Color(0xFF10283F), Color(0xFF060C14))),
        ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Canvas(Modifier.size(46.dp)) {
                val tile = size.width / 10
                // Soft glow halo
                drawCircle(AccentCyan.copy(alpha = 0.14f), size.width * 0.65f, center)
                for (row in 0..4) {
                    drawRect(
                        if (row < 2) Color(0xFFC5F4FF) else AccentCyan,
                        Offset((4 - row) * tile, (2 + row) * tile),
                        Size((1 + 2 * row) * tile, tile),
                    )
                }
                drawRect(Color(0xFF2E7EA1), Offset(4 * tile, 5 * tile), Size(4 * tile, tile))
            }
            Canvas(Modifier.size(22.dp)) {
                for (dot in 0..5) {
                    val angle = (rotation - dot * 34) * PI / 180
                    drawCircle(
                        AccentCyan.copy(alpha = 1f - dot * .14f),
                        size.width * .09f,
                        center + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * size.width * .36f,
                    )
                }
            }
        }
    }
}
