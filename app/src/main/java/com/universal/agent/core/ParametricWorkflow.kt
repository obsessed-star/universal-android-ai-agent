package com.universal.agent.core

import com.universal.agent.storage.LearnedWorkflow
import com.universal.agent.storage.RecordedAction
import org.json.JSONObject
import java.util.Locale

data class ParameterizedTemplate(
    val templateGoal: String,
    val templateGoalKey: String,
    val paramSpecs: List<String>,
    val actions: List<RecordedAction>
)

/**
 * Generalizes verified workflows into reusable parametric templates (e.g., search queries,
 * URLs, and calculator expressions) and instantiates them for new inputs with 0 API calls.
 */
object ParametricWorkflow {
    private const val MAX_TAP_SEQUENCE = 8
    private val SPACES = Regex("\\s+")
    private val PLACEHOLDER_REGEX = Regex("""\{\{([a-z]+_\d+)\}\}""")
    private val MATH_EXPR_REGEX = Regex("""\d+(?:\.\d+)?(?:\s*[+\-*/×x÷−–]\s*\d+(?:\.\d+)?)+""")
    private val OPTIONAL_STOPWORDS = setOf("for", "the", "to", "a", "an", "in", "on", "ile", "icin")
    private val KEY_STOPWORDS = setOf(
        "the", "and", "for", "that", "this", "with", "into", "from", "make", "sure",
        "only", "step", "more", "then", "bir", "ve", "ile", "icin", "olarak", "daha",
        "to", "on", "in", "at", "of", "is", "be", "it", "up", "a"
    )

    internal fun fold(text: String): String = text.lowercase(Locale.ROOT)
        .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u')
        .replace('ş', 's').replace('ö', 'o').replace('ç', 'c')
        .replace(SPACES, " ")
        .trim()

    private fun normalizeExpr(raw: String): String = raw
        .replace(SPACES, "")
        .replace('×', '*')
        .replace('x', '*')
        .replace('X', '*')
        .replace('÷', '/')
        .replace('−', '-')
        .replace('–', '-')

    private fun mapCalcTarget(entry: String): Char? {
        val viewId = entry.substringBefore('|').trim().lowercase(Locale.ROOT)
        val label = entry.substringAfter('|', "").trim().lowercase(Locale.ROOT)
        if (viewId.endsWith(":id/digit_0") || label == "0") return '0'
        if (viewId.endsWith(":id/digit_1") || label == "1") return '1'
        if (viewId.endsWith(":id/digit_2") || label == "2") return '2'
        if (viewId.endsWith(":id/digit_3") || label == "3") return '3'
        if (viewId.endsWith(":id/digit_4") || label == "4") return '4'
        if (viewId.endsWith(":id/digit_5") || label == "5") return '5'
        if (viewId.endsWith(":id/digit_6") || label == "6") return '6'
        if (viewId.endsWith(":id/digit_7") || label == "7") return '7'
        if (viewId.endsWith(":id/digit_8") || label == "8") return '8'
        if (viewId.endsWith(":id/digit_9") || label == "9") return '9'
        if (viewId.endsWith(":id/op_add") || label == "+") return '+'
        if (viewId.endsWith(":id/op_sub") || label in setOf("-", "−", "–")) return '-'
        if (viewId.endsWith(":id/op_mul") || label in setOf("*", "×", "x")) return '*'
        if (viewId.endsWith(":id/op_div") || label in setOf("/", "÷")) return '/'
        if (viewId.endsWith(":id/dec_point") || label == ".") return '.'
        return null
    }

    private fun charToCalcTarget(ch: Char): String? = when (ch) {
        in '0'..'9' -> ":id/digit_$ch|$ch"
        '+' -> ":id/op_add|+"
        '-', '−', '–' -> ":id/op_sub|−"
        '*', '×', 'x', 'X' -> ":id/op_mul|×"
        '/', '÷' -> ":id/op_div|÷"
        '.' -> ":id/dec_point|."
        else -> null
    }

    private fun templateKey(templateGoal: String): String {
        val tokens = templateGoal.split(SPACES).filter { it.isNotBlank() }
        return tokens.mapNotNull { token ->
            if (PLACEHOLDER_REGEX.matches(token)) {
                token
            } else {
                val cleaned = token.replace(Regex("[^a-z0-9]"), "")
                cleaned.takeIf { (it.length > 1 || it.all(Char::isDigit)) && it !in KEY_STOPWORDS }
            }
        }.joinToString(" ").ifBlank { templateGoal }
    }

    private fun hasFixedLiteralToken(templateGoal: String): Boolean {
        val withoutPlaceholders = templateGoal.replace(PLACEHOLDER_REGEX, " ")
        return withoutPlaceholders.split(SPACES).any { raw ->
            val cleaned = raw.replace(Regex("[^a-z0-9]"), "")
            cleaned.length >= 2 && cleaned !in KEY_STOPWORDS
        }
    }

