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
class DownloadsRedMagicTest {
    @Test fun verifiedFilesNavigationAndSyntheticSearch() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val args=InstrumentationRegistry.getArguments()
        assumeTrue(android.os.Build.MODEL=="NX799J" && args.getString("study")=="owned-downloads-study")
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
            val row = By.pkg("com.android.settings").text("Orbit • Telefon kontrolü")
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
            checkNotNull(device.wait(Until.findObject(use),4000)) { "Orbit accessibility details unavailable" }
            val enabled = device.findObject(By.pkg("com.android.settings").clazz("android.widget.Switch").checked(true))
            if (enabled != null) {
                enabled.click()
                checkNotNull(device.wait(Until.findObject(By.text("KAPAT")),5000)).click()
            }
            checkNotNull(device.wait(Until.findObject(use),5000)).click()
            checkNotNull(device.wait(Until.findObject(By.textContains("Orbit • Telefon kontrolü hizmetinin")),5000))
            checkNotNull(device.wait(Until.findObject(By.text("İzin ver")),5000)).click()
        }
        awaitState("Binding") { AgentAccessibilityService.instance != null }
        val pkg="com.google.android.documentsui"
        val nonce=java.util.UUID.randomUUID().toString().take(6)
        val files=listOf("Orbit Test Notu $nonce.txt","orbit-kontrol-$nonce.csv","orbit-ölçüm-$nonce.txt")
        val cases=listOf(
            "DOWNLOADS" to "İndirilenleri aç.",
            "DOWNLOADS" to "Telefonuma indirdiğim dosyaların olduğu klasörü göster.",
            "DOWNLOADS" to "Indirilenler klasorunu ac.",
            "RECENT" to "Son kullanılan dosyaları göster.",
            "RECENT" to "Yakında açtığım dosyaların olduğu bölümü göster.",
            "RECENT" to "Dosyalarda son kullanılanları aç.",
            files[0] to "İndirilenlerde ${files[0]} dosyasını bul.",
            files[1] to "${files[1]} dosyasını İndirilenlerde ara.",
            files[2] to "İndirilenlerde “${files[2]}” göster."
        )
        val allowed=cases.map{it.second}+"Dünya saatinde Tokyo'yu ara."
        val priorSynthetic=Regex("""İndirilenlerde “orbit-ölçüm-[0-9a-f]{6}\.txt” göster\.""")
        val store=TaskRunStore(ctx)
        val resolver=ctx.contentResolver
        val owned=mutableListOf<android.net.Uri>()
        val failures=mutableListOf<String>()
        cfg.groqTextFirst=false
        cfg.cloudConsent=false
        try {
            for((index,file) in files.withIndex()){
                val uri=checkNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    android.content.ContentValues().apply {
                        put(android.provider.MediaStore.Downloads.DISPLAY_NAME,file)
                        put(android.provider.MediaStore.Downloads.MIME_TYPE,if(index==1) "text/csv" else "text/plain")
                        put(android.provider.MediaStore.Downloads.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS+"/")
                        put(android.provider.MediaStore.Downloads.IS_PENDING,1)
                    }))
                owned+=uri
                checkNotNull(resolver.openOutputStream(uri)).use{
                    it.write("Orbit synthetic test $nonce\n".toByteArray())
                }
                check(resolver.update(uri,android.content.ContentValues().apply{
                    put(android.provider.MediaStore.Downloads.IS_PENDING,0)
                },null,null)==1)
            }
            val selectedCases=if(InstrumentationRegistry.getArguments().getString("only")=="recent") cases.filter{it.first=="RECENT"}.take(1) else cases
            for ((target,goal) in selectedCases) {
                ctx.startActivity(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                val input=By.pkg(ctx.packageName).clazz("android.widget.EditText").enabled(true)
                awaitState("Typed files request"){
                    try {
                        val f=device.findObject(input) ?: return@awaitState false
                        if(!f.text.isNullOrEmpty() && f.text !in allowed && !priorSynthetic.matches(f.text)) error("Existing user draft preserved")
                        if(f.text!=goal){f.text=goal;false}else true
                    } catch (_:StaleObjectException){false}
                }
                assertEquals(TaskRouting.Route.DEVICE,TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,true))
                val parsed=(LightPlan.parse(goal)?.singleOrNull() as? LightStep.Utility)?.task as? EverydayTask.Downloads
                val preview=DownloadsTask.preview(checkNotNull(parsed))
                val before=store.recent().firstOrNull()?.optString("runId")
                val requests=cfg.requests
                checkNotNull(device.wait(Until.findObject(By.desc("Görevi başlat").enabled(true)),4500)).click()
                var approved=false
                val end=SystemClock.elapsedRealtime()+25000L
                while(SystemClock.elapsedRealtime()<end){
                    val body=runCatching { device.findObject(By.pkg(ctx.packageName).textContains("İşlem onayı"))?.text }.getOrNull()
                    if(!approved && body?.contains(preview)==true){
                        val btn=device.findObject(By.pkg(ctx.packageName).text("Bu işlemi onayla"))
                        if(btn!=null && runCatching{btn.click()}.isSuccess) approved=true
                    }
                    if(!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before)break
                    SystemClock.sleep(100)
                }
                val rec=store.recent().firstOrNull()?.takeIf { it.optString("runId")!=before }
                val proof=device.currentPackageName==pkg && when(target){
                    "DOWNLOADS" -> device.hasObject(By.pkg(pkg).text("İndirilenler")) &&
                        device.hasObject(By.res(pkg,"container_directory"))
                    "RECENT" -> device.hasObject(By.pkg(pkg).text("Son")) &&
                        device.hasObject(By.res(pkg,"container_directory")) && !device.hasObject(By.res(pkg,"roots_list"))
                    else -> (device.hasObject(By.res("android","title").text(target)) ||
                        device.hasObject(By.res(pkg,"title").text(target))) &&
                        device.hasObject(By.res(pkg,"search_src_text").text(target))
                }
                val pass=approved && proof && cfg.requests==requests && rec?.optString("result")=="SUCCESS"
                i.sendStatus(2,Bundle().apply{ putString("fileCase",JSONObject().put("target",target).put("prompt",goal)
                    .put("pass",pass).put("verifiedScreen",proof).put("api",cfg.requests-requests)
                    .put("result",rec?.optString("result")).put("status",AgentState.status.value.take(180)).toString()) })
                if(!pass && target=="RECENT"){
                    val svc=checkNotNull(AgentAccessibilityService.instance)
                    val snap=runCatching{svc.snapshot()}.getOrNull()
                    val nodes=snap?.optJSONArray("nodes")
                    val clues=(0 until (nodes?.length() ?: 0)).mapNotNull { j -> nodes?.optJSONObject(j) }.filter {
                        it.optString("text") in setOf("Son","Recent","Son kullanılanlar","İndirilenler") ||
                            it.optString("description") in setOf("Kök dizinleri göster","Ara") ||
                            it.optString("viewId").substringAfterLast('/') in setOf("toolbar","roots_list","breadcrumb_text","container_directory")
                    }.map { listOf(it.optString("id"),it.optString("viewId"),it.optString("text").takeIf { v -> v in setOf("Son","Recent","Son kullanılanlar","İndirilenler") },it.optString("description").takeIf { v -> v in setOf("Kök dizinleri göster","Ara") }) }
                    i.sendStatus(2,Bundle().apply{putString("recentUiClues",JSONObject().put("pkg",snap?.optString("package")).put("rows",org.json.JSONArray(clues.map{org.json.JSONArray(it)})).toString())})
                }
                if(!pass) failures+=goal
                if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            }
        } finally {
            if(AgentState.running.value) i.runOnMainSync { AgentController.stop() }
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText
            val removed=owned.count{resolver.delete(it,null,null)==1}
            i.sendStatus(2,Bundle().apply{putString("ownedFilesRemoved","$removed/${owned.size}")})
        }
        assertTrue("Failed: $failures",failures.isEmpty())
    }
}