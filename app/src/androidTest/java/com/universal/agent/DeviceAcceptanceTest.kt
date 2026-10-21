package com.universal.agent

import android.content.Intent
import android.graphics.Bitmap
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.universal.agent.control.AgentAccessibilityService
import com.universal.agent.core.AgentController
import com.universal.agent.core.AgentState
import com.universal.agent.mcp.LocalMcpServer
import com.universal.agent.storage.SecureSettings
import com.universal.agent.tools.AndroidToolExecutor
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL

@RunWith(AndroidJUnit4::class)
class DeviceAcceptanceTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context=instrumentation.targetContext
    private val device by lazy {
        androidx.test.uiautomator.Configurator.getInstance().uiAutomationFlags=android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        UiDevice.getInstance(instrumentation)
    }
    @Before fun prepare() {
        // Fresh installs may remain stopped until their first foreground activity is launched.
        device.wakeUp()
        SecureSettings(context).setupDone=true
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.wait(Until.hasObject(By.pkg("com.universal.agent")),5000)
        device.executeShellCommand("settings put secure enabled_accessibility_services com.universal.agent/.control.AgentAccessibilityService")
        device.executeShellCommand("settings put secure accessibility_enabled 1")
        val deadline=System.currentTimeMillis()+10000
        while(AgentAccessibilityService.instance==null && System.currentTimeMillis()<deadline) Thread.sleep(100)
        assertNotNull("Accessibility service must be connected", AgentAccessibilityService.instance)
        instrumentation.runOnMainSync { AgentController.stop(); LocalMcpServer.active?.stop() }
        device.pressHome()
        device.wait(Until.gone(By.pkg("com.universal.agent").depth(0)),5000)
    }
    private fun service()=AgentAccessibilityService.instance!!
    private fun settingsScreen() {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)),8000))
        device.waitForIdle()
    }
    @Test fun appOpensAndApiEntryExists() {
        SecureSettings(context).setupDone=true
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.text("Android AI Agent")),8000))
        device.findObject(By.text("Ayarlar")).click()
        assertTrue(device.wait(Until.hasObject(By.text("Groq / Chat Completions API")),5000))
        assertTrue(device.hasObject(By.text("Groq API anahtarı")))
    }
    @Test fun keystoreRoundtripAndNoPlaintextAtRest() {
        val settings=SecureSettings(context);settings.saveKey("test-only-secret-value")
        assertEquals("test-only-secret-value",settings.readKey())
        assertFalse(context.getSharedPreferences("settings",0).getString("secret_groq","")!!.contains("test-only-secret-value"))
        settings.saveKey("");assertEquals("",settings.readKey())
    }
    @Test fun taskJournalRoundtripIsEncrypted() {
        val settings=SecureSettings(context)
        try {
            val record="{\"status\":\"private-task-journal-test\"}"
            settings.saveTaskRecord(record)
            assertEquals(record,settings.readTaskRecord())
            assertFalse(context.getSharedPreferences("settings",0).getString("task_record","")!!.contains("private-task-journal-test"))
        }finally{AgentState.persist()}
    }
    @Test fun startWithoutServiceExplainsAndOpensSystemSettings() {
        // Isolated emulator only: simulate the disconnected state reported on the phone.
        device.executeShellCommand("settings delete secure enabled_accessibility_services")
        device.executeShellCommand("settings put secure accessibility_enabled 0")
        val deadline=System.currentTimeMillis()+5000
        while(AgentAccessibilityService.instance!=null && System.currentTimeMillis()<deadline) Thread.sleep(100)
        assertNull(AgentAccessibilityService.instance)
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val button=device.wait(Until.findObject(By.text("Görevi başlat")),8000)
        assertNotNull(button);button.click()
        assertTrue(device.wait(Until.hasObject(By.text("Android kontrolü gerekli")),5000))
        device.findObject(By.text("Hizmet ayarlarını aç")).click()
        assertTrue(device.wait(Until.hasObject(By.pkg("com.android.settings").depth(0)),8000))
    }
    @Test fun readsRealUiHierarchyAndOpensSettingsThroughTool()=runBlocking {
        val executor=AndroidToolExecutor(service())
        val opened=executor.execute("open_settings",JSONObject().put("section","general"))
        assertTrue(opened.getBoolean("ok"));delay(1400)
        val screen=executor.execute("get_ui_hierarchy",JSONObject()).getJSONObject("screen")
        assertEquals("com.android.settings",screen.getString("package"));assertTrue(screen.getJSONArray("nodes").length()>5)
    }
    @Test fun capturesRealScreenWithAccessibilityApi()=runBlocking {
        settingsScreen()
        val bitmap=withContext(Dispatchers.Main){service().screenshot()}
        assertTrue(bitmap.width>100);assertTrue(bitmap.height>100);assertEquals(Bitmap.Config.ARGB_8888,bitmap.config);bitmap.recycle()
    }
    @Test fun navigationTapAndSwipeDoNotAskForApproval()=runBlocking {
        settingsScreen()
        val executor=AndroidToolExecutor(service())
        val screen=withContext(Dispatchers.Main){service().snapshot()}
        val nodes=screen.getJSONArray("nodes")
        val target=(0 until nodes.length()).map{nodes.getJSONObject(it)}.first{it.getBoolean("clickable") && it.getJSONArray("bounds").getInt(1)>200}
        val tapped=withTimeout(3000){executor.execute("tap",JSONObject().put("id",target.getString("id")))}
        assertTrue(tapped.toString(),tapped.getBoolean("ok"))
        delay(600)
        val width=screen.getInt("width");val height=screen.getInt("height")
        val swiped=withTimeout(3000){executor.execute("swipe",JSONObject().put("x",width/2).put("y",height*3/4).put("endX",width/2).put("endY",height/3))}
        assertTrue(swiped.toString(),swiped.getBoolean("ok"))
        assertFalse(device.hasObject(By.text("Bu işlemi onayla")))
    }
    @Test fun unsupportedLocalTaskDoesNotOpenSettings()=runBlocking {
        val before=withContext(Dispatchers.Main){service().snapshot().getString("package")}
        withContext(Dispatchers.Main){AgentController.start(context,"ekran arka plan fotoğrafını değiştir",false)}
        delay(300)
        assertFalse(AgentState.running.value)
        assertEquals(before,withContext(Dispatchers.Main){service().snapshot().getString("package")})
        assertTrue(AgentState.status.value.contains("Groq ajanını seç"))
    }
    @Test fun invalidActionIsNotSuccess()=runBlocking {
        settingsScreen()
        val result=AndroidToolExecutor(service()).execute("launch_app",JSONObject().put("package","does.not.exist"))
        assertFalse(result.getBoolean("ok"));assertTrue(result.has("error"))
    }
    @Test fun stopOverlayIsExcludedAndAgentForegroundIsDetected()=runBlocking {
        settingsScreen()
        withContext(Dispatchers.Main){service().showStop()}
        try {
            delay(300)
            assertEquals("com.android.settings",withContext(Dispatchers.Main){service().snapshot().getString("package")})
            assertFalse(withContext(Dispatchers.Main){service().agentInForeground()})
            context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            assertTrue(device.wait(Until.hasObject(By.text("Android AI Agent")),5000))
            delay(300)
            assertTrue(withContext(Dispatchers.Main){service().agentInForeground()})
            try {withContext(Dispatchers.Main){service().snapshot()};fail("Agent contents must not be read")} catch(e:IllegalStateException){assertTrue(e.message.orEmpty().contains("Ajan ekranı"))}
        }finally{withContext(Dispatchers.Main){service().hideStop()}}
    }
    @Test fun rejectingApprovalCancelsWithoutClicking()=runBlocking {
        settingsScreen()
        val before=withContext(Dispatchers.Main){service().snapshot().toString()}
        val reject=async(Dispatchers.IO){val button=device.wait(Until.findObject(By.text("Reddet ve durdur")),8000);if(button!=null)button.click();button!=null}
        var cancelled=false
        try{AndroidToolExecutor(service()).execute("create_document",JSONObject().put("name","must-not-be-written.txt").put("text","test"))}catch(e:CancellationException){cancelled=true}
        assertTrue(reject.await());assertTrue(cancelled);delay(300)
        assertEquals(before,withContext(Dispatchers.Main){service().snapshot().toString()})
    }
    @Test fun safDocumentWriteReadbackAndList()=runBlocking {
        device.executeShellCommand("mkdir -p /sdcard/Documents")
        val prefs=SecureSettings(context);prefs.setupDone=true
        context.startActivity(Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.text("Android AI Agent")),8000))
        device.findObject(By.text("Ayarlar")).click()
        androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().scrollable(true))
            .scrollIntoView(androidx.test.uiautomator.UiSelector().text("Dosya klasörü seç (SAF)"))
        device.findObject(By.text("Dosya klasörü seç (SAF)")).click()
        val useFolder=device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("USE THIS FOLDER|Use this folder|Bu klasörü kullan",java.util.regex.Pattern.CASE_INSENSITIVE))),8000)
        assertNotNull("System folder picker must appear",useFolder);useFolder.click()
        val allow=device.wait(Until.findObject(By.text(java.util.regex.Pattern.compile("ALLOW|Allow|İzin ver",java.util.regex.Pattern.CASE_INSENSITIVE))),5000)
        assertNotNull("System folder permission dialog",allow);allow.click()
        delay(500);assertTrue(prefs.treeUri.isNotBlank())
        settingsScreen()
        val filename="agent-acceptance-${System.currentTimeMillis()}.txt"
        val approve=async(Dispatchers.IO){ val button=device.wait(Until.findObject(By.text("Bu işlemi onayla")),8000);if(button!=null)button.click();button!=null }
        val result=AndroidToolExecutor(service()).execute("create_document",JSONObject().put("name",filename).put("text","Türkçe belge doğrulaması: ğüşiöç"))
        assertTrue(result.toString(),result.getBoolean("ok"));assertTrue(approve.await());assertTrue(result.getBoolean("verified"))
        val listed=AndroidToolExecutor(service()).execute("list_files",JSONObject().put("query",filename))
        assertEquals(1,listed.getJSONArray("files").length())
        // Disposable acceptance file; cleanup uses the granted SAF URI, never unrestricted storage.
        androidx.documentfile.provider.DocumentFile.fromTreeUri(context,android.net.Uri.parse(prefs.treeUri))?.findFile(filename)?.delete()
        Unit
    }
    @Test fun localAgentVerifiesAndCanStop()=runBlocking {
        withContext(Dispatchers.Main){AgentController.start(context,"Telefonun ayarlarını aç",false)}
        delay(4000)
        assertFalse(AgentState.running.value);assertTrue(AgentState.history.value.any{it.contains("Doğrulandı:")})
        withContext(Dispatchers.Main){AgentController.start(context,"Bluetooth ayarlarını aç",false);AgentController.stop()}
        delay(300);assertFalse(AgentState.running.value)
    }
    @Test fun stoppedOldTaskDoesNotOverwriteNewTask()=runBlocking {
        withContext(Dispatchers.Main) {
            AgentController.start(context,"Bluetooth ayarlarını aç",false)
            AgentController.stop()
            AgentController.start(context,"Telefonun ayarlarını aç",false)
        }
        delay(150)
        assertFalse(AgentState.status.value.contains("kullanıcı tarafından durduruldu"))
        delay(2400)
        assertFalse(AgentState.running.value)
        assertTrue(AgentState.status.value.startsWith("Doğrulandı:"))
    }
    @Test fun mcpHttpAuthOriginAndRealDeviceTool()=runBlocking {
        val server=LocalMcpServer();server.start()
        fun request(token:String,body:String,origin:String?=null):Pair<Int,String> {
            val conn=URL("http://127.0.0.1:8766/mcp").openConnection() as HttpURLConnection
            conn.requestMethod="POST";conn.setRequestProperty("Authorization","Bearer $token");conn.setRequestProperty("Content-Type","application/json")
            if(origin!=null)conn.setRequestProperty("Origin",origin)
            conn.doOutput=true;conn.outputStream.use{it.write(body.toByteArray())}
            val code=conn.responseCode;val text=(if(code<400)conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty();conn.disconnect();return code to text
        }
        try {
            val init="""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}"""
            assertEquals(401,request("bad",init).first)
            assertEquals(403,request(server.token,init,"https://evil.example").first)
            val initialized=request(server.token,init);assertEquals(200,initialized.first);assertEquals("2025-11-25",JSONObject(initialized.second).getJSONObject("result").getString("protocolVersion"))
            val listed=request(server.token,"""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
            assertTrue(JSONObject(listed.second).getJSONObject("result").getJSONArray("tools").length()>=19)
            val called=withContext(Dispatchers.IO){request(server.token,"""{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"get_device_info","arguments":{}}}""")}
            val result=JSONObject(JSONObject(called.second).getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text"))
            assertTrue(result.getBoolean("ok"));assertEquals(36,result.getInt("api"))
            val bad=request(server.token,"""{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"shell","arguments":{}}}""")
            assertTrue(JSONObject(bad.second).getJSONObject("result").getBoolean("isError"))
        } finally {server.stop()}
    }
}
