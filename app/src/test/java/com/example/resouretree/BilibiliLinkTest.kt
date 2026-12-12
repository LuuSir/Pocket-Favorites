package com.example.resouretree

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import com.example.resouretree.data.transfer.TreeJson
import com.example.resouretree.domain.action.AndroidWebPageOpener
import com.example.resouretree.domain.action.openInBilibili
import com.example.resouretree.domain.model.*
import com.example.resouretree.ui.web.WebNavigation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BilibiliLinkTest {
    private val video = "https://www.bilibili.com/video/BV1dQYs6JEbT/?p=2&t=38"
    private val short = "https://b23.tv/qAbC123"

    @Test fun dispatchesOnlyTheOriginalLinkToKnownClientsInOrder() {
        for (url in listOf(video, short, "https://m.bilibili.com/video/av12345")) {
            val sent = mutableListOf<Intent>()
            assertTrue(openInBilibili(url) { intent ->
                sent += intent
                if (sent.size == 1) throw ActivityNotFoundException()
            })
            assertEquals(listOf("tv.danmaku.bili", "com.bilibili.app.in"), sent.map { it.`package` })
            sent.forEach {
                assertEquals(Intent.ACTION_VIEW, it.action)
                assertEquals(url, it.dataString)
                assertTrue(it.hasCategory(Intent.CATEGORY_BROWSABLE))
                assertNull(it.component)
                assertNull(it.extras)
            }
        }
    }

    @Test fun rejectsUntrustedDestinationsAndImportedTargets() {
        listOf("http://b23.tv/abc", "https://b23.tv.example.org/abc", "https://b23.tv:444/abc",
            "https://example.org/video/BV1dQYs6JEbT", "https://b23.tv@evil.test/abc",
            "https://www.bilibili.com/account", "https://www.bilibili.com/video/../../abc",
            "bilibili://video/1234", "intent://video/1234").forEach { url ->
            assertFalse(openInBilibili(url) { fail(url) })
            assertNull(ActionType.OPEN_BILIBILI.checkedUrl(url))
        }
        fun backup(text: String) = """{"schemaVersion":2,"roots":[{"type":"item","name":"video",
            "content":{"type":"TEXT","text":"$text"},"action":{"type":"OPEN_BILIBILI","target":"evil.app"}}]}"""
        val codec = TreeJson()
        assertEquals("", codec.toNodes(codec.decode(backup(video))).single().action.target)
        assertThrows(IllegalArgumentException::class.java) { codec.decode(backup("https://example.org")) }
    }

    @Test fun webActionStaysInAppAndMissingClientsFallBackToTheOriginalWebPage() {
        val sent = mutableListOf<Intent>()
        val context = object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            override fun getApplicationContext() = this
            override fun startActivity(intent: Intent) {
                sent += intent
                if (intent.`package` != null) throw SecurityException()
            }
        }
        AndroidWebPageOpener(context).open(video)
        assertEquals(WebPageActivity::class.java.name, sent.single().component!!.className)
        assertFalse(sent.single().getBooleanExtra("biliRedirect", false))
        sent.clear()
        AndroidWebPageOpener(context, preferBilibili = true).open(short)
        assertEquals(3, sent.size)
        assertEquals(WebPageActivity::class.java.name, sent.last().component!!.className)
        assertEquals(short, sent.last().getStringExtra("url"))
        assertTrue(sent.last().getBooleanExtra("biliRedirect", false))
    }

    @Test fun onlyFirstTopLevelShortLinkRedirectCanRetryNativeLaunch() {
        val sent = mutableListOf<Intent>()
        var finished = false
        val handler = WebNavigation({ sent += it }, {}, {}, { finished = true })
        assertFalse(handler.navigate(video, mainFrame = false, hasGesture = false, redirect = true))
        assertTrue(sent.isEmpty())
        assertTrue(handler.navigate(video, mainFrame = true, hasGesture = false, redirect = true))
        assertTrue(finished)
        assertFalse(handler.navigate(video, mainFrame = true, hasGesture = false, redirect = true))
        assertEquals(video, sent.single().dataString)
        val noClient = WebNavigation({ throw ActivityNotFoundException() }, {}, {}, { fail("keep web fallback") })
        assertFalse(noClient.navigate(video, mainFrame = true, hasGesture = false, redirect = true))
    }
}
