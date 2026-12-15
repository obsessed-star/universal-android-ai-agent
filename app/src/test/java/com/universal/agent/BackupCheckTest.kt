package com.universal.agent
import com.universal.agent.core.BackupCheck
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class BackupCheckTest {
    @Test fun distinguishesThreeBackupSources(){
        val p=BackupCheck.Scope.PHONE
        val f=BackupCheck.Scope.PHOTOS
        val w=BackupCheck.Scope.WHATSAPP
        val cases=mapOf(
            "Telefonumun yedeği açık mı?" to p,"Son yedek ne zaman alınmış?" to p,
            "Telefonum en son ne zaman yedeklendi?" to p,"Lütfen yedekleme ayarlarini goster" to p,
            "Fotoğraflarım yedekleniyor mu?" to f,"Fotoğraf yedeği nerede?" to f,
            "WhatsApp yedeğim var mı?" to w,"WhatsApp’ta son yedek ne zaman?" to w)
        for((s,kind) in cases){
            assertEquals(s,kind,BackupCheck.parse(s))
            assertEquals(s,TaskRouting.Route.BACKUP_CHECK,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun statusDoesNotClaimSuccessOrStartAWrite(){
        for(s in listOf("Şimdi telefonumu yedekle","Yedeklemeyi aç","WhatsApp yedeğimi geri yükle",
            "Yedekleme ayarlarını göster ve yedekle","Telefonumu sıfırla"))assertNull(s,BackupCheck.parse(s))
        assertTrue(BackupCheck.Scope.PHONE.guide.contains("doğrulayamaz"))
        assertTrue(BackupCheck.Scope.PHOTOS.guide.contains("tek başına göstermez"))
    }
}
