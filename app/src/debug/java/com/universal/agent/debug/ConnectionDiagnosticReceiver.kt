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
        if(intent.action == "com.universal.agent.debug.CONTROL_STATUS") {
            val enabled=android.provider.Settings.Secure.getString(context.contentResolver,android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().contains("com.universal.agent/")
            setResultCode(Activity.RESULT_OK)
            setResultData("enabled=$enabled; connected=${com.universal.agent.control.AgentAccessibilityService.instance!=null}; running=${AgentState.running.value}")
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
                check(settings.requests < 40) { "Yerel istek sınırı doldu" }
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
