package com.universal.agent.security

import com.universal.agent.control.UiElements
import com.universal.agent.core.RewardShopLayout
import com.universal.agent.core.RewardReceiptDismissal
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Device actions never confirm a purchase or spend diamonds, regardless of the goal or access mode. */
object CheckoutGuard {
    private val billingPackages = setOf(
        "com.android.vending", "com.google.android.gms", "com.google.android.apps.walletnfcrel"
    )
    private val exits = setOf("press_back", "press_home", "stop_task", "finish_task", "get_device_info", "get_task_status")
    private val touches = setOf("tap", "tap_sequence", "long_press", "swipe", "type_text")
    private val money = Regex("""[₺$€£¥₹₽]\s*\d|\b(?:tl|try|usd|eur|gbp)\s*\d|\d[\d.,]*\s*(?:[₺$€£¥₹₽]|(?:tl|try|usd|eur|gbp)\b)""")
    private val purchase = Regex("""\b(?:satin\s*al(?:maya git|mayi onayla|imi onayla)?|odeme yap|siparisi ver|abone ol|confirm purchase|in-app purchase|buy(?: now)?|purchase(?: now)?|checkout|pay(?: now)?|subscribe(?: now)?|top[ -]?up|recharge)\b""")
    private val currency = """\b(?:elmas(?:lar)?(?:i|in|la|tan)?|diamonds?)\b"""
    private val spend = """\b(?:harca(?:yip|mak|yin|ma|nsin|nacak)?|spend|spent|use|kullan(?:ilsin|ilacak)?|dusulecek|deducted|karsiligi|cost|costs)\b"""
    private val spendCurrency = Regex("""(?:$currency.{0,38}$spend|$spend.{0,38}$currency|\b(?:elmasla|with diamonds)\b)""")
    private val acquire = Regex("""(?:elmas(?:lar)?(?:i)?\s*(?:a[li]|yukle)\b|\bget\s*(?:\d+\s*)?diamonds?\b)""")
    private val diamondIconPrice = Regex("""(?:💎\s*[1-9]\d*|[1-9]\d*\s*💎)""")
    // The free qualifier must belong to this exact receiving label. A free badge
    // elsewhere on the page or a "free bonus" next to a purchase cannot qualify it.
    private val freeDiamonds = Regex(
        """^(?:(?:ucretsiz|bedava) (?:\d+ )?elmas(?:lar)?(?:i)?(?: a[li]| odulu)?|""" +
            """(?:(?:get|claim|collect) )?free (?:\d+ )?diamonds?|get (?:\d+ )?diamonds? for free)[.!]?(?: claim)?$"""
    )
    internal fun freeDiamondCaption(value: String) = freeDiamonds.matches(fold(value))
    private val diamondPrice = Regex("""^(?:[1-9][\d.,]*\s*$currency|$currency\s*[:：]?\s*[1-9][\d.,]*)$""")
    private val confirmation = Regex("""^(?:satin almayi onayla|satin alma onayi|confirm purchase|purchase confirmation|confirm payment|odeme onayi|odeme yapmayi onayla|elmas harcama onayi|confirm diamond spending|order summary)$""")
    private val paymentField = Regex("""\b(?:payment method|card number|card details|billing address|credit card|odeme yontemi|kart numarasi|kart bilgileri|fatura adresi|guvenlik kodu|cvv)\b""")
    private val affirmative = Regex("""^(?:onayla|confirm|devam et|continue|satin al|buy|odeme yap|pay)$""")
    private val paymentControlId = Regex("""^(?:purchase_button|buy_button|checkout_button|pay_button|confirm_purchase|payment_confirm|confirm_payment|card_number|credit_card_number|cvv|diamond_spend_button|spend_diamonds_button)$""")

    fun isCheckout(screen: JSONObject): Boolean {
        val rows = rows(screen)
        val labels = rows.flatMap { listOf(fold(it.optString("text")), fold(it.optString("description")), fold(it.optString("stateDescription"))) }
        val paymentUi = rows.any { paymentControlId.matches(it.optString("viewId").substringAfterLast('/').lowercase(Locale.ROOT)) }
        if (labels.any(confirmation::matches)) return true
        if (labels.any { it in setOf("onayla", "confirm", "evet", "yes") } &&
            labels.any(spendCurrency::containsMatchIn)) return true
        if (screen.optString("package") in billingPackages &&
            (paymentUi || labels.any { purchase.containsMatchIn(it) || Regex("""\b(?:payment|odeme|billing|gpay)\b""").containsMatchIn(it) })) return true
        return labels.any { paymentField.containsMatchIn(it) } &&
            (paymentUi || labels.any(affirmative::matches) || labels.any(money::containsMatchIn))
    }

    fun rejection(name: String, screen: JSONObject): String? =
        if (name !in exits && isCheckout(screen))
            "Orbit blocked automatic action on a payment or diamond confirmation screen. You can go back."
        else null

    internal fun spendingLabel(value: String): Boolean {
        if (value.isBlank()) return false
        val text = fold(value)
        return money.containsMatchIn(text) || purchase.containsMatchIn(text) || spendCurrency.containsMatchIn(text) ||
            diamondIconPrice.containsMatchIn(text) || (acquire.containsMatchIn(text) && !freeDiamonds.matches(text))
    }

