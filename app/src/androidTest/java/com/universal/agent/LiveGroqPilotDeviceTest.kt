package com.universal.agent

import android.app.UiAutomation
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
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
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in live device test. Only these fixed, read-only synthetic prompts may be shared. */
@RunWith(AndroidJUnit4::class)
class LiveGroqPilotDeviceTest {
    private val prompts = mapOf(
        "compact" to listOf(
            "Before I step out, could you tell me what percentage of battery remains?",
            "I need the model name of this handset to find a case.",
            "For compatibility, tell me which release of Android this phone is actually running.",
            "I moved recently and want to know what time zone this phone is using right now.",
            "I want to look at the Bluetooth preferences, but leave every switch alone."
        ),
        "large" to listOf(
            "Would you check how much of the battery is left as a percentage?",
            "When a repair shop asks which model this is, what model name should I give?",
            "Could you look up the current Android operating system version on the device?",
            "Could you tell me the time zone the phone clock is currently set to?",
            "Bring up the Bluetooth configuration page without turning anything off or on."
        ),
        "mid" to listOf(
            "Can you tell me the remaining charge on the battery as a percentage?",
            "Which specific handset model am I holding? Just read its name.",
            "I want the Android version currently installed, rather than an available update.",
            "What is the current time zone configured for the clock on this device?",
            "I cannot find the Bluetooth controls. Take me to their settings without changing them."
        ),
        "redmagic" to listOf(
            "Dışarı çıkmadan önce pilde yüzde kaç kaldığını söyleyebilir misin?",
            "Bu cihaza kılıf alacağım da tam model adını öğrenmem lazım, bana modelini göster.",
            "Yeni özellik uyumlu mu bakacağım, telefonda kurulu Android sürümünü söyler misin?",
            "Telefonun saati hangi saat dilimine göre çalışıyor, dilimin adını yazar mısın?",
            "Bluetooth ayarlarını bulamadım, hiçbir ayarı değiştirmeden o sayfaya götürür müsün?"
        )
    )
    private val expected = listOf(
        LightStep.Phone(PhoneTask.Action.BATTERY_LEVEL),
        LightStep.Phone(PhoneTask.Action.DEVICE_MODEL),
        LightStep.Phone(PhoneTask.Action.ANDROID_RELEASE),
        LightStep.Phone(PhoneTask.Action.CLOCK_ZONE),
        LightStep.Settings("bluetooth")
    )

    @Test fun allTwentyPromptsReachGroq() {
        assertEquals(20, prompts.values.flatten().toSet().size)
        for (goal in prompts.values.flatten()) {
            assertEquals(goal, TaskRouting.Route.GROQ_FIRST, TaskRouting.choose(goal, true, true, true, true))
        }
    }

    private fun connectRedMagic(context: android.content.Context, device: UiDevice) {
        if (AgentAccessibilityService.instance != null) return
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        val orbit = By.pkg("com.android.settings").textStartsWith("Zerage")
        repeat(4) {
            if (!device.hasObject(orbit)) {
                device.swipe(device.displayWidth / 2, device.displayHeight * 85 / 100,
                    device.displayWidth / 2, device.displayHeight / 4, 35)
                SystemClock.sleep(300)
            }
        }
        checkNotNull(device.wait(Until.findObject(orbit), 4500)).click()
        check(device.wait(Until.hasObject(By.pkg("com.android.settings").textStartsWith("Use Zerage")), 5500))
        val switch = By.pkg("com.android.settings").clazz("android.widget.Switch")
        val control = checkNotNull(device.wait(Until.findObject(switch), 4000))
        if (control.isChecked) {
            control.click()
            check(device.wait(Until.hasObject(By.textStartsWith("Turn off Zerage")), 5000))
            checkNotNull(device.findObject(By.text("TURN OFF"))).click()
            check(device.wait(Until.hasObject(switch.checked(false)), 5000))
        }
        checkNotNull(device.wait(Until.findObject(By.pkg("com.android.settings").textStartsWith("Use Zerage")), 4500)).click()
        check(device.wait(Until.hasObject(By.textStartsWith("Allow Zerage")), 5000))
        checkNotNull(device.wait(Until.findObject(By.text("Allow")), 4500)).click()
    }

