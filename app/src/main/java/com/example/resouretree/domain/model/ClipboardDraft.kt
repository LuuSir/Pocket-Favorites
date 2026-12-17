package com.example.resouretree.domain.model

data class ClipboardDraft(
    val token: String, val name: String, val text: String, val targets: List<String>,
    val actionType: ActionType = ActionType.COPY_AND_LAUNCH,
    // Pending drafts are matched again if a rule changes while another editor is open.
    val sourceText: String = text
) {
    fun target(installedPackages: Set<String>): String = if (actionType == ActionType.OPEN_WEBVIEW) "" else targets.firstOrNull { it in installedPackages } ?: targets.first()
}

object ClipboardDraftParser {
    fun parse(
        text: String, token: String, rules: List<ClipboardRule> = ClipboardRule.defaults,
        detectDouyin: Boolean = true
    ): ClipboardDraft? {
        val prefix = text.trimStart()
        val matching = rules.filter { it.matches(prefix) }
        val rule = matching.filter { it.enabled }.maxWithOrNull(
            compareBy<ClipboardRule> { it.specificity }.thenBy { it.matchType == ClipboardMatchType.PREFIX }
        )
        // Respect explicit copy rules and disabled matches. A web rule can use the clean link too.
        if (detectDouyin && (matching.isEmpty() || rule?.actionType == ActionType.OPEN_WEBVIEW)) {
            douyinShare(text)?.let { share ->
                val name = rule?.name.orEmpty().ifBlank { share.title ?: share.url.shortTitle() }
                return ClipboardDraft(token, name, share.url, emptyList(), ActionType.OPEN_WEBVIEW, text)
            }
        }
        if (rule == null) return null
        return ClipboardDraft(token, rule.name.ifBlank { prefix.lineSequence().first().shortTitle() }, text,
            if (rule.actionType == ActionType.OPEN_WEBVIEW) emptyList() else rule.targets, rule.actionType)
    }
}
