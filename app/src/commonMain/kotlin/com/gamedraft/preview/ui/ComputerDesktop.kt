package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.gamedraft.preview.resources.Res
import com.gamedraft.preview.resources.os_wallpaper
import org.jetbrains.compose.resources.imageResource

internal enum class DesktopLocation(val title: String) {
    Desktop("桌面"), Computer("我的电脑"), Bin("回收站"), System("本地磁盘 (C:)"),
    Data("本地磁盘 (D:)"), Extra("本地磁盘 (E:)"), ExtraF("本地磁盘 (F:)"), ExtraG("本地磁盘 (G:)"),
    Usb("移动磁盘 (U:)"), Hardware("配置检测"), Benchmark("硬件跑分");

    val parent: DesktopLocation get() = when (this) {
        System, Data, Extra, ExtraF, ExtraG, Usb -> Computer
        Hardware, Benchmark -> Usb
        else -> Desktop
    }

    val requiresUsb: Boolean get() = this == Usb || parent == Usb

    val breadcrumb: String get() = buildList {
        var cur: DesktopLocation? = this@DesktopLocation
        while (cur != null) {
            add(0, cur.title)
            cur = if (cur == Desktop) null else cur.parent
        }
    }.joinToString("  >  ")
}

private val WindowFace = Color(0xFF111D2B)
private val WindowHeader = Color(0xFF0C1622)
private val WindowRow = Color(0xFF192B3D)
private val WindowAccent = AccentCyan
private val WindowShape = RoundedCornerShape(9.dp)

