package com.universal.agent

import com.universal.agent.ui.TaskRouting
import com.universal.agent.ui.TaskRouting.Route.*
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskRoutingTest {
    @Test fun knownTasksNeverNeedKeysOrQuota() {
        for (goal in listOf("Ekran parlaklığını artır", "sesi fulle", "zil sesini sonuna kadar aç", "parlakligi arttir", "Chrome'da bu sayfadaki yazıyı büyüt", "Ekran görüntüsü al",
            "Klavye harflerini büyüt", "Son çektiğim fotoğrafı paylaşmadan göster", "Wi-Fi açık mı, sonra boş alanı göster", "Ses ayarlarını aç", "Chrome'u aç",
            "Tahlil sonuçlarımı aç", "WhatsApp'ta görüntülü arama ekranını aç")) {
            assertEquals(goal, DEVICE, TaskRouting.choose(goal, true, true))
            assertEquals(goal, DEVICE, TaskRouting.choose(goal, false, false))
        }
    }

    @Test fun howToDoesNotBecomeADeviceAction() {
        for (goal in listOf("Tahlil sonuçlarıma nereden bakabilirim?", "WhatsApp'ta görüntülü arama nasıl yapılır?")) {
            assertEquals(goal, LOCAL_HELP, TaskRouting.choose(goal, true, true))
            assertEquals(goal, LOCAL_HELP, TaskRouting.choose(goal, false, false))
        }
    }

    @Test fun paraphrasesPreferTextEvenWithFullAgentAvailable() {
        val goal = "Wi-Fi açık olup olmadığını öğrenmek istiyorum ve dahili depolamamda ne kadar boş yer kaldığını öğrenmek istiyorum"
        assertEquals(TEXT_PLAN, TaskRouting.choose(goal, true, true))
        assertEquals(TEXT_PLAN, TaskRouting.choose(goal, true, false))
        assertEquals(UNAVAILABLE, TaskRouting.choose(goal, false, false))
    }

    @Test fun directPlannerHandlesImplicitDeviceRequestsWithoutAKeywordGate() {
        val indirect = "Müzik ne kadar yükselebiliyorsa o kadar yükselsin"
        assertEquals(TEXT_PLAN, TaskRouting.choose(indirect, true, true, directGroq = true))
        assertEquals(UNAVAILABLE, TaskRouting.choose(indirect, false, false, directGroq = true))
        assertEquals(UNAVAILABLE, TaskRouting.choose(indirect, true, false, directGroq = false))
        assertEquals(SCOPED_APP, TaskRouting.choose("Spotify'da caz aç", true, true, directGroq = true))
        assertEquals(UNAVAILABLE, TaskRouting.choose("Şifremi göster", true, false, directGroq = true))
    }

    @Test fun inAppWorkRequiresScopedApprovalAndCannotUseTextOnlyRelay() {
        assertEquals(FORMAT_REJECTED, TaskRouting.choose("Kamerayı aç sonra bir mesaj gönder", true, true))
        for (goal in listOf("YouTube'da caz listesi ara", "Chrome'da haber başlıklarını özetle", "Wi-Fi şifresini göster")) {
            assertEquals(goal, SCOPED_APP, TaskRouting.choose(goal, true, true))
            assertEquals(goal, UNAVAILABLE, TaskRouting.choose(goal, true, false))
        }
    }
}
