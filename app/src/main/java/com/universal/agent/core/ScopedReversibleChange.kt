package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Cross-app authority for one reversible change. The model chooses each current native action. */
internal object ScopedReversibleChange {
    enum class Effect(val labels: Set<String>, val inverse: Set<String>) {
        MUTE(setOf("mute","mute notifications","sessize al","bildirimleri sessize al"),
            setOf("unmute","unmute notifications","sesi ac","sessizden cikar")),
        UNMUTE(MUTE.inverse,MUTE.labels),
        ARCHIVE(setOf("archive","arsivle"),setOf("unarchive","move out of archive","arsivden cikar")),
        UNARCHIVE(ARCHIVE.inverse,ARCHIVE.labels),
        PIN(setOf("pin","pin chat","sabitle","sohbeti sabitle"),setOf("unpin","unpin chat","sabitlemeyi kaldir")),
        UNPIN(PIN.inverse,PIN.labels),
        FAVORITE(setOf("add to favorites","add to favourites","star","favorilere ekle","yildizla"),
            setOf("remove from favorites","remove from favourites","unstar","favorilerden cikar","yildizi kaldir")),
        UNFAVORITE(FAVORITE.inverse,FAVORITE.labels)
    }

    data class Request(val app: String, val item: String, val effect: Effect)
    private val app = """([\p{L}\p{M}\p{N} ._\-]{1,60}?)"""
    private val item = """["“]([^"”\r\n]{1,100})["”]"""
    private val en = Regex("""(?iu)^(?:please )?in $app,\s*([\p{L}\p{M} ]{2,32})\s+$item[.!]?$""")
    private val tr = Regex("""(?iu)^(?:lütfen )?$app(?:\s+içinde|['’](?:da|de|ta|te))\s+$item(?:\s+(?:öğesini|sohbetini|konuşmasını))?\s+([\p{L}\p{M} ]{2,32})[.!]?$""")
    private val navigation=setOf("search","search messages","more options","details","conversation details",
        "info","menu","open menu","ara","daha fazla secenek","ayrintilar","bilgi","menuyu ac")
    private val identityIds=setOf("title","toolbar_title","item_title","conversation_name","conversation_title",
        "contact_name","contact_title","peer_name","chat_title","entity_title","thread_title")
    private val surfaceIds=identityIds-setOf("item_title","conversation_name")

    private fun normalize(text:String)=Normalizer.normalize(text.lowercase(Locale.ROOT),Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i').trim()

    fun parse(command:String):Request? {
        if (command.length>220 || command.any(Char::isISOControl)) return null
        val trResult=tr.matchEntire(command.trim())
        val m=trResult ?: en.matchEntire(command.trim()) ?: return null
        val cleanApp=m.groupValues[1].trim()
        val cleanItem=m.groupValues[if(trResult!=null) 2 else 3].trim()
        val verb=normalize(m.groupValues[if(trResult!=null) 3 else 2])
        val operation=Effect.entries.singleOrNull { verb in it.labels } ?: return null
        if (cleanItem.isBlank() || normalize(cleanItem) in setOf("everything","everyone","all","hepsi","tumu","herkes")) return null
        return Request(cleanApp,cleanItem,operation)
    }

    private fun rows(screen:JSONObject,pkg:String):List<JSONObject> {
        if (screen.optString("package") != pkg) return emptyList()
        val nodes=screen.optJSONArray("nodes") ?: return emptyList()
        return (0 until nodes.length()).mapNotNull(nodes::optJSONObject).filter {
            it.optString("source").isBlank() && !it.optBoolean("password")
        }
    }
    private fun label(row:JSONObject)=normalize(row.optString("text").ifBlank { row.optString("description") })
    private fun exact(row:JSONObject,pkg:String,request:Request,ids:Set<String>) =
        row.optString("viewId").startsWith("$pkg:id/") &&
            row.optString("viewId").substringAfterLast('/') in ids && label(row)==normalize(request.item)
    private fun exactSurface(nodes:List<JSONObject>,pkg:String,request:Request) =
        nodes.count { exact(it,pkg,request,surfaceIds) }==1
    private fun actionNode(row:JSONObject,nodes:List<JSONObject>) =
        nodes.singleOrNull { it.optString("id")==row.optString("actionId").ifBlank { row.optString("id") } }
    private fun exactAction(row:JSONObject,nodes:List<JSONObject>,labels:Set<String>) =
        label(row) in labels && row.optBoolean("enabled") && actionNode(row,nodes)?.let {
            it.optBoolean("clickable") && it.optBoolean("enabled") && label(it) in labels
        }==true
    private fun offers(row:JSONObject,nodes:List<JSONObject>,pkg:String,request:Request):Boolean {
        if(row.optBoolean("editable")) return ScopedSearchCommand.allowedField(pkg,row.optString("viewId"))
        return label(row) in navigation ||
            (exact(row,pkg,request,identityIds) && nodes.count { exact(it,pkg,request,identityIds) }==1) ||
            (exactSurface(nodes,pkg,request) && exactAction(row,nodes,request.effect.labels))
    }

    fun modelScreen(screen:JSONObject,pkg:String,request:Request):JSONObject {
        val nodes=rows(screen,pkg)
        val controls=JSONArray()
        nodes.filter { offers(it,nodes,pkg,request) }.forEach { row ->
            val safe=JSONObject()
            for (field in listOf("id","actionId","bounds","viewId","enabled","editable","clickable"))
                if (row.has(field)) safe.put(field,row.get(field))
            safe.put("text",if (row.optBoolean("editable")) "Search field" else
                if (exact(row,pkg,request,identityIds)) request.item else row.optString("text").ifBlank { row.optString("description") })
            controls.put(safe)
        }
        return JSONObject().put("package",pkg).put("nodes",controls).put("requestedChangeVerified",verified(screen,pkg,request))
    }

    fun rejection(id:String,before:JSONObject,after:JSONObject,pkg:String,request:Request):String? {
        val oldRows=rows(before,pkg)
        val latest=rows(after,pkg)
        val old=oldRows.singleOrNull { it.optString("id")==id && offers(it,oldRows,pkg,request) }
        val new=latest.singleOrNull { it.optString("id")==id && offers(it,latest,pkg,request) }
        if (old == null || new == null || before.optInt("windowId",-1)<0 ||
            before.optInt("windowId",-1)!=after.optInt("windowId",-1) || label(old)!=label(new) ||
            old.optString("viewId")!=new.optString("viewId") || new.optBoolean("editable"))
            return "Use an offered current control for the exact item and requested change."
        return ScopedAppNavigation.rejection("tap",JSONObject().put("id",id),before,after,
            approvedBlock=label(new) in request.effect.labels)
    }

    fun isMutation(screen:JSONObject,pkg:String,request:Request,id:String):Boolean {
        val nodes=rows(screen,pkg)
        return nodes.any { it.optString("id")==id && exactAction(it,nodes,request.effect.labels) }
    }

    fun verified(screen:JSONObject,pkg:String,request:Request):Boolean {
        val nodes=rows(screen,pkg)
        return exactSurface(nodes,pkg,request) && nodes.any { exactAction(it,nodes,request.effect.inverse) } &&
            nodes.none { exactAction(it,nodes,request.effect.labels) }
    }
}
