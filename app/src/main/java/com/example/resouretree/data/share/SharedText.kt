package com.example.resouretree.data.share

import android.content.Intent
import com.example.resouretree.domain.model.ActionType
import com.example.resouretree.domain.model.biliLink
import com.example.resouretree.domain.model.itemWebUrl
import com.example.resouretree.domain.model.douyinShare
import com.example.resouretree.domain.model.shortTitle

sealed interface ShareInput {
    data class Draft(val name: String, val text: String, val url: String?) : ShareInput {
        val action = when {
            url == null -> ActionType.COPY
            biliLink(url) != null -> ActionType.OPEN_BILIBILI
            else -> ActionType.OPEN_WEBVIEW
        }
    }
    data class Rejected(val reason: ShareFailure) : ShareInput
}

/** Only read plain text. Never dereference a URI or accept action/target extras from another app. */
fun Intent.sharedText(): ShareInput {
    try {
        if (action != Intent.ACTION_SEND || type != "text/plain" || hasExtra(Intent.EXTRA_STREAM)) {
            return ShareInput.Rejected(ShareFailure.RECEIVE_UNSUPPORTED)
        }
        val text = getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            ?: clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.text?.toString()
        if (text.isNullOrBlank()) return ShareInput.Rejected(ShareFailure.RECEIVE_EMPTY)
        if (text.length > 100_000) return ShareInput.Rejected(ShareFailure.RECEIVE_TOO_LARGE)

        val douyin = douyinShare(text)
        val url = douyin?.url ?: itemWebUrl(text)
        val caption = if (url != null) text.substringBefore(url).trim() else ""
        val subject = sequenceOf(Intent.EXTRA_SUBJECT, Intent.EXTRA_TITLE)
            .mapNotNull { getCharSequenceExtra(it)?.toString()?.trim() }
            .firstOrNull { it.isNotBlank() && it != url }.orEmpty()
        val title = caption.ifBlank { subject }.ifBlank { text.trim() }
            .lineSequence().first().trim().removeSurrounding("【", "】").removeSuffix("-哔哩哔哩")
            .trim().ifBlank { url ?: text.trim() }
        return ShareInput.Draft(douyin?.title ?: title.shortTitle(), douyin?.url ?: text, url)
    } catch (_: RuntimeException) {
        return ShareInput.Rejected(ShareFailure.RECEIVE_UNREADABLE)
    }
}
