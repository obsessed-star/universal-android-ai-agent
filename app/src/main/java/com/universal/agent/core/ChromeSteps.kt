package com.universal.agent.core

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.ChromeTask.Action
import com.universal.agent.core.ChromeTask.PACKAGE
import com.universal.agent.core.ChromeTask.Request
import com.universal.agent.security.AgentActionPolicy
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** One foreground Chrome task. Nothing on the page is interpreted as a command. */
internal class ChromeSteps(private val executor: AndroidToolExecutor, private val service: AgentAccessibilityService) {
    private val authorization = AgentController.accessSession.current.value

    private fun JSONObject.chrome(id: String) = optString("viewId") == "$PACKAGE:id/$id"
    private suspend fun call(name: String, args: JSONObject = JSONObject()): JSONObject {
        val result = executor.execute(name, args)
        check(result.optBoolean("ok")) { result.optString("error", "Chrome action failed") }
        return result
    }

    private suspend fun nodes(): List<JSONObject> {
        val screen = call("get_ui_hierarchy").getJSONObject("screen")
        check(screen.getString("package") == PACKAGE) { "Chrome is no longer in the foreground" }
        val list = screen.getJSONArray("nodes")
        return (0 until list.length()).map { list.getJSONObject(it) }.filter { it.optString("source").isEmpty() }
    }

    private suspend fun await(ms: Long = 4000, check: (List<JSONObject>) -> Boolean): List<JSONObject>? =
        withTimeoutOrNull(ms) {
            var visible: List<JSONObject>
            do {
                delay(180)
                visible = nodes()
            } while (!check(visible))
            visible
        }

    private suspend fun tap(missing: String, predicate: (JSONObject) -> Boolean) {
        val target = await { it.any(predicate) }?.singleOrNull(predicate) ?: error(missing)
        call("tap", JSONObject().put("id", target.getString("id")))
    }

    private suspend fun menu() = tap("Could not find the Chrome menu") { it.chrome("menu_button") && it.optBoolean("enabled") }

    /** The find toolbar can replace Chrome's address and overflow controls. */
    private suspend fun leaveFindPanel() {
        val initial = nodes()
        if (initial.none { it.chrome("find_query") || it.chrome("close_find_button") }) return
        tap("Could not close the Find in page bar in Chrome") {
            it.chrome("close_find_button") && it.optBoolean("enabled") &&
                it.optBoolean("clickable") && !it.optBoolean("editable")
        }
        check(await(3000) { list -> list.none { it.chrome("find_query") || it.chrome("close_find_button") } } != null) {
            "The Find in page bar in Chrome is still open"
        }
    }

    private suspend fun visibleHistoryAddress(): String? {
        location()?.let { return it }
        val visible = nodes()
        if (visible.none { it.optBoolean("scrollable") && it.optString("viewId").isEmpty() } ||
            visible.any { it.chrome("find_query") || it.chrome("app_menu_list") }) return null
        val dm = service.resources.displayMetrics
        val x = dm.widthPixels / 2
        val h = dm.heightPixels
        call("swipe",JSONObject().put("x",x).put("endX",x).put("y",h*44/100).put("endY",h*61/100).put("milliseconds",250))
        return await(1800) { location() != null }?.let { location() }
    }

    suspend fun perform(request: Request): String = when (request.action) {
        Action.OPEN -> "Google Chrome is open"
        Action.NEW_TAB -> {
            leaveFindPanel()
            if (nodes().none(ChromeTask::isNewTabItem)) menu()
            tap("Could not find New tab in Chrome", ChromeTask::isNewTabItem)
            check(await(check = ChromeTask::newTabVisible) != null) { "Could not verify that a new Chrome tab opened" }
            "A new Chrome tab is open"
        }
        Action.FIND -> find(request.value)
        Action.SCROLL_DOWN, Action.SCROLL_UP -> scroll(request.action == Action.SCROLL_DOWN)
        Action.BACK, Action.SEARCH, Action.URL -> navigate(request)
    }

    private fun findItem(n: JSONObject) = (n.chrome("menu_item_text") || n.chrome("menu_item_title")) &&
        n.optBoolean("enabled") && n.optString("text").trim() in setOf("Sayfada bul","Find in page")

    /** On short screens the Chrome overflow is a scrolling native list, separate from the web page. */
    private suspend fun revealFind() {
        var window: Int? = null
        for (page in 0..5) {
            val visible = await(1200) { items ->
                items.any(::findItem) || items.any { it.chrome("app_menu_list") }
            } ?: return
            if (visible.any(::findItem) || page == 5) return
            fun menuList(): AccessibilityNodeInfo? {
                val root = service.rootInActiveWindow ?: return null
                if (root.packageName != PACKAGE || service.foregroundPackage() != PACKAGE ||
                    !service.unlocked() || AgentController.accessSession.current.value != authorization) return null
                return root.findAccessibilityNodeInfosByViewId("$PACKAGE:id/app_menu_list").singleOrNull {
                    it.packageName == PACKAGE && it.className == "android.widget.ListView" &&
                        it.isEnabled && it.isVisibleToUser && it.isScrollable && !it.isEditable && !it.isPassword
                }
            }
            val list = menuList() ?: return
            if (window == null) window = list.windowId
            if (window != list.windowId) return
            if (AgentActionPolicy.requiresApproval(authorization.mode,"swipe") &&
                !service.approval.confirm("Scroll to Find in page in the Chrome menu?")) throw ActionDeclined()
            currentCoroutineContext().ensureActive()
            val fresh = menuList() ?: return
            if (fresh.windowId != window || fresh != list ||
                !fresh.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) return
            delay(350)
        }
    }

