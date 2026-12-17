package com.example.resouretree.domain.model

/** Web actions accept a single web address, never executable or local-file schemes. */
fun webUrl(text: String): String? = runCatching {
    val value = text.trim()
    val uri = java.net.URI(value)
    require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true))
    require(!uri.host.isNullOrBlank() && uri.rawUserInfo == null)
    require(uri.port == -1 || uri.port in 1..65535)
    value
}.getOrNull()

enum class BiliLink { SHORT, VIDEO }

private val shortPath = Regex("/[a-zA-Z0-9_-]+/?")
private val videoPath = Regex("/video/(BV[a-zA-Z0-9]{10}|av[0-9]+)/?")

fun biliLink(url: String): BiliLink? {
    val uri = java.net.URI(webUrl(url) ?: return null)
    if (!uri.scheme.equals("https", true) || uri.port != -1) return null
    return when (uri.host.lowercase()) {
        "b23.tv" -> BiliLink.SHORT.takeIf { shortPath.matches(uri.rawPath) }
        "bilibili.com", "www.bilibili.com", "m.bilibili.com" ->
            BiliLink.VIDEO.takeIf { videoPath.matches(uri.rawPath) }
        else -> null
    }
}

/** Keep the original caption in the item. WebView itself only ever receives a single validated URL. */
fun itemWebUrl(text: String): String? {
    webUrl(text)?.let { return it }
    douyinShare(text)?.let { return it.url }
    val value = text.trimEnd()
    val start = value.indexOf("https://", ignoreCase = true)
    if (start <= 0 || !(value[start - 1].isWhitespace() || value[start - 1] == '】')) return null
    if (value.substring(0, start).contains("://") || value.indexOf("://", start + 8) != -1) return null
    return value.substring(start).takeIf { biliLink(it) != null }
}

fun ActionType.checkedUrl(text: String): String? = itemWebUrl(text)?.takeIf {
    this == ActionType.OPEN_WEBVIEW || (this == ActionType.OPEN_BILIBILI && biliLink(it) != null)
}
