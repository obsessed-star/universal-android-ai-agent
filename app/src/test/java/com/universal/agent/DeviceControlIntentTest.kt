package com.universal.agent

import com.universal.agent.core.DeviceControlIntent
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.LocalAction
import org.junit.Assert.*
import org.junit.Test

class DeviceControlIntentTest {
    @Test fun naturalVideoBrightnessAndTextSizeRequestsKeepTheirExactTargets() {
        val examples = mapOf(
            "Videonun sesini bir kademe kıs" to LocalAction.MEDIA_DOWN,
            "Çalan müziğin sesini azalt" to LocalAction.MEDIA_DOWN,
            "Turn down the media volume by one step" to LocalAction.MEDIA_DOWN,
            "Please make the screen a little brighter" to LocalAction.BRIGHTNESS_UP,
            "Yazi tipi boyutu ayarlarini ac" to LocalAction.FONT_OPEN,
            "Open the text size settings" to LocalAction.FONT_OPEN
        )
        for ((command, action) in examples) {
            assertEquals(command, listOf(LightStep.Local(action)), LightPlan.parse(command))
        }
        for (command in listOf(
            "Turn down the volume", "Turn down the ringtone volume",
            "Turn down the media volume and mute my calls",
            "Do not make the screen brighter", "Open the text size settings and increase it"
        )) assertNull(command, LightPlan.parse(command))
    }

    @org.junit.Test fun minimumBrightnessNeedsNoAppName() {
        for (phrase in listOf("minimum brightness", "min brightness", "set brightness to minimum", "parlakligi en aza indir")) {
            org.junit.Assert.assertEquals(listOf(com.universal.agent.core.LightStep.Local(LocalAction.BRIGHTNESS_MIN)),
                com.universal.agent.core.LightPlan.parse(phrase))
        }
    }
    @org.junit.Test fun explicitMaximumBrightnessUsesItsOwnAction() {
        for (phrase in listOf("full brightness", "Full Brightness!", "max brightness",
                "set brightness to 100%", "parlakligi fulle", "ekran parlakligini yuzde yuz yap")) {
            org.junit.Assert.assertEquals(LocalAction.BRIGHTNESS_MAX, DeviceControlIntent.resolve(phrase))
            org.junit.Assert.assertEquals(listOf(com.universal.agent.core.LightStep.Local(LocalAction.BRIGHTNESS_MAX)),
                com.universal.agent.core.LightPlan.parse(phrase))
        }
        org.junit.Assert.assertNull(DeviceControlIntent.resolve("not full brightness"))
        org.junit.Assert.assertNull(DeviceControlIntent.resolve("full brightness and full volume"))
    }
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
            "zil sesi ve medya sesi fulle", "otomatik parlaklığı artır", "parlaklığı aç",
            "ekranı aç", "sesi azalt", "alarm sesini fulle", "ses fulle mi dedi", "ses\nfulle")) {
            assertNull(text, DeviceControlIntent.resolve(text))
            assertNull(text, LightPlan.parse(text))
        }
    }
}