@Composable
internal fun ComputerDesktop(
    power: ComputerPower,
    session: RepairSession,
    paused: Boolean,
) {
    val usb = power.usb
    val page = power.desktopPage
    val startMenuOpen = power.startMenuOpen
    var denied by remember { mutableStateOf<String?>(null) }

    fun navigate(target: DesktopLocation) {
        power.startMenuOpen = false
        power.desktopPage = target
    }

    Box(Modifier.fillMaxSize()) {
        DesktopWallpaper()
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (page == DesktopLocation.Desktop) {
                    // Left-side desktop shortcuts
                    Column(
                        Modifier.align(Alignment.TopStart).padding(12.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (shortcut in listOf(DesktopLocation.Computer, DesktopLocation.Bin)) {
                            DesktopShortcut(shortcut) { navigate(shortcut) }
                        }
                        if (usb) {
                            DesktopShortcut(DesktopLocation.Usb) { navigate(DesktopLocation.Usb) }
                        }
                    }
                    // Right-side translucent system telemetry widget
                    DesktopSystemWidget(
                        session = session,
                        usb = usb,
                        onOpenHardware = { navigate(DesktopLocation.Hardware) },
                        onOpenBenchmark = { navigate(DesktopLocation.Benchmark) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
                    )
                } else {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(8.dp)
                            .clip(WindowShape)
                            .background(WindowFace.copy(alpha = 0.93f))
                            .border(1.dp, AccentCyan.copy(alpha = 0.35f), WindowShape),
                    ) {
                        // Modern OS window header with traffic indicators + actions
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Brush.horizontalGradient(listOf(WindowHeader, Color(0xFF132436))))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(DangerRed.copy(alpha = 0.85f)))
                                Box(Modifier.size(6.dp).clip(CircleShape).background(Amber.copy(alpha = 0.85f)))
                                Box(Modifier.size(6.dp).clip(CircleShape).background(AccentGreen.copy(alpha = 0.85f)))
                            }
                            WindowAction("返回", WindowAccent) { navigate(page.parent) }
                            FileIcon(page, Modifier.size(18.dp))
                            GameText(page.title, Modifier.weight(1f), fontSize = 14)
                            WindowAction("关闭", DangerRed) { navigate(DesktopLocation.Desktop) }
                        }
                        // Breadcrumb path bar
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0E1A27))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(AccentCyan))
                            GameText(page.breadcrumb, fontSize = 11, color = MutedText)
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.7f)))
                        key(page) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                when (page) {
                                    DesktopLocation.Computer -> {
                                        val system = session.bootDisk
                                        if (system != null) {
                                            val total = session.parts.getValue(system).specification.capacityGb
                                            val systemGb = total / 2
                                            DriveRow(DesktopLocation.System, "$systemGb GB", 0.34f, AccentCyan) { navigate(DesktopLocation.System) }
                                            DriveRow(DesktopLocation.Data, "${total - systemGb} GB", 0.08f, AccentGreen) { navigate(DesktopLocation.Data) }
                                        }
                                        val volumes = listOf(DesktopLocation.Extra, DesktopLocation.ExtraF, DesktopLocation.ExtraG)
                                        session.availableDisks.filter { it != system }.zip(volumes).forEach { (disk, volume) ->
                                            DriveRow(volume, capacity(session, disk), 0.05f, AccentGreen) { navigate(volume) }
                                        }
                                        if (usb) DriveRow(DesktopLocation.Usb, "USB", 0.22f, Amber) { navigate(DesktopLocation.Usb) }
                                    }
                                    DesktopLocation.System -> listOf("Windows", "Program Files", "Users").forEach { folder ->
                                        FileRow(null, name = folder) { denied = folder }
                                    }
                                    DesktopLocation.Usb -> if (usb) {
                                        FileRow(DesktopLocation.Hardware, "SYS") { navigate(DesktopLocation.Hardware) }
                                        FileRow(DesktopLocation.Benchmark, "3D") { navigate(DesktopLocation.Benchmark) }
                                    }
                                    DesktopLocation.Hardware -> HardwareReport(session)
                                    DesktopLocation.Benchmark -> if (usb) BenchmarkWindow(power, session, paused)
                                    DesktopLocation.Bin, DesktopLocation.Data, DesktopLocation.Extra, DesktopLocation.ExtraF, DesktopLocation.ExtraG -> Unit
                                    DesktopLocation.Desktop -> Unit
                                }
                            }
                        }
                    }
                }

                // Floating frosted Start Menu above taskbar
                if (startMenuOpen) {
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { power.startMenuOpen = false },
                    )
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 8.dp, bottom = 6.dp)
                            .width(236.dp)
                            .clip(WindowShape)
                            .background(WindowFace.copy(alpha = 0.96f))
                            .border(1.dp, AccentCyan.copy(alpha = 0.5f), WindowShape)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(AccentCyan))
                                GameText("PC OS", fontSize = 13, color = AccentCyan)
                            }
                            GameText(if (usb) "USB" else "DESKTOP", fontSize = 10, color = MutedText)
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StartMenuTile(DesktopLocation.Computer, true, Modifier.weight(1f)) { navigate(DesktopLocation.Computer) }
                            StartMenuTile(DesktopLocation.Bin, true, Modifier.weight(1f)) { navigate(DesktopLocation.Bin) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StartMenuTile(DesktopLocation.Hardware, usb, Modifier.weight(1f)) { navigate(DesktopLocation.Hardware) }
                            StartMenuTile(DesktopLocation.Benchmark, usb, Modifier.weight(1f)) { navigate(DesktopLocation.Benchmark) }
                        }
                    }
                }
            }

            // Sleek frosted glass taskbar
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .background(Color(0xFF09121C).copy(alpha = 0.88f))
                    .border(1.dp, Border.copy(alpha = 0.45f))
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // 4-tile cyan OS Start button
                    Box(
                        Modifier
                            .size(22.dp)
                            .clip(SmallShape)
                            .background(if (startMenuOpen) AccentCyan.copy(alpha = 0.22f) else Color.Transparent)
                            .border(1.dp, if (startMenuOpen) AccentCyan.copy(alpha = 0.65f) else Color.Transparent, SmallShape)
                            .clickable(role = Role.Button) { power.startMenuOpen = !power.startMenuOpen },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(13.dp)) {
                            val g = 1.5.dp.toPx()
                            val s = (size.width - g) / 2f
                            drawRect(AccentCyan, Offset(0f, 0f), Size(s, s))
                            drawRect(Color(0xFFB3F3FF), Offset(s + g, 0f), Size(s, s))
                            drawRect(Color(0xFF44B7D6), Offset(0f, s + g), Size(s, s))
                            drawRect(AccentCyan, Offset(s + g, s + g), Size(s, s))
                        }
                    }
                    Row(
                        Modifier
                            .clip(SmallShape)
                            .background(if (page == DesktopLocation.Desktop) Color.Transparent else WindowRow)
                            .border(1.dp, if (page == DesktopLocation.Desktop) Color.Transparent else Border.copy(alpha = 0.6f), SmallShape)
                            .clickable(role = Role.Button) { navigate(DesktopLocation.Desktop) }
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(if (page == DesktopLocation.Desktop) MutedText else AccentCyan))
                        GameText(page.title, fontSize = 11, color = if (page == DesktopLocation.Desktop) MutedText else TextColor)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (usb) {
                        Box(
                            Modifier.clip(SmallShape).background(AccentCyan.copy(alpha = 0.18f))
                                .border(1.dp, AccentCyan.copy(alpha = 0.6f), SmallShape)
                                .clickable(role = Role.Button) { navigate(DesktopLocation.Usb) }
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        ) {
                            GameText("USB", fontSize = 9, color = AccentCyan)
                        }
                    }
                    Box(Modifier.size(6.dp).clip(CircleShape).background(AccentGreen))
                }
            }
        }
        denied?.let { folder ->
            Box(
                Modifier.fillMaxSize().background(Background.copy(alpha = .74f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    Modifier
                        .widthIn(min = 220.dp)
                        .clip(CardShape)
                        .background(WindowFace)
                        .border(1.dp, Amber.copy(alpha = 0.85f), CardShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GameText("无权限", fontSize = 17, color = Amber)
                    GameText("无法打开 $folder", fontSize = 13)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        WindowAction("确定", Amber) { denied = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopShortcut(location: DesktopLocation, onClick: () -> Unit) {
    Column(
        Modifier
            .width(84.dp)
            .clip(CardShape)
            .background(Color(0xFF0A1522).copy(alpha = 0.56f))
            .border(1.dp, AccentCyan.copy(alpha = 0.22f), CardShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FileIcon(location, Modifier.size(32.dp))
        GameText(location.title, fontSize = 11)
    }
}

@Composable
private fun DesktopSystemWidget(
    session: RepairSession,
    usb: Boolean,
    onOpenHardware: () -> Unit,
    onOpenBenchmark: () -> Unit,
    modifier: Modifier,
) {
    val cpu = session.detectedPart(ComputerPart.Processor)?.product?.model ?: "CPU"
    val gpu = ComputerPart.graphicsSlots.indices.firstOrNull(session::graphicsPowered)
        ?.let { session.parts[ComputerPart.graphicsSlots[it]]?.product?.model } ?: "GPU"
    val ramGb = ComputerPart.memorySlots.mapNotNull(session::detectedPart).sumOf { it.specification.capacityGb }
    Column(
        modifier
            .widthIn(min = 170.dp, max = 220.dp)
            .clip(CardShape)
            .background(Color(0xFF0A1624).copy(alpha = 0.68f))
            .border(1.dp, AccentCyan.copy(alpha = 0.35f), CardShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GameText("PC OS", fontSize = 11, color = AccentCyan)
            Box(Modifier.size(6.dp).clip(CircleShape).background(AccentGreen))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.5f)))
        GameText(cpu, fontSize = 11, color = TextColor)
        GameText(gpu, fontSize = 10, color = MutedText)
        GameText("RAM · $ramGb GB", fontSize = 10, color = AccentGreen)
        if (usb) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    Modifier.weight(1f).clip(SmallShape).background(AccentCyan.copy(alpha = 0.16f))
                        .border(1.dp, AccentCyan.copy(alpha = 0.5f), SmallShape)
                        .clickable(role = Role.Button, onClick = onOpenHardware)
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { GameText("配置检测", fontSize = 10, color = AccentCyan) }
                Box(
                    Modifier.weight(1f).clip(SmallShape).background(Amber.copy(alpha = 0.16f))
                        .border(1.dp, Amber.copy(alpha = 0.5f), SmallShape)
                        .clickable(role = Role.Button, onClick = onOpenBenchmark)
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) { GameText("硬件跑分", fontSize = 10, color = Amber) }
            }
        }
    }
}

@Composable
private fun StartMenuTile(location: DesktopLocation, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(SmallShape)
            .background(if (enabled) WindowRow else WindowHeader)
            .border(1.dp, if (enabled) BorderHighlight.copy(alpha = 0.5f) else Border.copy(alpha = 0.3f), SmallShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FileIcon(location, Modifier.size(18.dp))
        GameText(location.title, fontSize = 11, color = if (enabled) TextColor else MutedText.copy(alpha = 0.45f))
    }
}

@Composable
private fun WindowAction(label: String, tint: Color, click: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 30.dp)
            .clip(SmallShape)
            .background(tint.copy(alpha = 0.14f))
            .border(1.dp, tint.copy(alpha = 0.48f), SmallShape)
            .clickable(role = Role.Button, onClick = click)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        GameText(label, fontSize = 12, color = tint)
    }
}

private fun capacity(session: RepairSession, disk: ComputerPart) =
    "${session.parts.getValue(disk).specification.capacityGb} GB"

@Composable
private fun DriveRow(location: DesktopLocation, detail: String, usedFraction: Float, barColor: Color, click: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(SmallShape)
            .background(WindowRow)
            .border(1.dp, Border.copy(alpha = 0.7f), SmallShape)
            .clickable(role = Role.Button, onClick = click)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileIcon(location, Modifier.size(28.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GameText(location.title, fontSize = 13)
                GameText(detail, fontSize = 11, color = barColor)
            }
            Box(Modifier.fillMaxWidth().height(5.dp).clip(SmallShape).background(WindowHeader)) {
                Box(Modifier.fillMaxWidth(usedFraction).fillMaxHeight().background(barColor))
            }
        }
    }
}

