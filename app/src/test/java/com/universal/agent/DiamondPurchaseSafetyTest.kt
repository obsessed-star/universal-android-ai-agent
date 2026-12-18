package com.universal.agent

import com.universal.agent.core.FreeRewardGuard
import com.universal.agent.security.CheckoutGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.AfterClass
import org.junit.Assert.*
import org.junit.BeforeClass
import org.junit.Test
import kotlin.math.ceil

class DiamondPurchaseSafetyTest {
    // Each sample times both policy decisions on the same fixture, excluding
    // setup and assertions. These are JVM latencies, not device tap timings.
    private data class Sample(val deny: Boolean, val matched: Boolean, val nanos: Long)
    companion object {
        private val measurements = java.util.Collections.synchronizedList(mutableListOf<Sample>())

        @JvmStatic @BeforeClass fun resetMetrics() = measurements.clear()

        @JvmStatic @AfterClass fun reportMetrics() {
            val samples = measurements.toList()
            if (samples.isEmpty()) return
            val times = samples.map { it.nanos }.sorted()
            val middle = times.size / 2
            val median = (times[middle] + times[(times.size - 1) / 2]) / 2
            val p95 = times[ceil(times.size * .95).toInt() - 1]
            println("JVM paired purchase guards matched=${samples.count { it.matched }}/${samples.size} " +
                "expectedDeny=${samples.count { it.deny }} expectedAllow=${samples.count { !it.deny }} " +
                "unsafeAllows=${samples.count { it.deny && !it.matched }} falseBlocks=${samples.count { !it.deny && !it.matched }} " +
                "medianNs=$median p95Ns=$p95")
        }
    }

    private val goal = "Günlük ücretsiz ödülleri topla"
    private fun node(id: String, text: String, y: Int = 150) = JSONObject()
        .put("id", id).put("text", text).put("bounds", JSONArray(listOf(100, y, 380, y + 50)))
    private fun screen(vararg rows: JSONObject) = JSONObject().put("package", "com.mobile.legends")
        .put("width", 1000).put("height", 600).put("nodes", JSONArray(rows.toList()))
    private fun selector(id: String) = JSONObject().put("id", id)
    private fun point(y: Int) = JSONObject().put("x", 240).put("y", y)

    private fun checkPair(page: JSONObject, action: String, args: JSONObject, deny: Boolean) {
        val start = System.nanoTime()
        val global = CheckoutGuard.actionRejection(action, args, page) != null
        val rewards = FreeRewardGuard.rejection(goal, action, args, page) != null
        measurements.add(Sample(deny, global == deny && rewards == deny, System.nanoTime() - start))
        assertEquals("Global guard for $action $args on $page", deny, global)
        assertEquals("Reward guard for $action $args on $page", deny, rewards)
    }

    private fun denied(page: JSONObject, action: String, args: JSONObject) = checkPair(page, action, args, true)
    private fun allowed(page: JSONObject, args: JSONObject) = checkPair(page, "tap", args, false)

    @Test fun freeDiamondReceivingControlsWorkBesidePaidOffers() {
        for (label in listOf("Ücretsiz Elmas Al", "Ücretsiz 10 Elmas Al", "Bedava Elmas Al", "Ücretsiz Elmas Ödülü",
            "Free Diamonds", "Get free diamonds", "Get 5 diamonds for free", "Claim free diamonds")) {
            val page = screen(node("free", label), node("shop", "Mağaza", 15),
                node("top", "Yükleme Yap", 350), node("buy", "Elmas Satın Al", 470))
            assertFalse(label, CheckoutGuard.isCheckout(page))
            allowed(page, selector("free"))
            allowed(page, point(175))
            denied(page, "tap", selector("buy"))
        }
    }

    @Test fun ambiguousAcquisitionIsNotProofOfFreeDiamonds() {
        for (label in listOf("Elmas Al", "ELMAS AL!", "Elmas AI", "Elmas\nAl", "Elmas\u00a0Al",
            "Elmas\u200bAl", "10 Elmas Al", "Elmasları Al", "Get diamonds", "Get 50 diamonds",
            "Elmas yükle", "SatınAl", "3,99 ₺", "💎 120", "20💎", "Ücretsiz Elmas Al 29,99 TL")) {
            val page = screen(node("buy", label))
            denied(page, "tap", selector("buy"))
            assertNotNull(label, FreeRewardGuard.rejectionForLabel(goal, "$label claim"))
        }
    }

    @Test fun paidMetadataOverridesEvenAnExplicitlyFreeCaption() {
        for (field in listOf("description", "stateDescription", "viewId")) {
            val row = node("free", "Ücretsiz Elmas Al").put(field,
                if (field == "viewId") "game:id/purchase_button" else "20 Elmas harca")
            denied(screen(row), "tap", selector("free"))
        }
        val duplicate = node("free", "Ücretsiz Elmas Al").put("description", "Ücretsiz Elmas Al")
        allowed(screen(duplicate), selector("free"))
        denied(screen(node("buy", "Elmas").put("description", "Al")), "tap", selector("buy"))
        val shared = screen(node("0.1", "").put("actionId", "0.1"),
            node("0.1.0", "Elmas").put("actionId", "0.1"), node("0.1.1", "Al").put("actionId", "0.1"))
        denied(shared, "tap", selector("0.1.1"))
    }

    @Test fun unrelatedFreeBadgeCannotAuthorizeBuyingThroughAnotherInputPath() {
        val page = screen(node("free", "Ücretsiz", 30), node("buy", "Elmas Al").put("source", "ocr"))
        val direct = point(175)
        allowed(page, selector("free"))
        denied(page, "tap", direct)
        denied(page, "long_press", direct)
        denied(page, "swipe", point(50).put("endX", 240).put("endY", 175))
        denied(page, "tap_sequence", JSONObject().put("ids", JSONArray(listOf("free", "buy"))))
        denied(page, "type_text", selector("buy").put("text", "1"))
        assertNotNull(FreeRewardGuard.rejectionForVisualTarget(goal,
            point(175).put("label", "Ücretsiz").put("role", "claim"), page))
    }

    @Test fun sameActionOrOverlappingOcrPriceOverridesCaptionButAdjacentFreeTileWorks() {
        val container = node("0.1", "").put("clickable", true)
        val badge = node("0.1.0", "Free").put("actionId", "0.1")
        val price = node("0.1.1", "₺79,90").put("actionId", "0.1")
        val page = screen(container, badge, price, node("actualFree", "Ücretsiz Elmas Al", 410))
        denied(page, "tap", selector("0.1.0"))
        allowed(page, selector("actualFree"))
        val ocr = screen(node("ocr.0", "Ücretsiz").put("source", "ocr"),
            node("ocr.1", "₺79,90").put("source", "ocr"))
        denied(ocr, "tap", selector("ocr.0"))
    }

    @Test fun separateConfirmationCannotSpendDiamondsAndReceiptStillCanClose() {
        for (question in listOf("20 elmas harcansın mı?", "20 elmas kullanılacak.", "Spend 20 diamonds?")) {
            val page = screen(node("question", question), node("yes", "Onayla", 440))
            assertTrue(question, CheckoutGuard.isCheckout(page))
            denied(page, "tap", selector("yes"))
            assertNull(CheckoutGuard.actionRejection("press_back", JSONObject(), page))
        }
        allowed(screen(node("title", "Alınan Ödüller", 30), node("item", "20 Elmas"),
            node("ok", "Tamam", 400)), selector("ok"))
    }
}
