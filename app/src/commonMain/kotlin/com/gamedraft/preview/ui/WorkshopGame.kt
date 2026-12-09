package com.gamedraft.preview

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamedraft.preview.resources.Res
import com.gamedraft.preview.resources.screen_labels
import com.gamedraft.preview.resources.start_bg
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.imageResource
import kotlin.math.abs

internal val Background = Color(0xFF0C1219)
internal val Panel = Color(0xFF16202B)
internal val PanelElevated = Color(0xFF1E2C3B)
internal val SlotBackground = Color(0xFF101822)
internal val Border = Color(0xFF2D4154)
internal val BorderHighlight = Color(0xFF4A6884)
internal val TextColor = Color(0xFFF3F6FA)
internal val MutedText = Color(0xFF9CB0C4)
internal val Amber = Color(0xFFFFBC6B)
internal val AccentCyan = Color(0xFF66E0F5)
internal val AccentGreen = Color(0xFF5EE0A0)
internal val DangerRed = Color(0xFFFF7A70)
internal val DarkInk = Color(0xFF18120B)
internal val CardShape = RoundedCornerShape(8.dp)
internal val SmallShape = RoundedCornerShape(6.dp)
internal val PillShape = RoundedCornerShape(10.dp)
private val GameFont = staticCompositionLocalOf<FontFamily> { FontFamily.SansSerif }

private val SessionSaver = listSaver<RepairSession, String>(
    save = { it.save() },
    restore = RepairSession::restore,
)

internal class WorkbenchPress(val target: WorkbenchHold, val point: Offset, val pointerId: PointerId) {
    private val started = kotlin.time.TimeSource.Monotonic.markNow()
    val fraction: Float get() = (started.elapsedNow().inWholeMilliseconds.toFloat() / target.durationMillis).coerceIn(0f, 1f)
    var completed by mutableStateOf(false)
        private set

    fun complete() { completed = true }
}

private data class InventoryContact(val item: InventoryItem, val id: PointerId, val start: Offset)
private data class InventoryDrag(val item: InventoryItem, val position: Offset)
private val ToolSlotSize = 56.dp
private val ToolGap = 8.dp
private val RailPadding = 8.dp
private val TabletButtonWidth = 42.dp
private val WorkbenchOrderSidebarWidth = 172.dp
private val WorkbenchSceneLeftInset = 152.dp
private enum class BenchTool { Driver, Paste }
private enum class ScrewdriverMode { Install, Remove }
internal enum class WorkshopStation(val label: String) {
    Workbench("工作台"),
    Monitor("开机检测"),
    Maintenance("维修台"),
}

