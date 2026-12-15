package com.universal.agent.core

import android.app.DownloadManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Navigate a trusted local files UI. No storage grants, file reads, uploads, copies or file-row clicks. */
internal object DownloadsTask {
    private val tr=Locale.forLanguageTag("tr")
    private const val stem="""[\p{L}\p{N}][\p{L}\p{N} _().-]{0,64}\.(?:pdf|txt|docx?|xlsx?|png|jpe?g|webp|zip|csv)"""
    private val searchA=Regex("""^(?:[İiIı]ndirilenlerde|[İiIı]ndirilenler klasöründe) +["“]?($stem)["”]? +(dosyasını +)?(?:ara|bul|göster)$""",RegexOption.IGNORE_CASE)
    private val searchB=Regex("""^["“]?($stem)["”]? +(dosyasını +)?(?:[İiIı]ndirilenlerde|[İiIı]ndirilenler klasöründe) +(?:ara|bul|göster)$""",RegexOption.IGNORE_CASE)
    private val downloads=Regex("""(?:indirilenleri|indirilen(?:ler)? dosyalari|indirilenler klasorunu) (?:ac(?:ar misin)?|goster)|telefonuma indirdigim dosyalarin oldugu klasoru goster""")
    private val recent=Regex("""(?:son kullanilan dosyalari|son dosyalari|dosyalarda son kullanilanlari) (?:ac(?:ar misin)?|goster)|yakinda actigim dosyalarin oldugu bolumu goster""")
    private val pkgCandidates=listOf("com.google.android.documentsui","com.android.documentsui")
    private val downloadsLabels=setOf("İndirilenler","Downloads")
    private val recentLabels=setOf("Son","Recent","Son kullanılanlar")
    private val rootLabels=setOf("Kök dizinleri göster","Show roots","Open navigation drawer")
    private val openSearchLabels=setOf("Ara","Search")

    fun parse(input: String): EverydayTask.Downloads? {
        if(input.length>125 || input.any { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() })return null
        val exact=input.trim().trimEnd('?','!','.')
        val name=(searchA.matchEntire(exact) ?: searchB.matchEntire(exact))?.groupValues?.get(1)
        if(name!=null && ".." !in name) return EverydayTask.Downloads(name=name)
        val text=LocalSpelling.fold(exact.lowercase(tr)).replace(Regex("""\s+""")," ")
        return when{
            downloads.matches(text) -> EverydayTask.Downloads()
            recent.matches(text) -> EverydayTask.Downloads(recent=true)
            else -> null
        }
    }

    fun preview(task: EverydayTask.Downloads):String = when {
        task.name!=null -> "İndirilenler’de ${task.name} adlı dosyayı ara (dosya açılmaz veya paylaşılmaz)"
        task.recent -> "Son kullanılan dosyalar bölümünü aç (dosya açılmaz)"
        else -> "İndirilenler klasörünü göster (dosya açılmaz)"
    }

    internal fun sameFile(shown:String,requested:String):Boolean =
        Normalizer.normalize(shown,Normalizer.Form.NFC)==Normalizer.normalize(requested,Normalizer.Form.NFC)

