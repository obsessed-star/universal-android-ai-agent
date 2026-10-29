package com.universal.agent.grok

import org.json.JSONObject

/** Diagnose a rejected generation without retaining or replaying its screen text/actions. */
object GroqSchemaFailure {
    fun describe(error:JSONObject?,schema:String):String {
        val raw=error?.optString("failed_generation").orEmpty()
        val parts=mutableListOf("schema="+schema.takeIf {it.matches(Regex("[a-zA-Z0-9_]{1,60}"))}.orEmpty())
        // Only known schema field names may cross back into the planner. Never
        // replay failed_generation or arbitrary provider message/screen values.
        val knownFields=com.universal.agent.tools.ToolCatalog.all.flatMap {it.fields.keys}.toSet()+setOf("task_step","remaining_steps","name","arguments","action")
        val detail=error?.optString("message").orEmpty()
        val missing=Regex("missing properties: ([^\\]\\n]+)").findAll(detail).flatMap {match->
            Regex("'([A-Za-z_]+)'").findAll(match.groupValues[1]).map {it.groupValues[1]}
        }.filter {it in knownFields}.distinct().take(8).toList()
        if(missing.isNotEmpty()) parts.add("missing required fields="+missing.joinToString(","))
        if(Regex("`/id`: value must be one of").containsMatchIn(detail))
            parts.add("id is not an offered current target; select a fresh allowed id from this turn, never reuse historical IDs or a selected sidebar title")
        if(schema=="reward_choice" && Regex("/evidence_ids/[0-9]+.*(?:enum|one of)",RegexOption.IGNORE_CASE).containsMatchIn(detail))
            parts.add("evidence_ids contains an unoffered row: copy only current inner-content evidence IDs from the offered evidence enum; do not use captions, sidebar IDs, or prior-turn aliases")
        if(raw.isBlank()) return parts.joinToString("; ")+"; rejected generation unavailable"
        parts.add("rejectedChars=${raw.length}")
        if(Regex("max[_ ]?(?:completion[_ ]?)?tokens|(?:token|completion).{0,40}(?:limit|reach)|maximum.{0,30}(?:token|output)",RegexOption.IGNORE_CASE).containsMatchIn(raw))
            parts.add("possible_output_limit")
        val parsed=runCatching {JSONObject(raw)}
        val data=parsed.getOrNull()
        if(data==null) {
            parts.add("rejected JSON syntax invalid")
            val message=parsed.exceptionOrNull()?.message.orEmpty()
            val kind=when {
                message.startsWith("Unterminated string")->"unterminated_string"
                message.startsWith("Unterminated object")->"unterminated_object"
                message.startsWith("Expected a ':'")->"missing_colon"
                message.startsWith("Expected a ','")->"missing_separator"
                message.startsWith("Duplicate key")->"duplicate_key"
                message.startsWith("A JSONObject text must begin")->"object_prefix"
                message.startsWith("Illegal escape")->"illegal_escape"
                else->"syntax"
            }
            parts.add("parse=$kind")
            if(kind in setOf("unterminated_string","unterminated_object") && raw.trimStart().startsWith("{") && !raw.trimEnd().endsWith("}"))
                parts.add("possible_output_limit")
            parts.add("firstCodePoint="+(raw.firstOrNull { !it.isWhitespace() }?.code ?: -1))
            parts.add("lastCodePoint="+(raw.lastOrNull { !it.isWhitespace() }?.code ?: -1))
            if(raw.trimStart().startsWith("```")) parts.add("unexpected markdown fence")
        } else if(schema=="screen_observation") {
            parts.add("description="+if(data.opt("description") is String) "string" else "missing/wrong type")
            parts.add("blockingOverlay="+if(data.opt("blockingOverlay") is Boolean) "boolean" else "missing/wrong type")
            val bounds=data.optJSONObject("foregroundBounds")
            parts.add("bounds="+listOf("left","top","right","bottom").joinToString(",") {key->
                val value=bounds?.opt(key)
                key+":"+if(value is Number) value.toString().take(16) else "missing/wrong type"
            })
        } else if(schema=="reward_choice") {
            fun kind(value:Any?)=when(value) {is String->"string";is JSONObject->"object";is org.json.JSONArray->"array";is Boolean->"boolean";null,JSONObject.NULL->"missing/null";else->"other"}
            val action=data.optJSONObject("action")
            if(action!=null) {
                parts.add("action.name="+(action.optString("name").takeIf {name->com.universal.agent.tools.ToolCatalog.all.any {it.name==name}} ?: kind(action.opt("name"))))
                parts.add("action.arguments="+kind(action.opt("arguments")))
                val args=action.optJSONObject("arguments")
                if(args?.has("id")==true) {
                    val id=args.optString("id")
                    parts.add("id="+when {
                        id.matches(Regex("r[0-9]{1,3}"))->id
                        id.startsWith("ocr.")->"original-row"
                        id.startsWith("visual.")->"original-visual"
                        else->"other"
                    })
                }
                args?.optJSONArray("evidence_ids")?.let {ids->
                    fun selector(value:String)=when {
                        value in setOf("current_content","current-content","currentContent","content")->value
                        value.matches(Regex("[ra][0-9]{1,3}"))->value
                        value.startsWith("ocr.")->"original-row"
                        else->"other"
                    }
                    parts.add("evidence="+(0 until minOf(ids.length(),8)).joinToString(",") {selector(ids.optString(it))})
                }
                parts.add("copy target/evidence IDs exactly from the current offered enums; action not executed")
            } else {
                for(key in listOf("decision","arguments","task_step","remaining_steps")) parts.add(key+"="+kind(data.opt(key)))
                parts.add("arguments must be a JSON object encoded as a string; decision must exactly match an offered code; action not executed")
            }
        } else parts.add("rejected JSON object present; action not executed")
        return parts.joinToString("; ").take(500)
    }
}
