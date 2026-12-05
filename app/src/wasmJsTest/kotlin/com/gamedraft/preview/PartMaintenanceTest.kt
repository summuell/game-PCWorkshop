package com.gamedraft.preview

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class PartMaintenanceTest {
    @Test
    fun repairUsesHalfTheDurabilityAndLocksOutZero() {
        val disk = item(1, Product.Pro990_2T, 81).let { it.copy(part = it.part.copy(system = DiskSystem.Reinstalled)) }
        val locked = RepairSession(balance = 300_000, inventory = listOf(disk))
        assertEquals(0.0, locked.repairChance(disk))
        assertSame(locked, locked.repairPart(1, FixedRoll(0.0)))

        val session = locked.buyTool(ShopTool.RepairBench)
        // Lv.1 (+10%): 81 / 2 + 10 = 50.5%
        assertEquals(50.5, session.repairChance(disk))
        val success = session.repairPart(1, FixedRoll(50.49))
        assertEquals(100, success.inventory.single().part.durability)
        assertEquals(DiskSystem.Reinstalled, success.inventory.single().part.system)
        assertEquals(0.0, success.repairChance(success.inventory.single()))
        assertSame(success, success.repairPart(1, FixedRoll(0.0)))
        val failure = session.repairPart(1, FixedRoll(50.5))
        assertEquals(0, failure.inventory.single().part.durability)
        val restored = GameSave.decode(GameSave("now", failure).encode()).session
        assertSame(restored, restored.repairPart(1, FixedRoll(0.0)))

        // Lv.1 (+10%), Lv.2 (+30%), Lv.3 (+50%), Lv.4 (+70%), Lv.5 (+90%, capped at 100%)
        val halfDurability = item(2, Product.I7_13700K, 50)
        val lv2 = session.buyTool(ShopTool.StudioLv2).buyTool(ShopTool.RepairLv2)
        val lv3 = lv2.buyTool(ShopTool.StudioLv3).buyTool(ShopTool.RepairLv3)
        val lv4 = lv3.buyTool(ShopTool.StudioLv4).buyTool(ShopTool.RepairLv4)
        val lv5 = lv4.buyTool(ShopTool.StudioLv5).buyTool(ShopTool.RepairLv5)
        assertEquals(35.0, session.repairChance(halfDurability))
        assertEquals(55.0, lv2.repairChance(halfDurability))
        assertEquals(75.0, lv3.repairChance(halfDurability))
        assertEquals(95.0, lv4.repairChance(halfDurability))
        assertEquals(100.0, lv5.repairChance(halfDurability))
        assertEquals(70.5, lv2.repairChance(disk))
        assertEquals(90.5, lv3.repairChance(disk))
        assertEquals(100.0, lv4.repairChance(disk))
        assertEquals(100.0, lv5.repairChance(disk))
        // Durability >= 20 can be repaired (at Lv.5 guaranteed 100%); < 20 is locked out (must merge)
        assertEquals(100.0, lv5.repairChance(item(3, Product.I7_13700K, 20)))
        assertEquals(0.0, lv5.repairChance(item(4, Product.I7_13700K, 19)))
        assertEquals(0.0, lv5.repairChance(item(5, Product.I7_13700K, 0)))
    }

    @Test
    fun mergeConsumesOnlyTheMatchingDonorAndPreservesThePrimaryDiskSystem() {
        val primary = item(1, Product.Pro990_2T, 0).let { it.copy(part = it.part.copy(system = DiskSystem.Reinstalled)) }
        val donor = item(2, Product.Pro990_2T, 9)
        val wrongCapacity = item(3, Product.Pro990_2T, 60).let {
            it.copy(part = it.part.copy(specification = it.part.specification.copy(capacityGb = 1024)))
        }
        val wrongModel = item(4, Product.I7_13700K, 100)
        val locked = RepairSession(inventory = listOf(primary, donor, wrongCapacity, wrongModel))
        assertNull(locked.mergedDurability(primary, donor))
        assertSame(locked, locked.mergeParts(1, 2))

        val session = locked.buyTool(ShopTool.RepairBench)
        assertSame(session, session.mergeParts(1, 1))
        for (id in listOf(3, 4)) assertSame(session, session.mergeParts(1, id))
        assertEquals(16, session.mergedDurability(primary, donor))
        val merged = session.mergeParts(1, 2)
        assertEquals(listOf(1, 3, 4), merged.inventory.map { it.id })
        assertEquals(16, merged.inventory.first().part.durability)
        assertEquals(DiskSystem.Reinstalled, merged.inventory.first().part.system)
        assertEquals(100, item(6, Product.I7_13700K, 90).mergedDurability(item(7, Product.I7_13700K, 90)))
        val a = item(8, Product.I7_13700K, 39)
        val b = item(9, Product.I7_13700K, 40)
        assertEquals(63, a.mergedDurability(b, mergeLevel = 1)) // 80%
        assertEquals(67, a.mergedDurability(b, mergeLevel = 2)) // 85%
        assertEquals(71, a.mergedDurability(b, mergeLevel = 3)) // 90%
        assertEquals(75, a.mergedDurability(b, mergeLevel = 4)) // 95%
        assertEquals(79, a.mergedDurability(b, mergeLevel = 5)) // 100%
        assertNull(item(10, Product.I7_13700K, 100).mergedDurability(item(11, Product.I7_13700K, 60)))
        assertNull(item(12, Product.I7_13700K, 60).mergedDurability(item(13, Product.I7_13700K, 100)))
    }

    @Test
    fun protectsStoredComputersAndSeparatesCasePanels() {
        val loose = item(1, Product.Frame4000D, 80)
        val stored = loose.copy(id = 2, storedComputer = StoredComputer(
            ComputerAssembly(setOf(ComputerPart.Chassis)), mapOf(ComputerPart.Chassis to loose.part), ComputerPart.SolidStateDrive))
        val panel = loose.copy(id = 3, type = ComputerPart.SidePanel)
        val legacy = item(4, Product.Frame4000D, 60).copy(part = loose.part.copy(product = null))
        val session = RepairSession(inventory = listOf(loose, stored, panel, legacy))
        assertSame(session, session.repairPart(2, FixedRoll(0.0)))
        assertNull(loose.mergedDurability(stored))
        assertNull(loose.mergedDurability(panel))
        assertNull(loose.mergedDurability(legacy))
    }

    private fun item(id: Int, product: Product, durability: Int) =
        InventoryItem(id, product.slot, product.newPart().copy(durability = durability))

    private class FixedRoll(private val roll: Double) : Random() {
        override fun nextBits(bitCount: Int): Int = error("Expected one percentage roll")
        override fun nextDouble(until: Double): Double {
            assertEquals(100.0, until)
            return roll
        }
    }
}
