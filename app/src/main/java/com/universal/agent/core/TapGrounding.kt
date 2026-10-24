package com.universal.agent.core

import org.json.JSONArray
import org.json.JSONObject

/** Prefer a uniquely observed navigation caption over the model's inferred position. */
object TapGrounding {
    // Comparison only: neither the observed selector nor user text is transliterated.
    private fun caption(value:String)=java.text.Normalizer.normalize(value.trim().lowercase(java.util.Locale.ROOT),java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"),"").replace('ı','i')
    private fun sameCaption(observed:String,inferred:String):Boolean {
        val a=caption(observed);val b=caption(inferred)
        if(a==b) return true
        // Bundled OCR on the physical device read "Görevley" for "Görevler".
        // Accept only this final r/y confusion in a long otherwise identical caption,
        // never arbitrary edit distance, substring matching, claim or purchase controls.
        return a.length>=7 && a.length==b.length && a.dropLast(1)==b.dropLast(1) &&
            a.last() in "ry" && b.last() in "ry"
    }
    fun preferObservedText(args:JSONObject,targets:JSONArray?,screen:JSONObject):JSONObject {
        val copy=JSONObject(args.toString())
        if(targets==null) return copy
        val id=args.optString("id")
        if(id.isNotBlank() && !id.startsWith("visual.")) return copy
        val candidates=(0 until targets.length()).map {targets.getJSONObject(it)}.filter {
            if(id.isNotBlank()) it.optString("id")==id else args.has("x") && args.has("y") &&
                it.optInt("x",-1)==args.optInt("x") && it.optInt("y",-1)==args.optInt("y")
        }
        val visual=candidates.singleOrNull() ?: return copy
        if(visual.optString("role") !in setOf("navigate","close")) return copy
        val label=visual.optString("label").trim()
        if(label.isBlank()) return copy
        val nodes=screen.optJSONArray("nodes") ?: return copy
        val matches=(0 until nodes.length()).map {nodes.getJSONObject(it)}.filter {
            it.optString("source")=="ocr" && sameCaption(it.optString("text"),label) &&
                !it.optBoolean("password") && !it.optBoolean("editable") && it.optBoolean("enabled",true)
        }
        val actual=matches.singleOrNull() ?: return copy
        copy.remove("x");copy.remove("y");copy.put("id",actual.getString("id"))
        return copy
    }
}