    internal fun paidControl(viewId: String, text: String, description: String, state: String): Boolean {
        if (paymentControlId.matches(viewId.substringAfterLast('/').lowercase(Locale.ROOT)) ||
            spendingLabel(text) || spendingLabel(description) || spendingLabel(state)) return true
        // A control can expose "Elmas" as text and "Al" as its action description.
        return text.isNotBlank() && description.isNotBlank() && text != description &&
            !freeDiamondCaption(text) && !freeDiamondCaption(description) && spendingLabel("$text $description")
    }

    fun actionRejection(name: String, args: JSONObject, screen: JSONObject): String? {
        rejection(name, screen)?.let { return it }
        if (name !in touches) return null
        val nodes = screen.optJSONArray("nodes") ?: return null
        val visible = rows(screen)
        val shop = visible.any { fold(it.optString("text")) in setOf("magaza", "shop", "store") }
        val draws = RewardShopLayout.openDraws(screen)
        val fullDrawReceipt = RewardReceiptDismissal.fullDrawReceipt(screen) != null
        val zeroPriceAction = RewardShopLayout.zeroPriceDraw(screen)
        // Android may expose the noun and verb as children of a single button.
        // Only join siblings attached to that very same action.
        val split = visible.filter { it.optString("actionId").isNotBlank() }
            .groupBy { it.getString("actionId") }.filterValues { children ->
                children.size > 1 && children.any { fold(it.optString("text")) in setOf("al", "ai", "get", "harca", "spend") } &&
                    spendingLabel(children.joinToString(" ") { it.optString("text") })
            }.keys
        val paid = visible.filter {
            it.optString("actionId") in split ||
            paidControl(it.optString("viewId"), it.optString("text"), it.optString("description"), it.optString("stateDescription")) ||
                (shop && listOf(it.optString("text"), it.optString("description")).any { label -> diamondPrice.matches(fold(label)) }) ||
                ((draws || fullDrawReceipt) && RewardShopLayout.isRepeatDraw(it)) ||
                (draws && RewardShopLayout.isDrawControl(it) && it.optString("id") != zeroPriceAction?.optString("id"))
        }
        if (paid.isEmpty()) return null
        val selectors = when (name) {
            "tap_sequence" -> args.optJSONArray("ids")?.let { ids -> (0 until ids.length()).map(ids::optString) }.orEmpty()
            "tap", "type_text" -> listOf(args.optString("id")).filter(String::isNotBlank)
            else -> emptyList()
        }
        val parentIds = paid.map { it.optString("actionId") }.filter(String::isNotBlank).toSet()
        val paidRegions = paid + visible.filter { it.optString("id") in parentIds }
        fun paidPoint(x: Int, y: Int) = paidRegions.any region@ { risk ->
            val b = risk.optJSONArray("bounds") ?: return@region false
            val inset = if (risk.optString("source") == "ocr") (screen.optInt("width") / 60).coerceIn(6, 24) else 0
            b.length() == 4 && b.optInt(2) > b.optInt(0) && b.optInt(3) > b.optInt(1) &&
                x in (b.optInt(0) - inset)..(b.optInt(2) + inset) &&
                y in (b.optInt(1) - inset)..(b.optInt(3) + inset)
        }
        val blocked = if (selectors.isNotEmpty()) {
            selectors.any { selector ->
                val target = UiElements.find(nodes, selector) ?: return@any true
                val id = target.optString("id")
                val actionId = target.optString("actionId").ifBlank { id }
                // The executor translates a visual selector to a gesture at its
                // center. A second, overlapping OCR label can identify a price.
                if (target.optString("source") in setOf("ocr", "local-shape")) {
                    val b = target.optJSONArray("bounds") ?: return@any true
                    if (paidPoint((b.optInt(0) + b.optInt(2)) / 2, (b.optInt(1) + b.optInt(3)) / 2)) return@any true
                }
                paid.any { risk ->
                    val riskId = risk.optString("id")
                    risk === target || (actionId.isNotBlank() && (riskId == actionId ||
                        risk.optString("actionId") == actionId || riskId.startsWith("$actionId.")))
                }
            }
        } else {
            val points = if (name == "swipe") listOf("x" to "y", "endX" to "endY") else listOf("x" to "y")
            points.any { (xKey, yKey) ->
                args.has(xKey) && args.has(yKey) && paidPoint(args.optInt(xKey), args.optInt(yKey))
            }
        }
        return if (blocked) "Orbit blocked spending diamonds or making a purchase." else null
    }

    private fun rows(screen: JSONObject): List<JSONObject> {
        val nodes = screen.optJSONArray("nodes") ?: JSONArray()
        return (0 until nodes.length()).mapNotNull(nodes::optJSONObject)
    }

    private val marks = Regex("""[\p{M}\p{Cf}]+""")
    private val spaces = Regex("""[\s\p{Z}]+""")
    private fun fold(text: String): String = if (text.isBlank()) "" else
        Normalizer.normalize(text.lowercase(Locale.ROOT).replace('ı', 'i'), Normalizer.Form.NFKD)
            .replace(marks, "").replace(spaces, " ").trim()
}
