package com.universal.agent.core

import java.time.DateTimeException
import java.time.Duration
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
    /** Structured draft for a system editor. Reject nonexistent or ambiguous local times. */
    fun fromFields(title: String, start: String, durationMinutes: Int, zone: ZoneId): Draft? = runCatching {
        require(title.isNotBlank() && title.length <= 160 && title.none(Char::isISOControl))
        require(durationMinutes in 1..10080)
        val local = java.time.LocalDateTime.parse(start)
        require(local.second == 0 && local.nano == 0)
        val offset = zone.rules.getValidOffsets(local).single()
        val time = ZonedDateTime.ofStrict(local,offset,zone)
        Draft(title,time,time.plusMinutes(durationMinutes.toLong()))
    }.getOrNull()

    private val tr=Locale.forLanguageTag("tr")
    private val prefix=Regex("""^(?:takvim taslagi|etkinlik taslagi|takvim etkinligi taslagi)(?: hazirla| olustur)?(?=[:\s?!]|$)""")
    private val header=Regex("""(?:takvim taslagi|etkinlik taslagi|takvim etkinligi taslagi)(?: hazirla| olustur)?""")
    private const val datePattern = """(bugun|yarin|obur gun|\d{4}-\d{2}-\d{2}|\d{1,2}[./]\d{1,2}[./]\d{4})"""
    private const val timePattern = """(\d{1,2})[:.](\d{2})"""
    private val slot=Regex("""$datePattern (?:saat )?$timePattern(?: (\d{1,3}) dak(?:ika)?)?""")
    private val range=Regex("""$datePattern (?:saat )?$timePattern(?: *- *| ile )(?:(ertesi gun) )?(?:saat )?$timePattern(?: arasi)?""")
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
        val slotText = fold(parts[0])
        val explicitRange = range.matchEntire(slotText)
        val time = explicitRange ?: slot.matchEntire(slotText) ?: return null
        val date = time.groupValues[1]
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
            fun wallTime(on: LocalDate, hour: String, minute: String): ZonedDateTime? {
                val local = on.atTime(LocalTime.of(hour.toInt(), minute.toInt()))
                val offset = zone.rules.getValidOffsets(local).singleOrNull() ?: return null
                return ZonedDateTime.ofStrict(local, offset, zone)
            }
            val start = wallTime(day, time.groupValues[2], time.groupValues[3]) ?: return null
            val end = if(explicitRange == null) {
                val duration = time.groupValues[4]
                val minutes = if(duration.isEmpty()) 30L else duration.toLong().takeIf{it in 1..720} ?: return null
                start.plusMinutes(minutes)
            } else {
                val endDay = if(time.groupValues[4].isEmpty()) day else day.plusDays(1)
                wallTime(endDay, time.groupValues[5], time.groupValues[6]) ?: return null
            }
            if(Duration.between(start,end).toMinutes() !in 1..720) return null
            Draft(label,start,end)
        }catch(_:DateTimeException){null}
    }
}
