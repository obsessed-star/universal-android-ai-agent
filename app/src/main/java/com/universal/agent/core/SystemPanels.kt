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
        QUICK("Quick Settings"), NOTIFICATIONS("Notifications"), EDITOR("Quick Settings editor")
    }
    private const val pkg="com.android.systemui"
    private val tr=Locale.forLanguageTag("tr")
    private val quick=Regex("""(?:hizli ayarlari|hizli ayar panelini|ekranin ustundeki kisayol panelini) (?:ac(?:ar misin)?|goster)""")
    private val notifications=Regex("""(?:bildirim(?:ler)? panelini|bildirim perdesini|bildirimlerin geldigi ust ekrani) (?:ac(?:ar misin)?|goster|indir)""")
    private val editor=Regex("""(?:hizli ayarlar duzenleme ekranini|hizli ayar kutucuklarini duzenledigim ekrani|hizli ayar kisayollarinin duzenleme menusunu) (?:ac(?:ar misin)?|goster)""")
    private val englishOpen = """(?:please )?(?:open|show(?: me)?) (?:the )?"""
    private val englishQuick = Regex("""${englishOpen}quick settings(?: panel)?""")
    private val englishNotifications = Regex("""(?:${englishOpen}|(?:please )?pull down (?:the )?)notification (?:panel|shade)""")
    private val englishEditor = Regex("""${englishOpen}quick settings editor""")
    fun parse(command:String):EverydayTask.Panel? {
        if(command.length>130 || command.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val t=LocalSpelling.fold(command.trim().lowercase(tr)).trimEnd('.', '!', '?').replace(Regex("""\s+""")," ")
        return when{
            quick.matches(t) || englishQuick.matches(t)->EverydayTask.Panel(Target.QUICK)
            notifications.matches(t) || englishNotifications.matches(t)->EverydayTask.Panel(Target.NOTIFICATIONS)
            editor.matches(t) || englishEditor.matches(t)->EverydayTask.Panel(Target.EDITOR)
            else->null
        }
    }
    fun preview(target:Target)=when(target){
        Target.NOTIFICATIONS->"Open the notification panel without reading notification content"
        Target.QUICK->"Open Quick Settings without changing any settings"
        Target.EDITOR->"Open the Quick Settings editor without changing any tiles"
    }

    private fun fail(message:String):Nothing=throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,message)

    suspend fun run(target:Target,service:AgentAccessibilityService,active:()->Unit):String{
        if(!service.approval.confirm(preview(target)))throw ActionDeclined()
        active()
        if(!service.agentInForeground())fail("The Zerage screen changed. The panel did not open.")
        // AOSP marks structural panel views as not important for speech, but Android
        // still exposes their resource IDs when the service opts in. Restore the flag
        // before returning; this code only looks up a fixed set of native controls.
        val flag=android.accessibilityservice.AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        val info=service.serviceInfo
        val additional=info.flags and flag == 0
        if(additional)service.serviceInfo=info.apply{flags=flags or flag}
        try {
            if(additional)delay(180)
            active()
            return runVerifiedPanel(target,service,active)
        } finally {
            if(additional)service.serviceInfo=service.serviceInfo.apply{flags=flags and flag.inv()}
        }
    }

    private suspend fun runVerifiedPanel(target:Target,service:AgentAccessibilityService,active:()->Unit):String{
        if(!service.agentInForeground())fail("The Zerage screen changed. The panel did not open.")
        val action=if(target==Target.NOTIFICATIONS)AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        if(!service.performGlobalAction(action))fail("Android did not allow Zerage to open the panel.")

        // The shade is a system window; foregroundPackage() deliberately selects application windows only.
        fun roots():List<AccessibilityNodeInfo>{
            active()
            return (service.windows.mapNotNull{it.root}+listOfNotNull(service.rootInActiveWindow))
                .filter{it.packageName?.toString()==pkg}
                .distinctBy{it.windowId}
        }
        fun nodes(root:AccessibilityNodeInfo,id:String)=
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").filter{
                it.packageName?.toString()==pkg && it.windowId==root.windowId && it.isVisibleToUser
            }
        fun edit(root:AccessibilityNodeInfo)=listOf("qs_footer_actions_edit_container","edit","qs_edit")
            .flatMap{nodes(root,it)}.distinct().singleOrNull{
                it.isClickable && it.isEnabled && !it.isEditable && !it.isPassword
            }
        fun quickOpen(root:AccessibilityNodeInfo):Boolean {
            // AOSP exposes the expanded pager and brightness slider but does not always
            // expose its decorative footer to accessibility. Collapsed shortcuts have no pager.
            if(nodes(root,"qs_pager").isNotEmpty() && nodes(root,"brightness_slider").isNotEmpty()) return true
            return listOf("expanded_qs_scroll_view","quick_settings_panel","qs_panel","quick_settings_container")
                .any{nodes(root,it).isNotEmpty()} &&
                (edit(root)!=null || nodes(root,"qs_footer_actions_container").isNotEmpty())
        }
        fun notificationsOpen(root:AccessibilityNodeInfo):Boolean {
            val stack=listOf("notification_stack_scroller","notification_list","notification_stack_scroll_layout")
                .any{nodes(root,it).isNotEmpty()}
            // Some phones show the compact shortcuts and notification stack together.
            val combined=nodes(root,"quick_qs_panel").isNotEmpty() && nodes(root,"header_label").isNotEmpty()
            return stack && (!quickOpen(root) || combined)
        }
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
            if(await(::notificationsOpen)==null)fail("Could not verify the Android notification panel.")
            return "Notification panel opened. Notification content was not read."
        }
        val root=await(::quickOpen) ?: fail("Could not verify the Quick Settings panel.")
        if(target==Target.QUICK)return "Quick Settings opened. No settings were changed."
        val editButton=edit(root) ?: fail("Could not verify the Quick Settings edit button.")
        active()
        if(roots().none{it.windowId==root.windowId && quickOpen(it)} || !editButton.refresh() ||
            !editButton.isVisibleToUser || !editButton.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            fail("Could not open the Quick Settings editor.")
        if(await(::editorOpen)==null)fail("Could not verify the edit screen. No tiles were changed.")
        return "Quick Settings editor opened. No tiles were changed."
    }
}
