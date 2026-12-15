package com.universal.agent
import com.universal.agent.core.*
import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
class NewConnectionReadTest {
    private val probes=listOf(
        PhoneTask.Action.WIFI_LINK to listOf("Evdeki kablosuz ağa şu an bağlanmış mıyım?", "Kablosuz modeme bağlıyım mı?", "Telefon wifi'ye gercekten bagli mi?"),
        PhoneTask.Action.ACTIVE_CONNECTION to listOf("İnternetim şu an kablosuzdan mı geliyor, telefondaki paketten mi?", "Bu telefon internete kablosuzdan mı mobil veriden mi çıkıyor?", "Internet su an kablosuzdan mi mobil veriden mi geliyor?"),
        PhoneTask.Action.DND_STATUS to listOf("Bildirimleri susturan Rahatsız Etmeyin modu çalışıyor mu?", "Telefonda Rahatsız Etmeyin devrede mi?", "Rahatsiz etmeyin su an devrede mi?"),
        PhoneTask.Action.STORAGE_FREE_PERCENT to listOf("Telefon hafızasının yüzde kaçı hâlâ boş?", "Depolamanın yüzde kaçını daha kullanabilirim?", "Hafizanin yuzde kaci hala bos?")
    )
    @Test fun measureNewWording() {
        for ((expected,lines) in probes) for (prompt in lines) {
            val actual=LightPlan.parse(prompt)
            assertEquals(prompt,listOf(LightStep.Phone(expected)),actual)
            println("NETREAD "+JSONObject().put("expected",expected.name).put("prompt",prompt)
                .put("ok",actual==listOf(LightStep.Phone(expected))).put("actual",actual?.toString().orEmpty()))
        }
    }
    @Test fun noWriteOrDisclosure() {
        for (s in listOf("Kablosuz bağlantıyı kapat","Wi-Fi şifresini söyle","Rahatsız etmeyin modunu aç",
                "Rahatsız Etmeyin devrede mi? Sonra hepsini sil","Yer açmak için fotoğrafları sil")) {
            assertNull(s,LightPlan.parse(s))
        }
    }
}