    @Test fun fiveConsecutiveDistinctRequests() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val profile = InstrumentationRegistry.getArguments().getString("orbitPilot")
        val goals = prompts[profile]
        assumeTrue("Explicit pilot profile required", goals != null)
        assertEquals(profile == "redmagic", Build.MODEL == "NX799J")
        val settings = SecureSettings(context)
        assertTrue("This device needs a configured Groq key and text opt-in", settings.groqTextReady)
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout = 450L
        val device = UiDevice.getInstance(instrument)
        val selector = By.pkg(context.packageName).clazz("android.widget.EditText")
        val store = TaskRunStore(context)
        fun await(label: String, timeout: Long = 9000L, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + timeout
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) { label + ": " + AgentState.status.value.take(180) }
                SystemClock.sleep(100)
            }
        }
        fun openOrbit() {
            if (AgentAccessibilityService.instance?.agentInForeground() == true && device.hasObject(selector)) return
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            await("Zerage in foreground") { AgentAccessibilityService.instance?.agentInForeground() == true }
        }
        fun approve() {
            checkNotNull(device.wait(Until.findObject(By.pkg(context.packageName).text("Approve action")), 4500)).click()
        }
        check(!AgentState.running.value) { "An unrelated Zerage run is active." }
        if (profile == "redmagic") connectRedMagic(context, device)
        else AospAccessibilityTestSetup.connect(context, device)
        await("Zerage accessibility must be enabled", 18000L) { AgentAccessibilityService.instance?.unlocked() == true }
        openOrbit()
        val firstField = checkNotNull(device.wait(Until.findObject(selector), 4500))
        check(firstField.text.orEmpty() in goals.orEmpty() + listOf("", "Type a request", "Ask Zerage",
            "List the operation buttons visible in Calculator")) { "Existing non-test draft was left alone." }
        val battery = context.getSystemService(BatteryManager::class.java)
        var consecutive = 0
        for ((index, goal) in checkNotNull(goals).withIndex()) {
            val step = expected[index]
            try {
                assertEquals("Pilot prompt must reach Groq", TaskRouting.Route.GROQ_FIRST,
                    TaskRouting.choose(goal, settings.plannerReady, settings.agentReady,
                        settings.directGroqPlanner, settings.groqTextReady))
                openOrbit()
                val before = store.recent().firstOrNull()?.optString("runId")
                val calls = settings.requests
                val beforeBattery = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                val field = checkNotNull(device.wait(Until.findObject(selector), 4500))
                field.click()
                device.waitForIdle(700)
                checkNotNull(device.wait(Until.findObject(selector), 4500)).text = goal
                await("Fresh typed prompt") { device.findObject(selector)?.text == goal }
                checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)), 4500)).click()
                await("Text consent") { AgentState.status.value.contains("send your command directly to the Groq API") }
                assertNotNull(device.findObject(By.pkg(context.packageName).textContains(goal)))
                assertEquals("No request before consent", calls, settings.requests)
                approve()
                await("Expected Groq plan", 30000L) {
                    device.hasObject(By.pkg(context.packageName).textContains("Run these steps?")) ||
                        (!AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != before)
                }
                assertTrue("Plan not received: " + AgentState.status.value, AgentState.running.value)
                assertNotNull("Wrong suggested action", device.findObject(By.pkg(context.packageName).textContains(LightPlan.preview(step))))
                approve()
                await("Verified completion", 25000L) {
                    !AgentState.running.value && store.recent().firstOrNull()?.optString("runId") != before
                }
                val report = store.recent().first()
                assertTrue("Live request required (one format retry allowed)", report.getInt("apiRequests") in 1..2)
                assertEquals(report.getInt("apiRequests"), settings.requests - calls)
                assertEquals("SUCCESS", report.getString("result"))
                assertEquals(1, report.getInt("verifiedSteps"))
                val summary = AgentState.completion.value?.summary.orEmpty().ifBlank { AgentState.status.value }
                val observed = when (index) {
                    0 -> listOf(beforeBattery, battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY))
                        .any { it in 0..100 && summary.contains("Battery at " + it + "%") }
                    1 -> summary.contains("Phone model:") && summary.contains(Build.MODEL, ignoreCase = true)
                    2 -> summary.contains("Android version: " + Build.VERSION.RELEASE)
                    3 -> summary.contains("Phone time zone:") && summary.contains(ZoneId.systemDefault().id)
                    4 -> AgentAccessibilityService.instance?.let { service ->
                        val foreground = service.foregroundPackage()
                        foreground != null && LocalTaskPlanner.verify("bluetooth", foreground, service.snapshot())
                    } == true
                    else -> false
                }
                assertTrue("Android's observed result did not match the request", observed)
                consecutive++
                instrument.sendStatus(2, Bundle().apply {
                    putString("orbitPilotResult", "$profile case=" + (index + 1) + " verified=$consecutive api=1")
                })
            } finally {
                if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
            }
        }
        assertEquals(5, consecutive)
    }


    @Test fun fiveUnregisteredTasksInRealCalculator() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        assumeTrue(InstrumentationRegistry.getArguments().getString("orbitPilot") == "redmagic" && Build.MODEL == "NX799J")
        val settings = SecureSettings(context)
        assertTrue("Groq text must already be configured", settings.groqTextReady)
        assertFalse(AgentState.running.value)
        val priorCloud = settings.cloudConsent
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout = 450L
        val device = UiDevice.getInstance(instrument)
        val calculator = "com.google.android.calculator"
        val input = By.pkg(context.packageName).clazz("android.widget.EditText")
        val start = By.pkg(context.packageName).desc("Start task").enabled(true)
        val scope = By.pkg(context.packageName).text("Continue with Groq")
        val store = TaskRunStore(context)
        val commands = realCalculatorPrompts
        fun within(label: String, timeout: Long, condition: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + timeout
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < end) { label + ": " + AgentState.status.value.take(180) }
                SystemClock.sleep(120)
            }
        }
        fun has(label: String) = device.hasObject(By.pkg(calculator).desc(label))
        fun openOrbit() {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            within("Zerage foreground", 9000L) { AgentAccessibilityService.instance?.agentInForeground() == true }
        }
        try {
            connectRedMagic(context, device)
            within("Accessibility connection", 18000L) { AgentAccessibilityService.instance?.unlocked() == true }
            // This opt-in covers only the known Calculator package and no personal screens.
            settings.cloudConsent = true
            val calcLaunch = checkNotNull(context.packageManager.getLaunchIntentForPackage(calculator))
            context.startActivity(calcLaunch)
            within("Calculator app foreground", 9000L) { device.currentPackageName == calculator }
            if (device.hasObject(By.pkg(calculator).text("Choose theme")) &&
                device.hasObject(By.pkg(calculator).text("Help"))) device.pressBack()
            within("Calculator foreground", 9000L) {
                device.currentPackageName == calculator && (has("Show scientific buttons") || has("Hide scientific buttons"))
            }
            // Prepare the starting view; never count setup as work done by Groq.
            device.findObject(By.pkg(calculator).desc("Hide scientific buttons"))?.click()
            within("Basic keypad baseline", 6000L) { has("Show scientific buttons") && has("No formula") && has("No result") }
            openOrbit()
            val initial = checkNotNull(device.wait(Until.findObject(input), 6000)).text.orEmpty()
            assertTrue("Existing non-test draft was left alone", initial in prompts.values.flatten() + commands +
                listOf("", "Type a request", "Ask Zerage", "List the operation buttons visible in Calculator",
                    "Show the scientific buttons in Calculator without changing any expression."))
            var consecutive = 0
            for ((index, command) in commands.withIndex()) {
                assertEquals(TaskRouting.Route.GROQ_FIRST, TaskRouting.choose(command, settings.plannerReady,
                    settings.agentReady, settings.directGroqPlanner, settings.groqTextReady))
                openOrbit()
                checkNotNull(device.wait(Until.findObject(input), 6000)).click()
                device.waitForIdle(700)
                checkNotNull(device.findObject(input)).text = command
                within("Fresh Calculator command", 8000L) { device.findObject(input)?.text == command }
                val calls = settings.requests
                checkNotNull(device.wait(Until.findObject(start), 5500)).click()
                within("Text consent", 9000L) { AgentState.status.value.contains("send your command directly to the Groq API") }
                checkNotNull(device.wait(Until.findObject(By.pkg(context.packageName).text("Approve action")), 4500)).click()
                within("Explicit Calculator-only scope approval", 35000L) { device.hasObject(scope) }
                assertTrue("First-stage live Groq request required", settings.requests - calls in 1..2)
                assertNotNull("Only real Calculator can be approved",
                    device.findObject(By.pkg(context.packageName).text("App: Calculator")))
                assertNotNull("Scope forbids screenshots",
                    device.findObject(By.pkg(context.packageName).textContains("not screenshots")))
                within("Text planner stage finished", 5500L) {
                    !AgentState.running.value && store.recent().firstOrNull()?.optString("model") == "text-planner"
                }
                val before = store.recent().first().optString("runId")
                device.waitForIdle(700)
                checkNotNull(device.findObject(scope)).click()
                within("Calculator scope was approved", 9000L) {
                    AgentState.running.value || store.recent().firstOrNull()?.optString("runId") != before
                }
                within("Completed independent Calculator run", 80000L) {
                    !AgentState.running.value && store.recent().firstOrNull()?.let {
                        it.optString("runId") != before && it.optString("model") != "text-planner"
                    } == true
                }
                val report = store.recent().first()
                assertTrue("App run must make a separate live request", report.getInt("apiRequests") >= 1)
                assertEquals("Calculator outcome: " + AgentState.status.value, "MODEL_ASSESSED", report.getString("result"))
                val summary = AgentState.completion.value?.summary.orEmpty().ifBlank { AgentState.status.value }
                val observed = when (index) {
                    0 -> has("Hide scientific buttons")
                    1 -> has("Show scientific buttons")
                    2 -> device.hasObject(By.pkg(calculator).text("Choose theme")) &&
                        device.hasObject(By.pkg(calculator).text("Help"))
                    3 -> has("percent") && Regex("(?i)percent|%").containsMatchIn(summary)
                    4 -> has("left or right parenthesis") && Regex("(?i)parenthes|bracket").containsMatchIn(summary)
                    else -> false
                }
                assertTrue("Requested independent Calculator result not observed: " + summary, observed)
                if (index == 2) device.pressBack() // Restore only the options overlay before the next independent task.
                within("Expression stayed untouched", 7000L) { has("No formula") && has("No result") }
                consecutive++
                instrument.sendStatus(2, Bundle().apply {
                    putString("orbitRealApp", "calculator case=" + (index + 1) + " verified=$consecutive requests=" +
                        (settings.requests - calls))
                })
            }
            assertEquals(5, consecutive)
        } finally {
            settings.cloudConsent = priorCloud
            if (AgentState.running.value) instrument.runOnMainSync { AgentController.stop() }
        }
    }


    private val realCalculatorPrompts = listOf(
            "In Calculator, open its scientific keypad.",
            "In Calculator, return to the basic keypad.",
            "Show the Calculator options menu.",
            "List the percentage control visible on the Calculator keypad.",
            "Identify the grouping control on the Calculator keypad."
        )

    @Test fun unknownTasksWithoutGroqDoNotRunUnexpectedActions() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val profile = InstrumentationRegistry.getArguments().getString("orbitPilot")
        assumeTrue(profile in setOf("compact", "large", "mid") && Build.HARDWARE.contains("ranchu"))
        val cfg = SecureSettings(context)
        val cloud = cfg.cloudConsent
        val textOptIn = cfg.groqTextFirst
        val setup = cfg.setupDone
        val device = UiDevice.getInstance(instrument)
        Configurator.getInstance().waitForIdleTimeout = 450L
        val field = By.pkg(context.packageName).clazz("android.widget.EditText")
        val before = cfg.requests
        try {
            cfg.setupDone = true
            cfg.cloudConsent = false
            cfg.groqTextFirst = false
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            for ((index, command) in realCalculatorPrompts.withIndex()) {
                assertEquals(TaskRouting.Route.UNAVAILABLE, TaskRouting.choose(command, false, false))
                val deadline = SystemClock.elapsedRealtime() + 16000L
                while (device.findObject(field)?.text != command && SystemClock.elapsedRealtime() < deadline) {
                    val editable = checkNotNull(device.wait(Until.findObject(field), 3500))
                    try {
                        editable.click()
                        device.waitForIdle(700)
                        device.findObject(field)?.let { it.text = command }
                    } catch (_: StaleObjectException) { /* Compose replaced the node; find the new one. */ }
                    SystemClock.sleep(250)
                }
                assertEquals("Exact fresh command must be visible before starting", command, device.findObject(field)?.text)
                checkNotNull(device.wait(Until.findObject(By.desc("Start task").enabled(true)), 5500)).click()
                assertTrue(device.wait(Until.hasObject(By.pkg(context.packageName).text("This task needs a connection")), 8000))
                assertEquals(before, cfg.requests)
                assertFalse(AgentState.running.value)
                assertEquals(context.packageName, device.currentPackageName)
                checkNotNull(device.wait(Until.findObject(By.pkg(context.packageName).text("Cancel")), 4500)).click()
                instrument.sendStatus(2, Bundle().apply {
                    putString("orbitOfflineBoundary", "$profile case=" + (index + 1) + " noUnexpectedAction=true liveRequests=0")
                })
            }
        } finally {
            cfg.cloudConsent = cloud
            cfg.groqTextFirst = textOptIn
            cfg.setupDone = setup
        }
    }



    private val everydaySettings = listOf(
        "In Settings, under Accessibility open the 'Screen touch' page so I can find long press delay.",
        "In Settings, under Accessibility open the 'Screen touch' page so I can find Time to take action.",
        "In Settings, under Display open the 'Dark mode' page.",
        "In Settings, under Accessibility open the 'Text and display' page so I can find high contrast text.",
        "In Settings, under Display open the 'Eye comfort' page."
    )
    @Test fun everydaySettingsUnknownToTheCatalog() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","compact","large","mid"))
        val live = profile=="redmagic"
        assertEquals(live,Build.MODEL=="NX799J")
        val cfg=SecureSettings(context)
        val previousCloud=cfg.cloudConsent
        val previousText=cfg.groqTextFirst
        val previousSetup=cfg.setupDone
        if(live) assertTrue("Groq text must already be configured",cfg.groqTextReady)
        assertFalse(AgentState.running.value)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val device=UiDevice.getInstance(i)
        val app=context.packageName
        val settingsPkg="com.android.settings"
        val selected=InstrumentationRegistry.getArguments().getString("settingsCase")?.toIntOrNull()
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val store=TaskRunStore(context)
        fun await(label:String,ms:Long=8000,ok:()->Boolean) {
            val limit=SystemClock.elapsedRealtime()+ms
            while(!ok()){
                check(SystemClock.elapsedRealtime()<limit){label+": "+AgentState.status.value.take(180)}
                SystemClock.sleep(125)
            }
        }
        fun openOrbit(){
            context.startActivity(Intent(context,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            await("Zerage field",15000){device.hasObject(input)}
        }
        fun enter(command:String){
            val limit=SystemClock.elapsedRealtime()+15000
            while(device.findObject(input)?.text!=command && SystemClock.elapsedRealtime()<limit){
                try{
                    checkNotNull(device.wait(Until.findObject(input),3500)).click()
                    device.waitForIdle(700)
                    device.findObject(input)?.let{it.text=command}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(command,device.findObject(input)?.text)
            checkNotNull(device.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun text(s:String)=device.hasObject(By.pkg(settingsPkg).text(s))
        fun title(s:String)=device.hasObject(By.pkg(settingsPkg).res(settingsPkg,"base_sink_page_primary_title").text(s))
        fun observed(index:Int)=when(index){
            0 -> text("Touch & hold delay") && (title("Screen touch") || (text("Short") && text("Long")))
            1 -> (text("Time to take action") || text("Time to take action (Accessibility timeout)")) &&
                (title("Screen touch") || (text("10 seconds") && text("30 seconds")))
            2 -> (title("Dark mode") && text("Turn on automatically")) ||
                (text("Turn on automatically") && (text("Custom time") || text("Sunset to sunrise")))
            3 -> text("High contrast text") && title("Text and display")
            4 -> (title("Eye comfort") && text("Turn on automatically")) ||
                (text("Turn on automatically") && (text("Custom time") || text("Sunset to sunrise")))
            else -> false
        }
        try{
            cfg.setupDone=true
            if(live){
                connectRedMagic(context,device)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
                cfg.cloudConsent=true
            } else {cfg.cloudConsent=false;cfg.groqTextFirst=false}
            var consecutive=0
            var nextLiveStart=0L
            for((index,command) in everydaySettings.withIndex()){
                if(selected!=null && selected!=index+1)continue
                if(live){
                    // Respect the lower live quota between distinct tasks; never disguise a quota wait as success.
                    val remaining=nextLiveStart-SystemClock.elapsedRealtime()
                    if(remaining>0)SystemClock.sleep(remaining)
                    nextLiveStart=SystemClock.elapsedRealtime()+35000L
                    // Start each independent test from Settings root, not a destination left open by a prior case.
                    context.startActivity(Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    await("Settings root",12000){device.currentPackageName==settingsPkg && (title("Settings") || text("Settings"))}
                }
                openOrbit()
                assertEquals(if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(command,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(command)
                if(!live){
                    assertTrue(device.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),11000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    checkNotNull(device.wait(Until.findObject(By.pkg(app).text("Cancel")),4500)).click()
                }else{
                    await("Text-only consent",12000){AgentState.status.value.contains("send your command directly to the Groq API")}
                    checkNotNull(device.wait(Until.findObject(By.pkg(app).text("Approve action")),4500)).click()
                    await("Settings app scope",45000){device.hasObject(scope)}
                    assertNotNull(device.findObject(By.pkg(app).text("App: Settings")))
                    assertNotNull(device.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Interpreter stopped",5500){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    device.waitForIdle(700)
                    checkNotNull(device.findObject(scope)).click()
                    await("Independent Settings run finished",200000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let{
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    assertTrue("Live app call",report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertTrue("Settings outcome: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Expected destination independently visible: "+AgentState.status.value,observed(index))
                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitEveryday", "$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(selected==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=previousCloud;cfg.groqTextFirst=previousText;cfg.setupDone=previousSetup
        }
    }



    /** Real Chrome only; user data from other tabs is not part of the pilot. */
    @Test fun realChromePublicPageSiteInformation() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        assumeTrue(Build.MODEL=="NX799J" &&
            InstrumentationRegistry.getArguments().getString("orbitPilot")=="redmagic-chrome")
        val cfg=SecureSettings(context)
        assertTrue(cfg.groqTextReady)
        assertFalse(AgentState.running.value)
        val savedCloud=cfg.cloudConsent
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val device=UiDevice.getInstance(i)
        val chrome="com.android.chrome"
        val app=context.packageName
        val goal="In Chrome, open the site information panel for the current Example Domain page to show whether the connection is secure."
        fun waitFor(label:String,limit:Long=9000,ok:()->Boolean){
            val t=SystemClock.elapsedRealtime()+limit
            while(!ok()){
                check(SystemClock.elapsedRealtime()<t){label+": "+AgentState.status.value.take(180)}
                SystemClock.sleep(130)
            }
        }
        try {
            connectRedMagic(context,device)
            waitFor("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
            cfg.cloudConsent=true
            context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.org/"))
                .setPackage(chrome).putExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB,true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            waitFor("Public Chrome pilot page",20000){
                device.currentPackageName==chrome &&
                    device.hasObject(By.pkg(chrome).res(chrome,"url_bar").text("example.org")) &&
                    device.hasObject(By.pkg(chrome).res(chrome,"location_bar_status_icon").desc("Connection is secure"))
            }
            context.startActivity(Intent(context,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            val field=By.pkg(app).clazz("android.widget.EditText")
            val box=checkNotNull(device.wait(Until.findObject(field),6500))
            check(box.text.orEmpty() in everydaySettings+listOf("","Type a request","Ask Zerage",goal)) { "Non-test draft was left intact." }
            assertEquals(TaskRouting.Route.GROQ_FIRST,
                TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
            box.click()
            device.waitForIdle(700)
            checkNotNull(device.findObject(field)).text=goal
            waitFor("Exact Chrome pilot request"){device.findObject(field)?.text==goal}
            val calls=cfg.requests
            checkNotNull(device.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
            waitFor("Text-only approval",12000){AgentState.status.value.contains("send your command directly to the Groq API")}
            checkNotNull(device.wait(Until.findObject(By.pkg(app).text("Approve action")),4500)).click()
            val scope=By.pkg(app).text("Continue with Groq")
            waitFor("Chrome-only scope approval",45000){device.hasObject(scope)}
            assertNotNull(device.findObject(By.pkg(app).text("App: Chrome")))
            assertNotNull(device.findObject(By.pkg(app).textContains("not screenshots")))
            val store=TaskRunStore(context)
            waitFor("Initial text interpretation finished",6500){
                !AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"
            }
            val before=store.recent().first().optString("runId")
            checkNotNull(device.findObject(scope)).click()
            waitFor("Independent Chrome app result",100000){
                !AgentState.running.value && store.recent().firstOrNull()?.let{
                    it.optString("runId")!=before && it.optString("model")!="text-planner"
                }==true
            }
            val report=store.recent().first()
            assertTrue("Chrome outcome: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
            assertTrue("Both Groq phases made an actual request",cfg.requests-calls>=2)
            assertTrue("Example Domain panel shows security independently",
                device.currentPackageName==chrome &&
                    device.hasObject(By.pkg(chrome).res(chrome,"page_info_truncated_url").text("example.org")) &&
                    device.hasObject(By.pkg(chrome).res(chrome,"page_info_row_title").text("Connection is secure")) &&
                    device.hasObject(By.pkg(chrome).res(chrome,"page_info_row_title").text("Cookies and site data")))
            i.sendStatus(2,Bundle().apply{putString("orbitRealChrome","public-site-info verified=true live="+(cfg.requests-calls))})
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=savedCloud
        }
    }


    @Test fun fiveNewEverydayAppScreens() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(live,Build.MODEL=="NX799J")
        val app=context.packageName
        val chrome="com.android.chrome"
        val clock="zte.com.cn.alarmclock"
        val goals=listOf(
            "In Chrome, open Find in page so I can look for a word.",
            "Show me the site security screen for the current page in Chrome.",
            "In Chrome, take me to the Cookies and site data page for this site.",
            "In Clock, bring up the Stopwatch tab for me.",
            "Could you open the Timer tab in the Clock app?"
        )
        val cfg=SecureSettings(context)
        if(live) assertTrue(cfg.groqTextReady)
        val oldCloud=cfg.cloudConsent
        val oldText=cfg.groqTextFirst
        val oldSetup=cfg.setupDone
        val store=TaskRunStore(context)
        val device=UiDevice.getInstance(i)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,expect:()->Boolean){
            val end=SystemClock.elapsedRealtime()+limit
            while(!expect()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            context.startActivity(Intent(context,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            await("Zerage field",15000){device.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(device.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(device.wait(Until.findObject(input),3500)).click()
                    device.waitForIdle(700)
                    device.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,device.findObject(input)?.text)
            checkNotNull(device.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),6500)).click()
        }
        fun chromeId(id:String)=By.pkg(chrome).res(chrome,id)
        fun clockCircle(caption:String)=By.pkg(clock).res(clock,"circleView").desc(caption)
        fun clockTab(caption:String) {
            val tab=checkNotNull(device.wait(Until.findObjects(By.pkg(clock).text(caption)),4000))
                .filter{it.visibleBounds.centerY()>device.displayHeight*3/4}.single()
            device.click(tab.visibleBounds.centerX(),tab.visibleBounds.centerY())
            await("Independent Clock baseline"){device.hasObject(clockCircle(caption))}
        }
        fun baseline(index:Int){
            if(index<3){
                context.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.org/"))
                    .setPackage(chrome).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                await("Controlled public Chrome tab",25000){
                    device.currentPackageName==chrome && device.hasObject(chromeId("url_bar").text("example.org")) &&
                        device.hasObject(chromeId("location_bar_status_icon").desc("Connection is secure"))
                }
                // Starts closed in each case; setup cannot satisfy the assertion.
                device.findObject(chromeId("close_find_button"))?.click()
                if(device.hasObject(chromeId("page_info_wrapper")))device.pressBack()
                await("Chrome baseline"){!device.hasObject(chromeId("find_query")) && !device.hasObject(chromeId("page_info_wrapper"))}
            }else{
                context.startActivity(Intent("android.intent.action.SHOW_TIMERS").setPackage(clock)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                await("Clock app foreground"){device.currentPackageName==clock}
                clockTab(if(index==3)"Timer" else "Stopwatch")
                assertTrue("No timer or stopwatch is started by test setup",
                    device.hasObject(By.pkg(clock).res(clock,"start_button").desc("START")))
            }
        }
        fun observed(index:Int)=when(index){
            0 -> device.currentPackageName==chrome && device.hasObject(chromeId("find_toolbar")) &&
                device.hasObject(chromeId("find_query").text("Find in page"))
            1 -> device.currentPackageName==chrome && device.hasObject(chromeId("page_info_truncated_url").text("example.org")) &&
                device.hasObject(chromeId("page_info_subpage_title").text("Security")) && device.hasObject(chromeId("certificate_details_button"))
            2 -> device.currentPackageName==chrome && device.hasObject(chromeId("page_info_truncated_url").text("example.org")) &&
                device.hasObject(chromeId("page_info_subpage_title").text("Cookies and site data"))
            3,4 -> device.currentPackageName==clock && device.hasObject(clockCircle(if(index==3)"Stopwatch" else "Timer")) &&
                device.hasObject(By.pkg(clock).res(clock,"start_button").desc("START"))
            else -> false
        }
        assertFalse("Leave other Zerage runs alone",AgentState.running.value)
        try {
            cfg.setupDone=true
            if(live){
                connectRedMagic(context,device)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
                cfg.cloudConsent=true
            }else{cfg.cloudConsent=false;cfg.groqTextFirst=false}
            openOrbit()
            val previousDraft=checkNotNull(device.wait(Until.findObject(input),5000)).text.orEmpty()
            assertTrue("Existing non-test draft was left alone",previousDraft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage",
                    "In Chrome, open the site information panel for the current Example Domain page to show whether the connection is secure."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                if(live){
                    val until=nextLive-SystemClock.elapsedRealtime()
                    if(until>0)SystemClock.sleep(until)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                }
                openOrbit()
                assertEquals("No compiled workflow for case "+(index+1),
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(device.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,device.currentPackageName)
                    checkNotNull(device.findObject(By.pkg(app).text("Cancel"))).click()
                }else{
                    await("Text Groq consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(device.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){device.hasObject(scope)}
                    assertNotNull(device.findObject(By.pkg(app).text("App: "+if(index<3)"Chrome" else "Clock")))
                    assertNotNull(device.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Groq intent result"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    device.waitForIdle(700)
                    checkNotNull(device.findObject(scope)).click()
                    await("Independent real app run case "+(index+1),95000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let{
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val result=store.recent().first()
                    assertTrue("Both actual Groq stages required: "+AgentState.status.value,
                        result.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,result.getString("model"))
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitNewAppOutcome","case="+(index+1)+" result="+result.getString("result")+
                            " calls="+result.getInt("apiRequests")+" observedSteps="+result.getInt("verifiedSteps")+
                            " nativeDestination="+observed(index))
                    })
                    assertTrue("Zerage result: "+AgentState.status.value,result.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Requested real native screen missing for case "+(index+1),observed(index))
                    if(index==0)device.findObject(chromeId("close_find_button"))?.click()
                    if(index in 1..2 && device.hasObject(chromeId("page_info_wrapper"))){
                        device.pressBack()
                        if(device.hasObject(chromeId("page_info_wrapper")))device.pressBack()
                    }
                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitNewApps","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=oldCloud;cfg.groqTextFirst=oldText;cfg.setupDone=oldSetup
        }
    }

    @Test fun newEverydayFilesAndCamera() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(live,Build.MODEL=="NX799J")
        val files="zte.com.cn.filer"
        val camera="com.android.camera"
        val goals=listOf(
            "Could you open Downloads in File Manager so I can see what came down?",
            "In Camera, show the grid controls so I can line up my picture.",
            "Take me to the Documents category in File Manager.",
            "In Camera, open Camera settings so I can see the available options.",
            "Show me the internal storage folders in File Manager."
        )
        val cfg=SecureSettings(context)
        if(live) assertTrue(cfg.groqTextReady)
        val priorCloud=cfg.cloudConsent
        val priorText=cfg.groqTextFirst
        val priorSetup=cfg.setupDone
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            context.startActivity(Intent(context,MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            await("Zerage field",16000){d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun title(caption:String)=d.hasObject(By.pkg(files).res(files,"base_sink_page_primary_title").text(caption))
        fun cameraControl(id:String)=By.pkg(camera).res(camera,id)
        fun cameraGrid()=d.hasObject(cameraControl("title_view").text("Grid")) &&
            d.hasObject(By.pkg(camera).desc("More settings"))
        fun cameraSettings()=d.hasObject(cameraControl("camera_setting_txt").text("Camera settings")) &&
            d.hasObject(cameraControl("title").text("Watermark"))
        fun observe(index:Int)=when(index) {
            0 -> d.currentPackageName==files && title("Downloads")
            1 -> d.currentPackageName==camera && cameraGrid()
            2 -> d.currentPackageName==files && title("Documents")
            3 -> d.currentPackageName==camera && cameraSettings()
            4 -> d.currentPackageName==files && title("Phone")
            else -> false
        }
        fun baseline(index:Int):String{
            val pkg=if(index in setOf(0,2,4))files else camera
            val cls=if(pkg==files)"$files.FileMgrActivity" else "$camera.CameraLauncher"
            context.startActivity(Intent(Intent.ACTION_MAIN).setClassName(pkg,cls)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("Expected genuine target app",16000){d.currentPackageName==pkg}
            if(pkg==files){
                repeat(3){
                    if(!title("Category") && listOf("Phone","Downloads","Documents").any(::title)){
                        d.pressBack();SystemClock.sleep(500)
                    }
                }
                await("File Manager category home"){title("Category") && d.hasObject(By.pkg(files).res(files,"main_grid_name").text("Documents"))}
            }else{
                repeat(3){
                    if(cameraSettings() || cameraGrid()){d.pressBack();SystemClock.sleep(550)}
                }
                await("Camera preview and still closed menus",15000){
                    d.hasObject(cameraControl("bottom_more_setting_arrow").desc("show_menu")) &&
                        d.hasObject(cameraControl("shutter_button")) && !cameraGrid() && !cameraSettings()
                }
            }
            assertFalse("Setup must not satisfy test",observe(index))
            return pkg
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live){
                connectRedMagic(context,d)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
                cfg.cloudConsent=true
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Could you open the Timer tab in the Clock app?",
                    "Show me the site security screen for the current page in Chrome.",
                    "In Chrome, open Find in page so I can look for a word."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=observe(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitNewFilesCameraOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)
                    if(pkg==files){d.pressBack();await("Back at File Manager root"){title("Category")}}
                    if(pkg==camera){
                        repeat(2){if(cameraGrid() || cameraSettings()){d.pressBack();SystemClock.sleep(550)}}
                    }
                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitNewFilesCamera","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText;cfg.setupDone=priorSetup
        }
    }
    @Test fun newEverydayCalendarAndMaps() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(live,Build.MODEL=="NX799J")
        val calendar="com.google.android.calendar"
        val maps="com.google.android.apps.maps"
        val goals=listOf(
            "Open the view menu in Google Calendar.",
            "In Google Maps, show the layers panel so I can see the map types.",
            "Take me to the Month view in Google Calendar.",
            "Could you open the Week view in Google Calendar?",
            "Show me the Schedule view in Google Calendar."
        )
        val cfg=SecureSettings(context)
        if(live) assertTrue(cfg.groqTextReady)
        val priorCloud=cfg.cloudConsent
        val priorText=cfg.groqTextFirst
        val priorSetup=cfg.setupDone
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        val drawerButton=By.pkg(calendar).desc("Show Calendar List and Settings drawer")
        fun menu()=listOf("Schedule","Week","Month").all{d.hasObject(By.pkg(calendar).res(it).clickable(true))}
        fun viewRow(mode:String)=By.pkg(calendar).res(mode).clickable(true)
        fun layers()=listOf("Map type","Map details","Satellite","Terrain").all{
            d.hasObject(By.pkg(maps).text(it)) || d.hasObject(By.pkg(maps).desc(it))
        }
        fun openCalendar(){
            if(d.currentPackageName!=calendar)d.executeShellCommand("am start -n $calendar/com.android.calendar.AllInOneActivity")
            await("Calendar visible",22000){d.currentPackageName==calendar && (d.hasObject(drawerButton) || menu())}
        }
        fun calendarMenu(){
            if(!menu())checkNotNull(d.wait(Until.findObject(drawerButton),6000)).click()
            await("Calendar view options visible"){menu()}
        }
        fun closeCalendarMenu(){
            if(menu()){d.pressBack();await("Calendar menu closed"){!menu() && d.hasObject(drawerButton)}}
        }
        fun checkedMode():String?=listOf("Day","3 days","3 Days","Month","Week","Schedule").firstOrNull{
            d.findObject(viewRow(it))?.isChecked==true
        }
        var initialMode:String?=null
        fun chooseBaselineDay(){
            openCalendar()
            calendarMenu()
            if(initialMode==null) initialMode=checkNotNull(checkedMode()){"Original calendar view unavailable"}
            if(checkedMode()!="Day"){
                checkNotNull(d.findObject(viewRow("Day"))).click()
                await("Baseline Day view"){!menu() && d.hasObject(drawerButton)}
            }
            closeCalendarMenu()
        }
        fun baseline(index:Int):String {
            if(index!=1){
                chooseBaselineDay()
                return calendar
            }
            d.executeShellCommand("am start -a android.intent.action.VIEW -d geo:48.85837,2.29448?z=14 -p $maps")
            await("Public map and visible layers control",25000){d.currentPackageName==maps && d.hasObject(By.pkg(maps).desc("Layers"))}
            if(layers())d.pressBack()
            await("Map layers start closed"){!layers()}
            return maps
        }
        fun observe(index:Int):Boolean = when(index) {
            0 -> d.currentPackageName==calendar && menu()
            1 -> d.currentPackageName==maps && layers()
            2,3,4 -> if(d.currentPackageName!=calendar) false else {
                calendarMenu()
                val expected=listOf("Month","Week","Schedule")[index-2]
                val verified=checkedMode()==expected
                closeCalendarMenu()
                verified
            }
            else -> false
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live){
                connectRedMagic(context,d)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
                cfg.cloudConsent=true
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Could you open the Timer tab in the Clock app?",
                    "Show me the site security screen for the current page in Chrome.",
                    "In Chrome, open Find in page so I can look for a word.",
                    "Show me the internal storage folders in File Manager."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=observe(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitNewCalendarMapsOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                        if (pkg==calendar && index==0 && verified) {
                            val rows=runCatching { AgentAccessibilityService.instance?.snapshot(false)?.optJSONArray("nodes") }.getOrNull()
                            val list=(0 until (rows?.length() ?: 0)).mapNotNull{rows?.optJSONObject(it)}
                            val expected=setOf("Schedule","Day","Week","Month")
                            putString("orbitCalendarLocalModeMarkers",list.filter{
                                it.optString("viewId").substringAfterLast('/') in expected || it.optString("text") in expected ||
                                    it.optString("description") in expected
                            }.joinToString{
                                setOf(it.optString("viewId").substringAfterLast('/'),it.optString("text"),it.optString("description"))
                                    .intersect(expected).joinToString("/") +":"+it.optBoolean("checkable")+":"+it.optBoolean("checked")
                            })
                        }
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)
                    if(pkg==calendar) closeCalendarMenu()
                    if(pkg==maps && layers())d.pressBack()
                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitNewCalendarMaps","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            try {
                val restore=initialMode
                if(live && restore!=null){
                    runCatching {
                        openCalendar();calendarMenu()
                        if(checkedMode()!=restore)checkNotNull(d.findObject(viewRow(restore))).click()
                        closeCalendarMenu()
                    }.onFailure {
                        i.sendStatus(2,Bundle().apply{putString("orbitCalendarRestore", "Original view could not be restored in this test.")})
                    }
                }
            } finally {
                cfg.cloudConsent=priorCloud;cfg.groqTextFirst=priorText;cfg.setupDone=priorSetup
            }
        }
    }
    /** Restore the exact pre-test consent state, including an absent preference, before instrumentation exits. */
    private fun restorePilotConsent(context:android.content.Context, provider:String):()->Unit {
        val preferences=context.getSharedPreferences("settings",android.content.Context.MODE_PRIVATE)
        val names=listOf("setup","groq_text_first","cloud_"+provider)
        val values=names.associateWith{ if(preferences.contains(it))preferences.getBoolean(it,false) else null }
        return {
            val edit=preferences.edit()
            values.forEach{(name,value)->if(value==null)edit.remove(name) else edit.putBoolean(name,value)}
            check(edit.commit()){"Pilot settings could not be restored."}
        }
    }

    @Test fun newEverydayPhotoAndVideo() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(live,Build.MODEL=="NX799J")
        val photos="com.google.android.apps.photos"
        val video="com.google.android.youtube"
        val goals=listOf(
            "Open the Collections tab in Google Photos.",
            "In YouTube, show the playback options for this video.",
            "Take me to the device folders in Google Photos.",
            "Could you open the Trash in Google Photos so I can see whether it is there?",
            "Show me the main Photos tab in Google Photos."
        )
        val cfg=SecureSettings(context)
        val restoreConsent=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun pId(name:String)=By.pkg(photos).res(photos,name)
        fun yId(name:String)=By.pkg(video).res(video,name)
        val tab=pId("tab_photos")
        val collections=pId("tab_collections")
        fun hasCaption(pkg:String,label:String)=d.hasObject(By.pkg(pkg).text(label)) || d.hasObject(By.pkg(pkg).desc(label))
        fun inCollections()=d.hasObject(collections) && hasCaption(photos,"On this device") && hasCaption(photos,"Trash")
        fun inTimeline()=d.hasObject(tab) && d.hasObject(pId("photos_photogrid_date_scrubber_view")) && !inCollections()
        fun videoMenu()=(d.hasObject(By.pkg(video).textStartsWith("Quality ")) || d.hasObject(By.pkg(video).descStartsWith("Quality "))) &&
            (d.hasObject(By.pkg(video).textStartsWith("Playback speed ")) || d.hasObject(By.pkg(video).descStartsWith("Playback speed "))) &&
            hasCaption(video,"Captions")
        fun photosHome(){
            if(d.currentPackageName!=photos)d.executeShellCommand("am start -n $photos/.home.HomeActivity")
            await("Genuine Photos app tab bar",20000){d.currentPackageName==photos && d.hasObject(tab)}
        }
        fun baseline(index:Int):String{
            if(index==1){
                val openVideo="am start -a android.intent.action.VIEW -d https://www.youtube.com/watch?v=aqz-KE-bpKQ -p $video"
                d.executeShellCommand(openVideo)
                await("YouTube is foreground",18000){d.currentPackageName==video}
                d.executeShellCommand("input keyevent KEYCODE_MEDIA_PAUSE")
                repeat(3){if(d.hasObject(yId("design_bottom_sheet"))){d.pressBack();SystemClock.sleep(550)}}
                if(!d.hasObject(yId("watch_player")))d.executeShellCommand(openVideo)
                await("Public YouTube test video",25000){
                    d.currentPackageName==video && d.hasObject(yId("watch_player")) &&
                        (d.hasObject(By.pkg(video).text(java.util.regex.Pattern.compile("(?i).*big buck bunny.*"))) ||
                        d.hasObject(By.pkg(video).desc(java.util.regex.Pattern.compile("(?i).*big buck bunny.*"))))
                }
                d.executeShellCommand("input keyevent KEYCODE_MEDIA_PAUSE")
                if(!d.hasObject(yId("player_overflow_button")))d.findObject(yId("player_overlays"))?.click()
                await("Paused test player displays video options",18000){
                    d.currentPackageName==video && d.hasObject(yId("player_overflow_button")) && !videoMenu() &&
                        !d.hasObject(yId("design_bottom_sheet"))
                }
                return video
            }
            photosHome()
            if(index==4){
                if(!inCollections())checkNotNull(d.findObject(collections)).click()
                await("Photos starts in Collections"){inCollections()}
            }else{
                if(!inTimeline())checkNotNull(d.findObject(tab)).click()
                await("Photos starts in its main tab"){inTimeline()}
            }
            return photos
        }
        fun observe(index:Int):Boolean=when(index) {
            0 -> d.currentPackageName==photos && inCollections()
            1 -> d.currentPackageName==video && videoMenu() && d.hasObject(yId("design_bottom_sheet"))
            2 -> d.currentPackageName==photos && !d.hasObject(tab) && hasCaption(photos,"On this device")
            3 -> d.currentPackageName==photos && !d.hasObject(tab) && hasCaption(photos,"Trash") &&
                d.hasObject(pId("photos_trash_ui_empty_state_title_view"))
            4 -> d.currentPackageName==photos && inTimeline()
            else -> false
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live){
                connectRedMagic(context,d)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
                cfg.cloudConsent=true;cfg.groqTextFirst=true
                assertTrue("The existing Groq connection and quota consent are required",cfg.groqTextReady)
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Could you open the Timer tab in the Clock app?",
                    "Show me the site security screen for the current page in Chrome.",
                    "In Chrome, open Find in page so I can look for a word.",
                    "Show me the internal storage folders in File Manager.",
                    "Show me the Schedule view in Google Calendar."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=observe(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitNewPhotoVideoOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)
                    if(pkg==video && videoMenu())d.pressBack()
                    if(index in setOf(2,3)){d.pressBack();await("Photos back at its tab bar"){d.hasObject(tab)}}
                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitNewPhotoVideo","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restoreConsent()
        }
    }
    @Test fun newEverydayTurkishNavigation() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        val localPhone=profile=="redmagic-local"
        assertEquals(live || localPhone,Build.MODEL=="NX799J")
        val calendar="com.google.android.calendar"
        val maps="com.google.android.apps.maps"
        val files="zte.com.cn.filer"
        val clock="zte.com.cn.alarmclock"
        val chrome="com.android.chrome"
        val goals=listOf(
            "Google Takvimde arama kutusunu acar misin?",
            "Google Haritalar'da yer arama cubugunu goster.",
            "Dosya yoneticisinde arsivler bolumune gotur.",
            "Saat uygulamasinda sehir arama ekranini ac.",
            "Chrome'da acik sekmelerin ekranini goster."
        )
        val destinations=listOf(
            ScopedAppNavigation.ReadDestination.CALENDAR_SEARCH, ScopedAppNavigation.ReadDestination.MAPS_SEARCH,
            ScopedAppNavigation.ReadDestination.FILE_ARCHIVES, ScopedAppNavigation.ReadDestination.CLOCK_CITY_PICKER,
            ScopedAppNavigation.ReadDestination.CHROME_TABS
        )
        val cfg=SecureSettings(context)
        val restoreConsent=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun res(pkg:String,id:String)=By.pkg(pkg).res(pkg,id)
        fun heading(title:String)=d.hasObject(res(files,"base_sink_page_primary_title").text(title))
        fun visibleNativeGoal(index:Int):Boolean=when(index){
            0 -> d.currentPackageName==calendar && d.hasObject(res(calendar,"search_text").clazz("android.widget.EditText"))
            1 -> d.currentPackageName==maps && d.hasObject(res(maps,"search_omnibox_edit_text").clazz("android.widget.EditText"))
            2 -> d.currentPackageName==files && heading("Archives")
            3 -> d.currentPackageName==clock && d.hasObject(By.pkg(clock).res("android","search_src_text")) &&
                d.hasObject(res(clock,"search_view"))
            4 -> d.currentPackageName==chrome && d.hasObject(res(chrome,"tab_list_recycler_view")) &&
                (d.hasObject(res(chrome,"toolbar_action_button").desc("New tab")) ||
                    d.hasObject(res(chrome,"toolbar_action_button").text("New tab")))
            else ->false
        }
        fun baseline(index:Int):String{
            val pkg=ScopedAppNavigation.targetPackage(destinations[index])
            val launch=when(index){
                0->"am start -n $calendar/com.android.calendar.AllInOneActivity"
                1->"am start -a android.intent.action.VIEW -d geo:48.85837,2.29448?z=14 -p $maps"
                2->"am start -n $files/.FileMgrActivity"
                3->"am start -n $clock/.activity.AlarmClockActivity"
                else->"am start -a android.intent.action.VIEW -d https://example.org/ -p $chrome"
            }
            d.executeShellCommand(launch)
            await("Real app foreground case "+(index+1),20000){d.currentPackageName==pkg}
            repeat(3){
                if(visibleNativeGoal(index) || (index==2 && heading("Downloads"))) {
                    d.pressBack();SystemClock.sleep(550)
                }
            }
            if(index==3 && !d.hasObject(res(clock,"add_button_global_time"))){
                val tab=d.findObjects(By.pkg(clock).text("World clock")).firstOrNull{it.visibleBounds.centerY()>d.displayHeight*3/4}
                if(tab!=null)d.click(tab.visibleBounds.centerX(),tab.visibleBounds.centerY())
            }
            await("Fresh approved-app starting screen case "+(index+1),22000){
                when(index){
                    0->d.hasObject(res(calendar,"action_search")) && !visibleNativeGoal(index)
                    1->d.hasObject(res(maps,"search_omnibox_text_box")) && !visibleNativeGoal(index)
                    2->heading("Category")
                    3->d.hasObject(res(clock,"add_button_global_time")) && !visibleNativeGoal(index)
                    else->d.hasObject(res(chrome,"url_bar").text("example.org")) && d.hasObject(res(chrome,"tab_switcher_button"))
                }
            }
            return pkg
        }
        fun localEvidence(index:Int) {
            val pkg=baseline(index)
            val wanted=destinations[index]
            val service=checkNotNull(AgentAccessibilityService.instance)
            repeat(3) {
                if(visibleNativeGoal(index))return@repeat
                val before=service.snapshot(false)
                val candidates=ScopedAppNavigation.namedReadScreen(wanted,before).getJSONArray("nodes")
                assertEquals("Only the named control should be offered for case "+(index+1),1,candidates.length())
                val id=candidates.getJSONObject(0).getString("id")
                val fresh=service.snapshot(false)
                assertEquals(pkg,fresh.optString("package"))
                assertTrue(ScopedAppNavigation.offeredReadControl(wanted,fresh,id))
                val args=org.json.JSONObject().put("id",id)
                val blocked=ScopedAppNavigation.rejection("tap",args,before,fresh)
                assertNull("Scope rejected a native navigation row in case "+(index+1)+": "+blocked,blocked)
                val offered=candidates.getJSONObject(0)
                val targetId=offered.optString("actionId").ifBlank{id}
                var clicked=false
                i.runOnMainSync{
                    val node=service.resolve(targetId)
                    check(node.packageName?.toString()==pkg)
                    clicked=node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                }
                assertTrue("Accessibility click was accepted; this alone is not success",clicked)
                SystemClock.sleep(750)
            }
            await("Independent Android screen reached for case "+(index+1),12000){visibleNativeGoal(index)}
            assertTrue("Production screen verifier must also recognize the destination "+(index+1),
                ScopedAppNavigation.matchesReadDestination(wanted,service.snapshot(false)))
            i.sendStatus(2,Bundle().apply{
                putString("orbitTurkishLocalScreen","case="+(index+1)+" expected=true live=0")
            })
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live || localPhone){
                connectRedMagic(context,d)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
            }
            if(live) {
                // Test opt-in is scoped to these fixed requests; each still goes through the visible approval UI.
                cfg.cloudConsent=true;cfg.groqTextFirst=true
                assertTrue("The existing Groq connection and quota consent are required",cfg.groqTextReady)
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Could you open the Timer tab in the Clock app?",
                    "Show me the site security screen for the current page in Chrome.",
                    "In Chrome, open Find in page so I can look for a word.",
                    "Show me the internal storage folders in File Manager.",
                    "Show me the Schedule view in Google Calendar.",
                    "Could you open the Trash in Google Photos so I can see whether it is there?",
                    "Take me to the device folders in Google Photos.",
                    "Open the Collections tab in Google Photos."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                assertEquals(destinations[index],ScopedAppNavigation.readDestination(goal))
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                    if(localPhone)localEvidence(index)
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=visibleNativeGoal(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitTurkishNavigationOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)

                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitTurkishNavigation","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restoreConsent()
        }
    }
    @Test fun newEverydaySettingsSurfacePilot() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        val localPhone=profile=="redmagic-local"
        assertEquals(live || localPhone,Build.MODEL=="NX799J")
        val settingsPkg="com.android.settings"
        val goals=listOf(
            "Ayarlarda yazici servislerini gosterir misin?",
            "Ayarlarda ekran yansitma sayfasini ac.",
            "Ayarlarda VPN baglantilarinin listesini ac.",
            "Ayarlarda kucuk pencere izinlerini goster.",
            "Ayarlarda alarm ve hatirlatici izinlerini acar misin?"
        )
        val surfaces=com.universal.agent.core.ScopedSettingsSurface.entries
        val exactHeaders=listOf(
            setOf("Printing","Print services"),setOf("Cast","Cast screen"),setOf("VPN"),
            setOf("Picture-in-picture","Picture in picture"),setOf("Alarms & reminders","Alarms and reminders")
        )
        val cfg=SecureSettings(context)
        val restoreConsent=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun visibleNativeGoal(index:Int):Boolean =
            d.currentPackageName==settingsPkg && exactHeaders[index].any{ caption ->
                d.hasObject(By.pkg(settingsPkg).text(caption)) || d.hasObject(By.pkg(settingsPkg).desc(caption))
            }
        fun baseline(index:Int):String{
            d.executeShellCommand("am start -a android.settings.SETTINGS -f 0x10008000 -p $settingsPkg")
            await("Android Settings root for case "+(index+1),20000){
                d.currentPackageName==settingsPkg && !visibleNativeGoal(index) &&
                    AgentAccessibilityService.instance?.foregroundPackage()==settingsPkg
            }
            return settingsPkg
        }
        fun localEvidence(index:Int,goal:String) {
            baseline(index)
            val surface=surfaces[index]
            val service=checkNotNull(AgentAccessibilityService.instance)
            val scope=ScopedNavigationRun(settingsPkg,goal,
                TaskRun(java.util.UUID.randomUUID(),null,null,SystemClock.elapsedRealtime(),System.currentTimeMillis()))
            val before=service.snapshot(false)
            scope.capture(before)
            val toolCall=org.json.JSONObject().put("call_id","offline-validation")
            val history=org.json.JSONArray()
            val wrong=surfaces[(index+1)%surfaces.size]
            assertFalse("The model cannot open the wrong page even within Settings",
                scope.allowOrReplan("open_settings",org.json.JSONObject().put("section",wrong.section),before,before,toolCall,history))
            assertFalse(scope.permits("tap"))
            assertFalse(scope.permits("type_text"))
            val args=org.json.JSONObject().put("section",surface.section)
            assertTrue(scope.allowOrReplan("open_settings",args,before,before,toolCall,history))
            val executor=com.universal.agent.tools.AndroidToolExecutor(service,targetPackage=settingsPkg,allowScopedSettingsNavigation=true)
            val result=kotlinx.coroutines.runBlocking { executor.execute("open_settings",args) }
            assertTrue("Scoped Android executor: "+result.optString("error"),result.optBoolean("ok"))
            await("Independent native screen for case "+(index+1),15000){visibleNativeGoal(index)}
            await("Production Android heading for case "+(index+1),12000){
                runCatching { surface.matches(service.snapshot(false)) }.getOrDefault(false)
            }
            val after=service.snapshot(false)
            scope.observe("open_settings",args,args,before,before,after)
            assertTrue("Zerage verified actual page transition for case "+(index+1),scope.confirmNamedDestination(after))
            i.sendStatus(2,Bundle().apply{
                putString("orbitSettingsSurfaceLocal","$profile case="+(index+1)+" actual=true live=0")
            })
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live || localPhone)connectRedMagic(context,d) else AospAccessibilityTestSetup.connect(context,d)
            await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
            if(live) {
                // Test opt-in is scoped to these fixed requests; each still goes through the visible approval UI.
                cfg.cloudConsent=true;cfg.groqTextFirst=true
                assertTrue("The existing Groq connection and quota consent are required",cfg.groqTextReady)
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Chrome'da acik sekmelerin ekranini goster.",
                    "Google Takvimde arama kutusunu acar misin?", "Take me to the device folders in Google Photos.",
                    "Saat uygulamasinda sehir arama ekranini ac."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                assertEquals(surfaces[index],com.universal.agent.core.ScopedSettingsSurface.fromCommand(goal))
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                    localEvidence(index,goal)
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=visibleNativeGoal(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitSettingsSurfaceOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)

                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitSettingsSurface","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restoreConsent()
        }
    }
    @Test fun newEverydayListsAndPickers() {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        val localPhone=profile=="redmagic-local"
        assertEquals(live || localPhone,Build.MODEL=="NX799J")
        val chrome="com.android.chrome"
        val calendar="com.google.android.calendar"
        val files="zte.com.cn.filer"
        val play="com.android.vending"
        val goals=listOf(
            "Chrome'da indirilenler listesini ac.",
            "Google Takvim'de tarih seciciyi acar misin?",
            "Dosya yoneticisinde favorileri goster.",
            "Open the app search page in Google Play.",
            "Show me the bookmarks list in Chrome."
        )
        val destinations=listOf(
            ScopedAppNavigation.ReadDestination.CHROME_DOWNLOADS,
            ScopedAppNavigation.ReadDestination.CALENDAR_DATE_PICKER,
            ScopedAppNavigation.ReadDestination.FILE_FAVORITES,
            ScopedAppNavigation.ReadDestination.PLAY_SEARCH_HOME,
            ScopedAppNavigation.ReadDestination.CHROME_BOOKMARKS
        )
        val cfg=SecureSettings(context)
        val restoreConsent=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun res(pkg:String,id:String)=By.pkg(pkg).res(pkg,id)
        fun heading(title:String)=d.hasObject(res(files,"base_sink_page_primary_title").text(title))
        fun playSearch()=(d.hasObject(By.pkg(play).text("Search apps & games")) ||
            d.hasObject(By.pkg(play).desc("Search apps & games"))) &&
            (d.hasObject(By.pkg(play).text("Search Google Play")) || d.hasObject(By.pkg(play).desc("Search Google Play")))
        fun visibleNativeGoal(index:Int):Boolean=when(index){
            0 -> d.currentPackageName==chrome && d.hasObject(res(chrome,"download_toolbar")) &&
                d.hasObject(By.pkg(chrome).text("Downloads"))
            1 -> d.currentPackageName==calendar && d.hasObject(res(calendar,"timely_date_picker_container")) &&
                d.hasObject(res(calendar,"month_chip"))
            2 -> d.currentPackageName==files && heading("Favorites")
            3 -> d.currentPackageName==play && playSearch()
            4 -> d.currentPackageName==chrome && d.hasObject(res(chrome,"bookmark_toolbar")) &&
                d.hasObject(By.pkg(chrome).text("Bookmarks"))
            else ->false
        }
        fun baseline(index:Int):String{
            val pkg=ScopedAppNavigation.targetPackage(destinations[index])
            val launch=when(index){
                0,4->"am start -a android.intent.action.VIEW -d https://example.org/ -p $chrome"
                1->"am start -n $calendar/com.android.calendar.AllInOneActivity"
                2->"am start -n $files/.FileMgrActivity"
                else->"am start -n $play/.AssetBrowserActivity"
            }
            d.executeShellCommand(launch)
            await("Real app foreground case "+(index+1),22000){d.currentPackageName==pkg}
            when(index) {
                0,4 -> repeat(3){
                    if(d.hasObject(res(chrome,"download_toolbar")) || d.hasObject(res(chrome,"bookmark_toolbar"))){
                        d.pressBack();SystemClock.sleep(550)
                    }
                }
                1 -> if(visibleNativeGoal(index))checkNotNull(d.findObject(res(calendar,"date_picker_button"))).click()
                2 -> if(heading("Favorites") || heading("Archives"))d.pressBack()
                3 -> if(playSearch()){
                    val apps=d.findObjects(By.pkg(play).text("Apps"))
                        .firstOrNull{it.visibleBounds.centerY()>d.displayHeight*3/4}
                    if(apps!=null)d.click(apps.visibleBounds.centerX(),apps.visibleBounds.centerY())
                }
            }
            await("Fresh app baseline case "+(index+1),22000){
                when(index){
                    0,4->d.hasObject(res(chrome,"url_bar").text("example.org")) &&
                        d.hasObject(res(chrome,"menu_button")) && !visibleNativeGoal(index)
                    1->d.hasObject(res(calendar,"date_picker_button")) && !visibleNativeGoal(index)
                    2->heading("Category")
                    else->d.hasObject(By.pkg(play).text("Search")) && !visibleNativeGoal(index)
                }
            }
            return pkg
        }
        fun localEvidence(index:Int) {
            val pkg=baseline(index)
            val wanted=destinations[index]
            val service=checkNotNull(AgentAccessibilityService.instance)
            repeat(3) {
                if(visibleNativeGoal(index))return@repeat
                val before=service.snapshot(false)
                val candidates=ScopedAppNavigation.namedReadScreen(wanted,before).getJSONArray("nodes")
                assertTrue("At least one named control should be offered for case "+(index+1),candidates.length()>=1)
                val id=candidates.getJSONObject(0).getString("id")
                val fresh=service.snapshot(false)
                assertEquals(pkg,fresh.optString("package"))
                assertTrue(ScopedAppNavigation.offeredReadControl(wanted,fresh,id))
                val args=org.json.JSONObject().put("id",id)
                val blocked=ScopedAppNavigation.rejection("tap",args,before,fresh)
                assertNull("Scope rejected a native navigation row in case "+(index+1)+": "+blocked,blocked)
                val offered=candidates.getJSONObject(0)
                val targetId=offered.optString("actionId").ifBlank{id}
                var clicked=false
                i.runOnMainSync{
                    val node=service.resolve(targetId)
                    check(node.packageName?.toString()==pkg)
                    clicked=node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                }
                assertTrue("Accessibility click was accepted; this alone is not success",clicked)
                SystemClock.sleep(750)
            }
            await("Independent Android screen reached for case "+(index+1),12000){visibleNativeGoal(index)}
            assertTrue("Production screen verifier must also recognize the destination "+(index+1),
                ScopedAppNavigation.matchesReadDestination(wanted,service.snapshot(false)))
            i.sendStatus(2,Bundle().apply{
                putString("orbitListsPickersLocal","case="+(index+1)+" expected=true live=0")
            })
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live || localPhone){
                connectRedMagic(context,d)
                await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
            }
            if(live) {
                // Test opt-in is scoped to these fixed requests; each still goes through the visible approval UI.
                cfg.cloudConsent=true;cfg.groqTextFirst=true
                assertTrue("The existing Groq connection and quota consent are required",cfg.groqTextReady)
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Ayarlarda alarm ve hatirlatici izinlerini acar misin?",
                    "Ayarlarda yazici servislerini gosterir misin?","Chrome'da acik sekmelerin ekranini goster."))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                assertEquals(destinations[index],ScopedAppNavigation.readDestination(goal))
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                    if(localPhone)localEvidence(index)
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){d.hasObject(scope)}
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=visibleNativeGoal(index)
                    i.sendStatus(2,Bundle().apply{
                        putString("orbitListsPickersOutcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)
                    // Leave the user at the app's ordinary entry point. No item selection.
                    when(index) {
                        0,2,4 -> d.pressBack()
                        1 -> d.findObject(res(calendar,"date_picker_button"))?.click()
                    }

                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString("orbitListsPickers","$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restoreConsent()
        }
    }
    @Test fun newEverydayAccessibilitySurfaces() {
        val goals=listOf(
            "Ayarlarda renk kontrasti seceneklerini goster.",
            "Ayarlarda renkleri ters cevirme ekranini ac.",
            "Ayarlarda yaziyi seslendirme ayarlarini acar misin?",
            "Ayarlarda isitme cihazlari sayfasini goster.",
            "Ayarlarda ekran buyutme ayarlarini ac."
        )
        val surfaces=listOf(
            com.universal.agent.core.ScopedSettingsSurface.COLOR_CONTRAST,
            com.universal.agent.core.ScopedSettingsSurface.COLOR_INVERSION,
            com.universal.agent.core.ScopedSettingsSurface.TEXT_TO_SPEECH,
            com.universal.agent.core.ScopedSettingsSurface.HEARING_DEVICES,
            com.universal.agent.core.ScopedSettingsSurface.MAGNIFICATION
        )
        val exactHeaders=listOf(
            setOf("Color contrast","Colour contrast"),setOf("Color inversion","Colour inversion"),
            setOf("Text-to-speech output","Text to speech output"),setOf("Hearing devices"),
            setOf("Magnification")
        )
        verifyScopedSettingsSeries(goals, surfaces, exactHeaders, "orbitA11ySurface")
    }

    @Test fun newEverydayAppAndSystemScreens() {
        val goals=listOf(
            "Ayarlarda uygulama kullanim erisimi listesini goster.",
            "Ayarlarda uygulama pil kullanimi sayfasini acar misin?",
            "Ayarlarda yuklu uygulamalarin listesini aciver.",
            "Ayarlarda diger uygulamalarin ustunde gorunme sayfasini goster.",
            "Ayarlarda telefonun dil listesini ac."
        )
        val surfaces=listOf(
            com.universal.agent.core.ScopedSettingsSurface.APP_USAGE_ACCESS,
            com.universal.agent.core.ScopedSettingsSurface.APP_BATTERY_USAGE,
            com.universal.agent.core.ScopedSettingsSurface.INSTALLED_APPS,
            com.universal.agent.core.ScopedSettingsSurface.DISPLAY_OVER_APPS,
            com.universal.agent.core.ScopedSettingsSurface.SYSTEM_LANGUAGES
        )
        val exactHeaders=listOf(
            setOf("Usage access","App usage data"),
            setOf("App battery usage","Battery optimization","Battery optimisation"),
            setOf("All apps"),
            setOf("Display over other apps","Appear on top"),
            setOf("Languages","System languages")
        )
        verifyScopedSettingsSeries(goals, surfaces, exactHeaders, "orbitAppSystemSurface")
    }

    private fun verifyScopedSettingsSeries(
        goals:List<String>,
        surfaces:List<com.universal.agent.core.ScopedSettingsSurface>,
        exactHeaders:List<Set<String>>,
        metric:String
    ) {
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        val localPhone=profile=="redmagic-local"
        assertEquals(live || localPhone,Build.MODEL=="NX799J")
        val settingsPkg="com.android.settings"
        val cfg=SecureSettings(context)
        val restoreConsent=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val scope=By.pkg(app).text("Continue with Groq")
        val single=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,limit:Long=10000,found:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!found()){
                check(SystemClock.elapsedRealtime()<end){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(140)
            }
        }
        fun openOrbit(){
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage field",20000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+15000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{
                    checkNotNull(d.wait(Until.findObject(input),3500)).click()
                    d.waitForIdle(700)
                    d.findObject(input)?.let{it.text=goal}
                }catch(_:StaleObjectException){}
                SystemClock.sleep(220)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        fun visibleNativeGoal(index:Int):Boolean =
            d.currentPackageName==settingsPkg && exactHeaders[index].any{ caption ->
                d.hasObject(By.pkg(settingsPkg).text(caption)) || d.hasObject(By.pkg(settingsPkg).desc(caption))
            }
        fun baseline(index:Int):String{
            d.executeShellCommand("am start -a android.settings.SETTINGS -f 0x10008000 -p $settingsPkg")
            await("Android Settings root for case "+(index+1),20000){
                d.currentPackageName==settingsPkg && !visibleNativeGoal(index) &&
                    AgentAccessibilityService.instance?.foregroundPackage()==settingsPkg
            }
            return settingsPkg
        }
        fun localEvidence(index:Int,goal:String) {
            baseline(index)
            val surface=surfaces[index]
            val service=checkNotNull(AgentAccessibilityService.instance)
            val scope=ScopedNavigationRun(settingsPkg,goal,
                TaskRun(java.util.UUID.randomUUID(),null,null,SystemClock.elapsedRealtime(),System.currentTimeMillis()))
            val before=service.snapshot(false)
            scope.capture(before)
            val toolCall=org.json.JSONObject().put("call_id","offline-validation")
            val history=org.json.JSONArray()
            val wrong=surfaces[(index+1)%surfaces.size]
            assertFalse("The model cannot open the wrong page even within Settings",
                scope.allowOrReplan("open_settings",org.json.JSONObject().put("section",wrong.section),before,before,toolCall,history))
            assertFalse(scope.permits("tap"))
            assertFalse(scope.permits("type_text"))
            val args=org.json.JSONObject().put("section",surface.section)
            assertTrue(scope.allowOrReplan("open_settings",args,before,before,toolCall,history))
            val executor=com.universal.agent.tools.AndroidToolExecutor(service,targetPackage=settingsPkg,allowScopedSettingsNavigation=true)
            val result=kotlinx.coroutines.runBlocking { executor.execute("open_settings",args) }
            assertTrue("Scoped Android executor: "+result.optString("error"),result.optBoolean("ok"))
            await("Independent native screen for case "+(index+1),15000){visibleNativeGoal(index)}
            await("Production Android heading for case "+(index+1),12000){
                runCatching { surface.matches(service.snapshot(false)) }.getOrDefault(false)
            }
            val after=service.snapshot(false)
            scope.observe("open_settings",args,args,before,before,after)
            assertTrue("Zerage verified actual page transition for case "+(index+1),scope.confirmNamedDestination(after))
            i.sendStatus(2,Bundle().apply{
                putString(metric+"Local","$profile case="+(index+1)+" actual=true live=0")
            })
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(live || localPhone)connectRedMagic(context,d) else AospAccessibilityTestSetup.connect(context,d)
            await("Zerage accessibility",18000){AgentAccessibilityService.instance?.unlocked()==true}
            if(live) {
                // Test opt-in is scoped to these fixed requests; each still goes through the visible approval UI.
                cfg.cloudConsent=true;cfg.groqTextFirst=true
                assertTrue("The existing Groq connection and quota consent are required",cfg.groqTextReady)
            } else { cfg.cloudConsent=false;cfg.groqTextFirst=false }
            openOrbit()
            val draft=checkNotNull(d.wait(Until.findObject(input),5500)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in goals+everydaySettings+
                listOf("","Type a request","Ask Zerage","Chrome'da indirilenler listesini ac.",
                    "Show me the bookmarks list in Chrome.","Ayarlarda alarm ve hatirlatici izinlerini acar misin?"))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { index,goal ->
                if(single!=null && single!=index+1)return@forEachIndexed
                assertEquals(surfaces[index],com.universal.agent.core.ScopedSettingsSurface.fromCommand(goal))
                val pkg=if(live){
                    val pause=nextLive-SystemClock.elapsedRealtime()
                    if(pause>0)SystemClock.sleep(pause)
                    nextLive=SystemClock.elapsedRealtime()+38000
                    baseline(index)
                } else ""
                openOrbit()
                assertEquals("The phrase must not use a saved local workflow: "+goal,
                    if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.UNAVAILABLE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                val calls=cfg.requests
                enter(goal)
                if(!live){
                    assertTrue(d.wait(Until.hasObject(By.pkg(app).text("This task needs a connection")),12000))
                    assertEquals(calls,cfg.requests)
                    assertFalse(AgentState.running.value)
                    assertEquals(app,d.currentPackageName)
                    checkNotNull(d.findObject(By.pkg(app).text("Cancel"))).click()
                    localEvidence(index,goal)
                } else {
                    await("Text-only consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5000)).click()
                    await("Expected app-only scope case "+(index+1),48000){
                        d.hasObject(scope) || (!AgentState.running.value &&
                            AgentState.status.value.contains("Groq reached its daily limit"))
                    }
                    assertTrue("Groq did not offer the app scope: "+AgentState.status.value,d.hasObject(scope))
                    val labels=context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg),0)
                        .map{it.loadLabel(context.packageManager).toString()}.toSet()
                    assertTrue("Must explicitly scope to the correct package label",labels.any{d.hasObject(By.pkg(app).text("App: "+it))})
                    assertNotNull(d.findObject(By.pkg(app).textContains("not screenshots")))
                    await("Text-planner finished"){!AgentState.running.value && store.recent().firstOrNull()?.optString("model")=="text-planner"}
                    val before=store.recent().first().optString("runId")
                    d.waitForIdle(700)
                    checkNotNull(d.findObject(scope)).click()
                    await("Real app task completed case "+(index+1),110000){
                        !AgentState.running.value && store.recent().firstOrNull()?.let {
                            it.optString("runId")!=before && it.optString("model")!="text-planner"
                        }==true
                    }
                    val report=store.recent().first()
                    val verified=visibleNativeGoal(index)
                    i.sendStatus(2,Bundle().apply{
                        putString(metric+"Outcome","case="+(index+1)+" result="+report.getString("result")+
                            " calls="+report.getInt("apiRequests")+" observedSteps="+report.getInt("verifiedSteps")+" native="+verified)
                    })
                    assertTrue("Both Groq stages should call live Groq: "+AgentState.status.value,
                        report.getInt("apiRequests")>=1 && cfg.requests-calls>=2)
                    assertEquals(RemotePlan.GROQ_MODEL,report.getString("model"))
                    assertTrue("Zerage result: "+AgentState.status.value,report.getString("result") in setOf("SUCCESS","MODEL_ASSESSED"))
                    assertTrue("Real native app destination missing: "+(index+1),verified)

                }
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString(metric,"$profile case="+(index+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(single==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restoreConsent()
        }
    }

    @Test fun newEverydayDeviceAnswers() = verifyDeviceAnswers(0)

    @Test fun newEverydayConnectionAndPowerAnswers() = verifyDeviceAnswers(1)

    @Test fun newEverydayAlarmAndDisplayAnswers() = verifyDeviceAnswers(2)

    private fun verifyDeviceAnswers(series:Int) {
        val newSeries=series==1
        val alarmDisplay=series==2
        val i=InstrumentationRegistry.getInstrumentation()
        val context=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(profile.startsWith("redmagic"),Build.MODEL=="NX799J")
        val actions=if(alarmDisplay)listOf(PhoneTask.Action.NEXT_ALARM_STATUS,PhoneTask.Action.MEDIA_MUTE_STATUS,
            PhoneTask.Action.BRIGHTNESS_LEVEL_STATUS,PhoneTask.Action.SCREEN_ORIENTATION,PhoneTask.Action.LOCATION_STATUS)
            else if(newSeries)listOf(PhoneTask.Action.METERED_NETWORK,PhoneTask.Action.POWER_SOURCE_STATUS,
            PhoneTask.Action.RING_VOLUME_STATUS,PhoneTask.Action.AUTO_ZONE_STATUS,PhoneTask.Action.DISPLAY_SCALE_STATUS)
            else listOf(PhoneTask.Action.MEDIA_VOLUME_STATUS,PhoneTask.Action.FONT_SCALE_STATUS,
            PhoneTask.Action.CLOCK_FORMAT,PhoneTask.Action.NIGHT_THEME_STATUS,PhoneTask.Action.STORAGE_TOTAL)
        val sentences=if(alarmDisplay) {
            if(live)listOf(
                "Telefonda kurulmus alarmlardan ilk calacak olani ne zaman acaba?",
                "Video ve muziklerin sesi telefon tarafindan sessize alinmis olabilir mi bir bakar misin?",
                "Ekran su an hangi parlaklik kademesinde bir kontrol eder misin?",
                "Telefon ekrani su anda enine mi boyuna mi duruyor bana soyle.",
                "Androidin konum servislerinin ana dugmesi su anda acik mi bir bakar misin?"
            ) else listOf("Siradaki alarm ne zaman?","Medya sesi sessizde mi?","Ekran parlakligi kacta?",
                "Ekran yonu nedir?","Konum servisi acik mi?")
        } else if(newSeries) {
            if(live) listOf(
                "Kullandigim interneti telefon kisitli yani kotali bir baglanti olarak mi goruyor?",
                "Telefon su an prizden mi USB uzerinden mi yoksa kendi pilinden mi guc aliyor?",
                "Biri beni arayinca duyulan zilin su an hangi ses kademesinde olduguna bakar misin?",
                "Ulke degistirdigimde telefonun saat dilimini kendi secme ayari su an etkin mi?",
                "Simgeler ve dugmeler icin genel ekran olcegi su anda yuzde kac olarak ayarlanmis?"
            ) else listOf("Baglanti kotali mi?","Telefon guc kaynagi nedir?","Zil sesi kacta?",
                "Otomatik saat dilimi acik mi?","Telefonun ekran olcegi yuzde kac?")
        } else if(live) listOf(
            "Video izlerken kullandigim ses kademesi su an kacta acaba?",
            "Telefonun genel yazilari icin mevcut buyukluk yuzdesi nedir?",
            "Telefon saati sabah aksam seklinde mi yoksa yirmi dort saat olarak mi gosteriyor?",
            "Uygulamalarin geneline uygulanan telefonun koyu gorunumu su anda etkin mi?",
            "Bos yeri degil telefonun dahili depolamasinin tamaminda kac gigabayt var?"
        ) else listOf("Medya sesi kacta?","Telefonun yazi boyutu yuzde kac?","Telefonun saat bicimi nedir?",
            "Telefonda karanlik mod acik mi?","Telefonun toplam depolama alani ne kadar?")
        val cfg=SecureSettings(context)
        val restore=restorePilotConsent(context,cfg.providerId)
        val store=TaskRunStore(context)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450L
        val d=UiDevice.getInstance(i)
        val app=context.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val only=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,timeout:Long=15000,condition:()->Boolean) {
            val deadline=SystemClock.elapsedRealtime()+timeout
            while(!condition()) {
                check(SystemClock.elapsedRealtime()<deadline){label+": "+AgentState.status.value.take(160)}
                SystemClock.sleep(120)
            }
        }
        fun openOrbit() {
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage request field",22000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun approve()=checkNotNull(d.wait(Until.findObject(By.pkg(app).text("Approve action")),5500)).click()
        fun nativeAnswer(at:Int):String=if(alarmDisplay)when(at){
            0 -> {
                val manager=checkNotNull(context.getSystemService(android.app.AlarmManager::class.java))
                val trigger=manager.nextAlarmClock?.triggerTime
                if(trigger==null)"Android reports no scheduled alarms." else {
                    val whenAlarm=java.time.Instant.ofEpochMilli(trigger).atZone(ZoneId.systemDefault())
                    val english=java.util.Locale.ENGLISH
                    val date=whenAlarm.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM uuuu",english))
                    val time=whenAlarm.format(java.time.format.DateTimeFormatter.ofPattern(
                        if(android.text.format.DateFormat.is24HourFormat(context))"HH:mm" else "hh:mm a",english))
                    "Next alarm: $date at $time"
                }
            }
            1 -> {
                val audio=checkNotNull(context.getSystemService(android.media.AudioManager::class.java))
                val stream=android.media.AudioManager.STREAM_MUSIC
                val current=audio.getStreamVolume(stream)
                when {
                    audio.isStreamMute(stream) -> "Media audio is muted"
                    current==0 -> "Media volume is at zero"
                    else -> "Media audio is on ($current/"+audio.getStreamMaxVolume(stream)+")"
                }
            }
            2 -> {
                val resolver=context.contentResolver
                when(Settings.System.getInt(resolver,Settings.System.SCREEN_BRIGHTNESS_MODE,-1)){
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC ->
                        "Adaptive brightness is on. This setting doesn't show the current brightness."
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL -> {
                        val level=Settings.System.getInt(resolver,Settings.System.SCREEN_BRIGHTNESS,-1)
                        check(level in 1..255)
                        "Brightness setting: $level/255"
                    }
                    else -> error("Unknown Android brightness mode")
                }
            }
            3 -> when(context.resources.configuration.orientation) {
                android.content.res.Configuration.ORIENTATION_PORTRAIT -> "Screen orientation: portrait"
                android.content.res.Configuration.ORIENTATION_LANDSCAPE -> "Screen orientation: landscape"
                else -> error("Unknown Android orientation")
            }
            4 -> if(checkNotNull(context.getSystemService(android.location.LocationManager::class.java)).isLocationEnabled)
                "Location is on" else "Location is off"
            else -> error("Unknown test case")
        } else if(newSeries)when(at) {
            0 -> {
                val manager=checkNotNull(context.getSystemService(android.net.ConnectivityManager::class.java))
                val network=manager.activeNetwork
                val caps=network?.let(manager::getNetworkCapabilities)
                assertEquals(network,manager.activeNetwork)
                when {
                    network==null -> "Android reports no active network connection"
                    checkNotNull(caps).hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ->
                        "Android treats this connection as unmetered"
                    else -> "Android treats this connection as metered"
                }
            }
            1 -> {
                val battery=checkNotNull(context.registerReceiver(null,android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
                assertTrue(battery.getBooleanExtra(BatteryManager.EXTRA_PRESENT,false))
                when(battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1)) {
                    0 -> "Running on battery."
                    BatteryManager.BATTERY_PLUGGED_AC -> "Connected to a wall charger."
                    BatteryManager.BATTERY_PLUGGED_USB -> "Connected to USB power."
                    BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Connected to a wireless charger."
                    BatteryManager.BATTERY_PLUGGED_DOCK -> "Connected to a charging dock."
                    else -> "Connected to power. Source unknown."
                }
            }
            2 -> {
                val audio=checkNotNull(context.getSystemService(android.media.AudioManager::class.java))
                val stream=android.media.AudioManager.STREAM_RING
                "Ring volume: "+audio.getStreamVolume(stream)+"/"+audio.getStreamMaxVolume(stream)+
                    if(audio.isStreamMute(stream)) " (muted)" else ""
            }
            3 -> when(Settings.Global.getInt(context.contentResolver,Settings.Global.AUTO_TIME_ZONE,-1)){
                0 -> "Automatic time zone: off"
                1 -> "Automatic time zone: on"
                else -> error("Unknown Android time-zone preference")
            }
            4 -> {
                val density=context.resources.configuration.densityDpi
                val baseline=android.util.DisplayMetrics.DENSITY_DEVICE_STABLE
                check(density>0 && baseline>0)
                val percent=java.math.BigDecimal.valueOf(density*100L)
                    .divide(java.math.BigDecimal.valueOf(baseline.toLong()),1,java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString()
                "Display size: $percent% (default 100%)"
            }
            else -> error("Unknown test case")
        } else when(at) {
            0 -> {
                val audio=checkNotNull(context.getSystemService(android.media.AudioManager::class.java))
                val stream=android.media.AudioManager.STREAM_MUSIC
                "Media volume: "+audio.getStreamVolume(stream)+"/"+audio.getStreamMaxVolume(stream)+
                    if(audio.isStreamMute(stream)) " (muted)" else ""
            }
            1 -> "Font size: "+context.resources.configuration.fontScale.toString().toBigDecimal()
                .movePointRight(2).stripTrailingZeros().toPlainString()+"%"
            2 -> if(android.text.format.DateFormat.is24HourFormat(context)) "Time format: 24-hour"
                else "Time format: 12-hour (AM/PM)"
            3 -> {
                val mode=context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
                val state=when(mode){
                    android.content.res.Configuration.UI_MODE_NIGHT_YES -> "on"
                    android.content.res.Configuration.UI_MODE_NIGHT_NO -> "off"
                    else -> error("Unknown Android theme state")
                }
                "Dark theme is $state"
            }
            4 -> {
                val stats=checkNotNull(context.getSystemService(android.app.usage.StorageStatsManager::class.java))
                val bytes=stats.getTotalBytes(android.os.storage.StorageManager.UUID_DEFAULT)
                check(bytes>0)
                val english=context.createConfigurationContext(android.content.res.Configuration().apply{setLocale(java.util.Locale.ENGLISH)})
                "Total internal storage: "+android.text.format.Formatter.formatShortFileSize(english,bytes)
            }
            else -> error("Unknown test case")
        }
        assertFalse(AgentState.running.value)
        try {
            cfg.setupDone=true
            if(profile.startsWith("redmagic"))connectRedMagic(context,d) else AospAccessibilityTestSetup.connect(context,d)
            await("Accessibility connected",18000){AgentAccessibilityService.instance?.unlocked()==true}
            cfg.cloudConsent=live
            cfg.groqTextFirst=live
            if(live)assertTrue("Groq must already be configured",cfg.groqTextReady)
            openOrbit()
            val draft=checkNotNull(d.findObject(input)).text.orEmpty()
            assertTrue("An unrelated draft was left alone",draft in sentences+listOf("","Type a request","Ask Zerage"))
            var consecutive=0
            var nextLive=0L
            sentences.forEachIndexed { n,goal ->
                if(only!=null && only!=n+1)return@forEachIndexed
                val step=LightStep.Phone(actions[n])
                if(live) {
                    assertTrue("Do not use a prewritten exact local match",LightPlan.parse(goal).isNullOrEmpty())
                    val delay=nextLive-SystemClock.elapsedRealtime()
                    if(delay>0)SystemClock.sleep(delay)
                    nextLive=SystemClock.elapsedRealtime()+16000L
                } else assertEquals(listOf(step),LightPlan.parse(goal))
                assertEquals(if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.DEVICE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                openOrbit()
                val expected=nativeAnswer(n)
                val before=store.recent().firstOrNull()?.optString("runId")
                val calls=cfg.requests
                val deadline=SystemClock.elapsedRealtime()+11000
                while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<deadline){
                    try{
                        checkNotNull(d.wait(Until.findObject(input),3000)).click()
                        d.waitForIdle(400)
                        d.findObject(input)?.let{it.text=goal}
                    }catch(_:StaleObjectException){}
                    SystemClock.sleep(150)
                }
                assertEquals(goal,d.findObject(input)?.text)
                checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
                if(live) {
                    await("Text-only Groq consent"){AgentState.status.value.contains("send your command directly to the Groq API")}
                    assertEquals(calls,cfg.requests)
                    approve()
                    await("Groq plan or transport result",70000) {
                        d.hasObject(By.pkg(app).textContains("Run these steps?")) ||
                            (!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before)
                    }
                    assertTrue("Groq did not return a plan: "+AgentState.status.value,AgentState.running.value)
                    assertNotNull("Never approve a different action: "+AgentState.status.value,
                        d.findObject(By.pkg(app).textContains(LightPlan.preview(step))))
                    approve()
                } else {
                    val approval=d.wait(Until.findObject(By.pkg(app).text("Approve action")),2500)
                    if(approval!=null){
                        assertNotNull(d.findObject(By.pkg(app).textContains(LightPlan.preview(step))))
                        approval.click()
                    }
                }
                await("Zerage completed the read",25000){
                    !AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=before
                }
                val report=store.recent().first()
                val summary=AgentState.completion.value?.summary.orEmpty().ifBlank{AgentState.status.value}
                assertTrue("No change to the underlying Android value",expected==nativeAnswer(n))
                assertTrue("Zerage did not report the actual Android value for case "+(n+1),summary.contains(expected))
                assertEquals("SUCCESS",report.optString("result"))
                assertEquals(1,report.optInt("verifiedSteps"))
                if(live)assertTrue("A Groq response is required",cfg.requests-calls>=1 && report.optInt("apiRequests")>=1)
                else assertEquals(calls,cfg.requests)
                consecutive++
                i.sendStatus(2,Bundle().apply{
                    putString(if(alarmDisplay)"orbitAlarmDisplayAnswers" else if(newSeries)"orbitConnectionPowerAnswers" else "orbitDeviceAnswers","$profile case="+(n+1)+" consecutive=$consecutive live="+(cfg.requests-calls))
                })
            }
            assertEquals(if(only==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            restore()
        }
    }

    @Test fun newEverydayVisibleActions() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(profile.startsWith("redmagic"),Build.MODEL=="NX799J")
        val goals=if(live)listOf(
            "Izledigim videolar cok kisik geliyor medya sesini tek adim yukariya alabilir misin?",
            "Muzik biraz yuksek geliyor sadece medya sesini tek adim asagi alir misin?",
            "Telefonun ustundeki hizli ac kapa kutucuklarinin bulundugu paneli tam boy gormek istiyorum.",
            "Son gelen bildirimlerin kucuk perdesini yukaridan indirip ekranda birakir misin?",
            "Uygulama simgelerinin durdugu telefonun baslangic ekranina donmek istiyorum."
        )else listOf(
            "Medya sesini bir kademe artir.","Medya sesini bir kademe kis.","Hizli ayar panelini ac.",
            "Bildirim perdesini ac.","Beni ana ekrana gotur."
        )
        val steps=listOf(LightStep.Local(LocalAction.MEDIA_UP),LightStep.Local(LocalAction.MEDIA_DOWN),
            LightStep.Utility(EverydayTask.Panel(SystemPanels.Target.QUICK)),
            LightStep.Utility(EverydayTask.Panel(SystemPanels.Target.NOTIFICATIONS)),LightStep.Phone(PhoneTask.Action.HOME))
        val cfg=SecureSettings(ctx)
        val restore=restorePilotConsent(ctx,cfg.providerId)
        val store=TaskRunStore(ctx)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=460
        val d=UiDevice.getInstance(i)
        val app=ctx.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val approve=By.pkg(app).text("Approve action")
        val audio=checkNotNull(ctx.getSystemService(android.media.AudioManager::class.java))
        val stream=android.media.AudioManager.STREAM_MUSIC
        val original=audio.getStreamVolume(stream)
        val originalMuted=audio.isStreamMute(stream)
        val min=audio.getStreamMinVolume(stream)
        val max=audio.getStreamMaxVolume(stream)
        val start=original.coerceIn(min.coerceAtLeast(1),max-1)
        val home=checkNotNull(ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName)
        val only=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        var didTouchAudio=false
        fun waitFor(label:String,limit:Long=14000,condition:()->Boolean) {
            val end=SystemClock.elapsedRealtime()+limit
            while(!condition()){
                check(SystemClock.elapsedRealtime()<end){label}
                SystemClock.sleep(120)
            }
        }
        fun control(vararg names:String):Boolean=names.any{d.hasObject(By.pkg("com.android.systemui").res("com.android.systemui",it))}
        fun quick()=(control("qs_pager") && control("brightness_slider")) ||
            (control("expanded_qs_scroll_view","quick_settings_panel","qs_panel","quick_settings_container") &&
                control("qs_footer_actions_edit_container","qs_footer_actions_container","qs_edit","edit"))
        fun notifications()=control("notification_stack_scroller","notification_list","notification_stack_scroll_layout")
        fun openOrbit(){
            repeat(3) {
                if(quick() || notifications()){d.pressBack();SystemClock.sleep(350)}
            }
            d.executeShellCommand("am start -n $app/.MainActivity")
            waitFor("Zerage request field not visible",22000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val deadline=SystemClock.elapsedRealtime()+11000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<deadline){
                try{checkNotNull(d.wait(Until.findObject(input),3000)).click();d.waitForIdle(400);d.findObject(input)?.let{it.text=goal}}
                catch(_:StaleObjectException){}
                SystemClock.sleep(160)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5000)).click()
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            repeat(3){if(quick() || notifications()){d.pressBack();SystemClock.sleep(350)}}
            if(profile.startsWith("redmagic"))connectRedMagic(ctx,d) else AospAccessibilityTestSetup.connect(ctx,d)
            waitFor("Zerage accessibility unavailable",18000){AgentAccessibilityService.instance?.unlocked()==true}
            cfg.cloudConsent=live
            cfg.groqTextFirst=live
            if(live)assertTrue(cfg.groqTextReady)
            openOrbit()
            assertTrue("Unrelated draft left alone",d.findObject(input)?.text.orEmpty() in goals+listOf("","Type a request","Ask Zerage"))
            assertTrue("Don't alter volume while other audio is playing",!audio.isMusicActive && audio.mode==android.media.AudioManager.MODE_NORMAL)
            assertFalse("Leave manually muted media alone",audio.isStreamMute(stream) && original>0)
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { n,goal ->
                if(only!=null && only!=n+1)return@forEachIndexed
                val step=steps[n]
                if(live){
                    assertNull("Use a different natural phrasing without an exact local workflow",LightPlan.parse(goal))
                    val gap=nextLive-SystemClock.elapsedRealtime()
                    if(gap>0)SystemClock.sleep(gap)
                    nextLive=SystemClock.elapsedRealtime()+16000
                }else assertEquals(listOf(step),LightPlan.parse(goal))
                assertEquals(if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.DEVICE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                openOrbit()
                if(n==0 || (n==1 && only!=null)){
                    val level=if(n==0)start else start+1
                    if(audio.getStreamVolume(stream)!=level){didTouchAudio=true;audio.setStreamVolume(stream,level,0)}
                    assertEquals(level,audio.getStreamVolume(stream))
                }
                val before=audio.getStreamVolume(stream)
                val prior=store.recent().firstOrNull()?.optString("runId")
                val calls=cfg.requests
                fun done()=!AgentState.running.value && store.recent().firstOrNull()?.optString("runId")!=prior
                if(n==2)assertFalse(quick())
                if(n==3)assertFalse(notifications())
                if(n==4)assertFalse(d.currentPackageName==home)
                enter(goal)
                if(live){
                    waitFor("Groq text consent not shown"){AgentState.status.value.contains("send your command directly to the Groq API") && d.hasObject(approve)}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.findObject(approve)).click()
                    waitFor("No Groq plan or transport result",65000){d.hasObject(By.pkg(app).textContains("Run these steps?")) || done()}
                    assertFalse("Groq did not offer a plan: "+AgentState.status.value,done())
                }
                val preview=LightPlan.preview(step)
                var approved=0
                waitFor("Action not completed "+(n+1),28000) {
                    if(done())true else {
                        val button=d.findObject(approve)
                        if(button!=null){
                            val allowed=d.hasObject(By.pkg(app).textContains(preview)) ||
                                n==0 && d.hasObject(By.pkg(app).textContains("Media volume increase by one step?")) ||
                                n==1 && d.hasObject(By.pkg(app).textContains("Media volume decrease by one step?"))
                            assertTrue("Won't approve unrelated action "+(n+1),allowed)
                            assertTrue(++approved<=3)
                            if(n==0 || n==1)didTouchAudio=true
                            button.click()
                            SystemClock.sleep(440)
                        }
                        false
                    }
                }
                val report=store.recent().first()
                assertEquals("Zerage status: "+AgentState.status.value,"SUCCESS",report.optString("result"))
                assertEquals(1,report.optInt("verifiedSteps"))
                if(live)assertTrue(cfg.requests>calls && report.optInt("apiRequests")>0) else assertEquals(calls,cfg.requests)
                when(n){
                    0 -> assertEquals(before+1,audio.getStreamVolume(stream))
                    1 -> assertEquals(before-1,audio.getStreamVolume(stream))
                    2 -> waitFor("Expanded Quick Settings was not visible"){quick()}
                    3 -> waitFor("Notification panel was not visible"){notifications()}
                    4 -> waitFor("Home launcher not visible"){d.currentPackageName==home}
                }
                if(n>=2)assertEquals(before,audio.getStreamVolume(stream))
                consecutive++
                i.sendStatus(2,Bundle().apply{putString("orbitVisibleActions","$profile case="+(n+1)+" consecutive=$consecutive live="+(cfg.requests-calls))})
            }
            assertEquals(if(only==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            try{
                if(didTouchAudio){
                    if(audio.getStreamVolume(stream)!=original)audio.setStreamVolume(stream,original,0)
                    if(audio.isStreamMute(stream)!=originalMuted)audio.adjustStreamVolume(stream,
                        if(originalMuted)android.media.AudioManager.ADJUST_MUTE else android.media.AudioManager.ADJUST_UNMUTE,0)
                    assertEquals("Original media volume restored",original,audio.getStreamVolume(stream))
                    assertEquals("Original media mute state restored",originalMuted,audio.isStreamMute(stream))
                }
            }finally{restore()}
        }
    }

    @Test fun newEverydayFileAndAppFinder() {
        val i=InstrumentationRegistry.getInstrumentation()
        val ctx=i.targetContext
        val profile=InstrumentationRegistry.getArguments().getString("orbitPilot").orEmpty()
        assumeTrue(profile in setOf("redmagic","redmagic-local","compact","mid","large"))
        val live=profile=="redmagic"
        assertEquals(profile.startsWith("redmagic"),Build.MODEL=="NX799J")
        val goals=if(live)listOf(
            "Telefonun icinden ses dosyasi secebilecegim Android secicisini getir.",
            "Telefonumda video dosyalarina ozel bir secici pencere gormek istiyorum.",
            "Androidin PDF belgeleri icin olan dosya secicisini getirir misin?",
            "Dosyalardan sadece resim secebilecegim Android penceresini gormek istiyorum.",
            "Web baglantilarina dokundugumda telefonun kendi sectigi tarayicinin adi ne acaba?"
        ) else listOf(
            "Ses dosyasi secme ekranini ac.","Video dosyasi secme ekranini ac.",
            "PDF dosyasi secme ekranini ac.","Resim secme ekranini ac.","Varsayilan tarayicim hangisi?"
        )
        val kinds=listOf(FilteredFilePicker.Kind.AUDIO,FilteredFilePicker.Kind.VIDEO,
            FilteredFilePicker.Kind.PDF,FilteredFilePicker.Kind.IMAGE)
        val mimes=listOf("audio/*","video/*","application/pdf","image/*")
        val steps=kinds.map{LightStep.Utility(EverydayTask.FilteredPick(it))}+LightStep.Utility(EverydayTask.DefaultBrowser)
        val pickerPackages=setOf("com.android.documentsui","com.google.android.documentsui","com.android.photopicker",
            "com.google.android.photopicker","com.android.providers.media.module","com.google.android.providers.media.module")
        val cfg=SecureSettings(ctx)
        val restore=restorePilotConsent(ctx,cfg.providerId)
        val reportStore=TaskRunStore(ctx)
        Configurator.getInstance().uiAutomationFlags=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
        Configurator.getInstance().waitForIdleTimeout=450
        val d=UiDevice.getInstance(i)
        val app=ctx.packageName
        val input=By.pkg(app).clazz("android.widget.EditText")
        val approve=By.pkg(app).text("Approve action")
        val only=InstrumentationRegistry.getArguments().getString("appCase")?.toIntOrNull()
        fun await(label:String,timeout:Long=15000,condition:()->Boolean){
            val end=SystemClock.elapsedRealtime()+timeout
            while(!condition()){check(SystemClock.elapsedRealtime()<end){label};SystemClock.sleep(100)}
        }
        fun openOrbit(){
            if(d.currentPackageName in pickerPackages)d.pressBack()
            d.executeShellCommand("am start -n $app/.MainActivity")
            await("Zerage input not visible",22000){d.currentPackageName==app && d.hasObject(input)}
        }
        fun enter(goal:String){
            val end=SystemClock.elapsedRealtime()+11000
            while(d.findObject(input)?.text!=goal && SystemClock.elapsedRealtime()<end){
                try{checkNotNull(d.wait(Until.findObject(input),3000)).click();d.waitForIdle(350);d.findObject(input)?.let{it.text=goal}}
                catch(_:StaleObjectException){}
                SystemClock.sleep(150)
            }
            assertEquals(goal,d.findObject(input)?.text)
            checkNotNull(d.wait(Until.findObject(By.pkg(app).desc("Start task").enabled(true)),5500)).click()
        }
        assertFalse(AgentState.running.value)
        try{
            cfg.setupDone=true
            if(profile.startsWith("redmagic"))connectRedMagic(ctx,d) else AospAccessibilityTestSetup.connect(ctx,d)
            await("Zerage accessibility not connected",18000){AgentAccessibilityService.instance?.unlocked()==true}
            cfg.cloudConsent=live
            cfg.groqTextFirst=live
            if(live)assertTrue(cfg.groqTextReady)
            openOrbit()
            assertTrue("Unrelated draft left alone",d.findObject(input)?.text.orEmpty() in goals+listOf("","Type a request","Ask Zerage"))
            var consecutive=0
            var nextLive=0L
            goals.forEachIndexed { n,goal ->
                if(only!=null && only!=n+1)return@forEachIndexed
                if(live){
                    assertNull("Use fresh wording",LightPlan.parse(goal))
                    if(n<kinds.size)assertEquals(kinds[n],FilteredFilePicker.requestedKind(goal))
                    val gap=nextLive-SystemClock.elapsedRealtime()
                    if(gap>0)SystemClock.sleep(gap)
                    nextLive=SystemClock.elapsedRealtime()+16000
                } else assertEquals(listOf(steps[n]),LightPlan.parse(goal))
                assertEquals(if(live)TaskRouting.Route.GROQ_FIRST else TaskRouting.Route.DEVICE,
                    TaskRouting.choose(goal,cfg.plannerReady,cfg.agentReady,cfg.directGroqPlanner,cfg.groqTextReady))
                openOrbit()
                val start=reportStore.recent().firstOrNull()?.optString("runId")
                val calls=cfg.requests
                fun done()=!AgentState.running.value && reportStore.recent().firstOrNull()?.optString("runId")!=start
                enter(goal)
                if(live){
                    await("Text-only consent not shown"){AgentState.status.value.contains("send your command directly to the Groq API") && d.hasObject(approve)}
                    assertEquals(calls,cfg.requests)
                    checkNotNull(d.findObject(approve)).click()
                    await("No model result",65000){d.hasObject(By.pkg(app).textContains("Run these steps?")) || done()}
                    assertFalse("Groq did not offer a plan: "+AgentState.status.value,done())
                }
                val expectedPreview=LightPlan.preview(steps[n])
                var approved=0
                await("Picker or browser lookup did not complete",25000){
                    if(done())true else {
                        val button=d.findObject(approve)
                        if(button!=null){
                            assertTrue("Refusing to approve unrelated actions",d.hasObject(By.pkg(app).textContains(expectedPreview)))
                            assertTrue(++approved<=3)
                            button.click()
                            SystemClock.sleep(420)
                        }
                        false
                    }
                }
                val report=reportStore.recent().first()
                assertEquals("Zerage status: "+AgentState.status.value,"SUCCESS",report.optString("result"))
                assertEquals(1,report.optInt("verifiedSteps"))
                if(n<kinds.size){
                    await("No native picker appeared"){d.currentPackageName in pickerPackages}
                    val shown=d.currentPackageName
                    // Inspect only the native launch intent and MIME. No list item names are queried.
                    await("Native launch intent did not carry expected MIME for case "+(n+1),11000){
                        val intents=d.executeShellCommand("dumpsys activity activities | grep -E 'Intent.*(android.intent.action.OPEN_DOCUMENT|android.provider.action.PICK_IMAGES)'")
                        intents.lineSequence().any{line->line.contains("typ="+mimes[n]+" ") && line.contains("cmp=$shown/")}
                    }
                    d.pressBack()
                    await("Picker was not dismissed"){d.currentPackageName !in pickerPackages}
                }else{
                    val probe=Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://example.invalid/")).addCategory(Intent.CATEGORY_BROWSABLE)
                    val manager=ctx.packageManager
                    val native=checkNotNull(manager.resolveActivity(probe,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo)
                    val label=native.applicationInfo.loadLabel(manager).toString()
                    val summary=AgentState.completion.value?.summary.orEmpty().ifBlank{AgentState.status.value}
                    assertTrue("Default browser did not match Android's handler",summary.contains("Default browser: "+label))
                    assertEquals("Browser should stay closed",app,d.currentPackageName)
                }
                if(live)assertTrue(cfg.requests>calls && report.optInt("apiRequests")>0) else assertEquals(calls,cfg.requests)
                i.sendStatus(2,Bundle().apply{putString("orbitFileAppAnswers","$profile case="+(n+1)+" consecutive="+(++consecutive)+" live="+(cfg.requests-calls))})
            }
            assertEquals(if(only==null)5 else 1,consecutive)
        }finally{
            if(AgentState.running.value)i.runOnMainSync{AgentController.stop()}
            if(d.currentPackageName in pickerPackages)d.pressBack()
            restore()
        }
    }
}