@Composable
internal fun WorkshopGame(
    storage: SaveStorage,
    onExitGame: () -> Unit,
    onStartGame: () -> Unit = {},
    registerBackHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
) {
    var started by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var startMenuModal by rememberSaveable { mutableStateOf<MenuPage?>(null) }
    var exited by rememberSaveable { mutableStateOf(false) }
    var loadGeneration by remember { mutableStateOf(0) }
    val focus = remember { FocusRequester() }
    registerBackHandler((started || startMenuModal != null) && !exited) {
        if (started) menuOpen = !menuOpen else startMenuModal = null
    }
    var tabletOpen by rememberSaveable { mutableStateOf(false) }
    var tabletPage by rememberSaveable { mutableStateOf(TabletPage.Shop) }
    val sessionState = rememberSaveable(stateSaver = SessionSaver) { mutableStateOf(RepairSession()) }
    val font = FontFamily(Font(Res.font.screen_labels, FontWeight.Bold))

    CompositionLocalProvider(GameFont provides font) {
        Box(
            Modifier.fillMaxSize().background(Background),
            contentAlignment = Alignment.Center,
        ) {
            LandscapeSurface {
                LaunchedEffect(exited, menuOpen, startMenuModal) { focus.requestFocus() }
                Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
                    if (event.key != Key.Escape || exited) return@onPreviewKeyEvent false
                    if (!started) {
                        if (startMenuModal == null) return@onPreviewKeyEvent false
                        if (event.type == KeyEventType.KeyUp) startMenuModal = null
                        return@onPreviewKeyEvent true
                    }
                    if (event.type == KeyEventType.KeyUp) menuOpen = !menuOpen
                    true
                }.focusRequester(focus).focusable()) {
                    if (exited) {
                        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GameText("已退出游戏", fontSize = 24)
                            GameButton("重新进入", { exited = false })
                        }
                    } else {
                        if (started) key(loadGeneration) {
                            WorkbenchScreen(
                                sessionState = sessionState,
                                paused = menuOpen,
                                tabletOpen = tabletOpen,
                                onOpenTablet = {
                                    menuOpen = false
                                    tabletOpen = true
                                },
                                onOpenTabletPage = { targetPage ->
                                    menuOpen = false
                                    tabletPage = targetPage
                                    tabletOpen = true
                                },
                            )
                        } else StartScreen(
                            onStart = {
                                startMenuModal = null
                                onStartGame()
                                started = true
                            },
                            onLoad = { startMenuModal = MenuPage.Load },
                            onExit = { startMenuModal = MenuPage.Exit },
                        )
                        if (tabletOpen) {
                            Box(Modifier.fillMaxSize().background(Background)) {
                                Box(Modifier.matchParentSize().clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null) {})
                                WorkshopTablet(sessionState, tabletPage, { tabletPage = it },
                                    onClose = { tabletOpen = false })
                            }
                        }
                        if (started) FloatingMenuButton { menuOpen = true }
                        if (menuOpen) GameMenu(storage, sessionState.value, onClose = { menuOpen = false }, onHome = {
                            tabletOpen = false
                            started = false
                            menuOpen = false
                            startMenuModal = null
                        }, onLoaded = {
                            tabletOpen = false
                            sessionState.value = it
                            loadGeneration++
                            started = true
                            menuOpen = false
                            startMenuModal = null
                        }, onExit = {
                            started = false
                            menuOpen = false
                            startMenuModal = null
                            sessionState.value = RepairSession()
                            tabletOpen = false
                            exited = true
                            onExitGame()
                        })
                        val modal = startMenuModal
                        if (!started && modal != null) {
                            GameMenu(
                                storage = storage,
                                session = sessionState.value,
                                onClose = { startMenuModal = null },
                                onHome = { startMenuModal = null },
                                onLoaded = {
                                    tabletOpen = false
                                    sessionState.value = it
                                    loadGeneration++
                                    onStartGame()
                                    started = true
                                    startMenuModal = null
                                },
                                onExit = {
                                    started = false
                                    menuOpen = false
                                    startMenuModal = null
                                    sessionState.value = RepairSession()
                                    tabletOpen = false
                                    exited = true
                                    onExitGame()
                                },
                                initialPage = modal,
                                standalone = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapeSurface(content: @Composable () -> Unit) {
    Layout(content = { Box(Modifier.fillMaxSize()) { content() } },
        modifier = Modifier.fillMaxSize()) { children, bounds ->
        val turn = bounds.maxHeight > bounds.maxWidth
        val gameBounds = if (turn) Constraints.fixed(bounds.maxHeight, bounds.maxWidth) else bounds
        val game = children.single().measure(gameBounds)
        layout(bounds.maxWidth, bounds.maxHeight) {
            if (turn) game.placeWithLayer(bounds.maxWidth, 0) {
                transformOrigin = TransformOrigin(0f, 0f)
                rotationZ = 90f
            } else game.place(0, 0)
        }
    }
}

@Composable
private fun StartScreen(onStart: () -> Unit, onLoad: () -> Unit, onExit: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Image(
            imageResource(Res.drawable.start_bg),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.None,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Background.copy(alpha = 0.08f),
                    0.55f to Background.copy(alpha = 0.22f),
                    0.82f to Background.copy(alpha = 0.72f),
                    1f to Background.copy(alpha = 0.92f),
                ),
            ),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .clip(PillShape)
                .background(Panel.copy(alpha = 0.86f))
                .border(1.dp, AccentCyan.copy(alpha = 0.45f), PillShape)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.width(5.dp).height(36.dp).clip(SmallShape).background(
                    Brush.verticalGradient(listOf(AccentCyan, Amber)),
                ))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GameText("电脑维修", fontSize = 26, modifier = Modifier.semantics { heading() })
                    GameText("PC WORKSHOP · v0.5.16", fontSize = 11, color = AccentCyan)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                GameButton("开始游戏", onStart, primary = true)
                GameButton("载入存档", onLoad)
                GameButton("退出游戏", onExit)
            }
        }
    }
}

private data class HardwarePowerKey(
    val installed: Set<ComputerPart>,
    val parts: Map<ComputerPart, Triple<Product?, Long, Boolean>>,
)

private fun WorkbenchSlot.effectiveHardwareKey(): HardwarePowerKey = HardwarePowerKey(
    installed = assembly.installed - ComputerPart.SidePanel,
    parts = parts.filterKeys { it != ComputerPart.SidePanel }
        .mapValues { (_, p) -> Triple(p.product, p.instanceId, p.hasPaste) },
)

internal data class MachineIdentityKey(
    val ownership: BenchOwnership,
    val chassisProduct: Product?,
    val chassisInstanceId: Long?,
)

internal fun WorkbenchSlot.machineIdentityKey(): MachineIdentityKey = MachineIdentityKey(
    ownership = ownership,
    chassisProduct = parts[ComputerPart.Chassis]?.product,
    chassisInstanceId = parts[ComputerPart.Chassis]?.instanceId,
)

