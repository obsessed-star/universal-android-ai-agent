package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import org.junit.Assert.*
import org.junit.Test
class InternetHelpWordingTest {
    @Test fun recognizesUnrehearsedConnectivityComplaints() {
        val prompts=listOf("Wi-Fi’ye bağlıyım ama internet yok, neden?","Telefon internete girmiyor, bir bakar mısın?","İnternet niye çalışmıyor?","Mobil internet neden çekmiyor?","Kablosuza bağlıyım ama sayfalar açılmıyor","Wifi cekiyo ama net yok","Bağlantıda neyin ters gittiğini kontrol et","Telefonun internet bağlantısını kontrol eder misin?")
        val wrong=prompts.filter {
            TaskRouting.choose(it,true,true,true,true).name!="INTERNET_HELP" ||
              TaskRouting.choose(it,false,false,false,false).name!="INTERNET_HELP"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun tellsObservedStatesApartWithoutClaimingTheCause() {
        fun check(expected:InternetHelp.State, got:InternetHelp.Summary) {
            assertEquals(expected,got.state)
            assertTrue(got.next.isNotBlank())
        }
        val states=listOf(
            InternetHelp.State.UNKNOWN to InternetHelp.diagnose(false,null,null),
            InternetHelp.State.OFFLINE to InternetHelp.diagnose(false,false,null),
            InternetHelp.State.AIRPLANE_OFFLINE to InternetHelp.diagnose(true,false,null),
            InternetHelp.State.PORTAL to InternetHelp.diagnose(false,true,"wifi",portal=true),
            InternetHelp.State.WIFI_UNVERIFIED to InternetHelp.diagnose(false,true,"wifi",internet=true),
            InternetHelp.State.MOBILE_UNVERIFIED to InternetHelp.diagnose(false,true,"cell",internet=true),
            InternetHelp.State.OTHER_UNVERIFIED to InternetHelp.diagnose(false,true,"vpn",validated=true),
            InternetHelp.State.VALIDATED to InternetHelp.diagnose(true,true,"wifi",internet=true,validated=true)
        )
        states.forEach{ (expected,got)->check(expected,got) }
        for(s in listOf("İnternet niye çalışmıyor?","Wifi cekiyo ama net yok")) assertFalse(RemotePlan.eligible(s))
        for(s in listOf("İnternete girmiyor, şimdi Wi-Fi’ı kapat","Mobil interneti kapat","Wifi çekiyo ama net yok, ayarları sıfırla")) assertFalse(InternetHelp.matches(s))
    }
}
