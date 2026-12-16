package com.universal.agent
import com.universal.agent.ui.TaskRouting
import com.universal.agent.core.*
import android.app.NotificationManager
import android.media.AudioManager
import org.junit.Assert.*
import org.junit.Test
class RingerHelpTest {
    @Test fun placesNewComplaintsInLocalRingerHelp() {
        val inputs=listOf("Telefon çalmıyor, neden?","Biri arayınca ses gelmiyor","Aramalar sessiz geliyor, kontrol eder misin?","Telefon niye çalmıyor?","Telefon aramada sadece titriyor, bir bak","Zil sesi neden duyulmuyor?","Biri arayinca telefon calmiyo","Zil sesiyle sessiz modu kontrol et")
        val wrong=inputs.filter {
            TaskRouting.choose(it,true,true,true,true).name!="RINGER_HELP" ||
                TaskRouting.choose(it,false,false,false,false).name!="RINGER_HELP"
        }
        assertTrue(wrong.joinToString(" | "),wrong.isEmpty())
    }

    @Test fun distinguishesRingModeVolumeAndDnd() {
        val silent=RingerHelp.explain(AudioManager.RINGER_MODE_SILENT,4,7,NotificationManager.INTERRUPTION_FILTER_ALL)
        assertEquals("Silent",silent.mode)
        assertEquals("4 / 7",silent.ring)
        assertEquals("Off",silent.dnd)
        assertTrue(silent.advice.startsWith("Check the ringer mode in Sound settings. Your ringer is currently muted."))
        val vibrate=RingerHelp.explain(AudioManager.RINGER_MODE_VIBRATE,0,7,NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        assertEquals("Vibrate",vibrate.mode)
        assertEquals("On, priority only",vibrate.dnd)
        val zero=RingerHelp.explain(AudioManager.RINGER_MODE_NORMAL,0,7,NotificationManager.INTERRUPTION_FILTER_ALL)
        assertTrue(zero.advice.startsWith("Ring volume appears to be zero."))
        val normal=RingerHelp.explain(AudioManager.RINGER_MODE_NORMAL,5,7,NotificationManager.INTERRUPTION_FILTER_ALL)
        assertTrue(normal.advice.contains("cannot confirm"))
        val unreadable=RingerHelp.explain(null,-1,7,null)
        assertEquals("Unavailable",unreadable.ring)
        assertEquals("Unavailable",unreadable.dnd)
        assertEquals("On, alarms only",RingerHelp.explain(2,5,7,NotificationManager.INTERRUPTION_FILTER_ALARMS).dnd)
        assertFalse(RemotePlan.eligible("Biri arayınca ses gelmiyor"))
        assertFalse(RingerHelp.matches("Telefon niye çalmıyor, Rahatsız Etmeyin’i kapat"))
    }
}