@Composable
private fun WorkbenchScreen(
    sessionState: androidx.compose.runtime.MutableState<RepairSession>,
    paused: Boolean,
    tabletOpen: Boolean,
    onOpenTablet: () -> Unit,
    onOpenTabletPage: (TabletPage) -> Unit,
) {
    val artwork = loadWorkbenchArtwork()
    var session by sessionState
    var station by remember { mutableStateOf(WorkshopStation.Workbench) }
    val sceneLeftInsetPx = with(androidx.compose.ui.platform.LocalDensity.current) { WorkbenchSceneLeftInset.toPx() }
    // Inventory cells survive tablet/menu transitions and can retain their press callback.
    val acceptsWorkbenchInput by rememberUpdatedState(!paused && !tabletOpen && station == WorkshopStation.Workbench)
    val benchPowers = remember { mutableMapOf<Int, ComputerPower>() }
    val benchHardwareKeys = remember { mutableMapOf<Int, HardwarePowerKey>() }
    val benchMachineKeys = remember { mutableMapOf<Int, MachineIdentityKey>() }
    for (idx in 0 until session.workbenchLevel) {
        val bench = session.benchAt(idx)
        val benchPower = benchPowers.getOrPut(idx) { ComputerPower() }
        val hwKey = bench.effectiveHardwareKey()
        val prevKey = benchHardwareKeys[idx]
        if (prevKey != null && prevKey != hwKey) {
            benchPower.stop()
        }
        benchHardwareKeys[idx] = hwKey
        val machineKey = bench.machineIdentityKey()
        val prevMachineKey = benchMachineKeys[idx]
        if (bench.parts[ComputerPart.Chassis] == null || (prevMachineKey != null && prevMachineKey != machineKey)) {
            benchPower.ejectUsb()
        }
        benchMachineKeys[idx] = machineKey
        key(idx) {
            RunComputer(
                power = benchPower,
                session = session.forBench(idx),
                paused = paused,
                onInstall = { disk -> session = session.finishInstallation(disk, idx) },
                onBootVerified = { session = session.markBootVerified(idx) },
                onBenchmarkCompleted = { report -> session = session.recordBenchmark(report, idx) },
            )
        }
    }
    val power = benchPowers.getOrPut(session.activeBenchIndex) { ComputerPower() }
    var benchNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(benchNotice) {
        if (benchNotice != null) {
            kotlinx.coroutines.delay(4000L)
            benchNotice = null
        }
    }
    var benchMenuOpen by remember { mutableStateOf(false) }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedItemId by rememberSaveable { mutableStateOf<Int?>(null) }
    var tool by rememberSaveable { mutableStateOf<BenchTool?>(null) }
    var driverMode by rememberSaveable { mutableStateOf(ScrewdriverMode.Install) }
    LaunchedEffect(session.pasteUsesRemaining) {
        if (session.pasteUsesRemaining <= 0 && tool == BenchTool.Paste) tool = null
    }
    val screwdriverSelected = tool == BenchTool.Driver
    val driverAction = when {
        !screwdriverSelected -> null
        driverMode == ScrewdriverMode.Install -> ScrewAction.Tighten
        else -> ScrewAction.Loosen
    }
    val currentTool by rememberUpdatedState(tool)
    val currentDriverMode by rememberUpdatedState(driverMode)
    val currentSession by rememberUpdatedState(session)
    var press by remember { mutableStateOf<WorkbenchPress?>(null) }
    val contactPoints = remember { mutableMapOf<PointerId, Offset>() }
    LaunchedEffect(station, tabletOpen, paused) { press = null }
    var draggedPart by remember { mutableStateOf<InventoryDrag?>(null) }
    var inventoryContact by remember { mutableStateOf<InventoryContact?>(null) }
    var workbench by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var mat by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val assembly = session.assembly
    val hasMachine = session.chassis != null
    val selection = ComputerPart.entries.firstOrNull { it.name == selectedName }
    val currentDrag = draggedPart
    val placementItem = currentDrag?.item ?: session.inventory.firstOrNull { it.id == selectedItemId }
    val placementSlots = placementItem?.let { item ->
        item.type.compatibleSlots.filter { session.canInstall(item, it) }
    }.orEmpty()
    val hoveredSlot = currentDrag?.let {
        placementSlot(placementSlots, BoardGeometry[session.boardLayout], workbench, mat, it.position, sceneLeftInsetPx)
    }

    fun selectPart(part: ComputerPart) {
        selectedItemId = null
        selectedName = part.name
    }

    fun canHold(target: WorkbenchHold): Boolean {
        if (!acceptsWorkbenchInput) return false
        val isDriverActive = currentTool == BenchTool.Driver
        val mode = currentDriverMode
        val assemblyNow = currentSession.assembly
        val screw = target.screw
        if (screw == null) {
            return isDriverActive && mode == ScrewdriverMode.Remove && assemblyNow.canRemove(target.part)
        }
        val activeAction = if (mode == ScrewdriverMode.Install) ScrewAction.Tighten else ScrewAction.Loosen
        return isDriverActive && activeAction == screw.action && assemblyNow.screwAction(target.part, screw.index) == screw.action
    }

    fun beginHold(target: WorkbenchHold, id: PointerId): WorkbenchPress? {
        if (draggedPart != null || press != null) return null
        selectPart(target.part)
        if (!canHold(target)) return null
        val point = contactPoints[id] ?: return null
        return WorkbenchPress(target, point, id).also { press = it }
    }

    fun performHold(target: WorkbenchHold): Boolean {
        if (draggedPart != null || !canHold(target)) return false
        val part = target.part
        val screw = target.screw
        if (screw == null) {
            session = session.remove(part)
            selectedName = null
        } else {
            selectPart(part)
            session = session.turnScrew(part, screw.index, screw.action)
        }
        return true
    }

    fun endHold(gesture: WorkbenchPress, finished: Boolean) {
        if (press !== gesture) return
        if (finished && performHold(gesture.target)) gesture.complete() else press = null
    }

    fun selectItem(item: InventoryItem) {
        selectedItemId = item.id
        selectedName = null
        session.installBlockerReason(item, ComputerPart.Chassis)?.let { benchNotice = it }
    }

    fun armInventoryDrag(item: InventoryItem, id: PointerId) {
        val start = contactPoints[id] ?: return
        if (acceptsWorkbenchInput && press == null && inventoryContact == null) {
            inventoryContact = InventoryContact(item, id, start)
        }
    }

    fun dropItem(item: InventoryItem, point: Offset) {
        session.installBlockerReason(item, ComputerPart.Chassis)?.let { reason ->
            benchNotice = reason
            return
        }
        val available = item.type.compatibleSlots.filter { session.canInstall(item, it) }
        val slot = placementSlot(available, BoardGeometry[session.boardLayout], workbench, mat, point, sceneLeftInsetPx) ?: return
        session = session.install(item.id, slot)
        benchNotice = null
        selectedItemId = null
        selectedName = slot.name.takeIf { slot.screws.isNotEmpty() }
    }

    when (station) {
        WorkshopStation.Monitor -> {
            StartupMonitor(
                power = power,
                session = session,
                paused = paused,
                activeStation = station,
                onSelectStation = { station = it },
                onOpenTablet = onOpenTablet,
                onPowerMeterChecked = { session = session.markPowerMeterChecked() },
                onThermalMeterChecked = { session = session.markThermalMeterChecked() },
            )
            return
        }
        WorkshopStation.Maintenance -> {
            PartMaintenanceScreen(sessionState, artwork, station, { station = it }, onOpenTablet)
            return
        }
        WorkshopStation.Workbench -> Unit
    }

    Box(
        Modifier.fillMaxSize().onGloballyPositioned { workbench = it }.pointerInput(paused, tabletOpen) {
            // Observe before tiny screw zones consume the press. These coordinates are shared with the overlay.
            try {
                awaitPointerEventScope {
                    while (true) {
                        for (change in awaitPointerEvent(PointerEventPass.Initial).changes) {
                            if (change.pressed && !change.previousPressed) {
                                contactPoints[change.id] = change.position
                            }
                            val contact = inventoryContact
                            if (contact != null && change.id == contact.id) {
                                val delta = change.position - contact.start
                                if (draggedPart == null && change.pressed) {
                                    val horizontal = abs(delta.x)
                                    val vertical = abs(delta.y)
                                    if (horizontal >= 2.dp.toPx() && horizontal >= vertical * 0.7f) {
                                        selectItem(contact.item)
                                        draggedPart = InventoryDrag(contact.item, change.position)
                                    } else if (vertical >= viewConfiguration.touchSlop) {
                                        inventoryContact = null
                                    }
                                }
                                if (draggedPart != null) {
                                    if (change.pressed) draggedPart = InventoryDrag(contact.item, change.position)
                                    else if (!change.isConsumed) dropItem(contact.item, change.position)
                                    change.consume()
                                }
                                if (!change.pressed) {
                                    draggedPart = null
                                    inventoryContact = null
                                }
                            }
                            if (!change.pressed) {
                                contactPoints.remove(change.id)
                                if (press?.pointerId == change.id) press = null
                            }
                        }
                    }
                }
            } finally {
                inventoryContact = null
                draggedPart = null
                contactPoints.clear()
                press = null
            }
        },
    ) {
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxSize().onGloballyPositioned { mat = it }) {
                if (artwork.ready) WorkbenchScene(
                    artwork, assembly, session.parts, BoardGeometry[session.boardLayout], selection, placementSlots,
                    driverAction, session.screwdriver.holdMillis, tool == BenchTool.Paste && session.pasteUsesRemaining > 0,
                    session.parts[ComputerPart.Processor]?.hasPaste == true,
                    { session = session.usePasteOnMountedCpu() }, hoveredSlot,
                    { part -> selectPart(part) },
                    { target, id -> beginHold(target, id) },
                    { gesture, finished -> endHold(gesture, finished) },
                    { target -> performHold(target) },
                    Modifier.fillMaxSize(),
                    leftInset = WorkbenchSceneLeftInset,
                )
                WorkbenchOrderSidebar(
                    session = session,
                    onOpenOrderDetail = { onOpenTabletPage(TabletPage.ActiveOrders) },
                    onOpenOrderBoard = { onOpenTabletPage(TabletPage.Orders) },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = 46.dp, bottom = 54.dp)
                        .width(WorkbenchOrderSidebarWidth)
                        .fillMaxHeight(),
                )
                if (hasMachine) {
                    GameButton("收纳机箱", {
                        session = session.storeComputer()
                        selectedName = null
                        selectedItemId = null
                    }, Modifier.align(Alignment.BottomStart).padding(8.dp),
                        enabled = !paused && !tabletOpen && press == null && draggedPart == null)
                }
                Row(
                    Modifier.align(Alignment.TopStart).padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    BenchSelectorDropdown(
                        benches = session.allBenches(),
                        activeIndex = session.activeBenchIndex,
                        expanded = benchMenuOpen,
                        onToggle = { benchMenuOpen = !benchMenuOpen },
                        onSelect = { idx ->
                            benchMenuOpen = false
                            session = session.selectBench(idx)
                            selectedName = null
                            selectedItemId = null
                            press = null
                        },
                    )
                    val clearEnabled = session.canClearCurrentBench && !paused && !tabletOpen && press == null && draggedPart == null
                    Box(
                        Modifier
                            .clip(SmallShape)
                            .background(if (clearEnabled) PanelElevated.copy(alpha = 0.94f) else SlotBackground.copy(alpha = 0.78f))
                            .border(1.dp, if (clearEnabled) Amber.copy(alpha = 0.75f) else Border.copy(alpha = 0.55f), SmallShape)
                            .clickable(enabled = clearEnabled, role = Role.Button) {
                                benchMenuOpen = false
                                session = session.clearCurrentBench()
                                benchNotice = null
                                selectedName = null
                                selectedItemId = null
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GameText(
                            "清空工作台",
                            fontSize = 12,
                            color = if (clearEnabled) Amber else MutedText.copy(alpha = 0.48f),
                        )
                    }
                }
                benchNotice?.let { notice ->
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .clip(CardShape)
                            .background(PanelElevated.copy(alpha = 0.96f))
                            .border(1.5.dp, DangerRed.copy(alpha = 0.85f), CardShape)
                            .clickable { benchNotice = null }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GameText(notice, fontSize = 12, color = DangerRed)
                    }
                }
            }
            WorkshopControlRail(station, { station = it }, onOpenTablet) {
                Row(
                    Modifier.fillMaxWidth().height(38.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val driverBg = if (driverMode == ScrewdriverMode.Install) {
                        Brush.verticalGradient(listOf(Color(0xFF1D4E39), Color(0xFF123022)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFF5A2026), Color(0xFF361317)))
                    }
                    ToolSlot(
                        label = session.screwdriver.label,
                        onClick = { tool = if (screwdriverSelected) null else BenchTool.Driver },
                        enabled = hasMachine,
                        active = screwdriverSelected,
                        backgroundBrush = driverBg,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            ScrewdriverTierThumbnail(session.screwdriver, artwork, Modifier.size(26.dp))
                            GameText(
                                "L${session.screwdriver.level}",
                                fontSize = 8,
                                color = if (session.screwdriver.level >= 3) Amber else AccentCyan,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp),
                            )
                        }
                    }
                    ScrewdriverModeToggle(
                        mode = driverMode,
                        onToggle = {
                            driverMode = if (driverMode == ScrewdriverMode.Install) {
                                ScrewdriverMode.Remove
                            } else {
                                ScrewdriverMode.Install
                            }
                        },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    val pasteAvailable = session.pasteUsesRemaining > 0 &&
                        (hasMachine || session.inventory.any { it.type == ComputerPart.Processor })
                    val pasteEmpty = session.pasteUsesRemaining <= 0
                    ToolSlot(
                        label = "硅脂",
                        onClick = { tool = if (tool == BenchTool.Paste) null else BenchTool.Paste },
                        enabled = pasteAvailable,
                        active = tool == BenchTool.Paste && !pasteEmpty,
                        backgroundBrush = if (pasteEmpty) {
                            Brush.verticalGradient(listOf(Color(0xFF1C2127), Color(0xFF14181D)))
                        } else null,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            PasteThumbnail(Modifier.size(24.dp).alpha(if (pasteEmpty) 0.35f else 1f))
                            GameText(
                                "${session.pasteUsesRemaining}",
                                fontSize = 8,
                                color = if (!pasteEmpty) AccentGreen else MutedText.copy(alpha = 0.65f),
                                modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp),
                            )
                        }
                    }
                }
                Inventory(artwork, session.inventory, selectedItemId,
                    { item ->
                        selectItem(item)
                        if (tool == BenchTool.Paste && session.pasteUsesRemaining > 0) {
                            session = session.usePasteOnItem(item.id)
                        }
                    }, ::armInventoryDrag)
            }
        }
        press?.let { gesture ->
            key(gesture) { HoldRing(gesture, Modifier.matchParentSize()) }
        }
        if (currentDrag != null) {
            Canvas(Modifier.matchParentSize()) {
                drawPartPreview(
                    artwork,
                    currentDrag.item.type,
                    currentDrag.item.part.product,
                    currentDrag.position,
                    Size(95.dp.toPx(), 76.dp.toPx()),
                )
            }
        }
    }
}

