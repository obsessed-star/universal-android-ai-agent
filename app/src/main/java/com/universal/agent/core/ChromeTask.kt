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
    enum class Action { OPEN, NEW_TAB }
    private val tr = Locale.forLanguageTag("tr")
    private val spaces = Regex("\\s+")
    private val open = Regex("""(?:(?:google )?chrome(?:'?[ui])?|(?:(?:internet|web) )?taray[ıi]c[ıi](?:y[ıi]|s[ıi]n[ıi])?|browser) (?:aç|başlat)|open (?:google chrome|chrome|(?:the )?browser)""")
    private val tab = Regex("""(?:(?:(?:google )?chrome'?da|taray[ıi]c[ıi]da) )?yeni (?:bir )?sekme aç|open (?:a )?new tab(?: in chrome)?""")

    fun parse(command: String): Action? {
        val text = command.trim().trimEnd('.', '!').replace('’', '\'').lowercase(tr).replace(spaces, " ")
        return when {
            open.matches(text) -> Action.OPEN
            tab.matches(text) -> Action.NEW_TAB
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
        val launch = executor.execute("launch_app", JSONObject().put("package", PACKAGE))
        check(launch.optBoolean("ok")) { "Google Chrome başlatılamadı. Chrome'un yüklü ve etkin olduğunu kontrol et." }
        check(withTimeoutOrNull(10_000) {
            while (!service.unlocked() || service.foregroundPackage() != PACKAGE) delay(150)
            true
        } == true) { "Chrome'un açıldığı doğrulanamadı" }
        if (action == Action.OPEN) return

        suspend fun awaitNodes(condition: (List<JSONObject>) -> Boolean): List<JSONObject>? = withTimeoutOrNull(4_000) {
            var nodes: List<JSONObject>
            do {
                delay(180)
                val screen = executor.execute("get_ui_hierarchy", JSONObject()).optJSONObject("screen") ?: return@withTimeoutOrNull null
                check(screen.optString("package") == PACKAGE)
                val list = screen.getJSONArray("nodes")
                nodes = (0 until list.length()).map { list.getJSONObject(it) }
            } while (!condition(nodes))
            nodes
        }
        suspend fun tap(missing: String, matches: (JSONObject) -> Boolean) {
            val target = awaitNodes { it.any(matches) }?.singleOrNull(matches) ?: error(missing)
            val result = executor.execute("tap", JSONObject().put("id", target.getString("id")))
            check(result.optBoolean("ok")) { result.optString("error", missing) }
        }
        tap("Chrome menüsü bulunamadı") { it.optString("viewId") == "$PACKAGE:id/menu_button" && it.optBoolean("enabled") }
        tap("Chrome'da Yeni sekme seçeneği bulunamadı", ::isNewTabItem)
        check(awaitNodes(::newTabVisible) != null) { "Chrome'da yeni sekme açıldığı doğrulanamadı" }
    }
}
