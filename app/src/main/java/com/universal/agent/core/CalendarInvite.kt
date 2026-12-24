package com.universal.agent.core

import android.content.ContentResolver
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

/** Reads a user's selected iCalendar document without adding, accepting or replying to the event. */
internal object CalendarInvite {
    private const val LIMIT=96*1024
    data class Preview(val title:String,val start:String,val end:String?,val place:String?,val notes:List<String>)
    private data class Field(val value:String,val params:Map<String,String>)
    sealed interface Result{
        data class Ready(val preview:Preview):Result
        data object Invalid:Result
        data object Multiple:Result
    }
    private val patterns=listOf(
        Regex("""(?:bu )?(?:takvim|toplanti|etkinlik) davetini (?:oku|incele|goster|ac|ozetle)"""),
        Regex("""(?:bu )?(?:takvim|toplanti|etkinlik) daveti(?:nde)? (?:ne zaman|ne zaman ve nerede|ne yaziyor)"""),
        Regex("""(?:ics|\.ics) dosyasini (?:oku|ac|goster|incele)"""),
        Regex("""(?:davet dosyasini|bu daveti) (?:oku|incele|goster|ozetle)""")
    )
    private val english=Regex("""(?:(?:can you |please )?(?:read|open|review|preview) (?:this |the )?(?:\.?ics file|calendar invite|calendar invitation)|(?:can you )?show me what['’]s in (?:this |the )?calendar invite)""")
    fun matches(s:String):Boolean {
        if(s.length>112 || s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return false
        val q=LocalSpelling.fold(s.trim().lowercase(Locale.forLanguageTag("tr")))
            .replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
            .removePrefix("lutfen ").removeSuffix(" lutfen").replace("davetni","davetini")
        val en=s.trim().lowercase(Locale.ROOT).replace(Regex(" +")," ").trimEnd('?','!','.').trimEnd()
        return patterns.any{it.matches(q)} || english.matches(en)
    }
    fun read(r:ContentResolver,uri:Uri,device:ZoneId=ZoneId.systemDefault()):Result{
        if(uri.scheme!="content")return Result.Invalid
        return try{
            val bytes=r.openInputStream(uri)?.use{ input->
                val b=ByteArrayOutputStream(4096)
                val block=ByteArray(4096)
                while(true){
                    val n=input.read(block)
                    if(n<0)break
                    if(n==0 || b.size()+n>LIMIT)return Result.Invalid
                    b.write(block,0,n)
                }
                b.toByteArray()
            }?:return Result.Invalid
            val utf=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            parse(utf,device)
        }catch(_:Exception){Result.Invalid}
    }
    internal fun parse(raw:String,device:ZoneId):Result {
        if(raw.length>LIMIT||raw.any{it.isISOControl()&&it !in "\n\r\t"})return Result.Invalid
        val lines=raw.trimStart('\uFEFF').replace("\r\n","\n").replace(Regex("\n[ \t]"),"").split('\n')
            .dropLastWhile{it.isBlank()}
        if(lines.firstOrNull()?.uppercase(Locale.ROOT)!="BEGIN:VCALENDAR"||lines.lastOrNull()?.uppercase(Locale.ROOT)!="END:VCALENDAR")return Result.Invalid
        val stack=ArrayDeque<String>()
        val events=mutableListOf<Map<String,Field>>()
        var slots=mutableMapOf<String,Field>()
        var methodCancel=false
        var customZone=false
        for((lineIndex,line) in lines.withIndex()){
            if(line.isBlank())continue
            val sep=separator(line)
            if(sep<1)return Result.Invalid
            val header=line.substring(0,sep)
            val key=header.substringBefore(';').uppercase(Locale.ROOT)
            val value=line.substring(sep+1)
            if(key=="BEGIN"){
                val type=value.uppercase(Locale.ROOT)
                if(type=="VCALENDAR" && lineIndex!=0)return Result.Invalid
                if(stack.isEmpty() && type!="VCALENDAR")return Result.Invalid
                if(type=="VEVENT"){
                    if(stack.lastOrNull()!="VCALENDAR")return Result.Invalid
                    slots=mutableMapOf()
                }
                if(type=="VTIMEZONE")customZone=true
                stack.addLast(type)
                if(stack.size>8)return Result.Invalid
            } else if(key=="END"){
                val kind=value.uppercase(Locale.ROOT)
                if(stack.removeLastOrNull()!=kind)return Result.Invalid
                if(kind=="VEVENT")events.add(slots.toMap())
            } else if(stack.lastOrNull()=="VEVENT"&&key in setOf("SUMMARY","LOCATION","DTSTART","DTEND","DURATION","STATUS","RRULE","RDATE","RECURRENCE-ID")){
                if(key in slots && key !in setOf("RRULE","RDATE"))return Result.Invalid
                val pairs=header.substringAfter(';',"").split(';').filter{it.contains('=')}
                    .map{it.substringBefore('=').uppercase(Locale.ROOT) to it.substringAfter('=').trim('"')}
                val params=pairs.toMap()
                if(params.size!=pairs.size)return Result.Invalid
                slots[key]=Field(value,params)
            } else if(stack.lastOrNull()=="VCALENDAR"&&key=="METHOD"&&value.equals("CANCEL",true))methodCancel=true
        }
        if(stack.isNotEmpty()||events.isEmpty())return Result.Invalid
        if(events.size>1)return Result.Multiple
        val e=events.single()
        if("DTEND" in e && "DURATION" in e)return Result.Invalid
        val start=e["DTSTART"]?.let{date(it,device,customZone)}?:return Result.Invalid
        val end=e["DTEND"]?.let{date(it,device,customZone)?:return Result.Invalid}
        if(end!=null && start.allDay!=end.allDay)return Result.Invalid
        val order=when {
            end==null -> null
            start.instant!=null && end.instant!=null -> end.instant.compareTo(start.instant)
            (start.allDay && end.allDay) || (start.floating && end.floating) -> end.wall.compareTo(start.wall)
            else -> null
        }
        if(order!=null && order<=0)return Result.Invalid
        val notes=buildList{
            listOfNotNull(start.issue,end?.issue).distinct().forEach{add(it)}
            if(end!=null && order==null)add("Zerage could not verify the order of the start and end times.")
            if(methodCancel||e["STATUS"]?.value.equals("CANCELLED",true))add("This invitation contains a cancellation notice.")
            if(e.keys.any{it in setOf("RRULE","RDATE","RECURRENCE-ID")})add("This file may describe a recurring event. Other dates were not calculated.")
            if(e["DURATION"]!=null&&end==null)add("No explicit end time. Zerage did not infer one from the duration.")
            if(end!=null&&e["DTEND"]?.value?.matches(Regex("[0-9]{8}"))==true)add("All-day events exclude the end date.")
        }
        return Result.Ready(Preview(
            e["SUMMARY"]?.value?.let(::plain)?.takeIf{it.isNotBlank()}?:"Untitled event",
            start.text,end?.text,e["LOCATION"]?.value?.let(::plain)?.takeIf{it.isNotBlank()},notes
        ))
    }
    private fun separator(s:String):Int{
        var quoted=false
        for(i in s.indices){
            if(s[i]=='"')quoted=!quoted
            else if(s[i]==':'&&!quoted)return i
        }
        return -1
    }
    private fun plain(s:String):String{
        val out=StringBuilder()
        var i=0
        while(i<s.length && out.length<650){
            val c=s[i++]
            if(c=='\\'&&i<s.length){
                val n=s[i++]
                out.append(if(n=='n'||n=='N')' ' else if(n in ",;\\")n else ' ')
            }else if(!c.isISOControl()&&Character.getType(c)!=Character.FORMAT.toInt())out.append(c)
        }
        return out.toString().trim().trimEnd{it.isHighSurrogate()}
    }
    private val fmt=DateTimeFormatter.ofPattern("dd.MM.uuuu HH:mm:ss",Locale.ROOT)
    private val day=DateTimeFormatter.ofPattern("dd.MM.uuuu",Locale.ROOT)
    private val input=DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss",Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    private data class PreviewTime(val text:String,val wall:LocalDateTime,val instant:Instant?=null,
                                   val allDay:Boolean=false,val floating:Boolean=false,val issue:String?=null)
    private fun date(f:Field,device:ZoneId,embedded:Boolean):PreviewTime?=try{
        val s=f.value
        val zone=f.params["TZID"]
        val dateOnly=s.matches(Regex("[0-9]{8}"))
        val declared=f.params["VALUE"]?.uppercase(Locale.ROOT)
        require(declared==null || declared=="DATE" && dateOnly || declared=="DATE-TIME" && !dateOnly)
        require(!dateOnly || zone==null)
        require(zone==null || zone.isNotBlank())
        if(dateOnly){
            val date=LocalDate.parse(s,DateTimeFormatter.BASIC_ISO_DATE)
            PreviewTime(date.format(day)+" (all day)",date.atStartOfDay(),allDay=true)
        }else{
            val utc=s.endsWith("Z")
            if(utc&&zone!=null)throw IllegalArgumentException("UTC with TZID")
            val dt=LocalDateTime.parse(s.removeSuffix("Z"),input)
            val label=if(utc)"UTC" else zone?.let(::plain)?.takeIf{it.isNotBlank()}
            if(label==null)PreviewTime(dt.format(fmt)+" (no time zone specified)",dt,floating=zone==null)
            else{
                val z=if(utc)ZoneOffset.UTC else if(embedded)null else runCatching{ZoneId.of(label)}.getOrNull()
                val offsets=z?.rules?.getValidOffsets(dt)
                require(offsets?.isEmpty()!=true){"Nonexistent time"}
                val off=offsets?.singleOrNull()
                val issue=when{
                    z==null -> "Zerage could not verify the time zone."
                    offsets?.size==2 -> "This clock time occurs more than once. Zerage did not choose an offset."
                    else -> null
                }
                val instant=off?.let{dt.toInstant(it)}
                val local=instant?.atZone(device)?.takeIf{it.toLocalDateTime()!=dt}
                PreviewTime(dt.format(fmt)+" ("+label+")"+(local?.let{" · Local time: "+it.format(fmt)+" ("+device.id+")"}?:""),dt,instant,issue=issue)
            }
        }
    }catch(_:RuntimeException){null}
}