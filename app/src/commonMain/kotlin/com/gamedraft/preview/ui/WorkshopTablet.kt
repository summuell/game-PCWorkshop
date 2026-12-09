package com.gamedraft.preview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

internal enum class TabletPage { Orders, ActiveOrders, Shop, Upgrade, Warehouse, SelfOperated }
internal enum class WarehouseSubTab { Inventory, Warehouse, Secondhand }

@Composable
internal fun WorkshopTablet(
    sessionState: MutableState<RepairSession>,
    page: TabletPage,
    onPageChanged: (TabletPage) -> Unit,
    onClose: () -> Unit,
) {
    var session by sessionState
    var category by rememberSaveable { mutableStateOf(ShopCategory.Cases) }
    var warehouseSubTab by rememberSaveable { mutableStateOf(WarehouseSubTab.Inventory) }
    var selfViewShelf by rememberSaveable { mutableStateOf(true) }
    var orderFeedback by remember { mutableStateOf<OrderEvaluation?>(null) }
    var selfFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var activeInvoice by remember { mutableStateOf<SettlementInvoice?>(null) }
    var activeGiveaway by remember { mutableStateOf<GiveawayResult?>(null) }
    var selectedTargetBench by remember { mutableStateOf<Int?>(null) }
    var selectedActiveOrderId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingAbandonOrderId by remember { mutableStateOf<Int?>(null) }
    var orderFilter by rememberSaveable { mutableStateOf<OrderDifficulty?>(null) }
    LaunchedEffect(page, session.activeBenchIndex) {
        when (page) {
            TabletPage.Orders -> session = session.ensureOrderBoard()
            TabletPage.Warehouse -> session = session.ensureSecondhandMarket()
            TabletPage.ActiveOrders -> {
                val benchOrder = session.activeOrders.firstOrNull { it.assignedBenchIndex == session.activeBenchIndex }
                if (benchOrder != null) {
                    selectedActiveOrderId = benchOrder.id
                }
            }
            else -> Unit
        }
    }
    val artwork = loadWorkbenchArtwork()
    Box(
        Modifier.fillMaxSize().padding(8.dp).clip(PillShape).background(Color(0xFF0A0F15))
            .border(2.dp, BorderHighlight.copy(alpha = 0.7f), PillShape).padding(5.dp),
    ) {
        Row(
            Modifier.fillMaxSize().clip(CardShape)
                .background(Brush.verticalGradient(listOf(Panel, Color(0xFF101822))))
                .border(1.dp, Border, CardShape)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left sidebar: title, balance, Shop/Warehouse tabs, 2-column category grid, Return button
            Column(
                Modifier.width(206.dp).fillMaxHeight()
                    .clip(CardShape).background(SlotBackground)
                    .border(1.dp, Border, CardShape)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(AccentCyan))
                        GameText("平板电脑", fontSize = 16, modifier = Modifier.semantics { heading() })
                    }
                    TabletStatusIcons()
                }
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                        .border(1.dp, (if (session.balance < 0) DangerRed else Amber).copy(alpha = 0.55f), SmallShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GameText("余额 ${yuan(session.balance)}", fontSize = 13, color = if (session.balance < 0) DangerRed else Amber)
                }
                val activeTabLabel = if (session.activeOrders.isNotEmpty()) "工单·${session.activeOrders.size}" else "工单"
                Column(
                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                        .border(1.dp, Border, SmallShape).padding(3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        TabletTabChip("接单", page == TabletPage.Orders, { onPageChanged(TabletPage.Orders) }, Modifier.weight(1f))
                        TabletTabChip(activeTabLabel, page == TabletPage.ActiveOrders, { onPageChanged(TabletPage.ActiveOrders) }, Modifier.weight(1f))
                        TabletTabChip("商城", page == TabletPage.Shop, { onPageChanged(TabletPage.Shop) }, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        TabletTabChip("自营", page == TabletPage.SelfOperated, { onPageChanged(TabletPage.SelfOperated) }, Modifier.weight(1f))
                        TabletTabChip("升级", page == TabletPage.Upgrade, { onPageChanged(TabletPage.Upgrade) }, Modifier.weight(1f))
                        TabletTabChip("仓库", page == TabletPage.Warehouse, { onPageChanged(TabletPage.Warehouse) }, Modifier.weight(1f))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
                when (page) {
                    TabletPage.Orders -> {
                        val idleCount = session.idleBenches().size
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UpgradeStatusRow("进行中", "${session.activeOrders.size} 单", if (session.activeOrders.isNotEmpty()) Amber else MutedText)
                            UpgradeStatusRow("空闲工位", "$idleCount/${session.workbenchLevel}", if (idleCount > 0) AccentGreen else DangerRed)
                            UpgradeStatusRow("已完成", "${session.completedOrders} 单", AccentGreen)
                            UpgradeStatusRow("声望", "${session.reputationStars}★ (${session.reputationXp} 经验)", Amber)
                            if (session.activeOrders.isNotEmpty()) {
                                GameButton(
                                    label = "查看工单 (${session.activeOrders.size})",
                                    onClick = { onPageChanged(TabletPage.ActiveOrders) },
                                    modifier = Modifier.fillMaxWidth(),
                                    primary = true,
                                )
                            }
                            GameButton(
                                label = "刷新委托",
                                onClick = {
                                    orderFeedback = null
                                    session = session.useFreeRefresh()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = session.freeRefreshAvailable,
                            )
                        }
                    }
                    TabletPage.ActiveOrders -> {
                        val activeList = session.activeOrders
                        val currentSelectedId = selectedActiveOrderId?.takeIf { id -> activeList.any { it.id == id } }
                            ?: activeList.firstOrNull { it.assignedBenchIndex == session.activeBenchIndex }?.id
                            ?: activeList.firstOrNull()?.id
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (activeList.isEmpty()) {
                                Box(
                                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                                        .border(1.dp, Border, SmallShape).padding(8.dp),
                                ) {
                                    GameText("当前暂无进行中工单，可前往「接单」承接新委托。", fontSize = 11, color = MutedText)
                                }
                                GameButton(
                                    label = "前往接单",
                                    onClick = { onPageChanged(TabletPage.Orders) },
                                    modifier = Modifier.fillMaxWidth(),
                                    primary = true,
                                )
                            } else {
                                for (active in activeList) {
                                    val checklist = session.buildOrderChecklist(active.id)
                                    val doneCount = checklist.count { it.discovered && it.completed }
                                    val ready = checklist.isNotEmpty() && doneCount == checklist.size
                                    val benchLabel = active.assignedBenchIndex?.let { "台${it + 1}" } ?: "未放"
                                    WarehouseViewSelectorRow(
                                        label = "$benchLabel · ${active.customerName}",
                                        count = if (ready) "可交单" else "$doneCount/${checklist.size}",
                                        selected = active.id == currentSelectedId,
                                        accent = if (ready) AccentGreen else AccentCyan,
                                        onClick = {
                                            selectedActiveOrderId = active.id
                                            orderFeedback = null
                                        },
                                    )
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.5f)))
                            UpgradeStatusRow("进行中", "${activeList.size} 单", if (activeList.isNotEmpty()) Amber else MutedText)
                            UpgradeStatusRow("已完成", "${session.completedOrders} 单", AccentGreen)
                            UpgradeStatusRow("声望", "${session.reputationStars}★ (${session.reputationXp})", Amber)
                        }
                    }
                    TabletPage.Shop -> {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            for (pair in ShopCategory.entries.chunked(2)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    for (section in pair) {
                                        TabletTabChip(
                                            label = section.label,
                                            selected = section == category,
                                            onClick = { category = section },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    TabletPage.Upgrade -> {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            UpgradeStatusRow("工作室", "Lv.${session.studioLevel}", Amber)
                            UpgradeStatusRow("声望", "${session.reputationStars}★ (${session.reputationXp})", Amber)
                            UpgradeStatusRow("工作台", "${session.workbenchLevel} 工位", Amber)
                            UpgradeStatusRow("螺丝刀", "Lv.${session.screwdriver.level}", Amber)
                            UpgradeStatusRow("功率检测", if (session.hasPowerMeter) "Lv.${session.powerMeterLevel}" else "未购", AccentCyan)
                            UpgradeStatusRow("散热检测", if (session.hasThermalMeter) "Lv.${session.thermalMeterLevel}" else "未购", AccentCyan)
                            UpgradeStatusRow("修复", if (session.hasRepairBench) "Lv.${session.repairLevel}" else "未购", AccentGreen)
                            UpgradeStatusRow("合并", if (session.hasRepairBench) "Lv.${session.mergeLevel}" else "未购", AccentGreen)
                        }
                    }
                    TabletPage.Warehouse -> {
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            WarehouseViewSelectorRow(
                                label = "物品栏",
                                count = "${session.inventory.size} 件",
                                selected = warehouseSubTab == WarehouseSubTab.Inventory,
                                accent = AccentCyan,
                                onClick = { warehouseSubTab = WarehouseSubTab.Inventory },
                            )
                            WarehouseViewSelectorRow(
                                label = "仓库",
                                count = "${session.warehouse.size} 件",
                                selected = warehouseSubTab == WarehouseSubTab.Warehouse,
                                accent = Amber,
                                onClick = { warehouseSubTab = WarehouseSubTab.Warehouse },
                            )
                            WarehouseViewSelectorRow(
                                label = "二手商店",
                                count = "${session.secondhandMarket.size} 件",
                                selected = warehouseSubTab == WarehouseSubTab.Secondhand,
                                accent = AccentGreen,
                                onClick = {
                                    session = session.ensureSecondhandMarket()
                                    warehouseSubTab = WarehouseSubTab.Secondhand
                                },
                            )
                            if (warehouseSubTab == WarehouseSubTab.Secondhand) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.5f)))
                                val playerSoldCount = session.secondhandMarket.count { it.isPlayerSold }
                                val cap = maxOf(SecondhandBaseCapacity, session.secondhandMarket.size)
                                UpgradeStatusRow("货架容量", "${session.secondhandMarket.size}/$cap", AccentCyan)
                                UpgradeStatusRow("已售可收回", "$playerSoldCount 件", if (playerSoldCount > 0) Amber else MutedText)
                                UpgradeStatusRow("刷新时机", "交单后刷新", AccentGreen)
                            }
                        }
                    }
                    TabletPage.SelfOperated -> {
                        val tier = ReputationTier.forStars(session.reputationStars)
                        val giveawayBadge = when {
                            session.reputationStars >= 5 -> "已满级"
                            session.giveawayAvailable -> "可用 1 次"
                            else -> "需交 1 单"
                        }
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            WarehouseViewSelectorRow(
                                label = "整机货架",
                                count = "${session.listedComputers.size}/${session.maxSelfSaleSlots}",
                                selected = selfViewShelf,
                                accent = AccentCyan,
                                onClick = { selfViewShelf = true; selfFeedback = null },
                            )
                            WarehouseViewSelectorRow(
                                label = "免费抽奖",
                                count = giveawayBadge,
                                selected = !selfViewShelf,
                                accent = Amber,
                                onClick = { selfViewShelf = false; selfFeedback = null },
                            )
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.5f)))
                            UpgradeStatusRow("声望星级", "${session.reputationStars}★ (${session.reputationXp})", Amber)
                            UpgradeStatusRow("自营倍率", "${tier.selfSaleBaseMultiplier}×", AccentCyan)
                            UpgradeStatusRow("客群预算", yuan(tier.selfSaleBudgetCap), AccentGreen)
                            UpgradeStatusRow("成交倍率", "${tier.selfSaleChanceMultiplier}×", AccentGreen)
                        }
                    }
                }
                GameButton("返回", onClose, Modifier.fillMaxWidth())
            }

            // Right full-height content area
            when (page) {
                TabletPage.Orders -> {
                    val orders = session.availableOrders
                    val activeList = session.activeOrders
                    val idleBenches = session.idleBenches()
                    val chosenBench = selectedTargetBench?.takeIf { idx -> idleBenches.any { it.index == idx } }
                        ?: idleBenches.firstOrNull()?.index
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(CardShape).background(SlotBackground)
                            .border(1.dp, Border, CardShape).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GameText("网络接单", fontSize = 14, color = TextColor)
                            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                                GameText("${orders.size} 单可选", fontSize = 11, color = AccentCyan)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
                        Column(
                            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (idleBenches.size > 1) {
                                Row(
                                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                                        .border(1.dp, Border, SmallShape).padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    GameText("接单放入：", fontSize = 11, color = MutedText)
                                    for (bench in idleBenches) {
                                        val isPicked = bench.index == chosenBench
                                        TabletTabChip(
                                            label = "工作台${bench.index + 1}",
                                            selected = isPicked,
                                            onClick = { selectedTargetBench = bench.index },
                                        )
                                    }
                                }
                            }
                            val filteredOrders = if (orderFilter == null) orders else orders.filter { it.difficulty == orderFilter }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TabletTabChip("全部 (${orders.size})", orderFilter == null, { orderFilter = null }, Modifier.weight(1f))
                                for (diff in OrderDifficulty.entries) {
                                    val count = orders.count { it.difficulty == diff }
                                    TabletTabChip("${diff.stars}★ ($count)", orderFilter == diff, { orderFilter = diff }, Modifier.weight(1f))
                                }
                            }
                            for (order in filteredOrders) {
                                OrderBoardCard(
                                    order = order,
                                    canAccept = chosenBench != null,
                                    isCurrent = activeList.any { it.id == order.id },
                                    onAccept = {
                                        val benchIdx = chosenBench ?: return@OrderBoardCard
                                        orderFeedback = null
                                        session = session.acceptOrder(order.id, benchIdx)
                                        selectedActiveOrderId = order.id
                                        onPageChanged(TabletPage.ActiveOrders)
                                    },
                                )
                            }
                        }
                    }
                }
                TabletPage.ActiveOrders -> {
                    val activeList = session.activeOrders
                    val selectedOrder = selectedActiveOrderId?.let { id -> activeList.firstOrNull { it.id == id } }
                        ?: activeList.firstOrNull { it.assignedBenchIndex == session.activeBenchIndex }
                        ?: activeList.firstOrNull()
                    ActiveOrderDetailPanel(
                        session = session,
                        order = selectedOrder,
                        feedback = orderFeedback,
                        onGoToOrders = { onPageChanged(TabletPage.Orders) },
                        onSwitchBench = { benchIdx ->
                            session = session.selectBench(benchIdx)
                            onClose()
                        },
                        onSubmit = { targetOrder ->
                            val (next, eval) = session.submitOrder(targetOrder.id)
                            session = next
                            orderFeedback = eval
                            if (eval.passed && eval.invoice != null) {
                                activeInvoice = eval.invoice
                            }
                        },
                        onAbandon = { targetOrder ->
                            pendingAbandonOrderId = targetOrder.id
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                TabletPage.Warehouse -> {
                    when (warehouseSubTab) {
                        WarehouseSubTab.Inventory -> {
                            StorageList(
                                title = "物品栏",
                                items = session.inventory,
                                action = "存入仓库",
                                transfer = { session = session.deposit(it) },
                                onRecycle = { session = session.sellInventoryToSecondhand(it) },
                                artwork = artwork,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        WarehouseSubTab.Warehouse -> {
                            StorageList(
                                title = "仓库",
                                items = session.warehouse,
                                action = "取出到物品栏",
                                transfer = { session = session.withdraw(it) },
                                onRecycle = { session = session.sellWarehouseToSecondhand(it) },
                                artwork = artwork,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        WarehouseSubTab.Secondhand -> {
                            SecondhandMarketPanel(
                                session = session,
                                artwork = artwork,
                                onBuy = { session = session.buySecondhand(it) },
                                onSellInventory = { session = session.sellInventoryToSecondhand(it) },
                                onSellWarehouse = { session = session.sellWarehouseToSecondhand(it) },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                }
                TabletPage.SelfOperated -> {
                    SelfOperatedContent(
                        session = session,
                        showShelf = selfViewShelf,
                        feedback = selfFeedback,
                        artwork = artwork,
                        onList = { source ->
                            val (next, err) = session.listSelfComputer(source)
                            session = next
                            selfFeedback = if (err != null) false to err else true to "整机已成功上架至货架。"
                        },
                        onUnlist = { listingId ->
                            session = session.unlistSelfComputer(listingId)
                            selfFeedback = true to "已无损下架，整机已退回物品栏。"
                        },
                        onGiveaway = { source ->
                            val (next, pair) = session.runSelfGiveaway(source)
                            val (result, err) = pair
                            session = next
                            if (err != null) {
                                selfFeedback = false to err
                            } else if (result != null) {
                                selfFeedback = null
                                activeGiveaway = result
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                TabletPage.Upgrade -> {
                    val upgrades = session.visibleUpgrades()
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(CardShape).background(SlotBackground)
                            .border(1.dp, Border, CardShape).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GameText("升级", fontSize = 14, color = TextColor)
                            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                                GameText("${upgrades.size} 件", fontSize = 11, color = AccentCyan)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (shopTool in upgrades) {
                                ShopToolRow(shopTool, session, artwork) { session = session.buyTool(shopTool) }
                            }
                        }
                    }
                }
                TabletPage.Shop -> {
                    val products = Product.entries.filter { it.category == category }
                    val itemCount = if (category == ShopCategory.Tools) ShopTool.baseTools.size else products.size
                    val scroll = key(category) { rememberScrollState() }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clip(CardShape).background(SlotBackground)
                            .border(1.dp, Border, CardShape).padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GameText(category.label, fontSize = 14, color = TextColor)
                            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                                GameText("$itemCount 件", fontSize = 11, color = AccentCyan)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (category == ShopCategory.Tools) {
                                for (shopTool in ShopTool.baseTools) {
                                    ShopToolRow(shopTool, session, artwork) { session = session.buyTool(shopTool) }
                                }
                            }
                            for (product in products) {
                                val buyPrice = session.purchasePrice(product)
                                val discountPct = session.supplyDiscountPercent
                                val affordable = session.canBuy(product)
                                val overdraft = affordable && session.balance < buyPrice
                                Row(
                                    Modifier.fillMaxWidth().clip(CardShape)
                                        .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
                                        .border(1.dp, Border, CardShape)
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        Modifier.size(84.dp, 52.dp).clip(SmallShape).background(SlotBackground)
                                            .border(1.dp, Border.copy(alpha = 0.8f), SmallShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        product.board?.let { BoardThumbnail(it, Modifier.size(76.dp, 46.dp), artwork) }
                                        if (product.caseStyle != null) CaseShopThumbnail(product, Modifier.size(76.dp, 46.dp), artwork)
                                        if (product.hasComponentArtwork || artwork.spriteFor(product) != null) {
                                            PartThumbnail(artwork, product.slot, product, Modifier.size(76.dp, 44.dp))
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        GameText(product.shopName, fontSize = 14)
                                        GameText(product.detail, fontSize = 11, color = MutedText)
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        if (discountPct > 0) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                GameText("-${discountPct}%", fontSize = 10, color = AccentGreen)
                                                GameText(yuan(buyPrice), fontSize = 14, color = Amber)
                                            }
                                            GameText("原价 ${yuan(product.price)}", fontSize = 10, color = MutedText)
                                        } else {
                                            GameText(yuan(buyPrice), fontSize = 14, color = Amber)
                                        }
                                        GameButton(
                                            when {
                                                !affordable -> "超透支上限"
                                                overdraft -> "透支购买"
                                                else -> "购买"
                                            },
                                            { session = session.buy(product) },
                                            primary = affordable,
                                            enabled = affordable,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        pendingAbandonOrderId?.let { targetId ->
            val penalty = session.calculateAbandonPenalty(targetId)
            AbandonOrderConfirmDialog(
                penalty = penalty,
                onDismiss = { pendingAbandonOrderId = null },
                onConfirm = {
                    pendingAbandonOrderId = null
                    val (next, invoice) = session.abandonOrderWithInvoice(targetId)
                    session = next
                    activeInvoice = invoice
                    orderFeedback = OrderEvaluation(false, "已放弃委托，已清空对应工位并扣除相关费用。")
                },
            )
        }
        activeInvoice?.let { invoice ->
            SettlementInvoiceDialog(
                invoice = invoice,
                onDismiss = { activeInvoice = null },
            )
        }
        activeGiveaway?.let { receipt ->
            GiveawayReceiptDialog(
                receipt = receipt,
                onDismiss = { activeGiveaway = null },
            )
        }
    }
}

@Composable
private fun VerticalScrollbarTrack(
    scrollState: ScrollState,
    accent: Color = AccentCyan,
    modifier: Modifier = Modifier,
) {
    if (scrollState.maxValue <= 0) return
    Canvas(modifier.width(4.dp).fillMaxHeight()) {
        val trackHeight = size.height
        if (trackHeight <= 0f) return@Canvas
        val total = trackHeight + scrollState.maxValue.toFloat()
        val thumbFraction = (trackHeight / total).coerceIn(0.18f, 1f)
        val thumbHeight = (trackHeight * thumbFraction).coerceAtLeast(18f)
        val scrollableSpan = (trackHeight - thumbHeight).coerceAtLeast(0f)
        val progress = (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
        val thumbTop = scrollableSpan * progress
        val radius = CornerRadius(size.width / 2f, size.width / 2f)
        drawRoundRect(
            color = Border.copy(alpha = 0.55f),
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = radius,
        )
        drawRoundRect(
            color = accent.copy(alpha = 0.85f),
            topLeft = Offset(0f, thumbTop),
            size = Size(size.width, thumbHeight),
            cornerRadius = radius,
        )
    }
}

@Composable
private fun SettlementInvoiceDialog(
    invoice: SettlementInvoice,
    onDismiss: () -> Unit,
) {
    val accent = if (invoice.isAbandon) DangerRed else AccentGreen
    val hasSelfSales = invoice.selfSales.isNotEmpty()
    val profitColor = if (invoice.netProfit >= 0) AccentGreen else DangerRed
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Color(0xC2060A0F))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val dialogMaxHeight = (maxHeight - 16.dp).coerceAtLeast(240.dp)
        val listMaxHeight = (dialogMaxHeight * 0.42f).coerceIn(78.dp, 160.dp)
        val bodyScroll = rememberScrollState()
        Column(
            Modifier
                .width(if (invoice.isAbandon) 360.dp else 540.dp)
                .heightIn(max = dialogMaxHeight)
                .clip(CardShape)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)))
                .border(1.5.dp, accent.copy(alpha = 0.85f), CardShape)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Pinned header
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText(invoice.title, fontSize = 15, color = accent)
                GameText("客户 ${invoice.customerName}", fontSize = 11, color = MutedText)
            }

            // Scrollable middle body with visible scrollbar indicator (never pushes Confirm button off screen)
            Row(
                Modifier.weight(1f, fill = false).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(
                    Modifier.weight(1f).verticalScroll(bodyScroll),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (invoice.isAbandon) {
                        val abandonScroll = rememberScrollState()
                        Row(
                            Modifier.fillMaxWidth().heightIn(max = listMaxHeight).clip(SmallShape).background(SlotBackground)
                                .border(1.dp, Border, SmallShape).padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Column(
                                Modifier.weight(1f).verticalScroll(abandonScroll),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                for (line in invoice.lines) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        GameText(line.label, fontSize = 12, color = TextColor)
                                        GameText(
                                            if (line.amount >= 0) "+${yuan(line.amount)}" else yuan(line.amount),
                                            fontSize = 12,
                                            color = if (line.amount >= 0) AccentGreen else DangerRed,
                                        )
                                    }
                                }
                            }
                            VerticalScrollbarTrack(abandonScroll, accent = DangerRed)
                        }
                        Row(
                            Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                                .border(1.dp, accent.copy(alpha = 0.6f), SmallShape).padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GameText("总计扣除", fontSize = 13, color = TextColor)
                            GameText(yuan(invoice.totalAmount), fontSize = 15, color = accent)
                        }
                    } else {
                        val expenseScroll = rememberScrollState()
                        val incomeScroll = rememberScrollState()
                        // Two-column layout: Left = Expenses (进货支出), Right = Income (客户收入)
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Left column: Expenses
                            Column(
                                Modifier.weight(1f).clip(SmallShape).background(SlotBackground)
                                    .border(1.dp, DangerRed.copy(alpha = 0.45f), SmallShape).padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                GameText("支出 · 进货成本", fontSize = 12, color = DangerRed)
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 60.dp, max = listMaxHeight),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Column(
                                        Modifier.weight(1f).verticalScroll(expenseScroll),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (invoice.expenseLines.isEmpty()) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                GameText("无进货支出", fontSize = 11, color = MutedText)
                                                GameText("¥0", fontSize = 11, color = MutedText)
                                            }
                                        } else {
                                            for (exp in invoice.expenseLines) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    GameText(exp.label, fontSize = 11, color = TextColor, modifier = Modifier.weight(1f))
                                                    GameText(
                                                        if (exp.amount > 0) "-${yuan(exp.amount)}" else "¥0",
                                                        fontSize = 11,
                                                        color = if (exp.amount > 0) DangerRed else AccentCyan,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    VerticalScrollbarTrack(expenseScroll, accent = DangerRed)
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    GameText("支出合计", fontSize = 12, color = MutedText)
                                    GameText(
                                        if (invoice.expenseTotal > 0) "-${yuan(invoice.expenseTotal)}" else "¥0",
                                        fontSize = 12,
                                        color = if (invoice.expenseTotal > 0) DangerRed else AccentCyan,
                                    )
                                }
                            }

                            // Right column: Income
                            Column(
                                Modifier.weight(1f).clip(SmallShape).background(SlotBackground)
                                    .border(1.dp, AccentGreen.copy(alpha = 0.45f), SmallShape).padding(9.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                GameText("收入 · 客户结算", fontSize = 12, color = AccentGreen)
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 60.dp, max = listMaxHeight),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Column(
                                        Modifier.weight(1f).verticalScroll(incomeScroll),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        for (line in invoice.lines) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                GameText(line.label, fontSize = 11, color = TextColor, modifier = Modifier.weight(1f))
                                                GameText("+${yuan(line.amount)}", fontSize = 11, color = AccentGreen)
                                            }
                                        }
                                        if (hasSelfSales) {
                                            Box(Modifier.fillMaxWidth().height(1.dp).background(Amber.copy(alpha = 0.45f)))
                                            GameText("自营整机成交", fontSize = 11, color = Amber)
                                            for (sale in invoice.selfSales) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    GameText(sale.name, fontSize = 10, color = TextColor, modifier = Modifier.weight(1f))
                                                    GameText("+${yuan(sale.price)}", fontSize = 11, color = Amber)
                                                }
                                            }
                                        }
                                    }
                                    VerticalScrollbarTrack(incomeScroll, accent = AccentGreen)
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.6f)))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    GameText("收入合计", fontSize = 12, color = MutedText)
                                    GameText("+${yuan(invoice.totalAmount)}", fontSize = 12, color = AccentGreen)
                                }
                            }
                        }
                        // Summary bar: Actual credit + Net Profit (收入 - 支出)
                        Column(
                            Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                                .border(1.dp, profitColor.copy(alpha = 0.65f), SmallShape)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                GameText(if (hasSelfSales) "本次总入账" else "本次入账（应收）", fontSize = 12, color = MutedText)
                                GameText("+${yuan(invoice.totalAmount)}", fontSize = 13, color = AccentCyan)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                GameText("合计盈利（收入 - 支出）", fontSize = 13, color = TextColor)
                                GameText(
                                    if (invoice.netProfit >= 0) "+${yuan(invoice.netProfit)}" else yuan(invoice.netProfit),
                                    fontSize = 15,
                                    color = profitColor,
                                )
                            }
                        }
                    }
                    if (invoice.xpEarned > 0) {
                        GameText("获得声望经验 +${invoice.xpEarned}", fontSize = 12, color = Amber)
                    }
                }
                VerticalScrollbarTrack(bodyScroll, accent = accent)
            }

            // Pinned bottom confirm button (never clipped)
            GameButton("确认", onDismiss, Modifier.fillMaxWidth(), primary = true)
        }
    }
}