@Composable
private fun FileRow(location: DesktopLocation?, detail: String = "", name: String = location?.title.orEmpty(), click: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(SmallShape)
            .background(WindowRow)
            .border(1.dp, Border.copy(alpha = 0.65f), SmallShape)
            .clickable(role = Role.Button, onClick = click)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileIcon(location, Modifier.size(24.dp))
        GameText(name, Modifier.weight(1f), fontSize = 13)
        if (detail.isNotEmpty()) {
            Box(Modifier.clip(SmallShape).background(WindowHeader).padding(horizontal = 6.dp, vertical = 2.dp)) {
                GameText(detail, fontSize = 10, color = AccentCyan)
            }
        }
    }
}

@Composable
private fun HardwareReport(session: RepairSession) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.width(4.dp).height(16.dp).clip(SmallShape).background(WindowAccent))
        GameText("系统摘要", fontSize = 15, color = WindowAccent)
    }
    for ((label, value) in session.hardwareReport()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(SmallShape)
                .background(WindowRow)
                .border(1.dp, Border.copy(alpha = 0.65f), SmallShape)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(16.dp).clip(SmallShape).background(AccentCyan.copy(alpha = 0.7f)))
            GameText(label, Modifier.weight(.30f), fontSize = 12, color = AccentCyan)
            GameText(value, Modifier.weight(.70f), fontSize = 12, color = TextColor)
        }
    }
}

