package com.universal.agent.ui

/** A picker hint only. It never launches an app or grants access to a provider. */
internal object BrowserSuggestion {
    private fun pattern(value: String) = Regex(value, RegexOption.IGNORE_CASE)
    private val otherApp = pattern("""\b(?:firefox|brave|opera|edge|safari|vivaldi|yandex|duckduckgo|samsung internet|google (?:maps|play|drive|photos|lens|haritalar|fotoğraflar))\b""")
    private const val browser = """(?:(?:google )?chrome|tarayıcı|browser)"""
    private val scoped = pattern(
        """\b(?:$browser['’]?(?:da|de|nda|nde|yla|yle)|$browser (?:ile|üzerinden)|(?:web|internet|google)['’]?(?:de|te|da|ta)|(?:in|using|via|with|on) (?:the )?(?:$browser|web|internet|google))\b"""
    )
    private val navigation = pattern(
        """(?:^(?:open|launch|use|start) (?:the )?$browser\b|^(?:search|browse) (?:the )?(?:web|internet|google)\b|(?:$browser['’]?(?:u|ı|yı|sını)?|web sitesini|internet sitesini) (?:aç|başlat|kullan)$)"""
    )
    private val address = pattern(
        """^(?:(?:open|visit|go to|browse) )?(?:https?://\S+|www\.\S+|(?:[a-z0-9-]+\.)+(?:com|org|net|tr|edu|gov|io|dev)(?:/\S*)?)(?: (?:aç|adresine git|sitesini aç))?$"""
    )

    fun matches(command: String): Boolean {
        // Android's regex case folding can miss Turkish capital dotted I.
        val goal = command.trim().trimEnd('.', '!', '?').replace('İ', 'i').replace(Regex("""\s+"""), " ")
        return !otherApp.containsMatchIn(goal) &&
            (scoped.containsMatchIn(goal) || navigation.containsMatchIn(goal) || address.matches(goal))
    }
}