@Composable
private fun GiveawayReceiptDialog(
    receipt: GiveawayResult,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xC2060A0F))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(320.dp)
                .clip(CardShape)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)))
                .border(1.5.dp, Amber.copy(alpha = 0.85f), CardShape)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GameText("活动结案单", fontSize = 15, color = Amber)
            Column(
                Modifier.fillMaxWidth().clip(SmallShape).background(SlotBackground)
                    .border(1.dp, Border, SmallShape).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                GameText("送出整机：${receipt.pcName}", fontSize = 12, color = TextColor)
                GameText("参考售价：${yuan(receipt.referencePrice)}", fontSize = 11, color = MutedText)
                if (receipt.cappedByBudget) {
                    GameText("已按当前星级客群预算上限封顶折算", fontSize = 11, color = Amber)
                }
            }
            Row(
                Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                    .border(1.dp, Amber.copy(alpha = 0.6f), SmallShape).padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("本次活动获得声望", fontSize = 13, color = TextColor)
                GameText("+${receipt.xpEarned} 经验", fontSize = 15, color = Amber)
            }
            GameButton("确认", onDismiss, Modifier.fillMaxWidth(), primary = true)
        }
    }
}

@Composable
private fun SelfOperatedContent(
    session: RepairSession,
    showShelf: Boolean,
    feedback: Pair<Boolean, String>?,
    artwork: WorkbenchArtwork,
    onList: (SelfOperatedSource) -> Unit,
    onUnlist: (Int) -> Unit,
    onGiveaway: (SelfOperatedSource) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tier = ReputationTier.forStars(session.reputationStars)
    val candidates = session.selfOperatedCandidates()
    val maxStar = session.reputationStars >= 5
    Column(
        modifier.clip(CardShape).background(SlotBackground).border(1.dp, Border, CardShape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameText(if (showShelf) "整机货架" else "店铺活动 · 免费抽奖", fontSize = 14, color = TextColor)
            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                GameText(
                    if (showShelf) "${session.listedComputers.size}/${session.maxSelfSaleSlots} 在售"
                    else if (maxStar) "声望已满级"
                    else if (session.giveawayAvailable) "活动可用"
                    else "待完成 1 单",
                    fontSize = 11,
                    color = if (showShelf) AccentCyan else if (!maxStar && session.giveawayAvailable) AccentGreen else Amber,
                )
            }
        }
        GameText(
            if (showShelf) {
                "系统自动定价，每成功交付 1 笔客户单自动独立判定成交（每次未成交下次额外 +${SelfSalePityStepPercent}% 保底加成，直至必售）；升星后在售价格与成交率实时同步。"
            } else {
                "免费送出整机不获资金，直接按基准售价折算声望（受当前星级预算上限 ${yuan(tier.selfSaleBudgetCap)} 封顶）。"
            },
            fontSize = 11,
            color = MutedText,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            feedback?.let { (ok, msg) ->
                val tone = if (ok) AccentGreen else DangerRed
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape)
                        .background(tone.copy(alpha = 0.14f))
                        .border(1.dp, tone.copy(alpha = 0.65f), SmallShape)
                        .padding(8.dp),
                ) {
                    GameText(msg, fontSize = 12, color = tone)
                }
            }
            if (!session.hasSystemUsb) {
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape)
                        .background(Amber.copy(alpha = 0.14f))
                        .border(1.dp, Amber.copy(alpha = 0.65f), SmallShape)
                        .padding(8.dp),
                ) {
                    GameText("提示：尚未购买系统 U 盘，请先在「商城 → 工具」购买系统 U 盘，装好系统并跑分后再提交自营整机。", fontSize = 11, color = Amber)
                }
            }
            if (showShelf) {
                GameText("当前在售 (${session.listedComputers.size}/${session.maxSelfSaleSlots})", fontSize = 12, color = AccentCyan)
                if (session.listedComputers.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                            .border(1.dp, Border, SmallShape).padding(10.dp),
                    ) {
                        GameText("货架暂无在售整机，可从下方选择符合条件的店主整机上架。", fontSize = 11, color = MutedText)
                    }
                } else {
                    for (listing in session.listedComputers) {
                        val pricing = session.calculateSelfOperatedPricing(listing.computer)
                        val effectiveChance = listing.effectiveSaleChance(pricing.saleChancePercent)
                        val caseProd = listing.computer.parts[ComputerPart.Chassis]?.product
                        Row(
                            Modifier.fillMaxWidth().clip(CardShape)
                                .background(Brush.horizontalGradient(listOf(Color(0xFF152A38), Panel)))
                                .border(1.dp, AccentCyan.copy(alpha = 0.55f), CardShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(64.dp, 46.dp).clip(SmallShape).background(SlotBackground)
                                    .border(1.dp, Border, SmallShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (caseProd != null) CaseShopThumbnail(caseProd, Modifier.size(58.dp, 40.dp), artwork)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                GameText(listing.computer.selfOperatedName(), fontSize = 13, color = TextColor)
                                GameText(listing.computer.selfOperatedSummary(), fontSize = 11, color = MutedText)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    GameText("售价 ${yuan(pricing.finalPrice)}", fontSize = 12, color = Amber)
                                    val chanceText = if (listing.unsoldChecks > 0) {
                                        "下次成交率 $effectiveChance%（基础 ${pricing.saleChancePercent}% + 保底 ${listing.unsoldChecks * SelfSalePityStepPercent}%）"
                                    } else {
                                        "单次成交率 $effectiveChance%"
                                    }
                                    GameText(chanceText, fontSize = 11, color = AccentGreen)
                                }
                            }
                            GameButton("无损下架", { onUnlist(listing.id) })
                        }
                    }
                }
                GameText("可提交自营主机（店主工位 / 物品栏）", fontSize = 12, color = Amber)
                if (candidates.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                            .border(1.dp, Border, SmallShape).padding(10.dp),
                    ) {
                        GameText("暂无店主整机。可在空闲工作台自组整机，完成开机验机与跑分后上架。", fontSize = 11, color = MutedText)
                    }
                } else {
                    val shelfFull = session.listedComputers.size >= session.maxSelfSaleSlots
                    for (cand in candidates) {
                        val caseProd = cand.computer.parts[ComputerPart.Chassis]?.product
                        val canSubmit = cand.error == null && !shelfFull
                        Row(
                            Modifier.fillMaxWidth().clip(CardShape)
                                .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
                                .border(1.dp, if (canSubmit) AccentGreen.copy(alpha = 0.5f) else Border, CardShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(64.dp, 46.dp).clip(SmallShape).background(SlotBackground)
                                    .border(1.dp, Border, SmallShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (caseProd != null) CaseShopThumbnail(caseProd, Modifier.size(58.dp, 40.dp), artwork)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        GameText(cand.locationLabel, fontSize = 10, color = AccentCyan)
                                    }
                                    GameText(cand.pcName, fontSize = 13, color = TextColor)
                                }
                                GameText(cand.specsSummary, fontSize = 11, color = MutedText)
                                if (cand.error != null) {
                                    GameText(cand.error, fontSize = 11, color = DangerRed)
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GameText("自动定价 ${yuan(cand.pricing.finalPrice)}", fontSize = 11, color = Amber)
                                        GameText("单次成交率 ${cand.pricing.saleChancePercent}%", fontSize = 11, color = AccentGreen)
                                    }
                                }
                            }
                            GameButton(
                                label = when {
                                    shelfFull -> "货架已满"
                                    cand.error != null -> "不可上架"
                                    else -> "上架出售"
                                },
                                onClick = { onList(cand.source) },
                                primary = canSubmit,
                                enabled = canSubmit,
                            )
                        }
                    }
                }
            } else {
                // Free giveaway mode
                if (maxStar) {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape)
                            .background(Amber.copy(alpha = 0.14f))
                            .border(1.dp, Amber.copy(alpha = 0.7f), SmallShape)
                            .padding(10.dp),
                    ) {
                        GameText("声望已满级（5★），免费抽奖赠送功能已锁定，防止误操作送出整机。", fontSize = 12, color = Amber)
                    }
                } else if (!session.giveawayAvailable) {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape)
                            .background(Panel)
                            .border(1.dp, Border, SmallShape)
                            .padding(10.dp),
                    ) {
                        GameText("暂无可用活动机会。每成功交付完成 1 笔客户订单，赠送 1 次免费抽奖机会（不叠加）。", fontSize = 12, color = MutedText)
                    }
                }
                if (candidates.isEmpty()) {
                    Box(
                        Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                            .border(1.dp, Border, SmallShape).padding(10.dp),
                    ) {
                        GameText("暂无店主整机可供抽奖赠送。", fontSize = 11, color = MutedText)
                    }
                } else {
                    for (cand in candidates) {
                        val caseProd = cand.computer.parts[ComputerPart.Chassis]?.product
                        val canGift = !maxStar && session.giveawayAvailable && cand.error == null
                        Row(
                            Modifier.fillMaxWidth().clip(CardShape)
                                .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
                                .border(1.dp, if (canGift) Amber.copy(alpha = 0.6f) else Border, CardShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                Modifier.size(64.dp, 46.dp).clip(SmallShape).background(SlotBackground)
                                    .border(1.dp, Border, SmallShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (caseProd != null) CaseShopThumbnail(caseProd, Modifier.size(58.dp, 40.dp), artwork)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                        GameText(cand.locationLabel, fontSize = 10, color = AccentCyan)
                                    }
                                    GameText(cand.pcName, fontSize = 13, color = TextColor)
                                }
                                GameText(cand.specsSummary, fontSize = 11, color = MutedText)
                                if (cand.error != null) {
                                    GameText(cand.error, fontSize = 11, color = DangerRed)
                                } else {
                                    val capHint = if (cand.pricing.giveawayCappedByBudget) "（已按预算上限封顶）" else ""
                                    GameText(
                                        "预计获得 +${cand.pricing.giveawayXp} 声望$capHint",
                                        fontSize = 11,
                                        color = Amber,
                                    )
                                }
                            }
                            GameButton(
                                label = when {
                                    maxStar -> "声望已满级"
                                    !session.giveawayAvailable -> "需先交1单"
                                    cand.error != null -> "不可赠送"
                                    else -> "免费赠送"
                                },
                                onClick = { onGiveaway(cand.source) },
                                primary = canGift,
                                enabled = canGift,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AbandonOrderConfirmDialog(
    penalty: AbandonPenalty,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB8060A0F))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(300.dp)
                .clip(CardShape)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)))
                .border(1.5.dp, DangerRed.copy(alpha = 0.8f), CardShape)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GameText("确认放弃委托", fontSize = 15, color = DangerRed)
            Column(
                Modifier.fillMaxWidth().clip(SmallShape).background(SlotBackground)
                    .border(1.dp, Border, SmallShape).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (line in penalty.confirmationLines) {
                    GameText(line, fontSize = 13, color = Amber)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GameButton("取消", onDismiss, Modifier.weight(1f))
                GameButton("确认放弃", onConfirm, Modifier.weight(1f), primary = true)
            }
        }
    }
}

