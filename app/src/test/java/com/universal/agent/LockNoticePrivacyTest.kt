package com.universal.agent
import com.universal.agent.core.LockNoticePrivacy
import com.universal.agent.core.LockNoticePrivacy.Goal
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class LockNoticePrivacyTest {
    @Test fun preservesDifferenceBetweenContentAndWholeNotification(){
        val cases=mapOf("Telefon kilitliyken mesaj içeriği görünmesin" to Goal.CONTENT,
            "Kilit ekranında mesaj içeriğini gizle" to Goal.CONTENT,
            "Bildirim gelsin ama kilit ekranında içeriği görünmesin" to Goal.CONTENT,
            "Mesajlar kilit ekranında okunmasın" to Goal.CONTENT,
            "Kilit ekranında hiç bildirim görünmesin" to Goal.ALL,
            "Telefon kilitliyken bildirim görünmesin" to Goal.ALL,
            "Lütfen kilit ekrani bildirim ayarlarini goster" to Goal.VIEW,
            "Kilit ekranındaki bildirim ayarları nerede?" to Goal.VIEW)
        for((s,goal) in cases){
            assertEquals(s,goal,LockNoticePrivacy.parse(s))
            assertEquals(s,TaskRouting.Route.LOCK_NOTICE_PRIVACY,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun avoidsUnrelatedOrMixedRequestsAndExplainsFallback(){
        assertNull(LockNoticePrivacy.parse("Bildirimleri göster"))
        assertNull(LockNoticePrivacy.parse("Kilit ekranındaki bildirimleri gizle ve kilidi kaldır"))
        assertNull(LockNoticePrivacy.parse("Kilit ekranı bildirimlerini oku"))
        assertTrue(LockNoticePrivacy.guidance(Goal.CONTENT,false).contains("show notifications without details"))
        assertTrue(LockNoticePrivacy.guidance(Goal.ALL,false).contains("hide all lock screen notifications"))
        assertTrue(LockNoticePrivacy.guidance(Goal.VIEW,true).contains("Notification settings"))
    }
}
