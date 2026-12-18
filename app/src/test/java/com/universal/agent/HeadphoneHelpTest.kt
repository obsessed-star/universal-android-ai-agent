package com.universal.agent
import com.universal.agent.core.HeadphoneHelp
import com.universal.agent.core.HeadphoneHelp.Output
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test
class HeadphoneHelpTest{
    @Test fun everydayPhrasingRoutesLocally(){
        for(s in listOf("Kulaklığı taktım ama ses gelmiyor","Bluetooth kulaklık bağlı ama ses telefondan geliyor",
            "Kablolu kulaklık takılı ama ses gelmiyor","Medya sesi nereye gidiyor?",
            "Kulaklığım bağlı mı, ses nereden geliyor?","Ses çıkışını kontrol et",
            "Kulakligi bagladim ama ses gelmiyor","Kablosuz kulaklık görünüyor ama müzik telefondan geliyor")){
            assertTrue(s,HeadphoneHelp.matches(s))
            assertEquals(s,TaskRouting.Route.HEADPHONE_HELP,TaskRouting.choose(s,true,true,true,true))
        }
        assertFalse(HeadphoneHelp.matches("Bluetooth kulaklık bağlı ama ses gelmiyor, sesi fulle"))
        assertFalse(HeadphoneHelp.matches("Telefon neden çalmıyor?"))
    }
    @Test fun outputPresenceDoesNotImplyRouting(){
        val speaker=setOf(Output.SPEAKER)
        val connected=speaker+Output.BT_MEDIA
        val result=HeadphoneHelp.explain(connected,speaker,5,15,false)
        assertTrue(result.outputs.contains("Bluetooth media"))
        assertEquals("Phone speaker",result.route)
        assertTrue(result.advice.contains("Headphones detected"))
        assertTrue(HeadphoneHelp.explain(speaker,null,0,15,false).advice.contains("muted or at zero"))
        assertTrue(HeadphoneHelp.explain(speaker+Output.BT_CALL,null,5,15,false).advice.contains("Bluetooth calls"))
        assertEquals("Unavailable",HeadphoneHelp.explain(null,null,null,null,null).route)
    }
}