    private fun failure(reason:String):Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,reason)

    suspend fun run(task:EverydayTask.Downloads,service:AgentAccessibilityService,active:()->Unit):String {
        val pm=service.packageManager
        val target=pkgCandidates.firstNotNullOfOrNull { pkg ->
            val intent=Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).setPackage(pkg)
            pm.resolveActivity(intent, PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.takeIf { it.exported && it.packageName==pkg &&
                    it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0 &&
                    (it.permission.isNullOrEmpty() || service.checkSelfPermission(it.permission)==PackageManager.PERMISSION_GRANTED) }
        } ?: failure("Android’in yerel İndirilenler ekranı bu cihazda bulunamadı.")
        val pkg=target.packageName
        if(!service.approval.confirm(preview(task))) throw ActionDeclined()
        active()
        if(!service.agentInForeground()) failure("Orbit ekranı değişti; Dosyalar açılmadı.")
        try {
            service.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
                .setComponent(ComponentName(pkg,target.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        } catch (_:RuntimeException) { failure("İndirilenler ekranı açılamadı.") }
        fun root():AccessibilityNodeInfo? {
            active()
            return service.rootInActiveWindow?.takeIf { service.foregroundPackage()==pkg &&
                it.packageName?.toString()==pkg && it.refresh() }
        }
        fun nodes(area:AccessibilityNodeInfo,id:String) =
            area.findAccessibilityNodeInfosByViewId(id).filter {
                it.isVisibleToUser && it.packageName?.toString()==pkg && it.windowId==area.windowId && it.refresh()
            }
        fun part(root:AccessibilityNodeInfo,id:String)=nodes(root,"$pkg:id/$id").singleOrNull()
        fun label(node:AccessibilityNodeInfo?)=node?.text?.toString().orEmpty()
        fun namedControls(area:AccessibilityNodeInfo,descriptions:Set<String>):List<AccessibilityNodeInfo> =
            descriptions.flatMap { text -> area.findAccessibilityNodeInfosByText(text) }.filter{
                it.isVisibleToUser && it.windowId==area.windowId && it.packageName?.toString()==pkg &&
                    it.contentDescription?.toString() in descriptions && it.isEnabled && it.isClickable && it.refresh()
            }.distinct()
        fun isSection(root:AccessibilityNodeInfo,labels:Set<String>):Boolean {
            // A layout wrapper can be omitted from Accessibility regardless of its UI resource ID.
            val breadcrumb=nodes(root,"$pkg:id/breadcrumb_text").count { label(it) in labels }==1
            val namedRoot=namedControls(root,rootLabels).isNotEmpty()
            val toolbar=part(root,"toolbar")
            val toolbarTitle=toolbar?.let { bar ->
                (0 until bar.childCount).mapNotNull(bar::getChild).count {
                    it.isVisibleToUser && !it.isClickable && it.className?.toString()=="android.widget.TextView" &&
                        label(it) in labels
                }==1
            } ?: false
            // Some DocumentsUI builds omit the toolbar ID from accessibility, but
            // the heading, roots button and verified search button remain siblings.
            val search=part(root,"option_menu_search")?.takeIf {
                it.isClickable && it.contentDescription?.toString() in openSearchLabels
            }
            val cluster=search?.parent?.let { row ->
                (0 until row.childCount).mapNotNull(row::getChild).filter {
                    it.isVisibleToUser && it.windowId==root.windowId && it.packageName?.toString()==pkg
                }
            }.orEmpty()
            val recentTitle=labels==recentLabels && part(root,"roots_list")==null &&
                cluster.count { it.isClickable && it.contentDescription?.toString() in rootLabels }==1 &&
                cluster.count { !it.isClickable && !it.isEditable && it.text?.toString() in recentLabels }==1
            return recentTitle || ((breadcrumb || toolbarTitle) &&
                (namedRoot || nodes(root,"$pkg:id/option_menu_search").any { it.contentDescription?.toString() in openSearchLabels }))
        }

        suspend fun awaitFiles(message:String,test:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo =
            withTimeoutOrNull(5700){
                var found:AccessibilityNodeInfo?=null
                while(found==null){found=root()?.takeIf(test);if(found==null)delay(130)}
                found
            } ?: failure(message)
        fun tap(node:AccessibilityNodeInfo?,message:String) {
            active()
            val current=root()
            if(current==null || node==null || current.windowId!=node.windowId ||
                !node.refresh() || !node.isEnabled || !node.isVisibleToUser ||
                node.packageName?.toString()!=pkg || !node.isClickable ||
                !node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) failure(message)
        }
        val start=awaitFiles("İndirilenler klasörü doğrulanamadı.") { isSection(it,downloadsLabels) }
        if(task.recent){
            val roots=namedControls(start,rootLabels).singleOrNull()
            tap(roots,"Dosyalar yan menüsü açılamadı.")
            val drawer=awaitFiles("Son kullanılanlar bölümü bulunamadı.") { part(it,"roots_list")!=null }
            val list=part(drawer,"roots_list") ?: failure("Klasör listesi değişti.")
            val label=nodes(list,"android:id/title").singleOrNull { label(it) in recentLabels }
                ?: failure("Son kullanılanlar seçeneği doğrulanamadı.")
            var row=label
            repeat(3) { if(!row.isClickable) row=row.parent ?: failure("Son kullanılanlar satırı bulunamadı.") }
            tap(row,"Son kullanılanlar bölümü açılamadı.")
            awaitFiles("Son kullanılanlar ekranı doğrulanamadı.") { isSection(it,recentLabels) }
            return "Son kullanılan dosyalar bölümü açıldı; dosya açılmadı"
        }
        val wanted=task.name ?: return "İndirilenler klasörü açıldı; dosya açılmadı"
        val search=part(start,"option_menu_search")?.takeIf {
            it.contentDescription?.toString() in openSearchLabels && !it.isEditable
        }
        tap(search,"İndirilenler’de arama düğmesi bulunamadı.")
        fun searchBox(root:AccessibilityNodeInfo)=part(root,"search_src_text")?.takeIf {
            it.isEditable && it.isEnabled && !it.isPassword &&
                it.className?.toString()=="android.widget.AutoCompleteTextView"
        }
        val searchWindow=awaitFiles("Yerel dosya arama kutusu bulunamadı.") { searchBox(it)!=null }
        val edit=searchBox(searchWindow) ?: failure("Dosya arama kutusu değişti.")
        if(!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,wanted)
        })) failure("Dosya adı aramaya yazılamadı.")
        val ready=awaitFiles("Dosya adı aramaya yazıldığında doğrulanamadı.") {
            it.windowId==searchWindow.windowId && label(searchBox(it))==wanted
        }
        // Submit only the exact verified local-search field. No file is selected.
        if (android.os.Build.VERSION.SDK_INT >= 30)
            searchBox(ready)?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        awaitFiles("İndirilenler’de bu tam dosya adı doğrulanamadı; dosya açılmadı.") { area ->
            area.windowId==searchWindow.windowId && label(searchBox(area))==wanted &&
                (nodes(area,"android:id/title")+nodes(area,"$pkg:id/title")).count {
                    !it.isEditable && sameFile(label(it),wanted)
                }==1
        }
        return "${wanted} İndirilenler’de bulundu; dosya açılmadı veya paylaşılmadı"
    }
}
