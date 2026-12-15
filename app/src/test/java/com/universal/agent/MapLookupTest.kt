package com.universal.agent
import com.universal.agent.core.MapLookup
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class MapLookupTest {
    @Test fun preservesExactSearchAndRoutesDifferentTurkishRequests() {
        val cases=mapOf("Samsun’daki kütüphaneleri haritada göster" to "Samsun’daki kütüphaneleri",
            "Haritada Atakum Kütüphanesi ara" to "Atakum Kütüphanesi",
            "Lütfen haritada Amasya Müzesi bul" to "Amasya Müzesi",
            "Haritada ara: Samsun Garı" to "Samsun Garı",
            "Haritalarda İstanbul Arkeoloji Müzesi gösterir misin?" to "İstanbul Arkeoloji Müzesi",
            "Çarşamba Otogarı haritalarda bul" to "Çarşamba Otogarı",
            "Haritada: Samsun Kültür & Sanat Merkezi" to "Samsun Kültür & Sanat Merkezi",
            "Harita araması: Ünye Kent Müzesi" to "Ünye Kent Müzesi")
        for((s,place) in cases){
            assertEquals(s,place,MapLookup.parse(s))
            assertEquals(s,TaskRouting.Route.MAP_LOOKUP,TaskRouting.choose(s,true,true,true,true))
        }
    }
    @Test fun encodedDataCannotChangeDestinationAndNoLocationIsInvented(){
        assertEquals("geo:0,0?q=A%20%26%20B",MapLookup.geoUri("A & B"))
        assertEquals("https://www.google.com/maps/search/?api=1&query=Samsun%20Gar%C4%B1",MapLookup.webUri("Samsun Garı"))
        for(s in listOf("Haritada ara: https://example.org","En yakın eczaneyi haritada bul",
            "Haritada konumum göster","Samsun Garı haritada bul sonra gönder","Samsun Garı haritada bul ve konumumu paylaş")){
            assertNull(s,MapLookup.parse(s))
        }
    }
}