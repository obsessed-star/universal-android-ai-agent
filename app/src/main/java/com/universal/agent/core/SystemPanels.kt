package com.universal.agent.core

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Opens only Android's system panels. No notification text, toggle values or quick-setting actions are read. */
internal object SystemPanels {
    enum class Target(val label:String){
        QUICK("Hızlı Ayarlar"), NOTIFICATIONS("Bildirim paneli"), EDITOR("Hızlı Ayarlar düzenleyicisi")
    }
    private const val pkg="com.android.systemui"
    private val tr=Locale.forLanguageTag("tr")
    private val quick=Regex("""(?:hizli ayarlari|hizli ayar panelini|ekranin ustundeki kisayol panelini) (?:ac(?:ar misin)?|goster)""")
    private val notifications=Regex("""(?:bildirim(?:ler)? panelini|bildirim perdesini|bildirimlerin geldigi ust ekrani) (?:ac(?:ar misin)?|goster|indir)""")
    private val editor=Regex("""(?:hizli ayarlar duzenleme ekranini|hizli ayar kutucuklarini duzenledigim ekrani|hizli ayar kisayollarinin duzenleme menusunu) (?:ac(?:ar misin)?|goster)""")
    fun parse(command:String):EverydayTask.Panel? {
        if(command.length>130 || command.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val t=LocalSpelling.fold(command.trim().lowercase(tr)).trimEnd('.', '!', '?').replace(Regex("""\s+""")," ")
        return when{
            quick.matches(t)->EverydayTask.Panel(Target.QUICK)
            notifications.matches(t)->EverydayTask.Panel(Target.NOTIFICATIONS)
            editor.matches(t)->EverydayTask.Panel(Target.EDITOR)
            else->null
        }
    }
    fun preview(target:Target)=when(target){
        Target.NOTIFICATIONS->"Android bildirim panelini aç (bildirim içerikleri okunmaz)"
        Target.QUICK->"Android Hızlı Ayarlar panelini aç (ayarlar değiştirilmez)"
        Target.EDITOR->"Android Hızlı Ayarlar düzenleyicisini aç (kutucuklar değiştirilmez)"
    }

    private fun fail(message:String):Nothing=throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,message)

    suspend fun run(target:Target,service:AgentAccessibilityService,active:()->Unit):String{
        if(!service.approval.confirm(preview(target)))throw ActionDeclined()
        active()
        if(!service.agentInForeground())fail("Orbit ekranı değişti; panel açılmadı.")
        val action=if(target==Target.NOTIFICATIONS)AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        if(!service.performGlobalAction(action))fail("Android paneli açmayı kabul etmedi.")

        // The shade is a system window; foregroundPackage() deliberately selects application windows only.
        fun roots():List<AccessibilityNodeInfo>{
            active()
            return (service.windows.mapNotNull{it.root}+listOfNotNull(service.rootInActiveWindow))
                .filter{it.packageName?.toString()==pkg && it.refresh()}
                .distinctBy{it.windowId}
        }
        fun nodes(root:AccessibilityNodeInfo,id:String)=
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").filter{
                it.packageName?.toString()==pkg && it.windowId==root.windowId && it.refresh() && it.isVisibleToUser
            }
        fun edit(root:AccessibilityNodeInfo)=listOf("qs_footer_actions_edit_container","edit","qs_edit")
            .flatMap{nodes(root,it)}.distinct().singleOrNull{
                it.isClickable && it.isEnabled && !it.isEditable && !it.isPassword
            }
        fun quickOpen(root:AccessibilityNodeInfo):Boolean =
            (listOf("qs_pager","expanded_qs_scroll_view","quick_settings_panel","qs_panel","quick_settings_container")
                .any{nodes(root,it).isNotEmpty()} &&
                (edit(root)!=null || nodes(root,"qs_footer_actions_container").isNotEmpty()))
        fun notificationsOpen(root:AccessibilityNodeInfo):Boolean =
            listOf("notification_stack_scroller","notification_list","notification_stack_scroll_layout")
                .any{nodes(root,it).isNotEmpty()}
        fun editorOpen(root:AccessibilityNodeInfo):Boolean =
            (nodes(root,"qs_edit_button_back").isNotEmpty() && nodes(root,"qs_edit_button_back_text").any{
                it.text?.toString() in setOf("Düzenle","Edit")
            }) || (nodes(root,"qs_customize").isNotEmpty() && nodes(root,"qs_customizer_header").isNotEmpty())
        suspend fun await(test:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo?=withTimeoutOrNull(5300){
            var root:AccessibilityNodeInfo?=null
            while(root==null){root=roots().firstOrNull(test); if(root==null)delay(115)}
            root
        }

        if(target==Target.NOTIFICATIONS){
            if(await(::notificationsOpen)==null)fail("Android bildirim paneli ekranda doğrulanamadı.")
            return "Bildirim paneli açıldı; bildirim içerikleri okunmadı"
        }
        val root=await(::quickOpen) ?: fail("Android Hızlı Ayarlar paneli ekranda doğrulanamadı.")
        if(target==Target.QUICK)return "Hızlı Ayarlar açıldı; ayarlar değiştirilmedi"
        val editButton=edit(root) ?: fail("Hızlı Ayarlar düzenleme düğmesi doğrulanamadı.")
        active()
        if(roots().none{it.windowId==root.windowId && quickOpen(it)} || !editButton.refresh() ||
            !editButton.isVisibleToUser || !editButton.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            fail("Hızlı Ayarlar düzenleyicisi açılamadı.")
        if(await(::editorOpen)==null)fail("Düzenleme ekranı doğrulanamadı; kutucuklara dokunulmadı.")
        return "Hızlı Ayarlar düzenleyicisi açıldı; kutucuklar değiştirilmedi"
    }
}
