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
        PDF("PDF","application/pdf"), IMAGE("Image","image/*"), TEXT("Text","text/plain"),
        AUDIO("Audio","audio/*"), VIDEO("Video","video/*")
    }
    const val extraKind="orbit.picker.kind"
    private val tr=Locale.forLanguageTag("tr")
    private val packages=listOf("com.google.android.documentsui","com.android.documentsui")
    private val patterns=mapOf(
        Kind.PDF to Regex("""(?:pdf(?: dosyasi)? secme ekranini ac(?:ar misin)?|indirilen pdf'?leri secebilecegim ekrani ac)"""),
        Kind.IMAGE to Regex("""(?:(?:fotograf|resim) secme ekranini ac(?:ar misin)?|yalnizca resim secebilecegim ekrani ac)"""),
        Kind.TEXT to Regex("""(?:(?:metin|txt) dosyasi secme ekranini ac(?:ar misin)?|indirilen txt dosyalarini secebilecegim ekrani ac)"""),
        Kind.AUDIO to Regex("""(?:ses dosyasi|muzik dosyasi) secme ekranini ac(?:ar misin)?"""),
        Kind.VIDEO to Regex("""(?:video|video dosyasi) secme ekranini ac(?:ar misin)?""")
    )
    private val albumRequest=Regex("""(?:fotograf secicide albumleri (?:ac|goster)|fotograf albumlerini (?:ac|goster))""")
    private val englishOpen = """(?:please )?(?:open|show(?: me)?) (?:the )?"""
    private val englishPicker = Regex("""${englishOpen}(pdf|photo|image|text|txt|audio|music|video)(?: file)? picker""")
    private val englishAlbums = Regex("""${englishOpen}albums in the (?:photo|image) picker""")
    private val englishKinds = mapOf(
        "pdf" to Kind.PDF, "photo" to Kind.IMAGE, "image" to Kind.IMAGE,
        "text" to Kind.TEXT, "txt" to Kind.TEXT, "audio" to Kind.AUDIO,
        "music" to Kind.AUDIO, "video" to Kind.VIDEO
    )
    fun parse(command:String):EverydayTask.FilteredPick? {
        if(command.length>130 || command.any {it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()}) return null
        val s=LocalSpelling.fold(command.trim().lowercase(tr)).replace('’','\'').trimEnd('.','?','!')
            .replace(Regex("""\s+""")," ")
        if(albumRequest.matches(s) || englishAlbums.matches(s))return EverydayTask.FilteredPick(Kind.IMAGE,albums=true)
        englishPicker.matchEntire(s)?.let { return EverydayTask.FilteredPick(englishKinds.getValue(it.groupValues[1])) }
        return patterns.entries.singleOrNull{(_,p)->p.matches(s)}?.let{EverydayTask.FilteredPick(it.key)}
    }

    // A model may choose a kind only for an explicit picker request with a single file type.
    // This guard supplies no item, filename, directory or executable parameters.
    fun requestedKind(command:String):Kind? {
        val text=LocalSpelling.fold(command.lowercase(tr))
        if(!Regex("""\b(?:secici\w*|secebilecegim|secme|picker|choose|select)\b""").containsMatchIn(text))return null
        val labels=mapOf(Kind.PDF to """pdf\w*""",Kind.IMAGE to """fotograf\w*|resim\w*|image\w*|photo\w*""",
            Kind.TEXT to """txt\w*|text file\w*|metin dosya\w*""",Kind.AUDIO to """ses dosya\w*|muzik dosya\w*|audio\w*""",
            Kind.VIDEO to """video\w*""")
        return labels.entries.singleOrNull{Regex("""\b(?:${it.value})\b""").containsMatchIn(text)}?.key
    }

    fun preview(kind:Kind,albums:Boolean=false):String =
        if(albums) "Open Collections in the photo picker without selecting a photo" else
        "Open the Android file picker (${kind.title}). You choose the file. Zerage won't read it."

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
            ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't verify the Android file picker on this device.")
        if(albums && (android.os.Build.VERSION.SDK_INT<33 || intent.action!=android.provider.MediaStore.ACTION_PICK_IMAGES))
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't verify Collections on this device.")
        if(!service.approval.confirm(preview(kind,albums))) throw ActionDeclined()
        active()
        if(!service.agentInForeground()) throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"The Zerage screen changed. The file picker stayed closed.")
        try{
            service.startActivity(Intent(service,FilteredPickerActivity::class.java)
                .putExtra(extraKind,kind.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }catch(_:RuntimeException){
            throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't open the file picker.")
        }
        val visible=withTimeoutOrNull(6500){
            while (service.foregroundPackage()!=target){
                active();delay(120)
            }
            active()
            true
        }
        if(visible!=true)throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't verify the Android file picker.")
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
            } ?: throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't verify the photo picker tabs.")
            if(!first.first.isSelected && !(first.first.isEnabled && first.first.isClickable &&
                first.first.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)))
                throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't open Collections.")
            val verified=withTimeoutOrNull(4500){
                while(tabs()?.let{it.first.isSelected && !it.second.isSelected}!=true)delay(100)
                true
            }
            if(verified!=true)throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,"Couldn't confirm the Collections tab.")
            return "Opened Collections in the photo picker. No photo selected."
        }
        return "Opened the ${kind.title} picker. Zerage did not select or read a file."
    }
}
