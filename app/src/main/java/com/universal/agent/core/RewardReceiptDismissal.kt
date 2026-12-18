package com.universal.agent.core

import org.json.JSONObject
import java.util.Locale

/** A received-reward receipt may be acknowledged locally; eligibility/preview is never enough. */
object RewardReceiptDismissal {
    private fun normalized(value:String)=value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+")," ")
    private val headings=setOf("alınan ödüller", "alınan ödül", "rewards received", "reward received", "rewards claimed", "tebrikler! bu ödülü kazandın")
    private val acknowledgements=setOf("tamam", "ok", "okay")
    private val useActions=setOf("kullan","şimdi kullan","şimdi etkinleştir","use","use now","activate now")
    private val unsafe=Regex("satın|takas|harca|onayla|emin misiniz|purchase|exchange|spend|confirm",RegexOption.IGNORE_CASE)
    private const val wonReward = "tebrikler! bu ödülü kazandın"
    private fun heading(value:String):Boolean {
        if(value in headings) return true
        val folded=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").replace('ı','i')
        return folded in setOf("alinan oduller","alinan odul") ||
            Regex("(?<![a-z])tebrikler[!.,\\s]+bu odulu kazandin(?![a-z])").containsMatchIn(folded)
    }

    internal fun observedHeading(text:String):Boolean {
        val value=normalized(text)
        return heading(value) || value.trimEnd('!','.',' ') in setOf(
            "tebrikler","congratulations","reward obtained","rewards obtained","reward claimed")
    }

    internal data class FullDrawReceipt(val title:String,val acknowledge:JSONObject,val quantity:Int,val drawProgress:String)

