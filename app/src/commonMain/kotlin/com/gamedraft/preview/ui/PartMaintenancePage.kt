package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private enum class MaintenanceMode(val label: String) { Repair("维修"), Merge("合并") }
private val MaintenanceGreen = AccentGreen

@Composable
internal fun PartMaintenanceScreen(
    sessionState: MutableState<RepairSession>,
    artwork: WorkbenchArtwork,
    activeStation: WorkshopStation,
    onSelectStation: (WorkshopStation) -> Unit,
    onOpenTablet: () -> Unit,
) {
    val looseParts = sessionState.value.inventory.filter { it.storedComputer == null }
    val lowDurability = looseParts.count { !it.part.working }
    Row(Modifier.fillMaxSize().background(Background)) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            // Subtle precision ESD blueprint mat background matching the main workbench
            Canvas(Modifier.matchParentSize()) {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(Color(0xFF152434), Background),
                        center = Offset(size.width * 0.45f, size.height * 0.4f),
                        radius = size.maxDimension * 0.8f,
                    ),
                )
                val step = 28.dp.toPx()
                val gridColor = AccentCyan.copy(alpha = 0.055f)
                var x = step
                while (x < size.width) {
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
                    x += step
                }
                var y = step
                while (y < size.height) {
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                    y += step
                }
            }
            PartMaintenancePage(
                sessionState = sessionState,
                artwork = artwork,
                modifier = Modifier.fillMaxSize().padding(10.dp),
            )
        }
        WorkshopControlRail(activeStation, onSelectStation, onOpenTablet) {
            Column(
                Modifier.fillMaxWidth().clip(CardShape).background(SlotBackground)
                    .border(1.dp, Border, CardShape).padding(9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(AccentCyan))
                    GameText("物品栏 ${looseParts.size} 件", fontSize = 13, color = TextColor)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (lowDurability > 0) Amber else AccentGreen))
                    GameText(
                        "耐久低于 50 · $lowDurability 件",
                        fontSize = 12,
                        color = if (lowDurability > 0) Amber else MutedText,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PartMaintenancePage(
    sessionState: MutableState<RepairSession>,
    artwork: WorkbenchArtwork,
    modifier: Modifier,
) {
    var session by sessionState
    var mode by remember { mutableStateOf(MaintenanceMode.Repair) }
    var primaryId by remember { mutableStateOf<Int?>(null) }
    var donorId by remember { mutableStateOf<Int?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    val parts = session.inventory.filter { it.storedComputer == null }
    val primary = parts.firstOrNull { it.id == primaryId }
    val donor = parts.firstOrNull { it.id == donorId }
    val unlocked = session.hasRepairBench
    val preview = if (unlocked && primary != null && donor != null) session.mergedDurability(primary, donor) else null
    val repairMode = mode == MaintenanceMode.Repair
    val chance = if (unlocked && primary != null) session.repairChance(primary) else 0.0

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(
            Modifier.weight(1.05f).fillMaxHeight().clip(CardShape)
                .background(Brush.verticalGradient(listOf(Panel, SlotBackground)))
                .border(1.dp, Border, CardShape).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                GameText("物品栏 · ${parts.size} 件", fontSize = 15)
                Box(Modifier.clip(SmallShape).background(SlotBackground).border(1.dp, Border, SmallShape).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    GameText(
                        when {
                            !unlocked -> "未解锁"
                            repairMode -> "修复 Lv.${session.repairLevel}"
                            else -> "合并 Lv.${session.mergeLevel}"
                        },
                        fontSize = 11,
                        color = if (unlocked) AccentCyan else MutedText,
                    )
                }
            }
            if (parts.isEmpty()) {
                Box(Modifier.fillMaxWidth().clip(SmallShape).background(SlotBackground).padding(12.dp)) {
                    GameText("把拆下或从仓库取出的部件放入物品栏。", fontSize = 13, color = MutedText)
                }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(parts, key = { it.id }) { item ->
                    val isPrimary = primary?.id == item.id
                    val isDonor = donor?.id == item.id
                    val enabled = when {
                        !unlocked -> false
                        repairMode -> true
                        else -> item.part.durability < 100 && (primary == null || isPrimary || session.mergedDurability(primary, item) != null)
                    }
                    val role = when {
                        isPrimary -> if (repairMode) "已选" else "主件"
                        isDonor -> "副件"
                        else -> null
                    }
                    MaintenancePartRow(item, artwork, role, enabled) {
                        feedback = null
                        when {
                            repairMode -> primaryId = item.id
                            isPrimary -> {
                                primaryId = null
                                donorId = null
                            }
                            primary == null -> {
                                primaryId = item.id
                                donorId = null
                            }
                            isDonor -> donorId = null
                            else -> donorId = item.id
                        }
                    }
                }
            }
        }

        Column(
            Modifier.weight(0.95f).fillMaxHeight().clip(CardShape)
                .background(Brush.verticalGradient(listOf(Panel, SlotBackground)))
                .border(1.dp, Border, CardShape).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().clip(CardShape).background(SlotBackground).border(1.dp, Border, CardShape).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (option in MaintenanceMode.entries) {
                    GameButton(option.label, {
                        mode = option
                        donorId = null
                        feedback = null
                    }, Modifier.weight(1f), primary = mode == option)
                }
            }
            val detailsScroll = key(mode, primaryId, donorId) { rememberScrollState() }
            Column(
                Modifier.weight(1f).fillMaxWidth().clip(CardShape).background(SlotBackground)
                    .border(1.dp, Border, CardShape).verticalScroll(detailsScroll).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                feedback?.let {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape).background(Amber.copy(alpha = 0.14f))
                            .border(1.dp, Amber.copy(alpha = 0.55f), SmallShape).padding(8.dp),
                    ) {
                        GameText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 14, color = Amber)
                    }
                }
                when {
                    !unlocked ->
                        GameText("需先在商城-工具购买修复台，解锁修复与合并能力。", fontSize = 13, color = Amber)
                    repairMode && primary == null ->
                        GameText("选择一个部件。", fontSize = 13, color = MutedText)
                    repairMode && primary != null && primary.part.durability >= 100 ->
                        GameText("耐久 100，不用维修。", fontSize = 13, color = MaintenanceGreen)
                    repairMode && primary != null && primary.part.durability < MinRepairableDurability ->
                        GameText("耐久低于 $MinRepairableDurability，无法直接维修，请使用合并功能拯救。", fontSize = 13, color = DangerRed)
                    repairMode && chance == 0.0 ->
                        GameText("当前无法维修。", fontSize = 13, color = DangerRed)
                    repairMode -> {
                        val percent = if (chance % 1 == 0.0) chance.toInt().toString() else chance.toString()
                        GameText("成功率 $percent%", fontSize = 18, color = MaintenanceGreen)
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(SmallShape).background(Panel)) {
                            Box(
                                Modifier.fillMaxWidth((chance / 100.0).toFloat().coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(AccentCyan, MaintenanceGreen))),
                            )
                        }
                    }
                    primary == null ->
                        GameText("选择一个主件。", fontSize = 13, color = MutedText)
                    preview == null ->
                        GameText("选择同型号的另一件作为副件。", fontSize = 13, color = MutedText)
                    else -> {
                        GameText("预计耐久 $preview", fontSize = 18, color = MaintenanceGreen)
                        Box(Modifier.fillMaxWidth().height(8.dp).clip(SmallShape).background(Panel)) {
                            Box(
                                Modifier.fillMaxWidth((preview / 100f).coerceIn(0f, 1f))
                                    .fillMaxHeight()
                                    .background(Brush.horizontalGradient(listOf(AccentCyan, MaintenanceGreen))),
                            )
                        }
                    }
                }
                if (!repairMode) {
                    if (primary != null) {
                        Row(Modifier.fillMaxWidth().clip(SmallShape).background(Panel).padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            GameText("主件", fontSize = 12, color = Amber)
                            GameText("耐久 ${primary.part.durability}", fontSize = 12)
                        }
                    }
                    if (donor != null) {
                        Row(Modifier.fillMaxWidth().clip(SmallShape).background(Panel).padding(6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            GameText("副件", fontSize = 12, color = AccentCyan)
                            GameText("耐久 ${donor.part.durability}", fontSize = 12)
                        }
                    }
                }
            }
            GameButton(
                if (repairMode) "开始维修" else "确认合并",
                {
                    val selected = primary ?: return@GameButton
                    val before = session
                    val next = if (repairMode) before.repairPart(selected.id)
                        else donor?.let { before.mergeParts(selected.id, it.id) } ?: before
                    if (next === before) return@GameButton
                    val durability = next.inventory.first { it.id == selected.id }.part.durability
                    session = next
                    if (repairMode) {
                        feedback = if (durability == 100) "维修成功 · 耐久 100" else "维修失败 · 耐久 0"
                    } else {
                        donorId = null
                        feedback = "合并完成 · 耐久 $durability"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                enabled = unlocked && if (repairMode) chance > 0.0 else preview != null,
            )
        }
    }
}