    fun generalize(goal: String, actions: List<RecordedAction>): ParameterizedTemplate? {
        if (goal.isBlank() || actions.isEmpty()) return null
        var workingGoal = fold(goal)
        val paramSpecs = mutableListOf<String>()
        val updatedActions = actions.toMutableList()
        var textIndex = 0
        var exprIndex = 0

        // A. Generalize type_text values appearing in the goal.
        for (i in updatedActions.indices) {
            val action = updatedActions[i]
            if (action.tool != "type_text") continue
            val args = runCatching { JSONObject(action.argsJson) }.getOrNull() ?: continue
            val rawText = args.optString("text", "").trim()
            if (rawText.length < 2) continue
            val foldedText = fold(rawText)
            val matchIndex = findOutsidePlaceholders(workingGoal, foldedText)
            if (matchIndex < 0) continue

            val paramName = "text_${textIndex++}"
            workingGoal = workingGoal.substring(0, matchIndex) +
                "{{$paramName}}" +
                workingGoal.substring(matchIndex + foldedText.length)
            args.put("text", "{{$paramName}}")
            updatedActions[i] = action.copy(argsJson = args.toString())
            paramSpecs.add("$paramName:text")
        }

        // B. Generalize calculator/keypad tap_sequence expressions appearing in the goal.
        val exprMatches = MATH_EXPR_REGEX.findAll(workingGoal).toList()
        val matchedExprRanges = mutableListOf<String>()
        for (exprMatch in exprMatches) {
            val rawExpr = exprMatch.value
            val normalizedExpr = normalizeExpr(rawExpr)
            if (normalizedExpr.length < 3) continue
            if (rawExpr in matchedExprRanges) continue

            var replaced = false
            for (i in updatedActions.indices) {
                val action = updatedActions[i]
                if (action.tool != "tap_sequence" || action.targetSequence.isEmpty()) continue
                val seq = action.targetSequence
                val sliceStart = findCalcExpressionSlice(seq, normalizedExpr)
                if (sliceStart < 0) continue
                val sliceEnd = sliceStart + normalizedExpr.length
                val goalIdx = findOutsidePlaceholders(workingGoal, rawExpr)
                if (goalIdx < 0) break

                val paramName = "expr_${exprIndex++}"
                workingGoal = workingGoal.substring(0, goalIdx) +
                    "{{$paramName}}" +
                    workingGoal.substring(goalIdx + rawExpr.length)
                val newSeq = buildList {
                    addAll(seq.subList(0, sliceStart))
                    add("{{$paramName}}")
                    addAll(seq.subList(sliceEnd, seq.size))
                }
                updatedActions[i] = action.copy(targetSequence = newSeq)
                paramSpecs.add("$paramName:expr")
                matchedExprRanges.add(rawExpr)
                replaced = true
                break
            }
            if (!replaced) continue
        }

        if (paramSpecs.isEmpty() || !hasFixedLiteralToken(workingGoal)) return null
        val normalizedTemplate = workingGoal.replace(SPACES, " ").trim()
        return ParameterizedTemplate(
            templateGoal = normalizedTemplate,
            templateGoalKey = templateKey(normalizedTemplate),
            paramSpecs = paramSpecs,
            actions = updatedActions
        )
    }

    private fun findOutsidePlaceholders(text: String, needle: String): Int {
        if (needle.isEmpty()) return -1
        val placeholderRanges = PLACEHOLDER_REGEX.findAll(text).map { it.range }.toList()
        var from = 0
        while (from <= text.length - needle.length) {
            val idx = text.indexOf(needle, from)
            if (idx < 0) return -1
            val end = idx + needle.length - 1
            val overlaps = placeholderRanges.any { r -> idx <= r.last && end >= r.first }
            if (!overlaps) return idx
            from = idx + 1
        }
        return -1
    }

    private fun findCalcExpressionSlice(seq: List<String>, normalizedExpr: String): Int {
        val len = normalizedExpr.length
        if (seq.size < len) return -1
        for (start in 0..(seq.size - len)) {
            var ok = true
            for (k in 0 until len) {
                val mapped = mapCalcTarget(seq[start + k])
                if (mapped == null || mapped != normalizedExpr[k]) {
                    ok = false
                    break
                }
            }
            if (ok) return start
        }
        return -1
    }

