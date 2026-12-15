package com.universal.agent.core

import android.content.ComponentName
import android.content.ContentUris
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Navigation only: no calendar provider queries, event access, scheduling or network requests. */
internal object CalendarDayTask {
    private const val pkg="com.google.android.calendar"
    private val tr=Locale.forLanguageTag("tr-TR")
    private val months=listOf("ocak","subat","mart","nisan","mayis","haziran","temmuz","agustos","eylul","ekim","kasim","aralik")
    private val verbs="""(?:ac(?:ar misin)?|goster|git|gotur)"""
    private val candidates=listOf(
        Regex("""(?:google )?takvimde (.+?) (?:gununu |tarihini |tarihine |gunune )?$verbs"""),
        Regex("""beni (.+?) (?:tarihine|gunune) (?:google )?takvimde gotur""")
    )
    private val natural=Regex("""(\d{1,2}) (${months.joinToString("|")}) (\d{4})""")
    private val dotted=Regex("""(\d{1,2})[./](\d{1,2})[./](\d{4})""")
    private val iso=Regex("""(\d{4})-(\d{2})-(\d{2})""")
    private val offset=Regex("""(\d{1,2}) gun (sonrasini|oncesini)""")
    private val menuLabels=setOf("Takvim Listesi ve Ayarlar çekmecesini göster","Show Calendar List and Settings drawer")
    private val dayLabels=setOf("Gün görünümü","Day view")
    private val displayFormat=DateTimeFormatter.ofPattern("d MMMM yyyy",tr)

    internal sealed interface DateTarget {
        data class Fixed(val date:LocalDate):DateTarget
        data class Offset(val days:Long):DateTarget
        fun date(today:LocalDate):LocalDate=when(this){
            is Fixed -> date
            is Offset -> today.plusDays(days)
        }
    }

