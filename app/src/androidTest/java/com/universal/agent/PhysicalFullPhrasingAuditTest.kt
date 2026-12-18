package com.universal.agent

import com.universal.agent.core.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import java.io.File
import com.universal.agent.ui.TaskRouting
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Observational offline audit. The variants cannot start Android actions or call Groq. */
@RunWith(AndroidJUnit4::class)
class PhysicalFullPhrasingAuditTest {
    private val locale=Locale.forLanguageTag("tr")
    private val today=LocalDate.parse("2031-01-15")
    private val zone=ZoneId.of("Europe/Istanbul")
    private data class Outcome(val route:TaskRouting.Route,val result:String?)
    private fun inspect(raw:String):Outcome{
        val q=EverydayWording.rewrite(raw)
        val route=TaskRouting.choose(raw,false,false,false,false)
        val data=when(route.name){
            "DEVICE" -> LightPlan.parse(q)
            "LOCAL_HELP" -> OrbitTaskHelp.forCommand(q)
            "FONT_HELP" -> "FONT_HELP"
            "DIRECT_SETTINGS" -> DirectSettingsPages.parse(q)
            "LOCAL_TEXT" -> LocalTextTools.transform(q)
            "LOCAL_SPEECH" -> SpeechCommand.payload(q) ?: SpokenResult.calculate(q)
            "TEXT_QR" -> TextQr.payload(q)
            "LINK_QR" -> LinkQr.parse(q)
            "PHOTO_PAIR" -> PhotoPair.parse(q)
            "SHIFT_LEDGER" -> ShiftLedger.parse(q,today)
            "PARCEL_TRACKING" -> ParcelTracking.parse(q)
            "LOCAL_REMINDER" -> if(LocalReminder.isCancel(q))"CANCEL" else LocalReminder.parse(q)
            "PHOTO_PRIVACY" -> PhotoPrivacy.parse(q)
            "GROCERY_LIST" -> GroceryList.parse(q)
            "MAP_LOOKUP" -> MapLookup.parse(q)
            "AUDIO_CLIP" -> AudioClip.parse(q)
            "INSTALLED_APP_VERSION" -> InstalledAppVersion.parse(q)
            "CONTACT_DRAFT" -> ContactDraft.parse(q)
            "LOCK_NOTICE_PRIVACY" -> LockNoticePrivacy.parse(q)
            "BACKUP_CHECK" -> BackupCheck.parse(q)
            "APP_PERMISSION_HELP" -> AppPermissionHelp.parse(q)
            "PHOTO_ROTATE" -> PhotoRotation.parse(q)
            "DOWNLOAD_FINDER" -> DownloadFinder.parse(q)
            "TRASH_GUIDE" -> TrashGuide.parse(q)
            "DIAL_DRAFT" -> DialDraft.parse(q)
            "DAILY_ALARM" -> DailyAlarm.parse(q)
            "APP_NOTIFICATION_HELP" -> AppNotificationHelp.parse(q)?.label?.lowercase(locale)
            "DAILY_TIMER" -> DailyTimer.parse(q)
            "PDF_SLICE" -> PdfSlice.parse(q)
            "PHOTO_COPY" -> PhotoCopy.limit(q)
            "ATTACHMENT_LIMIT" -> AttachmentLimit.parse(q)
            "IMAGE_FACTS" -> if(ImageFacts.accepts(q))"PICK" else null
            "TEXT_READER" -> if(TextFileReader.accepts(q))"PICK" else null
            "TEXT_EXPORT" -> TextFileExport.parse(q)
            "RANDOM_CHOICE" -> RandomChoice.draw(q,Random(538))
            "REDACT" -> TextRedaction.mask(q)
            "SMS_DRAFT" -> SmsDraftCommand.parse(q)
            "CALENDAR_DRAFT" -> CalendarDraftCommand.parse(q,zone,today)
            "CATALOG" -> CommandCatalog.find(q)?.map{it.title}
            "NOTES" -> NoteCommand.parse(q)?.let{
                if(it==NoteCommand.ListNotes)"LIST" else it.toString()
            }
            "LARGE_PRINT" -> LargePrintCommand.parse(q)
            "GROQ_FIRST","PRIVATE_STOP","TEXT_PLAN","SCOPED_APP","FORMAT_REJECTED","UNAVAILABLE" -> null
            else -> "SINGLE_ACTION_ROUTE"
        }
        return Outcome(route,data?.toString())
    }
    private fun typo(q:String):String{
        val header=q.substringBefore(':').substringBefore(';')
        val words=Regex("""\p{L}{4,}""").findAll(header).toList()
        val word=words.firstOrNull{!it.value.equals("lütfen",ignoreCase=true)}?:return q
        val index=word.range.first+word.value.length/2
        return q.removeRange(index,index+1)
    }
    @Test fun measureEveryCatalogRow(){
        val i=InstrumentationRegistry.getInstrumentation()
        check(android.os.Build.MODEL=="NX799J" && InstrumentationRegistry.getArguments().getString("study")=="orbit-own-full-195")
        val runs=mutableListOf<String>()
        val lines=i.context.assets.open("orbit-physical-195-audit.tsv")
            .bufferedReader(Charsets.UTF_8).use{it.readLines()}.filter(String::isNotBlank)
        val ids=mutableSetOf<String>()
        for(line in lines){
            val (id,expectedRoute,canonical,everyday,indirect)=line.split('\t',limit=5)
            assertTrue("Duplicate task "+id,ids.add(id))
            val base=inspect(canonical)
            val baseOK=base.result!=null&&(expectedRoute=="AUTO"||base.route.name==expectedRoute)
            val candidates=listOf("REFERANS" to canonical,"GUNLUK" to everyday,"DOLAYLI" to indirect,"YAZIM_HATASI" to typo(canonical))
            assertEquals(id,4,candidates.map{it.second}.distinct().size)
            for((style,prompt) in candidates){
                val measured=inspect(prompt)
                val configured=TaskRouting.choose(prompt,true,true,true,true)
                val status=when{
                    expectedRoute=="APP_SCOPE" -> if(configured.name in setOf("SCOPED_APP","GROQ_FIRST"))"DIS_AKIS_GEREKIR" else "YEREL_PLAN_YOK"
                    !baseOK -> "REFERANS_DOGRULANAMADI"
                    measured==base -> "DOGRU"
                    measured.result==null -> "YEREL_PLAN_YOK"
                    else -> "FARKLI_PLAN_VEYA_DEGER"
                }
                runs.add(JSONObject().put("gorev",id).put("yazim",style).put("komut",prompt)
                    .put("durum",status).put("beklenen_rota",if(expectedRoute=="AUTO")base.route.name else expectedRoute)
                    .put("referans_deger",base.result.orEmpty()).put("yerel_rota",measured.route.name)
                    .put("yerel_deger",measured.result.orEmpty()).put("groq_acikken_rota",configured.name).toString())
            }
        }
        assertEquals(195,ids.size)
        assertEquals(780,runs.size)
        val file=File(i.targetContext.filesDir,"orbit-physical-195-audit-dec15.jsonl")
        file.writeText(runs.joinToString("\n") + "\n", Charsets.UTF_8)
        i.sendStatus(2,android.os.Bundle().apply{putString("phoneAudit","195 scenarios / 780 literal prompts logged on NX799J")})
    }
}