@Composable
private fun UpgradeStatusRow(label: String, value: String, valueColor: Color) {
    Row(
        Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
            .border(1.dp, Border, SmallShape).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GameText(label, fontSize = 11, color = MutedText)
        GameText(value, fontSize = 11, color = valueColor)
    }
}

@Composable
private fun ActiveOrderDetailPanel(
    session: RepairSession,
    order: WorkshopOrder?,
    feedback: OrderEvaluation?,
    onGoToOrders: () -> Unit,
    onSwitchBench: (Int) -> Unit,
    onSubmit: (WorkshopOrder) -> Unit,
    onAbandon: (WorkshopOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.clip(CardShape).background(SlotBackground)
            .border(1.dp, Border, CardShape).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (order == null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("工单管理", fontSize = 14, color = TextColor)
                Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                    GameText("0 单进行中", fontSize = 11, color = MutedText)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
            feedback?.let { eval ->
                val tone = if (eval.passed) AccentGreen else DangerRed
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape)
                        .background(tone.copy(alpha = 0.14f))
                        .border(1.dp, tone.copy(alpha = 0.65f), SmallShape)
                        .padding(8.dp),
                ) {
                    GameText(eval.feedback, fontSize = 12, color = tone)
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().clip(CardShape).background(Panel)
                    .border(1.dp, Border, CardShape).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GameText("当前没有进行中的维修工单", fontSize = 14, color = TextColor)
                    GameText("前往「接单」页面承接客户委托后，可在此查看完整委托说明与逐项排查进度。", fontSize = 12, color = MutedText)
                    GameButton("前往接单", onGoToOrders, primary = true)
                }
            }
            return
        }

        val checklist = session.buildOrderChecklist(order.id)
        val completedCount = checklist.count { it.discovered && it.completed }
        val unknownCount = checklist.count { !it.discovered }
        val allReady = checklist.isNotEmpty() && completedCount == checklist.size
        val diffColor = when (order.difficulty) {
            OrderDifficulty.Easy -> AccentGreen
            OrderDifficulty.Medium -> AccentCyan
            OrderDifficulty.Hard -> Amber
        }

        // Top order header bar
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.clip(SmallShape).background(Amber).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    val benchTag = order.assignedBenchIndex?.let { "工作台${it + 1}" } ?: "未分配"
                    GameText(benchTag, fontSize = 10, color = DarkInk)
                }
                Box(
                    Modifier.clip(SmallShape)
                        .background(diffColor.copy(alpha = 0.18f))
                        .border(1.dp, diffColor.copy(alpha = 0.6f), SmallShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    GameText(order.difficulty.label, fontSize = 10, color = diffColor)
                }
                Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    GameText(order.kind.label, fontSize = 10, color = AccentCyan)
                }
                GameText(order.title, fontSize = 13, color = TextColor)
            }
            val badgeTone = if (allReady) AccentGreen else if (unknownCount > 0) Amber else AccentCyan
            val badgeText = when {
                allReady -> "全部达标 · 可交单"
                unknownCount > 0 -> "已完成 $completedCount/${checklist.size} · $unknownCount 待排查"
                else -> "已完成 $completedCount/${checklist.size}"
            }
            Box(
                Modifier.clip(SmallShape)
                    .background(badgeTone.copy(alpha = 0.16f))
                    .border(1.dp, badgeTone.copy(alpha = 0.65f), SmallShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                GameText(badgeText, fontSize = 11, color = badgeTone)
            }
        }

        // Customer description card
        Column(
            Modifier.fillMaxWidth().clip(CardShape)
                .background(Brush.horizontalGradient(listOf(Color(0xFF232018), Panel)))
                .border(1.dp, Amber.copy(alpha = 0.45f), CardShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("委托说明 · 客户 ${order.customerName}", fontSize = 11, color = Amber)
                GameText("工单 #${order.id}", fontSize = 10, color = MutedText)
            }
            GameText(order.description, fontSize = 12, color = TextColor)
        }

        // Car-Mechanic-Simulator-style task & diagnosis checklist
        Column(
            Modifier.weight(1f).fillMaxWidth().clip(CardShape)
                .background(Panel)
                .border(1.dp, if (allReady) AccentGreen.copy(alpha = 0.6f) else Border, CardShape)
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("排查与维修清单", fontSize = 12, color = AccentCyan)
                GameText("「？？？」需拆检部件或开机检测仪器后显现", fontSize = 10, color = MutedText)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                for (item in checklist) {
                    OrderChecklistRow(item)
                }
            }
        }

        feedback?.let { eval ->
            val tone = if (eval.passed) AccentGreen else DangerRed
            Box(
                Modifier.fillMaxWidth().clip(SmallShape)
                    .background(tone.copy(alpha = 0.14f))
                    .border(1.dp, tone.copy(alpha = 0.65f), SmallShape)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                GameText(eval.feedback, fontSize = 11, color = tone)
            }
        }

        // Pinned bottom action bar
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val benchIdx = order.assignedBenchIndex
            if (benchIdx != null && benchIdx != session.activeBenchIndex) {
                GameButton("切至工作台${benchIdx + 1}", { onSwitchBench(benchIdx) })
            }
            GameButton(
                label = if (allReady) "提交验收（全部就绪）" else "提交验收",
                onClick = { onSubmit(order) },
                modifier = Modifier.weight(1f),
                primary = true,
            )
            GameButton("放弃委托", { onAbandon(order) })
        }
    }
}

