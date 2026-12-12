package com.universal.agent.ui

import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.core.RemotePlan
import java.util.Locale

/** Select a capability, never grant permission to send data or perform an action. */
internal object TaskRouting {
    enum class Route { DEVICE, TEXT_PLAN, SCOPED_APP, UNAVAILABLE }

    // Only the planner's small vocabulary can be useful without an app or screen.
    private val phoneTopic = Regex("""\b(?:ayar|ekran|erişilebilir|wi-?fi|kablosuz|bağlantı|internet|bluetooth|mavi diş|depo|disk|alan|hafıza|bellek|uygulama|ses|bildirim sesi|zil|ana (?:sayfa|menü)|başlangıç|chrome|tarayıcı|sekme|settings|display|accessibility|wireless|storage|space|memory|apps?|sound|home|browser|tab)\p{L}*\b""")
    private val needsApp = Regex("""\b(?:değiştir|yükselt|azalt|art[ıi]r|büyüt|küçült|kapat|etkinleştir|devre dışı|ayarla(?:yabil|yıver)?|ara|bul|oku|özetle|yaz|izle|oynat|indir|düzenle|change|increase|decrease|disable|enable|search|find|read|summarize|write|play|download)\b|\p{L}['’](?:da|de|ta|te)\b""")

    fun choose(command: String, plannerReady: Boolean, agentReady: Boolean): Route {
        if (LocalTaskPlanner.supports(command)) return Route.DEVICE
        val goal = command.lowercase(Locale.forLanguageTag("tr"))
        if (phoneTopic.containsMatchIn(goal) && !needsApp.containsMatchIn(goal) && RemotePlan.eligible(command)) {
            if (plannerReady) return Route.TEXT_PLAN
        }
        return if (agentReady) Route.SCOPED_APP else Route.UNAVAILABLE
    }
}
