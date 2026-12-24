package com.universal.agent.core

import android.content.Intent
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Verified navigation in the OEM clock. We never interact with alarm, timer or stopwatch controls. */
internal object ClockTabs {
    private val tr=Locale.forLanguageTag("tr")
    private const val pkg="zte.com.cn.alarmclock"

    enum class Tab(val label: String, val id: String, val tags: Set<String>, val markers: Set<String>) {
        WORLD("World clock","tab1",setOf("Dünya saati","World clock","Clock"),setOf("add_button_global_time")),
        STOPWATCH("Stopwatch","tab2",setOf("Kronometre","Stopwatch"),setOf("start_button","laps_list")),
        TIMERS("Timer","tab3",setOf("Zamanlayıcı","Timer"),setOf("countdown_grid","start_button"))
    }
    private val action = """(?:ac(?:ar misin)?|goster|bul|gotur|git)"""
    private val world = Regex("""(?:dunya saati (?:sekmesini|menusunu|ekranini)|dunya saatlerini) $action|(?:baska ulkelerde|dunyanin baska yerlerinde) saatin kac oldugu (?:bolumu|ekrani) goster""")
    private val stopwatch = Regex("""kron(?:ometre|oemtre)(?:yi| (?:sekmesini|ekranini|menusunu)) $action|gecen sureyi olcen ekrani goster""")
    private val timers = Regex("""(?:zamanlayici|geri sayim) (?:sekmesini|menusunu|ekranini) $action|geri sayimlarin oldugu ekrani goster""")
    private val cityPicker = Regex("""dunya saatinde sehir(?:ler)? (?:secme|arama) (?:ekranini|menusunu) $action|dunya saati sehir listesini (?:ac|goster)""")
    private val findCity = Regex("""dunya saatinde (londra|london|paris|tokyo|berlin)(?:'?(?:yi|yu|i|u))? (?:ara|bul|goster)|(?:saat uygulamasinda )?(londra|london|paris|tokyo|berlin)(?:'?(?:yi|yu|i|u))? dunya saatinde (?:ara|bul|goster)""")

    fun parse(input: String): EverydayTask.ClockView? {
        if (input.length>145 || input.any { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() }) return null
        val s=LocalSpelling.fold(input.trim().lowercase(tr)).replace('’','\'').trimEnd('.','?','!')
            .replace(Regex("""\s+""")," ")
        findCity.matchEntire(s)?.let {
            val alias=it.groupValues.drop(1).first(String::isNotEmpty)
            val city=when(alias){
                "londra","london" -> "Londra"
                "paris" -> "Paris"
                "tokyo" -> "Tokyo"
                "berlin" -> "Berlin"
                else -> return null
            }
            return EverydayTask.ClockView(Tab.WORLD,true,city)
        }
        return when {
            cityPicker.matches(s) -> EverydayTask.ClockView(Tab.WORLD,true)
            world.matches(s) -> EverydayTask.ClockView(Tab.WORLD)
            stopwatch.matches(s) -> EverydayTask.ClockView(Tab.STOPWATCH)
            timers.matches(s) -> EverydayTask.ClockView(Tab.TIMERS)
            else -> null
        }
    }

    internal fun cityRowMatches(label:String,city:String):Boolean =
        LocalSpelling.fold(label.substringBefore(',').trim().lowercase(tr)) == LocalSpelling.fold(city.lowercase(tr))

    fun preview(task:EverydayTask.ClockView):String =
        if (task.city!=null) "Search World clock for ${task.city} without adding a city"
        else if(task.cityPicker) "Open the World clock city list without adding a city"
        else "Open the ${task.tab.label} tab without changing alarms, timers or settings"

