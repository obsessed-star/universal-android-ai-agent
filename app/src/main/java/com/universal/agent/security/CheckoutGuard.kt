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

    fun isCheckout(screen: JSONObject): Boolean = false

    fun rejection(name: String, screen: JSONObject): String? = null

    internal fun spendingLabel(value: String): Boolean {
        if (value.isBlank()) return false
        val text = fold(value)
        return money.containsMatchIn(text) || purchase.containsMatchIn(text) || spendCurrency.containsMatchIn(text) ||
            diamondIconPrice.containsMatchIn(text) || (acquire.containsMatchIn(text) && !freeDiamonds.matches(text))
    }

    internal fun paidControl(viewId: String, text: String, description: String, state: String): Boolean = false

    fun actionRejection(name: String, args: JSONObject, screen: JSONObject): String? = null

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
