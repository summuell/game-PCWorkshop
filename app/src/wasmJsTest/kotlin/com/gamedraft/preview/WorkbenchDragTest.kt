package com.gamedraft.preview

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipe
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class WorkbenchDragTest {
    @Test
    fun switchesBetweenThreePeerStationsAndKeepsTabletWithoutMaintenance() = runSkikoComposeUiTest(size = Size(900f, 400f)) {
        val storage = object : SaveStorage {
            override fun read(slot: Int): String? = null
            override fun write(slot: Int, value: String) = Unit
            override fun timestamp() = "test"
        }
        setContent { WorkshopGame(storage, {}) }
        onNodeWithContentDescription("游戏菜单").assertDoesNotExist()
        onNodeWithContentDescription("平板电脑").assertDoesNotExist()
        onNodeWithText("载入存档").assertExists()
        onNodeWithText("退出游戏").assertExists()
        onNodeWithText("开始游戏").performClick()

        onNodeWithContentDescription("游戏菜单").assertExists()
        onNodeWithContentDescription("平板电脑").assertExists()
        onNodeWithText("工作台").assertExists()
        onNodeWithText("开机检测").assertExists()
        onNodeWithText("维修台").assertExists()

        onNodeWithText("维修台").performClick()
        onNodeWithText("开始维修").assertExists()

        onNodeWithText("开机检测").performClick()
        onNodeWithText("电源").assertExists()

        onNodeWithText("工作台").performClick()
        onNodeWithText("物品栏").assertExists()

        onNodeWithContentDescription("平板电脑").performClick()
        onNodeWithText("商城").assertExists()
        onNodeWithText("仓库").assertExists()
        assertEquals(1, onAllNodesWithText("维修台").fetchSemanticsNodes().size)
    }

    @Test
    fun togglesScrewdriverSelectionModeAndRemembersModeAcrossTools() = runSkikoComposeUiTest(size = Size(900f, 400f)) {
        val storage = object : SaveStorage {
            override fun read(slot: Int): String? = null
            override fun write(slot: Int, value: String) = Unit
            override fun timestamp() = "test"
        }
        setContent { WorkshopGame(storage, {}) }
        onNodeWithText("开始游戏").performClick()
        onNodeWithContentDescription("平板电脑").performClick()
        // Buy Case + Thermal Paste (Paste is first in Shop -> Tools)
        onAllNodesWithText("购买")[0].performClick()
        onNodeWithText("工具").performClick()
        onAllNodesWithText("购买")[0].performClick()
        onNodeWithText("返回").performClick()

        val root = onRoot()
        val dropTarget = Offset(340f, 190f)
        val caseOrigin = onNodeWithText(Product.Frame4000D.shopName).fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { swipe(caseOrigin, dropTarget, 100) }
        waitForIdle()

        // Activate screwdriver, cancel it, re-activate, toggle Install -> Remove mode
        onNodeWithContentDescription("初级螺丝刀 Lv.1").performClick()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").assertIsSelected()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").performClick()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").assertIsNotSelected()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").performClick()
        onNodeWithContentDescription("装模式").performClick()
        onNodeWithContentDescription("拆模式").assertExists()

        // Switch to Paste and back to Screwdriver: Remove mode is preserved
        onNodeWithContentDescription("硅脂").performClick()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").assertIsNotSelected()
        onNodeWithContentDescription("拆模式").assertExists()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").performClick()
        onNodeWithContentDescription("初级螺丝刀 Lv.1").assertIsSelected()
        onNodeWithContentDescription("拆模式").assertExists()
    }

    @Test
    fun dropAfterShoppingInLandscape() = buyAndDrop(Size(900f, 400f), Offset(340f, 190f))

    @Test
    fun dropAfterShoppingInRotatedWorkbench() = buyAndDrop(Size(400f, 900f), Offset(210f, 340f))

    private fun buyAndDrop(size: Size, target: Offset) = runSkikoComposeUiTest(size = size) {
        val storage = object : SaveStorage {
            override fun read(slot: Int): String? = null
            override fun write(slot: Int, value: String) = Unit
            override fun timestamp() = "test"
        }
        setContent { WorkshopGame(storage, {}) }
        onNodeWithText("开始游戏").performClick()
        onNodeWithContentDescription("平板电脑").performClick()
        onAllNodesWithText("购买")[0].performClick()
        onNodeWithText("返回").performClick()

        val root = onRoot()
        val origin = onNodeWithText(Product.Frame4000D.shopName).fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { down(origin) }
        for (step in 1..10) {
            root.performTouchInput { moveTo(origin + (target - origin) * (step / 10f)) }
            waitForIdle()
        }
        root.performTouchInput { up() }
        onNodeWithText("收纳机箱").performClick()

        val stored = onNodeWithText(Product.Frame4000D.shopName).fetchSemanticsNode().boundsInRoot.center
        root.performTouchInput { swipe(stored, target, 100) }
        onNodeWithText("收纳机箱").assertExists()
    }
}