@Composable
private fun OrderChecklistRow(item: OrderChecklistItem) {
    val isUnknown = !item.discovered
    val isDone = item.discovered && item.completed
    val isAlert = item.discovered && !isDone && item.category == "异常"
    val rowBg = when {
        isDone -> AccentGreen.copy(alpha = 0.08f)
        isAlert -> DangerRed.copy(alpha = 0.10f)
        isUnknown -> Color(0xFF1E1B14)
        else -> SlotBackground
    }
    val rowBorder = when {
        isDone -> AccentGreen.copy(alpha = 0.45f)
        isAlert -> DangerRed.copy(alpha = 0.55f)
        isUnknown -> Amber.copy(alpha = 0.35f)
        else -> Border.copy(alpha = 0.7f)
    }
    val badgeBg = when {
        isDone -> AccentGreen
        isAlert -> DangerRed.copy(alpha = 0.25f)
        isUnknown -> Amber.copy(alpha = 0.18f)
        else -> PanelElevated
    }
    val badgeBorder = when {
        isDone -> AccentGreen
        isAlert -> DangerRed
        isUnknown -> Amber.copy(alpha = 0.7f)
        else -> AccentCyan.copy(alpha = 0.6f)
    }
    val textColor = when {
        isDone -> AccentGreen
        isAlert -> DangerRed
        isUnknown -> Amber
        else -> TextColor
    }
    val tagText = when {
        isDone -> "已完成"
        isUnknown -> "待排查"
        else -> item.category.ifBlank { "待处理" }
    }
    val tagColor = when {
        isDone -> AccentGreen
        isAlert -> DangerRed
        isUnknown -> Amber
        else -> AccentCyan
    }

    Row(
        Modifier.fillMaxWidth().clip(SmallShape)
            .background(rowBg)
            .border(1.dp, rowBorder, SmallShape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.size(18.dp).clip(SmallShape)
                .background(badgeBg)
                .border(1.dp, badgeBorder, SmallShape),
            contentAlignment = Alignment.Center,
        ) {
            GameText(
                text = when {
                    isDone -> "✓"
                    isUnknown -> "?"
                    isAlert -> "!"
                    else -> ""
                },
                fontSize = 11,
                color = if (isDone) DarkInk else tagColor,
            )
        }
        GameText(
            text = item.displayText,
            modifier = Modifier.weight(1f),
            fontSize = 12,
            color = textColor,
            textDecoration = if (isDone) TextDecoration.LineThrough else null,
        )
        Box(
            Modifier.clip(SmallShape)
                .background(tagColor.copy(alpha = 0.14f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        ) {
            GameText(tagText, fontSize = 10, color = tagColor)
        }
    }
}

@Composable
private fun OrderBoardCard(
    order: WorkshopOrder,
    canAccept: Boolean,
    isCurrent: Boolean,
    onAccept: () -> Unit,
) {
    val diffColor = when (order.difficulty) {
        OrderDifficulty.Easy -> AccentGreen
        OrderDifficulty.Medium -> AccentCyan
        OrderDifficulty.Hard -> Amber
    }
    Column(
        Modifier.fillMaxWidth().clip(CardShape)
            .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
            .border(1.dp, if (isCurrent) Amber else Border, CardShape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(SmallShape)
                        .background(diffColor.copy(alpha = 0.18f))
                        .border(1.dp, diffColor.copy(alpha = 0.6f), SmallShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    GameText(order.difficulty.label, fontSize = 10, color = diffColor)
                }
                Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    GameText(order.kind.label, fontSize = 10, color = MutedText)
                }
                GameText(order.title, fontSize = 13, color = TextColor)
            }
            GameText("完工核价", fontSize = 11, color = MutedText)
        }
        GameText("客户 ${order.customerName}：${order.description}", fontSize = 12, color = MutedText)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            GameButton(
                label = when {
                    isCurrent -> "已接单"
                    canAccept -> "接单"
                    else -> "无空闲工位"
                },
                onClick = onAccept,
                primary = canAccept,
                enabled = canAccept,
            )
        }
    }
}

