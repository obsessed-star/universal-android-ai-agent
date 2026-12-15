package com.universal.agent.core

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.time.LocalDate
import java.time.YearMonth
import java.time.LocalTime
import java.util.Locale

internal object ShiftLedger {
    data class Entry(val day:LocalDate,val start:Int,val gross:Int,val rest:Int) {
        val net get()=gross-rest
        private val startAt get()=day.toEpochDay()*1440+start
        fun overlaps(other:Entry)=startAt<other.startAt+other.gross && other.startAt<startAt+gross
        fun label():String {
            val end=start+gross
            return day.toString()+" • "+LocalTime.ofSecondOfDay(start*60L)+"–"+
                LocalTime.ofSecondOfDay((end%1440)*60L)+(if(end>=1440)" (ertesi gün)" else "")+
                " • Mola: "+ShiftHours.shown(rest)+" • Net: "+ShiftHours.shown(net)
        }
        fun line()=listOf(day,start,gross,rest).joinToString("|")
    }
    sealed interface Command {
        data class Add(val entry:Entry):Command
        data class Month(val month:YearMonth):Command
    }
    enum class Result { SAVED, EXISTS, OVERLAP, FULL, DELETED, MISSING, ERROR }
    private val tr=Locale.forLanguageTag("tr")
    private val prefix=Regex("""^(?:(?:lutfen )?(?:vard(?:i)?ya (?:kaydi|kayit defteri|kayitlarim|kaydet)|vardiyami kaydet|vardiya defterime isle|(?:bu ay|bu ayki) (?:toplam )?(?:vardiya(?:larimi)?|mesai(?:mi)?|kac saat calistim)))(?=[: ?!.,]|$)""")
    private val add=Regex("""(?:vardiya (?:kaydi|kaydet)|vardiyami kaydet|vardiya defterime isle) *: *(\d{4}-\d{2}-\d{2}) +(.+)""")
    private val month=Regex("""vard(?:i)?ya (?:kayitlarim|kayit defteri)(?: *: *(\d{4}-\d{2}))?""")
    private val current=Regex("""(?:bu ay|bu ayki) (?:toplam )?(?:vardiya(?:larimi goster)?|mesai(?:mi goster)?|kac saat calistim)""")
    private fun fold(s:String)=LocalSpelling.fold(s.trim().lowercase(tr)).replace(Regex(" +")," ")
    fun isRequest(s:String)=prefix.containsMatchIn(fold(s.take(160)))
    fun parse(s:String,today:LocalDate=LocalDate.now()):Command? {
        if(s.length>160||s.any{it.isISOControl()||Character.getType(it)==Character.FORMAT.toInt()})return null
        val q=fold(s).removePrefix("lutfen ").trimEnd('?','!','.').trimEnd()
        if(current.matches(q))return Command.Month(YearMonth.from(today))
        month.matchEntire(q)?.let{m->
            val value=m.groupValues[1]
            val chosen=if(value.isEmpty())YearMonth.from(today) else runCatching{YearMonth.parse(value)}.getOrNull()?:return null
            return if(chosen.year in 1900..2100)Command.Month(chosen) else null
        }
        val m=add.matchEntire(q)?:return null
        val day=runCatching{LocalDate.parse(m.groupValues[1])}.getOrNull()?:return null
        if(day.year !in 1900..2100)return null
        val shift=ShiftHours.parseShift(m.groupValues[2])?:return null
        return Command.Add(Entry(day,shift.start,shift.gross,shift.rests))
    }
    private fun book(c:Context)=AtomicFile(File(c.noBackupFilesDir,"shift-ledger-v1.txt"))
    private fun read(file:AtomicFile):List<Entry> {
        val raw=try{file.readFully()}catch(_:FileNotFoundException){return emptyList()}
        require(raw.size<=32768)
        return raw.toString(Charsets.UTF_8).lineSequence().filter{it.isNotEmpty()}.map{
            val p=it.split('|')
            require(p.size==4)
            Entry(LocalDate.parse(p[0]),p[1].toInt(),p[2].toInt(),p[3].toInt()).also{entry->
                require(entry.start in 0..1439&&entry.gross in 1..1440&&entry.rest in 0..entry.gross)
            }
        }.toList().also{require(it.size<=365)}
    }
    private fun write(file:AtomicFile,rows:List<Entry>){
        val stream=file.startWrite()
        try{
            stream.write(rows.joinToString("\n"){it.line()}.toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        }catch(e:Exception){file.failWrite(stream);throw e}
    }
    @Synchronized fun month(c:Context,month:YearMonth):List<Entry>?=runCatching{
        read(book(c)).filter{YearMonth.from(it.day)==month}.sortedWith(compareBy({it.day},{it.start}))
    }.getOrNull()
    @Synchronized fun add(c:Context,entry:Entry):Result=runCatching{
        val f=book(c);val rows=read(f)
        when {
            entry in rows -> Result.EXISTS
            rows.any{it.overlaps(entry)} -> Result.OVERLAP
            rows.size>=365 -> Result.FULL
            else -> {write(f,rows+entry);Result.SAVED}
        }
    }.getOrDefault(Result.ERROR)
    @Synchronized fun delete(c:Context,entry:Entry):Result=runCatching{
        val f=book(c);val rows=read(f)
        if(entry !in rows)Result.MISSING else {write(f,rows-entry);Result.DELETED}
    }.getOrDefault(Result.ERROR)
}