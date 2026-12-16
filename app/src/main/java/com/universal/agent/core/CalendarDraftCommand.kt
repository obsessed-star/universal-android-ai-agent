package com.universal.agent.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object CalendarDraftCommand {
    data class Draft(val title:String,val start:ZonedDateTime,val end:ZonedDateTime){
        fun preview():String {
            val fmt=DateTimeFormatter.ofPattern("dd MMMM yyyy, HH:mm", Locale.ENGLISH)
            return start.format(fmt)+" → "+end.format(fmt)+"\nTime zone: "+start.zone.id
        }
    }
    private val tr=Locale.forLanguageTag("tr")
    private val prefix=Regex("""^(?:takvim taslagi|etkinlik taslagi|takvim etkinligi taslagi)(?: hazirla| olustur)?(?=[:\s?!]|$)""")
    private val header=Regex("""(?:takvim taslagi|etkinlik taslagi|takvim etkinligi taslagi)(?: hazirla| olustur)?""")
    private val slot=Regex("""(bugun|yarin|obur gun|\d{4}-\d{2}-\d{2}|\d{1,2}[./]\d{1,2}[./]\d{4}) (?:saat )?(\d{1,2})[:.](\d{2})(?: (\d{1,3}) dak(?:ika)?)?""")
    private val numeric=Regex("""(\d{1,2})([./])(\d{1,2})\2(\d{4})""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex("[ \t]+")," ")
    fun isRequest(input:String)=prefix.containsMatchIn(fold(input.take(110)))

    fun parse(input:String,zone:ZoneId=ZoneId.systemDefault(),today:LocalDate=LocalDate.now(zone)):Draft?{
        if(input.length>260 || input.any{it.isISOControl() || Character.getType(it)==Character.FORMAT.toInt()})return null
        val first=input.indexOf(':')
        if(first<1 || !header.matches(fold(input.substring(0,first))))return null
        val parts=input.substring(first+1).split('|')
        if(parts.size!=2)return null
        val label=parts[1].trim()
        if(label.length !in 1..95)return null
        val (date,h,m,duration)=slot.matchEntire(fold(parts[0]))?.destructured ?: return null
        val minutes=if(duration.isEmpty())30L else duration.toLong().takeIf{it in 1..720} ?: return null
        return try {
            val day=when(date){
                "bugun"->today
                "yarin"->today.plusDays(1)
                "obur gun"->today.plusDays(2)
                else->numeric.matchEntire(date)?.destructured?.let{(d,_,mo,y)->
                    LocalDate.of(y.toInt(),mo.toInt(),d.toInt())
                } ?: LocalDate.parse(date)
            }
            if(day.year !in 1900..2100)return null
            val local=day.atTime(LocalTime.of(h.toInt(),m.toInt()))
            val offset=zone.rules.getValidOffsets(local).singleOrNull() ?: return null
            val start=ZonedDateTime.ofStrict(local,offset,zone)
            Draft(label,start,start.plusMinutes(minutes))
        }catch(_:DateTimeException){null}
    }
}
