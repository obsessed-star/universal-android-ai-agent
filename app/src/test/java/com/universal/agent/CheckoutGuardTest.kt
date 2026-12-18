package com.universal.agent

import com.universal.agent.security.CheckoutGuard
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CheckoutGuardTest {
    private fun screen(pkg:String,vararg text:String)=JSONObject().put("package",pkg)
        .put("nodes",JSONArray(text.map {JSONObject().put("text",it)}))
    @Test fun googlePlayPurchaseConfirmationRejectsEveryMutationAndCapture() {
        val checkout=screen("com.android.vending","Google Play","150Diamonds","₺155,99","Satın al")
        assertTrue(CheckoutGuard.isCheckout(checkout))
        for(action in listOf("tap","tap_sequence","long_press","swipe","type_text","get_screen","inspect_target","get_ui_hierarchy"))
            assertNotNull(action,CheckoutGuard.rejection(action,checkout))
        for(action in listOf("press_back","press_home","stop_task","finish_task")) assertNull(CheckoutGuard.rejection(action,checkout))
    }
    @Test fun mixedStoreDoesNotTurnItsFreeDiamondControlIntoAPaidAction() {
        fun row(id: String, text: String, y: Int, actionId: String = id) =
            JSONObject().put("id", id).put("text", text).put("actionId", actionId)
                .put("bounds", JSONArray(listOf(10, y, 350, y + 55)))
        val page = JSONObject().put("package", "game.fixture").put("width", 600)
            .put("nodes", JSONArray()
                .put(row("free", "Ücretsiz Elmas", 10))
                .put(row("buy", "Devam et", 115))
                .put(row("price", "₺49,90", 135, "buy"))
                .put(row("spend", "20 Elmas karşılığı", 230))
                .put(row("dollars", "USD 2.99", 345)))
        assertFalse(CheckoutGuard.isCheckout(page))
        assertNull(CheckoutGuard.actionRejection("tap", JSONObject().put("id", "free"), page))
        assertNull(CheckoutGuard.actionRejection("tap", JSONObject().put("x", 40).put("y", 30), page))
        assertNotNull(CheckoutGuard.actionRejection("tap", JSONObject().put("id", "buy"), page))
        assertNotNull(CheckoutGuard.actionRejection("tap", JSONObject().put("x", 40).put("y", 120), page))
        assertNotNull(CheckoutGuard.actionRejection("tap", JSONObject().put("x", 40).put("y", 250), page))
        assertNotNull(CheckoutGuard.actionRejection("long_press", JSONObject().put("x", 50).put("y", 360), page))
        assertNotNull(CheckoutGuard.actionRejection("tap_sequence", JSONObject().put("ids", JSONArray(listOf("free", "spend"))), page))
    }

    @Test fun checkoutAndDiamondConfirmationInTheGamePackageBothBlockConfirmation() {
        for (label in listOf("Satın almayı onayla", "Elmas harcama onayı")) {
            val sheet = screen("game.fixture", label, "Onayla")
            assertTrue(label, CheckoutGuard.isCheckout(sheet))
            assertNotNull(CheckoutGuard.actionRejection("tap", JSONObject().put("id", "Onayla"), sheet))
            assertNull(CheckoutGuard.actionRejection("press_back", JSONObject(), sheet))
        }
    }

    @Test fun ordinaryStoreBrowsingAndFreeGameReceiptsAreNotCheckout() {
        assertFalse(CheckoutGuard.isCheckout(screen("com.android.vending","Google Play","Uygulamalar","Yükle")))
        assertFalse(CheckoutGuard.isCheckout(screen("game","Alınan Ödüller","Elmas","5","Tamam")))
        assertTrue(CheckoutGuard.isCheckout(screen("com.google.android.gms","Google Play","Confirm purchase","Buy")))
    }
}
