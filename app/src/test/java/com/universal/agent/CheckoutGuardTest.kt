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
    @Test fun ordinaryStoreBrowsingAndFreeGameReceiptsAreNotCheckout() {
        assertFalse(CheckoutGuard.isCheckout(screen("com.android.vending","Google Play","Uygulamalar","Yükle")))
        assertFalse(CheckoutGuard.isCheckout(screen("game","Alınan Ödüller","Elmas","5","Tamam")))
        assertTrue(CheckoutGuard.isCheckout(screen("com.google.android.gms","Google Play","Confirm purchase","Buy")))
    }
}