    fun parse(input:String):EverydayTask.CalendarDay? {
        if(input.length>140 || input.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val s=LocalSpelling.fold(input.trim().lowercase(tr)).trimEnd('.','!','?').replace(Regex("""\s+""")," ")
        val phrase=candidates.firstNotNullOfOrNull{it.matchEntire(s)?.groupValues?.get(1)} ?: return null
        val relative=when(phrase){
            "bugunu" -> 0L
            "yarini" -> 1L
            "dunu" -> -1L
            "obur gunu","yarindan sonraki gunu" -> 2L
            else -> offset.matchEntire(phrase)?.destructured?.let{(count,dir)->
                count.toLong().takeIf{it in 1..90}?.let{if(dir=="sonrasini")it else -it}
            }
        }
        if(relative!=null)return EverydayTask.CalendarDay(DateTarget.Offset(relative))
        val parts=natural.matchEntire(phrase)?.destructured?.let{(d,m,y)->Triple(y.toInt(),months.indexOf(m)+1,d.toInt())}
            ?: dotted.matchEntire(phrase)?.destructured?.let{(d,m,y)->Triple(y.toInt(),m.toInt(),d.toInt())}
            ?: iso.matchEntire(phrase)?.destructured?.let{(y,m,d)->Triple(y.toInt(),m.toInt(),d.toInt())}
            ?: return null
        if(parts.first !in 1900..2100)return null
        val date=try{LocalDate.of(parts.first,parts.second,parts.third)}catch(_:DateTimeException){return null}
        return EverydayTask.CalendarDay(DateTarget.Fixed(date))
    }

    internal fun dayHeadingMatches(description:String?,date:LocalDate):Boolean {
        if(description==null || description.length>95)return false
        val text=LocalSpelling.fold(description.lowercase(tr))
            .replace(",", " ").replace(Regex("""\s+""")," ").trim()
        val trDate=LocalSpelling.fold(date.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy",tr)).lowercase(tr))
        val padded=LocalSpelling.fold(date.format(DateTimeFormatter.ofPattern("EEEE dd MMMM yyyy",tr)).lowercase(tr))
        val usDate=date.format(DateTimeFormatter.ofPattern("EEEE MMMM d yyyy",Locale.US)).lowercase(Locale.US)
        // This is Calendar's dedicated day header, not a matching event title or merely a month label.
        return text=="$trDate program gorunumunu ac" || text=="$padded program gorunumunu ac" || text=="$usDate open schedule view"
    }
    fun preview(target:DateTarget)=
        "${target.date(LocalDate.now()).format(displayFormat)} tarihini Takvim’in Gün görünümünde aç (etkinlikler değişmez)"

    private fun fail(message:String):Nothing=throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,message)
    suspend fun run(task:EverydayTask.CalendarDay,service:AgentAccessibilityService,active:()->Unit):String {
        val launcher=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val activity=service.packageManager.resolveActivity(launcher,
            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.takeIf{
            it.packageName==pkg && it.exported && it.permission.isNullOrEmpty() &&
                it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0
        } ?: fail("Bu cihazın Takvim uygulamasında tarih gezinmesi henüz doğrulanmadı.")
        val zone=ZoneId.systemDefault()
        val date=task.target.date(LocalDate.now(zone))
        val message="${date.format(displayFormat)} tarihini Takvim’in Gün görünümünde aç (etkinlikler değişmez)"
        if(!service.approval.confirm(message))throw ActionDeclined()
        active()
        if(!service.agentInForeground())fail("Orbit ekranı değişti; takvim açılmadı.")
        val timestamp=date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()
        val uri=ContentUris.withAppendedId(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build(),timestamp)
        fun launch(){
            val i=Intent(Intent.ACTION_VIEW,uri).setComponent(ComponentName(pkg,activity.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try{service.startActivity(i)}catch(_:RuntimeException){fail("Takvim tarihi açılamadı.")}
        }
        fun root():AccessibilityNodeInfo?{
            active()
            return service.rootInActiveWindow?.takeIf{service.foregroundPackage()==pkg &&
                it.packageName?.toString()==pkg && it.refresh()}
        }
        fun descendants(root:AccessibilityNodeInfo,test:(AccessibilityNodeInfo)->Boolean):List<AccessibilityNodeInfo>{
            val result=mutableListOf<AccessibilityNodeInfo>()
            var seen=0
            fun add(n:AccessibilityNodeInfo,depth:Int){
                if(depth>13 || ++seen>200 || n.windowId!=root.windowId || n.packageName?.toString()!=pkg)return
                if(n.isVisibleToUser && !n.isPassword && !n.isEditable && test(n))result.add(n)
                for(i in 0 until n.childCount)n.getChild(i)?.let{add(it,depth+1)}
            }
            add(root,0)
            return result
        }
        suspend fun awaitWindow(ms:Long,predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo? =
            withTimeoutOrNull(ms){
                var value:AccessibilityNodeInfo?=null
                while(value==null){value=root()?.takeIf(predicate);if(value==null)delay(110)}
                value
            }
        fun paywallFreeTap(node:AccessibilityNodeInfo,message:String){
            val latest=root()
            if(latest==null || latest.windowId!=node.windowId || !node.refresh() || !node.isVisibleToUser ||
                !node.isClickable || !node.isEnabled || !node.performAction(AccessibilityNodeInfo.ACTION_CLICK))fail(message)
        }
        fun onDay(root:AccessibilityNodeInfo)=descendants(root){
            it.className?.toString()=="android.view.View" && dayHeadingMatches(it.contentDescription?.toString(),date)
        }.size==1
        launch()
        if(awaitWindow(4500,::onDay)==null){
            val r=awaitWindow(4200){current->descendants(current){ it.isClickable && it.contentDescription?.toString() in menuLabels }.size==1}
                ?: fail("Takvim’in Gün görünümü doğrulanamadı.")
            val menu=descendants(r){it.isClickable && it.contentDescription?.toString() in menuLabels}.single()
            paywallFreeTap(menu,"Takvim görünüm menüsü açılamadı.")
            val drawer=awaitWindow(3500){current->descendants(current){
                it.viewIdResourceName=="Day" && it.contentDescription?.toString() in dayLabels && it.isClickable
            }.size==1} ?: fail("Takvim’de Gün görünümü bulunamadı.")
            val day=descendants(drawer){it.viewIdResourceName=="Day" && it.contentDescription?.toString() in dayLabels && it.isClickable}.single()
            paywallFreeTap(day,"Takvim’in Gün görünümü açılamadı.")
            delay(500)
            if(root()?.let(::onDay)!=true){
                launch()
                if(awaitWindow(6000,::onDay)==null)fail("Takvim’de istenen gün doğrulanamadı; etkinlikler değiştirilmedi.")
            }
        }
        return "${date.format(displayFormat)} Takvim’in Gün görünümünde açıldı; etkinlik değiştirilmedi"
    }
}
