package com.universal.agent.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Calendar arithmetic only: no access to appointments or calendar apps. */
internal object LocalDateMath {
    private val tr=Locale.forLanguageTag("tr-TR")
    private val months="ocak subat mart nisan mayis haziran temmuz agustos eylul ekim kasim aralik".split(" ")
    private val named=Regex("""(\d{1,2}) ([a-z]+) (\d{4})""")
    private val numeric=Regex("""(\d{1,2})([./])(\d{1,2})\2(\d{4})""")
    private val iso=Regex("""(\d{4})-(\d{2})-(\d{2})""")
    private val dateStart=Regex("""^(?:\d{1,2}[./]\d{1,2}[./]\d{4}|\d{1,2} [a-z]+ \d{4}|\d{4}-\d{2}-\d{2})(?!\d)""")
    private val signals=Regex("""\b(?:hangi gun|hangi gune|haftanin hangi|gunlerden ne|arasinda kac gun|gun sonra|gun once|kac gun kaldi)""")
    private val weekday=Regex("""(.+?)(?: tarihi)? (?:hangi gune (?:denk geliyor|denk gelir|geliyor|gelir)|haftanin hangi gunu|gunlerden ne|hangi gun)""")
    private val difference=Regex("""(.+?) (?:ile|ve) (.+?) arasinda kac gun(?: var| eder)?""")
    private val relative=Regex("""(.+?)(?: tarihinden|'?(?:den|dan|ten|tan)) (\d{1,5}) gun (sonra|once)(?: hangi tarih| tarih ne olur| hangi tarihe denk gelir| ayin kaci olur| ne zaman)?""")
    private val until=Regex("""(.+?)(?: tarihine|'?(?:ye|ya|e|a)) kac gun kaldi""")
    private val englishRelative=Regex("""^what date (?:is|will it be) (\d{1,5}) days? (after|before) (\d{4}-\d{2}-\d{2})$""")
    private val label=DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
    private fun norm(input:String)=LocalSpelling.fold(input.trim().lowercase(tr))
        .replace(Regex("[ \t]+")," ").trimEnd('?','!','.').trimEnd()

    fun isRequest(input:String):Boolean {
        val s=norm(input.take(220))
        return englishRelative.matches(s) || (dateStart.containsMatchIn(s) && signals.containsMatchIn(s))
    }

    fun transform(input:String,today:LocalDate=LocalDate.now()):String? {
        if(input.length>170 || input.any(Char::isISOControl)) return null
        val s=norm(input)
        return try {
            englishRelative.matchEntire(s)?.let {
                val (count,direction,rawDate)=it.destructured
                val date=parse(rawDate) ?: return null
                val delta=count.toLong() * if(direction=="after") 1L else -1L
                return date.plusDays(delta).takeIf { it.year in 1900..2100 }?.format(label)
            }
            weekday.matchEntire(s)?.let { return parse(it.groupValues[1])?.format(label) }
            difference.matchEntire(s)?.let {
                val a=parse(it.groupValues[1]) ?: return null
                val b=parse(it.groupValues[2]) ?: return null
                val days = kotlin.math.abs(ChronoUnit.DAYS.between(a,b))
                return if (days == 1L) "1 day" else "$days days"
            }
            relative.matchEntire(s)?.let {
                val (phrase,count,direction)=it.destructured
                val a=parse(phrase) ?: return null
                val n=count.toLong()
                return a.plusDays(if(direction=="sonra") n else -n)
                    .takeIf{date->date.year in 1900..2100}?.format(label)
            }
            until.matchEntire(s)?.let {
                val a=parse(it.groupValues[1]) ?: return null
                val n=ChronoUnit.DAYS.between(today,a)
                return when {
                    n==1L -> "1 day remaining"
                    n==-1L -> "1 day ago"
                    n>0 -> "$n days remaining"
                    n<0 -> (-n).toString()+" days ago"
                    else -> "Today"
                }
            }
            null
        } catch(_:DateTimeException){ null }
    }

    private fun parse(s:String):LocalDate? {
        val (y,m,d)=iso.matchEntire(s)?.destructured?.let{(y,m,d)->Triple(y.toInt(),m.toInt(),d.toInt())}
            ?: numeric.matchEntire(s)?.destructured?.let{(d,_,m,y)->Triple(y.toInt(),m.toInt(),d.toInt())}
            ?: named.matchEntire(s)?.destructured?.let{(d,m,y)->Triple(y.toInt(),months.indexOf(m)+1,d.toInt())}
            ?: return null
        return if(y in 1900..2100) LocalDate.of(y,m,d) else null
    }
}