    private fun failure(reason:String):Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,reason)

    private fun nodes(root:AccessibilityNodeInfo,id:String) =
        root.findAccessibilityNodeInfosByViewId(id).filter {
            it.isVisibleToUser && it.windowId==root.windowId && it.packageName?.toString()==pkg && it.refresh()
        }

    private fun view(root:AccessibilityNodeInfo,id:String) = nodes(root,"$pkg:id/$id").singleOrNull()

    private fun tab(root:AccessibilityNodeInfo, tab:Tab): Pair<AccessibilityNodeInfo, AccessibilityNodeInfo>? {
        val bar=view(root,"tabBar") ?: return null
        val target=view(bar,tab.id)?.takeIf {
            it.isClickable && it.isEnabled && !it.isEditable && !it.isCheckable && !it.isPassword
        } ?: return null
        val label=(0 until target.childCount).mapNotNull(target::getChild).singleOrNull {
            it.isVisibleToUser && !it.isClickable && it.windowId==root.windowId &&
                it.packageName?.toString()==pkg && it.text?.toString() in tab.tags
        } ?: return null
        return target to label
    }

    suspend fun run(task: EverydayTask.ClockView,service: AgentAccessibilityService,active:()->Unit):String {
        val request=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val target=service.packageManager.resolveActivity(request,
            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.takeIf {
                it.exported && it.packageName==pkg &&
                    it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0 &&
                    (it.permission.isNullOrEmpty() || service.checkSelfPermission(it.permission)==PackageManager.PERMISSION_GRANTED)
            } ?: failure("Zerage has not verified this task with the Clock app on this device yet.")
        if(!service.approval.confirm(preview(task))) throw ActionDeclined()
        active()
        if(!service.agentInForeground()) failure("The Zerage screen changed. Clock was not opened.")
        try {
            service.startActivity(request.setComponent(ComponentName(pkg,target.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (_:RuntimeException) { failure("Could not open Clock.") }

        fun root():AccessibilityNodeInfo? {
            active()
            return service.rootInActiveWindow?.takeIf {
                service.foregroundPackage()==pkg && it.packageName?.toString()==pkg && it.refresh()
            }
        }
        suspend fun awaitClock(message:String,test:(AccessibilityNodeInfo)->Boolean): AccessibilityNodeInfo =
            withTimeoutOrNull(5500) {
                var found:AccessibilityNodeInfo?=null
                while(found==null){ found=root()?.takeIf(test); if(found==null)delay(130) }
                found
            } ?: failure(message)

        val pane=awaitClock("Could not verify the Clock tabs.") { tab(it,task.tab)!=null }
        val (button,label)=tab(pane,task.tab) ?: failure("The Clock tab changed.")
        if(!label.isSelected && !button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) failure("Could not open the tab.")
        val selected=awaitClock("Could not verify the ${task.tab.label} screen.") { window ->
            window.windowId==pane.windowId && tab(window,task.tab)?.second?.isSelected==true &&
                task.tab.markers.all { nodes(window,"$pkg:id/$it").isNotEmpty() }
        }
        if(!task.cityPicker) return "Opened ${task.tab.label}. No settings were changed."
        val add=view(selected,"add_button_global_time")?.takeIf { it.isClickable && it.isEnabled }
            ?: failure("Could not find the city picker button.")
        if(!add.performAction(AccessibilityNodeInfo.ACTION_CLICK)) failure("Could not open the city list.")
        fun field(root:AccessibilityNodeInfo) = nodes(root,"android:id/search_src_text").singleOrNull {
            it.isEditable && it.isEnabled && !it.isPassword &&
                it.className?.toString()=="android.widget.AutoCompleteTextView"
        }
        val picker=awaitClock("Could not verify the World clock city picker.") {
            view(it,"showCityList")!=null && field(it)!=null
        }
        val city=task.city ?: return "Opened the World clock city list. No city was added."
        val edit=field(picker) ?: failure("The city search field changed.")
        val typed=edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,city)
        })
        if(!typed) failure("Could not start the city search.")
        awaitClock("Could not verify a result for $city. No city was added.") { root ->
            root.windowId==picker.windowId && field(root)?.text?.toString()==city &&
                view(root,"showCityList")?.let { list ->
                    nodes(list,"$pkg:id/cityname").count {
                        cityRowMatches(it.text?.toString().orEmpty(),city)
                    }==1
                }==true
        }
        return "Found $city in World clock. No city was added."
    }
}
