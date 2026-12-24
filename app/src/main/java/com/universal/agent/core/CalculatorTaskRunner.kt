package com.universal.agent.core

import android.content.Intent
import android.content.ComponentName
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import com.universal.agent.control.AgentAccessibilityService
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** A single bounded arithmetic expression; no addresses, links, user identifiers or arbitrary app actions. */
internal object CalculatorCommand {
    private val operand = """[0-9]{1,6}(?:[.,][0-9]{1,3})?"""
    private val operation = Regex("""(?:hesap makinesinde|hesap makinasinda) ($operand) *(\+|−|-|×|\*|÷|/|arti|eksi|carpi|bolu) *($operand)(?: (?:hesapla|goster|kac eder))?""")
    private val divide = Regex("""($operand) sayisini ($operand) sayisina bol,? hesap makinesinde sonucu goster""")
    private val discount = Regex("""($operand)(?: liranin| tl'nin)? yuzde ($operand) indirimli fiyatini hesap makinesinde goster""")
    private val spaces = Regex("""\s+""")
    private fun number(value:String) = value.replace(',', '.').toBigDecimal()

    fun parse(command: String): EverydayTask.Calculation? {
        if (command.length>140 || command.any { it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt() }) return null
        val clean = LocalSpelling.fold(command.lowercase(Locale.forLanguageTag("tr"))).replace('’','\'')
            .trim().trimEnd('?', '.', '!').replace(spaces," ")
        val triple = operation.matchEntire(clean)?.destructured?.let { (a,op,b) -> Triple(number(a), op, number(b)) }
            ?: divide.matchEntire(clean)?.destructured?.let { (a,b) -> Triple(number(a), "/", number(b)) }
            ?: discount.matchEntire(clean)?.destructured?.let { (a,pct) ->
                val percent=number(pct)
                if (percent > BigDecimal("100") || percent.scale()>2) return null
                Triple(number(a), "*", BigDecimal.ONE - percent.movePointLeft(2))
            } ?: return null
        val (a, op, b) = triple
        val (glyph, result) = when(op) {
            "+","arti" -> "+" to a.add(b)
            "-","−","eksi" -> "−" to a.subtract(b)
            "*","×","carpi" -> "×" to a.multiply(b)
            "/","÷","bolu" -> {
                if(b.signum()==0) return null
                "÷" to a.divide(b, 12, RoundingMode.HALF_EVEN)
            }
            else -> return null
        }
        if (result.abs()>BigDecimal("9999999999")) return null
        val left=a.stripTrailingZeros().toPlainString()
        val right=b.stripTrailingZeros().toPlainString()
        return EverydayTask.Calculation(left+glyph+right,result.stripTrailingZeros())
    }
}

internal object CalculatorTaskRunner {
    private const val pkg = "com.google.android.calculator"

    private fun failure(message: String): Nothing = throw TaskFailure(TaskResult.HUMAN_INTERVENTION_REQUIRED,message)

    private fun normalText(s:String):String = s.replace('−','-')
        .replace('٫','.').replace("\u00A0","").replace("\u202F","").filterNot { it.isWhitespace() }
        .filterNot { Character.getType(it)==Character.FORMAT.toInt() }

    internal fun resultMatches(text: String, expected: BigDecimal, decimal: Char): Boolean {
        val raw=normalText(text)
        val group=if(decimal==',') '.' else ','
        val ungrouped=raw.replace(group.toString(),"").replace(decimal,'.')
        val observed=ungrouped.toBigDecimalOrNull() ?: return false
        return observed.compareTo(expected)==0 ||
            (observed.signum()==expected.signum() && observed.subtract(expected).abs() <= BigDecimal("0.00000000001"))
    }

