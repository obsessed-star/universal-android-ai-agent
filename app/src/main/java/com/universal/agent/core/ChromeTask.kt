package com.universal.agent.core

import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.Locale

/** Only whole, user-entered commands can trigger a local Chrome action. */
internal object ChromeTask {
    const val PACKAGE = "com.android.chrome"
    enum class Action { OPEN, NEW_TAB, SCROLL_DOWN, SCROLL_UP, BACK, FIND, SEARCH, URL }
    data class Request(val action: Action, val value: String = "")
    fun request(command: String): Request? = ChromeCommand.request(command)
    private val tr = Locale.forLanguageTag("tr")
    private val spaces = Regex("\\s+")
    private val open = Regex("""(?:(?:google )?chrome(?:'?[ui]| tarayıcısını)?|(?:(?:internet|web) )?taray[ıi]c[ıi](?:y[ıi]|s[ıi]n[ıi])?|browser) (?:aç|başlat|açar mısın|açabilir misin)|open (?:google chrome|chrome|(?:the )?browser)""")
    private val tab = Regex("""(?:(?:(?:google )?chrome'?da|taray[ıi]c[ıi]da) )?(?:bir )?yeni (?:bir )?sekme (?:aç|açar mısın|açabilir misin)|open (?:a )?new tab(?: in chrome)?""")

    fun parse(command: String): Action? {
        val text = command.trim().trimEnd('.', '!').replace('’', '\'').lowercase(tr).replace(spaces, " ")
        val request = if (text.endsWith(" mısın?")) text.dropLast(1) else text
        return when {
            open.matches(request) -> Action.OPEN
            tab.matches(request) -> Action.NEW_TAB
            else -> null
        }
    }

    // Never infer a browser control from arbitrary text rendered by a web page.
    internal fun isNewTabItem(node: JSONObject): Boolean =
        node.optString("viewId") in setOf("$PACKAGE:id/menu_item_text", "$PACKAGE:id/menu_item_title", "$PACKAGE:id/new_tab_menu_id") &&
            node.optBoolean("enabled") && node.optString("text").trim() in setOf("Yeni sekme", "New tab")

    internal fun newTabVisible(nodes: List<JSONObject>): Boolean = nodes.any {
        it.optString("viewId") in setOf("$PACKAGE:id/search_box_text", "$PACKAGE:id/fake_search_box",
            "$PACKAGE:id/ntp_content", "$PACKAGE:id/search_box", "$PACKAGE:id/most_visited_tiles_layout")
    } && nodes.none(::isNewTabItem)

    suspend fun run(action: Action, executor: AndroidToolExecutor, service: AgentAccessibilityService) {
        run(Request(action), executor, service)
    }

    suspend fun run(request: Request, executor: AndroidToolExecutor, service: AgentAccessibilityService): String {
        require(ChromeCommand.valid(request)) { "Chrome komutunu ve metni kontrol et." }
        val launch = executor.execute("launch_app", JSONObject().put("package", PACKAGE))
        check(launch.optBoolean("ok")) { "Google Chrome başlatılamadı. Chrome'un yüklü ve etkin olduğunu kontrol et." }
        check(withTimeoutOrNull(10_000) {
            while (!service.unlocked() || service.foregroundPackage() != PACKAGE) delay(150)
            true
        } == true) { "Chrome'un açıldığı doğrulanamadı" }
        return ChromeSteps(executor, service).perform(request)
    }
}
