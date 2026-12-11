package com.universal.agent.core

import com.universal.agent.control.UiElements
import org.json.JSONArray
import org.json.JSONObject

/** Model-inferred geometry can restrict actions, never authorize or prove an outcome. */
object VisualObservation {
    data class Observation(val text:String,val constraint:JSONObject?,val targets:JSONArray)
    private val roles=setOf("claim","preview","navigate","close","purchase","unknown")
    private val states=setOf("available","claimed","disabled","unknown")
    fun localClose(observation:Observation,candidates:JSONArray?,geometry:JSONObject?):Observation {
        if(geometry?.has("cropWidth")!=true || geometry.optString("navigationCorner")!="top_right") return observation
        // This crop is requested for dismissal, never background friends/toolbars.
        val targets=JSONArray()
        if(candidates?.length()==1) {
        val target=JSONObject(candidates.getJSONObject(0).toString())
        val x=target.getInt("x");val y=target.getInt("y")
        require(target.optString("source")=="local-shape" && target.optString("id").startsWith("visual.local-close.") &&
            target.optString("role")=="close" && target.optBoolean("focused") && target.optDouble("shapeScore")>=0.82 &&
            target.optInt("width")==geometry.optInt("width") && target.optInt("height")==geometry.optInt("height") &&
            x in geometry.optInt("cropLeft") until geometry.optInt("cropLeft")+geometry.optInt("cropWidth") &&
            y in geometry.optInt("cropTop") until geometry.optInt("cropTop")+geometry.optInt("cropHeight")) {"Invalid local X candidate geometry"}
        targets.put(target)
        }
        val catalog=JSONArray((0 until targets.length()).map {targets.getJSONObject(it).let {t->JSONArray(listOf(t.getString("id"),t.getString("label"),t.getString("role"),t.getString("state")))}})
        val text=observation.text.substringBefore("CURRENT INFERRED VISUAL TARGETS")+
            "Only a unique device-local white diagonal-X shape can supply a close target in this navigation crop. Model-guessed close positions were removed. A shape candidate is not proven button semantics or outcome evidence.\n"+
            "CURRENT INFERRED VISUAL TARGETS [id,label,role,state]: $catalog\nUse exact IDs; local-shape targets retain fresh pixel/window validation."
        return Observation(text,observation.constraint,targets)
    }
    fun parse(text:String,geometry:JSONObject?):Observation {
        val data=JSONObject(text)
        val focused=geometry?.has("cropWidth")==true
        if(focused && data.keys().asSequence().toSet()==setOf("controls")) {
            // Focused protocol reports controls only. The crop boundary is device-owned,
            // never an inferred dialog boundary or a missing full-screen field default.
            data.put("description","Locally focused region").put("blockingOverlay",false)
                .put("foregroundBounds",JSONObject().put("left",0).put("top",0)
                    .put("right",geometry!!.getInt("imageWidth")).put("bottom",geometry.getInt("imageHeight")))
        }
        require(data.get("blockingOverlay") is Boolean)
        val description=data.getString("description").trim()
        require(description.isNotBlank() && description.length<=600) {"Görsel başlık açıklaması geçersiz; kısa tutun"}
        val width=geometry?.optInt("width") ?: 0;val height=geometry?.optInt("height") ?: 0
        val imageWidth=geometry?.optInt("imageWidth") ?: 0;val imageHeight=geometry?.optInt("imageHeight") ?: 0
        require(width in 1..20000 && height in 1..20000 && imageWidth in 1..4096 && imageHeight in 1..4096) {"Özgün ekran ve gönderilen görüntü boyutları gerekli"}
        val left=geometry!!.optInt("cropLeft");val top=geometry.optInt("cropTop")
        val cropWidth=geometry.optInt("cropWidth",width);val cropHeight=geometry.optInt("cropHeight",height)
        require(left>=0 && top>=0 && cropWidth>0 && cropHeight>0 && left+cropWidth<=width && top+cropHeight<=height) {"Yakın görüntü ekran sınırları dışında"}
        require(kotlin.math.abs(cropWidth.toDouble()*imageHeight-cropHeight.toDouble()*imageWidth)/(cropWidth.toDouble()*imageHeight)<0.01) {"Görsel hedef ekran yönü/oranı değişti"}
        val b=data.getJSONObject("foregroundBounds")
        val coords=listOf("left","top","right","bottom").map {key->
            val value=b.get(key);require(value is Number && value.toDouble()==value.toInt().toDouble()) {"Görsel sınır tam sayı olmalı"}
            value.toInt().also {require(it in 0..(if(key in setOf("left","right")) imageWidth else imageHeight)) {"Görsel sınır görüntü dışında"}}
        }
        require(coords[0]<coords[2] && coords[1]<coords[3]) {"Görsel pencere sınırları geçersiz"}
        val blocking=data.getBoolean("blockingOverlay")
        val constraint=if(blocking || focused) JSONObject().put("width",width).put("height",height)
            .put("bounds",JSONArray(coords.mapIndexed {i,v->(if(i%2==0) left else top)+v*(if(i%2==0) cropWidth else cropHeight)/(if(i%2==0) imageWidth else imageHeight)})) else null
        val controls=data.getJSONArray("controls")
        require(controls.length()<=6) {"En fazla6 görsel kontrol adayı gerekli"}
        val targets=JSONArray()
        val columns=geometry?.optInt("gridColumns") ?: 0;val rows=geometry?.optInt("gridRows") ?: 0
        val guided=columns>0 || rows>0
        if(guided) require(columns in 1..24 && rows in 1..24) {"Görsel hücre düzeni geçersiz"}
        val hash=Integer.toUnsignedString((controls.toString()+"/$width/$height/$imageWidth/$imageHeight/$columns/$rows/$left/$top/$cropWidth/$cropHeight").hashCode(),16)
        for(i in 0 until controls.length()) {
            val raw=controls.get(i)
            val c=if(raw is JSONArray) {
                require(raw.length()==if(guided) 4 else 5) {"Görsel kontrol satırı geçersiz"}
                JSONObject().put("label",raw.getString(0)).put("role",raw.getString(1)).put("state",raw.getString(2)).also {
                    if(guided) it.put("cell",raw.getString(3)) else it.put("x",raw.get(3)).put("y",raw.get(4))
                }
            } else controls.getJSONObject(i)
            val label=c.getString("label").trim();val role=c.getString("role");val state=c.getString("state")
            require(label.length in 1..100 && role in roles && state in states) {"Görsel kontrol etiketi/rolü/durumu geçersiz"}
            require(!label.startsWith("REPLACE with",ignoreCase=true)) {"Görsel örnek şablon gerçek hedef olarak kullanılamaz"}
            fun coordinate(key:String,extent:Int,imageExtent:Int):Int {
                val v=c.get(key)
                require(v is Number && v.toDouble()==v.toInt().toDouble() && v.toInt() in 0 until imageExtent) {"Görsel hedef konumu gönderilen görüntünün piksel sınırları içinde tam sayı olmalı"}
                return (v.toInt()*extent/imageExtent).coerceIn(0,extent-1)
            }
            val local=if(guided) VisualCellGuides.center(c.getString("cell"),columns,rows,cropWidth,cropHeight)
                else Pair(coordinate("x",cropWidth,imageWidth),coordinate("y",cropHeight,imageHeight))
            val point=Pair(left+local.first,top+local.second)
            val target=JSONObject().put("id","visual.$hash.$i").put("label",label).put("role",role).put("state",state)
                .put("x",point.first).put("y",point.second).put("width",width).put("height",height).put("focused",geometry.has("cropWidth"))
            if(geometry.has("navigationCorner")) target.put("navigationCorner",geometry.getString("navigationCorner"))
            if(guided) target.put("cell",c.getString("cell"))
            if(constraint!=null && !allows(constraint,"tap",JSONObject().put("x",target.getInt("x")).put("y",target.getInt("y")),geometry!!)) continue
            targets.put(target)
        }
        val catalog=JSONArray((0 until targets.length()).map {i->targets.getJSONObject(i).let {JSONArray(listOf(it.getString("id"),it.getString("label"),it.getString("role"),it.getString("state")))}})
        return Observation((if(focused) "Focused crop: targets are confined to the inspected region; global overlay state is not established.\n" else "Blocking foreground overlay: $blocking. If blocking, background controls are unavailable.\n")+description+
            "\nCURRENT INFERRED VISUAL TARGETS [id,label,role,state]: $catalog\nFor an icon use its EXACT visual.* id in tap.id. The device maps its position; do not invent coordinates or substitute a nearby tier-number/preview label for a reward icon. These model inferences are not outcome evidence.",constraint,targets)
    }

