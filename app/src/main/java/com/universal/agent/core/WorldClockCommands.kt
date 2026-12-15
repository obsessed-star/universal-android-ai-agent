package com.universal.agent.core

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Uses the device clock and installed time-zone rules, never a remote service. */
internal object WorldClockCommands {
    private val tr=Locale.forLanguageTag("tr-TR")
    private data class City(val label:String,val zone:String)
    private val cities=mapOf(
        "istanbul" to City("İstanbul","Europe/Istanbul"),"samsun" to City("Samsun","Europe/Istanbul"),
        "ankara" to City("Ankara","Europe/Istanbul"),"londra" to City("Londra","Europe/London"),
        "paris" to City("Paris","Europe/Paris"),"berlin" to City("Berlin","Europe/Berlin"),
        "roma" to City("Roma","Europe/Rome"),"tokyo" to City("Tokyo","Asia/Tokyo"),
        "seul" to City("Seul","Asia/Seoul"),"pekin" to City("Pekin","Asia/Shanghai"),
        "dubai" to City("Dubai","Asia/Dubai"),"new york" to City("New York","America/New_York"),
        "los angeles" to City("Los Angeles","America/Los_Angeles"),"toronto" to City("Toronto","America/Toronto"),
        "sydney" to City("Sydney","Australia/Sydney"),"melbourne" to City("Melbourne","Australia/Melbourne"),
        "yeni delhi" to City("Yeni Delhi","Asia/Kolkata"),"kathmandu" to City("Katmandu","Asia/Kathmandu"),
        "katmandu" to City("Katmandu","Asia/Kathmandu"),"moskova" to City("Moskova","Europe/Moscow"),
        "baku" to City("Bakü","Asia/Baku"),"singapur" to City("Singapur","Asia/Singapore")
    )
    private val place="""([a-z]+(?: [a-z]+){0,2}?)"""
    private val local="""$place'?(?:da|de|ta|te)"""
    private val single=Regex("""$local (?:su an )?saat kac""")
    private val compare=Regex("""$place (?:ile|ve) $place arasinda(?:ki)? saat farki(?: kac(?: saat)?| nedir| ne kadar)?""")
    private val conversionHead="""(?:\d{4}-\d{2}-\d{2} (?:tarihinde )?)?$local saat \d{1,2}:\d{2}(?: ?iken|'ken|ken)"""
    private val convert=Regex("""(?:(\d{4}-\d{2}-\d{2}) (?:tarihinde )?)?$local saat (\d{1,2}:\d{2})(?: ?iken|'ken|ken) $local (?:saat )?kac(?: olur)?""")
    private val holdLocal=Regex("""^(?:[a-z]+(?: [a-z]+){0,1}'(?:da|de|ta|te) (?:su an )?saat kac|[a-z ]+ arasinda(?:ki)? saat farki|$conversionHead)""")
    private val formatter=DateTimeFormatter.ofPattern("dd MMMM yyyy, HH:mm",tr)
    private fun normalized(goal:String)=LocalSpelling.fold(goal.trim().lowercase(tr))
        .replace(Regex("[ \t]+")," ").trimEnd('?', '!', '.').trimEnd()

    fun isRequest(goal:String):Boolean {
        val s=normalized(goal.take(220))
        return holdLocal.containsMatchIn(s) || single.matchEntire(s)?.groupValues?.get(1) in cities || compare.matches(s)
    }

    fun calculate(goal:String,now:Instant=Instant.now()):String? {
        if(goal.length>165 || goal.any(Char::isISOControl))return null
        val s=normalized(goal)
        return try {
            single.matchEntire(s)?.let {
                val c=cities[it.groupValues[1]] ?: return null
                return c.label+": "+now.atZone(ZoneId.of(c.zone)).format(formatter)
            }
            compare.matchEntire(s)?.let {
                val (x,y)=it.destructured
                val a=cities[x] ?: return null
                val b=cities[y] ?: return null
                val minutes=(ZoneId.of(b.zone).rules.getOffset(now).totalSeconds -
                    ZoneId.of(a.zone).rules.getOffset(now).totalSeconds)/60
                if(minutes==0)return a.label+" ve "+b.label+" aynı saatte."
                val magnitude=abs(minutes)
                val time=listOfNotNull((magnitude/60).takeIf{it>0}?.let{"$it saat"},
                    (magnitude%60).takeIf{it>0}?.let{"$it dakika"}).joinToString(" ")
                return b.label+", "+a.label+" saatine göre "+time+(if(minutes>0)" ileride." else " geride.")
            }
            convert.matchEntire(s)?.let {
                val (date, a, hhmm, b)=it.destructured
                val from=cities[a] ?: return null
                val to=cities[b] ?: return null
                val zone=ZoneId.of(from.zone)
                val day=if(date.isBlank())now.atZone(zone).toLocalDate() else LocalDate.parse(date)
                if(day.year !in 1900..2100)return null
                val (h,m)=hhmm.split(':').map(String::toInt)
                val stamp=day.atTime(LocalTime.of(h,m))
                val offsets=zone.rules.getValidOffsets(stamp)
                if(offsets.isEmpty())return "Bu yerel saat, yaz saati geçişi nedeniyle yok. Başka bir saat seç."
                if(offsets.size>1)return "Bu yerel saat iki kez yaşanıyor. Saat farkı geçişinden uzak başka bir saat seç."
                val source=ZonedDateTime.ofStrict(stamp,offsets.single(),zone)
                return from.label+": "+source.format(formatter)+"\n"+to.label+": "+source.withZoneSameInstant(ZoneId.of(to.zone)).format(formatter)
            }
            null
        }catch(_:DateTimeException){null}
    }
}
