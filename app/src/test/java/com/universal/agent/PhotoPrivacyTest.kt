package com.universal.agent
import com.universal.agent.core.PhotoPrivacy
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class PhotoPrivacyTest{
    @Test fun distinguishesInspectionAndExportInTurkish(){
        val inspect=listOf("Fotoğraftaki konumu göster","Fotoğrafta kayıtlı GPS var mı?","Resmin konumunu kontrol et","Bu fotoğraf nerede çekilmiş?","Fotograftki konumu oku")
        val clean=listOf("Fotoğrafı konum bilgisi olmadan kaydet","Fotoğrafın konumsuz kopyasını oluştur","Bu resmi konum olmadan kopyala")
        for(q in inspect)assertEquals(q,PhotoPrivacy.Action.INSPECT,PhotoPrivacy.parse(q))
        for(q in clean)assertEquals(q,PhotoPrivacy.Action.CLEAN,PhotoPrivacy.parse(q))
        for(q in inspect+clean)assertEquals(q,TaskRouting.Route.PHOTO_PRIVACY,TaskRouting.choose(q,true,true,true,true))
        assertNull(PhotoPrivacy.parse("Fotoğrafın konumunu göster ve gönder"))
        assertNull(PhotoPrivacy.parse("GPS aç"))
    }
    @Test fun latitudeAndLongitudeAreNotInterchanged(){
        val fix=PhotoPrivacy.valid(-12.5,20.25)
        assertEquals("Latitude: -12.50000 · Longitude: 20.25000",fix?.label())
        assertNull(PhotoPrivacy.valid(91.0,20.25))
        assertNull(PhotoPrivacy.valid(0.0,181.0))
        assertNull(PhotoPrivacy.valid(Double.NaN,0.0))
    }
}