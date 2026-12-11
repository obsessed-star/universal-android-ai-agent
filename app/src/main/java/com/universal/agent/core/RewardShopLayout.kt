package com.universal.agent.core

import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

internal object RewardShopLayout {
    private val drawLabels=setOf("buyulu cark","magic wheel","yildiz cagrisi","star summon",
        "zodyak cagrisi","zodiac summon","yeni gelen","new arrival","sansli cark","lucky spin")
    private val drawHeading=Regex("^(?:cekilis|draw)(?:\\s+[va])?$")
    private val singleDraw=Regex("^1\\s*[x×]$")
    private val multiDraw=Regex("^[2-9]\\d*\\s*[x×]$|^1[0-9]+\\s*[x×]$")
    private val zeroPrice=Regex("^0(?:\\s+[1-9][0-9.,]*)?$")

    fun label(value:String):String=Normalizer.normalize(value.trim().lowercase(Locale.ROOT),Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i')
    fun label(node:JSONObject):String=label(node.optString("text").ifBlank {node.optString("description")})

    fun storefront(screen:JSONObject):Boolean {
        if(screen.optString("package")!="com.mobile.legends" || screen.optString("observationMode")!="on-device OCR") return false
        val height=screen.optInt("height")
        val nodes=screen.optJSONArray("nodes") ?: return false
        return height>0 && (0 until nodes.length()).map(nodes::getJSONObject).any {node->
            label(node).matches(Regex("^(?:magaza|shop)[ ?!.0-9]{0,3}$")) &&
                node.optJSONArray("bounds")?.optInt(3,height)?.let {it<height*.09}==true
        }
    }

    fun drawNavigation(screen:JSONObject):List<JSONObject> {
        if(!storefront(screen)) return emptyList()
        val nodes=screen.getJSONArray("nodes")
        val width=screen.optInt("width"); val height=screen.optInt("height")
        val controls=(0 until nodes.length()).map(nodes::getJSONObject).filter {node ->
            val bounds=node.optJSONArray("bounds")
            bounds!=null && bounds.optInt(2)<width*.19 && bounds.optInt(1)>height*.12 &&
                !node.optBoolean("editable") && !node.optBoolean("password") && !node.optBoolean("focusedLocalText") &&
                node.optString("id").isNotBlank()
        }
        val heading=controls.singleOrNull {drawHeading.matches(label(it))} ?: return emptyList()
        val children=controls.filter {label(it) in drawLabels &&
            it.getJSONArray("bounds").optInt(1)>heading.getJSONArray("bounds").optInt(3)}
        return children.ifEmpty {listOf(heading)}
    }

    fun openDraws(screen:JSONObject):Boolean=drawNavigation(screen).any {label(it) in drawLabels}

    fun isDrawControl(node:JSONObject):Boolean = singleDraw.matches(label(node)) || multiDraw.matches(label(node))
    fun isRepeatDraw(node:JSONObject):Boolean = label(node) in setOf("1 daha","one more","draw again")

    fun zeroPriceDraw(screen:JSONObject):JSONObject? {
        if(!openDraws(screen)) return null
        val nodes=screen.getJSONArray("nodes")
        val height=screen.optInt("height"); val width=screen.optInt("width")
        val rows=(0 until nodes.length()).map(nodes::getJSONObject).filter {
            it.optJSONArray("bounds")?.length()==4 && !it.optBoolean("editable") && !it.optBoolean("password") &&
                !it.optBoolean("focusedLocalText") && it.optString("id").isNotBlank()
        }
        val action=rows.singleOrNull {node->
            val b=node.getJSONArray("bounds")
            singleDraw.matches(label(node)) && b.optInt(1)>height*.75 && b.optInt(0)>width*.33
        } ?: return null
        val bounds=action.getJSONArray("bounds")
        val price=rows.filter {node->
            val b=node.getJSONArray("bounds")
            b.optInt(2)<bounds.optInt(0) && bounds.optInt(0)-b.optInt(2)<width*.07 &&
                kotlin.math.abs(b.optInt(1)-bounds.optInt(1))<height*.025
        }.maxByOrNull {it.getJSONArray("bounds").optInt(2)} ?: return null
        if(!zeroPrice.matches(label(price))) return null
        val freeNotice=rows.any {node->
            val b=node.getJSONArray("bounds")
            (label(node).contains("ucretsiz hakkin var") || label(node).contains("free attempt")) &&
                b.optInt(0)<bounds.optInt(0) && b.optInt(2)>bounds.optInt(2) &&
                bounds.optInt(1)-b.optInt(3) in 1..(height*.1).toInt()
        }
        val separateMulti=rows.any {node->
            val b=node.getJSONArray("bounds")
            multiDraw.matches(label(node)) && b.optInt(0)-bounds.optInt(2)>width*.11 &&
                kotlin.math.abs(b.optInt(1)-bounds.optInt(1))<height*.03
        }
        return action.takeIf {freeNotice && separateMulti && it.optBoolean("enabled",true) && !it.optBoolean("checked")}
    }
}