@Composable
private fun MaintenancePartRow(
    item: InventoryItem,
    artwork: WorkbenchArtwork,
    role: String?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = role != null
    val durabilityColor = if (item.part.working) MaintenanceGreen else DangerRed
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp)
            .clip(SmallShape)
            .background(if (active) Color(0xFF2C241A) else PanelElevated.copy(alpha = if (enabled) 1f else 0.45f))
            .border(1.dp, if (active) Amber else Border, SmallShape)
            .semantics { selected = active }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp, 32.dp).clip(SmallShape).background(SlotBackground),
            contentAlignment = Alignment.Center,
        ) {
            PartThumbnail(artwork, item.type, item.part.product, Modifier.size(width = 40.dp, height = 26.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val name = if (item.type == ComputerPart.SidePanel) item.label else item.part.product?.shopName ?: item.label
            GameText(name, fontSize = 12, color = if (enabled) TextColor else MutedText)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GameText("耐久 ${item.part.durability}", fontSize = 11, color = if (enabled) durabilityColor else MutedText)
                Box(Modifier.weight(1f).height(4.dp).clip(SmallShape).background(SlotBackground)) {
                    Box(
                        Modifier.fillMaxWidth((item.part.durability / 100f).coerceIn(0f, 1f))
                            .fillMaxHeight().background(if (enabled) durabilityColor else MutedText.copy(alpha = 0.4f)),
                    )
                }
            }
        }
        if (role != null) {
            Box(
                Modifier.clip(SmallShape).background(Amber.copy(alpha = 0.18f))
                    .border(1.dp, Amber.copy(alpha = 0.65f), SmallShape).padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                GameText(role, fontSize = 11, color = Amber)
            }
        }
    }
}