    fun target(targets:JSONArray?,id:String,screen:JSONObject):JSONObject {
        val found=targets?.let {list->(0 until list.length()).map {list.getJSONObject(it)}.singleOrNull {it.optString("id")==id}}
        require(found!=null) {"Görsel hedef güncel listede yok; eski veya uydurma kimlik uygulanmadı"}
        require(found.getInt("width")==screen.optInt("width") && found.getInt("height")==screen.optInt("height")) {"Görsel hedef ekran boyutu değişti"}
        require(found.optString("state") !in setOf("claimed","disabled")) {"Görsel hedef alınmış veya devre dışı; işlem uygulanmadı"}
        return JSONObject(found.toString())
    }

    fun allows(constraint:JSONObject?,name:String,args:JSONObject,screen:JSONObject):Boolean {
        if(constraint==null || name !in setOf("tap","long_press","swipe","tap_sequence","type_text")) return true
        if(constraint.optInt("width")!=screen.optInt("width") || constraint.optInt("height")!=screen.optInt("height")) return false
        val bounds=constraint.getJSONArray("bounds")
        fun inside(x:Int,y:Int)=x>=bounds.getInt(0) && y>=bounds.getInt(1) && x<=bounds.getInt(2) && y<=bounds.getInt(3)
        if(name=="swipe") return inside(args.optInt("x",-1),args.optInt("y",-1)) && inside(args.optInt("endX",-1),args.optInt("endY",-1))
        if(name=="tap_sequence") return false // Game navigation must remain one fresh action at a time.
        if(args.optString("id").isNotBlank()) {
            val node=UiElements.find(screen.getJSONArray("nodes"),args.getString("id")) ?: return false
            val b=node.optJSONArray("bounds") ?: return false
            return inside((b.getInt(0)+b.getInt(2))/2,(b.getInt(1)+b.getInt(3))/2)
        }
        return inside(args.optInt("x",-1),args.optInt("y",-1))
    }
}
