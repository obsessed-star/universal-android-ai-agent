package com.universal.agent.control

import com.universal.agent.routine.fold
import com.universal.agent.routine.rows
import org.json.JSONArray
import org.json.JSONObject

/** Observed Bang Bang Card reward. Coordinates are bounded by a verified local layout, never blind taps. */
internal object BangBangCard {
    const val ENTRY="shape.bang-bang-card-entry"
    private const val STAGE="bangBangCardStage"
    private const val ROLE="bangBangCardRole"
    private val prompts=setOf("karti cevirmek icin dokun", "kalite yukseltildi")
    private fun label(n:JSONObject)=fold(n.optString("text")).trimEnd('!','.',' ')
    private fun local(s:JSONObject)=s.optString("package")=="com.mobile.legends" && s.optString("observationMode")=="on-device OCR"
    private fun role(s:JSONObject,r:String)=s.rows().singleOrNull {it.optString(ROLE)==r && it.optString("id").isNotBlank()}
    fun target(s:JSONObject):JSONObject? {
        if(!local(s) || s.rows().any {it.optBoolean("editable") || it.optBoolean("password") || it.optBoolean("modal") ||
            Regex("\\b(satin al|buy|purchase|odeme|payment|elmas harca|spend diamonds)\\b").containsMatchIn(label(it))}) return null
        return when {
            receipt(s) -> role(s,"continue")
            stage(s) in 0..3 -> role(s,"flip")
            else -> role(s,"entry")?.takeIf {it.opt("attentionBadge")==true}
        }
    }
    fun kind(n:JSONObject)=n.optString(ROLE)
    fun stage(s:JSONObject)=role(s,"flip")?.optInt(STAGE,-1) ?: -1
    fun receipt(s:JSONObject)=local(s) && role(s,"continue")!=null &&
        s.rows().any {label(it)=="tebrikler! bu odulu kazandin"}
    fun progress(before:JSONObject,after:JSONObject,n:JSONObject)=when(kind(n)) {
        "entry" -> stage(after)==0
        "flip" -> stage(before).let {it in 0..3 && if(it==3) receipt(after) else stage(after)==it+1}
        "continue" -> receipt(before) && (stage(after)==0 ||
            (local(after) && after.rows().any {it.optString("rewardLobbyRoute")=="Etkinlikler"} &&
                after.rows().any {it.optString("rewardLobbyRoute")=="Mağaza"}))
        else -> false
    }
    fun annotate(w:Int,h:Int,p:IntArray,nodes:JSONArray) {
        if(w<=0 || h<=0 || w.toDouble()/h !in 2.17..2.24 || p.size!=w*h) return
        val rows=(0 until nodes.length()).mapNotNull(nodes::optJSONObject)
        fun loc(n:JSONObject,x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>):Boolean {
            val b=n.optJSONArray("bounds") ?: return false
            return n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") && b.length()==4 &&
                (b.optInt(0)+b.optInt(2))/(2.0*w) in x && (b.optInt(1)+b.optInt(3))/(2.0*h) in y
        }
        fun region(x:Int,y:Int,dx:Int,dy:Int,pred:(Int,Int,Int)->Boolean):Boolean {
            var hit=0;var n=0
            for(b in -dy..dy step 2) for(a in -dx..dx step 2){
                val c=p[((y+b)*h/1216)*w+(x+a)*w/2688];n++
                if(pred(c shr 16 and 255,c shr 8 and 255,c and 255)) hit++
            }
            return hit*2>n
        }
        fun shape(id:String,x:Int,y:Int,rx:Int,ry:Int)=JSONObject().put("id",id).put("actionId",id)
            .put("source","local-shape").put("clickable",true).put("bounds",JSONArray(
                listOf((x-rx)*w/2688,(y-ry)*h/1216,(x+rx)*w/2688,(y+ry)*h/1216)))
        val event=rows.singleOrNull { fold(it.optString("rewardLobbyRoute"))=="etkinlikler" && loc(it,.04.. .08,.50.. .55) }
        val shop=rows.singleOrNull { fold(it.optString("rewardLobbyRoute"))=="magaza" && loc(it,.04.. .08,.39.. .44) }
        if(event!=null && shop!=null &&
            region(139,779,10,2){r,g,b->g>150 && b>170 && g-r>65} &&
            region(184,779,10,2){r,g,b->b>55 && b>r+35} &&
            region(202,682,11,8){r,g,b->r>145 && r>g+60 && r>b+45}) {
            nodes.put(shape(ENTRY,162,732,24,22).put(ROLE,"entry").put("attentionBadge",true))
            return
        }
        if(rows.count { label(it)=="tebrikler! bu odulu kazandin" && loc(it,.38.. .62,.10.. .19) }==1 &&
            rows.any { label(it).contains("bang bang karti") && loc(it,.40.. .60,.48.. .65) } &&
            rows.count { label(it)=="git" && loc(it,.54.. .62,.87.. .95) }==1) {
            rows.singleOrNull { label(it)=="devam" && loc(it,.38.. .46,.87.. .95) }?.put(ROLE,"continue")
            return
        }
        if(rows.count {label(it) in prompts && loc(it,.40.. .60,.12.. .19)}!=1) return
        val flags=listOf(1150,1280,1409,1538).map {x ->
            region(x,1044,8,4){r,g,b->g>179 && b>215 && g-r>36}
        }
        val stage=flags.count {it}
        if(stage>3 || flags!=List(4){it<stage}) return
        val centers=when(stage){0->listOf(688,1125,1563,1999);1->listOf(1125,1563,1999);2->listOf(1344,1782);else->listOf(1563)}
        fun silver(x:Int,y:Int)=region(x,y,24,12){r,g,b->r>190 && g>190 && b>190 && kotlin.math.abs(r-b)<21}
        if(centers.any {!silver(it,425) || !silver(it,675)}) return
        val x=centers.first()
        nodes.put(shape("shape.bang-bang-card-flip-$stage",x,535,25,25).put(ROLE,"flip").put(STAGE,stage))
    }
}
