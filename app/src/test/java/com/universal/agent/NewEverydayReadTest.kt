package com.universal.agent
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LightStep
import com.universal.agent.core.PhoneTask
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject

class NewEverydayReadTest {
    private val cases=listOf(
        PhoneTask.Action.AUTO_ROTATE_STATUS to listOf("Telefonu çevirdiğimde ekran kendi kendine döner mi?", "Telefonu yan yatırınca ekran da dönecek mi?", "Telefonu cevirince ekran da doner mi?"),
        PhoneTask.Action.AUTO_BRIGHTNESS_STATUS to listOf("Ekran ışığını telefon kendi mi ayarlıyor?", "Parlaklığı telefon kendi kendine ayarlıyor mu?", "Ekran parlakligini telefon kendisi mi ayarliyor?"),
        PhoneTask.Action.CHARGE_STATUS to listOf("Prize takılı ama gerçekten şarj oluyor mu?", "Kablo bağlıyken pil dolmaya devam ediyor mu?", "Telefon sarjda ama pil doluyor mu?"),
        PhoneTask.Action.RINGER_MODE_STATUS to listOf("Telefonun zil modu sessiz mi yoksa titreşimde mi?", "Bu telefon zil çalacak mı yoksa titreşimde mi?", "Telefonun zil modu sessiz mi yoksa titresimde mi?"),
        PhoneTask.Action.SCREEN_TIMEOUT_STATUS to listOf("Ekran boşta kalınca kaç saniyede kararıyor?", "Telefona dokunmazsam ekran ne kadar sürede kapanır?", "Ekran bosta kalinca kac saniyede karariyor?"),
        PhoneTask.Action.AUTO_CLOCK_STATUS to listOf("Telefon saati kendiliğinden mi ayarlanıyor?", "Saatini telefon kendi kendine mi ayarlıyor?", "Telefon saati kendiliginden mi ayarlaniyor?")
    )
    @Test fun measureUnseenEverydayQuestions() {
        assertEquals(18,cases.sumOf { it.second.size })
        cases.forEach { (action, prompts) -> prompts.forEach { prompt ->
            val plan = LightPlan.parse(prompt)
            assertEquals(prompt, listOf(LightStep.Phone(action)), plan)
            println("NEWREAD "+JSONObject().put("intent",action.name).put("prompt",prompt)
                .put("match",plan==listOf(LightStep.Phone(action))).put("actual",plan?.toString().orEmpty()))
        } }
    }
    @Test fun noWriteFromRelatedNegationsOrCompoundRequests() {
        listOf("Telefonu çevirince ekran dönmesin","Ekran ışığını telefon kendi ayarlamasın",
            "Telefon şarj oluyor mu sonra Bluetooth'u kapat","Telefonun zilini sessize al ve mesaj gönder",
            "Telefon saati kendiliğinden ayarlansın","Ekran boşta kalınca kapanmasın").forEach {
            assertNull(it,LightPlan.parse(it))
        }
    }
}