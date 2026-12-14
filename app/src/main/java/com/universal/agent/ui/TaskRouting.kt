package com.universal.agent.ui

import com.universal.agent.core.LocalTaskPlanner
import com.universal.agent.core.LightPlan
import com.universal.agent.core.LocalAction
import com.universal.agent.core.RemotePlan
import com.universal.agent.core.OrbitTaskHelp
import java.util.Locale

/** Select a capability, never grant permission to send data or perform an action. */
internal object TaskRouting {
    enum class Route { DEVICE, FONT_HELP, LOCAL_HELP, GROQ_FIRST, PRIVATE_STOP, TEXT_PLAN, SCOPED_APP, FORMAT_REJECTED, UNAVAILABLE }

    // Only the planner's small vocabulary can be useful without an app or screen.
    private val phoneTopic = Regex("""\b(?:ayar|ekran|erişilebilir|wi-?fi|kablosuz|bağlantı|internet|bluetooth|mavi diş|depo|disk|alan|hafıza|bellek|uygulama|ses|bildirim sesi|zil|ana (?:sayfa|menü)|başlangıç|chrome|tarayıcı|sekme|settings|display|accessibility|wireless|storage|space|memory|apps?|sound|home|browser|tab)\p{L}*\b""")
    private val needsApp = Regex("""\b(?:değiştir|yükselt|azalt|art[ıi]r|büyüt|küçült|kapat|etkinleştir|devre dışı|ayarla(?:yabil|yıver)?|ara|bul|oku|özetle|yaz|izle|oynat|indir|düzenle|change|increase|decrease|disable|enable|search|find|read|summarize|write|play|download)\b|\p{L}['’](?:da|de|ta|te)\b""")

    private val appContentRequest = Regex("""\b(?:youtube|spotify|whatsapp|instagram|tiktok|gmail|chrome|tarayıcı|oyun|mail|mesaj|search|find|read|summarize|play|download|ara|oku|özetle|yaz|izle|oynat|indir)\b|\p{L}['’](?:da|de|ta|te)\b""")

    fun choose(command: String, plannerReady: Boolean, agentReady: Boolean, directGroq: Boolean = false,
               groqFirst: Boolean = false): Route {
        val help = OrbitTaskHelp.forCommand(command)
        if (help != null && (!groqFirst || !RemotePlan.eligible(command))) return Route.LOCAL_HELP
        if (groqFirst) {
            // Privacy and invalid list checks precede any disclosure; a local match alone
            // does not bypass Groq for a regular submitted task.
            if (LocalTaskPlanner.supports(command) || !LightPlan.expectsCompleteLocalPlan(command)) {
                if (RemotePlan.eligible(command)) return Route.GROQ_FIRST
                if (LocalAction.asksFontHelp(command)) return Route.FONT_HELP
                if (LocalTaskPlanner.supports(command)) return Route.DEVICE
                return Route.PRIVATE_STOP
            }
            return Route.FORMAT_REJECTED
        }
        if (LocalAction.asksFontHelp(command)) return Route.FONT_HELP
        if (LocalTaskPlanner.supports(command)) return Route.DEVICE
        if (LightPlan.expectsCompleteLocalPlan(command)) return Route.FORMAT_REJECTED
        val goal = command.lowercase(Locale.forLanguageTag("tr"))
        if (plannerReady && RemotePlan.eligible(command)) {
            // The direct planner recognizes intent from the whole sentence, including requests
            // without a settings keyword. It can only return supported suggestions for review.
            val legacySettingsRequest = phoneTopic.containsMatchIn(goal) && !needsApp.containsMatchIn(goal)
            if (legacySettingsRequest || (directGroq && !appContentRequest.containsMatchIn(goal))) {
                return Route.TEXT_PLAN
            }
        }
        return if (agentReady) Route.SCOPED_APP else Route.UNAVAILABLE
    }
}