@Composable
private fun HoldRing(press: WorkbenchPress, modifier: Modifier) {
    var fraction by remember { mutableFloatStateOf(press.fraction) }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(press.completed) {
        if (press.completed) {
            scale.animateTo(1.16f, tween(110))
            scale.animateTo(1f, tween(170))
        } else {
            while (fraction < 1f) withFrameNanos { fraction = press.fraction }
        }
    }

    Canvas(modifier) {
        val center = press.point
        val radius = 36.dp.toPx() * scale.value
        val stroke = 4.dp.toPx() * scale.value
        drawCircle(Background.copy(alpha = .18f), radius, center)
        drawCircle(Background.copy(alpha = .88f), radius, center, style = Stroke(stroke + 2.dp.toPx()))
        drawCircle(Border, radius, center, style = Stroke(stroke))
        if (press.completed) {
            drawCircle(Color(0xFF7CE0A6), radius, center, style = Stroke(stroke))
        } else {
            drawArc(Amber, -90f, 360f * fraction, false, center - Offset(radius, radius),
                Size(2 * radius, 2 * radius), style = Stroke(stroke))
        }
    }
}

@Composable
internal fun WorkshopControlRail(
    activeStation: WorkshopStation,
    onSelectStation: (WorkshopStation) -> Unit,
    onOpenTablet: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val width = ToolSlotSize * 2 + ToolGap + RailPadding * 2
    Column(
        Modifier
            .background(Brush.verticalGradient(listOf(Panel, Color(0xFF111A24))))
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
            .width(width)
            .fillMaxHeight()
            .border(1.dp, Border)
            .padding(RailPadding),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Symmetrical 2x2 top navigation grid: Workbench | Tablet / Startup Monitor | Repair Bench
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                StationTab(
                    station = WorkshopStation.Workbench,
                    active = activeStation == WorkshopStation.Workbench,
                    onClick = { onSelectStation(WorkshopStation.Workbench) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CardShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFF1A3142), SlotBackground)))
                        .border(1.dp, AccentCyan.copy(alpha = 0.65f), CardShape)
                        .semantics { contentDescription = "平板电脑" }
                        .clickable(role = Role.Button, onClick = onOpenTablet),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TabletThumbnail(Modifier.size(14.dp))
                        GameText("平板", fontSize = 11, color = AccentCyan)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(36.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                StationTab(
                    station = WorkshopStation.Monitor,
                    active = activeStation == WorkshopStation.Monitor,
                    onClick = { onSelectStation(WorkshopStation.Monitor) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                StationTab(
                    station = WorkshopStation.Maintenance,
                    active = activeStation == WorkshopStation.Maintenance,
                    onClick = { onSelectStation(WorkshopStation.Maintenance) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.65f)))
        content()
    }
}

