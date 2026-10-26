package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** One-shot visible task navigation, never a claim, combat action, coordinate or recorded route. */
class LocalRewardNavigation {
    private val attempted=linkedSetOf<String>()
    private val catalogReturns=linkedSetOf<String>()
    private fun window(screen:JSONObject)=screen.optString("package")+"/"+screen.optInt("windowId")
    fun needsCatalogReturn(goal:String,screen:JSONObject,coverage:JSONObject):Boolean =
        TaskMemory.requiresRewardCoverage(goal) && (coverage.optJSONArray("areas")?.length() ?: 0)==0 &&
            window(screen) !in catalogReturns && RewardPanelLayout.bounds(screen)!=null &&
            !GameInterruptionDismissal.foregroundInvitation(screen) && FreeRewardGuard.restrictedScene(goal,screen)==null
    fun markCatalogReturned(screen:JSONObject) {catalogReturns.add(window(screen))}
    private fun fold(s:String)=java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').replace(Regex("\\s+")," ").trim()
    private fun identity(node:JSONObject,screen:JSONObject,coverage:JSONObject):String {
        val caption=fold(node.optString("text"))
        val route=if(listOf("gorevler","tasks","quests","missions").any {oneOcrError(caption,it)}) "@tasks" else caption
        val area=if(caption in rootMenus) "@root" else fold(coverage.optString("lastSelectedArea"))
        return screen.optString("package")+"/"+screen.optInt("windowId")+"/"+area+"/"+route
    }
    private fun oneOcrError(a:String,b:String):Boolean {
        if(kotlin.math.abs(a.length-b.length)>1) return false
        if(a.length==b.length) return a.indices.count {a[it]!=b[it]}<=1
        val shorter=if(a.length<b.length) a else b;val longer=if(a.length<b.length) b else a
        return longer.indices.any {longer.removeRange(it,it+1)==shorter}
    }
    fun candidate(goal:String,screen:JSONObject,coverage:JSONObject):JSONObject? {
        if(!TaskMemory.requiresRewardReceipt(goal) || attempted.size>=64 || FreeRewardGuard.restrictedScene(goal,screen)!=null ||
            GameInterruptionDismissal.foregroundInvitation(screen)) return null
        val pkg=screen.optString("package")
        if(pkg.isBlank() || pkg=="com.universal.agent" || pkg.startsWith("com.android.")) return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        if(nodes.any {Regex("emin misiniz|onayla|confirm|satın al|purchase|ödül ön.?izle|reward preview|tebrikler",RegexOption.IGNORE_CASE).containsMatchIn(it.optString("text"))}) return null
        val menu=RewardMenuCatalog.entries(screen)
        val edge=menu.maxOfOrNull {it.getJSONArray("bounds").getInt(2)}
        val selected=coverage.optString("lastSelectedArea")
        val routes=nodes.filter {n->
            val text=fold(n.optString("text"));val b=n.optJSONArray("bounds")
            val tasks=text in setOf("gorevler","tasks","quests","missions","gunluk gorevler","daily tasks") ||
                (menu.size>=3 && text.length>=5 && listOf("gorevler","tasks","quests","missions").any {oneOcrError(text,it)})
            val enter=text in setOf("git","go","enter") && selected.isNotBlank() &&
                (fold(selected).contains("ucretsiz") || fold(selected).contains("free"))
            (tasks || enter) && b!=null && (edge==null || b.getInt(0)>edge+screen.optInt("width")*.02) &&
                n.optBoolean("enabled",true) && !n.optBoolean("selected") && !n.optBoolean("checked") &&
                !n.optBoolean("excludedFromRewardScope") && !n.optBoolean("focusedLocalText") &&
                n.optString("id").isNotBlank() && identity(n,screen,coverage) !in attempted &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null
        }
        // Multiple inner tabs/routes need a planner, never choose one arbitrarily.
        if(routes.size>1) return null
        if(routes.size==1) return JSONObject().put("id",routes.single().getString("id"))
        if(RewardPanelLayout.bounds(screen)!=null) return null
        val areas=coverage.optJSONArray("areas") ?: JSONArray()
        fun status(label:String)=(0 until areas.length()).map {areas.getJSONArray(it)}
            .singleOrNull {fold(it.getString(1))==fold(label)}?.optString(2) ?: "pending"
        val current=menu.firstOrNull {fold(it.optString("text"))==fold(selected)}
        if(menu.isNotEmpty()) {
            if(current!=null && status(selected)=="pending") return null
            val next=menu.firstOrNull {n->status(n.getString("text"))=="pending" && identity(n,screen,coverage) !in attempted &&
                FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null}
            return next?.let {JSONObject().put("id",it.getString("id"))}
        }
        for(caption in rootMenus) {
            val candidates=nodes.filter {n->fold(n.optString("text"))==caption && n.optBoolean("enabled",true) && !n.optBoolean("selected") &&
                !n.optBoolean("checked") && !n.optBoolean("excludedFromRewardScope") && !n.optBoolean("focusedLocalText") &&
                n.optJSONArray("bounds")!=null && n.optString("id").isNotBlank() && status(n.getString("text"))=="pending" &&
                identity(n,screen,coverage) !in attempted && FreeRewardGuard.rejection(goal,"tap",JSONObject().put("id",n.getString("id")),screen)==null}
            if(candidates.size==1) return JSONObject().put("id",candidates.single().getString("id"))
        }
        return null
    }
    fun record(name:String,args:JSONObject,screen:JSONObject,coverage:JSONObject) {
        if(name!="tap") return
        val nodes=screen.optJSONArray("nodes") ?: return
        val node=(0 until nodes.length()).map {nodes.getJSONObject(it)}.singleOrNull {it.optString("id")==args.optString("id")} ?: return
        attempted.add(identity(node,screen,coverage))
        while(attempted.size>64) attempted.remove(attempted.first())
    }
    companion object {
        private val rootMenus=listOf("etkinlikler","events","gunluk oduller","daily rewards","gunluk gorevler","daily tasks","gelen kutusu","inbox","posta","mail","magaza","shop")
    }
}
