package com.universal.agent.core

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.DocumentsContract
import com.universal.agent.FilteredPickerActivity
import com.universal.agent.control.AgentAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

internal object FilteredFilePicker {
    enum class Kind(val title:String,val mime:String){
        PDF("PDF","application/pdf"), IMAGE("Resim","image/*"), TEXT("Metin","text/plain")
    }
    const val extraKind="orbit.picker.kind"
    private val tr=Locale.forLanguageTag("tr")
    private val packages=listOf("com.google.android.documentsui","com.android.documentsui")
    private val patterns=mapOf(
        Kind.PDF to Regex("""(?:pdf(?: dosyasi)? secme ekranini ac(?:ar misin)?|indirilen pdf'?leri secebilecegim ekrani ac)"""),
        Kind.IMAGE to Regex("""(?:(?:fotograf|resim) secme ekranini ac(?:ar misin)?|yalnizca resim secebilecegim ekrani ac)"""),
        Kind.TEXT to Regex("""(?:(?:metin|txt) dosyasi secme ekranini ac(?:ar misin)?|indirilen txt dosyalarini secebilecegim ekrani ac)""")
    )
    private val albumRequest=Regex("""(?:fotograf secicide albumleri (?:ac|goster)|fotograf albumlerini (?:ac|goster))""")
    fun parse(command:String):EverydayTask.FilteredPick? {
        if(command.length>130 || command.any {it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()}) return null
        val s=LocalSpelling.fold(command.trim().lowercase(tr)).replace('’','\'').trimEnd('.','?','!')
            .replace(Regex("""\s+""")," ")
        if(albumRequest.matches(s))return EverydayTask.FilteredPick(Kind.IMAGE,albums=true)
        return patterns.entries.singleOrNull{(_,p)->p.matches(s)}?.let{EverydayTask.FilteredPick(it.key)}
    }

    fun preview(kind:Kind,albums:Boolean=false):String =
        if(albums) "Fotoğraf seçicinin Koleksiyonlar bölümünü aç (fotoğraf seçilmez)" else
        "${kind.title} dosyaları için Android dosya seçicisini aç (dosyayı sen seçersin; Orbit içeriğini okumaz)"

    fun build(kind:Kind,pm:PackageManager):Intent? {
        if(kind==Kind.IMAGE && android.os.Build.VERSION.SDK_INT>=33){
            val photos=Intent(android.provider.MediaStore.ACTION_PICK_IMAGES)
                .setType(kind.mime).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            val known=setOf("com.google.android.photopicker","com.android.photopicker",
                "com.google.android.providers.media.module","com.android.providers.media.module")
            val activity=pm.resolveActivity(photos,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.takeIf{it.exported && it.packageName in known && it.permission.isNullOrEmpty() &&
                    it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0}
            if(activity!=null)return photos.setComponent(android.content.ComponentName(activity.packageName,activity.name))
        }
        return buildDocuments(kind,pm)
    }

    private fun buildDocuments(kind:Kind,pm:PackageManager):Intent? = packages.firstNotNullOfOrNull { pkg ->
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setPackage(pkg)
            .setType(kind.mime)
            .putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            .putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                if(kind==Kind.IMAGE) DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Pictures")
                else DocumentsContract.buildRootUri("com.android.providers.downloads.documents","downloads"))
        val target=pm.resolveActivity(i,PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.takeIf { it.exported && it.packageName==pkg && it.permission.isNullOrEmpty() &&
                it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0 }
        target?.let{ i.setComponent(android.content.ComponentName(pkg,it.name)) }
    }

    suspend fun run(kind:Kind,service:AgentAccessibilityService,active:()->Unit,albums:Boolean=false):String {
        val intent=build(kind,service.packageManager)
        val target=intent?.component?.packageName
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Bu cihazda doğrulanmış Android dosya seçicisi bulunamadı.")
        if(albums && (android.os.Build.VERSION.SDK_INT<33 || intent.action!=android.provider.MediaStore.ACTION_PICK_IMAGES))
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Bu cihazda doğrulanmış Koleksiyonlar bölümü bulunamadı.")
        if(!service.approval.confirm(preview(kind,albums))) throw ActionDeclined()
        active()
        if(!service.agentInForeground()) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Orbit ekranı değişti; dosya seçici açılmadı.")
        try{
            service.startActivity(Intent(service,FilteredPickerActivity::class.java)
                .putExtra(extraKind,kind.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }catch(_:RuntimeException){
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Dosya seçici açılamadı.")
        }
        val visible=withTimeoutOrNull(6500){
            while (service.foregroundPackage()!=target){
                active();delay(120)
            }
            active()
            true
        }
        if(visible!=true)throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Android dosya seçicisi ekranda doğrulanamadı.")
        if(albums){
            val collectionLabels=setOf("Koleksiyonlar","Collections","Albümler","Albums")
            val photoLabels=setOf("Fotoğraflar","Photos")
            fun tabs():Pair<android.view.accessibility.AccessibilityNodeInfo,android.view.accessibility.AccessibilityNodeInfo>?{
                active()
                if(service.foregroundPackage()!=target)return null
                val root=service.rootInActiveWindow?.takeIf{it.packageName?.toString()==target} ?: return null
                // Compose exposes these controls via content descriptions, not searchable text.
                val matches=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
                var visited=0
                fun collect(node:android.view.accessibility.AccessibilityNodeInfo,depth:Int){
                    if(depth>12 || ++visited>180 || node.windowId!=root.windowId ||
                        node.packageName?.toString()!=target || !node.isVisibleToUser)return
                    val desc=node.contentDescription?.toString()
                    if(!node.isEditable && !node.isPassword && (desc in collectionLabels || desc in photoLabels))
                        matches+=node
                    for(i in 0 until node.childCount)node.getChild(i)?.let{collect(it,depth+1)}
                }
                collect(root,0)
                fun tab(names:Set<String>)=matches.singleOrNull{it.contentDescription?.toString() in names}
                val album=tab(collectionLabels) ?: return null
                val photo=tab(photoLabels) ?: return null
                return album to photo
            }
            val first=withTimeoutOrNull(5800){
                var found=tabs()
                while(found==null){delay(100);found=tabs()}
                found
            } ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Fotoğraf seçicinin sekmeleri doğrulanamadı.")
            if(!first.first.isSelected && !(first.first.isEnabled && first.first.isClickable &&
                first.first.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)))
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Koleksiyonlar sekmesi açılamadı.")
            val verified=withTimeoutOrNull(4500){
                while(tabs()?.let{it.first.isSelected && !it.second.isSelected}!=true)delay(100)
                true
            }
            if(verified!=true)throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Koleksiyonlar sekmesi doğrulanamadı.")
            return "Fotoğraf seçicide Koleksiyonlar açıldı; fotoğraf seçilmedi"
        }
        return "${kind.title} dosya seçicisi açıldı; Orbit dosya seçmedi veya okumadı"
    }
}