@Composable
private fun StationTab(
    station: WorkshopStation,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val brush = if (active) {
        Brush.verticalGradient(listOf(Color(0xFFFFCE8A), Amber))
    } else {
        Brush.verticalGradient(listOf(PanelElevated, SlotBackground))
    }
    Box(
        modifier
            .clip(CardShape)
            .background(brush)
            .border(1.dp, if (active) Color(0xFFFFDFB0) else Border, CardShape)
            .semantics { selected = active }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GameText(station.label, fontSize = 11, color = if (active) DarkInk else TextColor)
    }
}

@Composable
private fun ToolSlot(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    active: Boolean = false,
    backgroundBrush: Brush? = null,
    modifier: Modifier = Modifier.size(ToolSlotSize),
    icon: @Composable () -> Unit,
) {
    val bg = backgroundBrush ?: if (active) {
        Brush.verticalGradient(listOf(Color(0xFF3E301F), Color(0xFF281F14)))
    } else {
        Brush.verticalGradient(listOf(PanelElevated, SlotBackground))
    }
    Box(
        modifier
            .clip(CardShape)
            .background(bg)
            .border(if (active) 2.dp else 1.dp, if (active) Amber else Border, CardShape)
            .semantics { contentDescription = label; selected = active }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
        if (active) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(3.dp).size(5.dp)
                    .clip(CircleShape).background(Amber),
            )
        }
    }
}