@Composable
private fun ShopToolRow(
    shopTool: ShopTool,
    session: RepairSession,
    artwork: WorkbenchArtwork,
    onBuy: () -> Unit,
) {
    val alreadyOwnedOrMaxed = when {
        shopTool.unlocksSystemUsb -> session.hasSystemUsb
        shopTool.unlocksRepairBench -> session.hasRepairBench
        shopTool.studioTier != null -> session.studioLevel >= shopTool.studioTier.level
        shopTool.reputationTier != null -> session.reputationStars >= shopTool.reputationTier.stars
        shopTool.workbenchTier != null -> session.workbenchLevel >= shopTool.workbenchTier.level
        shopTool.supplyTier != null -> session.supplyChannelLevel >= shopTool.supplyTier.level
        shopTool.driverTier != null -> session.screwdriver.level >= shopTool.driverTier.level
        shopTool.powerMeterTier != null -> session.powerMeterLevel >= shopTool.powerMeterTier.level
        shopTool.thermalMeterTier != null -> session.thermalMeterLevel >= shopTool.thermalMeterTier.level
        shopTool.repairTier != null -> session.repairLevel >= shopTool.repairTier.level
        shopTool.mergeTier != null -> session.mergeLevel >= shopTool.mergeTier.level
        else -> false
    }
    val lockedByBench = (shopTool.repairTier != null || shopTool.mergeTier != null) && !session.hasRepairBench
    val lockedByStudio = !alreadyOwnedOrMaxed && !lockedByBench &&
        shopTool.isUpgrade && shopTool.studioTier == null && session.studioLevel < shopTool.requiredStudioLevel
    val lockedByXp = !alreadyOwnedOrMaxed && !lockedByStudio &&
        shopTool.reputationTier != null && session.reputationXp < shopTool.reputationTier.requiredXp
    val dimmed = lockedByBench || lockedByStudio || lockedByXp
    val canBuy = session.canBuyTool(shopTool)
    val buttonLabel = when {
        lockedByBench -> "需修复台"
        lockedByStudio -> "需工作室 L${shopTool.requiredStudioLevel}"
        lockedByXp -> "需 ${shopTool.reputationTier?.requiredXp} 经验"
        shopTool == ShopTool.ThermalPaste && session.pasteUsesRemaining > 0 -> "余 ${session.pasteUsesRemaining} 次"
        alreadyOwnedOrMaxed -> if (shopTool.isUpgrade) "已满级" else "已购"
        shopTool.isUpgrade && session.balance < shopTool.price -> "余额不足"
        !shopTool.isUpgrade && !canBuy -> "超透支上限"
        !shopTool.isUpgrade && session.balance < shopTool.price -> "透支购买"
        shopTool.isUpgrade -> "升级"
        else -> "购买"
    }
    val rowBg = if (dimmed) {
        Brush.horizontalGradient(listOf(Color(0xFF181E26), Color(0xFF12171D)))
    } else {
        Brush.horizontalGradient(listOf(PanelElevated, Panel))
    }
    Row(
        Modifier.fillMaxWidth().clip(CardShape)
            .background(rowBg)
            .border(1.dp, if (dimmed) Border.copy(alpha = 0.5f) else Border, CardShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(84.dp, 52.dp).clip(SmallShape).background(SlotBackground)
                .border(1.dp, Border.copy(alpha = 0.8f), SmallShape),
            contentAlignment = Alignment.Center,
        ) {
            when {
                shopTool.studioTier != null -> StudioUpgradeThumbnail(Modifier.size(44.dp))
                shopTool.reputationTier != null -> ReputationStarThumbnail(Modifier.size(44.dp))
                shopTool.workbenchTier != null -> WorkbenchUpgradeThumbnail(Modifier.size(44.dp))
                shopTool.supplyTier != null -> StudioUpgradeThumbnail(Modifier.size(44.dp))
                shopTool.driverTier != null -> ScrewdriverTierThumbnail(shopTool.driverTier, artwork, Modifier.size(44.dp))
                shopTool == ShopTool.ThermalPaste -> PasteThumbnail(Modifier.size(42.dp))
                shopTool.unlocksSystemUsb -> SystemUsbThumbnail(Modifier.size(42.dp))
                shopTool.unlocksRepairBench -> RepairBenchThumbnail(Modifier.size(42.dp))
                shopTool.repairTier != null -> RepairUpgradeThumbnail(Modifier.size(42.dp))
                shopTool.mergeTier != null -> MergeUpgradeThumbnail(Modifier.size(42.dp))
                shopTool.powerMeterTier != null -> PowerMeterThumbnail(Modifier.size(42.dp))
                else -> ThermalMeterThumbnail(Modifier.size(42.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            GameText(shopTool.shopName, fontSize = 14, color = if (dimmed) MutedText else TextColor)
            GameText(
                when {
                    lockedByBench -> "需先在商城购买修复台解锁"
                    lockedByStudio -> "需先升级工作室至 Lv.${shopTool.requiredStudioLevel}"
                    lockedByXp -> "当前声望经验 ${session.reputationXp}/${shopTool.reputationTier?.requiredXp}"
                    else -> shopTool.detail
                },
                fontSize = 11,
                color = MutedText,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            GameText(yuan(shopTool.price), fontSize = 14, color = if (dimmed) MutedText else Amber)
            GameButton(buttonLabel, onBuy, primary = canBuy, enabled = canBuy)
        }
    }
}

@Composable
private fun TabletTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (selected) {
        Brush.verticalGradient(listOf(Color(0xFFFFD08A), Amber))
    } else {
        Brush.verticalGradient(listOf(PanelElevated, Panel))
    }
    val borderColor = if (selected) Color(0xFFFFD9A0) else Border
    Box(
        modifier
            .clip(SmallShape)
            .background(background)
            .border(1.dp, borderColor, SmallShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        GameText(
            label,
            fontSize = 11,
            color = if (selected) DarkInk else TextColor,
        )
    }
}

@Composable
private fun TabletStatusIcons() {
    Canvas(Modifier.width(34.dp).height(14.dp)) {
        // Subtle pixel signal bars + battery icon
        for (i in 0..2) {
            val h = 4.dp.toPx() + i * 3.dp.toPx()
            drawRect(AccentCyan, Offset(i * 4.dp.toPx(), size.height - h), Size(2.5.dp.toPx(), h))
        }
        val bx = 16.dp.toPx()
        drawRect(BorderHighlight, Offset(bx, 2.dp.toPx()), Size(15.dp.toPx(), 10.dp.toPx()))
        drawRect(SlotBackground, Offset(bx + 1.5.dp.toPx(), 3.5.dp.toPx()), Size(12.dp.toPx(), 7.dp.toPx()))
        drawRect(AccentGreen, Offset(bx + 2.5.dp.toPx(), 4.5.dp.toPx()), Size(9.dp.toPx(), 5.dp.toPx()))
        drawRect(BorderHighlight, Offset(bx + 15.dp.toPx(), 5.dp.toPx()), Size(2.dp.toPx(), 4.dp.toPx()))
    }
}

@Composable
private fun WarehouseViewSelectorRow(
    label: String,
    count: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val background = if (selected) {
        Brush.verticalGradient(listOf(Color(0xFFFFD08A), Amber))
    } else {
        Brush.verticalGradient(listOf(PanelElevated, Panel))
    }
    Row(
        Modifier.fillMaxWidth().clip(SmallShape).background(background)
            .border(1.dp, if (selected) Color(0xFFFFD9A0) else Border, SmallShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GameText(label, fontSize = 13, color = if (selected) DarkInk else TextColor)
        GameText(count, fontSize = 12, color = if (selected) DarkInk else accent)
    }
}

@Composable
private fun StorageList(
    title: String,
    items: List<InventoryItem>,
    action: String,
    transfer: (Int) -> Unit,
    onRecycle: (Int) -> Unit,
    artwork: WorkbenchArtwork,
    modifier: Modifier,
) {
    Column(
        modifier.clip(CardShape).background(SlotBackground).border(1.dp, Border, CardShape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            GameText(title, fontSize = 14, color = TextColor)
            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                GameText("${items.size} 件", fontSize = 11, color = AccentCyan)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))
        val sortedItems = items.sortedWith(
            compareBy<InventoryItem>({ it.type.inventoryOrder }, { it.part.product?.price ?: 0 }, { it.id }),
        )
        if (sortedItems.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                    .border(1.dp, Border, SmallShape).padding(14.dp),
            ) {
                GameText(if (title == "物品栏") "物品栏暂无部件。" else "仓库暂无存放部件。", fontSize = 12, color = MutedText)
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in sortedItems) key(item.id) {
                val build = item.storedComputer
                Row(
                    Modifier.fillMaxWidth().clip(CardShape)
                        .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
                        .border(1.dp, Border, CardShape)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(72.dp, 44.dp).clip(SmallShape).background(SlotBackground)
                            .border(1.dp, Border.copy(alpha = 0.8f), SmallShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        PartThumbnail(artwork, item.type, item.part.product, Modifier.size(64.dp, 38.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        GameText(
                            if (build != null) item.label
                            else if (item.type == ComputerPart.SidePanel) item.label
                            else item.part.product?.shopName ?: item.label,
                            fontSize = 14,
                        )
                        if (build != null) {
                            GameText("已收纳 · ${build.parts.size - 1} 件", fontSize = 11, color = Amber)
                        } else if (item.type.hasDurability) {
                            val durColor = if (item.part.working) AccentGreen else DangerRed
                            Row(
                                Modifier.fillMaxWidth(0.75f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GameText("耐久 ${item.part.durability}", fontSize = 11, color = durColor)
                                Box(Modifier.weight(1f).height(5.dp).clip(SmallShape).background(SlotBackground)) {
                                    Box(
                                        Modifier.fillMaxWidth((item.part.durability / 100f).coerceIn(0f, 1f))
                                            .fillMaxHeight().background(durColor),
                                    )
                                }
                            }
                        } else {
                            GameText(item.type.label, fontSize = 11, color = MutedText)
                        }
                    }
                    val recycleValue = item.recyclePrice()
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (recycleValue != null) {
                            GameButton(
                                label = if (recycleValue == 0) "二手处理 ¥0" else "二手出售 ${yuan(recycleValue)}",
                                onClick = { onRecycle(item.id) },
                            )
                        }
                        GameButton(action, { transfer(item.id) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SecondhandMarketPanel(
    session: RepairSession,
    artwork: WorkbenchArtwork,
    onBuy: (Int) -> Unit,
    onSellInventory: (Int) -> Unit,
    onSellWarehouse: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showBuyShelf by rememberSaveable { mutableStateOf(true) }
    val market = session.secondhandMarket
    val playerSoldCount = market.count { it.isPlayerSold }
    val displayCap = maxOf(SecondhandBaseCapacity, market.size)

    val sellables = buildList {
        for (item in session.inventory) {
            val price = item.secondhandSellPrice() ?: continue
            add(Triple(item, true, price))
        }
        for (item in session.warehouse) {
            val price = item.secondhandSellPrice() ?: continue
            add(Triple(item, false, price))
        }
    }.sortedWith(
        compareBy<Triple<InventoryItem, Boolean, Int>>(
            { it.first.type.inventoryOrder },
            { -(it.third) },
            { it.first.id },
        ),
    )

    Column(
        modifier.clip(CardShape).background(SlotBackground).border(1.dp, Border, CardShape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameText("二手商店", fontSize = 14, color = TextColor)
            Box(Modifier.clip(SmallShape).background(PanelElevated).padding(horizontal = 7.dp, vertical = 2.dp)) {
                val capBadge = if (playerSoldCount > 0) {
                    "${market.size}/$displayCap 件（含自售 $playerSoldCount）"
                } else {
                    "${market.size}/$SecondhandBaseCapacity 件"
                }
                GameText(capBadge, fontSize = 11, color = if (playerSoldCount > 0) Amber else AccentCyan)
            }
        }
        GameText(
            "每次交单后随机刷新 20 件二手配件（涵盖主板/CPU/散热/内存/显卡/硬盘/电源各品类高价后半段，耐久 0~80）；买卖同价（新品原价×耐久%×25%），不享任何升级；出售任意单件均暂存货架可原价收回，下次交单后清空。",
            fontSize = 10,
            color = MutedText,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TabletTabChip("二手货架 (${market.size})", showBuyShelf, { showBuyShelf = true }, Modifier.weight(1f))
            TabletTabChip("出售手中件 (${sellables.size})", !showBuyShelf, { showBuyShelf = false }, Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))

        if (showBuyShelf) {
            val sortedMarket = market.sortedWith(
                compareBy<SecondhandListing>(
                    { !it.isPlayerSold },
                    { it.type.inventoryOrder },
                    { -(it.product?.price ?: 0) },
                    { -it.part.durability },
                    { it.id },
                ),
            )
            if (sortedMarket.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                        .border(1.dp, Border, SmallShape).padding(14.dp),
                ) {
                    GameText("当前二手货架已清空，完成下一笔客户委托后将重新刷新 20 件二手物品。", fontSize = 12, color = MutedText)
                }
            } else {
                val listScroll = rememberScrollState()
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Column(
                        Modifier.weight(1f).verticalScroll(listScroll),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (listing in sortedMarket) key(listing.id) {
                            val prod = listing.product
                            val price = listing.price
                            val affordable = session.canBuySecondhand(listing.id)
                            val overdraft = affordable && session.balance < price
                            val durColor = when {
                                listing.part.durability >= 50 -> AccentGreen
                                listing.part.durability >= 20 -> Amber
                                else -> DangerRed
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(CardShape)
                                    .background(
                                        if (listing.isPlayerSold) {
                                            Brush.horizontalGradient(listOf(Color(0xFF292416), Panel))
                                        } else {
                                            Brush.horizontalGradient(listOf(PanelElevated, Panel))
                                        },
                                    )
                                    .border(
                                        1.dp,
                                        if (listing.isPlayerSold) Amber.copy(alpha = 0.65f) else Border,
                                        CardShape,
                                    )
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier.size(72.dp, 44.dp).clip(SmallShape).background(SlotBackground)
                                        .border(1.dp, Border.copy(alpha = 0.8f), SmallShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (prod?.board != null) {
                                        BoardThumbnail(prod.board, Modifier.size(64.dp, 38.dp), artwork)
                                    } else if (prod?.caseStyle != null) {
                                        CaseShopThumbnail(prod, Modifier.size(64.dp, 38.dp), artwork)
                                    } else {
                                        PartThumbnail(artwork, listing.type, prod, Modifier.size(64.dp, 38.dp))
                                    }
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (listing.isPlayerSold) {
                                            Box(
                                                Modifier.clip(SmallShape)
                                                    .background(Amber.copy(alpha = 0.22f))
                                                    .border(1.dp, Amber.copy(alpha = 0.7f), SmallShape)
                                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                                            ) {
                                                GameText("已售可收回", fontSize = 9, color = Amber)
                                            }
                                        }
                                        GameText(prod?.shopName ?: listing.type.label, fontSize = 13)
                                    }
                                    if (listing.type.hasDurability) {
                                        Row(
                                            Modifier.fillMaxWidth(0.8f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            GameText("耐久 ${listing.part.durability}", fontSize = 11, color = durColor)
                                            Box(Modifier.weight(1f).height(5.dp).clip(SmallShape).background(SlotBackground)) {
                                                Box(
                                                    Modifier.fillMaxWidth((listing.part.durability / 100f).coerceIn(0f, 1f))
                                                        .fillMaxHeight().background(durColor),
                                                )
                                            }
                                        }
                                    } else {
                                        GameText("${listing.type.label} · 完好", fontSize = 11, color = MutedText)
                                    }
                                    if (prod != null) {
                                        GameText("新品原价 ${yuan(prod.price)}", fontSize = 10, color = MutedText)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    GameText(yuan(price), fontSize = 14, color = Amber)
                                    GameButton(
                                        label = when {
                                            !affordable -> "超透支上限"
                                            listing.isPlayerSold -> "原价收回"
                                            overdraft -> "透支购买"
                                            else -> "购买"
                                        },
                                        onClick = { onBuy(listing.id) },
                                        primary = affordable,
                                        enabled = affordable,
                                    )
                                }
                            }
                        }
                    }
                    VerticalScrollbarTrack(listScroll, accent = AccentCyan)
                }
            }
        } else {
            if (sellables.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().clip(SmallShape).background(Panel)
                        .border(1.dp, Border, SmallShape).padding(14.dp),
                ) {
                    GameText("物品栏与仓库中暂无可出售的单件硬件。", fontSize = 12, color = MutedText)
                }
            } else {
                val sellScroll = rememberScrollState()
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Column(
                        Modifier.weight(1f).verticalScroll(sellScroll),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for ((item, fromInventory, sellPrice) in sellables) key(if (fromInventory) "inv_${item.id}" else "wh_${item.id}") {
                            val prod = item.part.product
                            val durColor = if (item.part.working) AccentGreen else DangerRed
                            Row(
                                Modifier.fillMaxWidth().clip(CardShape)
                                    .background(Brush.horizontalGradient(listOf(PanelElevated, Panel)))
                                    .border(1.dp, Border, CardShape)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    Modifier.size(72.dp, 44.dp).clip(SmallShape).background(SlotBackground)
                                        .border(1.dp, Border.copy(alpha = 0.8f), SmallShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    PartThumbnail(artwork, item.type, prod, Modifier.size(64.dp, 38.dp))
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 5.dp, vertical = 1.dp)) {
                                            GameText(
                                                if (fromInventory) "物品栏" else "仓库",
                                                fontSize = 9,
                                                color = if (fromInventory) AccentCyan else Amber,
                                            )
                                        }
                                        GameText(prod?.shopName ?: item.label, fontSize = 13)
                                    }
                                    if (item.type.hasDurability) {
                                        GameText("耐久 ${item.part.durability}", fontSize = 11, color = durColor)
                                    } else {
                                        GameText(item.type.label, fontSize = 11, color = MutedText)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    GameText(yuan(sellPrice), fontSize = 14, color = AccentGreen)
                                    GameButton(
                                        label = if (sellPrice == 0) "处理 ¥0" else "出售 ${yuan(sellPrice)}",
                                        onClick = {
                                            if (fromInventory) onSellInventory(item.id) else onSellWarehouse(item.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    VerticalScrollbarTrack(sellScroll, accent = AccentGreen)
                }
            }
        }
    }
}
