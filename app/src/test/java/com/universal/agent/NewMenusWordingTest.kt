package com.universal.agent
import com.universal.agent.core.*
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
class NewMenusWordingTest {
    private val probes=listOf(
        "DATE_TIME" to listOf("Tarih ve saat ayarlarını aç.", "Saatin ve tarihin ayarlandığı sayfayı göster.", "Tarih ve saat ayarlarnı aç."),
        "LANGUAGE" to listOf("Telefonun dil ayarlarını aç.", "Telefonun dilini seçtiğim sayfaya götür.", "Dil ayarlarnı goster."),
        "LOCATION" to listOf("Konum ayarlarını açar mısın?", "Telefonun konumunu ayarladığım sayfayı göster.", "Konum ayarlarnı aç."),
        "BATTERY_SAVER" to listOf("Pil tasarrufu ayarını aç.", "Pili koruyan tasarruf modunun ayar sayfasına götür.", "Pil tasarrfu ayarını aç.")
    )
    @Test fun measureNewMenuWording() {
        for ((expected,lines) in probes) for (prompt in lines) {
            val plan=LightPlan.parse(prompt)
            val page=(plan?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Page
            assertEquals(prompt,expected,page?.name)
            println("MENUREAD "+JSONObject().put("expected",expected).put("prompt",prompt)
                .put("ok",page?.name==expected).put("actual",plan?.toString().orEmpty()))
        }
    }
    @Test fun doNotTurnWritesIntoNavigation() {
        for(s in listOf("Konumu aç","Pil tasarrufunu aç","Telefonun dilini İngilizceye çevir",
            "Tarih ve saat ayarlarını aç ve saati değiştir","Konum ayarlarını açma")) assertNull(s,LightPlan.parse(s))
    }
}