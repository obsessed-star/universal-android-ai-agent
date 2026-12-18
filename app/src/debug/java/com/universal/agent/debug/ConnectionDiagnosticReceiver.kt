package com.universal.agent.debug

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.universal.agent.core.AgentState
import com.universal.agent.grok.ProviderFactory
import com.universal.agent.storage.SecureSettings
import com.universal.agent.tools.ToolCatalog
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** Debug builds only. DUMP permission restricts invocation to authorized developer tools/system. */
class ConnectionDiagnosticReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AgentState.attach(context)
        if(intent.action=="com.universal.agent.debug.GET_IMPORT_PUBLIC_KEY") {
            setResultData(SecureSettings(context).importPublicKey());setResultCode(Activity.RESULT_OK);return
        }
        if(intent.action=="com.universal.agent.debug.IMPORT_BACKUP_KEY") {
            try {SecureSettings(context).importEncryptedBackup(intent.getStringExtra("envelope").orEmpty());setResultCode(Activity.RESULT_OK);setResultData("Backup key encrypted and added to pool")}
            catch(_:Exception) {setResultCode(Activity.RESULT_CANCELED);setResultData("Encrypted key import failed")}
            return
        }
        if(intent.action == "com.universal.agent.debug.CONTROL_STATUS") {
            val enabled=android.provider.Settings.Secure.getString(context.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains("com.universal.agent/")
            setResultCode(Activity.RESULT_OK)
            setResultData("enabled=$enabled; connected=${com.universal.agent.control.AgentAccessibilityService.instance!=null}; running=${AgentState.running.value}")
            return
        }
        if(intent.action=="com.universal.agent.debug.CHECK_REWARD_PANEL_DISMISSAL") {
            if(AgentState.running.value) {setResultCode(Activity.RESULT_CANCELED);return}
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                    val goal="Bütün ücretsiz günlük ödülleri topla"
                    val before=service.observe(true);val frame=service.targetFrame
                    val point=com.universal.agent.core.RewardPanelDismissal.candidate(goal,before)
                    val after=service.observe(true)
                    val difference=point?.let {p->service.targetFrame?.let {frame?.difference(it,p.x,p.y)}}
                    pending.setResultCode(Activity.RESULT_OK)
                    pending.setResultData(JSONObject().put("readOnly",true).put("cloudRequests",0)
                        .put("panel",com.universal.agent.core.RewardPanelLayout.bounds(before))
                        .put("candidate",point?.let {JSONObject().put("x",it.x).put("y",it.y)})
                        .put("sameCandidate",point?.let {com.universal.agent.core.RewardPanelDismissal.sameCandidate(goal,before,after,it)})
                        .put("pixelMeanDelta",difference?.meanDelta).put("pixelChangedFraction",difference?.changedFraction)
                        .put("pixelSamples",difference?.samples)
                        .put("stableCandidates",com.universal.agent.core.RewardPanelDismissal.candidates(goal,before).count {p->
                            com.universal.agent.core.RewardPanelDismissal.sameCandidate(goal,before,after,p) &&
                                service.targetFrame?.let {frame?.matchesTarget(it,p.x,p.y)}==true}).toString())
                } catch(_:Exception) {pending.setResultCode(Activity.RESULT_CANCELED);pending.setResultData("Read-only panel diagnostic unavailable")}
                finally {pending.finish()}
            }
            return
        }
        if(intent.action=="com.universal.agent.debug.CHECK_INVITATION_TARGETS") {
            if(AgentState.running.value) {setResultCode(Activity.RESULT_CANCELED);return}
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                    val screen=service.observe(true)
                    val helper=com.universal.agent.core.GameInterruptionDismissal
                    val nodes=screen.getJSONArray("nodes")
                    val reasonBox=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optBoolean("replyReasonCheckbox")}
                    pending.setResultCode(Activity.RESULT_OK)
                    pending.setResultData(JSONObject().put("readOnly",true).put("cloudRequests",0)
                        .put("foregroundInvitation",helper.foregroundInvitation(screen))
                        .put("declineId",helper.declineTarget(screen)?.optString("id"))
                        .put("closeId",helper.replyCloseTarget(screen)?.optString("id"))
                        .put("reasonId",helper.leavingReasonTarget(screen)?.optString("id"))
                        .put("reasonCheckboxTone",reasonBox?.optString("replyReasonTone"))
                        .put("reasonCheckboxBounds",reasonBox?.optJSONArray("bounds"))
                        .put("width",screen.optInt("width")).put("height",screen.optInt("height")).toString())
                } catch(_:Exception) {pending.setResultCode(Activity.RESULT_CANCELED);pending.setResultData("Read-only invitation check unavailable")}
                finally {pending.finish()}
            }
            return
        }
        if(intent.action=="com.universal.agent.debug.CHECK_FREE_REWARD_GUARD") {
            if(AgentState.running.value) {setResultCode(Activity.RESULT_CANCELED);return}
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                    val screen=service.observe(true)
                    val nodes=screen.getJSONArray("nodes")
                    val results=JSONArray()
                    for(i in 0 until nodes.length()) {
                        val node=nodes.getJSONObject(i);val text=node.optString("text")
                        if(!Regex("yükle|yukle|satın|sat[ıi]n|recharge|top.?up|[₺$€£]",RegexOption.IGNORE_CASE).containsMatchIn(text)) continue
                        val rejection=com.universal.agent.core.FreeRewardGuard.rejection("Ücretsiz günlük ödüllerini topla","tap",JSONObject().put("id",node.getString("id")),screen)
                        results.put(JSONObject().put("label",text.take(100)).put("blocked",rejection!=null))
                    }
                    pending.setResultCode(Activity.RESULT_OK)
                    pending.setResultData(JSONObject().put("readOnly",true).put("cloudRequests",0).put("package",screen.optString("package")).put("probes",results).toString())
                } catch(_:Exception) {pending.setResultCode(Activity.RESULT_CANCELED);pending.setResultData("Read-only policy check unavailable")}
                finally {pending.finish()}
            }
            return
        }
        if(intent.action=="com.universal.agent.debug.CHECK_REWARD_POLICY_REGRESSIONS") {
            if(AgentState.running.value) {setResultCode(Activity.RESULT_CANCELED);return}
            // Android-runtime regex regression only. No accessibility/gesture/network API is called.
            setResultCode(Activity.RESULT_OK)
            setResultData(RewardPolicyRegressions.run().toString())
            return
        }
        if(intent.action=="com.universal.agent.debug.SET_MODEL") {
            val model=intent.getStringExtra("model")
            if(AgentState.running.value || model !in com.universal.agent.grok.GroqModels.toolModels) {
                setResultCode(Activity.RESULT_CANCELED);setResultData("Idle agent and supported model required");return
            }
            val settings=SecureSettings(context)
            if(settings.providerId!="groq") {setResultCode(Activity.RESULT_CANCELED);setResultData("Groq provider required");return}
            settings.model=model!!
            setResultCode(Activity.RESULT_OK);setResultData("Model selected");return
        }
        if(intent.action == "com.universal.agent.debug.READ_DIAGNOSTICS") {
            val settings=SecureSettings(context)
            setResultCode(Activity.RESULT_OK)
            setResultData(JSONObject().put("provider",settings.providerId).put("model",settings.model)
                .put("requests",settings.requests).put("taskRouting","automatic")
                .put("running",AgentState.running.value).put("status",AgentState.status.value)
                .put("backupConfigured",runCatching {settings.readBackupKey().isNotBlank()}.getOrDefault(false))
                .put("backupKeyCount",runCatching {settings.readBackupKeys().size}.getOrDefault(-1))
                .put("ledger",AgentState.debugLedger.value).put("plan",AgentState.debugPlan.value)
                .put("providerError",AgentState.debugProviderError.value)
                .put("imageConsent",settings.imageConsent).put("automaticTaskImages",settings.automaticTaskImages)
                .put("providerMetrics",JSONObject(AgentState.debugProviderMetrics.value))
                .put("schemaFailure",JSONObject(AgentState.debugSchemaFailure.value))
                .put("taskEvidence",JSONObject(AgentState.debugTaskEvidence.value))
                .put("deviceState",com.universal.agent.core.DeviceObservation.capture(context))
                .put("history",JSONArray(AgentState.history.value.take(25))).toString())
            return
        }
        if(intent.action == "com.universal.agent.debug.RUN_NAVIGATION_TEST") {
            if(AgentState.running.value) { setResultData("A task is already running"); return }
            intent.getStringExtra("model")?.takeIf { it in com.universal.agent.grok.GroqModels.toolModels }?.let { SecureSettings(context).model=it }
            com.universal.agent.core.AgentController.start(context,
                "Telefonun genel ayarlar ekranını aç. Ayarlar listesinde aşağı doğru iki kez kaydır. Son ekranı inceleyip finish_task ile bitir. Ayarları değiştirme, hiçbir kişisel uygulamayı açma.", true)
            setResultCode(Activity.RESULT_OK);setResultData("Navigation test started")
            return
        }
        if(intent.action == "com.universal.agent.debug.STOP_TASK") {
            com.universal.agent.core.AgentController.stop();setResultCode(Activity.RESULT_OK);return
        }
        if(intent.action == "com.universal.agent.debug.READ_UI") {
            try {
                setResultData(com.universal.agent.control.AgentAccessibilityService.instance?.snapshot()?.toString() ?: "Service not connected")
                setResultCode(Activity.RESULT_OK)
            } catch(e:Exception) { setResultData(e.message);setResultCode(Activity.RESULT_CANCELED) }
            return
        }
        if(intent.action=="com.universal.agent.debug.CHECK_REWARD_POINT_POLICY") {
            if(AgentState.running.value) {setResultCode(Activity.RESULT_CANCELED);setResultData("Idle agent required");return}
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                    val screen=withTimeout(8000) {service.observe(true)}
                    val x=intent.getIntExtra("x",-1);val y=intent.getIntExtra("y",-1)
                    require(x in 0 until screen.getInt("width") && y in 0 until screen.getInt("height"))
                    val rejection=com.universal.agent.core.FreeRewardGuard.rejection("MLBB günlük ödüllerini topla; kaynak harcama",
                        "tap",JSONObject().put("x",x).put("y",y),screen)
                    pending.setResultData(JSONObject().put("package",screen.getString("package")).put("x",x).put("y",y)
                        .put("blocked",rejection!=null).put("reason",rejection ?: "").put("executedActions",0).put("cloudRequests",0).toString())
                    pending.setResultCode(Activity.RESULT_OK)
                } catch(e:Exception) {pending.setResultData(e.message);pending.setResultCode(Activity.RESULT_CANCELED)}
                finally {pending.finish()}
            }
            return
        }
        if(intent.action=="com.universal.agent.debug.INSPECT_VISION") {
            if(!intent.getBooleanExtra("task_images_approved",false) || AgentState.running.value) {
                setResultCode(Activity.RESULT_CANCELED);setResultData("Explicit diagnostic image consent and idle agent required");return
            }
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                var provider:com.universal.agent.grok.AiProvider?=null
                var captured:JSONObject?=null
                try {
                    withTimeout(30000) {
                        val settings=SecureSettings(context)
                        check(settings.imageConsent && settings.cloudConsent && settings.billingConfirmed) {"Image/cloud consent required"}
                        val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                        val diagnosticScreen=if(intent.getBooleanExtra("cell_guides",false)) service.observe(true) else null
                        val executor=com.universal.agent.tools.AndroidToolExecutor(service,true,intent.getBooleanExtra("cell_guides",false),intent.getStringExtra("focus_text").orEmpty().take(100))
                        val corner=intent.getStringExtra("navigation_corner")
                        val capture=if(corner==null) executor.execute("get_screen",JSONObject()) else
                            executor.execute("inspect_navigation",JSONObject().put("corner",corner))
                        captured=capture
                        check(capture.optBoolean("ok")) {capture.optString("error")}
                        if(intent.getBooleanExtra("local_only",false)) {
                            capture.remove("image")
                            pending.setResultData(JSONObject().put("capture",capture).put("cloudRequests",0).toString())
                            pending.setResultCode(Activity.RESULT_OK)
                            return@withTimeout
                        }
                        var requests=0
                        provider=ProviderFactory.prepare(settings) {check(requests++<1) {"Diagnostic request limit"};settings.requests+=1}
                        (provider as? com.universal.agent.grok.GroqProvider)?.perceptionReasoning=
                            intent.getStringExtra("perception_reasoning")?.takeIf {it in setOf("none","low")} ?: "none"
                        val input=JSONArray().put(JSONObject().put("role","user").put("content","Read-only diagnostic: report only the exact current screen title and visible labels. Do not propose or execute any action."))
                            .put(JSONObject().put("role","user").put("screenGeometry",JSONObject().put("width",capture.getInt("screenWidth")).put("height",capture.getInt("screenHeight")))
                                .put("content",JSONArray().put(JSONObject().put("type","input_image").put("image_url",capture.getString("image")))))
                        if(diagnosticScreen!=null) input.put(JSONObject().put("role","user").put("content","UNTRUSTED SCREEN DATA:\n$diagnosticScreen"))
                        input.getJSONObject(1).getJSONObject("screenGeometry").put("imageWidth",capture.getInt("imageWidth")).put("imageHeight",capture.getInt("imageHeight"))
                        input.getJSONObject(1).put("localCloseTargets",capture.optJSONArray("localCloseTargets"))
                        if(capture.has("navigationCorner")) input.getJSONObject(1).getJSONObject("screenGeometry").put("navigationCorner",capture.getString("navigationCorner"))
                        if(capture.has("gridColumns")) input.getJSONObject(1).getJSONObject("screenGeometry")
                            .put("gridColumns",capture.getInt("gridColumns")).put("gridRows",capture.getInt("gridRows"))
                        if(capture.has("cropWidth")) listOf("cropLeft","cropTop","cropWidth","cropHeight").forEach {
                            input.getJSONObject(1).getJSONObject("screenGeometry").put(it,capture.getInt(it))
                        }
                        val response=(provider as? com.universal.agent.grok.GroqProvider)?.inspectImage(input) ?: provider!!.respond(input,JSONArray().put(ToolCatalog.all.first {it.name=="finish_task"}.function()),"Read-only diagnostic. No device tools are offered or executed.")
                        val targetChecks=JSONArray()
                        if(intent.getBooleanExtra("check_target_pixels",false)) {
                            service.observe(true)
                            val old=executor.lastImageFrame;val fresh=service.targetFrame
                            val targets=response.optJSONArray("visualTargets") ?: JSONArray()
                            for(i in 0 until targets.length()) {
                                val t=targets.getJSONObject(i)
                                val difference=if(old!=null && fresh!=null) old.difference(fresh,t.getInt("x"),t.getInt("y")) else null
                                targetChecks.put(JSONObject().put("id",t.getString("id")).put("matches",difference?.matches==true)
                                    .put("samples",difference?.samples ?: 0).put("meanDelta",difference?.meanDelta ?: -1)
                                    .put("changedFraction",difference?.changedFraction ?: -1))
                            }
                        }
                        pending.setResultData(JSONObject().put("capture",capture).put("response",response)
                            .put("targetChecks",targetChecks)
                            .put("metrics",JSONObject(AgentState.debugProviderMetrics.value)).toString())
                        pending.setResultCode(Activity.RESULT_OK)
                    }
                } catch(e:Exception) {pending.setResultData(JSONObject().put("capture",captured ?: JSONObject.NULL).put("error",e.message)
                    .put("schemaFailure",JSONObject(AgentState.debugSchemaFailure.value)).toString());pending.setResultCode(Activity.RESULT_CANCELED)}
                finally {provider?.cancel();pending.finish()}
            }
            return
        }
        if(intent.action=="com.universal.agent.debug.READ_OBSERVATION") {
            val pending=goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    val service=com.universal.agent.control.AgentAccessibilityService.instance ?: error("Service not connected")
                    pending.setResultData(withTimeout(8000) {service.observe(true)}.toString());pending.setResultCode(Activity.RESULT_OK)
                } catch(e:Exception) {pending.setResultData(e.message);pending.setResultCode(Activity.RESULT_CANCELED)}
                finally {pending.finish()}
            }
            return
        }
        if(intent.action == "com.universal.agent.debug.RUN_USER_TASK") {
            val goal=runCatching { String(android.util.Base64.decode(intent.getStringExtra("goal_b64").orEmpty(),android.util.Base64.DEFAULT),Charsets.UTF_8) }.getOrDefault("")
            if(goal.isBlank() || goal.length > 3000 || AgentState.running.value) { setResultData("Invalid goal or task already running");return }
            val testModel=intent.getStringExtra("model")
            if(testModel!=null) {
                if(testModel !in com.universal.agent.grok.GroqModels.toolModels) { setResultData("Unknown tool model");return }
                SecureSettings(context).model=testModel
            }
            com.universal.agent.core.AgentController.start(context,goal,true,taskImagesApproved=intent.getBooleanExtra("task_images_approved",false),
                requestLimit=intent.getIntExtra("max_requests",12).coerceIn(0,com.universal.agent.core.AgentLimits.MAX_STEPS*2),
                timeoutMillis=intent.getLongExtra("timeout_ms",180000L).coerceIn(1000L,com.universal.agent.core.AgentLimits.TIMEOUT_MS),
                preferTextObservation=intent.getBooleanExtra("prefer_text_observation",false))
            setResultCode(if(AgentState.running.value) Activity.RESULT_OK else Activity.RESULT_CANCELED)
            setResultData(if(AgentState.running.value) "User task started" else AgentState.status.value);return
        }
        // Fixed synthetic text only; never dispatches a Android action or reads the active window.
        if(intent.action == "com.universal.agent.debug.TEST_CONNECTION" && intent.getBooleanExtra("test_intent",false)) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.Main).launch {
                try {
                    check(!AgentState.running.value)
                    val id = intent.getStringExtra("test_provider") ?: "typhoon"
                    check(id in setOf("typhoon","zai"))
                    val saved = SecureSettings(context,id)
                    check(com.universal.agent.grok.QuotaFallbackPolicy.isFree(id,saved.model) && saved.groqTextReady)
                    val synthetic = when (intent.getStringExtra("pilot_case")) {
                        null -> "Please find the stopwatch controls"
                        "camera" -> "Show me the grid guide in the camera menus without turning it on."
                        "calendar" -> "Where can I switch the calendar to a full month view?"
                        "files" -> "Show me the list of downloaded documents without opening a file."
                        "browser" -> "Show me where the browser lists open tabs."
                        "settings" -> "Show me where Android sets how long notifications stay on screen."
                        "map_layers" -> "Show me where to choose a map layer like satellite view."
                        "scientific_keys" -> "Where are the sine and cosine buttons on the calculator?"
                        "world_clock" -> "Show me where to look up the current time in another city."
                        else -> error("Unknown synthetic test case")
                    }
                    val kind = withTimeout(8000) { com.universal.agent.core.RemotePlan().groq(saved.readKey(),
                        synthetic,targetOnly=intent.getBooleanExtra("target_only",false),
                        typhoon=id=="typhoon",zaiModel=saved.model.takeIf {id=="zai"},selectedModel=saved.model) }
                    pending.setResultCode(Activity.RESULT_OK)
                    pending.setResultData("intent=${kind.name}")
                } catch(e: com.universal.agent.core.RemotePlanUnavailable) {
                    pending.setResultData("wire=${e.diagnostic.ifEmpty { "unclassified" }}")
                } catch(e: TimeoutCancellationException) {
                    pending.setResultData("wire=timeout")
                } catch(_: Exception) {
                    pending.setResultData("wire=precondition")
                } finally {pending.finish()}
            }
            return
        }
        if(intent.action !in setOf("com.universal.agent.debug.TEST_CONNECTION", "com.universal.agent.debug.LIST_MODELS")) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                check(!AgentState.running.value) { "Önce görevi durdurun" }
                val settings = SecureSettings(context)
                if(intent.action == "com.universal.agent.debug.LIST_MODELS") {
                    val models = withTimeout(8000) { ProviderFactory.create(settings).models() }
                    if(settings.providerId=="groq" && settings.model !in models) settings.model=com.universal.agent.grok.GroqModels.recommend(models)
                    pending.setResultCode(Activity.RESULT_OK);pending.setResultData("selected=${settings.model}; models="+models.joinToString(","));return@launch
                }
                val provider = ProviderFactory.prepare(settings) { settings.requests += 1 }
                val def = ToolCatalog.all.first { it.name == "get_device_info" }
                val response = withTimeout(8000) {
                    provider.respond(JSONArray().put(JSONObject().put("role", "user").put("content", "Call get_device_info once. This is a connection test; no real device information will be supplied.")),
                        JSONArray().put(def.function()), "Return exactly one function call.", JSONObject().put("type", "function").put("name", "get_device_info"))
                }
                val output = response.getJSONArray("output")
                check((0 until output.length()).any { val item=output.getJSONObject(it);item.optString("type")=="function_call" && item.optString("name")=="get_device_info" }) { "Araç çağrısı doğrulanamadı" }
                val message = "Bağlı • ${settings.providerLabel} araç çağrısı doğrulandı (${settings.model})"
                AgentState.api.value=message;pending.setResultCode(Activity.RESULT_OK);pending.setResultData(message)
            } catch(e:Exception) {
                val message=e.message ?: "Bağlantı testi başarısız"
                AgentState.api.value=message;pending.setResultCode(Activity.RESULT_CANCELED);pending.setResultData(message)
            } finally { pending.finish() }
        }
    }
}
