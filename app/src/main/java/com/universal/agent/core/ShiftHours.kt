package com.universal.agent.core

import java.util.Locale

/** Wall-clock shift arithmetic. No calendars, payroll data, or external service. */
internal object ShiftHours {
    private val tr=Locale.forLanguageTag("tr")
    private val prefix=Regex("""^(?:vardiya(?: suresi(?:ni)?| hesabi)?(?: hesapla)?|calisma suresi(?:ni)? hesapla|mesai(?: suresi(?:ni)?| hesabi)?(?: hesapla)?)(?=[:\s?!]|$)""")
    private val clock="""(\d{1,2})[:.](\d{2})"""
    private val englishStart=Regex("""^how long is my shift from (?=\d)""")
    private val english=Regex("""how long is my shift from $clock to $clock(?: with (?:a )?(\d{1,3})(?:-minute| minutes?) break)?""")
    private val row=Regex("""$clock *(?:-|ile) *(?:(ertesi gun) )?$clock(?: arasi)?(?:[, ]+(?:(\d{1,3}) (?:dakika|dk)|(\d{1,2}) saat(?: (\d{1,2}) dakika)?) mola)?""")
    private val spokenBreak = Regex("""(?<=[, ])(?:yarim|ceyrek|bir bucuk) saat mola$""")
    private val breakMinutes = mapOf("yarim" to 30, "ceyrek" to 15, "bir" to 90)
    internal data class Shift(val gross:Int,val rests:Int,val overnight:Boolean,val start:Int)
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(s:String)=fold(s.take(130)).let { prefix.containsMatchIn(it) || englishStart.containsMatchIn(it) }

    fun calculate(input:String):String? {
        if(input.length>850 || input.any{it.isISOControl() && it !in "\r\n\t"})return null
        val normalized=fold(input).trimEnd('?', '!', '.').trimEnd()
        english.matchEntire(normalized)?.let {
            val (h1,m1,h2,m2,rest)=it.destructured
            val canonical="$h1:$m1-$h2:$m2" + if(rest.isEmpty()) "" else ", $rest dakika mola"
            return parseShift(canonical)?.let { shift -> summarize(listOf(shift)) }
        }
        val split=input.indexOf(':')
        if(split<0 || !prefix.matches(fold(input.substring(0,split))))return null
        val rows=input.substring(split+1).split(';','\n').map(String::trim).filter(String::isNotEmpty)
        if(rows.size !in 1..14)return null
        val shifts=rows.map{line->parseShift(fold(line).trimEnd('!','?','.').trimEnd()) ?: return null}
        return summarize(shifts)
    }

    private fun summarize(shifts:List<Shift>):String {
        val gross=shifts.sumOf{it.gross}
        val rest=shifts.sumOf{it.rests}
        val name=if(shifts.size==1)"Net time" else "Total net time"
        val tag=if(shifts.size==1 && shifts.single().overnight)" • Ends the next day" else ""
        val details=if(shifts.size==1)"" else "\n"+shifts.mapIndexed{i,s->
            "Shift "+(i+1)+": "+shown(s.gross-s.rests)+(if(s.overnight)" (continues overnight)" else "")
        }.joinToString("\n")
        return "$name: "+shown(gross-rest)+"\nTotal: "+shown(gross)+" • Break: "+shown(rest)+tag+details
    }

    internal fun shown(m:Int):String{
        val h=m/60
        val mins=m%60
        return when {
            h==0 -> "$mins min"
            mins==0 -> "$h hr"
            else -> "$h hr $mins min"
        }
    }

    internal fun parseShift(s:String):Shift? {
        val normalized = spokenBreak.replace(s) {
            breakMinutes.getValue(it.value.substringBefore(' ')).toString() + " dakika mola"
        }
        val (h1,m1,day,h2,m2,duration,hours,minutes)=row.matchEntire(normalized)?.destructured ?: return null
        val start=asMinutes(h1,m1) ?: return null
        val end=asMinutes(h2,m2) ?: return null
        if(start==end && day.isEmpty())return null
        val next=day.isNotEmpty() || end<start
        val gross=end-start+(if(next)1440 else 0)
        val extra=minutes.toIntOrNull() ?: 0
        if(extra>59 || gross !in 1..1440)return null
        val rest=if(duration.isNotEmpty())duration.toInt() else (hours.toIntOrNull() ?: 0)*60+extra
        if(rest>gross)return null
        return Shift(gross,rest,next,start)
    }

    private fun asMinutes(h:String,m:String):Int? {
        val hh=h.toInt()
        val mm=m.toInt()
        return if(hh !in 0..23 || mm !in 0..59)null else hh*60+mm
    }
}
