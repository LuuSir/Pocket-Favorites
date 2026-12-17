package com.example.resouretree

import android.content.ClipData
import android.content.Intent
import com.example.resouretree.data.clipboard.ClipboardDraftInbox
import com.example.resouretree.data.clipboard.ClipboardRuleStore
import com.example.resouretree.data.share.ShareInput
import com.example.resouretree.data.share.sharedText
import com.example.resouretree.domain.action.ActionExecutor
import com.example.resouretree.domain.action.ActionResult
import com.example.resouretree.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DouyinShareTest {
    private val url = "https://v.douyin.com/Demo-X_12/"
    private val message = "< 3.33 复制打开抖音，看看【示例作者的作品】自制小夜灯 # 电子... $url ABC:/ 01/02 x@y :1pm "

    @Test fun clipboardAndShareSheetExtractOneCleanLinkAndTitle() {
        val draft = requireNotNull(ClipboardDraftParser.parse(message, "token"))
        assertEquals("自制小夜灯", draft.name)
        assertEquals(url, draft.text)
        assertEquals(message, draft.sourceText)
        assertTrue(draft.targets.isEmpty())
        assertEquals(ActionType.OPEN_WEBVIEW, draft.actionType)
        val input = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
        assertEquals(ShareInput.Draft("自制小夜灯", url, url), input.sharedText())
        var opened = ""
        val executor = ActionExecutor({ fail("copy") }, { error("launch") }, web = { opened = it })
        val result = executor.execute(ResourceContent(text = message), ResourceAction(ActionType.OPEN_WEBVIEW))
        assertTrue(result is ActionResult.Success)
        assertEquals(url, opened)
        assertNull(ActionType.OPEN_BILIBILI.checkedUrl(message))
        assertNull(webUrl(message))
    }

    @Test fun handlesBareLinksMultilineCaptionsAndFullVideoAddresses() {
        assertEquals(DouyinShare(url, null), douyinShare(url))
        assertEquals(url, ClipboardDraftParser.parse(url, "t")?.name)
        assertEquals("一门 C# 课", douyinShare("看看【作者的作品】一门 C# 课\n$url\n口令")?.title)
        assertEquals("作者", douyinShare("【作者的作品】 #标签 $url")?.title)
        val longLink = "https://www.douyin.com/video/1234567890123456789?from=share"
        assertEquals(DouyinShare(longLink, "视频"), douyinShare("视频 $longLink 复制"))
    }

    @Test fun spoofedAmbiguousOrNestedUrlsNeverTriggerTheBuiltinRule() {
        listOf("https://v.douyin.com.evil.test/abc", "https://v.douyin.com@evil.test/abc",
            "https://x@v.douyin.com/abc", "https://v.douyin.com:8443/abc", "https://v.douyin.com/",
            "https://example.org/?next=$url", "https://v.douyin.com/abc/def", "http://v.douyin.com/abc",
            "https://www.douyin.com/account", "javascript:$url", "$url http://example.org",
            "$url $url", "abc$url", "https://v.douyin.com/abc%2Fxyz").forEach {
            assertNull(it, douyinShare(it))
            assertNull(it, ClipboardDraftParser.parse(it, "t"))
        }
    }

    @Test fun customActionsDisabledMatchesAndNamesAreRespected() {
        val rule = ClipboardRule("custom", "*https://v.douyin.com/*", "我的视频", listOf("com.test.app"),
            matchType = ClipboardMatchType.WILDCARD)
        val copy = requireNotNull(ClipboardDraftParser.parse(message, "t", listOf(rule)))
        assertEquals(message, copy.text)
        assertEquals(ActionType.COPY_AND_LAUNCH, copy.actionType)
        assertNull(ClipboardDraftParser.parse(message, "t", listOf(rule.copy(enabled = false))))
        val web = rule.copy(actionType = ActionType.OPEN_WEBVIEW)
        val draft = requireNotNull(ClipboardDraftParser.parse(message, "t", listOf(web)))
        assertEquals("我的视频", draft.name)
        assertEquals(url, draft.text)
        assertEquals(message, ClipboardDraftParser.parse(message, "t", listOf(web), detectDouyin = false)?.text)
    }

    @Test fun switchSurvivesRestartWithoutRewritingCustomRules() {
        val context = RuntimeEnvironment.getApplication()
        val store = ClipboardRuleStore(context)
        val clip = ClipData.newPlainText("external", message)
        val before = store.rules.value
        assertEquals(url, ClipboardDraftInbox(context, store).read(clip, explicit = true)?.text)
        store.setDouyinEnabled(false)
        val restored = ClipboardRuleStore(context)
        assertFalse(restored.douyinEnabled.value)
        assertEquals(before, restored.rules.value)
        val inbox = ClipboardDraftInbox(context, restored)
        assertNull(inbox.read(clip, explicit = true))
        assertNull(inbox.read(clip))
        restored.setDouyinEnabled(true)
        assertEquals(url, inbox.read(clip)?.text)
    }
}
