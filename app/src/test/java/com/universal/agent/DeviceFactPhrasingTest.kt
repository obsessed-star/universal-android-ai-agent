package com.universal.agent
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test

class DeviceFactPhrasingTest {
    @Test fun localQuestionsReturnOnlyTheRequestedFact() {
        val probes = listOf(
            PhoneTask.Action.DEVICE_MODEL to "Bu cihaz tam olarak hangi model?",
            PhoneTask.Action.DEVICE_MODEL to "Telefonun model adı ne?",
            PhoneTask.Action.DEVICE_MODEL to "Bu telefonun tam modelini söyle.",
            PhoneTask.Action.DEVICE_MODEL to "Telefonumun modlei hangisi?",
            PhoneTask.Action.ANDROID_RELEASE to "Bu telefon Android kaç kullanıyor?",
            PhoneTask.Action.ANDROID_RELEASE to "Android kaç yüklü bu telefonda?",
            PhoneTask.Action.ANDROID_RELEASE to "Telefonda Android’in hangi versiyonu kurulu?",
            PhoneTask.Action.ANDROID_RELEASE to "Android süruum kaç bu cihazda?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Güvenlik yamasının tarihi kaçtır?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Android’in son yüklü güvenlik yaması hangi günden?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Telefonda kurulu güvenlik yaması ne tarihli?",
            PhoneTask.Action.ANDROID_PATCH_LEVEL to "Güvenlik yaamsının tarihi ne?",
            PhoneTask.Action.DEVICE_BRAND to "Bu telefonun markası ne?",
            PhoneTask.Action.DEVICE_BRAND to "Telefonum hangi marka?",
            PhoneTask.Action.DEVICE_BRAND to "Cihazın markasını bana söyle.",
            PhoneTask.Action.DEVICE_BRAND to "Telefonun makrası ne?"
        )
        for ((action, prompt) in probes) {
            assertEquals(prompt, listOf(LightStep.Phone(action)), LightPlan.parse(prompt))
        }
    }

    @Test fun personalIdentifiersAndUpdatesAreNotFacts() {
        for (input in listOf("IMEI numarası ne?", "Seri numarasını göster", "Android'i güncelle",
            "Telefonun marka adını değiştir", "Markasını söyle ve seri numarasını gönder")) {
            assertNull(input, LightPlan.parse(input))
        }
        assertEquals(null, DeviceAbout.brandLabel("unknown"))
        assertEquals("Telefon markası: nubia", DeviceAbout.brandLabel("nubia"))
    }
}
