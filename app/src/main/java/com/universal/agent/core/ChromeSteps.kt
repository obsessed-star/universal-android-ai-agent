package com.universal.agent.core

import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.ChromeTask.Action
import com.universal.agent.core.ChromeTask.PACKAGE
import com.universal.agent.core.ChromeTask.Request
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
        check(result.optBoolean("ok")) { result.optString("error", "Chrome işlemi başarısız") }
        return result
    }

    private suspend fun nodes(): List<JSONObject> {
        val screen = call("get_ui_hierarchy").getJSONObject("screen")
        check(screen.getString("package") == PACKAGE) { "Chrome artık önde değil" }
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

    private suspend fun menu() = tap("Chrome menüsü bulunamadı") { it.chrome("menu_button") && it.optBoolean("enabled") }

    suspend fun perform(request: Request): String = when (request.action) {
        Action.OPEN -> "Google Chrome açık"
        Action.NEW_TAB -> {
            menu()
            tap("Chrome'da Yeni sekme seçeneği bulunamadı", ChromeTask::isNewTabItem)
            check(await(check = ChromeTask::newTabVisible) != null) { "Chrome'da yeni sekme açıldığı doğrulanamadı" }
            "Chrome'da yeni sekme açık"
        }
        Action.FIND -> find(request.value)
        Action.SCROLL_DOWN, Action.SCROLL_UP -> scroll(request.action == Action.SCROLL_DOWN)
        Action.BACK, Action.SEARCH, Action.URL -> navigate(request)
    }

    private suspend fun find(text: String): String {
        if (nodes().none { it.chrome("find_query") }) {
            menu()
            tap("Chrome'da Sayfada bul seçeneği bulunamadı") {
                (it.chrome("menu_item_text") || it.chrome("menu_item_title")) && it.optBoolean("enabled") &&
                    it.optString("text").trim() in setOf("Sayfada bul","Find in page")
            }
        }
        val field = await { list -> list.any { it.chrome("find_query") } }
            ?.singleOrNull { it.chrome("find_query") && it.optBoolean("editable") && !it.optBoolean("password") }
            ?: error("Sayfada bul alanı doğrulanamadı")
        // AndroidToolExecutor presents the text for physical approval and checks the screen again.
        call("type_text", JSONObject().put("id",field.getString("id")).put("text",text))
        delay(350)
        fun count(list: List<JSONObject>): Int? {
            if (fieldValue(list,"find_query") != text) return null
            val status = list.singleOrNull { it.chrome("find_status") } ?: return null
            return ChromeCommand.matchCount(status.optString("text").ifBlank { status.optString("description") })
        }
        val n = await { count(it) != null }?.let(::count) ?: error("Eşleşme sayısı doğrulanamadı")
        return if (n == 0) "Sayfada eşleşme yok" else "Sayfada $n eşleşme var"
    }

    /** Only compare the native Chrome control locally. Never export URL or field text. */
    private fun fieldValue(list: List<JSONObject>, id: String): String? {
        val target = list.singleOrNull { it.chrome(id) && !it.optBoolean("password") } ?: return null
        val field = service.resolve(target.getString("id"))
        if (field.packageName?.toString() != PACKAGE || field.viewIdResourceName != "$PACKAGE:id/$id" ||
            field.isPassword || (id == "url_bar" && field.isFocused)) return null
        return field.text?.toString()?.takeIf { it.isNotBlank() }
    }

    private suspend fun navigate(request: Request): String {
        delay(350)
        val before = fieldValue(nodes(),"url_bar")
        val back = request.action == Action.BACK
        if (back) check(before != null) { "Adres görünmüyor. Önce sayfanın üstüne dön." }
        val prompt = when (request.action) {
            Action.SEARCH -> "Chrome bu sorguyu arama motoruna gönderecek.\n" + request.value
            Action.URL -> "Chrome bu web adresini açacak.\n" + request.value
            else -> "Chrome'da geri dönülecek. Geçmiş boşsa etkin sekme kapanabilir."
        }
        if (!service.approval.confirm(prompt)) throw ActionDeclined()
        currentCoroutineContext().ensureActive()
        check(service.unlocked() && service.foregroundPackage() == PACKAGE &&
            AgentController.accessSession.current.value == authorization && fieldValue(nodes(),"url_bar") == before) {
            "Onay sırasında sayfa veya erişim değişti"
        }
        if (back) {
            call("press_back")
            check(await { list -> fieldValue(list,"url_bar")?.let { it != before } == true } != null) {
                "Önceki sayfaya dönüldüğü doğrulanamadı"
            }
            return "Chrome'da geri dönüldü"
        }

        val search = request.action == Action.SEARCH
        val intent = if (search) Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, request.value)
            else Intent(Intent.ACTION_VIEW, Uri.parse(request.value))
        try {
            service.startActivity(intent.setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: android.content.ActivityNotFoundException) {
            error("Chrome bu isteği desteklemiyor")
        }
        check(await(9000) { list ->
            val url = fieldValue(list,"url_bar")
            url != null && url != before && ChromeCommand.destinationMatches(request,url)
        } != null) { "Chrome'da hedef adres doğrulanamadı" }
        return if (search) "Chrome'da arama adresi doğrulandı" else "Chrome'da hedef adres doğrulandı"
    }

    private suspend fun scroll(down: Boolean): String {
        val dm = service.resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        delay(350)
        val before = nodes()
        check(!ChromeTask.newTabVisible(before) && before.any { it.optBoolean("scrollable") && it.optString("viewId").isEmpty() }) {
            "Chrome'da kaydırılabilir sayfa bulunamadı"
        }
        val top = h * 32 / 100
        val bottom = h * 76 / 100
        call("swipe",JSONObject().put("x",w/2).put("endX",w/2)
            .put("y",if (down) bottom else top).put("endY",if (down) top else bottom).put("milliseconds",430))
        delay(300)
        check(await(2200) { ChromeCommand.moved(before,it,down,h) } != null) {
            "Kaydırma doğrulanamadı. Sayfanın sınırına ulaşılmış olabilir."
        }
        return if (down) "Chrome sayfası aşağı kaydırıldı" else "Chrome sayfası yukarı kaydırıldı"
    }
}