    suspend fun run(task: EverydayTask.Calculation, service: AgentAccessibilityService, active: () -> Unit): String {
        val intent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        val target=service.packageManager.resolveActivity(intent,
            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
            ?.takeIf { it.exported && it.packageName==pkg &&
                it.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)!=0 &&
                (it.permission.isNullOrEmpty() || service.checkSelfPermission(it.permission)==PackageManager.PERMISSION_GRANTED) }
            ?: failure("Couldn't verify Google Calculator on this device.")
        if (!service.approval.confirm("Calculate ${task.expression} in Calculator?\nThis will replace the current expression and keep your history."))
            throw ActionDeclined()
        active()
        if (!service.agentInForeground()) failure("The Zerage screen changed. Calculation canceled.")
        try {
            service.startActivity(intent.setComponent(ComponentName(pkg,target.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) { failure("Couldn't open Calculator.") }

        fun root(): AccessibilityNodeInfo? {
            active()
            if (service.foregroundPackage()!=pkg) return null
            return service.rootInActiveWindow?.takeIf { it.packageName?.toString()==pkg && it.refresh() }
        }
        val window = withTimeoutOrNull(6000) {
            var found:Int?=null
            while(found==null) {
                found=root()?.takeIf { it.findAccessibilityNodeInfosByViewId("$pkg:id/eq").any { node -> node.isVisibleToUser } }?.windowId
                if(found==null)delay(120)
            }
            found
        } ?: failure("Couldn't verify the Calculator keypad.")
        fun node(id:String): AccessibilityNodeInfo? = root()?.takeIf { it.windowId==window }
            ?.findAccessibilityNodeInfosByViewId("$pkg:id/$id")?.filter {
                it.packageName?.toString()==pkg && it.windowId==window && it.isVisibleToUser && !it.isPassword && it.refresh()
            }?.singleOrNull()
        fun formula() = node("formula")?.let {
            // TalkBack exposes a terminal Turkish separator as the word "virgül" until the next digit.
            normalText(it.text?.toString().orEmpty())
                .replace(Regex("""(?<=\d)(?:virgül|comma)$"""),",")
                .replace(Regex("""(?<=\d)(?:nokta|point)$"""),".")
        }
        fun tap(id:String) {
            val button=node(id)?.takeIf { it.isEnabled && it.isClickable && it.viewIdResourceName=="$pkg:id/$id" }
                ?: failure("The Calculator screen changed. Result unverified.")
            if (!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) failure("Calculator didn't register the key press.")
        }
        // Google Calculator may format input using its own app language.
        // The visible keypad glyph is authoritative for this window.
        val keyDecimal=node("dec_point")?.text?.toString()?.trim()?.singleOrNull()
        var decimal=keyDecimal?.takeIf { it=='.' || it==',' }
        fun canonical(text:String, separator:Char):String {
            val group=if(separator==',') '.' else ','
            return normalText(text).replace(group.toString(),"").replace(separator,'.')
        }
        fun matchesFormula(text:String?, expected:String):Boolean {
            if (text==null) return false
            return (decimal?.let(::listOf) ?: listOf('.',',')).any { mark ->
                canonical(text,mark)==expected
            }
        }
        suspend fun waitFormula(expected:String) {
            val ok=withTimeoutOrNull(1500) {
                while(!matchesFormula(formula(),expected)) delay(65)
                true
            }
            if(ok!=true) failure("The expression changed. Zerage stopped.")
        }
        val initial=formula()
        val finalResultVisible=node("result_final")!=null
        if(initial==null && !finalResultVisible) failure("Couldn't verify the input field in Calculator.")
        if(finalResultVisible || !initial.isNullOrEmpty()) {
            // Clear the visible expression only. Never open or clear the history.
            tap("clr")
            waitFormula("")
        }
        var typed=""
        for(ch in task.expression) {
            if(typed.endsWith('.')) {
                // Some versions hide a trailing separator from accessibility until a fractional digit is entered.
                val shown=formula()
                if (!matchesFormula(shown,typed) && !matchesFormula(shown,typed.dropLast(1)))
                    failure("The expression changed. Zerage stopped.")
            } else waitFormula(typed)
            val button=when(ch) {
                in '0'..'9' -> "digit_$ch"
                '+' -> "op_add"
                '−' -> "op_sub"
                '×' -> "op_mul"
                '÷' -> "op_div"
                '.' -> "dec_point"
                else -> error("Unexpected calculator expression")
            }
            tap(button)
            typed+=if(ch=='−') '-' else ch
            if (ch in '0'..'9' && '.' in typed && decimal==null) {
                waitFormula(typed)
                val fit=listOf('.',',').filter { mark -> formula()?.let { canonical(it,mark)==typed }==true }
                decimal=fit.singleOrNull() ?: failure("Couldn't identify the decimal separator in Calculator.")
            }
        }
        waitFormula(typed)
        tap("eq")
        val actual=withTimeoutOrNull(4500) {
            var result:String?=null
            while(result==null) {
                result=(node("result_final") ?: node("result"))?.text?.toString()
                    ?.takeIf { (decimal?.let(::listOf) ?: listOf('.',',')).any { mark -> resultMatches(it,task.result,mark) } }
                if(result==null) delay(100)
            }
            result
        } ?: failure("Couldn't confirm the expected result in Calculator.")
        return "Calculator result: " + normalText(actual)
    }
}