@Composable
private fun ScrewdriverModeToggle(
    mode: ScrewdriverMode,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress by animateFloatAsState(
        targetValue = if (mode == ScrewdriverMode.Install) 1f else 0f,
        animationSpec = tween(220),
    )
    val trackBg = lerp(Color(0xFF47171D), Color(0xFF133F2B), progress)
    val stripeColor = lerp(Color(0xFFFF5A52), Color(0xFF5EE0A0), progress)
    val borderColor = lerp(DangerRed.copy(alpha = 0.8f), AccentGreen.copy(alpha = 0.8f), progress)
    Box(
        modifier
            .clip(CardShape)
            .background(trackBg)
            .border(1.5.dp, borderColor, CardShape)
            .semantics {
                contentDescription = if (mode == ScrewdriverMode.Install) "装模式" else "拆模式"
            }
            .clickable(role = Role.Button, onClick = onToggle),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val pad = 3.dp.toPx()
            val thumbW = (size.width * 0.30f).coerceAtLeast(8.dp.toPx())
            val thumbH = size.height - pad * 2f
            val travel = (size.width - pad * 2f - thumbW).coerceAtLeast(0f)
            val thumbX = pad + travel * progress

            // Diagonal stripes inside the exposed track area (matches user's Fig. 2 sketch)
            clipRect(pad, pad, size.width - pad, size.height - pad) {
                val stroke = 2.6.dp.toPx()
                val step = 7.dp.toPx()
                var x = -size.height
                while (x < size.width + size.height) {
                    drawLine(
                        color = stripeColor.copy(alpha = 0.88f),
                        start = Offset(x, size.height),
                        end = Offset(x + size.height * 0.85f, 0f),
                        strokeWidth = stroke,
                    )
                    x += step
                }
            }

            // Sliding vertical capsule thumb (left = Remove/Red, right = Install/Green)
            val corner = androidx.compose.ui.geometry.CornerRadius(thumbW * 0.45f, thumbW * 0.45f)
            drawRoundRect(
                color = Color(0xFF0E141B),
                topLeft = Offset(thumbX - 1f, pad - 1f),
                size = Size(thumbW + 2f, thumbH + 2f),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color(0xFFEAF1F7),
                topLeft = Offset(thumbX, pad),
                size = Size(thumbW, thumbH),
                cornerRadius = corner,
            )
            drawRoundRect(
                color = Color(0xFFB8C7D6),
                topLeft = Offset(thumbX + thumbW * 0.35f, pad + 3.dp.toPx()),
                size = Size(thumbW * 0.25f, (thumbH - 6.dp.toPx()).coerceAtLeast(2f)),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
private fun Inventory(
    artwork: WorkbenchArtwork,
    parts: List<InventoryItem>,
    selectedId: Int?,
    onSelect: (InventoryItem) -> Unit,
    onPressItem: (InventoryItem, PointerId) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameText("物品栏", fontSize = 15, modifier = Modifier.semantics { heading() })
            Box(
                Modifier.clip(SmallShape).background(SlotBackground).border(1.dp, Border, SmallShape)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                GameText("${parts.size} 件", fontSize = 11, color = AccentCyan)
            }
        }
        val sortedParts = parts.sortedWith(
            compareBy<InventoryItem>({ it.type.inventoryOrder }, { it.part.product?.price ?: 0 }, { it.id }),
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().clip(CardShape).background(SlotBackground)
                .border(1.dp, Border, CardShape).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(sortedParts, key = { it.id }) { item ->
                InventorySlot(artwork, item, item.id == selectedId, onSelect, onPressItem)
            }
        }
    }
}

@Composable
private fun InventorySlot(
    artwork: WorkbenchArtwork,
    item: InventoryItem,
    active: Boolean,
    onSelect: (InventoryItem) -> Unit,
    onPressItem: (InventoryItem, PointerId) -> Unit,
) {
    val pressItem by rememberUpdatedState(onPressItem)
    val durabilityColor = if (item.part.working) AccentGreen else DangerRed
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(SmallShape)
            .background(if (active) Color(0xFF2D251B) else Panel)
            .border(if (active) 2.dp else 1.dp, if (active) Amber else Border, SmallShape)
            .pointerInput(item) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    pressItem(item, down.id)
                }
            }
            .clickable(role = Role.Button) { onSelect(item) }
            .padding(horizontal = 3.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().height(32.dp).clip(SmallShape).background(SlotBackground.copy(alpha = 0.85f)),
            contentAlignment = Alignment.Center,
        ) {
            PartThumbnail(artwork, item.type, item.part.product, Modifier.size(width = 44.dp, height = 28.dp))
        }
        GameText(item.label, fontSize = 10)
        item.storedComputer?.let { computer ->
            GameText("已收纳 · ${computer.parts.size - 1} 件", fontSize = 10, color = Amber)
        }
        if (item.part.hasPaste) GameText("已涂硅脂", fontSize = 10, color = AccentCyan)
        if (item.type.hasDurability && item.storedComputer == null) {
            GameText("耐久 ${item.part.durability}", fontSize = 10, color = durabilityColor)
            Box(Modifier.fillMaxWidth().height(3.dp).clip(SmallShape).background(SlotBackground)) {
                Box(
                    Modifier.fillMaxWidth((item.part.durability / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight().background(durabilityColor),
                )
            }
        }
    }
}

