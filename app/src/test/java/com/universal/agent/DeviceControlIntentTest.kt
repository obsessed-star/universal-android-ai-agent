package com.universal.agent

import com.universal.agent.core.DeviceControlIntent
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.LocalAction
import org.junit.Assert.*
import org.junit.Test

class DeviceControlIntentTest {
    @Test fun resolvesTargetAndOperationSeparately() {
        for ((action, variants) in mapOf(
            LocalAction.MEDIA_MAX to listOf("ses fulle", "sesi fulle", "Fulle sesi!", "ses full aç",
                "Lütfen medya sesini %100 yap", "telefonun sesini sonuna kadar yükselt"),
            LocalAction.MEDIA_UP to listOf("ses aç", "bir tık artır sesi", "medya sesini artırabilir misin?", "Sesi biraz açabilir misin?"),
            LocalAction.RING_MAX to listOf("zil ses fulle", "zil sesi sonuna kadar aç", "full yap zil sesini", "Zil sesini en yüksek seviyeye getir"),
            LocalAction.RING_UP to listOf("zil sesini biraz yükselt", "zil sesi bir kademe artır"),
            LocalAction.BRIGHTNESS_UP to listOf("Parlakligi arttir", "Lütfen ekran parlaklığını biraz artırır mısın?",
                "arttır parlaklığı", "telefonumun ekran parlaklık seviyesini bir tık yükselt")
        )) for (text in variants) {
            assertEquals(text, action, DeviceControlIntent.resolve(text))
            assertEquals(text, listOf(LightStep.Local(action)), LightPlan.parse(text))
            assertNull(LightPlan.suggestion(action.name))
        }
    }

    @Test fun doesNotGuessOnNegatedAmbiguousOrUnsupportedRequests() {
        for (text in listOf("sesi fulleme", "sesi fulle ve ekran görüntüsü al", "mikrofonu fulle",
            "zil sesi ve medya sesi fulle", "otomatik parlaklığı artır", "parlaklığı fulle", "parlaklığı aç",
            "ekranı aç", "sesi azalt", "alarm sesini fulle", "ses fulle mi dedi", "ses\nfulle")) {
            assertNull(text, DeviceControlIntent.resolve(text))
            assertNull(text, LightPlan.parse(text))
        }
    }
}
