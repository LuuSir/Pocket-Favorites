package com.example.resouretree

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.resouretree.domain.model.*
import com.example.resouretree.overlay.WheelListActivity
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WheelListTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ResourceTreeApplication

    private fun waitFor(text: String) = compose.waitUntil(15000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    @Test fun pinnedOrderAndLastOfThirteenSearchableFoldersWithLongTitles() {
        val prefix = "同名目录".repeat(15)
        runBlocking {
            repeat(13) { app.repository.save(ResourceNode("f$it", null, NodeType.FOLDER, "$prefix-$it"), true) }
            app.repository.setPinned("f8", true)
            app.repository.save(ResourceNode("leaf", "f12", NodeType.ITEM, "深层收藏"), true)
            val top = app.repository.wheelEntries().filter { it.parentId == null }
            assertEquals("f8", top.first().id)
            assertEquals("f12", top.last().id)
        }
        val intent = Intent(app, WheelListActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<WheelListActivity>(intent).use { scenario ->
            waitFor("$prefix-8")
            compose.onNodeWithTag("wheel-search").performTextInput("-12")
            waitFor("$prefix-12")
            compose.onNodeWithText("$prefix-8").assertDoesNotExist()
            scenario.recreate()
            waitFor("$prefix-12")
            compose.onNodeWithText("$prefix-12").performClick()
            waitFor("深层收藏")
            compose.onNodeWithText("返回").performClick()
            waitFor("$prefix-8")
        }
    }

    @Test fun identicalTitlesExecuteOnlyTheTappedRow() {
        val name = "同名收藏"
        runBlocking {
            for (id in listOf("first", "second")) {
                app.repository.save(ResourceNode(id, null, NodeType.ITEM, name,
                    content = ResourceContent(text = id), action = ResourceAction(ActionType.COPY)), true)
            }
        }
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        val intent = Intent(app, WheelListActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<WheelListActivity>(intent).use {
            waitFor(name)
            compose.onAllNodesWithText(name).assertCountEquals(2)[1].performClick()
            compose.waitUntil(15000) {
                compose.waitForIdle()
                clipboard.primaryClip?.getItemAt(0)?.text?.toString() == "second"
            }
        }
    }

    @Test fun focusedFullNameOpensWithoutCopyAndDeletedItemIsNotExecuted() {
        val name = "一个很长的条目".repeat(23) + "最后一段"
        runBlocking {
            repeat(20) { app.repository.save(ResourceNode("f$it", null, NodeType.FOLDER, "收藏 $it"), true) }
            app.repository.save(ResourceNode("last", null, NodeType.ITEM, name,
                content = ResourceContent(text = "test only"), action = ResourceAction(ActionType.COPY)), true)
        }
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        val before = clipboard.primaryClip
        val intent = Intent(app, WheelListActivity::class.java)
            .putExtra(WheelListActivity.FOCUS, "last").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<WheelListActivity>(intent).use {
            waitFor(name)
            compose.onNodeWithText(name).assertIsDisplayed()
            assertEquals(before, clipboard.primaryClip)
            runBlocking { app.repository.delete("last") }
            compose.onNodeWithText(name).performClick()
            compose.waitUntil(15000) {
                compose.waitForIdle()
                ShadowToast.getTextOfLatestToast() == "收藏已变动，请重新选择"
            }
            assertEquals(before, clipboard.primaryClip)
        }
    }
}