@Composable
private fun BenchSelectorDropdown(
    benches: List<WorkbenchSlot>,
    activeIndex: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = benches.getOrNull(activeIndex) ?: benches.first()
    val accent = when (active.ownership) {
        BenchOwnership.Idle -> MutedText
        BenchOwnership.Owner -> AccentCyan
        is BenchOwnership.Order -> Amber
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier
                .clip(SmallShape)
                .background(Panel.copy(alpha = 0.92f))
                .border(1.dp, accent.copy(alpha = 0.75f), SmallShape)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            GameText(active.displayName, fontSize = 12, color = TextColor)
            GameText(if (expanded) "▲" else "▼", fontSize = 10, color = accent)
        }
        if (expanded) {
            Column(
                Modifier
                    .widthIn(min = 160.dp)
                    .clip(CardShape)
                    .background(Panel.copy(alpha = 0.97f))
                    .border(1.dp, BorderHighlight, CardShape)
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                for (bench in benches) {
                    val isCurrent = bench.index == activeIndex
                    val dotColor = when (bench.ownership) {
                        BenchOwnership.Idle -> MutedText
                        BenchOwnership.Owner -> AccentCyan
                        is BenchOwnership.Order -> Amber
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(SmallShape)
                            .background(if (isCurrent) PanelElevated else SlotBackground)
                            .border(1.dp, if (isCurrent) Amber.copy(alpha = 0.7f) else Border.copy(alpha = 0.5f), SmallShape)
                            .clickable(role = Role.Button) { onSelect(bench.index) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                        GameText(bench.displayName, fontSize = 11, color = if (isCurrent) Amber else TextColor)
                    }
                }
            }
        }
    }
}

@Composable
internal fun GameButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val highlighted = primary && enabled
    val bg = when {
        highlighted -> Brush.verticalGradient(listOf(Color(0xFFFFCE8A), Amber))
        !enabled -> Brush.verticalGradient(listOf(SlotBackground, SlotBackground))
        else -> Brush.verticalGradient(listOf(PanelElevated, SlotBackground))
    }
    Box(
        modifier
            .heightIn(min = if (primary) 44.dp else 40.dp)
            .widthIn(min = 68.dp)
            .clip(CardShape)
            .background(bg)
            .border(
                1.dp,
                when {
                    highlighted -> Color(0xFFFFE0B5)
                    !enabled -> Border.copy(alpha = 0.45f)
                    else -> BorderHighlight.copy(alpha = 0.7f)
                },
                CardShape,
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = when {
            !enabled -> MutedText.copy(alpha = 0.55f)
            highlighted -> DarkInk
            else -> TextColor
        }
        GameText(label, color = color, fontSize = 15)
    }
}

@Composable
internal fun GameText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: Int = 16,
    color: Color = TextColor,
    textDecoration: TextDecoration? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = GameFont.current,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize.sp,
            lineHeight = (fontSize + 5).sp,
            textDecoration = textDecoration,
        ),
    )
}

