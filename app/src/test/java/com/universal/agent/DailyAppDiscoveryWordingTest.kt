package com.universal.agent
import com.universal.agent.core.*
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Test

class DailyAppDiscoveryWordingTest {
    private fun route(s:String) = TaskRouting.choose(s,false,false)

    @Test fun downloadedPdfsUseTheFilteredPicker() {
        val p="Where are the PDFs I downloaded?"
        assertEquals(DownloadFinder.Kind.PDF,DownloadFinder.parse(p))
        assertEquals(TaskRouting.Route.DOWNLOAD_FINDER,route(p))
        assertNull(DownloadFinder.parse("Where are the PDFs I downloaded? Upload them"))
    }

    @Test fun mapRequestPreservesLiteralName() {
        val p="Haritada Çarşamba Otogarı'nı arar mısın?"
        assertEquals("Çarşamba Otogarı",MapLookup.parse(p))
        assertEquals("Atatürk'ün Evi",MapLookup.parse("Haritada Atatürk'ün Evi'ni bulur musun?"))
        assertEquals(TaskRouting.Route.MAP_LOOKUP,route(p))
        assertNull(MapLookup.parse("Haritada Çarşamba Otogarı'nı ara ve sonra yol tarifi başlat"))
    }

    @Test fun halfMinuteFractionIsExactAndDistinctFromAlarm() {
        val p="Çay için 2 buçuk dakika tut"
        assertEquals(DailyTimer.Draft(150,"Tea"),DailyTimer.parse(p))
        assertEquals(TaskRouting.Route.DAILY_TIMER,route(p))
        assertNull(DailyTimer.parse("2 buçuk saniye tut"))
        assertNull(DailyTimer.parse("Çay için 60 buçuk dakika tut"))
        assertNull(DailyTimer.parse("2 buçuk dakika 30 saniye tut"))
    }
}