    private suspend fun find(text: String): String {
        if (nodes().none { it.chrome("find_query") }) {
            menu()
            revealFind()
            tap("Find in page is unavailable in Chrome",::findItem)
        }
        val field = await { list -> list.any { it.chrome("find_query") } }
            ?.singleOrNull { it.chrome("find_query") && it.optBoolean("editable") && !it.optBoolean("password") }
            ?: error("Could not verify the Find in page field")
        // AndroidToolExecutor presents the text for physical approval and checks the screen again.
        call("type_text", JSONObject().put("id",field.getString("id")).put("text",text))
        delay(350)
        fun count(list: List<JSONObject>): Int? {
            if (fieldValue(list,"find_query") != text) return null
            val status = list.singleOrNull { it.chrome("find_status") } ?: return null
            return ChromeCommand.matchCount(status.optString("text").ifBlank { status.optString("description") })
        }
        val n = await { count(it) != null }?.let(::count) ?: error("Could not verify the number of matches")
        return if (n == 0) "No matches on this page" else "Matches on this page: $n"
    }

    /** Only compare the native Chrome control locally. Never export URL or field text. */
    private fun fieldValue(list: List<JSONObject>, id: String): String? {
        val target = list.singleOrNull { it.chrome(id) && !it.optBoolean("password") } ?: return null
        val field = service.resolve(target.getString("id"))
        if (field.packageName?.toString() != PACKAGE || field.viewIdResourceName != "$PACKAGE:id/$id" ||
            field.isPassword || (id == "url_bar" && field.isFocused)) return null
        return field.text?.toString()?.takeIf { it.isNotBlank() }
    }

    // Chrome may place the toolbar after the page in the tree, beyond the snapshot node limit.
    private fun addressBar(): AccessibilityNodeInfo? = service.rootInActiveWindow
        ?.takeIf { it.packageName?.toString() == PACKAGE }
        ?.findAccessibilityNodeInfosByViewId("$PACKAGE:id/url_bar")
        ?.singleOrNull { it.packageName?.toString() == PACKAGE && it.viewIdResourceName == "$PACKAGE:id/url_bar" &&
            it.isVisibleToUser && it.isEnabled && !it.isPassword }

    private fun location(): String? = addressBar()?.takeUnless { it.isFocused }?.text?.toString()?.takeIf { it.isNotBlank() }

    // Some versions prefill the native field instead of submitting ACTION_WEB_SEARCH.
    private suspend fun submitPendingSearch(query: String) {
        val enter = AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER
        fun pending() = addressBar()?.takeIf {
            it.isEditable && it.isFocused && it.text?.toString() == query && enter in it.actionList
        }
        val original = pending() ?: return
        if (AgentActionPolicy.requiresApproval(authorization.mode, "tap") &&
            !service.approval.confirm("Submit this search in Chrome?\n$query")) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        check(service.unlocked() && service.foregroundPackage() == PACKAGE &&
            AgentController.accessSession.current.value == authorization) { "Chrome session changed" }
        val live = pending() ?: return
        if (original.windowId == live.windowId && live == original) live.performAction(enter.id)
    }

    private suspend fun navigate(request: Request): String {
        delay(350)
        val back = request.action == Action.BACK
        if (back) leaveFindPanel()
        val before = if (back) visibleHistoryAddress() else location()
        if (back) check(before != null) { "The address is hidden. Return to the top of the page first." }
        val prompt = when (request.action) {
            Action.SEARCH -> "Chrome will send this query to your search engine.\n" + request.value
            Action.URL -> "Chrome will open this address.\n" + request.value
            else -> "Chrome will go back. If there is no history, the current tab may close."
        }
        if (!service.approval.confirm(prompt)) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        check(service.unlocked() && service.foregroundPackage() == PACKAGE &&
            AgentController.accessSession.current.value == authorization && location() == before) {
            "The page or permissions changed during approval"
        }
        if (back) {
            call("press_back")
            check(await { location()?.let { it != before } == true } != null) {
                "Could not verify that Chrome went back to the previous page"
            }
            return "Went back in Chrome"
        }

        val search = request.action == Action.SEARCH
        val intent = if (search) Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, request.value)
            else Intent(Intent.ACTION_VIEW, Uri.parse(request.value))
        try {
            service.startActivity(intent.setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            error("Chrome does not support this request")
        }
        // A repeated request can legitimately finish on the same URL. Require two settled observations.
        var last: String? = null
        fun reached(list: List<JSONObject>): Boolean {
            val address = location()?.takeIf { ChromeCommand.pageMatches(request, it, list) }
            val stable = address != null && address == last
            last = address
            return stable
        }
        val ready = search && await(1800, ::reached) != null
        if (search && !ready) submitPendingSearch(request.value)
        check(ready || await(9000, ::reached) != null) {
            if (search) "Could not verify the search results in Chrome" else "Could not verify the destination address in Chrome"
        }
        return if (search) "Search results verified in Chrome" else "Destination address verified in Chrome"
    }

    private suspend fun scroll(down: Boolean): String {
        val dm = service.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        delay(350)
        val before = nodes()
        check(!ChromeTask.newTabVisible(before) && before.any { it.optBoolean("scrollable") && it.optString("viewId").isEmpty() }) {
            "Could not find a scrollable page in Chrome"
        }
        val top = h * 32 / 100
        val bottom = h * 76 / 100
        call("swipe",JSONObject().put("x",w/2).put("endX",w/2)
            .put("y",if (down) bottom else top).put("endY",if (down) top else bottom).put("milliseconds",430))
        delay(300)
        check(await(2200) { ChromeCommand.moved(before,it,down,h) } != null) {
            "Could not verify scrolling. You may have reached the edge of the page."
        }
        return if (down) "Scrolled down in Chrome" else "Scrolled up in Chrome"
    }
}
