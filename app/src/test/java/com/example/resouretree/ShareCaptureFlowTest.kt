package com.example.resouretree

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.example.resouretree.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareCaptureFlowTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as ResourceTreeApplication
    private fun nodes() = runBlocking { app.repository.all.first() }
    private fun send(text: String) = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text).setPackage(app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun waitText(text: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
    }

    @Test fun shareTargetSavesBiliOnceInSelectedFolderAfterRecreation() {
        val folder = ResourceNode("watch", null, NodeType.FOLDER, "周末看")
        runBlocking { app.repository.save(folder, true) }
        val before = nodes()
        val text = "【春天的旅行-哔哩哔哩】 https://b23.tv/Abc123"
        val intent = send(text).putExtra("target", "untrusted.app").putExtra("actionType", "LAUNCH_APP")
        val target = app.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).single()
        assertEquals(ShareCaptureActivity::class.java.name, target.activityInfo.name)
        assertTrue(target.activityInfo.exported)
        compose.setContent { Text("来源页面") }
        ActivityScenario.launch<ShareCaptureActivity>(intent).use { scenario ->
            waitText("收藏到外置收藏夹")
            compose.onNodeWithText("名称 *").assertTextContains("春天的旅行")
            compose.onNodeWithText("https://b23.tv/Abc123").assertExists()
            compose.onNodeWithText("名称 *").performTextReplacement("旅行攻略")
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("保存到 首页") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("保存到 首页").performScrollTo().performClick()
            compose.onNodeWithTag("destination-folder-watch").performClick()
            compose.onNodeWithText("选择此处").performClick()
            scenario.recreate()
            waitText("保存到 周末看")
            compose.onNodeWithText("名称 *").assertTextContains("旅行攻略")
            assertEquals(before, nodes())
            compose.onNodeWithText("保存").performClick()
            compose.waitUntil(15_000) {
                compose.waitForIdle()
                var finishing = false
                scenario.onActivity { finishing = it.isFinishing }
                finishing
            }
            val after = nodes()
            assertEquals(before.size + 1, after.size)
            val saved = after.single { it.name == "旅行攻略" }
            assertEquals(folder.id, saved.parentId)
            assertEquals(text, saved.content.text)
            assertEquals(ResourceAction(ActionType.OPEN_BILIBILI), saved.action)
        }
    }

    @Test fun cancelDoesNotSavePlainText() {
        val before = nodes()
        compose.setContent { Text("来源页面") }
        ActivityScenario.launch<ShareCaptureActivity>(send("今日摘录")).use {
            waitText("点击收藏时复制原文")
            compose.onNodeWithText("取消").performClick()
            compose.waitForIdle()
            assertEquals(before, nodes())
        }
    }

    @Test fun missingDestinationLogsFailureAndLetsUserRetryAtHome() {
        val folder = ResourceNode("old", null, NodeType.FOLDER, "私人文件夹")
        runBlocking { app.repository.save(folder, true) }
        val before = nodes().filterNot { it.id == folder.id }
        compose.setContent { Text("来源页面") }
        ActivityScenario.launch<ShareCaptureActivity>(send("私人摘录")).use {
            waitText("保存到 首页")
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("保存到 首页") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("保存到 首页").performScrollTo().performClick()
            compose.onNodeWithTag("destination-folder-old").performClick()
            compose.onNodeWithText("选择此处").performClick()
            runBlocking { app.repository.delete(folder.id) }
            waitText("保存到 目录不存在")
            compose.onNodeWithText("保存").performClick()
            waitText("导出分享日志")
            assertEquals(before, nodes())
            assertTrue(app.shareLog.report().contains("SAVE_FOLDER_MISSING"))
            assertFalse(app.shareLog.report().contains("私人"))
            compose.onNodeWithText("保存到 目录不存在").performScrollTo().performClick()
            compose.onNodeWithText("选择此处").performClick()
            compose.onNodeWithText("保存").performClick()
            compose.waitUntil(15_000) { nodes().size == before.size + 1 }
            val saved = nodes().single { it.name == "私人摘录" }
            assertNull(saved.parentId)
            assertEquals(ActionType.COPY, saved.action.type)
        }
    }

    @Test fun rejectedShareExportsOnlyFailureMetadataToChosenDocument() {
        val before = nodes()
        val uri = Uri.parse("content://test.exports/diagnostics")
        val output = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(uri, output)
        compose.setContent { Text("来源页面") }
        val intent = send("https://private.invalid/secret").setType("image/png")
            .setClass(app, ShareCaptureActivity::class.java).putExtra(Intent.EXTRA_TITLE, "private title")
        ActivityScenario.launch<ShareCaptureActivity>(intent).use { scenario ->
            waitText("导出分享日志")
            compose.onNodeWithText("保存").assertDoesNotExist()
            compose.onNodeWithText("导出分享日志").performScrollTo().performClick()
            scenario.onActivity { activity ->
                val shadow = shadowOf(activity)
                val request = shadow.nextStartedActivityForResult
                assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.action)
                assertEquals("text/plain", request.intent.type)
                shadow.receiveResult(request.intent, Activity.RESULT_OK, Intent().setData(uri))
            }
            compose.waitUntil(10_000) { output.size() > 0 }
            val report = output.toString("UTF-8")
            assertTrue(report.contains("RECEIVE_UNSUPPORTED"))
            assertFalse(report.contains("private"))
            assertFalse(report.contains("secret"))
            assertEquals(before, nodes())
        }
    }
}