    fun match(templateGoal: String, paramSpecs: List<String>, goal: String): Map<String, String>? {
        if (templateGoal.isBlank() || paramSpecs.isEmpty() || goal.isBlank()) return null
        val specKinds = paramSpecs.mapNotNull { spec ->
            val name = spec.substringBefore(':').trim()
            val kind = spec.substringAfter(':', "").trim()
            if (name.isNotBlank() && kind.isNotBlank()) name to kind else null
        }.toMap()
        if (specKinds.isEmpty()) return null

        val foldedTemplate = fold(templateGoal)
        val foldedGoal = fold(goal)

        val patternBuilder = StringBuilder("^\\s*")
        val capturedNames = mutableListOf<String>()
        var cursor = 0
        val placeholders = PLACEHOLDER_REGEX.findAll(foldedTemplate).toList()
        if (placeholders.isEmpty()) return null

        for (ph in placeholders) {
            val literal = foldedTemplate.substring(cursor, ph.range.first)
            appendLiteralPattern(patternBuilder, literal, hasPrev = cursor > 0, hasNext = true)

            val name = ph.groupValues[1]
            val kind = specKinds[name] ?: return null
            capturedNames.add(name)
            when (kind) {
                "expr" -> patternBuilder.append("""(\d+(?:\.\d+)?(?:\s*[+\-*/×x÷−–]\s*\d+(?:\.\d+)?)+)""")
                "text" -> patternBuilder.append("(.+?)")
                else -> return null
            }
            cursor = ph.range.last + 1
        }
        val tail = foldedTemplate.substring(cursor)
        appendLiteralPattern(patternBuilder, tail, hasPrev = true, hasNext = false)
        patternBuilder.append("[.!?]*\\s*$")

        val regex = runCatching { Regex(patternBuilder.toString()) }.getOrNull() ?: return null
        val m = regex.matchEntire(foldedGoal) ?: return null

        val bindings = mutableMapOf<String, String>()
        for (idx in capturedNames.indices) {
            val name = capturedNames[idx]
            val kind = specKinds[name] ?: return null
            val rawVal = m.groupValues[idx + 1].trim()
            if (rawVal.isBlank()) return null
            if (kind == "text" && rawVal.length > 120) return null
            bindings[name] = rawVal
        }
        return bindings.takeIf { it.size == capturedNames.size }
    }

    private fun appendLiteralPattern(
        sb: StringBuilder,
        literal: String,
        hasPrev: Boolean,
        hasNext: Boolean
    ) {
        if (literal.isEmpty()) return
        val startsWithSpace = literal.first().isWhitespace()
        val endsWithSpace = literal.last().isWhitespace()
        val trimmed = literal.trim()
        val flexSep = """\s+(?:(?:${OPTIONAL_STOPWORDS.joinToString("|")})\s+)?"""

        if (trimmed.isEmpty()) {
            if (hasPrev && hasNext) sb.append(flexSep)
            return
        }
        if (hasPrev && startsWithSpace) {
            sb.append(flexSep)
        }
        val words = trimmed.split(SPACES).filter { it.isNotBlank() }
        for (i in words.indices) {
            if (i > 0) sb.append(flexSep)
            val word = words[i]
            val trailingPunct = word.matches(Regex("""^[,;:]+$"""))
            if (trailingPunct) {
                sb.append(Regex.escape(word))
            } else {
                sb.append(Regex.escape(word))
            }
        }
        if (hasNext && endsWithSpace) {
            sb.append(flexSep)
        }
    }

    fun instantiate(workflow: LearnedWorkflow, bindings: Map<String, String>): LearnedWorkflow {
        if (bindings.isEmpty()) return workflow
        val out = mutableListOf<RecordedAction>()
        for (action in workflow.actions) {
            when (action.tool) {
                "type_text" -> {
                    val args = runCatching { JSONObject(action.argsJson) }.getOrNull()
                    if (args != null && args.has("text")) {
                        var text = args.optString("text", "")
                        for ((k, v) in bindings) {
                            text = text.replace("{{$k}}", v)
                        }
                        args.put("text", text)
                        out.add(action.copy(argsJson = args.toString()))
                    } else {
                        out.add(action)
                    }
                }
                "tap_sequence" -> {
                    val expanded = mutableListOf<String>()
                    var changed = false
                    for (entry in action.targetSequence) {
                        val match = PLACEHOLDER_REGEX.matchEntire(entry.trim())
                        if (match != null) {
                            val name = match.groupValues[1]
                            val exprVal = bindings[name]
                            if (exprVal != null) {
                                changed = true
                                for (ch in exprVal) {
                                    if (ch.isWhitespace()) continue
                                    val target = charToCalcTarget(ch)
                                    if (target != null) {
                                        expanded.add(target)
                                    }
                                }
                            } else {
                                expanded.add(entry)
                            }
                        } else {
                            expanded.add(entry)
                        }
                    }
                    if (!changed) {
                        out.add(action)
                    } else if (expanded.isEmpty()) {
                        out.add(action)
                    } else {
                        val chunks = expanded.chunked(MAX_TAP_SEQUENCE)
                        for (chunk in chunks) {
                            out.add(
                                action.copy(
                                    argsJson = "{}",
                                    targetSequence = chunk
                                )
                            )
                        }
                    }
                }
                else -> out.add(action)
            }
        }
        return workflow.copy(actions = out)
    }
}