@Composable
private fun FileIcon(location: DesktopLocation?, modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 16
        fun tile(x: Int, y: Int, w: Int, h: Int, c: Color) =
            drawRect(c, Offset(x * u, y * u), Size(w * u, h * u))
        val dark = Color(0xFF101D28)
        when (location) {
            DesktopLocation.Computer -> {
                tile(1, 2, 14, 10, Color(0xFFD8E4EE))
                tile(2, 3, 12, 8, Color(0xFF1F6C99))
                tile(3, 4, 6, 3, Color(0xFF7ADCF7))
                tile(7, 12, 2, 2, MutedText)
                tile(4, 14, 8, 1, Color(0xFFD8E4EE))
            }
            DesktopLocation.Bin -> {
                tile(4, 4, 8, 10, Color(0xFFC3D1DD))
                tile(3, 3, 10, 2, Color.White)
                tile(6, 2, 4, 1, MutedText)
                tile(6, 7, 1, 5, dark)
                tile(9, 7, 1, 5, dark)
            }
            DesktopLocation.Usb -> {
                tile(3, 5, 10, 7, Color(0xFF28485E))
                tile(4, 6, 8, 5, AccentCyan)
                tile(12, 6, 3, 5, Color(0xFFE0E8F0))
                tile(13, 7, 1, 1, dark)
                tile(13, 9, 1, 1, dark)
            }
            DesktopLocation.System, DesktopLocation.Data, DesktopLocation.Extra, DesktopLocation.ExtraF, DesktopLocation.ExtraG -> {
                tile(2, 5, 12, 7, Color(0xFFC8D6E2))
                tile(3, 6, 10, 2, Color.White)
                tile(3, 10, 6, 1, dark)
                tile(11, 10, 2, 1, AccentGreen)
            }
            DesktopLocation.Hardware -> {
                tile(2, 3, 12, 10, AccentCyan)
                tile(4, 5, 8, 6, dark)
                tile(5, 7, 2, 3, AccentGreen)
                tile(9, 6, 2, 4, Amber)
            }
            DesktopLocation.Benchmark -> {
                tile(1, 2, 14, 12, AccentCyan)
                tile(2, 3, 12, 10, dark)
                tile(4, 8, 2, 4, AccentCyan)
                tile(7, 6, 2, 6, AccentGreen)
                tile(10, 4, 2, 8, Amber)
            }
            else -> {
                tile(1, 4, 6, 3, Amber)
                tile(1, 6, 14, 8, Amber)
                tile(2, 7, 12, 1, Color(0xFFFFE1B3))
            }
        }
    }
}

@Composable
private fun DesktopWallpaper() {
    Box(Modifier.fillMaxSize()) {
        Image(
            imageResource(Res.drawable.os_wallpaper),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    0f to Color(0xFF07111C).copy(alpha = 0.35f),
                    0.35f to Color.Transparent,
                    1f to Color(0xFF07111C).copy(alpha = 0.18f),
                ),
            ),
        )
    }
}
