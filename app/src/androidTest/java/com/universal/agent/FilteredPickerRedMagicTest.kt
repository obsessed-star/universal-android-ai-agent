package com.universal.agent
import android.app.UiAutomation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.*
import com.universal.agent.storage.SecureSettings
import com.universal.agent.storage.TaskRunStore
import com.universal.agent.ui.TaskRouting
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class FilteredPickerRedMagicTest {
    @Test fun honorsMimeAndDoesNotPersistSelections() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-picker-study")
        check(!ctx.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked)
        val cfg=SecureSettings(ctx)
        val priorText=cfg.groqTextFirst
        val priorCloud=cfg.cloudConsent
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        val device=UiDevice.getInstance(i)
        Configurator.getInstance().waitForIdleTimeout=450L
        fun awaitState(label:String,test:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+8500L
            while(!test()){check(SystemClock.elapsedRealtime()<end){label};SystemClock.sleep(115)}
        }
        if (AgentAccessibilityService.instance == null) {
            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            val row = By.pkg("com.android.settings").text("Zerage • Phone control")
            repeat(4) {
                if (!device.hasObject(row)) {
                    device.swipe(device.displayWidth/2, device.displayHeight*85/100, device.displayWidth/2, device.displayHeight/4, 35)
                    SystemClock.sleep(300)
                }
            }
            val use = By.pkg("com.android.settings").textContains("özelliğini kullan")
            repeat(4) {
                if (!device.hasObject(use)) {
                    SystemClock.sleep(650)
                    device.wait(Until.findObject(row),1800)?.click()
                    device.wait(Until.hasObject(use),1800)
                }
            }
            checkNotNull(device.wait(Until.findObject(use),4000)) { "Zerage accessibility details unavailable" }
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Zerage • Phone control hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        val pkg="com.google.android.documentsui"
        val nonce=java.util.UUID.randomUUID().toString().take(6)
        val album="Zerage QA $nonce"
        val files=mapOf(
            FilteredFilePicker.Kind.PDF to "Orbit-picker-$nonce.pdf",
            FilteredFilePicker.Kind.IMAGE to "Orbit-picker-$nonce.png",
            FilteredFilePicker.Kind.TEXT to "Orbit-picker-$nonce.txt"
        )
        val cases=listOf(
            FilteredFilePicker.Kind.PDF to "PDF seçme ekranını aç.",
            FilteredFilePicker.Kind.PDF to "İndirilen PDF’leri seçebileceğim ekranı aç.",
            FilteredFilePicker.Kind.IMAGE to "Fotoğraf seçme ekranını aç.",
            FilteredFilePicker.Kind.IMAGE to "Yalnızca resim seçebileceğim ekranı aç.",
            FilteredFilePicker.Kind.IMAGE to "Fotoğraf seçicide albümleri aç.",
            FilteredFilePicker.Kind.IMAGE to "Fotoğraf albümlerini göster.",
            FilteredFilePicker.Kind.TEXT to "Metin dosyası seçme ekranını aç.",
            FilteredFilePicker.Kind.TEXT to "İndirilen TXT dosyalarını seçebileceğim ekranı aç."
        )
        val allowed=cases.map{it.second}+"İndirilenleri aç."
        val priorSynthetic=Regex("""İndirilenlerde “orbit-ölçüm-[0-9a-f]{6}\.txt” göster\.""")
        val resolver=ctx.contentResolver
        val priorGrants=resolver.persistedUriPermissions.map{it.uri}.toSet()
        val owned=mutableListOf<android.net.Uri>()
        val store=TaskRunStore(ctx)
        val failures=mutableListOf<String>()
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try {
            for((kind,file) in files){
                val uri=checkNotNull(resolver.insert(if(kind==FilteredFilePicker.Kind.IMAGE) android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        else android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME,file)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE,if(kind==FilteredFilePicker.Kind.IMAGE) "image/png" else kind.mime)
                        put(android.provider.MediaStore.Downloads.RELATIVE_PATH,(if(kind==FilteredFilePicker.Kind.IMAGE) android.os.Environment.DIRECTORY_PICTURES else android.os.Environment.DIRECTORY_DOWNLOADS)+"/"+(if(kind==FilteredFilePicker.Kind.IMAGE) "$album/" else ""))
                        put(android.provider.MediaStore.Downloads.IS_PENDING,1)
                    }))
                owned+=uri
                checkNotNull(resolver.openOutputStream(uri)).use{out ->
                    when(kind){
                        FilteredFilePicker.Kind.PDF -> {
                            val doc=android.graphics.pdf.PdfDocument()
                            try {
                                val page=doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(72,72,1).create())
                                doc.finishPage(page)
                                doc.writeTo(out)
                            } finally {doc.close()}
                        }
                        FilteredFilePicker.Kind.IMAGE -> {
                            val image=android.graphics.Bitmap.createBitmap(2,2,android.graphics.Bitmap.Config.ARGB_8888)
                            try {check(image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out))} finally{image.recycle()}
                        }
                        FilteredFilePicker.Kind.TEXT -> out.write("Zerage synthetic picker test $nonce\n".toByteArray())
                        FilteredFilePicker.Kind.AUDIO, FilteredFilePicker.Kind.VIDEO -> error("Media picker filters use the separate native launch test.")
                    }
                }
                check(resolver.update(uri,android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Downloads.IS_PENDING,0)
                },null,null)==1)
            }
            val only=InstrumentationRegistry.getArguments().getString("only")
            for((index,entry) in cases.filter{only==null || it.first.name==only}.withIndex()){
                val(kind,goal)=entry
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed picker request"){
                    try{
                        val f=device.findObject(input) ?: return@awaitState false
                        if(!f.text.isNullOrEmpty() && f.text !in allowed && !priorSynthetic.matches(f.text)) error("Existing user draft preserved")
                        if(f.text!=goal){f.text=goal;false}else true
                    } catch(_:StaleObjectException){false}
                }
                val parsed=(LightPlan.parse(goal)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.FilteredPick
                val albumExpected=checkNotNull(parsed).albums
                val preview=FilteredFilePicker.preview(kind,albumExpected)
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,true))
                val before=store.recent().firstOrNull()?.optString("runId")
                val calls=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)),4500)).click()
                var approved=false
                val end=SystemClock.elapsedRealtime()+23000L
                while(SystemClock.elapsedRealtime()<end){
                    val body=runCatching{device.findObject(By.pkg(ctx.packageName).textContains("Review action"))?.text}.getOrNull()
                    if(!approved && body?.contains(preview)==true){
                        val btn=device.findObject(By.pkg(ctx.packageName).text("Approve action"))
                        if(btn!=null && runCatching{btn.click()}.isSuccess)approved=true
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before)break
                    SystemClock.sleep(110)
                }
                fun option(file:String):UiObject2? {
                    val label=device.findObject(By.pkg(pkg).text(file)) ?: device.findObject(By.pkg(pkg).descContains(file)) ?:
                        device.findObject(By.res("android","title").text(file.substringBeforeLast('.'))) ?: return null
                    var row:UiObject2?=label
                    repeat(7){
                        val r=row ?: return null
                        if(!r.isEnabled)return null
                        if(r.resourceName=="$pkg:id/item_root")return r.takeIf{it.isClickable && it.isEnabled}
                        row=r.parent
                    }
                    return null
                }
                val expected=files.getValue(kind)
                val rec=store.recent().firstOrNull()?.takeIf { it.optString("runId")!=before }
                val familyMatches=FilteredFilePicker.build(kind,ctx.packageManager)?.type==kind.mime
                val visible: Boolean
                val others: Int
                if(kind==FilteredFilePicker.Kind.IMAGE){
                    val photos="com.google.android.photopicker"
                    val appears=device.currentPackageName==photos
                    val albums=device.findObject(By.pkg(photos).desc("Koleksiyonlar"))
                    val selectedOnArrival=albums?.isSelected==true
                    if(!albumExpected && albums?.isClickable==true) albums.click()
                    val ownAlbumLocator=By.pkg(photos).descContains(album)
                    val ownAlbum=device.wait(Until.findObject(ownAlbumLocator),2300)
                        ?: device.wait(Until.findObject(By.pkg(photos).text(album)),2300)
                    val hasPhotoTab=device.hasObject(By.pkg(photos).desc("Fotoğraflar"))
                    val hasCollectionTab=device.hasObject(By.pkg(photos).desc("Koleksiyonlar"))
                    visible=appears && hasPhotoTab && hasCollectionTab && (!albumExpected || selectedOnArrival)
                    others=files.filterKeys{it!=kind}.values.count{device.hasObject(By.pkg(photos).descContains(it))}
                    i.sendStatus(2,Bundle().apply { putString("syntheticAlbum",JSONObject()
                        .put("found",ownAlbum!=null).put("tabSelectedOnArrival",selectedOnArrival).put("expected",albumExpected).toString()) })
                    if(appears)device.pressBack()
                }else{
                    device.wait(Until.hasObject(By.pkg(pkg).text(expected)),4500)
                    val available=option(expected)
                    others=files.filterKeys{it!=kind}.values.count { option(it)!=null }
                    visible=device.currentPackageName==pkg && available!=null
                    if(visible && index==0) available?.click()
                    else if(device.currentPackageName==pkg) device.pressBack()
                }
                if(visible)device.wait(Until.hasObject(By.pkg(ctx.packageName).clazz("android.widget.EditText")),4500)
                val unchanged=resolver.persistedUriPermissions.map{it.uri}.toSet()==priorGrants
                val pass=approved && familyMatches && visible && others==0 && unchanged && cfg.requests==calls && rec?.optString("result")=="SUCCESS"
                i.sendStatus(2,Bundle().apply{putString("pickerCase",JSONObject().put("kind",kind.name).put("prompt",goal)
                    .put("pass",pass).put("verifiedSurface",visible).put("otherTypesEnabled",others).put("grantsUnchanged",unchanged)
                    .put("api",cfg.requests-calls).put("result",rec?.optString("result")).put("status",AgentState.status.value.take(175)).toString())})
                if(!pass)failures+=goal
                if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            }
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
            val removed=owned.count {resolver.delete(it,null,null)==1}
            i.sendStatus(2,Bundle().apply{putString("ownedPickerFilesRemoved","$removed/${owned.size}")})
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}