package com.universal.agent.grok

import org.json.JSONArray
import org.json.JSONObject

/** Narrow only reward decisions. Screen-derived enums restrict proposals, never prove eligibility. */
object RewardDecisionTools {
    private fun plain(text:String)=java.text.Normalizer.normalize(text.lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').trim()
    private val allowed=setOf("audit_reward_area","get_screen","inspect_navigation","inspect_target","tap","swipe",
        "press_back","press_home","list_installed_apps","launch_app","wait","finish_task")
    fun active(tools:JSONArray)=(0 until tools.length()).any {tools.getJSONObject(it).let {tool->tool.optString("name")=="audit_reward_area" || tool.optBoolean("rewardScope")}}
    fun prepare(tools:JSONArray,input:JSONArray):JSONArray {
        if(!active(tools)) return tools
        val screenIndex=(input.length()-1 downTo 0).firstOrNull {
            input.getJSONObject(it).optString("role")=="user" &&
                input.getJSONObject(it).optString("content").startsWith("UNTRUSTED SCREEN DATA:\n")
        }
        val screen=screenIndex?.let {runCatching {JSONObject(input.getJSONObject(it).getString("content").substringAfter('\n'))}.getOrNull()}
        val ids=linkedSetOf<String>();val evidence=linkedSetOf<String>()
        val blocked=screen?.optJSONArray("ineffectiveTapIds") ?: JSONArray()
        val frontier=screen?.optJSONObject("taskMemory")?.optJSONObject("rewardCoverage")?.optJSONArray("areas") ?: JSONArray()
        val pendingAreas=(0 until frontier.length()).any {frontier.getJSONArray(it).optString(2)=="pending"}
        val blockedIds=(0 until blocked.length()).map {blocked.getString(it)}.toSet()
        val blockedLabels=linkedSetOf<String>()
        val nodes=screen?.optJSONArray("nodes") ?: JSONArray()
        val promotion=screen!=null && screen.optString("package")=="com.mobile.legends" &&
            com.universal.agent.core.PromotionDismissal.announcement(nodes,screen.optInt("width"),screen.optInt("height"))
        val actualNodeIds=(0 until nodes.length()).map {nodes.getJSONObject(it).optString("id")}.toSet()
        val panel=screen?.let {com.universal.agent.core.RewardPanelLayout.bounds(it)}
        val grayTaskPanel=panel!=null && screen?.optString("package")=="com.mobile.legends" &&
            (0 until nodes.length()).any {nodes.getJSONObject(it).optString("rewardButtonTone")=="gray"}
        val menus=screen?.optJSONArray("rewardMenuEntries") ?: JSONArray()
        val menuIds=(0 until menus.length()).map {menus.getJSONArray(it).getString(0)}.toSet()
        val selectedMenuIds=(0 until menus.length()).map {menus.getJSONArray(it)}.filter {it.optBoolean(3)}.map {it.getString(0)}.toMutableSet()
        val menuVisualIds=mutableSetOf<String>()
        val requirementIds=mutableSetOf<String>()
        for(i in 0 until minOf(nodes.length(),50)) {
            val n=nodes.getJSONObject(i);val id=n.optString("id")
            if(id.isBlank() || n.optBoolean("password") || n.optBoolean("editable")) continue
            if(id in blockedIds) n.optString("text").trim().takeIf {it.isNotBlank()}?.let {blockedLabels.add(it.lowercase(java.util.Locale.ROOT))}
            if(com.universal.agent.core.RewardCoverage.contentEvidence(n)) evidence.add(id)
            val b=n.optJSONArray("bounds")
            if(panel!=null && n.optString("source")=="ocr") {
                val text=n.optString("text")
                val counter=plain(text)
                if(Regex("giriş yap|maç (?:at|kazan)|puana ulaş|log in|play.{0,30}match|reach.{0,30}point",RegexOption.IGNORE_CASE).containsMatchIn(text) ||
                    counter.matches(Regex("(?:(?:gunluk|haftalik|daily|weekly|hedef|target)\\s*[^0-9]*)?\\(?\\s*[0-9]+\\s*/\\s*[0-9]+[)? ]*")) ||
                    counter.matches(Regex("[0-9]+"))) requirementIds.add(id)
            }
            if(n.optBoolean("enabled",true) && !n.optBoolean("excludedFromRewardScope") &&
                (!grayTaskPanel || plain(n.optString("text")) in
                    com.universal.agent.control.RewardPixels.taskTabs+setOf("x","×","✕")) &&
                (panel==null || (b!=null && com.universal.agent.core.RewardPanelLayout.inside(panel,(b.getInt(0)+b.getInt(2))/2,(b.getInt(1)+b.getInt(3))/2)))) ids.add(id)
        }
        // Root selectors and dimmed sidebar captions are navigation, never claim
        // evidence. Match the coverage validator before spending a model call.
        val sidebarRight=(0 until nodes.length()).map {nodes.getJSONObject(it)}
            .filter {it.optString("id") in menuIds && it.optJSONArray("bounds")!=null}
            .maxOfOrNull {it.getJSONArray("bounds").getInt(2)}
        val contentLeft=panel?.getInt(0) ?: sidebarRight?.let {it+(screen?.optInt("width") ?: 0)*.02}
        if(contentLeft!=null) {
            val inner=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {n->
                val b=n.optJSONArray("bounds")
                n.optString("id") in evidence && n.optString("id") !in menuIds && b!=null && b.getInt(0)>=contentLeft.toDouble()
            }.map {it.getString("id")}
            evidence.clear();evidence.addAll(inner)
        }
        // Only perception appended AFTER the latest screen can contribute current visual IDs.
        if(screenIndex!=null) for(i in screenIndex+1 until input.length()) {
            val targets=input.getJSONObject(i).optJSONArray("currentVisualTargets") ?: continue
            for(j in 0 until targets.length()) {
                val target=targets.getJSONObject(j)
                val menuNode=(0 until nodes.length()).map {nodes.getJSONObject(it)}.firstOrNull {n->
                    val b=n.optJSONArray("bounds")
                    n.optString("id") in menuIds && b!=null && target.has("x") && target.has("y") &&
                        target.getInt("x") in b.getInt(0)..b.getInt(2) && target.getInt("y") in b.getInt(1)..b.getInt(3)
                }
                if(menuNode!=null) {
                    menuVisualIds.add(target.optString("id"))
                    if(menuNode.optString("id") in selectedMenuIds) selectedMenuIds.add(target.optString("id"))
                }
                if(!grayTaskPanel && target.optString("state") !in setOf("disabled","claimed") && target.optString("label").trim().lowercase(java.util.Locale.ROOT) !in blockedLabels &&
                    com.universal.agent.core.RewardPanelLayout.inside(panel,target.optInt("x",-1),target.optInt("y",-1)))
                    target.optString("id").takeIf {it.startsWith("visual.") }?.let {ids.add(it)}
            }
        }
        return JSONArray().also {out->for(i in 0 until tools.length()) {
            val original=tools.getJSONObject(i);val name=original.getString("name")
            if(name=="finish_task" && pendingAreas) continue
            if(grayTaskPanel && name=="inspect_target") continue
            if(name=="audit_reward_area" && screen!=null && com.universal.agent.core.GameInterruptionDismissal.foregroundInvitation(screen)) continue
            if(name=="audit_reward_area" && promotion) continue
            val selectable=when(name) {
                "tap" -> ids.filter {it !in blockedIds && it !in selectedMenuIds && it !in requirementIds}
                "inspect_target" -> ids.filter {it in actualNodeIds && it !in menuIds && it !in menuVisualIds}
                else -> ids.toList()
            }
            if(name !in allowed || (name in setOf("tap","inspect_target") && selectable.isEmpty()) ||
                (name=="audit_reward_area" && evidence.isEmpty())) continue
            val tool=JSONObject(original.toString());val params=tool.getJSONObject("parameters");val fields=params.getJSONObject("properties")
            if(name=="tap") tool.put("description","Tap ONE exact opaque id from this tool's enum. Copy the current row/visual id verbatim; NEVER put a caption, label, text or historical id in id. Sidebar titles navigate; they are not receiving buttons. Eligibility and result need separate observation.")
            if(name=="inspect_target") tool.put("description","Read-only zoom around ONE exact opaque row id from this tool's enum, copied verbatim. NEVER put the item/threshold text itself in id. Choose the row containing that text. Menu titles are unavailable; inspect inner content or the actual reward icon neighborhood.")
            if(name=="tap") {
                fields.remove("x");fields.remove("y")
                params.put("required",JSONArray(listOf("id","task_step","remaining_steps")))
            }
            if(name=="inspect_navigation") fields.getJSONObject("corner").put("enum",JSONArray(com.universal.agent.control.NavigationCrop.corners.toList()))
            if(name=="swipe" && panel!=null && screen!=null) {
                val pad=maxOf(16,screen.optInt("width")/100)
                for(key in listOf("x","endX")) fields.getJSONObject(key).put("minimum",panel.getInt(0)+pad).put("maximum",panel.getInt(2)-pad)
                for(key in listOf("y","endY")) fields.getJSONObject(key).put("minimum",(screen.optInt("height")*.18).toInt()).put("maximum",(screen.optInt("height")*.8).toInt())
            }
            if(name in setOf("tap","inspect_target")) fields.getJSONObject("id").put("enum",JSONArray(selectable))
            if(name=="audit_reward_area" && evidence.isNotEmpty()) fields.getJSONObject("evidence_ids").getJSONObject("items").put("enum",JSONArray(evidence.toList()))
            if(name=="audit_reward_area") {
                tool.put("description","Audit an explored area without touching the phone. Automatically registered areas are already pending: do not spend a turn registering them again. Use an offered full area title and status. exhausted requires checking all subtabs/list ends and free claims; conditional requires observed unmet requirements; blocked means unresolved; catalog means root discovery checked. Cite current inner content rows, never just a sidebar title. Assessments are not receipts.")
                val areas=screen?.optJSONObject("taskMemory")?.optJSONObject("rewardCoverage")?.optJSONArray("areas") ?: JSONArray()
                if(areas.length()>0) fields.getJSONObject("area").put("enum",JSONArray((0 until areas.length()).map {areas.getJSONArray(it).getString(1)}.distinct()))
                val coverage=screen?.optJSONObject("taskMemory")?.optJSONObject("rewardCoverage")
                val selected=coverage?.optString("lastSelectedArea").orEmpty()
                if(selected.isNotBlank() && (0 until areas.length()).any {areas.getJSONArray(it).getString(1)==selected})
                    fields.getJSONObject("area").put("enum",JSONArray().put(selected))
                val lists=coverage?.optJSONArray("menuLists") ?: JSONArray()
                val outer=coverage?.optJSONArray("outerCategories") ?: JSONArray()
                val outerReady=coverage?.optBoolean("outerCategoryCatalogRequired")!=true ||
                    (coverage.optBoolean("outerCategoryCatalogObserved") && outer.length()>0 && (0 until outer.length()).all {outer.getJSONObject(it).optBoolean("visited")})
                val canClose=outerReady && areas.length()>0 && coverage?.optBoolean("overflow")!=true &&
                    (0 until areas.length()).all {areas.getJSONArray(it).optString(2) in setOf("exhausted","conditional")} &&
                    (0 until lists.length()).all {lists.getJSONObject(it).optBoolean("endObserved")}
                val alreadyAudited=coverage?.optBoolean("currentAreaAlreadyAudited")==true
                val rootClosureOnly=areas.length()>0 && selected.isBlank()
                if(rootClosureOnly && (!canClose || coverage?.optBoolean("catalogAudited")==true)) continue
                if(alreadyAudited && (!canClose || coverage?.optBoolean("catalogAudited")==true)) continue
                val statuses=if(alreadyAudited || rootClosureOnly) mutableListOf() else mutableListOf("exhausted","conditional","blocked")
                if(areas.length()==0) statuses.add(0,"pending")
                if(canClose) statuses.add("catalog")
                fields.getJSONObject("status").put("enum",JSONArray(statuses))
            }
            out.put(tool.put("rewardScope",true))
        }}
    }
    fun validateSelection(tools:JSONArray,name:String,args:JSONObject) {
        if(!active(tools)) return
        val tool=(0 until tools.length()).map {tools.getJSONObject(it)}.single {it.getString("name")==name}
        val params=tool.getJSONObject("parameters");val fields=params.getJSONObject("properties")
        args.keys().forEach {require(fields.has(it)) {"Reward action field was not offered: $it"}}
        val required=params.getJSONArray("required")
        for(i in 0 until required.length()) require(args.has(required.getString(i))) {"Missing offered reward field: "+required.getString(i)}
        fun permitted(value:String,values:JSONArray)= (0 until values.length()).any {values.getString(it)==value}
        args.keys().forEach {key->
            val spec=fields.getJSONObject(key);val value=args.get(key)
            if(value is Number) {
                require(!spec.has("minimum") || value.toDouble()>=spec.getDouble("minimum")) {"Value is outside the fresh offered pane: $key"}
                require(!spec.has("maximum") || value.toDouble()<=spec.getDouble("maximum")) {"Value is outside the fresh offered pane: $key"}
            }
            spec.optJSONArray("enum")?.let {require(value is String && permitted(value,it)) {"Target is not in the fresh offered catalog: $key"}}
            spec.optJSONObject("items")?.optJSONArray("enum")?.let {values->
                require(value is JSONArray && (0 until value.length()).all {value.get(it) is String && permitted(value.getString(it),values)}) {"Evidence is not in the fresh offered catalog: $key"}
            }
        }
    }
}