@Composable
private fun WorkbenchOrderSidebar(
    session: RepairSession,
    onOpenOrderDetail: () -> Unit,
    onOpenOrderBoard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeBench = session.currentBench
    val benchOrder = session.activeOrders.firstOrNull { it.assignedBenchIndex == session.activeBenchIndex }
    val checklist = benchOrder?.let { session.buildOrderChecklist(it.id) }.orEmpty()
    val doneCount = checklist.count { it.discovered && it.completed }
    val allReady = benchOrder != null && checklist.isNotEmpty() && doneCount == checklist.size
    val borderColor = when {
        allReady -> AccentGreen.copy(alpha = 0.78f)
        benchOrder != null -> Amber.copy(alpha = 0.58f)
        else -> Border.copy(alpha = 0.65f)
    }

    Column(
        modifier
            .clip(CardShape)
            .background(
                Brush.verticalGradient(
                    listOf(PanelElevated.copy(alpha = 0.90f), Panel.copy(alpha = 0.88f)),
                ),
            )
            .border(1.dp, borderColor, CardShape)
            .padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (benchOrder == null) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameText("工单栏", fontSize = 11, color = AccentCyan)
                val statusLabel = when (activeBench.ownership) {
                    BenchOwnership.Idle -> "空闲"
                    BenchOwnership.Owner -> "自营"
                    is BenchOwnership.Order -> "待放回"
                }
                Box(Modifier.clip(SmallShape).background(SlotBackground).padding(horizontal = 5.dp, vertical = 1.dp)) {
                    GameText(statusLabel, fontSize = 9, color = MutedText)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.5f)))
            Box(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                GameText(
                    when (activeBench.ownership) {
                        BenchOwnership.Idle -> "当前工作台无工单，\n可前往接单承接委托。"
                        BenchOwnership.Owner -> "当前为店主自营装机，\n未绑定客户工单。"
                        is BenchOwnership.Order -> "对应工单未找到。"
                    },
                    fontSize = 10,
                    color = MutedText,
                )
            }
            if (activeBench.ownership is BenchOwnership.Idle) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(SmallShape)
                        .background(Brush.verticalGradient(listOf(Color(0xFFFFD08A), Amber)))
                        .clickable(role = Role.Button, onClick = onOpenOrderBoard)
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    GameText("前往接单", fontSize = 10, color = DarkInk)
                }
            }
            return
        }

        // Active order header (synced to current workbench)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GameText("工单清单", fontSize = 11, color = if (allReady) AccentGreen else Amber)
            val pillColor = if (allReady) AccentGreen else AccentCyan
            Box(
                Modifier.clip(SmallShape)
                    .background(pillColor.copy(alpha = 0.16f))
                    .border(1.dp, pillColor.copy(alpha = 0.55f), SmallShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                GameText(if (allReady) "可交单" else "$doneCount/${checklist.size}", fontSize = 9, color = pillColor)
            }
        }
        GameText(
            "${benchOrder.difficulty.stars}★ · ${benchOrder.title}",
            fontSize = 10,
            color = MutedText,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(Border.copy(alpha = 0.55f)))

        val scrollState = key(benchOrder.id) { rememberScrollState() }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (item in checklist) {
                val isUnknown = !item.discovered
                val isDone = item.discovered && item.completed
                val isAlert = item.discovered && !isDone && item.category == "异常"
                val unknownColor = Color(0xFFFF7668)
                val rowBg = when {
                    isDone -> AccentGreen.copy(alpha = 0.08f)
                    isAlert -> DangerRed.copy(alpha = 0.12f)
                    isUnknown -> unknownColor.copy(alpha = 0.08f)
                    else -> SlotBackground.copy(alpha = 0.72f)
                }
                val textColor = when {
                    isDone -> AccentGreen
                    isAlert -> DangerRed
                    isUnknown -> unknownColor
                    else -> TextColor
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(SmallShape)
                        .background(rowBg)
                        .border(
                            1.dp,
                            when {
                                isDone -> AccentGreen.copy(alpha = 0.4f)
                                isAlert -> DangerRed.copy(alpha = 0.5f)
                                isUnknown -> unknownColor.copy(alpha = 0.35f)
                                else -> Border.copy(alpha = 0.45f)
                            },
                            SmallShape,
                        )
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    GameText(
                        text = when {
                            isDone -> "✓"
                            isUnknown -> "?"
                            isAlert -> "!"
                            else -> "•"
                        },
                        fontSize = 10,
                        color = textColor,
                    )
                    GameText(
                        text = item.displayText,
                        modifier = Modifier.weight(1f),
                        fontSize = 10,
                        color = textColor,
                        textDecoration = if (isDone) TextDecoration.LineThrough else null,
                    )
                }
            }
        }

        // Quick shortcut to tablet 工单 detail / submit page
        Box(
            Modifier
                .fillMaxWidth()
                .clip(SmallShape)
                .background(
                    if (allReady) Brush.verticalGradient(listOf(Color(0xFF7BE8B4), AccentGreen))
                    else Brush.verticalGradient(listOf(Color(0xFF1A3142), SlotBackground)),
                )
                .border(
                    1.dp,
                    if (allReady) AccentGreen else AccentCyan.copy(alpha = 0.55f),
                    SmallShape,
                )
                .clickable(role = Role.Button, onClick = onOpenOrderDetail)
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            GameText(
                text = if (allReady) "全部完成 · 去交单" else "查看完整工单",
                fontSize = 10,
                color = if (allReady) DarkInk else AccentCyan,
            )
        }
    }
}