    /** Full-screen draw results lack the shop menus and may show only the item's quantity. */
    internal fun fullDrawReceipt(screen:JSONObject):FullDrawReceipt? {
        if(screen.optString("package")!="com.mobile.legends") return null
        val array=screen.optJSONArray("nodes") ?: return null
        val rows=(0 until array.length()).map(array::getJSONObject)
        val w=screen.optInt("width"); val h=screen.optInt("height")
        if(w<=0 || h<=0 || rows.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        fun center(n:JSONObject,xMin:Double,xMax:Double,yMin:Double,yMax:Double):Boolean {
            val b=n.optJSONArray("bounds") ?: return false
            return (b.optInt(0)+b.optInt(2))/2 in (w*xMin).toInt()..(w*xMax).toInt() &&
                b.optInt(1) in (h*yMin).toInt()..(h*yMax).toInt()
        }
        val title=rows.singleOrNull {
            heading(normalized(it.optString("text"))) && center(it,.40,.60,.03,.15)
        } ?: return null
        val close=rows.singleOrNull {
            normalized(it.optString("text"))=="onayla" && center(it,.28,.44,.80,.94) &&
                it.optBoolean("enabled",true) && it.optString("id").isNotBlank()
        } ?: return null
        if(rows.count {RewardShopLayout.isRepeatDraw(it) && center(it,.56,.73,.80,.94)}!=1 ||
            rows.any {it!==close && unsafe.containsMatchIn(it.optString("text"))}) return null
        val quantity=rows.filter {center(it,.44,.56,.44,.69)}.mapNotNull {
            it.optString("text").trim().toIntOrNull()?.takeIf {q->q in 1..9999}
        }.singleOrNull() ?: return null
        val progress=rows.filter {center(it,.80,.985,.03,.15)}.flatMap {
            RewardTaskRows.progress(it.optString("text"))
        }.singleOrNull()?.let {"${it.current}/${it.required}"}.orEmpty()
        return FullDrawReceipt(title.getString("text"),close,quantity,progress)
    }

    internal fun drawReceiptHeading(screen:JSONObject):String? {
        fullDrawReceipt(screen)?.let {return it.title}
        if(!RewardShopLayout.openDraws(screen)) return null
        val array=screen.getJSONArray("nodes")
        val nodes=(0 until array.length()).map(array::getJSONObject)
        val w=screen.optInt("width"); val h=screen.optInt("height")
        fun center(b:org.json.JSONArray)=(b.optInt(0)+b.optInt(2))/2
        val heading=nodes.singleOrNull {node->
            val b=node.optJSONArray("bounds")
            RewardShopLayout.label(node) in setOf("oduller","rewards") && b!=null &&
                center(b) in (w*.40).toInt()..(w*.60).toInt() &&
                b.optInt(1) in (h*.06).toInt()..(h*.21).toInt()
        } ?: return null
        val close=nodes.singleOrNull {node->
            val b=node.optJSONArray("bounds")
            (RewardShopLayout.label(node) in acknowledgements || normalized(node.optString("text")) in useActions) &&
                b!=null && b.optInt(1)>h*.78 &&
                center(b) in (w*.30).toInt()..(w*.57).toInt()
        } ?: return null
        val repeat=nodes.singleOrNull {node->
            val b=node.optJSONArray("bounds")
            RewardShopLayout.isRepeatDraw(node) && b!=null &&
                b.optInt(0)>close.getJSONArray("bounds").optInt(2) &&
                kotlin.math.abs(b.optInt(1)-close.getJSONArray("bounds").optInt(1))<h*.04
        } ?: return null
        if(repeat.optString("id").isBlank() || nodes.none {node->
            val b=node.optJSONArray("bounds")
            b!=null && center(b) in (w*.40).toInt()..(w*.60).toInt() &&
                b.optInt(1) in (h*.37).toInt()..(h*.74).toInt() &&
                node.optString("text").count(Char::isLetter)>=5
        }) return null
        return heading.optString("text").takeIf(String::isNotBlank)
    }

    fun candidate(screen:JSONObject):JSONObject? {
        if(screen.optString("package").isBlank() || screen.optString("package")=="com.universal.agent") return null
        val array=screen.optJSONArray("nodes") ?: return null
        val nodes=(0 until array.length()).map {array.getJSONObject(it)}
        if(nodes.any {it.optBoolean("editable") || it.optBoolean("password")}) return null
        fullDrawReceipt(screen)?.let { receipt ->
            val target=JSONObject().put("id",receipt.acknowledge.getString("id"))
            return target.takeIf {com.universal.agent.security.CheckoutGuard.actionRejection("tap",it,screen)==null}
        }
        fun label(node: JSONObject) = normalized(node.optString("text").ifBlank { node.optString("description") })
        if(nodes.none {heading(label(it))} && drawReceiptHeading(screen)==null) return null
        val buttons=nodes.filter {label(it) in acknowledgements || label(it) == "onayla"}
        val width=screen.optInt("width"); val height=screen.optInt("height")
        val closeIcon=if(buttons.isEmpty() && screen.optString("package")=="com.mobile.legends" && width>0 && height>0)
            nodes.singleOrNull {node->
                val b=node.optJSONArray("bounds")
                label(node) in setOf("x","×") && b!=null && b.optInt(0)>width*.78 &&
                    b.optInt(1) in (height*.06).toInt()..(height*.26).toInt() &&
                    b.optInt(2)-b.optInt(0)<width*.05 && b.optInt(3)-b.optInt(1)<height*.08
            } else null
        // Some draw receipts have Use and Draw Again instead of OK. Only a unique top-right X can dismiss these.
        val button=buttons.singleOrNull() ?: closeIcon ?: return null
        val drawTitle=if (closeIcon != null) drawReceiptHeading(screen) else null
        val items=nodes.filter {node->normalized(node.optString("text")).let {it.isNotBlank() && !heading(it) &&
            it !in acknowledgements && it !in useActions && it != "onayla" && !it.contains("fps") && !it.matches(Regex("[\\d\\s:./×x]+"))}}
        val unsafeRows=nodes.filter {it !== button && unsafe.containsMatchIn(label(it))}
        if(items.isEmpty()) return null
        if(unsafeRows.isNotEmpty()) {
            return backgroundExchangeReceipt(screen,button,nodes,unsafeRows)
        }
        val bounds=button.optJSONArray("bounds") ?: return null
        if(bounds.length()!=4 || bounds.optInt(2)<=bounds.optInt(0) || bounds.optInt(3)<=bounds.optInt(1)) return null
        if(button.optString("id").isBlank() || !button.optBoolean("enabled",true)) return null
        if(label(button) == "onayla" || closeIcon!=null) {
            if(screen.optString("package")!="com.mobile.legends" || width<=0 || height<=0 ||
                (closeIcon==null && !splitAcknowledgement(screen,button,nodes) &&
                    ((bounds.optInt(0)+bounds.optInt(2))/2 !in (width*.4).toInt()..(width*.6).toInt() ||
                    (bounds.optInt(1)+bounds.optInt(3))/2<height*.85)) ||
                com.universal.agent.security.CheckoutGuard.actionRejection("tap",JSONObject().put("id",button.getString("id")),screen)!=null) return null
            if(nodes.none { node -> (RewardShopLayout.label(label(node))==RewardShopLayout.label(wonReward) ||
                    closeIcon!=null && (heading(label(node)) || node.optString("text")==drawTitle)) && node.optJSONArray("bounds")?.let {
                it.optInt(0)>width*.2 && it.optInt(2)<width*.8 && it.optInt(1) in (height*.07).toInt()..(height*.24).toInt()
            }==true }) return null
            if(items.none { node -> node.optString("text").count(Char::isLetter)>=5 && node.optJSONArray("bounds")?.let {
                it.optInt(0)>width*.2 && it.optInt(2)<width*.8 && it.optInt(1) in (height*.26).toInt()..(height*.78).toInt()
            }==true }) return null
        }
        return JSONObject().put("id",button.getString("id"))
    }

    /**
     * Some event receipts cover a fixed, read-only Exchange tab caption. Only accept
     * the centered OK with independent receipt quantity/item evidence; the payment guard still applies.
     */
    private fun backgroundExchangeReceipt(
        screen:JSONObject, button:JSONObject, rows:List<JSONObject>, risky:List<JSONObject>
    ):JSONObject? {
        val w=screen.optInt("width"); val h=screen.optInt("height")
        if(screen.optString("package")!="com.mobile.legends" ||
            screen.optString("observationMode")!="on-device OCR" || w<=0 || h<=0 ||
            screen.optBoolean("modal") || GameInterruptionDismissal.foregroundInvitation(screen) ||
            ExitConfirmationDismissal.exitPrompt(screen) || ExitConfirmationDismissal.mobileDataPrompt(screen)) return null
        fun inArea(n:JSONObject,x:ClosedFloatingPointRange<Double>,y:ClosedFloatingPointRange<Double>):Boolean {
            val b=n.optJSONArray("bounds") ?: return false
            return b.length()==4 && b.optInt(2)>b.optInt(0) && b.optInt(3)>b.optInt(1) &&
                n.optString("source")=="ocr" && !n.optBoolean("focusedLocalText") &&
                (b.optInt(0)+b.optInt(2))/(2.0*w) in x && (b.optInt(1)+b.optInt(3))/(2.0*h) in y
        }
        val correctCaption=risky.singleOrNull { n ->
            val label=com.universal.agent.routine.fold(n.optString("text")).replace('ı','i')
            inArea(n,.68.. .86,.08.. .17) &&
                label in setOf("odul takasi turnuva isinmalari","reward exchange tournament warm-up")
        } ?: return null
        if(risky.size!=1 || correctCaption===button ||
            normalized(button.optString("text")) !in acknowledgements || button.optString("id").isBlank() ||
            !button.optBoolean("enabled",true) || !inArea(button,.43.. .57,.84.. .94)) return null
        if(rows.count { heading(normalized(it.optString("text"))) && inArea(it,.40.. .60,.075.. .20) }!=1 ||
            rows.count { inArea(it,.43.. .57,.46.. .59) &&
                Regex("""^(?:[x×]\s*)?[1-9][0-9]{0,3}$""").matches(it.optString("text").trim()) }!=1 ||
            rows.none { row ->
                inArea(row,.40.. .60,.54.. .66) && row.optString("text").count(Char::isLetter)>=5 &&
                    !heading(normalized(row.optString("text"))) &&
                    !com.universal.agent.security.CheckoutGuard.spendingLabel(row.optString("text"))
            }) return null
        val target=JSONObject().put("id",button.getString("id"))
        return target.takeIf {com.universal.agent.security.CheckoutGuard.actionRejection("tap",it,screen)==null}
    }

    /** A two-button receipt can offer immediate use. Only the left acknowledgement is eligible. */
    private fun splitAcknowledgement(screen: JSONObject, button: JSONObject, nodes: List<JSONObject>): Boolean {
        if (screen.optString("observationMode") != "on-device OCR" || button.optString("source") != "ocr" ||
            button.optBoolean("focusedLocalText") || normalized(button.optString("text")) != "onayla") return false
        val w = screen.getInt("width")
        val h = screen.getInt("height")
        fun center(node: JSONObject): Pair<Double,Double>? {
            val b = node.optJSONArray("bounds") ?: return null
            if (node.optString("source") != "ocr" || node.optBoolean("focusedLocalText") ||
                b.length()!=4 || b.getInt(2)<=b.getInt(0) || b.getInt(3)<=b.getInt(1)) return null
            return (b.getInt(0)+b.getInt(2))/(2.0*w) to (b.getInt(1)+b.getInt(3))/(2.0*h)
        }
        val (x,y) = center(button) ?: return false
        if (x !in .29.. .4 || y !in .81.. .91) return false
        val use = nodes.singleOrNull { n ->
            val (cx,cy) = center(n) ?: return@singleOrNull false
            normalized(n.optString("text")) in useActions && cx in .60.. .71 && kotlin.math.abs(cy-y) < .025
        } ?: return false
        if (use.optString("id") == button.optString("id")) return false
        val body = nodes.filter { n -> center(n)?.let { it.first in .3.. .7 && it.second in .27.. .71 } == true }
        return body.any { n ->
            val text = normalized(n.optString("text"))
            text.count(Char::isLetter) >= 5 && text !in useActions &&
                !com.universal.agent.security.CheckoutGuard.spendingLabel(text)
        } && nodes.none { n ->
            val (cx,cy) = center(n) ?: return@none false
            n !== button && kotlin.math.abs(cx-x)<.09 && kotlin.math.abs(cy-y)<.065
        }
    }

    fun unchanged(before:JSONObject,after:JSONObject,args:JSONObject):Boolean =
        args.optString("id").isNotBlank() &&
            candidate(after)?.optString("id")==args.optString("id") &&
            candidate(before)?.optString("id")==args.optString("id") &&
            ScreenConsistency.canExecute("tap",before,after,args)
}
