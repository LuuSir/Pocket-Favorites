package com.example.resouretree

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import com.example.resouretree.data.share.*
import com.example.resouretree.data.transfer.TreeJson
import com.example.resouretree.domain.action.ActionExecutor
import com.example.resouretree.domain.action.ActionResult
import com.example.resouretree.domain.action.AndroidContentSharer
import com.example.resouretree.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SharedTextTest {
    private fun send(text: CharSequence) =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)

    @Test fun biliCaptionPreservesOriginalAcrossBackupAndOpensOnlyTheLink() {
        listOf("https://b23.tv/q1AbC", "https://www.bilibili.com/video/BV1dQYs6JEbT/?t=12",
            "https://m.bilibili.com/video/BV1dQYs6JEbT").forEach { link ->
            val text = "【周末学摄影-哔哩哔哩】\n$link "
            val draft = send(SpannableString(text)).sharedText() as ShareInput.Draft
            assertEquals("周末学摄影", draft.name)
            assertEquals(text, draft.text)
            assertEquals(link, draft.url)
            assertNull(webUrl(text))
            val node = ResourceNode(UUID.randomUUID().toString(), null, NodeType.ITEM, draft.name,
                content = ResourceContent(text = draft.text), action = ResourceAction(draft.action))
            val codec = TreeJson()
            val restored = codec.toNodes(codec.decode(codec.encode(codec.toDto(listOf(node))))).single()
            assertEquals(node, restored)
            var opened = ""
            val executor = ActionExecutor({ fail("copy") }, { error("launch") }, web = { fail("unexpected web action") }, bilibili = { opened = it })
            assertTrue(executor.execute(restored.content, restored.action) is ActionResult.Success)
            assertEquals(link, opened)
        }
    }

    @Test fun plainUrlUsesSubjectAndSelectedTextStaysIntact() {
        val link = "https://example.org/articles/12"
        assertEquals(ShareInput.Draft("Read later", link, link),
            send(link).putExtra(Intent.EXTRA_SUBJECT, "Read later").sharedText())
        val text = "  first line\nsecond line\n"
        val clip = send("").apply { clipData = ClipData.newPlainText("label", text) }
        assertEquals(ShareInput.Draft("first line", text, null), clip.sharedText())
        val emoji = "a".repeat(79) + "🙂"
        assertEquals(emoji, (send(emoji + "123").sharedText() as ShareInput.Draft).name)
    }

    @Test fun ambiguousOrUnsafeCaptionsStayText() {
        listOf("https://example.org\nhttps://b23.tv/other", "标题 https://b23.tv/a https://b23.tv/b",
            "标题 https://b23.tv.evil.test/a", "标题 https://x@b23.tv/a", "标题 https://evil.test/?q=https://b23.tv/a",
            "javascript:alert(1)", "intent://b23.tv/x", "file:///private", "content://com.example/file").forEach {
            assertNull(it, (send(it).sharedText() as ShareInput.Draft).url)
        }
    }

    @Test fun rejectsUnexpectedOrOversizedPayloadsWithoutReadingContentUris() {
        val uri = Uri.parse("content://test/private")
        val unsupported = ShareInput.Rejected(ShareFailure.RECEIVE_UNSUPPORTED)
        assertEquals(unsupported, send("text").setAction(Intent.ACTION_VIEW).sharedText())
        assertEquals(unsupported, send("text").setType("image/png").sharedText())
        assertEquals(unsupported, send("text").putExtra(Intent.EXTRA_STREAM, uri).sharedText())
        assertEquals(ShareInput.Rejected(ShareFailure.RECEIVE_EMPTY),
            send(" ").apply { clipData = ClipData.newRawUri("test", uri) }.sharedText())
        assertEquals(ShareInput.Rejected(ShareFailure.RECEIVE_TOO_LARGE), send("a".repeat(100_001)).sharedText())
    }

    @Test fun outgoingFailureLogIsBoundedPersistentAndContainsNoMessageOrPath() {
        val context = RuntimeEnvironment.getApplication()
        val log = ShareLog(context)
        log.record(ShareFailure.RECEIVE_EMPTY)
        repeat(19) { log.record(ShareFailure.SAVE_FAILED) }
        val secret = "private-filename"
        val share = AndroidContentSharer(context, log)
        assertThrows(IllegalArgumentException::class.java) {
            share.share(ResourceContent(ContentType.FILE, path = "media/$secret", mimeType = "application/pdf"), "secret.app")
        }
        val report = ShareLog(context).report()
        assertEquals(20, report.lines().count { it.firstOrNull()?.isDigit() == true })
        assertTrue(report.contains("SEND_FAILED"))
        assertFalse(report.contains("RECEIVE_EMPTY"))
        assertFalse(report.contains(secret))
        assertFalse(report.contains("secret.app"))
    }
}
