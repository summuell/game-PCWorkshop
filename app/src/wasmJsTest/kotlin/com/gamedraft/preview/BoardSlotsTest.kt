package com.gamedraft.preview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BoardSlotsTest {
    @Test
    fun assembleEveryBoardAndRestoreItsOccupiedSockets() {
        val catalog = mapOf(
            Product.PrimeH610M to Triple(1, 1, 2),
            Product.TufB650M to Triple(2, 2, 4),
            Product.MortarB760M to Triple(2, 2, 4),
            Product.AorusB650E to Triple(2, 3, 4),
            Product.TomahawkZ790 to Triple(2, 3, 4),
            Product.RogZ790A to Triple(3, 3, 4),
            Product.CarbonX870E to Triple(3, 3, 4),
            Product.HeroZ890 to Triple(3, 3, 4),
        )
        assertEquals(catalog.keys, Product.entries.filter { it.category == ShopCategory.Board }.toSet())
        for ((board, counts) in catalog) {
            var session = RepairSession(balance = 120_000)
            fun install(product: Product, slot: ComputerPart = product.slot) {
                session = session.buy(product)
                val item = session.inventory.first()
                assertTrue(session.canInstall(item, slot))
                session = session.install(item.id, slot)
                assertEquals(product, session.parts.getValue(slot).product)
                for (index in slot.screws.indices) session = session.turnScrew(slot, index, ScrewAction.Tighten)
            }
            fun fill(product: Product, count: Int) {
                val candidate = InventoryItem(-1, product.slot, product.newPart())
                val sockets = product.slot.compatibleSlots
                assertEquals(sockets.take(count), sockets.filter { session.canInstall(candidate, it) })
                for (slot in sockets.take(count).reversed()) install(product, slot)
                assertFalse(sockets.any { session.canInstall(candidate, it) })
            }
            install(Product.Frame4000D)
            install(board)
            install(Product.Focus850White)
            install(Product.BoardLead)
            install(Product.I7_13700K)
            session = session.applyPasteToMountedCpu()
            install(Product.CoolerAk620)
            fill(Product.HynixDdr5_16G_5600, counts.third)
            assertEquals(counts.first, ComputerPart.graphicsSlots.count {
                session.canInstall(InventoryItem(-1, Product.RogRtx4070TiWhite.slot, Product.RogRtx4070TiWhite.newPart()), it)
            })
            val mountedGpus = minOf(2, counts.first)
            install(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard)
            install(Product.VideoLead, ComputerPart.GraphicsCable)
            if (mountedGpus >= 2) {
                install(Product.RogRtx4070TiWhite, ComputerPart.GraphicsCard2)
                install(Product.VideoLead, ComputerPart.GraphicsCable2)
            }
            fill(Product.Pro990_2T, counts.second)
            assertEquals(counts.second, session.availableDisks.size)
            val boot = session.availableDisks.last()
            session = session.finishInstallation(boot)
            assertEquals(boot, session.bootDisk)
            assertEquals(null, session.firstStartupFailure())
            assertTrue(session.hardwareReport().any { it.second.contains("${counts.third * 16} GB DDR5") })
            assertEquals(mountedGpus, session.hardwareReport().count { it.first.startsWith("显示适配器") })
            val stored = session.storeComputer()
            val restored = RepairSession.restore(stored.save()).install(stored.inventory.first().id, ComputerPart.Chassis)
            assertEquals(session.parts, restored.parts)
            assertEquals(session.assembly, restored.assembly)
            assertEquals(boot, restored.bootDisk)
            // Verify cables can be cleanly removed (unplugged)
            if (mountedGpus >= 2) {
                session = session.remove(ComputerPart.GraphicsCable2)
                assertEquals(null, session.firstStartupFailure())
            }
            session = session.remove(ComputerPart.GraphicsCable)
            assertEquals(StartupStage.Video, session.firstStartupFailure())
            session = session.remove(ComputerPart.MotherboardCable)
            assertEquals(StartupStage.Power, session.firstStartupFailure())
        }
    }
}
