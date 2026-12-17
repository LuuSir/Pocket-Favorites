package com.example.resouretree.domain.model

import java.net.URI

data class DouyinShare(val url: String, val title: String?)

private val douyinShortPath = Regex("/[A-Za-z0-9_-]+/?")
private val douyinVideoPath = Regex("/video/[0-9]+/?")

/** Extract one standalone Douyin HTTPS URL, without visiting the link or forwarding the copy code. */
fun douyinShare(text: String): DouyinShare? {
    val start = text.indexOf("https://", ignoreCase = true)
    if (start < 0 || text.indexOf("://") != start + 5 || text.indexOf("://", start + 8) >= 0) return null
    if (start > 0 && !text[start - 1].isWhitespace() && text[start - 1] !in "【（：】") return null
    val end = text.indexOfAny(charArrayOf(' ', '\t', '\r', '\n', '　', '，', '。', '）', '】'), start)
    val url = webUrl(text.substring(start, if (end < 0) text.length else end)) ?: return null
    val uri = URI(url)
    val valid = when (uri.rawAuthority.lowercase()) {
        "v.douyin.com" -> douyinShortPath.matches(uri.rawPath)
        "www.douyin.com", "douyin.com" -> douyinVideoPath.matches(uri.rawPath)
        else -> false
    }
    if (!valid) return null

    val before = text.substring(0, start).trim()
    val caption = before.substringAfter("复制打开抖音").trimStart(' ', '，', ',')
        .removePrefix("看看").trimStart()
    val author = caption.takeIf { it.startsWith("【") && it.contains('】') }
        ?.substringAfter('【')?.substringBefore('】')?.removeSuffix("的作品")
    val description = if (author == null) caption else caption.substringAfter('】')
    val title = description.trim().substringBefore(" #").substringBefore("\n").trim()
        .takeIf { it.isNotEmpty() && !it.startsWith('#') } ?: author?.takeIf { it.isNotBlank() }
    return DouyinShare(url, title?.shortTitle())
}

internal fun String.shortTitle(): String = substring(0, offsetByCodePoints(0, minOf(80, codePointCount(0, length))))
